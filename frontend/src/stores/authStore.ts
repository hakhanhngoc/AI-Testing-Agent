/**
 * Auth state. The JWT lives in an HttpOnly cookie set by the backend on
 * `/api/auth/login`; the FE never sees the token directly. We persist
 * only the `user` object to localStorage so a browser refresh restores
 * the displayed identity until the cookie expires (when the cookie is
 * gone, the next request 401s and we bounce to /login via api/client).
 */

import { create } from 'zustand';
import { persist } from 'zustand/middleware';

export type UserRole =
  | 'QA_ENGINEER'
  | 'QA_LEAD'
  | 'DEVELOPER'
  | 'PM_BA'
  | 'ADMIN'
  | 'PLATFORM_ADMIN';   // P2-S6.5 — cross-tenant ops, RLS bypass

export interface User {
  id: string;
  email: string;
  displayName: string;
  role: UserRole;
}

interface AuthState {
  user: User | null;
  setSession: (user: User) => void;
  setUser: (user: User) => void;
  logout: () => void;
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set) => ({
      user: null,
      setSession: (user) => set({ user }),
      setUser: (user) => set({ user }),
      logout: () => set({ user: null }),
    }),
    {
      name: 'nova.auth',
      partialize: (state) => ({ user: state.user }),
    },
  ),
);

export const isAuthenticated = () => Boolean(useAuthStore.getState().user);
