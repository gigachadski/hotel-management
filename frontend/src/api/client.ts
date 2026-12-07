import axios, { AxiosError, type AxiosRequestConfig } from 'axios';
import type { ApiErrorBody, AuthResponse } from './types';

/**
 * HTTP-клієнт REST API.
 * Access-токен зберігається лише в пам'яті (не в localStorage — захист від XSS),
 * refresh-токен — у HttpOnly cookie, яку браузер надсилає автоматично.
 * При відповіді 401 клієнт один раз оновлює access-токен і повторює запит.
 */

let accessToken: string | null = null;
let onSessionExpired: (() => void) | null = null;
let onTokenRefreshed: ((auth: AuthResponse) => void) | null = null;

export function setAccessToken(token: string | null) {
  accessToken = token;
}

export function setAuthCallbacks(callbacks: {
  onExpired: () => void;
  onRefreshed: (auth: AuthResponse) => void;
}) {
  onSessionExpired = callbacks.onExpired;
  onTokenRefreshed = callbacks.onRefreshed;
}

export const api = axios.create({ baseURL: '/api', withCredentials: true, timeout: 20000 });

api.interceptors.request.use((config) => {
  if (accessToken) {
    config.headers.Authorization = `Bearer ${accessToken}`;
  }
  return config;
});

let refreshInFlight: Promise<AuthResponse | null> | null = null;

/** Оновлює access-токен за refresh-cookie. Паралельні виклики об'єднуються в один запит. */
export function refreshSession(): Promise<AuthResponse | null> {
  if (!refreshInFlight) {
    refreshInFlight = axios
      .post<AuthResponse>('/api/auth/refresh', null, { withCredentials: true, timeout: 15000 })
      .then((res) => {
        setAccessToken(res.data.accessToken);
        onTokenRefreshed?.(res.data);
        return res.data;
      })
      .catch(() => {
        setAccessToken(null);
        return null;
      })
      .finally(() => {
        refreshInFlight = null;
      });
  }
  return refreshInFlight;
}

api.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const original = error.config as (AxiosRequestConfig & { _retry?: boolean }) | undefined;
    const url = original?.url ?? '';
    if (error.response?.status === 401 && original && !original._retry && !url.startsWith('/auth/')) {
      original._retry = true;
      const refreshed = await refreshSession();
      if (refreshed) {
        return api(original);
      }
      onSessionExpired?.();
    }
    return Promise.reject(error);
  },
);

/** Повідомлення про помилку для користувача. */
export function errorMessage(error: unknown, fallback = 'Не вдалося виконати операцію. Спробуйте ще раз.'): string {
  if (axios.isAxiosError(error)) {
    const body = error.response?.data as ApiErrorBody | undefined;
    if (body?.message) {
      return body.message;
    }
    if (!error.response) {
      return 'Немає зв’язку із сервером. Перевірте підключення до мережі.';
    }
  }
  return fallback;
}

/** Помилки валідації окремих полів, які повернув сервер. */
export function fieldErrors(error: unknown): Record<string, string> {
  if (axios.isAxiosError(error)) {
    const body = error.response?.data as ApiErrorBody | undefined;
    return body?.fieldErrors ?? {};
  }
  return {};
}

export function errorCode(error: unknown): string | undefined {
  if (axios.isAxiosError(error)) {
    return (error.response?.data as ApiErrorBody | undefined)?.code;
  }
  return undefined;
}
