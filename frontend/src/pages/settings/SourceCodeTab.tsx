import { useState } from 'react';
import {
  Alert,
  Button,
  Card,
  Descriptions,
  Form,
  Input,
  Modal,
  Space,
  Statistic,
  Tag,
  Typography,
  Upload,
  message,
} from 'antd';
import { InboxOutlined, ReloadOutlined, ThunderboltOutlined } from '@ant-design/icons';
import type { UploadFile, UploadProps } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';

import { ApiError } from '@/api/client';
import { scenariosApi, type ScenarioGenerateResponse } from '@/api/scenarios';
import {
  sourceApi,
  type UploadResponse,
  type UploadedSourceInfo,
} from '@/api/source';

const { Dragger } = Upload;
const { Text, Title } = Typography;
const MAX_FILE_BYTES = 100 * 1024 * 1024;

function formatBytes(n: number): string {
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / 1024 / 1024).toFixed(1)} MB`;
}

function CurrentUploadCard({ source }: { source: UploadedSourceInfo }) {
  return (
    <Card size="small" title="Current source package" style={{ marginBottom: 24 }}>
      <Descriptions column={1} size="small">
        <Descriptions.Item label="Filename">
          <Text code>{source.filename}</Text>
        </Descriptions.Item>
        <Descriptions.Item label="Size">{formatBytes(source.fileSizeBytes)}</Descriptions.Item>
        <Descriptions.Item label="Source root">
          <Text code>{source.sourceRootPath}</Text>
        </Descriptions.Item>
        <Descriptions.Item label="Source files detected">
          <Tag color="blue">{source.fileCount ?? 0} files</Tag>
        </Descriptions.Item>
        <Descriptions.Item label="Uploaded">
          {new Date(source.uploadedAt).toLocaleString()}
        </Descriptions.Item>
      </Descriptions>
    </Card>
  );
}

function UploadResultAlert({ result }: { result: UploadResponse }) {
  if (!result.sourceRootPathExists) {
    return (
      <Alert
        type="warning"
        showIcon
        style={{ marginTop: 16 }}
        message="Source root path not found"
        description={
          <>
            <Text>
              The path you specified does not match any entries in the archive. The upload was saved
              but A1 will not be able to analyze any code. Correct the path and re-upload, or
              inspect the ZIP structure.
            </Text>
            <div style={{ marginTop: 8 }}>
              Archive contains <Tag>{result.totalEntries}</Tag> entries total.
            </div>
          </>
        }
      />
    );
  }
  return (
    <Alert
      type="success"
      showIcon
      style={{ marginTop: 16 }}
      message={`Path found · ${result.sourceFileCount} source file(s) detected`}
      description={
        result.detectedModules.length > 0 ? (
          <Space wrap>
            <Text type="secondary">Detected modules:</Text>
            {result.detectedModules.slice(0, 20).map((m) => (
              <Tag key={m}>{m}</Tag>
            ))}
            {result.detectedModules.length > 20 && (
              <Text type="secondary">+{result.detectedModules.length - 20} more</Text>
            )}
          </Space>
        ) : null
      }
    />
  );
}

export default function SourceCodeTab() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [form] = Form.useForm<{ sourceRootPath: string }>();
  const [fileList, setFileList] = useState<UploadFile[]>([]);
  const [lastResult, setLastResult] = useState<UploadResponse | null>(null);
  const [generateResult, setGenerateResult] = useState<ScenarioGenerateResponse | null>(null);

  const { data: current, isLoading: currentLoading } = useQuery({
    queryKey: ['source', 'current'],
    queryFn: sourceApi.getCurrent,
  });

  const uploadMutation = useMutation({
    mutationFn: ({ file, sourceRootPath }: { file: File; sourceRootPath: string }) =>
      sourceApi.upload(file, sourceRootPath),
    onSuccess: (res) => {
      setLastResult(res);
      setFileList([]);
      form.resetFields(['sourceRootPath']);
      queryClient.invalidateQueries({ queryKey: ['source', 'current'] });
      if (res.sourceRootPathExists) {
        message.success(`Uploaded — ${res.sourceFileCount} source files detected`);
      } else {
        message.warning('Uploaded but source root path not found');
      }
    },
    onError: (err) => {
      const msg = err instanceof ApiError ? err.message : 'Upload failed';
      message.error(msg);
    },
  });

  const generateMutation = useMutation({
    mutationFn: (sourceUploadId: string) => scenariosApi.generate({ sourceUploadId }),
    onSuccess: (res) => {
      setGenerateResult(res);
      queryClient.invalidateQueries({ queryKey: ['scenarios'] });
      queryClient.invalidateQueries({ queryKey: ['usage'] });
      message.success(`Generated ${res.scenariosCreated} scenarios`);
    },
    onError: (err) => {
      const msg = err instanceof ApiError ? err.message : 'Generation failed';
      message.error(msg);
    },
  });

  const dragProps: UploadProps = {
    multiple: false,
    maxCount: 1,
    fileList,
    accept: '.zip',
    beforeUpload: (file) => {
      if (!file.name.toLowerCase().endsWith('.zip')) {
        message.error('Only .zip files are accepted');
        return Upload.LIST_IGNORE;
      }
      if (file.size > MAX_FILE_BYTES) {
        message.error('File exceeds the 100 MB limit');
        return Upload.LIST_IGNORE;
      }
      setFileList([
        {
          uid: '-1',
          name: file.name,
          status: 'done',
          originFileObj: file as never,
        } as UploadFile,
      ]);
      return false; // prevent auto-upload
    },
    onRemove: () => {
      setFileList([]);
      return true;
    },
  };

  async function onSubmit() {
    const values = await form.validateFields();
    if (fileList.length === 0 || !fileList[0].originFileObj) {
      message.error('Please select a ZIP file');
      return;
    }
    uploadMutation.mutate({
      file: fileList[0].originFileObj as File,
      sourceRootPath: values.sourceRootPath,
    });
  }

  return (
    <div>
      <Title level={4} style={{ marginBottom: 4 }}>
        Source code upload (US-7.3)
      </Title>
      <Text type="secondary">
        Upload a ZIP archive of the target project. AI Agent A1 reads this for scenario generation.
        PoC limitation: ZIP only, 100 MB max. Live Git integration is Phase 2.
      </Text>

      <div style={{ height: 24 }} />

      {!currentLoading && current && (
        <>
          <CurrentUploadCard source={current} />
          <Card
            size="small"
            title="Generate scenarios (A1 → A2 mock pipeline)"
            style={{ marginBottom: 24 }}
          >
            <Space direction="vertical" size={8} style={{ width: '100%' }}>
              <Text type="secondary">
                Runs Agent A1 (Source Code Analyzer) then Agent A2 (Scenario Generator) against the
                uploaded archive. Both use the mock LLM provider in Sprint 1 — zero token cost —
                but token audit rows are still written so the Usage dashboard works end-to-end.
              </Text>
              <Button
                type="primary"
                icon={<ThunderboltOutlined />}
                loading={generateMutation.isPending}
                disabled={current.fileCount === 0}
                onClick={() => generateMutation.mutate(current.id)}
              >
                Generate scenarios from this source
              </Button>
            </Space>
          </Card>
        </>
      )}

      <Modal
        open={generateResult != null}
        title="Scenarios generated"
        onCancel={() => setGenerateResult(null)}
        footer={[
          <Button key="usage" onClick={() => navigate(`/settings/usage`)}>
            View usage
          </Button>,
          <Button
            key="scenarios"
            type="primary"
            onClick={() => {
              setGenerateResult(null);
              navigate('/scenarios');
            }}
          >
            Open Scenarios
          </Button>,
        ]}
      >
        {generateResult && (
          <Space direction="vertical" size={12} style={{ width: '100%' }}>
            <Space size="large">
              <Statistic title="Scenarios created" value={generateResult.scenariosCreated} />
              <Statistic title="Modules" value={generateResult.codeMap.moduleCount} />
              <Statistic title="Endpoints" value={generateResult.codeMap.endpointCount} />
              <Statistic title="Components" value={generateResult.codeMap.componentCount} />
            </Space>
            {generateResult.codeMap.mock && (
              <Alert
                type="info"
                showIcon
                message="Mock LLM"
                description="Output came from ai-agents/mocks/fixtures/. Token audit rows are recorded in llm_audit so the Usage drill-down shows the A1 + A2 call hierarchy."
              />
            )}
            <Text type="secondary" style={{ fontSize: 12 }}>
              Action id: <Text code>{generateResult.userActionId}</Text>
            </Text>
          </Space>
        )}
      </Modal>

      <Form form={form} layout="vertical" onFinish={onSubmit}>
        <Form.Item label="Archive">
          <Dragger {...dragProps}>
            <p className="ant-upload-drag-icon">
              <InboxOutlined />
            </p>
            <p className="ant-upload-text">Click or drag a .zip file to upload</p>
            <p className="ant-upload-hint">
              Max 100 MB. Typical folders like <Text code>node_modules</Text>,{' '}
              <Text code>target</Text>, <Text code>build</Text> are skipped during analysis.
            </p>
          </Dragger>
        </Form.Item>

        <Form.Item
          name="sourceRootPath"
          label="Source root path"
          tooltip="The relative path inside the archive where source files live, e.g. src/main/java"
          rules={[{ required: true, message: 'Source root path is required' }]}
          initialValue="src/main/java"
        >
          <Input placeholder="src/main/java" />
        </Form.Item>

        <Form.Item>
          <Space>
            <Button
              type="primary"
              htmlType="submit"
              loading={uploadMutation.isPending}
              disabled={fileList.length === 0}
              icon={<ReloadOutlined />}
            >
              {current ? 'Replace source package' : 'Upload'}
            </Button>
          </Space>
        </Form.Item>
      </Form>

      {lastResult && <UploadResultAlert result={lastResult} />}
    </div>
  );
}
