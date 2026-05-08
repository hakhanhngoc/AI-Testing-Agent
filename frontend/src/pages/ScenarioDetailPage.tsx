import { useEffect, useState } from 'react';
import {
  Alert,
  Button,
  Card,
  Col,
  Descriptions,
  Form,
  Input,
  Result,
  Row,
  Select,
  Skeleton,
  Space,
  Tag,
  Tooltip,
  Typography,
  message,
} from 'antd';
import {
  ArrowLeftOutlined,
  EditOutlined,
  SaveOutlined,
  CloseOutlined,
  ThunderboltFilled,
  ExperimentOutlined,
  CheckCircleOutlined,
  SendOutlined,
  RollbackOutlined,
  InboxOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';

import { ApiError } from '@/api/client';
import {
  scenariosApi,
  type ScenarioConfidence,
  type ScenarioDetail,
  type ScenarioPriority,
  type ScenarioStatus,
  type ScenarioType,
  type ScenarioUpdateRequest,
} from '@/api/scenarios';
import { testCasesApi } from '@/api/testcases';

const { Title, Text, Paragraph } = Typography;

const STATUS_COLORS: Record<ScenarioStatus, string> = {
  DRAFT: 'default',
  IN_REVIEW: 'gold',
  APPROVED: 'green',
  ARCHIVED: 'red',
};

const TYPE_COLORS: Record<ScenarioType, string> = {
  HAPPY_PATH: 'blue',
  EDGE_CASE: 'purple',
  NEGATIVE: 'volcano',
  BOUNDARY: 'orange',
};

const PRIORITY_COLORS: Record<ScenarioPriority, string> = {
  P0: 'red',
  P1: 'volcano',
  P2: 'blue',
  P3: 'default',
};

const CONFIDENCE_DISPLAY: Record<ScenarioConfidence, { color: string; glyph: string }> = {
  HIGH: { color: 'green', glyph: '●' },
  MEDIUM: { color: 'gold', glyph: '◐' },
  LOW: { color: 'red', glyph: '○' },
};

const STATUS_OPTIONS = [
  { label: 'Draft', value: 'DRAFT' },
  { label: 'In Review', value: 'IN_REVIEW' },
  { label: 'Approved', value: 'APPROVED' },
  { label: 'Archived', value: 'ARCHIVED' },
];
const TYPE_OPTIONS = [
  { label: 'Happy path', value: 'HAPPY_PATH' },
  { label: 'Edge case', value: 'EDGE_CASE' },
  { label: 'Negative', value: 'NEGATIVE' },
  { label: 'Boundary', value: 'BOUNDARY' },
];
const PRIORITY_OPTIONS = [
  { label: 'P0', value: 'P0' },
  { label: 'P1', value: 'P1' },
  { label: 'P2', value: 'P2' },
  { label: 'P3', value: 'P3' },
];

interface FormValues {
  title: string;
  description: string;
  module: string;
  type: ScenarioType;
  priority: ScenarioPriority;
  status: ScenarioStatus;
  sourceFilePath: string;
  sourceFunction: string;
}

function PriorityBadge({ scenario }: { scenario: ScenarioDetail }) {
  const tag = (
    <Tag
      color={PRIORITY_COLORS[scenario.priority]}
      icon={scenario.prioritySource === 'AI' ? <ThunderboltFilled /> : undefined}
    >
      {scenario.priority}
    </Tag>
  );
  if (scenario.prioritySource !== 'AI' || !scenario.prioritySignals?.length) return tag;

  return (
    <Tooltip
      title={
        <div>
          <div style={{ marginBottom: 4 }}>AI-assigned priority based on:</div>
          <ul style={{ margin: 0, paddingLeft: 18 }}>
            {scenario.prioritySignals.map((s) => (
              <li key={s}>{s}</li>
            ))}
          </ul>
        </div>
      }
    >
      {tag}
    </Tooltip>
  );
}

function ConfidenceBadge({ scenario }: { scenario: ScenarioDetail }) {
  if (scenario.generatedBy !== 'AI' || !scenario.confidence) return <Text type="secondary">—</Text>;
  const disp = CONFIDENCE_DISPLAY[scenario.confidence];
  return (
    <Tag color={disp.color}>
      {disp.glyph} {scenario.confidence}
    </Tag>
  );
}

function GenerationQualityNote({ scenario }: { scenario: ScenarioDetail }) {
  // Per US-3.6 AC(5): shown only for AI-generated rows, never for manual.
  if (scenario.generatedBy !== 'AI' || !scenario.confidenceReason) return null;
  return (
    <Alert
      type="info"
      showIcon
      message="Generation Quality Note"
      description={scenario.confidenceReason}
      style={{ marginBottom: 16 }}
    />
  );
}

function ReadView({ scenario }: { scenario: ScenarioDetail }) {
  return (
    <Row gutter={24}>
      <Col xs={24} lg={14}>
        <Card size="small" title="Description" style={{ marginBottom: 16 }}>
          {scenario.description ? (
            <Paragraph style={{ whiteSpace: 'pre-wrap', marginBottom: 0 }}>
              {scenario.description}
            </Paragraph>
          ) : (
            <Text type="secondary">No description</Text>
          )}
        </Card>

        <Card size="small" title="Source reference">
          <Descriptions column={1} size="small">
            <Descriptions.Item label="File">
              {scenario.sourceFilePath ? (
                <Text code>{scenario.sourceFilePath}</Text>
              ) : (
                <Text type="secondary">—</Text>
              )}
            </Descriptions.Item>
            <Descriptions.Item label="Function / Component">
              {scenario.sourceFunction ? (
                <Text code>{scenario.sourceFunction}</Text>
              ) : (
                <Text type="secondary">—</Text>
              )}
            </Descriptions.Item>
          </Descriptions>
        </Card>
      </Col>

      <Col xs={24} lg={10}>
        <Card size="small" title="Metadata">
          <Descriptions column={1} size="small">
            <Descriptions.Item label="Module">
              {scenario.module ?? <Text type="secondary">—</Text>}
            </Descriptions.Item>
            <Descriptions.Item label="Type">
              <Tag color={TYPE_COLORS[scenario.type]}>{scenario.type.replace('_', ' ')}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="Priority">
              <PriorityBadge scenario={scenario} />
            </Descriptions.Item>
            <Descriptions.Item label="Status">
              <Tag color={STATUS_COLORS[scenario.status]}>{scenario.status.replace('_', ' ')}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="Confidence">
              <ConfidenceBadge scenario={scenario} />
            </Descriptions.Item>
            <Descriptions.Item label="Generated by">
              {scenario.generatedBy === 'AI' ? (
                <Tag color="geekblue">AI</Tag>
              ) : (
                <Tag>Manual</Tag>
              )}
            </Descriptions.Item>
            <Descriptions.Item label="Version">v{scenario.version}</Descriptions.Item>
            <Descriptions.Item label="Created">
              {new Date(scenario.createdAt).toLocaleString()}
            </Descriptions.Item>
            <Descriptions.Item label="Updated">
              {new Date(scenario.updatedAt).toLocaleString()}
            </Descriptions.Item>
          </Descriptions>
        </Card>
      </Col>
    </Row>
  );
}

function EditView({
  form,
  scenario,
}: {
  form: ReturnType<typeof Form.useForm<FormValues>>[0];
  scenario: ScenarioDetail;
}) {
  return (
    <Form form={form} layout="vertical" requiredMark="optional">
      <Row gutter={24}>
        <Col xs={24} lg={14}>
          <Card size="small" title="Content" style={{ marginBottom: 16 }}>
            <Form.Item
              name="title"
              label="Title"
              rules={[{ required: true, message: 'Title is required' }, { max: 500 }]}
            >
              <Input />
            </Form.Item>
            <Form.Item name="description" label="Description" rules={[{ max: 10_000 }]}>
              <Input.TextArea rows={6} />
            </Form.Item>
          </Card>

          <Card size="small" title="Source reference">
            <Form.Item name="sourceFilePath" label="File" rules={[{ max: 500 }]}>
              <Input placeholder="src/main/java/…" />
            </Form.Item>
            <Form.Item name="sourceFunction" label="Function / Component" rules={[{ max: 200 }]}>
              <Input />
            </Form.Item>
          </Card>
        </Col>

        <Col xs={24} lg={10}>
          <Card size="small" title="Metadata">
            <Form.Item name="module" label="Module" rules={[{ max: 200 }]}>
              <Input />
            </Form.Item>
            <Form.Item name="type" label="Type" rules={[{ required: true }]}>
              <Select options={TYPE_OPTIONS} />
            </Form.Item>
            <Form.Item name="priority" label="Priority" rules={[{ required: true }]}>
              <Select
                options={PRIORITY_OPTIONS}
                suffixIcon={
                  scenario.prioritySource === 'AI' ? (
                    <Tooltip title="Currently AI-assigned. Saving a different priority marks it as user-set.">
                      <ThunderboltFilled />
                    </Tooltip>
                  ) : undefined
                }
              />
            </Form.Item>
            <Form.Item name="status" label="Status" rules={[{ required: true }]}>
              <Select options={STATUS_OPTIONS} />
            </Form.Item>
          </Card>
        </Col>
      </Row>
    </Form>
  );
}

export default function ScenarioDetailPage() {
  const { id = '' } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState(false);
  const [form] = Form.useForm<FormValues>();

  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['scenario', id],
    queryFn: () => scenariosApi.get(id),
    enabled: !!id,
  });

  useEffect(() => {
    if (data && editing) {
      form.setFieldsValue({
        title: data.title,
        description: data.description ?? '',
        module: data.module ?? '',
        type: data.type,
        priority: data.priority,
        status: data.status,
        sourceFilePath: data.sourceFilePath ?? '',
        sourceFunction: data.sourceFunction ?? '',
      });
    }
  }, [editing, data, form]);

  const updateMutation = useMutation({
    mutationFn: (patch: ScenarioUpdateRequest) => scenariosApi.update(id, patch),
    onSuccess: (updated) => {
      message.success('Scenario saved');
      queryClient.setQueryData(['scenario', id], updated);
      queryClient.invalidateQueries({ queryKey: ['scenarios'] });
      setEditing(false);
    },
    onError: (err) => {
      message.error(err instanceof ApiError ? err.message : 'Save failed');
    },
  });

  const generateTestCasesMutation = useMutation({
    mutationFn: () => testCasesApi.generate(id),
    onSuccess: (res) => {
      queryClient.invalidateQueries({ queryKey: ['testcases'] });
      queryClient.invalidateQueries({ queryKey: ['usage'] });
      message.success(
        `Generated ${res.testCasesCreated} test case(s)` +
          (res.droppedInvalid > 0 ? ` · ${res.droppedInvalid} dropped (invalid)` : ''),
      );
      navigate(`/testcases?scenarioId=${id}`);
    },
    onError: (err) => {
      const msg = err instanceof ApiError ? err.message : 'Generation failed';
      message.error(msg);
    },
  });

  async function onSave() {
    const values = await form.validateFields();
    // Compose a true partial: skip fields identical to current so we don't thrash version/title_hash.
    const patch: ScenarioUpdateRequest = {};
    if (!data) return;
    if (values.title.trim() !== data.title) patch.title = values.title.trim();
    if ((values.description ?? '') !== (data.description ?? '')) patch.description = values.description;
    if ((values.module ?? '') !== (data.module ?? '')) patch.module = values.module;
    if (values.type !== data.type) patch.type = values.type;
    if (values.priority !== data.priority) patch.priority = values.priority;
    if (values.status !== data.status) patch.status = values.status;
    if ((values.sourceFilePath ?? '') !== (data.sourceFilePath ?? ''))
      patch.sourceFilePath = values.sourceFilePath;
    if ((values.sourceFunction ?? '') !== (data.sourceFunction ?? ''))
      patch.sourceFunction = values.sourceFunction;

    if (Object.keys(patch).length === 0) {
      message.info('No changes to save');
      setEditing(false);
      return;
    }
    updateMutation.mutate(patch);
  }

  if (isLoading) {
    return (
      <div style={{ padding: 24 }}>
        <Skeleton active paragraph={{ rows: 8 }} />
      </div>
    );
  }

  if (isError || !data) {
    const status = error instanceof ApiError ? error.status : 500;
    return (
      <Result
        status={status === 404 ? '404' : 'error'}
        title={status === 404 ? 'Scenario not found' : 'Failed to load scenario'}
        subTitle={error instanceof ApiError ? error.message : 'Try reloading the page.'}
        extra={
          <Button type="primary" onClick={() => navigate('/scenarios')}>
            Back to list
          </Button>
        }
      />
    );
  }

  return (
    <div style={{ padding: 24 }}>
      <div style={{ display: 'flex', alignItems: 'center', marginBottom: 16, gap: 12 }}>
        <Button icon={<ArrowLeftOutlined />} onClick={() => navigate('/scenarios')}>
          Back
        </Button>
        <Title level={3} style={{ margin: 0, flex: 1 }}>
          {data.title}
        </Title>
        {editing ? (
          <Space>
            <Button
              icon={<SaveOutlined />}
              type="primary"
              loading={updateMutation.isPending}
              onClick={onSave}
            >
              Save
            </Button>
            <Button
              icon={<CloseOutlined />}
              onClick={() => setEditing(false)}
              disabled={updateMutation.isPending}
            >
              Cancel
            </Button>
          </Space>
        ) : (
          <Space wrap>
            {/* US-1.7 — quick-action status transitions */}
            {data.status === 'DRAFT' && (
              <Button
                icon={<SendOutlined />}
                loading={updateMutation.isPending}
                onClick={() => updateMutation.mutate({ status: 'IN_REVIEW' })}
              >
                Submit for review
              </Button>
            )}
            {data.status === 'IN_REVIEW' && (
              <>
                <Button
                  icon={<RollbackOutlined />}
                  loading={updateMutation.isPending}
                  onClick={() => updateMutation.mutate({ status: 'DRAFT' })}
                >
                  Send back to Draft
                </Button>
                <Button
                  type="primary"
                  icon={<CheckCircleOutlined />}
                  loading={updateMutation.isPending}
                  onClick={() => updateMutation.mutate({ status: 'APPROVED' })}
                >
                  Approve
                </Button>
              </>
            )}
            {data.status === 'APPROVED' && (
              <Button
                icon={<RollbackOutlined />}
                loading={updateMutation.isPending}
                onClick={() => updateMutation.mutate({ status: 'IN_REVIEW' })}
              >
                Re-review
              </Button>
            )}
            {data.status === 'ARCHIVED' && (
              <Button
                icon={<RollbackOutlined />}
                loading={updateMutation.isPending}
                onClick={() => updateMutation.mutate({ status: 'DRAFT' })}
              >
                Restore to Draft
              </Button>
            )}
            {data.status !== 'ARCHIVED' && (
              <Button
                icon={<InboxOutlined />}
                loading={updateMutation.isPending}
                onClick={() => updateMutation.mutate({ status: 'ARCHIVED' })}
              >
                Archive
              </Button>
            )}

            <Tooltip
              title={
                data.status === 'APPROVED'
                  ? 'Generate test cases from this scenario via Agent A2'
                  : 'Only Approved scenarios can generate test cases. Edit and set status to APPROVED first.'
              }
            >
              <Button
                icon={<ExperimentOutlined />}
                disabled={data.status !== 'APPROVED'}
                loading={generateTestCasesMutation.isPending}
                onClick={() => generateTestCasesMutation.mutate()}
              >
                Generate test cases
              </Button>
            </Tooltip>
            <Button icon={<EditOutlined />} onClick={() => setEditing(true)}>
              Edit
            </Button>
          </Space>
        )}
      </div>

      <GenerationQualityNote scenario={data} />

      {editing ? <EditView form={form} scenario={data} /> : <ReadView scenario={data} />}
    </div>
  );
}
