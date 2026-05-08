import { useEffect, useState } from 'react';
import {
  Alert,
  Button,
  Descriptions,
  Result,
  Skeleton,
  Space,
  Tag,
  Typography,
  message,
} from 'antd';
import {
  ArrowLeftOutlined,
  EditOutlined,
  ReloadOutlined,
  SaveOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import Editor from '@monaco-editor/react';

import { ApiError } from '@/api/client';
import { playwrightApi, type PlaywrightTestStatus } from '@/api/playwright';
import { executionsApi } from '@/api/executions';

const { Title, Text } = Typography;

const STATUS_COLORS: Record<PlaywrightTestStatus, string> = {
  GENERATED: 'default',
  VALIDATED: 'blue',
  EXECUTABLE: 'green',
};

export default function PlaywrightDetailPage() {
  const { id = '' } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState<string>('');
  const [parseError, setParseError] = useState<string | null>(null);

  const { data, isFetching, isError, error, refetch } = useQuery({
    queryKey: ['playwright', id],
    queryFn: () => playwrightApi.get(id),
    enabled: !!id,
  });

  // Initialize the editor draft when the payload first arrives or after a save.
  useEffect(() => {
    if (data) setDraft(JSON.stringify(data.jsonContent, null, 2));
  }, [data?.id, data?.version]);

  const saveMutation = useMutation({
    mutationFn: (jsonContent: Record<string, unknown>) =>
      playwrightApi.update(id, { jsonContent }),
    onSuccess: (updated) => {
      message.success(`Saved · v${updated.version}`);
      setEditing(false);
      setParseError(null);
      queryClient.invalidateQueries({ queryKey: ['playwright', id] });
      queryClient.invalidateQueries({ queryKey: ['playwright'] });
    },
    onError: (err) => {
      const msg = err instanceof ApiError ? err.message : 'Save failed';
      message.error(msg);
    },
  });

  const dispatchMutation = useMutation({
    mutationFn: () => executionsApi.dispatch(id, { mode: 'silent' }),
    onSuccess: (exec) => {
      // Phase 2 Sprint 3: dispatch is now async; the BE returns 202
      // with status=QUEUED and the runner runs on a background thread.
      // The result detail page polls the row until it lands.
      if (exec.status === 'PASSED' || exec.status === 'FAILED' || exec.status === 'ERROR') {
        // Sync path (Full Pipeline reuses this hook in older flows)
        message.success(`Dispatch complete · ${exec.status} in ${exec.durationMs ?? 0} ms`);
      } else {
        message.info('Dispatched — running in background');
      }
      queryClient.invalidateQueries({ queryKey: ['executions'] });
      queryClient.invalidateQueries({ queryKey: ['executions', 'summary'] });
      navigate(`/results/${exec.id}`);
    },
    onError: (err) => {
      const msg = err instanceof ApiError ? err.message : 'Dispatch failed';
      message.error(msg);
    },
  });

  function tryParseDraft(): Record<string, unknown> | null {
    try {
      const parsed = JSON.parse(draft) as Record<string, unknown>;
      setParseError(null);
      return parsed;
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e);
      setParseError(msg);
      return null;
    }
  }

  function onSave() {
    const parsed = tryParseDraft();
    if (!parsed) {
      message.error('Invalid JSON — fix syntax errors before saving');
      return;
    }
    saveMutation.mutate(parsed);
  }

  function onCancelEdit() {
    if (data) setDraft(JSON.stringify(data.jsonContent, null, 2));
    setParseError(null);
    setEditing(false);
  }

  if (isFetching && !data) {
    return (
      <div style={{ padding: 24 }}>
        <Skeleton active paragraph={{ rows: 12 }} />
      </div>
    );
  }
  if (isError) {
    const status = error instanceof ApiError ? error.status : undefined;
    return (
      <div style={{ padding: 48 }}>
        <Result
          status={status === 404 ? '404' : 'error'}
          title={status === 404 ? 'Playwright test not found' : 'Failed to load'}
          subTitle={error instanceof ApiError ? error.message : 'Unexpected error'}
          extra={
            <Button type="primary" onClick={() => navigate('/playwright')}>
              Back to list
            </Button>
          }
        />
      </div>
    );
  }
  if (!data) return null;

  const testCount = Array.isArray((data.jsonContent as { tests?: unknown[] })?.tests)
    ? ((data.jsonContent as { tests: unknown[] }).tests.length ?? 0)
    : 0;

  return (
    <div style={{ padding: 24 }}>
      <Button
        type="link"
        icon={<ArrowLeftOutlined />}
        onClick={() => navigate('/playwright')}
        style={{ paddingLeft: 0, marginBottom: 8 }}
      >
        Back to Playwright tests
      </Button>

      <div style={{ display: 'flex', alignItems: 'center', marginBottom: 16 }}>
        <div style={{ flex: 1 }}>
          <Title level={3} style={{ margin: 0 }}>
            {(data.jsonContent as { testSuite?: string }).testSuite ?? '(untitled suite)'}
          </Title>
          <Space size={8} style={{ marginTop: 4 }}>
            <Tag color="purple">schema v{data.schemaVersion}</Tag>
            <Tag color={STATUS_COLORS[data.status]}>{data.status}</Tag>
            <Tag>v{data.version}</Tag>
            <Tag color="cyan">{testCount} test{testCount === 1 ? '' : 's'}</Tag>
          </Space>
        </div>
        <Space>
          <Button
            icon={<ReloadOutlined />}
            onClick={() => refetch()}
            disabled={editing}
          >
            Refresh
          </Button>
          {!editing ? (
            <>
              <Button icon={<EditOutlined />} onClick={() => setEditing(true)}>
                Edit JSON
              </Button>
              <Button
                type="primary"
                icon={<ThunderboltOutlined />}
                loading={dispatchMutation.isPending}
                onClick={() => dispatchMutation.mutate()}
              >
                Dispatch to runner
              </Button>
            </>
          ) : (
            <>
              <Button onClick={onCancelEdit} disabled={saveMutation.isPending}>
                Cancel
              </Button>
              <Button
                type="primary"
                icon={<SaveOutlined />}
                onClick={onSave}
                loading={saveMutation.isPending}
              >
                Validate &amp; Save
              </Button>
            </>
          )}
        </Space>
      </div>

      <Descriptions
        size="small"
        bordered
        column={2}
        style={{ marginBottom: 16 }}
        items={[
          {
            key: 'testCase',
            label: 'Test Case',
            children: data.testCaseId ? (
              <a onClick={() => navigate(`/testcases?scenarioId=${data.scenarioId ?? ''}`)}>
                {data.testCaseTitle || data.testCaseId.slice(0, 8)}
              </a>
            ) : (
              <Text type="secondary">—</Text>
            ),
          },
          {
            key: 'scenario',
            label: 'Scenario',
            children: data.scenarioId ? (
              <a onClick={() => navigate(`/scenarios/${data.scenarioId}`)}>
                {data.scenarioTitle || data.scenarioId.slice(0, 8)}
              </a>
            ) : (
              <Text type="secondary">—</Text>
            ),
          },
          {
            key: 'baseUrl',
            label: 'Base URL',
            children: (
              <Text code copyable={{ tooltips: ['Copy', 'Copied'] }}>
                {(data.jsonContent as { baseUrl?: string }).baseUrl ?? '—'}
              </Text>
            ),
          },
          {
            key: 'createdAt',
            label: 'Created',
            children: new Date(data.createdAt).toLocaleString(),
          },
        ]}
      />

      {parseError && (
        <Alert
          type="error"
          showIcon
          message="JSON syntax error"
          description={parseError}
          style={{ marginBottom: 12 }}
        />
      )}

      <div
        style={{
          border: '1px solid #d9d9d9',
          borderRadius: 6,
          overflow: 'hidden',
          height: 'calc(100vh - 360px)',
          minHeight: 400,
        }}
      >
        <Editor
          height="100%"
          language="json"
          value={draft}
          theme="vs"
          onChange={(value) => {
            setDraft(value ?? '');
            if (parseError && value) {
              try {
                JSON.parse(value);
                setParseError(null);
              } catch {
                /* still invalid — keep banner */
              }
            }
          }}
          options={{
            readOnly: !editing,
            minimap: { enabled: false },
            fontSize: 13,
            wordWrap: 'on',
            scrollBeyondLastLine: false,
            tabSize: 2,
            formatOnPaste: true,
            renderValidationDecorations: 'on',
          }}
        />
      </div>

      <div style={{ marginTop: 12 }}>
        <Text type="secondary" style={{ fontSize: 12 }}>
          Schema contract:{' '}
          <a
            href="https://json-schema.org/draft/2020-12/schema"
            target="_blank"
            rel="noopener noreferrer"
          >
            JSON Schema 2020-12
          </a>
          {' · '}
          Saved JSON is structurally validated server-side (presence of schemaVersion=0.1,
          testSuite, baseUrl, tests[] with name + steps[]). Full Ajv validation runs in the
          runner before execution.
        </Text>
      </div>
    </div>
  );
}
