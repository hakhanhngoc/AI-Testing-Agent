import { useMemo, useState } from 'react';
import {
  Alert,
  Button,
  Card,
  Col,
  Empty,
  Radio,
  Row,
  Select,
  Space,
  Statistic,
  Table,
  Tag,
  Typography,
  message,
} from 'antd';
import {
  CheckCircleOutlined,
  ClockCircleOutlined,
  CloseCircleOutlined,
  ReloadOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import type { TablePaginationConfig, TableProps } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';

import { ApiError } from '@/api/client';
import {
  executionsApi,
  type ExecutionListQuery,
  type ExecutionStatus,
  type ExecutionSummary,
} from '@/api/executions';

const { Title, Text } = Typography;

const STATUS_COLORS: Record<ExecutionStatus, string> = {
  QUEUED: 'default',
  RUNNING: 'processing',
  PASSED: 'success',
  FAILED: 'error',
  ERROR: 'volcano',
};

const STATUS_OPTIONS: Array<{ label: string; value: ExecutionStatus }> = [
  { label: 'Queued', value: 'QUEUED' },
  { label: 'Running', value: 'RUNNING' },
  { label: 'Passed', value: 'PASSED' },
  { label: 'Failed', value: 'FAILED' },
  { label: 'Error', value: 'ERROR' },
];

interface Filters {
  status?: ExecutionStatus[];
  page: number;
  size: number;
}

const DEFAULT_FILTERS: Filters = { page: 0, size: 20 };

export default function ResultsPage() {
  const navigate = useNavigate();
  const [days, setDays] = useState<number>(7);
  const [filters, setFilters] = useState<Filters>(DEFAULT_FILTERS);

  const summaryQuery = useQuery({
    queryKey: ['executions', 'summary', days],
    queryFn: () => executionsApi.summary(days),
  });

  const failuresQuery = useQuery({
    queryKey: ['executions', 'failures'],
    queryFn: () => executionsApi.recentFailures(),
  });

  const listQuery: ExecutionListQuery = useMemo(() => ({ ...filters }), [filters]);
  const list = useQuery({
    queryKey: ['executions', 'list', listQuery],
    queryFn: () => executionsApi.list(listQuery),
    placeholderData: (prev) => prev,
  });

  if (list.error instanceof ApiError) {
    message.error(list.error.message);
  }

  const summary = summaryQuery.data;
  const passRatePct =
    summary && summary.totalRuns > 0 ? Math.round(summary.passRate * 1000) / 10 : 0;

  const failuresColumns: TableProps<ExecutionSummary>['columns'] = [
    {
      title: 'Test Case',
      dataIndex: 'testCaseTitle',
      key: 'testCaseTitle',
      render: (title: string | null, row) => (
        <a onClick={() => navigate(`/results/${row.id}`)}>{title || '(no title)'}</a>
      ),
    },
    {
      title: 'Scenario',
      dataIndex: 'scenarioTitle',
      key: 'scenario',
      width: 220,
      render: (title: string | null) => title || <Text type="secondary">—</Text>,
    },
    {
      title: 'Browser',
      dataIndex: 'browserType',
      key: 'browser',
      width: 100,
      render: (b: string | null) => <Tag>{b ?? 'chromium'}</Tag>,
    },
    {
      title: 'Duration',
      dataIndex: 'durationMs',
      key: 'duration',
      width: 110,
      render: (ms: number | null) => (ms == null ? '—' : `${ms} ms`),
    },
    {
      title: 'When',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: 160,
      render: (d: string) => new Date(d).toLocaleString(),
    },
  ];

  const allColumns: TableProps<ExecutionSummary>['columns'] = [
    {
      title: 'Status',
      dataIndex: 'status',
      key: 'status',
      width: 120,
      render: (s: ExecutionStatus) => <Tag color={STATUS_COLORS[s]}>{s}</Tag>,
    },
    {
      title: 'Test Case',
      dataIndex: 'testCaseTitle',
      key: 'testCaseTitle',
      render: (title: string | null, row) => (
        <a onClick={() => navigate(`/results/${row.id}`)}>{title || '(no title)'}</a>
      ),
    },
    {
      title: 'Scenario',
      dataIndex: 'scenarioTitle',
      key: 'scenario',
      width: 220,
      render: (title: string | null) => title || <Text type="secondary">—</Text>,
    },
    {
      title: 'Mode',
      dataIndex: 'runMode',
      key: 'mode',
      width: 90,
      render: (m: string) => <Tag>{m}</Tag>,
    },
    {
      title: 'Browser',
      dataIndex: 'browserType',
      key: 'browser',
      width: 100,
      render: (b: string | null) => <Tag>{b ?? 'chromium'}</Tag>,
    },
    {
      title: 'Duration',
      dataIndex: 'durationMs',
      key: 'duration',
      width: 110,
      render: (ms: number | null) => (ms == null ? '—' : `${ms} ms`),
    },
    {
      title: 'When',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: 160,
      render: (d: string) => new Date(d).toLocaleString(),
    },
  ];

  const pagination: TablePaginationConfig = {
    current: (list.data?.page ?? filters.page) + 1,
    pageSize: list.data?.size ?? filters.size,
    total: list.data?.total ?? 0,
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

  return (
    <div style={{ padding: 24 }}>
      <div style={{ display: 'flex', alignItems: 'center', marginBottom: 16 }}>
        <Title level={3} style={{ margin: 0, flex: 1 }}>
          Results
        </Title>
        <Space>
          <Radio.Group value={days} onChange={(e) => setDays(e.target.value)} optionType="button">
            <Radio.Button value={1}>24h</Radio.Button>
            <Radio.Button value={7}>7d</Radio.Button>
            <Radio.Button value={30}>30d</Radio.Button>
          </Radio.Group>
          <Button
            icon={<ReloadOutlined />}
            onClick={() => {
              summaryQuery.refetch();
              failuresQuery.refetch();
              list.refetch();
            }}
            loading={summaryQuery.isFetching || failuresQuery.isFetching || list.isFetching}
          >
            Refresh
          </Button>
        </Space>
      </div>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col xs={12} md={6}>
          <Card>
            <Statistic
              title="Total runs"
              value={summary?.totalRuns ?? 0}
              prefix={<ClockCircleOutlined />}
            />
          </Card>
        </Col>
        <Col xs={12} md={6}>
          <Card>
            <Statistic
              title="Passed"
              valueStyle={{ color: '#3f8600' }}
              value={summary?.passed ?? 0}
              prefix={<CheckCircleOutlined />}
              suffix={summary && summary.totalRuns > 0 ? `(${passRatePct}%)` : null}
            />
          </Card>
        </Col>
        <Col xs={12} md={6}>
          <Card>
            <Statistic
              title="Failed"
              valueStyle={{ color: '#cf1322' }}
              value={summary?.failed ?? 0}
              prefix={<CloseCircleOutlined />}
            />
          </Card>
        </Col>
        <Col xs={12} md={6}>
          <Card>
            <Statistic
              title="Errored"
              valueStyle={{ color: '#d4380d' }}
              value={summary?.errored ?? 0}
              prefix={<WarningOutlined />}
              suffix={
                summary?.avgDurationMs ? (
                  <span style={{ fontSize: 12, color: '#999' }}>
                    avg {summary.avgDurationMs} ms
                  </span>
                ) : null
              }
            />
          </Card>
        </Col>
      </Row>

      <Card
        title="Recent failures"
        extra={
          <Text type="secondary" style={{ fontSize: 12 }}>
            Top 20, newest first
          </Text>
        }
        style={{ marginBottom: 16 }}
      >
        {failuresQuery.data && failuresQuery.data.length === 0 ? (
          <Alert
            type="success"
            showIcon
            message="No recent failures."
            description="Either no runs have failed yet, or there's nothing to investigate."
          />
        ) : (
          <Table
            rowKey="id"
            size="small"
            loading={failuresQuery.isFetching}
            columns={failuresColumns}
            dataSource={failuresQuery.data ?? []}
            pagination={false}
            locale={{ emptyText: <Empty description="No failures" /> }}
          />
        )}
      </Card>

      <Card title="All executions">
        <Space wrap style={{ marginBottom: 12 }}>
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
        </Space>
        <Table
          rowKey="id"
          loading={list.isFetching}
          columns={allColumns}
          dataSource={list.data?.items ?? []}
          pagination={pagination}
        />
      </Card>
    </div>
  );
}
