import { FormEvent, useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { LogOut, Settings } from "lucide-react";
import "./styles.css";

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

type Admin = { username: string };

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
        <p className="muted">Sign in to the protected Framepost administration console.</p>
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
  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-brand"><span className="brand-mark"><Settings size={17} /></span><strong>Framepost Admin</strong></div>
        <div className="topbar-actions"><span className="admin-name">{admin.username}</span><button className="ghost" onClick={onLogout}><LogOut size={16} /> Log out</button></div>
      </header>
      <main className="welcome-shell">
        <section className="welcome-card">
          <p className="eyebrow">AUTHENTICATED</p>
          <h1>Welcome, {admin.username}</h1>
          <p className="muted">You are signed in to the Framepost admin console.</p>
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
