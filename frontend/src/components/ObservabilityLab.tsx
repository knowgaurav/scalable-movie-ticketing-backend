import { useState } from 'react';
import { apiRequest } from '../api/client';
import type { ApiTraceEntry, UserSession } from '../types';

interface ObservabilityLabProps {
  activeUser: UserSession | null;
  onTrace: (entry: ApiTraceEntry) => void;
}

interface ParsedMetric {
  name: string;
  labels: string;
  value: string;
}

export function ObservabilityLab({ activeUser, onTrace }: ObservabilityLabProps) {
  const [burstCount, setBurstCount] = useState(12);
  const [burstLog, setBurstLog] = useState<{ i: number; status: number; remaining: string; retryAfter: string }[]>([]);
  const [customReqId, setCustomReqId] = useState('boxoffice-trace-01');
  const [metrics, setMetrics] = useState<ParsedMetric[]>([]);
  const [notice, setNotice] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const [busy, setBusy] = useState(false);

  const actorLabel = activeUser ? activeUser.label : 'Anonymous';
  const token = activeUser?.accessToken ?? null;

  const handleCheckProbes = async () => {
    setNotice(null);
    const [hello, live, ready] = await Promise.all([
      apiRequest('/hello', { method: 'GET', actorLabel, customRequestId: customReqId }, onTrace),
      apiRequest('/actuator/health/liveness', { method: 'GET', actorLabel, customRequestId: customReqId }, onTrace),
      apiRequest('/actuator/health/readiness', { method: 'GET', actorLabel, customRequestId: customReqId }, onTrace),
    ]);
    setNotice({
      kind: hello.ok && live.ok && ready.ok ? 'ok' : 'err',
      text: `Probes responded: /hello ${hello.status}, liveness ${live.status}, readiness ${ready.status}. Echoed X-Request-Id: ${hello.trace.headers.requestId ?? 'none'}.`,
    });
  };

  const handleScrapeMetrics = async () => {
    setNotice(null);
    const res = await apiRequest<string>(
      '/actuator/prometheus',
      { method: 'GET', token, actorLabel, rawText: true },
      onTrace
    );
    if (!res.ok || typeof res.data !== 'string') {
      setMetrics([]);
      setNotice({
        kind: 'err',
        text: `Prometheus scrape returned HTTP ${res.status}. Switch to an authenticated caller to access /actuator/prometheus.`,
      });
      return;
    }

    const parsed: ParsedMetric[] = res.data
      .split('\n')
      .filter((line) => line.startsWith('ticketing_') && !line.startsWith('#'))
      .map((line) => {
        const match = /^([a-zA-Z0-9_:]+)(?:\{([^}]*)\})?\s+(.+)$/.exec(line.trim());
        return {
          name: match?.[1] ?? line,
          labels: match?.[2] ?? '',
          value: match?.[3] ?? '',
        };
      });
    setMetrics(parsed);
    setNotice({ kind: 'ok', text: `Loaded ${parsed.length} custom ticketing metrics in ${res.durationMs}ms.` });
  };

  const handleRunBurst = async () => {
    setBusy(true);
    setBurstLog([]);
    setNotice(null);
    const results: { i: number; status: number; remaining: string; retryAfter: string }[] = [];

    for (let i = 1; i <= burstCount; i++) {
      const res = await apiRequest(
        '/api/auth/login',
        {
          method: 'POST',
          actorLabel: `Burst ${i}`,
          body: { email: 'burst-check@example.com', password: 'wrongpassword' },
        },
        onTrace
      );
      results.push({
        i,
        status: res.status,
        remaining: `${res.trace.headers.rateLimitRemaining ?? '?'} / ${res.trace.headers.rateLimitLimit ?? '?'}`,
        retryAfter: res.trace.headers.retryAfter ? `${res.trace.headers.retryAfter}s` : 'none',
      });
      setBurstLog([...results]);
    }

    const throttled = results.filter((r) => r.status === 429).length;
    setNotice({
      kind: throttled > 0 ? 'ok' : 'err',
      text:
        throttled > 0
          ? `Rate limiter blocked ${throttled} of ${burstCount} requests with 429 RATE_LIMIT_EXCEEDED.`
          : `All ${burstCount} requests stayed under the 60/min default window. Send 65 requests or start with RATE_LIMIT_AUTH_MAX=5 to trigger 429.`,
    });
    setBusy(false);
  };

  return (
    <>
      <section className="panel">
        <div className="panel-head">
          <div>
            <h2>Health probes and Prometheus metrics</h2>
            <p>Check liveness and readiness probes with a custom correlation ID, or scrape custom business counters.</p>
          </div>
        </div>

        <div className="flex-row panel-toolbar">
          <input
            value={customReqId}
            onChange={(e) => setCustomReqId(e.target.value)}
            placeholder="X-Request-Id value"
            className="input-wide"
          />
          <button className="btn" onClick={() => void handleCheckProbes()}>
            Check health probes
          </button>
          <button className="btn btn-primary" onClick={() => void handleScrapeMetrics()}>
            Scrape Prometheus ({actorLabel})
          </button>
        </div>

        {notice && (
          <div className={`notice panel-notice ${notice.kind === 'ok' ? 'is-ok' : 'is-err'}`}>
            {notice.text}
          </div>
        )}

        {metrics.length > 0 && (
          <div className="metric-grid">
            {metrics.map((m, idx) => (
              <div key={`${m.name}-${idx}`} className="metric-tile">
                <div className="metric-name">{m.name}</div>
                {m.labels && (
                  <div className="metric-name metric-labels">
                    {m.labels.replace(/application="[^"]*",?/, '')}
                  </div>
                )}
                <div className="metric-value">{m.value}</div>
              </div>
            ))}
          </div>
        )}
      </section>

      <section className="panel">
        <div className="panel-head">
          <div>
            <h2>Auth rate-limit burst</h2>
            <p>
              Sends sequential <code>POST /api/auth/login</code> calls so you can watch{' '}
              <code>X-RateLimit-Remaining</code> count down to <code>429</code>.
            </p>
          </div>
        </div>

        <div className="flex-row panel-toolbar">
          <label htmlFor="burst-size" className="field-label">
            Requests
          </label>
          <input
            id="burst-size"
            type="number"
            min={1}
            max={70}
            value={burstCount}
            onChange={(e) => setBurstCount(Number(e.target.value))}
            className="input-tiny"
          />
          <button className="btn btn-hold" disabled={busy} onClick={() => void handleRunBurst()}>
            Send {burstCount} login calls
          </button>
        </div>

        {burstLog.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Call</th>
                <th>Status</th>
                <th>Remaining</th>
                <th>Retry-After</th>
              </tr>
            </thead>
            <tbody>
              {burstLog.map((row) => (
                <tr key={row.i}>
                  <td className="mono">{row.i}</td>
                  <td>
                    <span className={`code-pill ${row.status === 429 ? 'warn' : 'err'}`}>{row.status}</span>
                  </td>
                  <td className="mono">{row.remaining}</td>
                  <td className="mono">{row.retryAfter}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </>
  );
}
