import { FormEvent, useEffect, useState } from "react";
import { errorMessage, request } from "./api";
import { ChatBillingPanel } from "./ChatBillingPanel";

type BillingTask = {
  id: string;
  userId: string;
  startedAt: string | null;
  taskName: string | null;
  provider: string | null;
  workflowKey: string | null;
  generationType: string | null;
  status: string;
  durationMs: number | null;
  billableDurationMs: number | null;
  estimatedCredits: number | null;
  actualCredits: number | null;
  varianceCredits: number | null;
  estimatedUsd: number | null;
  actualUsd: number | null;
  providerCoins: number | null;
  priceAccuracy: string | null;
  estimateBasis: string | null;
  source: "LIVE" | "BACKFILL";
  creditState: string | null;
  error: string | null;
  markupPercent: number | null;
};

type Totals = {
  records: number;
  billableDurationMs: number;
  estimatedCredits: number;
  actualCredits: number;
  estimatedUsd: number;
  actualUsd: number;
};

type BillingPageResult = {
  items: BillingTask[];
  total: number;
  page: number;
  size: number;
  totals: Totals;
};

type Filters = {
  userId: string;
  q: string;
  workflowKey: string;
  status: string;
  from: string;
  to: string;
};

type CreditBalance = { userId: string; credits: number; debt: number };

const EMPTY_FILTERS: Filters = {
  userId: "",
  q: "",
  workflowKey: "",
  status: "",
  from: "",
  to: "",
};
const PAGE_SIZE = 25;

const num = (value: number | null | undefined) =>
  value == null ? "—" : value.toLocaleString(undefined, { maximumFractionDigits: 2 });
const usd = (value: number | null | undefined) =>
  value == null ? "—" : `$${value.toFixed(4)}`;
const seconds = (ms: number | null | undefined) =>
  ms == null ? "—" : `${(ms / 1000).toFixed(1)}s`;

