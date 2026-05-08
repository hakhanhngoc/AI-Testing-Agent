import { Layout, Menu, theme, Dropdown, Space, Avatar, Button } from 'antd';
import { Link, Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import {
  DashboardOutlined,
  FileTextOutlined,
  UnorderedListOutlined,
  CodeOutlined,
  CheckCircleOutlined,
  SettingOutlined,
  UserOutlined,
  LogoutOutlined,
} from '@ant-design/icons';

import { TokenUsageBadge } from '@/components/TokenUsageBadge';
import { ProtectedRoute } from '@/components/ProtectedRoute';
import { authApi } from '@/api/auth';
import LoginPage from '@/pages/LoginPage';
import ScenariosPage from '@/pages/ScenariosPage';
import ScenarioDetailPage from '@/pages/ScenarioDetailPage';
import TestCasesPage from '@/pages/TestCasesPage';
import PlaywrightPage from '@/pages/PlaywrightPage';
import PlaywrightDetailPage from '@/pages/PlaywrightDetailPage';
import ResultsPage from '@/pages/ResultsPage';
import ResultDetailPage from '@/pages/ResultDetailPage';
import SettingsPage from '@/pages/SettingsPage';
import UsagePage from '@/pages/UsagePage';
import { useAuthStore } from '@/stores/authStore';

const { Header, Sider, Content } = Layout;

const menuItems = [
  { key: '/dashboard', icon: <DashboardOutlined />, label: <Link to="/dashboard">Dashboard</Link> },
  { key: '/scenarios', icon: <FileTextOutlined />, label: <Link to="/scenarios">Scenarios</Link> },
  { key: '/testcases', icon: <UnorderedListOutlined />, label: <Link to="/testcases">Test Cases</Link> },
  { key: '/playwright', icon: <CodeOutlined />, label: <Link to="/playwright">Playwright</Link> },
  { key: '/results', icon: <CheckCircleOutlined />, label: <Link to="/results">Results</Link> },
  { key: '/settings', icon: <SettingOutlined />, label: <Link to="/settings">Settings</Link> },
];

function Placeholder({ title }: { title: string }) {
  return (
    <div style={{ padding: 24 }}>
      <h2>{title}</h2>
      <p style={{ color: '#999' }}>Module scaffold — implementation per NOVA_EXECUTION_PLAN.md sprint plan.</p>
    </div>
  );
}

function AppShell() {
  const location = useLocation();
  const navigate = useNavigate();
  const { token } = theme.useToken();
  const user = useAuthStore((s) => s.user);
  const logout = useAuthStore((s) => s.logout);

  function onLogout() {
    // Fire-and-forget BE call to clear the HttpOnly cookie. Even if it
    // fails (network down, already-expired session), the in-memory state
    // still gets reset below so the UI immediately bounces to /login.
    authApi.logout().catch(() => {});
    logout();
    navigate('/login', { replace: true });
  }

  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Sider theme="dark" breakpoint="lg" collapsible>
        <div
          style={{
            height: 48,
            margin: 16,
            color: 'white',
            fontWeight: 600,
            fontSize: 16,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          NOVA
        </div>
        <Menu theme="dark" mode="inline" selectedKeys={[location.pathname]} items={menuItems} />
      </Sider>
      <Layout>
        <Header
          style={{
            background: token.colorBgContainer,
            padding: '0 24px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'flex-end',
            gap: 16,
            borderBottom: `1px solid ${token.colorBorderSecondary}`,
          }}
        >
          <TokenUsageBadge />
          <Dropdown
            menu={{
              items: [
                {
                  key: 'logout',
                  icon: <LogoutOutlined />,
                  label: 'Sign out',
                  onClick: onLogout,
                },
              ],
            }}
            placement="bottomRight"
          >
            <Button type="text">
              <Space>
                <Avatar size="small" icon={<UserOutlined />} />
                {user?.displayName ?? user?.email ?? 'User'}
              </Space>
            </Button>
          </Dropdown>
        </Header>
        <Content style={{ background: token.colorBgLayout }}>
          <Routes>
            <Route path="/" element={<Navigate to="/dashboard" replace />} />
            <Route path="/dashboard" element={<Placeholder title="Dashboard (F4.1)" />} />
            <Route path="/scenarios" element={<ScenariosPage />} />
            <Route path="/scenarios/:id" element={<ScenarioDetailPage />} />
            <Route path="/testcases" element={<TestCasesPage />} />
            <Route path="/playwright" element={<PlaywrightPage />} />
            <Route path="/playwright/:id" element={<PlaywrightDetailPage />} />
            <Route path="/results" element={<ResultsPage />} />
            <Route path="/results/:id" element={<ResultDetailPage />} />
            <Route path="/settings" element={<SettingsPage />} />
            <Route path="/settings/usage" element={<UsagePage />} />
          </Routes>
        </Content>
      </Layout>
    </Layout>
  );
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route
        path="/*"
        element={
          <ProtectedRoute>
            <AppShell />
          </ProtectedRoute>
        }
      />
    </Routes>
  );
}
