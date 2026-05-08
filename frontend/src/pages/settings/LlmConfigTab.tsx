import { useEffect, useState } from 'react';
import {
  Alert,
  Button,
  Card,
  Form,
  InputNumber,
  Select,
  Space,
  Table,
  Tag,
  Typography,
  message,
} from 'antd';
import { CheckCircleOutlined, CloseCircleOutlined, ExperimentOutlined, SaveOutlined } from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import { ApiError } from '@/api/client';
import {
  AGENT_LABELS,
  AGENT_ORDER,
  settingsApi,
  type LlmAgentConfig,
  type LlmConfig,
  type LlmProvider,
  type TestLlmResponse,
} from '@/api/settings';

const { Text, Title } = Typography;

const PROVIDER_OPTIONS: Array<{ value: LlmProvider; label: string }> = [
  { value: 'ANTHROPIC', label: 'Anthropic (Claude)' },
  { value: 'GOOGLE_VERTEX', label: 'Google Vertex (Gemini)' },
  { value: 'MOCK', label: 'Mock (Sprint 1 dev)' },
];

type AgentFormValue = LlmAgentConfig;

interface FormValues {
  agents: Record<string, AgentFormValue>;
}

function ProviderStatusStrip({ statuses }: { statuses: LlmConfig['providerStatus'] }) {
  return (
    <Card size="small" style={{ marginBottom: 16 }}>
      <Space wrap>
        <Text strong>Provider credentials:</Text>
        {Object.entries(statuses).map(([name, s]) => (
          <Tag
            key={name}
            icon={s.configured ? <CheckCircleOutlined /> : <CloseCircleOutlined />}
            color={s.configured ? 'green' : 'default'}
            title={s.detail}
          >
            {name}
          </Tag>
        ))}
      </Space>
      <div style={{ marginTop: 6 }}>
        <Text type="secondary" style={{ fontSize: 12 }}>
          API keys are injected via env vars (ANTHROPIC_API_KEY, GOOGLE_VERTEX_PROJECT_ID) — they
          never round-trip through this form.
        </Text>
      </div>
    </Card>
  );
}

function TestResultTag({ result }: { result: TestLlmResponse | undefined }) {
  if (!result) return null;
  if (result.success) {
    return (
      <Tag color="green" icon={<CheckCircleOutlined />}>
        {result.provider}:{result.model} · {result.durationMs}ms · in {result.inputTokens} / out{' '}
        {result.outputTokens}
      </Tag>
    );
  }
  return (
    <Tag color="red" icon={<CloseCircleOutlined />} title={result.errorMessage ?? undefined}>
      {result.errorCode ?? 'failed'}
    </Tag>
  );
}

