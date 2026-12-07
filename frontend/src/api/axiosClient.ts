import axios, { type AxiosError, type InternalAxiosRequestConfig } from 'axios';
import type { ApiResponse, AuthResponse } from '@/types';
import { tokenStorage } from './tokenStorage';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api/v1';

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

interface QueuedRequest {
  resolve: (accessToken: string) => void;
  reject: (error: unknown) => void;
}

const AUTH_SKIP_REFRESH_PATHS = [
  '/auth/login',
  '/auth/register',
  '/auth/refresh',
  '/auth/verify-email',
];

let isRefreshing = false;
let refreshQueue: QueuedRequest[] = [];

function flushQueue(error: unknown, newAccessToken: string | null): void {
  refreshQueue.forEach(({ resolve, reject }) => {
    if (error || !newAccessToken) {
      reject(error);
    } else {
      resolve(newAccessToken);
    }
  });
  refreshQueue = [];
}

/**
 * Shared Axios HTTP client configured with automatic Bearer JWT attachment
 * and a single-flight 401 refresh-token retry queue.
 */
export const axiosClient = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 15_000,
});

axiosClient.interceptors.request.use((config) => {
  const token = tokenStorage.getAccessToken();
  if (token && config.headers) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

axiosClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as RetryableRequestConfig | undefined;
    const status = error.response?.status;
    const requestUrl = originalRequest?.url ?? '';

    const shouldSkipRefresh =
      !originalRequest ||
      originalRequest._retry ||
      status !== 401 ||
      AUTH_SKIP_REFRESH_PATHS.some((path) => requestUrl.includes(path));

    if (shouldSkipRefresh) {
      return Promise.reject(error);
    }

    const refreshToken = tokenStorage.getRefreshToken();
    if (!refreshToken) {
      tokenStorage.clear();
      tokenStorage.notifySessionExpired();
      return Promise.reject(error);
    }

    // Queue concurrent 401 requests behind the active refresh call so only one token rotation occurs.
    if (isRefreshing) {
      return new Promise<string>((resolve, reject) => {
        refreshQueue.push({ resolve, reject });
      }).then((newAccessToken) => {
        originalRequest._retry = true;
        originalRequest.headers.Authorization = `Bearer ${newAccessToken}`;
        return axiosClient(originalRequest);
      });
    }

    originalRequest._retry = true;
    isRefreshing = true;

    try {
      const refreshResponse = await axios.post<ApiResponse<AuthResponse>>(
        `${API_BASE_URL}/auth/refresh`,
        { refreshToken },
        { headers: { 'Content-Type': 'application/json' }, timeout: 15_000 },
      );

      const authData = refreshResponse.data.data;
      if (!authData?.accessToken || !authData?.refreshToken) {
        throw new Error('Malformed refresh response.');
      }

      tokenStorage.setSession(authData.accessToken, authData.refreshToken, authData.user);
      flushQueue(null, authData.accessToken);

      originalRequest.headers.Authorization = `Bearer ${authData.accessToken}`;
      return axiosClient(originalRequest);
    } catch (refreshError) {
      flushQueue(refreshError, null);
      tokenStorage.clear();
      tokenStorage.notifySessionExpired();
      return Promise.reject(refreshError);
    } finally {
      isRefreshing = false;
    }
  },
);
