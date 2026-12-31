import { useCallback, useRef, useState } from 'react';
import { apiRequest } from './api/client';
import { HttpInspector } from './components/HttpInspector';
import { MovieCatalogLab } from './components/MovieCatalogLab';
import { ObservabilityLab } from './components/ObservabilityLab';
import { SeatBookingLab } from './components/SeatBookingLab';
import type { ApiTraceEntry, AuthResponse, UserSession } from './types';

type Tab = 'auditorium' | 'catalog' | 'ops';

export function App() {
  const [activeTab, setActiveTab] = useState<Tab>('auditorium');
  const [users, setUsers] = useState<UserSession[]>([]);
  const usersRef = useRef<UserSession[]>([]);
  const [activeEmail, setActiveEmail] = useState<string | null>(null);
  const [traces, setTraces] = useState<ApiTraceEntry[]>([]);
  const [customEmail, setCustomEmail] = useState('');
  const [customPassword, setCustomPassword] = useState('password123');
  const [authStatus, setAuthStatus] = useState<string | null>(null);

  const pushTrace = useCallback((entry: ApiTraceEntry) => {
    setTraces((prev) => [entry, ...prev].slice(0, 150));
  }, []);

  const activeUser = users.find((u) => u.email === activeEmail) ?? null;

  const registerAndLogin = useCallback(
    async (label: string, email: string, password: string): Promise<UserSession | null> => {
      const normalized = email.trim().toLowerCase();
      await apiRequest(
        '/api/auth/register',
        { method: 'POST', actorLabel: label, body: { email: normalized, password } },
        pushTrace
      );
      const login = await apiRequest<AuthResponse>(
        '/api/auth/login',
        { method: 'POST', actorLabel: label, body: { email: normalized, password } },
        pushTrace
      );
      if (login.ok && login.data) {
        const session: UserSession = { label, email: normalized, accessToken: login.data.accessToken };
        const updated = [...usersRef.current.filter((u) => u.email !== normalized), session];
        usersRef.current = updated;
        setUsers(updated);
        setActiveEmail(normalized);
        setAuthStatus(`Signed in as ${label}`);
        return session;
      }
      setAuthStatus(`Sign-in failed (${login.status})`);
      return null;
    },
    [pushTrace]
  );

  const ensureDemoUsers = useCallback(async () => {
    let bob = usersRef.current.find((u) => u.email === 'bob@example.com') ?? null;
    let alice = usersRef.current.find((u) => u.email === 'alice@example.com') ?? null;
    if (!bob) {
      bob = await registerAndLogin('Bob', 'bob@example.com', 'password123');
    }
    if (!alice) {
      alice = await registerAndLogin('Alice', 'alice@example.com', 'password123');
    }
    if (alice) {
      setActiveEmail(alice.email);
      setAuthStatus('Alice & Bob ready');
    }
    return { alice, bob };
  }, [registerAndLogin]);

  const handleCustomAuth = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!customEmail.trim()) return;
    const label = customEmail.split('@')[0] || 'User';
    await registerAndLogin(label, customEmail, customPassword);
    setCustomEmail('');
  };

  return (
    <div className="shell">
      <header className="header">
        <div className="header-row">
        <div className="header-title">
          <h1>Box Office Console</h1>
          <span className="header-subtitle">Test the ticketing API by hand or under simulated load</span>
        </div>

        <div className="caller-bar" role="group" aria-label="Active API caller">
          <span className="caller-label">Acting as</span>
          <button
            className={`caller-btn ${activeUser === null ? 'is-active' : ''}`}
            onClick={() => setActiveEmail(null)}
          >
            Anonymous
          </button>
          {users.map((u) => (
            <button
              key={u.email}
              className={`caller-btn ${activeEmail === u.email ? 'is-active' : ''}`}
              onClick={() => setActiveEmail(u.email)}
              title={u.email}
            >
              {u.label}
            </button>
          ))}
          <button className="caller-btn is-setup" onClick={() => void ensureDemoUsers()}>
            Add Alice &amp; Bob
          </button>
        </div>
        </div>

          <div className="nav-strip">
            <nav className="nav-tabs" aria-label="Console sections">
              <button
                className={`nav-tab ${activeTab === 'auditorium' ? 'is-active' : ''}`}
                onClick={() => setActiveTab('auditorium')}
              >
                Seats &amp; simulations
              </button>
              <button
                className={`nav-tab ${activeTab === 'catalog' ? 'is-active' : ''}`}
                onClick={() => setActiveTab('catalog')}
              >
                Catalog &amp; cache
              </button>
              <button
                className={`nav-tab ${activeTab === 'ops' ? 'is-active' : ''}`}
                onClick={() => setActiveTab('ops')}
              >
                Rate limits &amp; metrics
              </button>
            </nav>

            <form onSubmit={(e) => void handleCustomAuth(e)} className="auth-inline">
              <input
                type="email"
                placeholder="Custom email"
                value={customEmail}
                onChange={(e) => setCustomEmail(e.target.value)}
                className="auth-input auth-email"
              />
              <input
                type="password"
                placeholder="Password"
                value={customPassword}
                onChange={(e) => setCustomPassword(e.target.value)}
                className="auth-input auth-password"
              />
              <button type="submit" className="btn btn-sm">
                Sign in
              </button>
              {authStatus && <span className="auth-status">{authStatus}</span>}
            </form>
          </div>
      </header>

      <div className="frame">
        <main className="workbench">

          {activeTab === 'auditorium' && (
            <SeatBookingLab
              activeUser={activeUser}
              users={users}
              onEnsureDemoUsers={ensureDemoUsers}
              onSelectUser={setActiveEmail}
              onTrace={pushTrace}
            />
          )}
          {activeTab === 'catalog' && (
            <MovieCatalogLab activeUser={activeUser} onTrace={pushTrace} />
          )}
          {activeTab === 'ops' && (
            <ObservabilityLab activeUser={activeUser} onTrace={pushTrace} />
          )}
        </main>

        <HttpInspector traces={traces} onClear={() => setTraces([])} />
      </div>
    </div>
  );
}
