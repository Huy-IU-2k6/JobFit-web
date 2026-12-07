import axios from 'axios';
import type { ApiResponse } from '@/types';

export interface ParsedApiError {
  status: number | null;
  errorCode: string;
  message: string;
  fieldErrors: Record<string, string>;
  retryAfterSeconds: number | null;
}

/**
 * Normalizes Axios and unexpected runtime errors into a consistent UI-safe error object,
 * extracting backend validation fieldErrors and HTTP 429 Retry-After headers when present.
 */
export function parseApiError(error: unknown, fallbackMessage = 'Something went wrong. Please try again.'): ParsedApiError {
  if (axios.isAxiosError<ApiResponse<unknown>>(error)) {
    const status = error.response?.status ?? null;
    const payload = error.response?.data;
    const retryHeader = error.response?.headers?.['retry-after'];
    const parsedRetry = retryHeader ? Number.parseInt(String(retryHeader), 10) : Number.NaN;
    const retryAfterSeconds = Number.isFinite(parsedRetry) && parsedRetry > 0 ? parsedRetry : null;

    if (!error.response) {
      return {
        status: null,
        errorCode: 'NETWORK_ERROR',
        message: 'Unable to reach the JobFit server. Please check your connection and try again.',
        fieldErrors: {},
        retryAfterSeconds: null,
      };
    }

    if (status === 429) {
      return {
        status,
        errorCode: payload?.errorCode ?? 'RATE_LIMIT_EXCEEDED',
        message:
          payload?.message ??
          `Too many failed attempts. Please wait ${retryAfterSeconds ?? 60} seconds before trying again.`,
        fieldErrors: payload?.fieldErrors ?? {},
        retryAfterSeconds: retryAfterSeconds ?? 60,
      };
    }

    return {
      status,
      errorCode: payload?.errorCode ?? 'API_ERROR',
      message: payload?.message ?? fallbackMessage,
      fieldErrors: payload?.fieldErrors ?? {},
      retryAfterSeconds,
    };
  }

  if (error instanceof Error) {
    return {
      status: null,
      errorCode: 'CLIENT_ERROR',
      message: error.message || fallbackMessage,
      fieldErrors: {},
      retryAfterSeconds: null,
    };
  }

  return {
    status: null,
    errorCode: 'UNKNOWN_ERROR',
    message: fallbackMessage,
    fieldErrors: {},
    retryAfterSeconds: null,
  };
}
