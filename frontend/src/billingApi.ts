import { API_BASE_URL } from "./api";
import type {
  ChatBillingPage,
  BillingTasksPage,
  CreditBalance,
  CreditLedgerPage,
  Subscription,
  SubscriptionPlan,
  SubscriptionRequest,
} from "./types";

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE_URL}/api${path}`, {
    credentials: "include",
    ...init,
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(
      body?.detail ?? body?.message ?? "Unable to complete the request",
    );
  }
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export type BillingTaskFilters = {
  q?: string;
  workflowKey?: string;
  status?: string;
  from?: string;
  to?: string;
};

function query(params: Record<string, string | number | undefined>) {
  const search = new URLSearchParams();
  Object.entries(params).forEach(([name, value]) => {
    if (value !== undefined && value !== "") search.set(name, String(value));
  });
  const text = search.toString();
  return text ? `?${text}` : "";
}

export function getBillingTasks(
  filters: BillingTaskFilters,
  page: number,
  size: number,
) {
  return request<BillingTasksPage>(
    `/billing/tasks${query({ ...filters, page, size })}`,
  );
}

export function billingTasksExportUrl(filters: BillingTaskFilters) {
  return `${API_BASE_URL}/api/billing/tasks/export${query({ ...filters })}`;
}

export type ChatBillingFilters = {
  model?: string;
  status?: string;
  from?: string;
  to?: string;
};

export function getChatBilling(
  filters: ChatBillingFilters,
  page: number,
  size: number,
) {
  return request<ChatBillingPage>(
    `/billing/chat${query({ ...filters, page, size })}`,
  );
}

export function chatBillingExportUrl(filters: ChatBillingFilters) {
  return `${API_BASE_URL}/api/billing/chat/export${query({ ...filters })}`;
}

export function getCreditBalance() {
  return request<CreditBalance>("/credits/balance");
}

export function getCreditLedger(page: number, size: number) {
  return request<CreditLedgerPage>(`/credits/ledger${query({ page, size })}`);
}

export function getSubscriptionPlans() {
  return request<SubscriptionPlan[]>("/subscription-plans");
}

export function getSubscriptionRequests() {
  return request<SubscriptionRequest[]>("/subscription-requests");
}

export function createSubscriptionRequest(planId: string) {
  return request<SubscriptionRequest>("/subscription-requests", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ planId }),
  });
}

export function cancelSubscriptionRequest(id: string) {
  return request<SubscriptionRequest>(`/subscription-requests/${id}/cancel`, {
    method: "POST",
  });
}

export function getSubscriptions() {
  return request<Subscription[]>("/subscriptions");
}

export function cancelSubscription(planId: string) {
  return request<Subscription>(`/subscriptions/${planId}/cancel`, {
    method: "POST",
  });
}
