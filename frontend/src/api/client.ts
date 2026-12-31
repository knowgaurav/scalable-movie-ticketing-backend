import type { ApiTraceEntry } from '../types';

export interface ApiCallOptions {
  method?: string;
  body?: unknown;
  token?: string | null;
  actorLabel?: string;
  customRequestId?: string;
  rawText?: boolean;
}

export interface ApiCallResult<T> {
  ok: boolean;
  status: number;
  data: T | null;
  rawBody: unknown;
  durationMs: number;
  trace: ApiTraceEntry;
}

let traceCounter = 0;

export async function apiRequest<T = unknown>(
  url: string,
  options: ApiCallOptions = {},
  onTrace?: (entry: ApiTraceEntry) => void
): Promise<ApiCallResult<T>> {
  const method = (options.method ?? 'GET').toUpperCase();
  const headers: Record<string, string> = {};

  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  if (options.token) {
    headers['Authorization'] = `Bearer ${options.token}`;
  }
  if (options.customRequestId?.trim()) {
    headers['X-Request-Id'] = options.customRequestId.trim();
  }

  const startedAt = performance.now();
  let status = 0;
  let parsedBody: unknown = null;
  let respHeaders: ApiTraceEntry['headers'] = {};

  try {
    const response = await fetch(url, {
      method,
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
    });

    status = response.status;
    respHeaders = {
      requestId: response.headers.get('X-Request-Id'),
      rateLimitLimit: response.headers.get('X-RateLimit-Limit'),
      rateLimitRemaining: response.headers.get('X-RateLimit-Remaining'),
      retryAfter: response.headers.get('Retry-After'),
      location: response.headers.get('Location'),
      contentType: response.headers.get('Content-Type'),
    };

    const text = await response.text();
    if (text.length > 0) {
      if (options.rawText) {
        parsedBody = text;
      } else {
        try {
          parsedBody = JSON.parse(text);
        } catch {
          parsedBody = text;
        }
      }
    }
  } catch (err) {
    parsedBody = {
      error: 'NETWORK_ERROR',
      detail: err instanceof Error ? err.message : 'Unable to reach backend on localhost:8080',
    };
  }

  const durationMs = Math.round((performance.now() - startedAt) * 10) / 10;
  const trace: ApiTraceEntry = {
    id: `req-${++traceCounter}-${Date.now()}`,
    timestamp: new Date().toLocaleTimeString(),
    actor: options.actorLabel ?? (options.token ? 'Authenticated' : 'Anonymous'),
    method,
    url,
    status,
    durationMs,
    requestBody: options.body,
    responseBody: parsedBody,
    headers: respHeaders,
  };

  onTrace?.(trace);

  const ok = status >= 200 && status < 300;
  return {
    ok,
    status,
    data: ok ? (parsedBody as T) : null,
    rawBody: parsedBody,
    durationMs,
    trace,
  };
}
