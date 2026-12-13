import { useEffect, useState } from "react";
import { errorMessage, request } from "./api";

type Status = "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";

type SubscriptionRequest = {
  id: string;
  userId: string;
  userName: string | null;
  userEmail: string | null;
  planId: string;
  planName: string;
  credits: number;
  priceUsd: number;
  creditValidityDays: number | null;
  recurrence: string;
  kind: "NEW" | "RENEWAL";
  status: Status;
  createdAt: string;
  decidedAt: string | null;
  decidedBy: string | null;
  adminNote: string | null;
};

const STATUSES: Status[] = ["PENDING", "APPROVED", "REJECTED", "CANCELLED"];

export function SubscriptionRequestsPage() {
  const [status, setStatus] = useState<Status>("PENDING");
  const [requests, setRequests] = useState<SubscriptionRequest[]>([]);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  async function load(current: Status) {
    setRequests(
      await request<SubscriptionRequest[]>(
        `/api/admin/subscription-requests?status=${current}`,
      ),
    );
  }

  useEffect(() => {
    setLoading(true);
    setError("");
    load(status)
      .catch((caught: unknown) =>
        setError(errorMessage(caught, "Unable to load requests")),
      )
      .finally(() => setLoading(false));
  }, [status]);

  async function decide(item: SubscriptionRequest, action: "approve" | "reject") {
    setBusyId(item.id);
    setError("");
    setMessage("");
    try {
      const note = notes[item.id]?.trim();
      await request<unknown>(
        `/api/admin/subscription-requests/${encodeURIComponent(item.id)}/${action}`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(note ? { note } : {}),
        },
      );
      setMessage(
        `Request ${action === "approve" ? "approved" : "rejected"}.`,
      );
      await load(status);
    } catch (caught: unknown) {
      setError(errorMessage(caught, `Unable to ${action} request`));
    } finally {
      setBusyId(null);
    }
  }

  return (
    <section className="cost-page">
      <div className="cost-heading">
        <p className="eyebrow">SUBSCRIPTIONS</p>
        <h1 className="app-page-title">Subscription requests</h1>
      </div>
      <div className="cost-toolbar">
        <label>
          Status
          <select
            value={status}
            onChange={(e) => setStatus(e.target.value as Status)}
          >
            {STATUSES.map((item) => (
              <option key={item} value={item}>
                {item}
              </option>
            ))}
          </select>
        </label>
      </div>
      {message && <p className="success">{message}</p>}
      {error && <p className="error">{error}</p>}
      {loading ? (
        <p className="muted">Loading requests…</p>
      ) : (
        <div className="cost-table-wrap">
          <table className="cost-table">
            <thead>
              <tr>
                <th>User</th>
                <th>Plan</th>
                <th>Credits</th>
                <th>USD</th>
                <th>Kind</th>
                <th>Created</th>
                <th>{status === "PENDING" ? "Decision" : "Decided"}</th>
              </tr>
            </thead>
            <tbody>
              {requests.length === 0 && (
                <tr>
                  <td colSpan={7}>No {status.toLowerCase()} requests.</td>
                </tr>
              )}
              {requests.map((item) => (
                <tr key={item.id}>
                  <td style={{ textAlign: "left" }}>
                    {item.userName || item.userId}
                    <br />
                    <small className="muted">{item.userEmail}</small>
                  </td>
                  <td>{item.planName}</td>
                  <td>{item.credits.toLocaleString()}</td>
                  <td>${item.priceUsd.toFixed(2)}</td>
                  <td>{item.kind}</td>
                  <td>{new Date(item.createdAt).toLocaleString()}</td>
                  <td style={{ textAlign: "left" }}>
                    {item.status === "PENDING" ? (
                      <div className="editor-actions">
                        <input
                          placeholder="Note (optional)"
                          value={notes[item.id] ?? ""}
                          onChange={(e) =>
                            setNotes((c) => ({ ...c, [item.id]: e.target.value }))
                          }
                          style={{ minWidth: "10rem" }}
                        />
                        <button
                          className="primary"
                          disabled={busyId === item.id}
                          onClick={() => void decide(item, "approve")}
                        >
                          Approve
                        </button>
                        <button
                          className="danger-button"
                          disabled={busyId === item.id}
                          onClick={() => void decide(item, "reject")}
                        >
                          Reject
                        </button>
                      </div>
                    ) : (
                      <>
                        {item.status}
                        {item.decidedAt &&
                          ` · ${new Date(item.decidedAt).toLocaleString()}`}
                        {item.decidedBy && ` · ${item.decidedBy}`}
                        {item.adminNote && (
                          <>
                            <br />
                            <small className="muted">{item.adminNote}</small>
                          </>
                        )}
                      </>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
