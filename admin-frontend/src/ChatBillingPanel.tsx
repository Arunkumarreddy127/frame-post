import { FormEvent, useEffect, useState } from "react";
import { errorMessage, request } from "./api";

type ChatBillingRow = {
  id: string;
  userId: string;
  conversationId: string;
  model: string;
  status: "COMPLETED" | "FAILED";
  createdAt: string;
  inputTokens: number;
  cachedInputTokens: number;
  outputTokens: number;
  costUsd: number | null;
  credits: number;
  debtCredits: number;
  error: string | null;
  markupPercent: number | null;
};

type ChatTotals = {
  records: number;
  inputTokens: number;
  outputTokens: number;
  credits: number;
  costUsd: number;
};

type ChatPage = {
  items: ChatBillingRow[];
  total: number;
  page: number;
  size: number;
  totals: ChatTotals;
};

type Filters = { userId: string; model: string; status: string; from: string; to: string };

const EMPTY: Filters = { userId: "", model: "", status: "", from: "", to: "" };
const PAGE_SIZE = 25;
const num = (value: number) => value.toLocaleString();
const usd = (value: number | null) => (value == null ? "—" : `$${value.toFixed(6)}`);

export function ChatBillingPanel() {
  const [draft, setDraft] = useState<Filters>(EMPTY);
  const [filters, setFilters] = useState<Filters>(EMPTY);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<ChatPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    const params = new URLSearchParams();
    Object.entries(filters).forEach(([key, value]) => {
      if (value.trim()) params.set(key, value.trim());
    });
    params.set("page", String(page));
    params.set("size", String(PAGE_SIZE));
    setLoading(true);
    setError("");
    request<ChatPage>(`/api/admin/billing/chat?${params}`)
      .then(setData)
      .catch((caught: unknown) => setError(errorMessage(caught, "Unable to load chat billing")))
      .finally(() => setLoading(false));
  }, [filters, page]);

  function apply(event: FormEvent) {
    event.preventDefault();
    setPage(0);
    setFilters(draft);
  }

  const setField = (key: keyof Filters, value: string) =>
    setDraft((current) => ({ ...current, [key]: value }));
  const totalPages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;

  return (
    <>
      <div className="cost-heading">
        <h2>Chat billing</h2>
        <p className="app-page-description">Credits charged per chat reply.</p>
      </div>

      <form className="cost-panel" onSubmit={apply}>
        <div className="cost-toolbar">
          <label>
            User ID
            <input value={draft.userId} onChange={(e) => setField("userId", e.target.value)} />
          </label>
          <label>
            Model
            <input value={draft.model} onChange={(e) => setField("model", e.target.value)} />
          </label>
          <label>
            Status
            <select value={draft.status} onChange={(e) => setField("status", e.target.value)}>
              <option value="">All</option>
              <option value="COMPLETED">Completed</option>
              <option value="FAILED">Failed</option>
            </select>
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
              setDraft(EMPTY);
              setFilters(EMPTY);
              setPage(0);
            }}
          >
            Reset
          </button>
        </div>
      </form>

      {data && (
        <p className="cost-summary">
          <strong>{num(data.totals.records)}</strong> replies · {num(data.totals.inputTokens)} input ·{" "}
          {num(data.totals.outputTokens)} output tokens · <strong>{num(data.totals.credits)} cr</strong> (
          {usd(data.totals.costUsd)})
        </p>
      )}
      {error && <p className="error">{error}</p>}

      <div className="cost-table-wrap">
        <table className="cost-table">
          <thead>
            <tr>
              <th>Time</th>
              <th>User</th>
              <th>Conversation</th>
              <th>Model</th>
              <th>Status</th>
              <th>Input</th>
              <th>Cached</th>
              <th>Output</th>
              <th>Cost USD</th>
              <th>Credits</th>
              <th>Debt</th>
            </tr>
          </thead>
          <tbody>
            {loading && (
              <tr>
                <td colSpan={11}>Loading…</td>
              </tr>
            )}
            {!loading && data?.items.length === 0 && (
              <tr>
                <td colSpan={11}>No records.</td>
              </tr>
            )}
            {!loading &&
              data?.items.map((row) => (
                <tr key={row.id} title={row.error ?? undefined}>
                  <td>{new Date(row.createdAt).toLocaleString()}</td>
                  <td>{row.userId}</td>
                  <td>{row.conversationId}</td>
                  <td>{row.model}</td>
                  <td>{row.status}</td>
                  <td>{num(row.inputTokens)}</td>
                  <td>{num(row.cachedInputTokens)}</td>
                  <td>{num(row.outputTokens)}</td>
                  <td>{usd(row.costUsd)}</td>
                  <td>{num(row.credits)}</td>
                  <td>{row.debtCredits ? num(row.debtCredits) : "—"}</td>
                </tr>
              ))}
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
        <button disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)}>
          Next
        </button>
      </div>
    </>
  );
}
