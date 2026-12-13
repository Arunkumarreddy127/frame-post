import { FormEvent, useEffect, useState } from "react";
import { Plus, Save } from "lucide-react";
import { errorMessage, request } from "./api";

type Recurrence = "NONE" | "MONTHLY" | "YEARLY";

type Plan = {
  id: string;
  name: string;
  description: string;
  credits: number;
  priceUsd: number;
  creditValidityDays: number | null;
  recurrence: Recurrence;
  active: boolean;
  sortOrder: number;
};

type PlanDraft = {
  name: string;
  description: string;
  credits: string;
  priceUsd: string;
  noExpiry: boolean;
  creditValidityDays: string;
  recurrence: Recurrence;
  active: boolean;
  sortOrder: string;
};

const EMPTY_DRAFT: PlanDraft = {
  name: "",
  description: "",
  credits: "",
  priceUsd: "",
  noExpiry: true,
  creditValidityDays: "",
  recurrence: "NONE",
  active: true,
  sortOrder: "0",
};

function toDraft(plan: Plan): PlanDraft {
  return {
    name: plan.name,
    description: plan.description ?? "",
    credits: String(plan.credits),
    priceUsd: String(plan.priceUsd),
    noExpiry: plan.creditValidityDays == null,
    creditValidityDays:
      plan.creditValidityDays == null ? "" : String(plan.creditValidityDays),
    recurrence: plan.recurrence,
    active: plan.active,
    sortOrder: String(plan.sortOrder),
  };
}

function creditsPerUsd(credits: string, price: string) {
  const c = Number(credits);
  const p = Number(price);
  if (!credits || !price || !Number.isFinite(c) || !Number.isFinite(p) || p <= 0)
    return null;
  return c / p;
}

