import { useEffect, useMemo, useState } from 'react';
import {
  Button,
  Drawer,
  Empty,
  Form,
  Input,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Typography,
  message,
} from 'antd';
import {
  CodeOutlined,
  EditOutlined,
  ReloadOutlined,
  SaveOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import type { TablePaginationConfig, TableProps } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useSearchParams } from 'react-router-dom';

import { ApiError } from '@/api/client';
import type { GeneratedBy } from '@/api/scenarios';
import { playwrightApi } from '@/api/playwright';
import {
  testCasesApi,
  type TestCaseListQuery,
  type TestCasePriority,
  type TestCaseStatus,
  type TestCaseSummary,
  type TestCaseUpdateRequest,
} from '@/api/testcases';

const PLAYWRIGHT_BASE_URL_KEY = 'nova.playwright.lastBaseUrl';

const { Title, Text } = Typography;

const STATUS_COLORS: Record<TestCaseStatus, string> = {
  DRAFT: 'default',
  READY: 'blue',
  EXECUTED: 'geekblue',
  PASSED: 'green',
  FAILED: 'red',
};

const PRIORITY_COLORS: Record<TestCasePriority, string> = {
  CRITICAL: 'red',
  HIGH: 'volcano',
  MEDIUM: 'blue',
  LOW: 'default',
};

const STATUS_OPTIONS: Array<{ label: string; value: TestCaseStatus }> = [
  { label: 'Draft', value: 'DRAFT' },
  { label: 'Ready', value: 'READY' },
  { label: 'Executed', value: 'EXECUTED' },
  { label: 'Passed', value: 'PASSED' },
  { label: 'Failed', value: 'FAILED' },
];

const PRIORITY_OPTIONS: Array<{ label: string; value: TestCasePriority }> = [
  { label: 'Critical', value: 'CRITICAL' },
  { label: 'High', value: 'HIGH' },
  { label: 'Medium', value: 'MEDIUM' },
  { label: 'Low', value: 'LOW' },
];

const GENERATED_BY_OPTIONS: Array<{ label: string; value: GeneratedBy }> = [
  { label: 'AI', value: 'AI' },
  { label: 'Manual', value: 'MANUAL' },
];

interface Filters {
  search?: string;
  status?: TestCaseStatus[];
  priority?: TestCasePriority[];
  generatedBy?: GeneratedBy;
  scenarioId?: string;
  page: number;
  size: number;
}

const DEFAULT_FILTERS: Filters = { page: 0, size: 20 };

