import { FormEvent, useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { LogOut, Plus, Save, Settings, Trash2 } from "lucide-react";
import "./styles.css";

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

type Admin = { username: string };
type Configuration = {
  key: string;
  value: string;
  updatedAt: string;
  updatedBy: string;
};

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    credentials: "include",
    ...init,
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.detail ?? body?.message ?? "Request failed");
  }
  if (response.status === 204) return undefined as T;
  return response.json() as Promise<T>;
}

function Login({ onLogin }: { onLogin: (admin: Admin) => void }) {
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError("");
    try {
      const admin = await request<Admin>("/api/admin/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ username, password }),
      });
      onLogin(admin);
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "Unable to sign in");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth-shell">
      <section className="auth-card">
        <div className="brand-mark"><Settings size={19} /></div>
        <p className="eyebrow">FRAMEPOST CONTROL PLANE</p>
        <h1>Admin console</h1>
        <p className="muted">Manage protected runtime configuration for your Framepost deployment.</p>
        <form onSubmit={submit}>
          <label>Username<input value={username} onChange={(event) => setUsername(event.target.value)} autoComplete="username" required /></label>
          <label>Password<input type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="current-password" required /></label>
          {error && <p className="error">{error}</p>}
          <button className="primary full" disabled={busy}>{busy ? "Signing in..." : "Sign in"}</button>
        </form>
      </section>
    </main>
  );
}

function Dashboard({ admin, onLogout }: { admin: Admin; onLogout: () => void }) {
  const [items, setItems] = useState<Configuration[]>([]);
  const [key, setKey] = useState("");
  const [value, setValue] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [loading, setLoading] = useState(true);

  async function load() {
    try {
      setItems(await request<Configuration[]>("/api/admin/configurations"));
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "Unable to load configurations");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { void load(); }, []);

  async function save(event: FormEvent) {
    event.preventDefault();
    setError("");
    setNotice("");
    try {
      await request<Configuration>(`/api/admin/configurations/${encodeURIComponent(key.trim())}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ value }),
      });
      setKey("");
      setValue("");
      setNotice("Configuration saved.");
      await load();
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "Unable to save configuration");
    }
  }

  async function remove(configurationKey: string) {
    if (!window.confirm(`Delete "${configurationKey}"?`)) return;
    try {
      await request<void>(`/api/admin/configurations/${encodeURIComponent(configurationKey)}`, { method: "DELETE" });
      setItems((current) => current.filter((item) => item.key !== configurationKey));
      setNotice("Configuration deleted.");
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "Unable to delete configuration");
    }
  }

  function edit(item: Configuration) {
    setKey(item.key);
    setValue(item.value);
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-brand"><span className="brand-mark"><Settings size={17} /></span><strong>Framepost Admin</strong></div>
        <div className="topbar-actions"><span className="admin-name">{admin.username}</span><button className="ghost" onClick={onLogout}><LogOut size={16} /> Log out</button></div>
      </header>
      <main className="content">
        <div className="page-heading"><div><p className="eyebrow">RUNTIME OPERATIONS</p><h1>Configuration</h1><p className="muted">Values are stored in MongoDB and take effect when the backend reads them.</p></div></div>
        <section className="panel editor-panel">
          <div className="panel-title"><div><h2>{key ? "Edit configuration" : "Add configuration"}</h2><p className="muted">Use a stable key such as <code>generation.default-model</code>.</p></div><Plus size={20} /></div>
          <form className="config-form" onSubmit={save}>
            <label>Key<input value={key} onChange={(event) => setKey(event.target.value)} placeholder="feature.flag" pattern="[A-Za-z0-9][A-Za-z0-9._-]{0,99}" required /></label>
            <label>Value<textarea value={value} onChange={(event) => setValue(event.target.value)} placeholder="Configuration value" rows={3} /></label>
            <button className="primary" disabled={!key.trim()}><Save size={16} /> Save value</button>
          </form>
          {notice && <p className="notice">{notice}</p>}
          {error && <p className="error">{error}</p>}
        </section>
        <section className="panel">
          <div className="panel-title"><div><h2>Stored values</h2><p className="muted">{items.length} configuration{items.length === 1 ? "" : "s"}</p></div></div>
          {loading ? <p className="muted">Loading...</p> : items.length === 0 ? <div className="empty">No runtime configurations have been added.</div> : (
            <div className="config-list">{items.map((item) => <article className="config-row" key={item.key}><div className="config-copy"><code>{item.key}</code><p>{item.value || <span className="muted">Empty value</span>}</p><small>Updated by {item.updatedBy}</small></div><div className="row-actions"><button className="icon-button" onClick={() => edit(item)} aria-label={`Edit ${item.key}`}><Save size={16} /></button><button className="icon-button danger" onClick={() => void remove(item.key)} aria-label={`Delete ${item.key}`}><Trash2 size={16} /></button></div></article>)}</div>
          )}
        </section>
      </main>
    </div>
  );
}

export default function App() {
  const [admin, setAdmin] = useState<Admin | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    request<Admin>("/api/admin/auth/me").then(setAdmin).catch(() => setAdmin(null)).finally(() => setLoading(false));
  }, []);

  async function logout() {
    await request<void>("/api/admin/auth/logout", { method: "POST" }).catch(() => undefined);
    setAdmin(null);
  }

  if (loading) return <main className="auth-shell"><p className="muted">Loading admin console...</p></main>;
  return admin ? <Dashboard admin={admin} onLogout={() => void logout()} /> : <Login onLogin={setAdmin} />;
}

createRoot(document.getElementById("root")!).render(<App />);
