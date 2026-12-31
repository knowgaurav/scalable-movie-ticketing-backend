import { useState } from 'react';
import type { ApiTraceEntry } from '../types';

interface HttpInspectorProps {
  traces: ApiTraceEntry[];
  onClear: () => void;
}

function statusTone(status: number): string {
  if (status >= 200 && status < 300) return 'ok';
  if (status === 409 || status === 429) return 'warn';
  return 'err';
}

function problemCode(body: unknown): string | null {
  if (body && typeof body === 'object' && 'errorCode' in body) {
    const value = (body as { errorCode?: unknown }).errorCode;
    return typeof value === 'string' ? value : null;
  }
  return null;
}

export function HttpInspector({ traces, onClear }: HttpInspectorProps) {
  const [filter, setFilter] = useState<'all' | '2xx' | 'errors'>('all');
  const [expandedId, setExpandedId] = useState<string | null>(null);

  const visible = traces.filter((entry) => {
    if (filter === '2xx') return entry.status >= 200 && entry.status < 300;
    if (filter === 'errors') return entry.status === 0 || entry.status >= 400;
    return true;
  });

  return (
    <aside className="inspector" aria-label="Network log">
      <div className="inspector-head">
        <div>
          <h2>Network log</h2>
          <div className="inspector-count">
            {traces.length} request{traces.length === 1 ? '' : 's'} recorded
          </div>
        </div>
        <div className="flex-row tight">
          <select
            aria-label="Filter network requests"
            value={filter}
            onChange={(e) => setFilter(e.target.value as 'all' | '2xx' | 'errors')}
            className="select-sm"
          >
            <option value="all">All</option>
            <option value="2xx">2xx success</option>
            <option value="errors">Errors</option>
          </select>
          <button className="btn btn-sm" onClick={onClear}>
            Clear
          </button>
        </div>
      </div>

      <div className="inspector-body">
        {visible.length === 0 && (
          <div className="notice">
            Requests made from the console appear here with status codes, latency, rate-limit headers, and RFC 9457
            error payloads.
          </div>
        )}

        {visible.map((entry) => {
          const isOpen = expandedId === entry.id;
          const code = problemCode(entry.responseBody);
          return (
            <div key={entry.id} className="trace-card">
              <button
                className="trace-trigger"
                aria-expanded={isOpen}
                onClick={() => setExpandedId(isOpen ? null : entry.id)}
              >
                <div className="trace-line">
                  <div className="flex-row tight trace-left">
                    <span className={`code-pill ${statusTone(entry.status)}`}>
                      {entry.status === 0 ? 'ERR' : entry.status}
                    </span>
                    <span className="code-pill method">{entry.method}</span>
                    <span className="trace-url">{entry.url}</span>
                  </div>
                  <span className="trace-meta mono trace-latency">
                    {entry.durationMs}ms
                  </span>
                </div>

                <div className="trace-line">
                  <span className="trace-meta">
                    {entry.actor} at {entry.timestamp}
                  </span>
                  {code ? (
                    <span className="code-pill err">{code}</span>
                  ) : entry.headers.rateLimitRemaining !== null && entry.headers.rateLimitRemaining !== undefined ? (
                    <span className="trace-meta mono">
                      {entry.headers.rateLimitRemaining}/{entry.headers.rateLimitLimit} left
                    </span>
                  ) : null}
                </div>
              </button>

              {isOpen && (
                <div className="trace-expand">
                  <div className="trace-headers">
                    {entry.headers.requestId && (
                      <div>
                        Request ID: <code>{entry.headers.requestId}</code>
                      </div>
                    )}
                    {entry.headers.location && (
                      <div>
                        Location: <code>{entry.headers.location}</code>
                      </div>
                    )}
                    {entry.headers.rateLimitLimit && (
                      <div>
                        Rate limit: <code>{entry.headers.rateLimitRemaining}</code> of{' '}
                        <code>{entry.headers.rateLimitLimit}</code> remaining
                        {entry.headers.retryAfter ? ` (retry in ${entry.headers.retryAfter}s)` : ''}
                      </div>
                    )}
                  </div>

                  {entry.requestBody !== undefined && (
                    <>
                      <div className="trace-meta">Request body</div>
                      <pre>{JSON.stringify(entry.requestBody, null, 2)}</pre>
                    </>
                  )}

                  <div className="trace-meta">Response body</div>
                  <pre>
                    {typeof entry.responseBody === 'string'
                      ? entry.responseBody.slice(0, 2200)
                      : JSON.stringify(entry.responseBody, null, 2)}
                  </pre>
                </div>
              )}
            </div>
          );
        })}
      </div>
    </aside>
  );
}
