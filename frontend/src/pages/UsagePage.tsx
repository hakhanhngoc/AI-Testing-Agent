import { useMemo, useState } from 'react';
import {
  Alert,
  Button,
  Card,
  Col,
  DatePicker,
  Descriptions,
  Empty,
  Radio,
  Row,
  Space,
  Statistic,
  Table,
  Tag,
  Typography,
} from 'antd';
import type { TablePaginationConfig, TableProps } from 'antd';
import { ReloadOutlined, ThunderboltOutlined } from '@ant-design/icons';
import { useQuery } from '@tanstack/react-query';
import { type Dayjs } from 'dayjs';

import {
  ACTION_TYPE_LABELS,
  usageApi,
  type ActionStatus,
  type ActionType,
  type LlmCallRow,
  type UsagePeriod,
  type UserActionRow,
} from '@/api/usage';

const { Title, Text } = Typography;

const STATUS_COLORS: Record<ActionStatus, string> = {
  RUNNING: 'blue',
  COMPLETED: 'green',
  FAILED: 'red',
  CANCELLED: 'default',
};

function formatDuration(ms: number | null): string {
  if (ms == null) return '—';
  if (ms < 1000) return `${ms} ms`;
  return `${(ms / 1000).toFixed(2)} s`;
}

function ActionDrillDown({ actionId }: { actionId: string }) {
  const { data, isLoading } = useQuery({
    queryKey: ['usage', 'action', actionId],
    queryFn: () => usageApi.getAction(actionId),
  });

  const columns: TableProps<LlmCallRow>['columns'] = [
    {
      title: 'Stage',
      dataIndex: 'stageName',
      key: 'stageName',
      render: (s: string | null) => s ?? <Text type="secondary">—</Text>,
    },
    {
      title: 'Provider / Model',
      key: 'model',
      render: (_: unknown, row) => (
        <Space direction="vertical" size={0}>
          <Text>{row.provider ?? '—'}</Text>
          <Text type="secondary" style={{ fontSize: 12 }}>
            {row.model ?? '—'}
          </Text>
        </Space>
      ),
    },
    {
      title: 'Input',
      dataIndex: 'inputTokens',
      key: 'in',
      align: 'right',
      render: (n: number) => n.toLocaleString(),
    },
    {
      title: 'Output',
      dataIndex: 'outputTokens',
      key: 'out',
      align: 'right',
      render: (n: number) => n.toLocaleString(),
    },
    {
      title: 'Cached',
      dataIndex: 'cachedHit',
      key: 'cache',
      render: (hit: boolean) => (hit ? <Tag color="green">HIT</Tag> : <Tag>miss</Tag>),
    },
    {
      title: 'Cost',
      dataIndex: 'costUsd',
      key: 'cost',
      align: 'right',
      render: (n: number) => `$${n.toFixed(4)}`,
    },
    {
      title: 'Duration',
      dataIndex: 'durationMs',
      key: 'dur',
      align: 'right',
      render: (ms: number | null) => formatDuration(ms),
    },
    {
      title: 'Error',
      dataIndex: 'errorCode',
      key: 'err',
      render: (e: string | null) => (e ? <Tag color="red">{e}</Tag> : '—'),
    },
  ];

  if (isLoading || !data) {
    return <div style={{ padding: 12 }}>Loading…</div>;
  }

  const a = data.action;
  return (
    <div style={{ padding: 12, background: '#fafafa' }}>
      <Descriptions size="small" column={3} style={{ marginBottom: 8 }}>
        <Descriptions.Item label="Action id">
          <Text code style={{ fontSize: 11 }}>
            {a.id}
          </Text>
        </Descriptions.Item>
        <Descriptions.Item label="Started">
          {new Date(a.startedAt).toLocaleString()}
        </Descriptions.Item>
        <Descriptions.Item label="Duration">{formatDuration(a.durationMs)}</Descriptions.Item>
        {a.errorMessage && (
          <Descriptions.Item label="Error" span={3}>
            <Text type="danger">{a.errorMessage}</Text>
          </Descriptions.Item>
        )}
      </Descriptions>
      <Table
        rowKey="id"
        size="small"
        dataSource={data.llmCalls}
        columns={columns}
        pagination={false}
        locale={{
          emptyText: <Empty description="No LLM calls recorded for this action" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
        }}
      />
    </div>
  );
}

