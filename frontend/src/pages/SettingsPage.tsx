import { Tabs, Typography } from 'antd';
import { useSearchParams } from 'react-router-dom';

import SourceCodeTab from './settings/SourceCodeTab';
import LlmConfigTab from './settings/LlmConfigTab';
import RunnerConfigTab from './settings/RunnerConfigTab';

const { Title } = Typography;

export default function SettingsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const activeKey = searchParams.get('tab') ?? 'source';

  return (
    <div style={{ padding: 24, maxWidth: 1200 }}>
      <Title level={3}>Settings</Title>
      <Tabs
        activeKey={activeKey}
        onChange={(key) => setSearchParams({ tab: key })}
        items={[
          {
            key: 'source',
            label: 'Source Code',
            children: <SourceCodeTab />,
          },
          {
            key: 'llm',
            label: 'LLM Provider',
            children: <LlmConfigTab />,
          },
          {
            key: 'runner',
            label: 'Playwright Runner',
            children: <RunnerConfigTab />,
          },
          {
            key: 'schema',
            label: 'Playwright JSON Schema',
            disabled: true,
            children: <div>US-7.5 — NICE-TO-HAVE, deferred to Phase 2</div>,
          },
        ]}
      />
    </div>
  );
}
