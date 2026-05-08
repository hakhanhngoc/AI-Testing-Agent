import { Tooltip } from 'antd';
import { ThunderboltOutlined } from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';

import { usageApi } from '@/api/usage';
import { useAuthStore } from '@/stores/authStore';

function formatTokens(n: number): string {
  if (n < 1000) return String(n);
  if (n < 1_000_000) return `${(n / 1000).toFixed(1)}k`;
  return `${(n / 1_000_000).toFixed(2)}M`;
}

export function TokenUsageBadge() {
  const navigate = useNavigate();
  const isAuthed = useAuthStore((s) => Boolean(s.user));

  const { data } = useQuery({
    queryKey: ['usage', 'summary', 'TODAY'],
    queryFn: () => usageApi.summary('TODAY'),
    enabled: isAuthed,
    refetchInterval: 60_000,   // poll every minute
    staleTime: 30_000,
    refetchOnWindowFocus: true,
  });

  const totals = data?.totals;
  const totalTokens = totals ? totals.tokensInput + totals.tokensOutput : 0;
  const totalCost = totals ? totals.costUsd : 0;

  const tooltip = totals ? (
    <div>
      <div>Today&rsquo;s usage</div>
      <div>
        Actions: <b>{totals.actions}</b>
      </div>
      <div>
        Input: <b>{totals.tokensInput.toLocaleString()}</b> tok
      </div>
      <div>
        Output: <b>{totals.tokensOutput.toLocaleString()}</b> tok
      </div>
      <div>
        Cost: <b>${totals.costUsd.toFixed(2)}</b>
      </div>
      <div style={{ marginTop: 4, opacity: 0.7 }}>Click for details</div>
    </div>
  ) : (
    'Token usage today — click for details'
  );

  return (
    <Tooltip title={tooltip}>
      <span
        onClick={() => navigate('/settings/usage')}
        style={{
          padding: '4px 10px',
          borderRadius: 4,
          background: '#fafafa',
          cursor: 'pointer',
          userSelect: 'none',
          display: 'inline-flex',
          alignItems: 'center',
          gap: 6,
        }}
      >
        <ThunderboltOutlined />
        <span>{formatTokens(totalTokens)} tok</span>
        <span style={{ color: '#999' }}>·</span>
        <span>${totalCost.toFixed(2)}</span>
      </span>
    </Tooltip>
  );
}