export default function UsagePage() {
  const [period, setPeriod] = useState<UsagePeriod>('TODAY');
  const [customRange, setCustomRange] = useState<[Dayjs, Dayjs] | null>(null);
  const [pagination, setPagination] = useState({ page: 0, size: 20 });

  const summaryQuery = useQuery({
    queryKey: ['usage', 'summary', period, customRange?.[0]?.valueOf(), customRange?.[1]?.valueOf()],
    queryFn: () => {
      if (period === 'CUSTOM' && customRange) {
        return usageApi.summary('CUSTOM', customRange[0].toDate(), customRange[1].toDate());
      }
      return usageApi.summary(period);
    },
    enabled: period !== 'CUSTOM' || customRange != null,
  });

  const actionsQuery = useQuery({
    queryKey: ['usage', 'actions', pagination],
    queryFn: () => usageApi.listActions(pagination.page, pagination.size),
    placeholderData: (prev) => prev,
  });

  const actionColumns: TableProps<UserActionRow>['columns'] = useMemo(
    () => [
      {
        title: 'Action',
        dataIndex: 'actionType',
        key: 'actionType',
        render: (t: ActionType) => <Tag>{ACTION_TYPE_LABELS[t]}</Tag>,
      },
      {
        title: 'Status',
        dataIndex: 'status',
        key: 'status',
        width: 110,
        render: (s: ActionStatus) => <Tag color={STATUS_COLORS[s]}>{s}</Tag>,
      },
      {
        title: 'Started',
        dataIndex: 'startedAt',
        key: 'startedAt',
        width: 170,
        render: (d: string) => new Date(d).toLocaleString(),
      },
      {
        title: 'Duration',
        dataIndex: 'durationMs',
        key: 'durationMs',
        width: 100,
        align: 'right',
        render: (ms: number | null) => formatDuration(ms),
      },
      {
        title: 'Tokens (in/out)',
        key: 'tokens',
        width: 150,
        align: 'right',
        render: (_: unknown, row) =>
          `${row.tokensInput.toLocaleString()} / ${row.tokensOutput.toLocaleString()}`,
      },
      {
        title: 'Cost',
        dataIndex: 'costUsd',
        key: 'costUsd',
        width: 90,
        align: 'right',
        render: (n: number) => `$${n.toFixed(4)}`,
      },
    ],
    [],
  );

  const paginationConfig: TablePaginationConfig = {
    current: (actionsQuery.data?.page ?? pagination.page) + 1,
    pageSize: actionsQuery.data?.size ?? pagination.size,
    total: actionsQuery.data?.total ?? 0,
    showSizeChanger: true,
    pageSizeOptions: ['10', '20', '50'],
    showTotal: (total, [from, to]) => `${from}–${to} of ${total}`,
    onChange: (nextPage, nextSize) =>
      setPagination({ page: (nextPage ?? 1) - 1, size: nextSize ?? 20 }),
  };

  const totals = summaryQuery.data?.totals;
  const breakdown = summaryQuery.data?.breakdownByAction ?? [];

  return (
    <div style={{ padding: 24, maxWidth: 1400 }}>
      <div style={{ display: 'flex', alignItems: 'center', marginBottom: 16 }}>
        <Title level={3} style={{ margin: 0, flex: 1 }}>
          Usage &amp; Token Tracking
        </Title>
        <Button
          icon={<ReloadOutlined />}
          onClick={() => {
            summaryQuery.refetch();
            actionsQuery.refetch();
          }}
          loading={summaryQuery.isFetching || actionsQuery.isFetching}
        >
          Refresh
        </Button>
      </div>

      <Alert
        type="info"
        showIcon
        message="Sprint 1: Mock LLM"
        description="All agents run on the mock provider. Token counts are deterministic fakes and cost is $0. Once Sprint 2 flips LLM_MOCK_MODE=false real dollar amounts will surface here."
        style={{ marginBottom: 16 }}
      />

      <Space style={{ marginBottom: 16 }}>
        <Radio.Group
          value={period}
          onChange={(e) => {
            setPeriod(e.target.value);
            if (e.target.value !== 'CUSTOM') setCustomRange(null);
          }}
        >
          <Radio.Button value="TODAY">Today</Radio.Button>
          <Radio.Button value="WEEK">Last 7d</Radio.Button>
          <Radio.Button value="MONTH">Last 30d</Radio.Button>
          <Radio.Button value="CUSTOM">Custom</Radio.Button>
        </Radio.Group>
        {period === 'CUSTOM' && (
          <DatePicker.RangePicker
            value={customRange ?? undefined}
            onChange={(range) => {
              if (range && range[0] && range[1]) {
                setCustomRange([range[0], range[1]]);
              } else {
                setCustomRange(null);
              }
            }}
          />
        )}
      </Space>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col xs={12} lg={6}>
          <Card loading={summaryQuery.isFetching}>
            <Statistic title="Actions" value={totals?.actions ?? 0} />
          </Card>
        </Col>
        <Col xs={12} lg={6}>
          <Card loading={summaryQuery.isFetching}>
            <Statistic
              title="Input tokens"
              value={totals?.tokensInput ?? 0}
              formatter={(v) => Number(v).toLocaleString()}
            />
          </Card>
        </Col>
        <Col xs={12} lg={6}>
          <Card loading={summaryQuery.isFetching}>
            <Statistic
              title="Output tokens"
              value={totals?.tokensOutput ?? 0}
              formatter={(v) => Number(v).toLocaleString()}
            />
          </Card>
        </Col>
        <Col xs={12} lg={6}>
          <Card loading={summaryQuery.isFetching}>
            <Statistic
              title="Cost (USD)"
              prefix={<ThunderboltOutlined />}
              value={totals?.costUsd ?? 0}
              precision={4}
            />
          </Card>
        </Col>
      </Row>

      <Card title="Cost by action type" style={{ marginBottom: 16 }}>
        {breakdown.length === 0 ? (
          <Empty description="No actions yet in this period" />
        ) : (
          <Table
            rowKey="actionType"
            pagination={false}
            size="small"
            dataSource={breakdown}
            columns={[
              {
                title: 'Action',
                dataIndex: 'actionType',
                render: (t: ActionType) => ACTION_TYPE_LABELS[t],
              },
              { title: 'Count', dataIndex: 'count', align: 'right' },
              {
                title: 'Input',
                dataIndex: 'tokensInput',
                align: 'right',
                render: (n: number) => n.toLocaleString(),
              },
              {
                title: 'Output',
                dataIndex: 'tokensOutput',
                align: 'right',
                render: (n: number) => n.toLocaleString(),
              },
              {
                title: 'Cost',
                dataIndex: 'costUsd',
                align: 'right',
                render: (n: number) => `$${n.toFixed(4)}`,
              },
            ]}
          />
        )}
      </Card>

      <Card title="Action history">
        <Table
          rowKey="id"
          loading={actionsQuery.isFetching}
          dataSource={actionsQuery.data?.items ?? []}
          columns={actionColumns}
          pagination={paginationConfig}
          expandable={{
            expandedRowRender: (row) => <ActionDrillDown actionId={row.id} />,
            rowExpandable: () => true,
          }}
        />
      </Card>
    </div>
  );
}
