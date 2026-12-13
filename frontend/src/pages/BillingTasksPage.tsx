import { FormEvent, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { AccountLayout } from "../components/AccountLayout";
import { AppShell } from "../components/AppShell";
import {
  billingTasksExportUrl,
  getBillingTasks,
  getCreditBalance,
  getCreditLedger,
  type BillingTaskFilters,
} from "../billingApi";
import type {
  BillingTasksPage as TasksResult,
  CreditBalance,
  CreditLedgerPage,
  ShellRouteProps,
} from "../types";

const PAGE_SIZE = 20;

function formatDuration(ms: number | null) {
  if (ms === null || ms === undefined) return "—";
  const seconds = Math.round(ms / 1000);
  const minutes = Math.floor(seconds / 60);
  return minutes > 0 ? `${minutes}m ${seconds % 60}s` : `${seconds}s`;
}

function formatCredits(value: number | null | undefined) {
  return value === null || value === undefined ? "—" : String(value);
}

function formatDate(value: string | null) {
  return value ? new Date(value).toLocaleString() : "—";
}

function startOfDayIso(value: string) {
  return value ? new Date(`${value}T00:00:00`).toISOString() : undefined;
}

function endOfDayIso(value: string) {
  return value ? new Date(`${value}T23:59:59.999`).toISOString() : undefined;
}

export function BillingTasksPage({ user, onLogout }: ShellRouteProps) {
  const [tab, setTab] = useState<"tasks" | "ledger">("tasks");
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState("");
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [filters, setFilters] = useState<BillingTaskFilters>({});
  const [page, setPage] = useState(0);
  const [result, setResult] = useState<TasksResult | null>(null);
  const [ledgerPage, setLedgerPage] = useState(0);
  const [ledger, setLedger] = useState<CreditLedgerPage | null>(null);
  const [balance, setBalance] = useState<CreditBalance | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    getCreditBalance()
      .then(setBalance)
      .catch((caught: Error) => setError(caught.message));
  }, []);

  useEffect(() => {
    if (tab !== "tasks") return;
    let cancelled = false;
    setLoading(true);
    setError("");
    getBillingTasks(filters, page, PAGE_SIZE)
      .then((data) => {
        if (!cancelled) setResult(data);
      })
      .catch((caught: Error) => {
        if (!cancelled) setError(caught.message);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tab, filters, page]);

  useEffect(() => {
    if (tab !== "ledger") return;
    let cancelled = false;
    setLoading(true);
    setError("");
    getCreditLedger(ledgerPage, PAGE_SIZE)
      .then((data) => {
        if (!cancelled) setLedger(data);
      })
      .catch((caught: Error) => {
        if (!cancelled) setError(caught.message);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tab, ledgerPage]);

  function applyFilters(event: FormEvent) {
    event.preventDefault();
    setPage(0);
    setFilters({
      q: search.trim() || undefined,
      status: status || undefined,
      from: startOfDayIso(fromDate),
      to: endOfDayIso(toDate),
    });
  }

  const soonestExpiry = balance?.lots
    .filter((lot) => lot.expiresAt && lot.creditsRemaining > 0)
    .map((lot) => lot.expiresAt as string)
    .sort()[0];

  const totalPages = result ? Math.max(1, Math.ceil(result.total / result.size)) : 1;
  const ledgerPages = ledger ? Math.max(1, Math.ceil(ledger.total / ledger.size)) : 1;

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle="Task & Billing Details"
      sidebar="global"
      chatPanel={false}
    >
      <AccountLayout>
<section className="panel form-panel billing-page">
        <div>
          <p className="eyebrow">Billing</p>
          <h2 className="app-page-title">Task &amp; Billing Details</h2>
        </div>

        <div className="billing-balance">
          <div>
            <span className="status">Credit balance</span>
            <strong>{balance ? `${balance.credits} credits` : "…"}</strong>
          </div>
          <div>
            <span className="status">Soonest expiry</span>
            <strong>{balance ? formatDate(soonestExpiry ?? null) : "…"}</strong>
          </div>
          {balance && balance.debt > 0 && (
            <div>
              <span className="status">Debt</span>
              <strong>{balance.debt} credits</strong>
            </div>
          )}
          <Link className="secondary-button" to="/pricing">
            Get more credits
          </Link>
        </div>

        <div className="billing-tabs" role="tablist">
          <button
            type="button"
            role="tab"
            aria-selected={tab === "tasks"}
            className={tab === "tasks" ? "primary-button" : "secondary-button"}
            onClick={() => setTab("tasks")}
          >
            Tasks
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === "ledger"}
            className={tab === "ledger" ? "primary-button" : "secondary-button"}
            onClick={() => setTab("ledger")}
          >
            Credit ledger
          </button>
        </div>

        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}

        {tab === "tasks" && (
          <>
            <form className="billing-filters" onSubmit={applyFilters}>
              <input
                type="search"
                placeholder="Search by task ID or name"
                value={search}
                onChange={(event) => setSearch(event.target.value)}
              />
              <select
                value={status}
                onChange={(event) => setStatus(event.target.value)}
                aria-label="Status"
              >
                <option value="">All statuses</option>
                <option value="PROCESSING">Processing</option>
                <option value="COMPLETED">Completed</option>
                <option value="FAILED">Failed</option>
              </select>
              <input
                type="date"
                value={fromDate}
                onChange={(event) => setFromDate(event.target.value)}
                aria-label="From date"
              />
              <input
                type="date"
                value={toDate}
                onChange={(event) => setToDate(event.target.value)}
                aria-label="To date"
              />
              <button type="submit" className="primary-button">
                Apply
              </button>
              <a
                className="secondary-button"
                href={billingTasksExportUrl(filters)}
                download
              >
                Export CSV
              </a>
            </form>

            {result && (
              <div className="billing-totals">
                <span>Records: <strong>{result.totals.records}</strong></span>
                <span>
                  Billable duration:{" "}
                  <strong>{formatDuration(result.totals.billableDurationMs)}</strong>
                </span>
                <span>
                  Estimated credits: <strong>{result.totals.estimatedCredits}</strong>
                </span>
                <span>
                  Actual credits: <strong>{result.totals.actualCredits}</strong>
                </span>
              </div>
            )}

            <div className="billing-table-wrap">
              <table className="billing-table">
                <thead>
                  <tr>
                    <th>Task ID</th>
                    <th>Start time</th>
                    <th>Task name</th>
                    <th>Status</th>
                    <th>Duration</th>
                    <th>Billable duration</th>
                    <th>Estimated credits</th>
                    <th>Actual credits</th>
                  </tr>
                </thead>
                <tbody>
                  {result?.items.map((task) => (
                    <tr key={task.id}>
                      <td title={task.id}>{task.id}</td>
                      <td>{formatDate(task.startedAt)}</td>
                      <td>{task.taskName}</td>
                      <td title={task.error ?? undefined}>{task.status}</td>
                      <td>{formatDuration(task.durationMs)}</td>
                      <td>{formatDuration(task.billableDurationMs)}</td>
                      <td>{formatCredits(task.estimatedCredits)}</td>
                      <td>{formatCredits(task.actualCredits)}</td>
                    </tr>
                  ))}
                  {result && result.items.length === 0 && (
                    <tr>
                      <td colSpan={8}>No tasks found.</td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
            <div className="billing-pagination">
              <button
                type="button"
                className="secondary-button"
                disabled={loading || page === 0}
                onClick={() => setPage((current) => current - 1)}
              >
                Previous
              </button>
              <span className="status">
                Page {page + 1} of {totalPages}
              </span>
              <button
                type="button"
                className="secondary-button"
                disabled={loading || page + 1 >= totalPages}
                onClick={() => setPage((current) => current + 1)}
              >
                Next
              </button>
            </div>
          </>
        )}

        {tab === "ledger" && (
          <>
            <div className="billing-table-wrap">
              <table className="billing-table">
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Type</th>
                    <th>Credits</th>
                    <th>Balance after</th>
                    <th>Note</th>
                  </tr>
                </thead>
                <tbody>
                  {ledger?.items.map((entry, index) => (
                    <tr key={`${entry.createdAt}-${index}`}>
                      <td>{formatDate(entry.createdAt)}</td>
                      <td>{entry.type}</td>
                      <td>{entry.credits > 0 ? `+${entry.credits}` : entry.credits}</td>
                      <td>{entry.balanceAfter}</td>
                      <td>{entry.note ?? entry.planName ?? ""}</td>
                    </tr>
                  ))}
                  {ledger && ledger.items.length === 0 && (
                    <tr>
                      <td colSpan={5}>No ledger entries yet.</td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
            <div className="billing-pagination">
              <button
                type="button"
                className="secondary-button"
                disabled={loading || ledgerPage === 0}
                onClick={() => setLedgerPage((current) => current - 1)}
              >
                Previous
              </button>
              <span className="status">
                Page {ledgerPage + 1} of {ledgerPages}
              </span>
              <button
                type="button"
                className="secondary-button"
                disabled={loading || ledgerPage + 1 >= ledgerPages}
                onClick={() => setLedgerPage((current) => current + 1)}
              >
                Next
              </button>
            </div>
          </>
        )}
      </section>
</AccountLayout>
    </AppShell>
  );
}
