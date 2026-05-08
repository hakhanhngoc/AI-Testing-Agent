import { useMemo, useState } from 'react';
import { Button, Empty, Select, Space, Table, Tag, Typography, message } from 'antd';
import { CodeOutlined, ReloadOutlined } from '@ant-design/icons';
import type { TablePaginationConfig, TableProps } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { useNavigate, useSearchParams } from 'react-router-dom';

import { ApiError } from '@/api/client';
import {
  playwrightApi,
  type PlaywrightListQuery,
  type PlaywrightTestStatus,
  type PlaywrightTestSummary,
} from '@/api/playwright';

const { Title, Text } = Typography;

const STATUS_COLORS: Record<PlaywrightTestStatus, string> = {
  GENERATED: 'default',
  VALIDATED: 'blue',
  EXECUTABLE: 'green',
};

const STATUS_OPTIONS: Array<{ label: string; value: PlaywrightTestStatus }> = [
  { label: 'Generated', value: 'GENERATED' },
  { label: 'Validated', value: 'VALIDATED' },
  { label: 'Executable', value: 'EXECUTABLE' },
];

interface Filters {
  testCaseId?: string;
  scenarioId?: string;
  status?: PlaywrightTestStatus[];
  page: number;
  size: number;
}

const DEFAULT_FILTERS: Filters = { page: 0, size: 20 };

export default function PlaywrightPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [filters, setFilters] = useState<Filters>(() => {
    const tcId = searchParams.get('testCaseId');
    const sId = searchParams.get('scenarioId');
    return {
      ...DEFAULT_FILTERS,
      testCaseId: tcId ?? undefined,
      scenarioId: sId ?? undefined,
    };
  });

  const query: PlaywrightListQuery = useMemo(() => ({ ...filters }), [filters]);

  const { data, isFetching, refetch, error } = useQuery({
    queryKey: ['playwright', query],
    queryFn: () => playwrightApi.list(query),
    placeholderData: (prev) => prev,
  });

  if (error instanceof ApiError) {
    message.error(error.message);
  }

  const columns: TableProps<PlaywrightTestSummary>['columns'] = [
    {
      title: 'Test Suite',
      dataIndex: 'testSuite',
      key: 'testSuite',
      render: (suite: string | null, row) => (
        <a onClick={() => navigate(`/playwright/${row.id}`)}>
          {suite || <Text type="secondary">(untitled)</Text>}
        </a>
      ),
    },
    {
      title: 'Test Case',
      dataIndex: 'testCaseTitle',
      key: 'testCase',
      width: 320,
      render: (title: string | null, row) =>
        row.testCaseId ? (
          <a onClick={() => navigate(`/testcases?scenarioId=${row.scenarioId ?? ''}`)}>
            {title || '—'}
          </a>
        ) : (
          <Text type="secondary">—</Text>
        ),
    },
    {
      title: 'Scenario',
      dataIndex: 'scenarioTitle',
      key: 'scenario',
      width: 240,
      render: (title: string | null, row) =>
        row.scenarioId ? (
          <a onClick={() => navigate(`/scenarios/${row.scenarioId}`)}>{title || '—'}</a>
        ) : (
          <Text type="secondary">—</Text>
        ),
    },
    {
      title: 'Tests',
      dataIndex: 'testCount',
      key: 'testCount',
      width: 80,
      render: (n: number) => <Tag>{n}</Tag>,
    },
    {
      title: 'Schema',
      dataIndex: 'schemaVersion',
      key: 'schemaVersion',
      width: 90,
      render: (v: string) => <Tag color="purple">v{v}</Tag>,
    },
    {
      title: 'Status',
      dataIndex: 'status',
      key: 'status',
      width: 120,
      render: (s: PlaywrightTestStatus) => <Tag color={STATUS_COLORS[s]}>{s}</Tag>,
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
      width: 60,
      render: (_: unknown, row) => (
        <Button
          type="text"
          icon={<CodeOutlined />}
          onClick={(e) => {
            e.stopPropagation();
            navigate(`/playwright/${row.id}`);
          }}
          aria-label="View"
        />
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
          Playwright Tests
        </Title>
        <Space>
          <Button icon={<ReloadOutlined />} onClick={() => refetch()} loading={isFetching}>
            Refresh
          </Button>
          <Button type="primary" onClick={() => navigate('/testcases')}>
            Generate from Test Case
          </Button>
        </Space>
      </div>

      <Space wrap style={{ marginBottom: 16 }}>
        <Select
          mode="multiple"
          allowClear
          style={{ minWidth: 220 }}
          placeholder="Status"
          options={STATUS_OPTIONS}
          value={filters.status}
          onChange={(val) =>
            setFilters((prev) => ({ ...prev, status: val?.length ? val : undefined, page: 0 }))
          }
        />
        {filters.scenarioId && (
          <Tag closable onClose={() => setFilters((p) => ({ ...p, scenarioId: undefined }))}>
            scenario: {filters.scenarioId.slice(0, 8)}…
          </Tag>
        )}
        {filters.testCaseId && (
          <Tag closable onClose={() => setFilters((p) => ({ ...p, testCaseId: undefined }))}>
            testCase: {filters.testCaseId.slice(0, 8)}…
          </Tag>
        )}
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
                  <Text>No Playwright tests yet.</Text>
                  <div style={{ marginTop: 8 }}>
                    <Text type="secondary">
                      Generate one from an approved test case: Test Cases → ⚡ Generate Playwright.
                    </Text>
                  </div>
                </div>
              }
            />
          ) : undefined,
        }}
      />
    </div>
  );
}
