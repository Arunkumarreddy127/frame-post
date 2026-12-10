import { FormEvent, useEffect, useMemo, useState } from "react";
import { createRoot } from "react-dom/client";
import {
  ArrowRight,
  CheckCircle2,
  ChevronRight,
  FileCog,
  Home,
  LogOut,
  Plus,
  RefreshCw,
  Save,
  Trash2,
  WandSparkles,
} from "lucide-react";
import "./styles.css";

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? "";

type Admin = { username: string };
type GenerationDefinition = {
  key: string;
  provider: string;
  operation: string;
  tool: string;
  label: string;
  description: string;
  group: string;
  enabled: boolean;
  inputs: unknown[];
  execution: Record<string, unknown>;
  output: Record<string, unknown>;
  version?: number;
};

type DefinitionDraft = Omit<
  GenerationDefinition,
  "inputs" | "execution" | "output"
> & {
  inputs: string;
  execution: string;
  output: string;
};

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    credentials: "include",
    ...init,
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(
      body?.detail ?? body?.message ?? body?.error ?? "Request failed",
    );
  }
  if (response.status === 204) return undefined as T;
  return response.json() as Promise<T>;
}

function goTo(path: string) {
  window.history.pushState({}, "", path);
  window.dispatchEvent(new PopStateEvent("popstate"));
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
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to sign in",
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth-shell">
      <section className="auth-card">
        <div className="brand-mark">F</div>
        <p className="eyebrow">FRAMEPOST ADMIN</p>
        <h1>Welcome back</h1>
        <p className="muted">
          Sign in to manage the tools that power Framepost generation.
        </p>
        <form onSubmit={submit}>
          <label>
            Username
            <input
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              autoComplete="username"
              required
            />
          </label>
          <label>
            Password
            <input
              type="password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              autoComplete="current-password"
              required
            />
          </label>
          {error && <p className="error">{error}</p>}
          <button className="primary full" disabled={busy}>
            {busy ? "Signing in..." : "Sign in"}
          </button>
        </form>
      </section>
    </main>
  );
}

function AppHeader({
  admin,
  onLogout,
}: {
  admin: Admin;
  onLogout: () => void;
}) {
  return (
    <header className="app-header">
      <div className="app-header-inner">
        <button
          className="brand-mark brand-button"
          onClick={() => goTo("/")}
          aria-label="Framepost admin home"
        >
          FRAMEPOST
        </button>
        <div className="user-info">
          <span>{admin.username}</span>
          <button className="user-logout" onClick={onLogout}>
            <LogOut size={14} /> Log out
          </button>
        </div>
      </div>
    </header>
  );
}

function AdminSidebar({ path }: { path: string }) {
  return (
    <aside className="app-sidebar">
      <nav className="sidebar-nav" aria-label="Admin navigation">
        <p className="sidebar-section-label">Workspace</p>
        <button
          className={`sidebar-link${path === "/" ? " active" : ""}`}
          onClick={() => goTo("/")}
        >
          <Home size={15} /> Home
        </button>
        <button
          className={`sidebar-link${path.startsWith("/generation-definitions") ? " active" : ""}`}
          onClick={() => goTo("/generation-definitions")}
        >
          <FileCog size={15} /> Generation definitions
        </button>
      </nav>
    </aside>
  );
}

function PageFrame({
  admin,
  onLogout,
  path,
  children,
}: {
  admin: Admin;
  onLogout: () => void;
  path: string;
  children: React.ReactNode;
}) {
  return (
    <div className="shell app-shell">
      <AppHeader admin={admin} onLogout={onLogout} />
      <div className="app-body">
        <AdminSidebar path={path} />
        <main className="app-main">
          <div className="app-main-surface">{children}</div>
        </main>
      </div>
    </div>
  );
}

