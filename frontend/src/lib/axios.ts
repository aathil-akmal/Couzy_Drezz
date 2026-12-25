import axios, {
  type AxiosError,
  type AxiosRequestConfig,
  type InternalAxiosRequestConfig,
} from 'axios';
import { getCartBadgeCount, resetCartBadge } from '../features/cart/cartBadge';
import {
  clearSession,
  getAccessToken,
  getSessionSnapshot,
  notifySessionExpired,
  setSession,
} from '../features/auth/session/authSession';
import type { AuthResponse } from '../features/auth/model/types';

const apiBasePath: string = import.meta.env.VITE_API_BASE_PATH || '/api/v1';

declare module 'axios' {
  interface AxiosRequestConfig {
    /** Skips the single-flight refresh/retry loop (auth endpoints and tests). */
    skipAuthRefresh?: boolean;
    /** Internal marker so a replayed request is never retried twice. */
    _retry?: boolean;
  }
}

/**
 * Shared HTTP client. Feature-owned API functions import this client;
 * components and hooks never talk to Axios directly.
 */
export const httpClient = axios.create({
  baseURL: apiBasePath,
  timeout: 10_000,
  withCredentials: true,
  headers: {
    Accept: 'application/json',
  },
});

/**
 * Bare transport for endpoints that move the refresh cookie and must never go
 * through the response interceptor (refresh itself and logout).
 */
export const cookieTransport = axios.create({
  baseURL: apiBasePath,
  timeout: 10_000,
  withCredentials: true,
  headers: {
    Accept: 'application/json',
  },
});

export const TRUSTED_HEADERS = {
  'X-Requested-With': 'XMLHttpRequest',
} as const;

async function requestRefresh(): Promise<AuthResponse> {
  const { data } = await cookieTransport.post<AuthResponse>(
    '/auth/refresh',
    null,
    { headers: TRUSTED_HEADERS, skipAuthRefresh: true },
  );
  setSession(data.accessToken, data.user);
  return data;
}

let refreshPromise: Promise<AuthResponse> | null = null;

/**
 * Single-flight refresh: concurrent 401 responses share one refresh request so
 * the single-use refresh token is rotated once, never once per failed call.
 */
export function refreshOnce(): Promise<AuthResponse> {
  if (!refreshPromise) {
    refreshPromise = requestRefresh().finally(() => {
      refreshPromise = null;
    });
  }
  return refreshPromise;
}

/**
 * Used when the server revokes the session and refresh can no longer recover.
 * Concurrent failed refreshes all land here, so listeners are notified once,
 * when there was actually local session or cart state to tear down.
 */
export function handleSessionExpired(): void {
  const { accessToken, user } = getSessionSnapshot();
  const hadLocalState =
    accessToken !== null || user !== null || getCartBadgeCount() > 0;
  clearSession();
  resetCartBadge();
  if (hadLocalState) {
    notifySessionExpired();
  }
}

const isAuthEndpoint = (url: string | undefined): boolean =>
  typeof url === 'string' && url.startsWith('/auth/');

httpClient.interceptors.request.use((config) => {
  const token = getAccessToken();
  if (
    token !== null &&
    config.headers.Authorization === undefined &&
    !isAuthEndpoint(config.url)
  ) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

httpClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const config = error.config as
      (InternalAxiosRequestConfig & AxiosRequestConfig) | undefined;
    const status = error.response?.status;

    if (
      config === undefined ||
      status !== 401 ||
      config._retry === true ||
      config.skipAuthRefresh === true ||
      isAuthEndpoint(config.url)
    ) {
      return Promise.reject(error);
    }

    config._retry = true;
    let refreshed: AuthResponse;
    try {
      refreshed = await refreshOnce();
    } catch (refreshError) {
      handleSessionExpired();
      throw refreshError;
    }

    config.headers.Authorization = `Bearer ${refreshed.accessToken}`;
    return httpClient(config);
  },
);
