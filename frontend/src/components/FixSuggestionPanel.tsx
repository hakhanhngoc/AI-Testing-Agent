import { useEffect, useState } from 'react';
import {
  Alert,
  Button,
  Card,
  Form,
  Input,
  Modal,
  Result,
  Skeleton,
  Space,
  Spin,
  Tag,
  Typography,
  message,
} from 'antd';
import {
  CheckOutlined,
  CloseOutlined,
  CopyOutlined,
  DownloadOutlined,
  ReloadOutlined,
  RobotOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import ReactDiffViewer, { DiffMethod } from 'react-diff-viewer-continued';

import { ApiError } from '@/api/client';
import {
  fixesApi,
  type CodeFixStatus,
  type FailureCategory,
} from '@/api/fixes';

const { Title, Text, Paragraph } = Typography;

const CATEGORY_COLORS: Record<FailureCategory, string> = {
  ASSERTION: 'orange',
  RUNTIME: 'red',
  TIMEOUT: 'volcano',
  SELECTOR_NOT_FOUND: 'magenta',
  OTHER: 'default',
};

const STATUS_COLORS: Record<CodeFixStatus, string> = {
  SUGGESTED: 'blue',
  ACCEPTED: 'green',
  REJECTED: 'default',
};

interface Props {
  testResultId: string;
  /** Set to false on PASSED/SKIPPED — the panel renders a no-op state. */
  isFailed: boolean;
  testCaseTitle?: string | null;
}

/**
 * AI Code Fix Suggestion panel (US-6.1 / US-6.2 / US-6.3).
 *
 * <ul>
 *   <li>Auto-triggers a generate POST when the page loads, the result is
 *       FAILED, and no suggestion exists yet.</li>
 *   <li>Shows side-by-side diff (US-6.2) + explanation paragraph (US-6.3).</li>
 *   <li>Retry / Accept / Reject / Download patch / Copy snippet actions.</li>
 *   <li>Per the auto-commit invariant nothing here writes to the source repo.</li>
 * </ul>
 */
export function FixSuggestionPanel({ testResultId, isFailed, testCaseTitle }: Props) {
  const queryClient = useQueryClient();
  const [rejectOpen, setRejectOpen] = useState(false);
  const [rejectForm] = Form.useForm<{ rejectedReason: string }>();

  const queryKey = ['fixes', 'latest', testResultId];
  const {
    data: fix,
    isFetching,
    isError,
    error,
    refetch,
  } = useQuery({
    queryKey,
    queryFn: () => fixesApi.latestForTestResult(testResultId),
    enabled: isFailed,
  });

  const generateMutation = useMutation({
    mutationFn: () => fixesApi.generate(testResultId),
    onSuccess: (next) => {
      queryClient.setQueryData(queryKey, next);
    },
    onError: (err) => {
      message.error(err instanceof ApiError ? err.message : 'A4 fix generation failed');
    },
  });

  const decisionMutation = useMutation({
    mutationFn: ({
      id,
      status,
      reason,
    }: {
      id: string;
      status: 'ACCEPTED' | 'REJECTED';
      reason?: string;
    }) =>
      fixesApi.decide(id, {
        status,
        rejectedReason: reason,
      }),
    onSuccess: (updated) => {
      message.success(`Marked as ${updated.status}`);
      queryClient.setQueryData(queryKey, updated);
      setRejectOpen(false);
    },
    onError: (err) => {
      message.error(err instanceof ApiError ? err.message : 'Decision failed');
    },
  });

  // Auto-trigger US-6.1 — once the FE confirms there is no suggestion yet
  // for a FAILED result, fire the AI generation. Guarded by the mutation's
  // own pending flag so we never double-fire.
  useEffect(() => {
    if (!isFailed) return;
    if (isFetching) return;
    if (fix) return;
    if (generateMutation.isPending) return;
    generateMutation.mutate();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isFailed, isFetching, fix?.id]);

  if (!isFailed) {
    return (
      <Alert
        type="success"
        showIcon
        message="No code fix needed"
        description="A4 only runs on FAILED / ERROR results — this one passed."
        style={{ marginBottom: 16 }}
      />
    );
  }

  const isAnalysing = generateMutation.isPending || (isFetching && !fix);

  if (isError && !fix) {
    return (
      <Card title="AI Code Fix Suggestion" style={{ marginBottom: 16 }}>
        <Result
          status="error"
          title="Could not load fix suggestion"
          subTitle={error instanceof ApiError ? error.message : 'Unexpected error'}
          extra={
            <Button icon={<ReloadOutlined />} onClick={() => refetch()}>
              Retry
            </Button>
          }
        />
      </Card>
    );
  }

  if (isAnalysing) {
    return (
      <Card
        title={
          <span>
            <RobotOutlined /> AI Code Fix Suggestion
          </span>
        }
        style={{ marginBottom: 16 }}
      >
        <div style={{ textAlign: 'center', padding: 32 }}>
          <Spin size="large" />
          <Paragraph style={{ marginTop: 16 }}>
            <Text strong>AI is analyzing the failure and source code…</Text>
          </Paragraph>
          <Text type="secondary">
            Agent A4 is reviewing the error trace
            {testCaseTitle ? ` for "${testCaseTitle}"` : ''} and proposing a code change.
          </Text>
        </div>
      </Card>
    );
  }

  if (!fix) {
    // Generation finished with an error already handled by mutation.onError.
    // Show a Retry CTA per US-6.1 AC4 so the user can recover.
    return (
      <Card
        title={
          <span>
            <RobotOutlined /> AI Code Fix Suggestion
          </span>
        }
        style={{ marginBottom: 16 }}
        extra={
          <Button
            type="primary"
            icon={<ReloadOutlined />}
            loading={generateMutation.isPending}
            onClick={() => generateMutation.mutate()}
          >
            Retry analysis
          </Button>
        }
      >
        <Alert
          type="warning"
          showIcon
          message="No suggestion produced yet"
          description="Click Retry analysis to ask Agent A4 again. Token usage tracked under FIX_SUGGESTION_RETRY."
        />
      </Card>
    );
  }

  return (
    <Card
      title={
        <Space>
          <RobotOutlined /> AI Code Fix Suggestion
          {fix.failureCategory && (
            <Tag color={CATEGORY_COLORS[fix.failureCategory]}>{fix.failureCategory}</Tag>
          )}
          <Tag color={STATUS_COLORS[fix.status]}>{fix.status}</Tag>
        </Space>
      }
      extra={
        <Space>
          <Button
            icon={<ReloadOutlined />}
            onClick={() => generateMutation.mutate()}
            loading={generateMutation.isPending}
          >
            Retry analysis
          </Button>
          <Button
            icon={<CopyOutlined />}
            onClick={async () => {
              try {
                await navigator.clipboard.writeText(fix.suggestedCode);
                message.success('Suggested code copied');
              } catch {
                message.error('Clipboard unavailable');
              }
            }}
          >
            Copy code
          </Button>
          <Button
            type="primary"
            icon={<DownloadOutlined />}
            onClick={() =>
              fixesApi.downloadPatch(fix.id).catch((e) =>
                message.error(e instanceof Error ? e.message : 'Download failed'),
              )
            }
          >
            Download patch
          </Button>
        </Space>
      }
      style={{ marginBottom: 16 }}
    >
      {fix.status === 'REJECTED' && fix.rejectedReason && (
        <Alert
          type="warning"
          showIcon
          message="This suggestion was rejected"
          description={fix.rejectedReason}
          style={{ marginBottom: 12 }}
        />
      )}

      <Title level={5} style={{ marginTop: 0 }}>
        Source location
      </Title>
      <Paragraph style={{ marginBottom: 16 }}>
        <Text code>{fix.sourceFilePath}</Text>
        {fix.lineRangeStart != null && fix.lineRangeEnd != null && (
          <Text type="secondary">
            {' '}
            · Line {fix.lineRangeStart}–{fix.lineRangeEnd}
          </Text>
        )}
      </Paragraph>

      <Title level={5}>Diff</Title>
      <div style={{ marginBottom: 16 }}>
        <ReactDiffViewer
          oldValue={fix.originalCode}
          newValue={fix.suggestedCode}
          splitView
          showDiffOnly={false}
          compareMethod={DiffMethod.LINES}
          leftTitle="Current code"
          rightTitle="AI-suggested code"
          styles={{
            variables: {
              light: {
                codeFoldGutterBackground: '#fafafa',
                codeFoldBackground: '#f5f5f5',
              },
            },
            line: { fontSize: 12, lineHeight: '18px' },
          }}
        />
      </div>

      <Title level={5}>Why this fix</Title>
      <Paragraph style={{ marginBottom: 16, whiteSpace: 'pre-wrap' }}>
        {fix.explanation || (
          <Text type="secondary">No explanation provided by the agent.</Text>
        )}
      </Paragraph>

      {fix.status === 'SUGGESTED' && (
        <Space>
          <Button
            type="primary"
            icon={<CheckOutlined />}
            loading={decisionMutation.isPending}
            onClick={() =>
              decisionMutation.mutate({ id: fix.id, status: 'ACCEPTED' })
            }
          >
            Mark applied
          </Button>
          <Button
            danger
            icon={<CloseOutlined />}
            onClick={() => {
              rejectForm.resetFields();
              setRejectOpen(true);
            }}
          >
            Reject
          </Button>
          <Text type="secondary" style={{ fontSize: 12 }}>
            NOVA never auto-commits. Apply the patch yourself, then mark applied so this suggestion
            doesn’t pop up again.
          </Text>
        </Space>
      )}

      <Modal
        title="Reject suggestion"
        open={rejectOpen}
        confirmLoading={decisionMutation.isPending}
        onCancel={() => setRejectOpen(false)}
        onOk={async () => {
          const { rejectedReason } = await rejectForm.validateFields();
          decisionMutation.mutate({ id: fix.id, status: 'REJECTED', reason: rejectedReason });
        }}
        okText="Reject"
        okButtonProps={{ danger: true }}
        destroyOnClose
      >
        <Form form={rejectForm} layout="vertical">
          <Form.Item
            name="rejectedReason"
            label="Reason"
            rules={[{ required: true, message: 'Reason is required' }, { max: 1_000 }]}
          >
            <Input.TextArea rows={4} placeholder="e.g. wrong file, breaks unrelated test, …" />
          </Form.Item>
        </Form>
      </Modal>
    </Card>
  );
}

export function FixSuggestionPanelSkeleton() {
  return (
    <Card title="AI Code Fix Suggestion" style={{ marginBottom: 16 }}>
      <Skeleton active paragraph={{ rows: 6 }} />
    </Card>
  );
}
