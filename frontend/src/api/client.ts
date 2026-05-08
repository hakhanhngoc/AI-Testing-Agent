/**
 * Thin fetch wrapper. Auth rides on the HttpOnly `nova_access_token`
 * cookie set by `/api/auth/login` — `credentials: 'include'` makes every
 * request carry it automatically.
 *
 * Every BE response that is not 2xx throws an `ApiError` with parsed
 * `{ code, message, fieldErrors }`.
 */

import { useAuthStore } from '@/stores/authStore';

const DEFAULT_BASE_URL = '/api';

export interface ApiErrorPayload {
  code: string;
  message: string;
  fieldErrors?: Record<string, string[]>;
}

export class ApiError extends Error {
  status: number;
  code: string;
  fieldErrors?: Record<string, string[]>;

  constructor(status: number, payload: ApiErrorPayload) {
    super(payload.message);
    this.status = status;
    this.code = payload.code;
    this.fieldErrors = payload.fieldErrors;
  }
}

interface RequestOptions extends Omit<RequestInit, 'body'> {
  body?: unknown;
}

async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { body, headers, ...rest } = options;

  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? DEFAULT_BASE_URL;
  const url = `${baseUrl}${path.startsWith('/') ? path : `/${path}`}`;

  const finalHeaders: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(headers as Record<string, string> | undefined),
  };

  const response = await fetch(url, {
    ...rest,
    headers: finalHeaders,
    body: body === undefined ? undefined : JSON.stringify(body),
    credentials: 'include',
  });

  if (response.status === 401) {
    // Stale/missing cookie → clear in-memory user so ProtectedRoute bounces to /login
    useAuthStore.getState().logout();
  }

  if (!response.ok) {
    let payload: ApiErrorPayload = { code: 'unknown_error', message: response.statusText };
    try {
      payload = (await response.json()) as ApiErrorPayload;
    } catch {
      // response not JSON, keep default
    }
    throw new ApiError(response.status, payload);
  }

  if (response.status === 204) {
    return undefined as T;
  }

  return (await response.json()) as T;
}

export const api = {
  get: <T>(path: string, opts?: RequestOptions) => request<T>(path, { ...opts, method: 'GET' }),
  post: <T>(path: string, body?: unknown, opts?: RequestOptions) =>
    request<T>(path, { ...opts, method: 'POST', body }),
  put: <T>(path: string, body?: unknown, opts?: RequestOptions) =>
    request<T>(path, { ...opts, method: 'PUT', body }),
  patch: <T>(path: string, body?: unknown, opts?: RequestOptions) =>
    request<T>(path, { ...opts, method: 'PATCH', body }),
  delete: <T>(path: string, opts?: RequestOptions) => request<T>(path, { ...opts, method: 'DELETE' }),
};