function HomePage({
  definitions,
  loadError,
}: {
  definitions: GenerationDefinition[];
  loadError: string;
}) {
  const enabledCount = definitions.filter(
    (definition) => definition.enabled,
  ).length;
  return (
    <section className="home-page">
      <div className="home-page-intro">
        <p className="eyebrow">FRAMEPOST ADMIN</p>
        <h1 className="app-page-title">Good to see you.</h1>
        <p className="app-page-description">
          Manage your Framepost workspace from one place.
        </p>
      </div>
      <div className="home-shortcuts">
        <button
          className="home-shortcut"
          onClick={() => goTo("/generation-definitions")}
        >
          <span className="home-shortcut-icon">
            <WandSparkles size={20} />
          </span>
          <strong>Generation definitions</strong>
          <span>
            Create, edit, and enable the tools available in Framepost.
          </span>
          <span className="shortcut-action">
            Open definitions <ArrowRight size={15} />
          </span>
        </button>
        <div className="home-shortcut home-stat-card">
          <span className="home-shortcut-icon">
            <CheckCircle2 size={20} />
          </span>
          <strong>
            {loadError
              ? "Unable to load definitions"
              : `${enabledCount} active definition${enabledCount === 1 ? "" : "s"}`}
          </strong>
          <span>
            {loadError ||
              "Currently enabled for the Framepost creation experience."}
          </span>
          <span className="shortcut-meta">
            {loadError
              ? "Check your admin session and backend"
              : `${definitions.length} total definition${definitions.length === 1 ? "" : "s"}`}
          </span>
        </div>
      </div>
    </section>
  );
}

function toDraft(definition: GenerationDefinition): DefinitionDraft {
  return {
    key: definition.key,
    provider: definition.provider,
    operation: definition.operation,
    tool: definition.tool,
    label: definition.label,
    description: definition.description,
    group: definition.group,
    enabled: definition.enabled,
    inputs: JSON.stringify(definition.inputs, null, 2),
    execution: JSON.stringify(definition.execution, null, 2),
    output: JSON.stringify(definition.output, null, 2),
    version: definition.version,
  };
}

function emptyDraft(): DefinitionDraft {
  return {
    key: "new-definition",
    provider: "OPENAI",
    operation: "IMAGE_GENERATION",
    tool: "IMAGE",
    label: "New definition",
    description: "",
    group: "AI",
    enabled: false,
    inputs: JSON.stringify(
      [{ name: "prompt", type: "textarea", label: "Prompt", required: true }],
      null,
      2,
    ),
    execution: JSON.stringify({ type: "OPENAI_IMAGE" }, null, 2),
    output: JSON.stringify(
      { type: "image", contentType: "image/png", extensions: ["png"] },
      null,
      2,
    ),
  };
}