export function PlansPage() {
  const [plans, setPlans] = useState<Plan[]>([]);
  const [editingId, setEditingId] = useState<string | "new" | null>(null);
  const [draft, setDraft] = useState<PlanDraft>(EMPTY_DRAFT);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  async function load() {
    setPlans(await request<Plan[]>("/api/admin/subscription-plans"));
  }

  useEffect(() => {
    load()
      .catch((caught: unknown) =>
        setError(errorMessage(caught, "Unable to load plans")),
      )
      .finally(() => setLoading(false));
  }, []);

  function update<K extends keyof PlanDraft>(key: K, value: PlanDraft[K]) {
    setDraft((current) => ({ ...current, [key]: value }));
    setMessage("");
  }

  function startNew() {
    setEditingId("new");
    setDraft(EMPTY_DRAFT);
    setMessage("");
    setError("");
  }

  function startEdit(plan: Plan) {
    setEditingId(plan.id);
    setDraft(toDraft(plan));
    setMessage("");
    setError("");
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!editingId) return;
    const body = {
      name: draft.name.trim(),
      description: draft.description.trim(),
      credits: Number(draft.credits),
      priceUsd: Number(draft.priceUsd),
      creditValidityDays: draft.noExpiry
        ? null
        : Number(draft.creditValidityDays),
      recurrence: draft.recurrence,
      active: draft.active,
      sortOrder: Number(draft.sortOrder || 0),
    };
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await request<Plan>(
        editingId === "new"
          ? "/api/admin/subscription-plans"
          : `/api/admin/subscription-plans/${encodeURIComponent(editingId)}`,
        {
          method: editingId === "new" ? "POST" : "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        },
      );
      await load();
      setMessage(editingId === "new" ? "Plan created." : "Plan saved.");
      setEditingId(null);
    } catch (caught: unknown) {
      setError(errorMessage(caught, "Unable to save plan"));
    } finally {
      setBusy(false);
    }
  }

  const ratio = creditsPerUsd(draft.credits, draft.priceUsd);

  if (loading) return <p className="muted">Loading plans…</p>;

  return (
    <section className="cost-page">
      <div className="cost-heading page-heading">
        <div>
          <p className="eyebrow">SUBSCRIPTIONS</p>
          <h1 className="app-page-title">Plans</h1>
          <p className="app-page-description">
            Credit packs users can request. 1 USD = 1440 credits by default.
          </p>
        </div>
        <button className="primary" onClick={startNew}>
          <Plus size={15} /> New plan
        </button>
      </div>

      {message && <p className="success">{message}</p>}
      {error && <p className="error">{error}</p>}

      {editingId && (
        <form className="cost-panel" onSubmit={(e) => void submit(e)}>
          <h2>{editingId === "new" ? "New plan" : `Edit ${draft.name}`}</h2>
          <div className="editor-form">
            <label>
              Name
              <input
                value={draft.name}
                onChange={(e) => update("name", e.target.value)}
                required
              />
            </label>
            <label>
              Recurrence
              <select
                value={draft.recurrence}
                onChange={(e) =>
                  update("recurrence", e.target.value as Recurrence)
                }
              >
                <option value="NONE">None (one-off)</option>
                <option value="MONTHLY">Monthly</option>
                <option value="YEARLY">Yearly</option>
              </select>
            </label>
            <label className="wide">
              Description
              <textarea
                rows={2}
                value={draft.description}
                onChange={(e) => update("description", e.target.value)}
              />
            </label>
            <label>
              Credits
              <input
                type="number"
                min="1"
                step="1"
                value={draft.credits}
                onChange={(e) => update("credits", e.target.value)}
                required
              />
            </label>
            <label>
              Price (USD)
              <input
                type="number"
                min="0.01"
                step="0.01"
                value={draft.priceUsd}
                onChange={(e) => update("priceUsd", e.target.value)}
                required
              />
              <small className="muted">
                {ratio == null
                  ? "≈ credits per USD: —"
                  : `≈ ${ratio.toLocaleString(undefined, { maximumFractionDigits: 1 })} credits per USD`}
              </small>
            </label>
            <label>
              Credit validity (days)
              <input
                type="number"
                min="1"
                step="1"
                value={draft.creditValidityDays}
                disabled={draft.noExpiry}
                onChange={(e) => update("creditValidityDays", e.target.value)}
                required={!draft.noExpiry}
              />
              <span className="toggle-label">
                <input
                  type="checkbox"
                  checked={draft.noExpiry}
                  onChange={(e) => update("noExpiry", e.target.checked)}
                  style={{ width: "auto" }}
                />
                No expiry
              </span>
            </label>
            <label>
              Sort order
              <input
                type="number"
                step="1"
                value={draft.sortOrder}
                onChange={(e) => update("sortOrder", e.target.value)}
              />
              <span className="toggle-label">
                <input
                  type="checkbox"
                  checked={draft.active}
                  onChange={(e) => update("active", e.target.checked)}
                  style={{ width: "auto" }}
                />
                Active
              </span>
            </label>
          </div>
          <div className="editor-footer">
            <span />
            <div className="editor-actions">
              <button
                type="button"
                className="danger-button"
                onClick={() => setEditingId(null)}
              >
                Cancel
              </button>
              <button className="primary" disabled={busy}>
                <Save size={14} /> {busy ? "Saving…" : "Save plan"}
              </button>
            </div>
          </div>
        </form>
      )}

      <div className="cost-table-wrap">
        <table className="cost-table">
          <thead>
            <tr>
              <th>Name</th>
              <th>Credits</th>
              <th>Price (USD)</th>
              <th>≈ Credits/USD</th>
              <th>Validity</th>
              <th>Recurrence</th>
              <th>Active</th>
              <th>Order</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {plans.length === 0 && (
              <tr>
                <td colSpan={9}>No plans yet.</td>
              </tr>
            )}
            {plans.map((plan) => (
              <tr key={plan.id}>
                <td style={{ textAlign: "left" }}>{plan.name}</td>
                <td>{plan.credits.toLocaleString()}</td>
                <td>${plan.priceUsd.toFixed(2)}</td>
                <td>
                  {(
                    creditsPerUsd(String(plan.credits), String(plan.priceUsd)) ??
                    0
                  ).toFixed(1)}
                </td>
                <td>
                  {plan.creditValidityDays == null
                    ? "No expiry"
                    : `${plan.creditValidityDays} days`}
                </td>
                <td>{plan.recurrence}</td>
                <td>{plan.active ? "Yes" : "No"}</td>
                <td>{plan.sortOrder}</td>
                <td>
                  <button onClick={() => startEdit(plan)}>Edit</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}
