import { useMemo, useState } from 'react';
import {
  Alert,
  Button,
  Empty,
  Form,
  Input,
  Modal,
  Select,
  Space,
  Statistic,
  Table,
  Tag,
  Timeline,
  Tooltip,
  Typography,
  message,
} from 'antd';
import {
  FileAddOutlined,
  PlayCircleOutlined,
  ReloadOutlined,
  ThunderboltFilled,
} from '@ant-design/icons';
import type { TablePaginationConfig, TableProps } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';

import { ApiError } from '@/api/client';
import { pipelineApi, type FullPipelineResponse } from '@/api/pipeline';
import { sourceApi } from '@/api/source';
import {
  scenariosApi,
  type GeneratedBy,
  type ScenarioConfidence,
  type ScenarioGenerateResponse,
  type ScenarioListQuery,
  type ScenarioPriority,
  type ScenarioStatus,
  type ScenarioSummary,
  type ScenarioType,
} from '@/api/scenarios';

const PIPELINE_BASE_URL_KEY = 'nova.pipeline.lastBaseUrl';

const { Title, Text } = Typography;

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

const STATUS_OPTIONS: Array<{ label: string; value: ScenarioStatus }> = [
  { label: 'Draft', value: 'DRAFT' },
  { label: 'In Review', value: 'IN_REVIEW' },
  { label: 'Approved', value: 'APPROVED' },
  { label: 'Archived', value: 'ARCHIVED' },
];

const TYPE_OPTIONS: Array<{ label: string; value: ScenarioType }> = [
  { label: 'Happy path', value: 'HAPPY_PATH' },
  { label: 'Edge case', value: 'EDGE_CASE' },
  { label: 'Negative', value: 'NEGATIVE' },
  { label: 'Boundary', value: 'BOUNDARY' },
];

const GENERATED_BY_OPTIONS: Array<{ label: string; value: GeneratedBy }> = [
  { label: 'AI', value: 'AI' },
  { label: 'Manual', value: 'MANUAL' },
];

interface Filters {
  module?: string;
  search?: string;
  status?: ScenarioStatus[];
  type?: ScenarioType[];
  generatedBy?: GeneratedBy;
  page: number;
  size: number;
}

const DEFAULT_FILTERS: Filters = { page: 0, size: 20 };