function GenerationDefinitionsPage() {
  const [definitions, setDefinitions] = useState<GenerationDefinition[]>([]);
  const [selectedKey, setSelectedKey] = useState("");
  const [draft, setDraft] = useState<DefinitionDraft | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  async function loadDefinitions(selectKey?: string) {
    setLoading(true);
    setError("");
    try {
      const result = await request<GenerationDefinition[]>(
        "/api/admin/generation-definitions",
      );
      setDefinitions(result);
      const key = selectKey ?? selectedKey ?? result[0]?.key ?? "";
      const selected = result.find((item) => item.key === key) ?? result[0];
      setSelectedKey(selected?.key ?? "");
      setDraft(selected ? toDraft(selected) : null);
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to load definitions",
      );
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadDefinitions();
  }, []);

  function selectDefinition(key: string) {
    const definition = definitions.find((item) => item.key === key);
    if (!definition) return;
    setSelectedKey(key);
    setDraft(toDraft(definition));
    setMessage("");
    setError("");
  }

  function updateDraft(field: keyof DefinitionDraft, value: string | boolean) {
    setDraft((current) => (current ? { ...current, [field]: value } : current));
    setMessage("");
    setError("");
  }

  async function saveDefinition() {
    if (!draft) return;
    setBusy(true);
    setMessage("");
    setError("");
    try {
      const parseField = (field: "inputs" | "execution" | "output") => {
        try {
          return JSON.parse(draft[field]);
        } catch {
          throw new Error(`${field} must contain valid JSON`);
        }
      };
      const definition: GenerationDefinition = {
        key: draft.key.trim(),
        provider: draft.provider,
        operation: draft.operation,
        tool: draft.tool,
        label: draft.label.trim(),
        description: draft.description.trim(),
        group: draft.group.trim(),
        enabled: draft.enabled,
        inputs: parseField("inputs"),
        execution: parseField("execution"),
        output: parseField("output"),
      };
      if (!definition.key || !definition.label)
        throw new Error("Key and label are required");
      if (selectedKey && definition.key !== selectedKey) {
        throw new Error("The key cannot be changed for an existing definition");
      }
      const exists = Boolean(selectedKey);
      const saved = await request<GenerationDefinition>(
        exists
          ? `/api/admin/generation-definitions/${encodeURIComponent(selectedKey)}`
          : "/api/admin/generation-definitions",
        {
          method: exists ? "PUT" : "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(definition),
        },
      );
      setMessage("Definition saved.");
      await loadDefinitions(saved.key);
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to save definition",
      );
    } finally {
      setBusy(false);
    }
  }

  async function deleteDefinition() {
    if (!selectedKey || !window.confirm(`Delete ${selectedKey}?`)) return;
    setBusy(true);
    setError("");
    try {
      await request<void>(
        `/api/admin/generation-definitions/${encodeURIComponent(selectedKey)}`,
        { method: "DELETE" },
      );
      setMessage("Definition deleted.");
      await loadDefinitions();
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to delete definition",
      );
    } finally {
      setBusy(false);
    }
  }

  const selectedDefinition = useMemo(
    () => definitions.find((item) => item.key === selectedKey),
    [definitions, selectedKey],
  );

  return (
    <section className="definitions-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">CONFIGURATION</p>
          <h1 className="app-page-title">Generation definitions</h1>
          <p className="app-page-description">
            Control which generation tools are available to Framepost users.
          </p>
        </div>
        <button
          className="secondary-button"
          onClick={() => void loadDefinitions()}
          disabled={loading}
        >
          <RefreshCw size={15} /> Refresh
        </button>
      </div>
      <div className="definitions-layout">
        <aside className="definitions-list-panel">
          <div className="panel-heading">
            <div>
              <strong>All definitions</strong>
              <span>{definitions.length} configured</span>
            </div>
            <button
              className="icon-button"
              onClick={() => {
                setSelectedKey("");
                setDraft(emptyDraft());
                setMessage("");
                setError("");
              }}
              title="Create definition"
            >
              <Plus size={17} />
            </button>
          </div>
          {loading && (
            <p className="muted panel-empty">Loading definitions...</p>
          )}
          {!loading && definitions.length === 0 && (
            <p className="muted panel-empty">
              No definitions yet. Create your first one.
            </p>
          )}
          <div className="definition-list">
            {definitions.map((definition) => (
              <button
                className={`definition-item${selectedKey === definition.key ? " selected" : ""}`}
                key={definition.key}
                onClick={() => selectDefinition(definition.key)}
              >
                <span className="definition-item-top">
                  <strong>{definition.label || definition.key}</strong>
                  <ChevronRight size={15} />
                </span>
                <span className="definition-item-meta">
                  {definition.provider} · {definition.operation}
                </span>
                <span
                  className={`status-pill${definition.enabled ? " enabled" : ""}`}
                >
                  {definition.enabled ? "Enabled" : "Disabled"}
                </span>
              </button>
            ))}
          </div>
        </aside>
        <section className="definition-editor">
          {draft ? (
            <>
              <div className="editor-heading">
                <div>
                  <p className="eyebrow">
                    {selectedDefinition ? "EDIT DEFINITION" : "NEW DEFINITION"}
                  </p>
                  <h2>{draft.label || "Untitled definition"}</h2>
                </div>
                <label className="toggle-label">
                  <input
                    type="checkbox"
                    checked={draft.enabled}
                    onChange={(event) =>
                      updateDraft("enabled", event.target.checked)
                    }
                  />
                  <span>Enabled</span>
                </label>
              </div>
              <div className="editor-form">
                <label>
                  Key
                  <input
                    value={draft.key}
                    readOnly={Boolean(selectedKey)}
                    onChange={(event) => updateDraft("key", event.target.value)}
                  />
                </label>
                <label>
                  Label
                  <input
                    value={draft.label}
                    onChange={(event) =>
                      updateDraft("label", event.target.value)
                    }
                  />
                </label>
                <label>
                  Provider
                  <select
                    value={draft.provider}
                    onChange={(event) =>
                      updateDraft("provider", event.target.value)
                    }
                  >
                    <option>OPENAI</option>
                    <option>RUNNINGHUB</option>
                  </select>
                </label>
                <label>
                  Operation
                  <select
                    value={draft.operation}
                    onChange={(event) =>
                      updateDraft("operation", event.target.value)
                    }
                  >
                    <option>IMAGE_GENERATION</option>
                    <option>VIDEO_GENERATION</option>
                    <option>UPSCALE</option>
                  </select>
                </label>
                <label>
                  Tool
                  <input
                    value={draft.tool}
                    onChange={(event) =>
                      updateDraft("tool", event.target.value)
                    }
                  />
                </label>
                <label>
                  Group
                  <input
                    value={draft.group}
                    onChange={(event) =>
                      updateDraft("group", event.target.value)
                    }
                  />
                </label>
                <label className="wide">
                  Description
                  <textarea
                    rows={3}
                    value={draft.description}
                    onChange={(event) =>
                      updateDraft("description", event.target.value)
                    }
                  />
                </label>
                <label>
                  Inputs JSON
                  <textarea
                    className="json-input"
                    rows={10}
                    value={draft.inputs}
                    onChange={(event) =>
                      updateDraft("inputs", event.target.value)
                    }
                    spellCheck={false}
                  />
                </label>
                <label>
                  Execution JSON
                  <textarea
                    className="json-input"
                    rows={10}
                    value={draft.execution}
                    onChange={(event) =>
                      updateDraft("execution", event.target.value)
                    }
                    spellCheck={false}
                  />
                </label>
                <label className="wide">
                  Output JSON
                  <textarea
                    className="json-input"
                    rows={8}
                    value={draft.output}
                    onChange={(event) =>
                      updateDraft("output", event.target.value)
                    }
                    spellCheck={false}
                  />
                </label>
              </div>
              <div className="editor-footer">
                <div>
                  {message && <p className="success">{message}</p>}
                  {error && <p className="error">{error}</p>}
                </div>
                <div className="editor-actions">
                  {selectedKey && (
                    <button
                      className="danger-button"
                      onClick={() => void deleteDefinition()}
                      disabled={busy}
                    >
                      <Trash2 size={15} /> Delete
                    </button>
                  )}
                  <button
                    className="primary"
                    onClick={() => void saveDefinition()}
                    disabled={busy}
                  >
                    <Save size={15} /> {busy ? "Saving..." : "Save definition"}
                  </button>
                </div>
              </div>
            </>
          ) : (
            <div className="empty-editor">
              <FileCog size={34} />
              <h2>Select a definition</h2>
              <p className="muted">
                Choose a definition from the list or create a new one to get
                started.
              </p>
              <button
                className="primary"
                onClick={() => {
                  setSelectedKey("");
                  setDraft(emptyDraft());
                }}
              >
                <Plus size={15} /> Create definition
              </button>
            </div>
          )}
        </section>
      </div>
    </section>
  );
}

