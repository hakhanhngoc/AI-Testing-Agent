import { useEffect, useState } from 'react';
import {
  Alert,
  Button,
  Form,
  Input,
  InputNumber,
  Space,
  Typography,
  message,
} from 'antd';
import { FolderOpenOutlined, LinkOutlined, SaveOutlined } from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import { ApiError } from '@/api/client';
import { settingsApi, type RunnerConfig } from '@/api/settings';

const { Text, Title, Paragraph } = Typography;

const HTTPS_PATTERN = /^https:\/\/.+/;

export default function RunnerConfigTab() {
  const queryClient = useQueryClient();
  const [form] = Form.useForm<RunnerConfig>();
  const [dirty, setDirty] = useState(false);

  const { data: config, isLoading } = useQuery({
    queryKey: ['settings', 'runner'],
    queryFn: settingsApi.getRunner,
  });

  useEffect(() => {
    if (config) {
      form.setFieldsValue({
        maxConcurrentRuns: config.maxConcurrentRuns,
        outputDirectory: config.outputDirectory,
        webhookUrl: config.webhookUrl ?? '',
      });
      setDirty(false);
    }
  }, [config, form]);

  const updateMutation = useMutation({
    mutationFn: (body: RunnerConfig) => settingsApi.updateRunner(body),
    onSuccess: () => {
      message.success('Runner config saved');
      queryClient.invalidateQueries({ queryKey: ['settings', 'runner'] });
      setDirty(false);
    },
    onError: (err) => {
      message.error(err instanceof ApiError ? err.message : 'Save failed');
    },
  });

  async function onSubmit() {
    const values = await form.validateFields();
    updateMutation.mutate({
      ...values,
      webhookUrl: values.webhookUrl?.toString().trim() || null,
    });
  }

  return (
    <div style={{ maxWidth: 720 }}>
      <Title level={4} style={{ marginBottom: 4 }}>
        Playwright runner configuration (US-7.6)
      </Title>
      <Paragraph type="secondary" style={{ marginBottom: 24 }}>
        Infrastructure-level parameters for the Playwright runner service. Per-test settings
        (browser, viewport, timeouts) live under Test Environment — Sprint 3.
      </Paragraph>

      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 24 }}
        message="Runner still scaffolded"
        description="The Node.js Playwright runner starts with stub endpoints — these settings are persisted but will only take effect once the runner reads them in Sprint 3 (US-4.4)."
      />

      <Form
        form={form}
        layout="vertical"
        disabled={isLoading}
        onValuesChange={() => setDirty(true)}
        onFinish={onSubmit}
      >
        <Form.Item
          name="maxConcurrentRuns"
          label="Max concurrent runs"
          tooltip="How many Playwright test executions can run in parallel (1–10)"
          rules={[
            { required: true, message: 'Required' },
            { type: 'integer', min: 1, max: 10, message: 'Must be an integer 1–10' },
          ]}
        >
          <InputNumber min={1} max={10} style={{ width: 160 }} />
        </Form.Item>

        <Form.Item
          name="outputDirectory"
          label="Output directory"
          tooltip="Absolute path where logs, screenshots, and traces are written. MinIO is the primary artifact store; this is a local staging path."
          rules={[
            { required: true, message: 'Output directory is required' },
            { max: 500 },
          ]}
        >
          <Input
            prefix={<FolderOpenOutlined />}
            placeholder="/var/lib/nova/runner"
          />
        </Form.Item>

        <Form.Item
          name="webhookUrl"
          label="Completion webhook URL (optional)"
          tooltip="If set, the runner POSTs a run-summary JSON to this URL on each run completion. Must start with https://."
          rules={[
            {
              validator: (_, value?: string) => {
                if (!value || !value.trim()) return Promise.resolve();
                return HTTPS_PATTERN.test(value.trim())
                  ? Promise.resolve()
                  : Promise.reject(new Error('Webhook URL must start with https://'));
              },
            },
            { max: 500 },
          ]}
        >
          <Input prefix={<LinkOutlined />} placeholder="https://example.com/nova/webhook" />
        </Form.Item>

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
          {dirty && <Text type="warning" style={{ fontSize: 12 }}>Unsaved changes</Text>}
        </Space>
      </Form>
    </div>
  );
}
