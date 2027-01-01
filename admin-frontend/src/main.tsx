import { FormEvent, useEffect, useMemo, useState } from "react";
import { createRoot } from "react-dom/client";
import {
  ArrowRight,
  ChevronRight,
  Coins,
  FileCog,
  Home,
  LogOut,
  Plus,
  RefreshCw,
  Save,
  Trash2,
  WandSparkles,
} from "lucide-react";
import { request } from "./api";
import { CostCatalogPage } from "./CostCatalogPage";
import { MarkupPage } from "./MarkupPage";
import { AgentLimitsPage } from "./AgentLimitsPage";
import { GenerationDefinitionsPage } from "./GenerationDefinitionsPage";
import { PlansPage } from "./PlansPage";
import { SubscriptionRequestsPage } from "./SubscriptionRequestsPage";
import { BillingPage } from "./BillingPage";
import { HomepageSettingsPage } from "./HomepageSettingsPage";
import "./styles.css";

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
          className={`sidebar-link${path.startsWith("/homepage") ? " active" : ""}`}
          onClick={() => goTo("/homepage")}
        >
          <Home size={15} /> Homepage
        </button>
        <button
          className={`sidebar-link${path.startsWith("/generation-definitions") ? " active" : ""}`}
          onClick={() => goTo("/generation-definitions")}
        >
          <FileCog size={15} /> Generation definitions
        </button>
        <button
          className={`sidebar-link${path.startsWith("/cost-catalog") ? " active" : ""}`}
          onClick={() => goTo("/cost-catalog")}
        >
          <Coins size={15} /> Cost catalogue
        </button>
        <button
          className={`sidebar-link${path.startsWith("/markup") ? " active" : ""}`}
          onClick={() => goTo("/markup")}
        >
          <Coins size={15} /> Markup settings
        </button>
        <button
          className={`sidebar-link${path.startsWith("/agent-limits") ? " active" : ""}`}
          onClick={() => goTo("/agent-limits")}
        >
          <WandSparkles size={15} /> Agent limits
        </button>
        <p className="sidebar-section-label">Billing</p>
        <button
          className={`sidebar-link${path.startsWith("/plans") ? " active" : ""}`}
          onClick={() => goTo("/plans")}
        >
          <Coins size={15} /> Plans
        </button>
        <button
          className={`sidebar-link${path.startsWith("/subscription-requests") ? " active" : ""}`}
          onClick={() => goTo("/subscription-requests")}
        >
          <Coins size={15} /> Subscription requests
        </button>
        <button
          className={`sidebar-link${path.startsWith("/billing") ? " active" : ""}`}
          onClick={() => goTo("/billing")}
        >
          <Coins size={15} /> Billing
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

type CostCatalogSummary = {
  key: string;
  combinationCount: number;
  pricedCount: number;
};

function HomePage() {
  const [catalogs, setCatalogs] = useState<CostCatalogSummary[]>([]);
  const [catalogError, setCatalogError] = useState("");

  useEffect(() => {
    request<CostCatalogSummary[]>("/api/admin/cost-catalog/catalogs")
      .then(setCatalogs)
      .catch((requestError) =>
        setCatalogError(
          requestError instanceof Error
            ? requestError.message
            : "Unable to load cost catalogues",
        ),
      );
  }, []);

  const totalCombinations = catalogs.reduce(
    (sum, catalog) => sum + catalog.combinationCount,
    0,
  );
  const totalPriced = catalogs.reduce(
    (sum, catalog) => sum + catalog.pricedCount,
    0,
  );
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
        <button
          className="home-shortcut"
          onClick={() => goTo("/cost-catalog")}
        >
          <span className="home-shortcut-icon">
            <Coins size={20} />
          </span>
          <strong>Cost catalogue</strong>
          <span>
            {catalogError ||
              `${totalPriced} of ${totalCombinations} price${totalCombinations === 1 ? "" : "s"} set across ${catalogs.length} catalogue${catalogs.length === 1 ? "" : "s"}.`}
          </span>
          <span className="shortcut-action">
            Open cost catalogue <ArrowRight size={15} />
          </span>
        </button>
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

  useEffect(() => {
    const onPopState = () => setPath(window.location.pathname);
    window.addEventListener("popstate", onPopState);
    return () => window.removeEventListener("popstate", onPopState);
  }, []);

  return (
    <PageFrame admin={admin} onLogout={onLogout} path={path}>
      {path.startsWith("/generation-definitions") ? (
        <GenerationDefinitionsPage />
      ) : path.startsWith("/homepage") ? (
        <HomepageSettingsPage />
      ) : path.startsWith("/cost-catalog") ? (
        <CostCatalogPage />
      ) : path.startsWith("/agent-limits") ? (
        <AgentLimitsPage />
      ) : path.startsWith("/markup") ? (
        <MarkupPage />
      ) : path.startsWith("/plans") ? (
        <PlansPage />
      ) : path.startsWith("/subscription-requests") ? (
        <SubscriptionRequestsPage />
      ) : path.startsWith("/billing") ? (
        <BillingPage />
      ) : (
        <HomePage />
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