function AuthenticatedApp({
  admin,
  onLogout,
}: {
  admin: Admin;
  onLogout: () => void;
}) {
  const [path, setPath] = useState(window.location.pathname);
  const [definitions, setDefinitions] = useState<GenerationDefinition[]>([]);
  const [definitionsError, setDefinitionsError] = useState("");

  useEffect(() => {
    const onPopState = () => setPath(window.location.pathname);
    window.addEventListener("popstate", onPopState);
    return () => window.removeEventListener("popstate", onPopState);
  }, []);

  useEffect(() => {
    setDefinitionsError("");
    request<GenerationDefinition[]>("/api/admin/generation-definitions")
      .then(setDefinitions)
      .catch((requestError) => {
        setDefinitions([]);
        setDefinitionsError(
          requestError instanceof Error
            ? requestError.message
            : "Unable to load definitions",
        );
      });
  }, [path]);

  return (
    <PageFrame admin={admin} onLogout={onLogout} path={path}>
      {path.startsWith("/generation-definitions") ? (
        <GenerationDefinitionsPage />
      ) : (
        <HomePage definitions={definitions} loadError={definitionsError} />
      )}
    </PageFrame>
  );
}

export default function App() {
  const [admin, setAdmin] = useState<Admin | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    request<Admin>("/api/admin/auth/me")
      .then(setAdmin)
      .catch(() => setAdmin(null))
      .finally(() => setLoading(false));
  }, []);

  async function logout() {
    await request<void>("/api/admin/auth/logout", { method: "POST" }).catch(
      () => undefined,
    );
    setAdmin(null);
    goTo("/");
  }

  if (loading)
    return (
      <main className="auth-shell">
        <p className="muted">Loading Framepost...</p>
      </main>
    );
  return admin ? (
    <AuthenticatedApp admin={admin} onLogout={() => void logout()} />
  ) : (
    <Login onLogin={setAdmin} />
  );
}

createRoot(document.getElementById("root")!).render(<App />);
