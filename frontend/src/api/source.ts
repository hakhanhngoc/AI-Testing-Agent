import { api, ApiError } from './client';
import { useAuthStore } from '@/stores/authStore';

export interface UploadedSourceInfo {
  id: string;
  filename: string;
  fileSizeBytes: number;
  fileCount: number | null;
  sourceRootPath: string;
  uploadedAt: string;
}

export interface UploadResponse {
  source: UploadedSourceInfo;
  sourceRootPathExists: boolean;
  sourceFileCount: number;
  detectedModules: string[];
  totalEntries: number;
}

export const sourceApi = {
  /** Returns the most recently uploaded source package, or null if none. */
  async getCurrent(): Promise<UploadedSourceInfo | null> {
    // BE returns 204 when there is no upload yet — api.get resolves to undefined
    const result = await api.get<UploadedSourceInfo | undefined>('/source/current');
    return result ?? null;
  },

  /**
   * Multipart upload — uses raw fetch because the api/client wrapper
   * forces JSON encoding.
   */
  async upload(file: File, sourceRootPath: string): Promise<UploadResponse> {
    const form = new FormData();
    form.append('file', file);
    form.append('sourceRootPath', sourceRootPath);

    const baseUrl = import.meta.env.VITE_API_BASE_URL ?? '/api';

    const response = await fetch(`${baseUrl}/source/upload`, {
      method: 'POST',
      body: form,
      credentials: 'include',
    });

    if (response.status === 401) {
      useAuthStore.getState().logout();
    }
    if (!response.ok) {
      let payload = { code: 'upload_failed', message: response.statusText };
      try {
        payload = await response.json();
      } catch {
        // keep default
      }
      throw new ApiError(response.status, payload);
    }
    return (await response.json()) as UploadResponse;
  },
};
