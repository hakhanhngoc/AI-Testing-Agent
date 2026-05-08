import { api } from './client';
import type { User } from '@/stores/authStore';

export interface LoginRequest {
  email: string;
  password: string;
}

export interface LoginResponse {
  expiresInSeconds: number;
  user: User;
}

export const authApi = {
  login: (req: LoginRequest) => api.post<LoginResponse>('/auth/login', req),

  me: () => api.get<User>('/auth/me'),

  // Server-side cookie clear. Fire-and-forget — even if it 401s (cookie
  // already gone) the in-memory state still gets reset on the FE side
  // via authStore.logout().
  logout: () => api.post<{ status: string }>('/auth/logout'),
};
