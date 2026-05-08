import {
  Alert,
  Button,
  Card,
  Descriptions,
  Image,
  Result,
  Skeleton,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { ArrowLeftOutlined, CodeOutlined, ReloadOutlined } from '@ant-design/icons';
import type { TableProps } from 'antd';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import { useEffect, useState } from 'react';

import { ApiError } from '@/api/client';
import {
  executionsApi,
  type ExecutionStatus,
  type TestResultRow,
  type TestResultStatus,
} from '@/api/executions';
import { FixSuggestionPanel } from '@/components/FixSuggestionPanel';

const { Title, Paragraph, Text } = Typography;

const STATUS_COLORS: Record<ExecutionStatus, string> = {
  QUEUED: 'default',
  RUNNING: 'processing',
  PASSED: 'success',
  FAILED: 'error',
  ERROR: 'volcano',
};

const RESULT_STATUS_COLORS: Record<TestResultStatus, string> = {
  PASSED: 'success',
  FAILED: 'error',
  SKIPPED: 'default',
  ERROR: 'volcano',
};

export default function ResultDetailPage() {
  const { id = '' } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  // Phase 2 Sprint 4: SSE drives fast updates; polling sticks around
  // as the safety net at 5s (was 2s in P2-S3). When SSE lands a
  // terminal event we mark the connection healthy and the query stops
  // polling. When SSE errors we keep polling.
  const [sseHealthy, setSseHealthy] = useState(false);

  const { data, isFetching, isError, error, refetch } = useQuery({
    queryKey: ['executions', 'detail', id],
    queryFn: () => executionsApi.get(id),
    enabled: !!id,
    refetchInterval: (query) => {
      const s = query.state.data?.status;
      const nonTerminal = s === 'QUEUED' || s === 'RUNNING';
      if (!nonTerminal) return false;
      // SSE handles fast updates; polling is the fallback if the
      // EventSource connection ever errors.
      return sseHealthy ? 15_000 : 2_000;
    },
    placeholderData: (prev) => prev,
  });

  // P2-S4: subscribe to /api/executions/{id}/events so the page reacts
  // immediately to the runner's lifecycle messages instead of waiting
  // for the next poll. Auth rides on the HttpOnly cookie via
  // withCredentials.
  useEffect(() => {
    if (!id) return;
    if (data?.status && data.status !== 'QUEUED' && data.status !== 'RUNNING') {
      // Already terminal — no point opening a stream.
      return;
    }

    let cancelled = false;
    const url = executionsApi.eventStreamUrl(id);
    const es = new EventSource(url, { withCredentials: true });

    function refresh() {
      if (cancelled) return;
      queryClient.invalidateQueries({ queryKey: ['executions', 'detail', id] });
    }

    es.addEventListener('open', () => setSseHealthy(true));

    // Each lifecycle event invalidates the detail query so React Query
    // refetches the row. Using the BE-provided event names keeps this
    // tied to a single source of truth.
    for (const t of ['snapshot', 'started', 'playwright_finished', 'finished',
                     'validation_failed', 'stream_timeout'] as const) {
      es.addEventListener(t, refresh);
    }

    es.onerror = () => {
      // EventSource auto-reconnects; flip sseHealthy off so polling
      // takes over while the reconnect is pending.
      setSseHealthy(false);
    };

    return () => {
      cancelled = true;
      es.close();
    };
    // Re-open the stream when status flips to terminal in the snapshot,
    // because the BE will close its end and our reconnect attempts
    // would just thrash. Watching data.status takes care of that.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id, data?.status === 'QUEUED' || data?.status === 'RUNNING']);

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
          title={status === 404 ? 'Execution not found' : 'Failed to load'}
          subTitle={error instanceof ApiError ? error.message : 'Unexpected error'}
          extra={
            <Button type="primary" onClick={() => navigate('/results')}>
              Back to Results
            </Button>
          }
        />
      </div>
    );
  }
  if (!data) return null;

  const resultColumns: TableProps<TestResultRow>['columns'] = [
    {
      title: 'Status',
      dataIndex: 'status',
      key: 'status',
      width: 110,
      render: (s: TestResultStatus) => <Tag color={RESULT_STATUS_COLORS[s]}>{s}</Tag>,
    },
    {
      title: 'Test Case',
      dataIndex: 'testCaseTitle',
      key: 'testCase',
      render: (title: string | null) => title || <Text type="secondary">(unnamed)</Text>,
    },
    {
      title: 'Failed step',
      dataIndex: 'failedStepOrder',
      key: 'failedStepOrder',
      width: 110,
      render: (n: number | null) => (n == null ? <Text type="secondary">—</Text> : `#${n}`),
    },
    {
      title: 'Error',
      dataIndex: 'errorMessage',
      key: 'errorMessage',
      ellipsis: true,
      render: (msg: string | null) =>
        msg ? (
          <Text type="danger" style={{ fontSize: 12 }}>
            {msg.length > 200 ? msg.slice(0, 200) + '…' : msg}
          </Text>
        ) : (
          <Text type="secondary">—</Text>
        ),
    },
    {
      title: 'Screenshot',
      dataIndex: 'screenshotUrl',
      key: 'screenshot',
      width: 130,
      render: (url: string | null) =>
        url ? (
          <Image src={url} width={80} alt="screenshot" style={{ borderRadius: 4 }} />
        ) : (
          <Text type="secondary">—</Text>
        ),
    },
  ];

  return (
    <div style={{ padding: 24 }}>
      <Button
        type="link"
        icon={<ArrowLeftOutlined />}
        onClick={() => navigate('/results')}
        style={{ paddingLeft: 0, marginBottom: 8 }}
      >
        Back to Results
      </Button>

      {(data.status === 'QUEUED' || data.status === 'RUNNING') && (
        <Alert
          type="info"
          showIcon
          message={
            data.status === 'QUEUED'
              ? 'Queued — waiting for the runner to pick it up'
              : 'Running — Playwright is executing the suite'
          }
          description="Page auto-refreshes every 2 seconds; results appear inline as soon as the runner reports back."
          style={{ marginBottom: 16 }}
        />
      )}

      <div style={{ display: 'flex', alignItems: 'center', marginBottom: 16 }}>
        <div style={{ flex: 1 }}>
          <Title level={3} style={{ margin: 0 }}>
            {data.playwrightTestSuite ?? 'Execution'}
          </Title>
          <Space size={8} style={{ marginTop: 4 }}>
            <Tag color={STATUS_COLORS[data.status]}>{data.status}</Tag>
            <Tag>{data.runMode}</Tag>
            <Tag color="purple">{data.browserType ?? 'chromium'}</Tag>
            {data.durationMs != null && <Tag>{data.durationMs} ms</Tag>}
            {data.viewportW != null && data.viewportH != null && (
              <Tag>
                {data.viewportW}×{data.viewportH}
              </Tag>
            )}
          </Space>
        </div>
        <Space>
          <Button icon={<ReloadOutlined />} onClick={() => refetch()}>
            Refresh
          </Button>
          {data.playwrightTestId && (
            <Button
              icon={<CodeOutlined />}
              onClick={() => navigate(`/playwright/${data.playwrightTestId}`)}
            >
              View JSON
            </Button>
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
            children: data.testCaseTitle ?? <Text type="secondary">—</Text>,
          },
          {
            key: 'scenario',
            label: 'Scenario',
            children: data.scenarioId ? (
              <a onClick={() => navigate(`/scenarios/${data.scenarioId}`)}>
                {data.scenarioTitle ?? data.scenarioId.slice(0, 8)}
              </a>
            ) : (
              <Text type="secondary">—</Text>
            ),
          },
          {
            key: 'started',
            label: 'Started',
            children: data.startedAt ? new Date(data.startedAt).toLocaleString() : '—',
          },
          {
            key: 'completed',
            label: 'Completed',
            children: data.completedAt ? new Date(data.completedAt).toLocaleString() : '—',
          },
          {
            key: 'trace',
            label: 'Trace',
            children: data.traceUrl ? (
              <a href={data.traceUrl} target="_blank" rel="noopener noreferrer">
                Download
              </a>
            ) : (
              <Text type="secondary">—</Text>
            ),
          },
          {
            key: 'video',
            label: 'Video',
            children: data.videoUrl ? (
              <a href={data.videoUrl} target="_blank" rel="noopener noreferrer">
                Download
              </a>
            ) : (
              <Text type="secondary">—</Text>
            ),
          },
        ]}
      />

      <Card title="Test results" style={{ marginBottom: 16 }}>
        {data.results.length === 0 ? (
          <Alert
            type="warning"
            showIcon
            message="No per-test results recorded"
            description="The runner returned a top-level status only. Check logs below for the failure detail."
          />
        ) : (
          <Table
            rowKey="id"
            size="small"
            columns={resultColumns}
            dataSource={data.results}
            pagination={false}
          />
        )}
      </Card>

      {/* US-6.1 / 6.2 / 6.3 — one panel per failing test result. PASSED rows
          render a no-op alert via the panel itself, so we can keep this
          unconditional and let the component decide. */}
      {data.results
        .filter((r) => r.status === 'FAILED' || r.status === 'ERROR')
        .map((r) => (
          <FixSuggestionPanel
            key={r.id}
            testResultId={r.id}
            isFailed
            testCaseTitle={r.testCaseTitle}
          />
        ))}

      <Card title="Logs" size="small">
        {data.logsUrl ? (
          <Paragraph>
            <pre
              style={{
                background: '#0b0e14',
                color: '#e6edf3',
                padding: 16,
                borderRadius: 6,
                maxHeight: 480,
                overflow: 'auto',
                fontSize: 12,
                lineHeight: 1.5,
                margin: 0,
                whiteSpace: 'pre-wrap',
                wordBreak: 'break-word',
              }}
            >
              {data.logsUrl}
            </pre>
          </Paragraph>
        ) : (
          <Text type="secondary">No logs captured.</Text>
        )}
      </Card>
    </div>
  );
}