export default function ScenariosPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [filters, setFilters] = useState<Filters>(DEFAULT_FILTERS);
  const [generateModalOpen, setGenerateModalOpen] = useState(false);
  const [generateResult, setGenerateResult] = useState<ScenarioGenerateResponse | null>(null);
  const [pipelineModalOpen, setPipelineModalOpen] = useState(false);
  const [pipelineResult, setPipelineResult] = useState<FullPipelineResponse | null>(null);
  const [pipelineForm] = Form.useForm<{ baseUrl: string }>();

  const query: ScenarioListQuery = useMemo(
    () => ({ ...filters }),
    [filters],
  );

  const { data, isFetching, refetch } = useQuery({
    queryKey: ['scenarios', query],
    queryFn: () => scenariosApi.list(query),
    placeholderData: (prev) => prev,
  });

  // Pre-flight: do we even have a source upload to run A1+A2 against?
  const { data: currentSource } = useQuery({
    queryKey: ['source', 'current'],
    queryFn: sourceApi.getCurrent,
    enabled: generateModalOpen || pipelineModalOpen,
  });

  const generateMutation = useMutation({
    mutationFn: (sourceUploadId: string) => scenariosApi.generate({ sourceUploadId }),
    onSuccess: (res) => {
      setGenerateResult(res);
      setGenerateModalOpen(false);
      queryClient.invalidateQueries({ queryKey: ['scenarios'] });
      queryClient.invalidateQueries({ queryKey: ['usage'] });
      message.success(`Generated ${res.scenariosCreated} scenarios`);
    },
    onError: (err) => {
      message.error(err instanceof ApiError ? err.message : 'Generation failed');
    },
  });

  const pipelineMutation = useMutation({
    mutationFn: ({ sourceUploadId, baseUrl }: { sourceUploadId: string; baseUrl: string }) =>
      pipelineApi.runFull({ sourceUploadId, baseUrl }),
    onSuccess: (res) => {
      try {
        // Persist for next time so the user only types once.
        const last = pipelineForm.getFieldValue('baseUrl');
        if (last) localStorage.setItem(PIPELINE_BASE_URL_KEY, last);
      } catch {
        /* storage unavailable */
      }
      setPipelineModalOpen(false);
      setPipelineResult(res);
      queryClient.invalidateQueries({ queryKey: ['scenarios'] });
      queryClient.invalidateQueries({ queryKey: ['testcases'] });
      queryClient.invalidateQueries({ queryKey: ['playwright'] });
      queryClient.invalidateQueries({ queryKey: ['executions'] });
      queryClient.invalidateQueries({ queryKey: ['usage'] });
      if (res.complete) message.success('Full pipeline complete');
      else message.warning(`Pipeline stopped: ${res.stoppedReason ?? 'unknown reason'}`);
    },
    onError: (err) => {
      message.error(err instanceof ApiError ? err.message : 'Pipeline failed');
    },
  });

  function openPipelineModal() {
    setPipelineModalOpen(true);
    const last = (() => {
      try {
        return localStorage.getItem(PIPELINE_BASE_URL_KEY) || '';
      } catch {
        return '';
      }
    })();
    pipelineForm.setFieldsValue({ baseUrl: last || 'http://localhost:8080' });
  }

  async function submitPipeline() {
    if (!currentSource) return;
    const { baseUrl } = await pipelineForm.validateFields();
    pipelineMutation.mutate({ sourceUploadId: currentSource.id, baseUrl: baseUrl.trim() });
  }

  function update<K extends keyof Filters>(key: K, value: Filters[K]) {
    // Any filter change resets to page 0
    setFilters((prev) => ({ ...prev, [key]: value, page: 0 }));
  }

  function resetFilters() {
    setFilters(DEFAULT_FILTERS);
  }

  const columns: TableProps<ScenarioSummary>['columns'] = [
    {
      title: 'Title',
      dataIndex: 'title',
      key: 'title',
      render: (title: string, row) => (
        <div style={{ maxWidth: 440 }}>
          <a onClick={() => navigate(`/scenarios/${row.id}`)}>{title}</a>
          {row.sourceFilePath && (
            <div style={{ marginTop: 2 }}>
              <Text type="secondary" style={{ fontSize: 12 }}>
                {row.sourceFilePath}
              </Text>
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Module',
      dataIndex: 'module',
      key: 'module',
      width: 130,
      render: (m: string | null) => m ?? <Text type="secondary">—</Text>,
    },
    {
      title: 'Type',
      dataIndex: 'type',
      key: 'type',
      width: 120,
      render: (t: ScenarioType) => <Tag color={TYPE_COLORS[t]}>{t.replace('_', ' ')}</Tag>,
    },
    {
      title: 'Priority',
      dataIndex: 'priority',
      key: 'priority',
      width: 110,
      render: (p: ScenarioPriority, row) => (
        <Tag color={PRIORITY_COLORS[p]} icon={row.prioritySource === 'AI' ? <ThunderboltFilled /> : undefined}>
          {p}
        </Tag>
      ),
    },
    {
      title: 'Status',
      dataIndex: 'status',
      key: 'status',
      width: 120,
      render: (s: ScenarioStatus) => <Tag color={STATUS_COLORS[s]}>{s.replace('_', ' ')}</Tag>,
    },
    {
      title: 'Confidence',
      dataIndex: 'confidence',
      key: 'confidence',
      width: 130,
      render: (c: ScenarioConfidence | null, row) => {
        if (row.generatedBy !== 'AI' || c == null) return <Text type="secondary">—</Text>;
        const disp = CONFIDENCE_DISPLAY[c];
        return (
          <Tooltip title={`Confidence: ${c} (AI-generated)`}>
            <Tag color={disp.color}>
              {disp.glyph} {c}
            </Tag>
          </Tooltip>
        );
      },
    },
    {
      title: 'Source',
      dataIndex: 'generatedBy',
      key: 'generatedBy',
      width: 90,
      render: (g: GeneratedBy) =>
        g === 'AI' ? <Tag color="geekblue">AI</Tag> : <Tag>Manual</Tag>,
    },
    {
      title: 'Updated',
      dataIndex: 'updatedAt',
      key: 'updatedAt',
      width: 160,
      render: (d: string) => new Date(d).toLocaleString(),
    },
  ];

  const pagination: TablePaginationConfig = {
    current: (data?.page ?? filters.page) + 1,
    pageSize: data?.size ?? filters.size,
    total: data?.total ?? 0,
    showSizeChanger: true,
    pageSizeOptions: ['10', '20', '50', '100'],
    showTotal: (total, [from, to]) => `${from}–${to} of ${total}`,
    onChange: (nextPage, nextSize) =>
      setFilters((prev) => ({
        ...prev,
        page: (nextPage ?? 1) - 1,
        size: nextSize ?? prev.size,
      })),
  };

  const isEmpty = !isFetching && data && data.items.length === 0;

  return (
    <div style={{ padding: 24 }}>
      <div style={{ display: 'flex', alignItems: 'center', marginBottom: 16 }}>
        <Title level={3} style={{ margin: 0, flex: 1 }}>
          Scenarios
        </Title>
        <Space>
          <Button icon={<ReloadOutlined />} onClick={() => refetch()} loading={isFetching}>
            Refresh
          </Button>
          <Button
            icon={<FileAddOutlined />}
            onClick={() => setGenerateModalOpen(true)}
          >
            AI Generate
          </Button>
          <Button
            type="primary"
            icon={<PlayCircleOutlined />}
            onClick={openPipelineModal}
            title="A1 → A2 → A3 → Dispatch — auto-approves the first scenario for the demo"
          >
            Generate &amp; Run Full Pipeline
          </Button>
        </Space>
      </div>

      <Space wrap style={{ marginBottom: 16 }}>
        <Input.Search
          placeholder="Search title…"
          allowClear
          style={{ width: 260 }}
          defaultValue={filters.search}
          onSearch={(val) => update('search', val || undefined)}
        />
        <Input
          placeholder="Filter by module"
          allowClear
          style={{ width: 180 }}
          value={filters.module}
          onChange={(e) => update('module', e.target.value || undefined)}
        />
        <Select
          mode="multiple"
          allowClear
          style={{ minWidth: 220 }}
          placeholder="Status"
          options={STATUS_OPTIONS}
          value={filters.status}
          onChange={(val) => update('status', val && val.length ? val : undefined)}
        />
        <Select
          mode="multiple"
          allowClear
          style={{ minWidth: 220 }}
          placeholder="Type"
          options={TYPE_OPTIONS}
          value={filters.type}
          onChange={(val) => update('type', val && val.length ? val : undefined)}
        />
        <Select
          allowClear
          style={{ minWidth: 140 }}
          placeholder="Source"
          options={GENERATED_BY_OPTIONS}
          value={filters.generatedBy}
          onChange={(val) => update('generatedBy', val ?? undefined)}
        />
        <Button onClick={resetFilters}>Clear filters</Button>
      </Space>

      <Table
        rowKey="id"
        loading={isFetching}
        columns={columns}
        dataSource={data?.items ?? []}
        pagination={pagination}
        locale={{
          emptyText: isEmpty ? (
            <Empty
              description={
                <div style={{ textAlign: 'center' }}>
                  <Text>No scenarios match these filters.</Text>
                  <div style={{ marginTop: 8 }}>
                    <Text type="secondary">
                      Scenarios are created by AI generation (US-1.5, Sprint 2). Upload a source
                      ZIP in Settings to get started.
                    </Text>
                  </div>
                </div>
              }
            />
          ) : undefined,
        }}
      />

      {/* US-1.5 — pre-flight modal for AI generation */}
      <Modal
        title="AI Generate scenarios"
        open={generateModalOpen}
        onCancel={() => setGenerateModalOpen(false)}
        okText="Start generation"
        okButtonProps={{
          disabled: !currentSource,
          loading: generateMutation.isPending,
        }}
        onOk={() => {
          if (!currentSource) return;
          generateMutation.mutate(currentSource.id);
        }}
      >
        {currentSource ? (
          <Space direction="vertical" size={12} style={{ width: '100%' }}>
            <Text>
              Run Agent A1 (analyze) → A2 (scenarios) on the most recent source upload. Both run on
              the mock provider in Sprint 1 — zero token cost — but every call is recorded in the
              Usage dashboard so the §9.3 telemetry path stays warm.
            </Text>
            <Space size="large">
              <Statistic title="Source archive" value={currentSource.filename} />
              <Statistic title="Source files" value={currentSource.fileCount ?? 0} />
            </Space>
            <Text type="secondary" style={{ fontSize: 12 }}>
              Root path: <Text code>{currentSource.sourceRootPath}</Text>
            </Text>
          </Space>
        ) : (
          <Alert
            type="warning"
            showIcon
            message="No source code uploaded yet"
            description={
              <>
                Upload a ZIP archive first via{' '}
                <a onClick={() => navigate('/settings?tab=source')}>Settings → Source Code</a>.
              </>
            }
          />
        )}
      </Modal>

      {/* Result of last generation */}
      <Modal
        open={generateResult != null}
        title="Scenarios generated"
        onCancel={() => setGenerateResult(null)}
        footer={[
          <Button key="usage" onClick={() => navigate('/settings/usage')}>
            View usage
          </Button>,
          <Button key="close" type="primary" onClick={() => setGenerateResult(null)}>
            Stay on Scenarios
          </Button>,
        ]}
      >
        {generateResult && (
          <Space direction="vertical" size={12} style={{ width: '100%' }}>
            <Space size="large">
              <Statistic title="Scenarios created" value={generateResult.scenariosCreated} />
              <Statistic title="Modules" value={generateResult.codeMap.moduleCount} />
              <Statistic title="Endpoints" value={generateResult.codeMap.endpointCount} />
            </Space>
            {generateResult.codeMap.mock && (
              <Alert
                type="info"
                showIcon
                message="Mock LLM"
                description="Output came from ai-agents/mocks/fixtures/. Tokens recorded with cost=$0."
              />
            )}
          </Space>
        )}
      </Modal>

      {/* US-4.12 — Generate & Run Full Pipeline */}
      <Modal
        title={
          <span>
            <PlayCircleOutlined /> Generate &amp; Run Full Pipeline
          </span>
        }
        open={pipelineModalOpen}
        onCancel={() => setPipelineModalOpen(false)}
        onOk={submitPipeline}
        okText="Run pipeline"
        confirmLoading={pipelineMutation.isPending}
        okButtonProps={{ disabled: !currentSource }}
        maskClosable={!pipelineMutation.isPending}
        destroyOnClose
      >
        {!currentSource ? (
          <Alert
            type="warning"
            showIcon
            message="No source code uploaded yet"
            description={
              <>
                Upload a ZIP archive first via{' '}
                <a onClick={() => navigate('/settings?tab=source')}>Settings → Source Code</a>.
              </>
            }
          />
        ) : (
          <>
            <Alert
              type="info"
              showIcon
              message="One-click chain: A1 → A2 → auto-approve → A2 testcases → A3 → dispatch"
              description="The first scenario is auto-approved for the demo flow (image 14.01.33). Each LLM stage is tracked separately in the Usage page so you can see token totals per agent."
              style={{ marginBottom: 16 }}
            />
            <Space direction="vertical" size={8} style={{ width: '100%' }}>
              <Statistic title="Source archive" value={currentSource.filename} />
              <Form form={pipelineForm} layout="vertical">
                <Form.Item
                  name="baseUrl"
                  label="Target app base URL"
                  tooltip="Used as Playwright baseUrl for the runner. Must start with http:// or https://."
                  rules={[
                    { required: true, message: 'Base URL is required' },
                    {
                      pattern: /^https?:\/\/.+/,
                      message: 'Must start with http:// or https://',
                    },
                  ]}
                >
                  <Input placeholder="http://localhost:8080" autoFocus />
                </Form.Item>
              </Form>
            </Space>
          </>
        )}
      </Modal>

      {/* Result of last full pipeline run */}
      <Modal
        open={pipelineResult != null}
        title={
          pipelineResult?.complete ? 'Pipeline complete' : 'Pipeline finished partially'
        }
        width={640}
        onCancel={() => setPipelineResult(null)}
        footer={[
          <Button
            key="results"
            onClick={() =>
              pipelineResult?.execution
                ? navigate(`/results/${pipelineResult.execution.id}`)
                : navigate('/results')
            }
            disabled={!pipelineResult?.execution}
          >
            Open execution
          </Button>,
          <Button key="usage" onClick={() => navigate('/settings/usage')}>
            View usage
          </Button>,
          <Button key="close" type="primary" onClick={() => setPipelineResult(null)}>
            Close
          </Button>,
        ]}
      >
        {pipelineResult && (
          <Space direction="vertical" size={16} style={{ width: '100%' }}>
            {!pipelineResult.complete && pipelineResult.stoppedReason && (
              <Alert
                type="warning"
                showIcon
                message="Pipeline stopped midway"
                description={pipelineResult.stoppedReason}
              />
            )}
            <Space size="large" wrap>
              <Statistic
                title="Scenarios"
                value={pipelineResult.scenarios?.scenariosCreated ?? 0}
              />
              <Statistic
                title="Test cases"
                value={pipelineResult.testCases?.testCasesCreated ?? 0}
              />
              <Statistic
                title="Playwright JSON"
                value={pipelineResult.playwright ? 1 : 0}
              />
              <Statistic
                title="Execution"
                value={pipelineResult.execution?.status ?? '—'}
              />
              {pipelineResult.execution?.durationMs != null && (
                <Statistic
                  title="Duration"
                  value={`${pipelineResult.execution.durationMs} ms`}
                />
              )}
            </Space>
            <Timeline
              items={pipelineResult.stages.map((s) => ({
                children: <Text code>{s}</Text>,
                color: s.includes('FAILED') || s.includes('ERROR') ? 'red' : 'blue',
              }))}
            />
          </Space>
        )}
      </Modal>
    </div>
  );
}
