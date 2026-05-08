import { Navigate, useLocation } from 'react-router-dom';
import type { ReactNode } from 'react';

import { useAuthStore, type UserRole } from '@/stores/authStore';

interface ProtectedRouteProps {
  children: ReactNode;
  requireRole?: UserRole[];
}

export function ProtectedRoute({ children, requireRole }: ProtectedRouteProps) {
  const location = useLocation();
  const user = useAuthStore((s) => s.user);

  if (!user) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  if (requireRole && requireRole.length > 0 && !requireRole.includes(user.role)) {
    return <Navigate to="/dashboard" replace />;
  }

  return <>{children}</>;
}