export default function LlmConfigTab() {
  const queryClient = useQueryClient();
  const [form] = Form.useForm<FormValues>();
  const [dirty, setDirty] = useState(false);
  const [testResults, setTestResults] = useState<Record<string, TestLlmResponse>>({});

  const { data: config, isLoading } = useQuery({
    queryKey: ['settings', 'llm'],
    queryFn: settingsApi.getLlm,
  });

  useEffect(() => {
    if (config) {
      form.setFieldsValue({ agents: { ...config.agents } });
      setDirty(false);
    }
  }, [config, form]);

  const updateMutation = useMutation({
    mutationFn: (body: { agents: Record<string, LlmAgentConfig> }) => settingsApi.updateLlm(body),
    onSuccess: () => {
      message.success('LLM config saved');
      queryClient.invalidateQueries({ queryKey: ['settings', 'llm'] });
      setDirty(false);
    },
    onError: (err) => {
      message.error(err instanceof ApiError ? err.message : 'Save failed');
    },
  });

  const testMutation = useMutation({
    mutationFn: (agent: string) => settingsApi.testLlm(agent),
    onSuccess: (res, agent) => {
      setTestResults((prev) => ({ ...prev, [agent]: res }));
      if (res.success) message.success(`${agent}: ${res.provider}/${res.model} reachable`);
      else message.error(`${agent} test failed: ${res.errorMessage ?? res.errorCode}`);
    },
  });

  async function onSubmit() {
    const values = await form.validateFields();
    updateMutation.mutate({ agents: values.agents });
  }

  const dataSource = AGENT_ORDER.map((agent) => ({ key: agent, agent }));
  const mockOnly = config
    ? Object.values(config.agents).every((a) => a.provider === 'MOCK')
    : true;

  return (
    <div>
      <Title level={4} style={{ marginBottom: 4 }}>
        LLM provider configuration (US-7.4)
      </Title>
      <Text type="secondary">
        Per-agent provider + model. Tiered strategy per NOVA_EXECUTION_PLAN.md §2.6: A1 long context
        on Gemini, A2/A3 structured output on Claude Sonnet, A4 cheap fixes on Haiku. For Sprint 1
        every agent defaults to Mock.
      </Text>

      <div style={{ height: 16 }} />

      {mockOnly && (
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 16 }}
          message="All agents are in Mock mode"
          description="LLM responses come from ai-agents/src/nova_agents/mocks/fixtures/. Cost is $0. Flip any agent to a real provider once the corresponding API key is set."
        />
      )}

      {config && <ProviderStatusStrip statuses={config.providerStatus} />}

      <Form
        form={form}
        onValuesChange={() => setDirty(true)}
        onFinish={onSubmit}
        component="div"
      >
        <Table
          loading={isLoading}
          dataSource={dataSource}
          pagination={false}
          size="middle"
          rowKey="key"
          columns={[
            {
              title: 'Agent',
              dataIndex: 'agent',
              width: 240,
              render: (agent: string) => (
                <div>
                  <div style={{ fontWeight: 500 }}>{AGENT_LABELS[agent] ?? agent}</div>
                  <Text type="secondary" style={{ fontSize: 12 }}>
                    {agent}
                  </Text>
                </div>
              ),
            },
            {
              title: 'Provider',
              width: 180,
              render: (_: unknown, row) => (
                <Form.Item
                  name={['agents', row.agent, 'provider']}
                  rules={[{ required: true, message: 'Required' }]}
                  style={{ margin: 0 }}
                >
                  <Select options={PROVIDER_OPTIONS} style={{ width: '100%' }} />
                </Form.Item>
              ),
            },
            {
              title: 'Model',
              render: (_: unknown, row) => (
                <Form.Item
                  name={['agents', row.agent, 'model']}
                  rules={[{ required: true, message: 'Required' }]}
                  style={{ margin: 0 }}
                >
                  <Select
                    mode="tags"
                    maxCount={1}
                    placeholder="e.g. claude-sonnet-4-6"
                    style={{ width: '100%' }}
                  />
                </Form.Item>
              ),
            },
            {
              title: 'Temp',
              width: 90,
              render: (_: unknown, row) => (
                <Form.Item
                  name={['agents', row.agent, 'temperature']}
                  rules={[{ required: true }, { type: 'number', min: 0, max: 2 }]}
                  style={{ margin: 0 }}
                >
                  <InputNumber min={0} max={2} step={0.1} style={{ width: '100%' }} />
                </Form.Item>
              ),
            },
            {
              title: 'Max out tokens',
              width: 140,
              render: (_: unknown, row) => (
                <Form.Item
                  name={['agents', row.agent, 'maxOutputTokens']}
                  rules={[{ required: true }, { type: 'integer', min: 100, max: 64_000 }]}
                  style={{ margin: 0 }}
                >
                  <InputNumber min={100} max={64_000} step={100} style={{ width: '100%' }} />
                </Form.Item>
              ),
            },
            {
              title: 'Timeout (s)',
              width: 110,
              render: (_: unknown, row) => (
                <Form.Item
                  name={['agents', row.agent, 'timeoutSeconds']}
                  rules={[{ required: true }, { type: 'integer', min: 10, max: 600 }]}
                  style={{ margin: 0 }}
                >
                  <InputNumber min={10} max={600} step={10} style={{ width: '100%' }} />
                </Form.Item>
              ),
            },
            {
              title: 'Test',
              width: 280,
              render: (_: unknown, row) => (
                <Space direction="vertical" size={4} style={{ width: '100%' }}>
                  <Button
                    size="small"
                    icon={<ExperimentOutlined />}
                    loading={
                      testMutation.isPending && testMutation.variables === row.agent
                    }
                    disabled={dirty}
                    onClick={() => testMutation.mutate(row.agent)}
                  >
                    Test LLM
                  </Button>
                  <TestResultTag result={testResults[row.agent]} />
                </Space>
              ),
            },
          ]}
        />

        <div style={{ marginTop: 16 }}>
          <Space>
            <Button
              type="primary"
              icon={<SaveOutlined />}
              onClick={onSubmit}
              loading={updateMutation.isPending}
              disabled={!dirty}
            >
              Save changes
            </Button>
            {dirty && (
              <Text type="warning" style={{ fontSize: 12 }}>
                Save before running [Test LLM] to use the latest values.
              </Text>
            )}
          </Space>
        </div>
      </Form>
    </div>
  );
}