export default function TestCasesPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [searchParams, setSearchParams] = useSearchParams();
  const [filters, setFilters] = useState<Filters>(() => {
    const sid = searchParams.get('scenarioId');
    return sid ? { ...DEFAULT_FILTERS, scenarioId: sid } : DEFAULT_FILTERS;
  });
  const [editing, setEditing] = useState<TestCaseSummary | null>(null);
  const [editForm] = Form.useForm<TestCaseUpdateRequest>();
  const [generating, setGenerating] = useState<TestCaseSummary | null>(null);
  const [generateForm] = Form.useForm<{ baseUrl: string }>();

  const query: TestCaseListQuery = useMemo(() => ({ ...filters }), [filters]);

  const { data, isFetching, refetch } = useQuery({
    queryKey: ['testcases', query],
    queryFn: () => testCasesApi.list(query),
    placeholderData: (prev) => prev,
  });

  function update<K extends keyof Filters>(key: K, value: Filters[K]) {
    setFilters((prev) => ({ ...prev, [key]: value, page: 0 }));
  }

  function resetFilters() {
    setFilters(DEFAULT_FILTERS);
    setSearchParams({});
  }

  // Sync URL ?scenarioId= with local filter so deep links survive refresh.
  useEffect(() => {
    const sid = searchParams.get('scenarioId');
    if (sid !== (filters.scenarioId ?? null)) {
      setFilters((prev) => ({ ...prev, scenarioId: sid ?? undefined, page: 0 }));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchParams]);

  const updateMutation = useMutation({
    mutationFn: ({ id, patch }: { id: string; patch: TestCaseUpdateRequest }) =>
      testCasesApi.update(id, patch),
    onSuccess: () => {
      message.success('Test case saved');
      queryClient.invalidateQueries({ queryKey: ['testcases'] });
      setEditing(null);
    },
    onError: (err) => {
      message.error(err instanceof ApiError ? err.message : 'Save failed');
    },
  });

  const generateMutation = useMutation({
    mutationFn: ({ testCaseId, baseUrl }: { testCaseId: string; baseUrl: string }) =>
      playwrightApi.generate({ testCaseId, baseUrl }),
    onSuccess: (resp) => {
      try {
        localStorage.setItem(PLAYWRIGHT_BASE_URL_KEY, resp.playwrightTest.jsonContent.baseUrl as string);
      } catch {
        /* storage unavailable — non-fatal */
      }
      message.success('Playwright JSON generated');
      queryClient.invalidateQueries({ queryKey: ['playwright'] });
      setGenerating(null);
      navigate(`/playwright/${resp.playwrightTestId}`);
    },
    onError: (err) => {
      const msg = err instanceof ApiError ? err.message : 'Generation failed';
      message.error(msg);
    },
  });

  function openGenerate(row: TestCaseSummary) {
    setGenerating(row);
    const last = (() => {
      try {
        return localStorage.getItem(PLAYWRIGHT_BASE_URL_KEY) || '';
      } catch {
        return '';
      }
    })();
    generateForm.setFieldsValue({ baseUrl: last || 'http://localhost:8080' });
  }

  async function submitGenerate() {
    if (!generating) return;
    const { baseUrl } = await generateForm.validateFields();
    generateMutation.mutate({ testCaseId: generating.id, baseUrl: baseUrl.trim() });
  }

  function openEdit(row: TestCaseSummary) {
    setEditing(row);
    editForm.setFieldsValue({
      title: row.title,
      precondition: '',  // not in summary; user re-enters or leaves null to keep
      priority: row.priority,
      status: row.status,
    });
  }

  async function submitEdit() {
    if (!editing) return;
    const values = await editForm.validateFields();
    // Drop fields equal to current so the PATCH is minimal.
    const patch: TestCaseUpdateRequest = {};
    if (values.title && values.title.trim() !== editing.title) patch.title = values.title.trim();
    if (values.precondition !== undefined && values.precondition !== '')
      patch.precondition = values.precondition;
    if (values.priority && values.priority !== editing.priority) patch.priority = values.priority;
    if (values.status && values.status !== editing.status) patch.status = values.status;
    if (Object.keys(patch).length === 0) {
      message.info('No changes to save');
      setEditing(null);
      return;
    }
    updateMutation.mutate({ id: editing.id, patch });
  }

  const columns: TableProps<TestCaseSummary>['columns'] = [
    {
      title: 'Title',
      dataIndex: 'title',
      key: 'title',
      render: (title: string, row) => (
        <div style={{ maxWidth: 420 }}>
          <a onClick={() => navigate(`/testcases/${row.id}`)}>{title}</a>
        </div>
      ),
    },
    {
      title: 'Scenario',
      dataIndex: 'scenarioTitle',
      key: 'scenario',
      width: 320,
      render: (_: unknown, row) =>
        row.scenarioId ? (
          <div style={{ maxWidth: 300 }}>
            <a
              onClick={(e) => {
                e.stopPropagation();
                navigate(`/scenarios/${row.scenarioId}`);
              }}
            >
              {row.scenarioTitle}
            </a>
            {row.scenarioModule && (
              <div>
                <Text type="secondary" style={{ fontSize: 12 }}>
                  module: {row.scenarioModule}
                </Text>
              </div>
            )}
          </div>
        ) : (
          <Text type="secondary">—</Text>
        ),
    },
    {
      title: 'Priority',
      dataIndex: 'priority',
      key: 'priority',
      width: 110,
      render: (p: TestCasePriority) => <Tag color={PRIORITY_COLORS[p]}>{p}</Tag>,
    },
    {
      title: 'Status',
      dataIndex: 'status',
      key: 'status',
      width: 120,
      render: (s: TestCaseStatus) => <Tag color={STATUS_COLORS[s]}>{s}</Tag>,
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
    {
      title: '',
      key: 'actions',
      width: 110,
      render: (_: unknown, row) => (
        <Space size={0}>
          <Button
            type="text"
            icon={<CodeOutlined />}
            onClick={(e) => {
              e.stopPropagation();
              openGenerate(row);
            }}
            aria-label="Generate Playwright"
            title="Generate Playwright JSON (US-4.1)"
          />
          <Button
            type="text"
            icon={<EditOutlined />}
            onClick={(e) => {
              e.stopPropagation();
              openEdit(row);
            }}
            aria-label="Edit"
          />
        </Space>
      ),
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
          Test Cases
        </Title>
        <Space>
          <Button icon={<ReloadOutlined />} onClick={() => refetch()} loading={isFetching}>
            Refresh
          </Button>
          <Button
            type="primary"
            icon={<ThunderboltOutlined />}
            onClick={() => navigate('/scenarios')}
            title="Generation runs from an approved scenario — open Scenarios → pick one → [Generate test cases]"
          >
            AI Generate from Scenario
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
          style={{ minWidth: 200 }}
          placeholder="Priority"
          options={PRIORITY_OPTIONS}
          value={filters.priority}
          onChange={(val) => update('priority', val && val.length ? val : undefined)}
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
                  <Text>No test cases match these filters.</Text>
                  <div style={{ marginTop: 8 }}>
                    <Text type="secondary">
                      Test cases are generated from approved scenarios (US-2.2, Sprint 2). Go to
                      the Scenarios tab, approve a scenario, then return here.
                    </Text>
                  </div>
                </div>
              }
            />
          ) : undefined,
        }}
      />

      <Drawer
        title={editing ? `Edit · ${editing.title}` : 'Edit'}
        open={editing != null}
        width={520}
        onClose={() => setEditing(null)}
        destroyOnClose
        extra={
          <Space>
            <Button onClick={() => setEditing(null)} disabled={updateMutation.isPending}>
              Cancel
            </Button>
            <Button
              type="primary"
              icon={<SaveOutlined />}
              loading={updateMutation.isPending}
              onClick={submitEdit}
            >
              Save
            </Button>
          </Space>
        }
      >
        <Form form={editForm} layout="vertical" requiredMark="optional">
          <Form.Item
            name="title"
            label="Title"
            rules={[{ required: true, message: 'Title is required' }, { max: 500 }]}
          >
            <Input />
          </Form.Item>
          <Form.Item
            name="precondition"
            label="Precondition"
            tooltip="Leave empty to keep the existing value (the list view does not include precondition)."
            rules={[{ max: 5_000 }]}
          >
            <Input.TextArea rows={3} placeholder="e.g. User is on /owners/new" />
          </Form.Item>
          <Form.Item name="priority" label="Priority" rules={[{ required: true }]}>
            <Select options={PRIORITY_OPTIONS} />
          </Form.Item>
          <Form.Item name="status" label="Status" rules={[{ required: true }]}>
            <Select options={STATUS_OPTIONS} />
          </Form.Item>
        </Form>
      </Drawer>

      <Modal
        title={
          generating ? (
            <span>
              <CodeOutlined /> Generate Playwright JSON
            </span>
          ) : (
            'Generate Playwright JSON'
          )
        }
        open={generating != null}
        onCancel={() => setGenerating(null)}
        onOk={submitGenerate}
        okText="Generate"
        confirmLoading={generateMutation.isPending}
        destroyOnClose
        maskClosable={!generateMutation.isPending}
      >
        {generating && (
          <div style={{ marginBottom: 16 }}>
            <Text strong>{generating.title}</Text>
            <div>
              <Text type="secondary" style={{ fontSize: 12 }}>
                Scenario: {generating.scenarioTitle ?? '—'}
                {generating.scenarioModule ? ` · ${generating.scenarioModule}` : ''}
              </Text>
            </div>
          </div>
        )}
        <Form form={generateForm} layout="vertical">
          <Form.Item
            name="baseUrl"
            label="Target app base URL"
            tooltip="Used as Playwright baseUrl. Must start with http:// or https://."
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
        <Text type="secondary" style={{ fontSize: 12 }}>
          A3 generates a JSON payload conforming to schema v0.1. Parent scenario must be Approved
          (US-2.2 gate). Token usage tracked under <code>PLAYWRIGHT_GENERATE</code>.
        </Text>
      </Modal>
    </div>
  );
}
