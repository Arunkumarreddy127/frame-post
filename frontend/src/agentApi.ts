import { API_BASE_URL } from "./api";
import type { AgentMode, AgentRun, AgentRunStatus, ChatFocus } from "./types";

export type AgentEvent = {
  type: string;
  sequence: number;
  data: Record<string, unknown>;
};

export type ActiveAgentRun = {
  id: string;
  conversationId: string;
  pageId: string | null;
  status: AgentRunStatus;
};

export type AgentSendMode = "STEER" | "QUEUE" | "STOP_AND_SEND";

export type StartRunRequest = {
  content: string;
  model: string;
  mode: AgentMode;
  focus?: ChatFocus;
  attachments?: File[];
  attachmentKeys?: string[];
  editMessageId?: string;
  retryMessageId?: string;
};

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    credentials: "include",
    ...init,
  });
  if (!response.ok) {
    throw new Error(await readError(response));
  }
  const body = await response.text();
  return (body ? JSON.parse(body) : null) as T;
}

async function readError(response: Response) {
  const body = await response.json().catch(() => null);
  return body?.detail ?? body?.message ?? "Unable to complete the request";
}

function postJson<T>(path: string, body: unknown) {
  return request<T>(path, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

function chatPath(pageId?: string) {
  return pageId ? `/api/pages/${pageId}/chats` : "/api/chats";
}

const runPath = (runId: string) => `/api/runs/${runId}`;

export function agentStatus() {
  return request<{ enabled: boolean }>("/api/agent/status");
}

export function activeAgentRuns() {
  return request<ActiveAgentRun[]>("/api/agent/active-runs");
}

export function listRuns(conversationId: string, pageId?: string) {
  return request<AgentRun[]>(`${chatPath(pageId)}/${conversationId}/runs`);
}

export function getRun(runId: string) {
  return request<AgentRun>(runPath(runId));
}

export function startRun(
  conversationId: string,
  run: StartRunRequest,
  pageId?: string,
) {
  const path = `${chatPath(pageId)}/${conversationId}/runs`;
  const { attachments = [], attachmentKeys = [], ...fields } = run;
  if (attachments.length === 0) {
    return postJson<AgentRun>(path, { ...fields, attachmentKeys });
  }
  const form = new FormData();
  form.append("content", run.content);
  form.append("model", run.model);
  form.append("mode", run.mode);
  if (run.focus) {
    form.append("focusType", run.focus.type);
    if (run.focus.id) form.append("focusId", run.focus.id);
  }
  attachments.forEach((file) => form.append("attachments", file));
  attachmentKeys.forEach((key) => form.append("attachmentKeys", key));
  return request<AgentRun>(path, { method: "POST", body: form });
}

export function setConversationFocus(
  conversationId: string,
  focus: ChatFocus,
  pageId?: string,
) {
  return request<null>(`${chatPath(pageId)}/${conversationId}/focus`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(focus),
  });
}

export function cancelRun(runId: string) {
  return request<AgentRun>(`${runPath(runId)}/cancel`, { method: "POST" });
}

/** Resolves to the run the message now belongs to, which differs after STOP_AND_SEND. */
export function sendRunMessage(
  runId: string,
  content: string,
  mode: AgentSendMode,
) {
  return postJson<AgentRun>(`${runPath(runId)}/messages`, { content, mode });
}

export function removeQueuedMessage(runId: string, messageId: string) {
  return request<AgentRun>(`${runPath(runId)}/messages/${messageId}`, {
    method: "DELETE",
  });
}

export function decideAction(
  runId: string,
  actionId: string,
  decision: "approve" | "edit" | "reject",
  extra: { params?: Record<string, unknown>; instructions?: string } = {},
) {
  // Action ids are "<runId>:<callId>".
  const callId = actionId.slice(actionId.indexOf(":") + 1);
  return postJson<AgentRun>(
    `${runPath(runId)}/actions/${encodeURIComponent(callId)}`,
    { decision, ...extra },
  );
}

export function decideBudget(
  runId: string,
  approve: boolean,
  maxCredits?: number,
  instructions?: string,
) {
  return postJson<AgentRun>(`${runPath(runId)}/budget`, {
    approve,
    maxCredits,
    instructions,
  });
}

export function answerQuestion(runId: string, answer: string) {
  return postJson<AgentRun>(`${runPath(runId)}/answers`, { answer });
}

/** Reports that a proposal was saved, for the acceptance metric. Failing to report changes nothing. */
export function reportProposalApplied(runId: string, callId: string) {
  void postJson(
    `${runPath(runId)}/proposals/${encodeURIComponent(callId)}/applied`,
    {},
  ).catch(() => {});
}

export function isActiveRun(run: { status: AgentRunStatus }) {
  return !["COMPLETED", "FAILED", "CANCELLED"].includes(run.status);
}

export function needsAttention(run: { status: AgentRunStatus }) {
  return run.status === "WAITING_APPROVAL" || run.status === "WAITING_INPUT";
}

/**
 * Applies a streamed text delta at its position in the reply, so events replayed after a reconnect never
 * duplicate text. Returns null when earlier text is missing and the run has to be read again.
 */
export function applyDelta(text: string, data: Record<string, unknown>) {
  const { delta, offset } = data;
  if (typeof delta !== "string" || typeof offset !== "number") return null;
  if (offset > text.length) return null;
  return offset + delta.length <= text.length
    ? text
    : text.slice(0, offset) + delta;
}

export function parseRunFrame(frame: string): AgentEvent | null {
  let type = "";
  let sequence = 0;
  const data: string[] = [];
  frame.split(/\r?\n/).forEach((line) => {
    if (line.startsWith("event:")) type = line.slice(6).trim();
    else if (line.startsWith("id:")) sequence = Number(line.slice(3).trim());
    else if (line.startsWith("data:")) data.push(line.slice(5).trim());
  });
  if (!type || data.length === 0) return null;
  return { type, sequence, data: JSON.parse(data.join("\n")) };
}

/** Reads run events after `after` until the server closes the stream. */
export async function streamRunEvents(
  runId: string,
  after: number,
  onEvent: (event: AgentEvent) => void,
  signal: AbortSignal,
) {
  const response = await fetch(
    `${API_BASE_URL}${runPath(runId)}/events?after=${after}`,
    { credentials: "include", signal },
  );
  if (!response.ok) {
    throw new Error(await readError(response));
  }
  if (!response.body) {
    throw new Error("The agent progress could not be streamed");
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  while (true) {
    const { done, value } = await reader.read();
    buffer += decoder.decode(value, { stream: !done });
    const frames = buffer.split(/\r?\n\r?\n/);
    buffer = frames.pop() ?? "";
    for (const frame of frames) {
      const event = parseRunFrame(frame);
      if (event) onEvent(event);
    }
    if (done) break;
  }
}
