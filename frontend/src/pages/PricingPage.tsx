import { useEffect, useState } from "react";
import { AccountLayout } from "../components/AccountLayout";
import { AppShell } from "../components/AppShell";
import {
  cancelSubscription,
  cancelSubscriptionRequest,
  createSubscriptionRequest,
  getSubscriptionPlans,
  getSubscriptionRequests,
  getSubscriptions,
} from "../billingApi";
import type {
  ShellRouteProps,
  Subscription,
  SubscriptionPlan,
  SubscriptionRequest,
} from "../types";

const RECURRENCE_LABELS = {
  NONE: "One-time",
  MONTHLY: "Monthly",
  YEARLY: "Yearly",
};

function formatDate(value: string | null) {
  return value ? new Date(value).toLocaleDateString() : "—";
}

export function PricingPage({ user, onLogout }: ShellRouteProps) {
  const [plans, setPlans] = useState<SubscriptionPlan[]>([]);
  const [requests, setRequests] = useState<SubscriptionRequest[]>([]);
  const [subscriptions, setSubscriptions] = useState<Subscription[]>([]);
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  async function load() {
    const [nextPlans, nextRequests, nextSubscriptions] = await Promise.all([
      getSubscriptionPlans(),
      getSubscriptionRequests(),
      getSubscriptions(),
    ]);
    setPlans(nextPlans);
    setRequests(nextRequests);
    setSubscriptions(nextSubscriptions);
  }

  useEffect(() => {
    load().catch((caught: Error) => setError(caught.message));
  }, []);

  async function run(key: string, action: () => Promise<unknown>, message = "") {
    if (busy) return;
    setBusy(key);
    setError("");
    setNotice("");
    try {
      await action();
      await load();
      setNotice(message);
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : "Request failed");
    } finally {
      setBusy("");
    }
  }

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle="Pricing"
      sidebar="global"
      chatPanel={false}
    >
      <AccountLayout>
<section className="panel form-panel pricing-page">
        <div>
          <p className="eyebrow">Credits</p>
          <h2 className="app-page-title">Pricing</h2>
          <p className="status form-intro app-page-description">
            Payments are approved manually by an admin. After you request a
            plan, your credits are added once the request is approved.
          </p>
        </div>

        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        {notice && (
          <p className="status" role="status">
            {notice}
          </p>
        )}

        <div className="pricing-plans">
          {plans.map((plan) => (
            <article className="panel pricing-plan" key={plan.id}>
              <h3>{plan.name}</h3>
              <strong>{plan.credits} credits</strong>
              {plan.description && <p className="status">{plan.description}</p>}
              <ul>
                <li>
                  Valid for{" "}
                  {plan.creditValidityDays
                    ? `${plan.creditValidityDays} days`
                    : "no expiry"}
                </li>
                <li>{RECURRENCE_LABELS[plan.recurrence]}</li>
              </ul>
              <button
                type="button"
                className="primary-button"
                disabled={busy !== ""}
                onClick={() =>
                  void run(
                    `plan-${plan.id}`,
                    () => createSubscriptionRequest(plan.id),
                    `Request for ${plan.name} submitted. An admin will review it.`,
                  )
                }
              >
                Request plan
              </button>
            </article>
          ))}
          {plans.length === 0 && <p className="status">No plans available.</p>}
        </div>

        <h3>Your requests</h3>
        <div className="billing-table-wrap">
          <table className="billing-table">
            <thead>
              <tr>
                <th>Plan</th>
                <th>Credits</th>
                <th>Type</th>
                <th>Status</th>
                <th>Requested</th>
                <th>Note</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {requests.map((item) => (
                <tr key={item.id}>
                  <td data-label="Plan">{item.planName}</td>
                  <td data-label="Credits">{item.credits}</td>
                  <td data-label="Type">{item.kind}</td>
                  <td data-label="Status">{item.status}</td>
                  <td data-label="Requested">{formatDate(item.createdAt)}</td>
                  <td data-label="Note">{item.adminNote ?? ""}</td>
                  <td data-label="Action">
                    {item.status === "PENDING" && (
                      <button
                        type="button"
                        className="secondary-button"
                        disabled={busy !== ""}
                        onClick={() =>
                          void run(`req-${item.id}`, () =>
                            cancelSubscriptionRequest(item.id),
                          )
                        }
                      >
                        Cancel
                      </button>
                    )}
                  </td>
                </tr>
              ))}
              {requests.length === 0 && (
                <tr>
                  <td colSpan={7}>No requests yet.</td>
                </tr>
              )}
            </tbody>
          </table>
        </div>

        <h3>Current subscriptions</h3>
        <div className="billing-table-wrap">
          <table className="billing-table">
            <thead>
              <tr>
                <th>Plan</th>
                <th>Status</th>
                <th>Current period ends</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {subscriptions.map((item) => (
                <tr key={item.planId}>
                  <td data-label="Plan">{item.planName}</td>
                  <td data-label="Status">
                    {item.status}
                    {item.cancelAtPeriodEnd ? " (cancels at period end)" : ""}
                  </td>
                  <td data-label="Current period ends">{formatDate(item.currentPeriodEnd)}</td>
                  <td data-label="Action">
                    {item.status === "ACTIVE" && !item.cancelAtPeriodEnd && (
                      <button
                        type="button"
                        className="secondary-button"
                        disabled={busy !== ""}
                        onClick={() =>
                          void run(
                            `sub-${item.planId}`,
                            () => cancelSubscription(item.planId),
                            "Subscription will end at the end of the current period.",
                          )
                        }
                      >
                        Cancel at period end
                      </button>
                    )}
                  </td>
                </tr>
              ))}
              {subscriptions.length === 0 && (
                <tr>
                  <td colSpan={4}>No subscriptions.</td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>
</AccountLayout>
    </AppShell>
  );
}