export function BillingPage() {
  const [draft, setDraft] = useState<Filters>(EMPTY_FILTERS);
  const [filters, setFilters] = useState<Filters>(EMPTY_FILTERS);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<BillingPageResult | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const [adjUser, setAdjUser] = useState("");
  const [adjCredits, setAdjCredits] = useState("");
  const [adjNote, setAdjNote] = useState("");
  const [adjDays, setAdjDays] = useState("");
  const [adjBusy, setAdjBusy] = useState(false);
  const [adjMessage, setAdjMessage] = useState("");
  const [adjError, setAdjError] = useState("");

  useEffect(() => {
    const params = new URLSearchParams();
    Object.entries(filters).forEach(([key, value]) => {
      if (value.trim()) params.set(key, value.trim());
    });
    params.set("page", String(page));
    params.set("size", String(PAGE_SIZE));
    setLoading(true);
    setError("");
    request<BillingPageResult>(`/api/admin/billing/tasks?${params}`)
      .then(setData)
      .catch((caught: unknown) =>
        setError(errorMessage(caught, "Unable to load billing tasks")),
      )
      .finally(() => setLoading(false));
  }, [filters, page]);

  function applyFilters(event: FormEvent) {
    event.preventDefault();
    setPage(0);
    setFilters(draft);
  }

  async function adjust(event: FormEvent) {
    event.preventDefault();
    setAdjBusy(true);
    setAdjError("");
    setAdjMessage("");
    try {
      const result = await request<CreditBalance>("/api/admin/credits/adjust", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          userId: adjUser.trim(),
          credits: Number(adjCredits),
          note: adjNote.trim(),
          validityDays: adjDays.trim() ? Number(adjDays) : null,
        }),
      });
      setAdjMessage(
        `Balance now ${num(result.credits)} credits (${usd(result.credits / 1440)}), debt ${num(result.debt)}.`,
      );
      setAdjCredits("");
      setAdjNote("");
    } catch (caught: unknown) {
      setAdjError(errorMessage(caught, "Unable to adjust credits"));
    } finally {
      setAdjBusy(false);
    }
  }

  const setField = (key: keyof Filters, value: string) =>
    setDraft((current) => ({ ...current, [key]: value }));
  const totalPages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  const adjInvalid =
    !adjUser.trim() ||
    !adjNote.trim() ||
    !Number.isFinite(Number(adjCredits)) ||
    Number(adjCredits) === 0 ||
    adjCredits.trim() === "";

  return (
    <section className="cost-page">
      <div className="cost-heading">
        <p className="eyebrow">BILLING</p>
        <h1 className="app-page-title">Billing</h1>
        <p className="app-page-description">
          Estimated vs actual cost per generation. 1 USD = 1440 credits by
          default.
        </p>
      </div>

      <form className="cost-panel" onSubmit={(e) => void adjust(e)}>
        <h2>Adjust credits</h2>
        <div className="cost-toolbar">
          <label>
            User ID
            <input value={adjUser} onChange={(e) => setAdjUser(e.target.value)} />
          </label>
          <label>
            Credits (+/−)
            <input
              type="number"
              step="any"
              value={adjCredits}
              onChange={(e) => setAdjCredits(e.target.value)}
            />
          </label>
          <label>
            Validity days (optional)
            <input
              type="number"
              min="1"
              value={adjDays}
              onChange={(e) => setAdjDays(e.target.value)}
            />
          </label>
          <label style={{ flex: 1 }}>
            Note (required)
            <input value={adjNote} onChange={(e) => setAdjNote(e.target.value)} />
          </label>
          <button className="primary" disabled={adjBusy || adjInvalid}>
            {adjBusy ? "Applying…" : "Apply"}
          </button>
        </div>
        {adjCredits && Number.isFinite(Number(adjCredits)) && (
          <p className="muted">≈ {usd(Number(adjCredits) / 1440)}</p>
        )}
        {adjMessage && <p className="success">{adjMessage}</p>}
        {adjError && <p className="error">{adjError}</p>}
      </form>

      <form className="cost-panel" onSubmit={applyFilters}>
        <div className="cost-toolbar">
          <label>
            User ID
            <input value={draft.userId} onChange={(e) => setField("userId", e.target.value)} />
          </label>
          <label>
            Search
            <input value={draft.q} onChange={(e) => setField("q", e.target.value)} />
          </label>
          <label>
            Workflow key
            <input
              value={draft.workflowKey}
              onChange={(e) => setField("workflowKey", e.target.value)}
            />
          </label>
          <label>
            Status
            <input value={draft.status} onChange={(e) => setField("status", e.target.value)} />
          </label>
          <label>
            From
            <input type="date" value={draft.from} onChange={(e) => setField("from", e.target.value)} />
          </label>
          <label>
            To
            <input type="date" value={draft.to} onChange={(e) => setField("to", e.target.value)} />
          </label>
          <button className="primary">Apply filters</button>
          <button
            type="button"
            onClick={() => {
              setDraft(EMPTY_FILTERS);
              setFilters(EMPTY_FILTERS);
              setPage(0);
            }}
          >
            Reset
          </button>
        </div>
      </form>

      {data && (
        <p className="cost-summary">
          <strong>{data.totals.records.toLocaleString()}</strong> records ·
          billable {seconds(data.totals.billableDurationMs)} · estimated{" "}
          {num(data.totals.estimatedCredits)} cr ({usd(data.totals.estimatedUsd)})
          · actual <strong>{num(data.totals.actualCredits)} cr</strong> (
          {usd(data.totals.actualUsd)})
        </p>
      )}
      {error && <p className="error">{error}</p>}

      <div className="cost-table-wrap">
        <table className="cost-table">
          <thead>
            <tr>
              <th>Started</th>
              <th>User</th>
              <th>Task</th>
              <th>Workflow</th>
              <th>Status</th>
              <th>Billable</th>
              <th>Est. credits</th>
              <th>Actual credits</th>
              <th>Variance</th>
              <th>Est. USD</th>
              <th>Actual USD</th>
              <th>Source</th>
            </tr>
          </thead>
          <tbody>
            {loading && (
              <tr>
                <td colSpan={12}>Loading…</td>
              </tr>
            )}
            {!loading && data?.items.length === 0 && (
              <tr>
                <td colSpan={12}>No records.</td>
              </tr>
            )}
            {!loading &&
              data?.items.map((task) => {
                const over =
                  task.actualCredits != null &&
                  task.estimatedCredits != null &&
                  task.actualCredits > task.estimatedCredits;
                const warn = over ? { background: "#ffebe9", color: "#cf222e" } : undefined;
                return (
                  <tr key={task.id} title={task.error ?? task.estimateBasis ?? undefined}>
                    <td>{task.startedAt ? new Date(task.startedAt).toLocaleString() : "—"}</td>
                    <td>{task.userId}</td>
                    <td style={{ textAlign: "left" }}>{task.taskName ?? "—"}</td>
                    <td>{task.workflowKey ?? task.generationType ?? "—"}</td>
                    <td>{task.status}</td>
                    <td>{seconds(task.billableDurationMs)}</td>
                    <td>{num(task.estimatedCredits)}</td>
                    <td style={warn}>{num(task.actualCredits)}</td>
                    <td style={warn}>
                      {task.varianceCredits == null
                        ? "—"
                        : `${task.varianceCredits > 0 ? "+" : ""}${num(task.varianceCredits)}`}
                    </td>
                    <td>{usd(task.estimatedUsd)}</td>
                    <td style={warn}>{usd(task.actualUsd)}</td>
                    <td>
                      <span className="status-pill">{task.source}</span>
                    </td>
                  </tr>
                );
              })}
          </tbody>
        </table>
      </div>

      <div className="cost-toolbar">
        <button disabled={page <= 0} onClick={() => setPage((p) => p - 1)}>
          Previous
        </button>
        <span className="cost-summary">
          Page {page + 1} of {totalPages}
        </span>
        <button
          disabled={page + 1 >= totalPages}
          onClick={() => setPage((p) => p + 1)}
        >
          Next
        </button>
      </div>

      <ChatBillingPanel />
    </section>
  );
}
