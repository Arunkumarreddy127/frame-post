import { API_BASE_URL } from "./api";
import type {
  ChatConversation,
  ChatConversationSummary,
  InstructionFileProposal,
} from "./types";

export type ChatModel = string;

export type ChatStreamEvent =
  | { type: "delta"; text: string }
  | {
      type: "usage";
      input_tokens: number;
      output_tokens: number;
      total_tokens: number;
      cached_input_tokens: number;
      credits_used: number;
    }
  | { type: "thinking"; text: string }
  | { type: "tool_call"; call_id: string; tool_name: string; arguments: string }
  | { type: "tool_result"; call_id: string; result: string }
  | { type: "instruction_proposal"; proposal: InstructionFileProposal }
  | { type: "complete" }
  | { type: "error"; message: string };

function chatPath(pageId?: string) {
  return pageId ? `/api/pages/${pageId}/chats` : "/api/chats";
}

async function readError(response: Response) {
  const body = await response.json().catch(() => null);
  return body?.detail ?? body?.message ?? "Unable to complete the request";
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    credentials: "include",
    ...init,
  });
  if (!response.ok) {
    throw new Error(await readError(response));
  }
  return response.json() as Promise<T>;
}

export function listConversations(pageId?: string) {
  return request<ChatConversationSummary[]>(chatPath(pageId));
}

export function listChatModels() {
  return request<string[]>("/api/chat/models");
}

export function listAllConversations() {
  return request<ChatConversationSummary[]>("/api/chats/all");
}

export function getConversation(conversationId: string, pageId?: string) {
  return request<ChatConversation>(`${chatPath(pageId)}/${conversationId}`);
}

export function updateConversationTitle(
  conversationId: string,
  title: string,
  pageId?: string,
) {
  return request<ChatConversation>(`${chatPath(pageId)}/${conversationId}`, {
    method: "PATCH",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ title }),
  });
}

export function createConversation(model: ChatModel, pageId?: string) {
  return request<ChatConversation>(chatPath(pageId), {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ model }),
  });
}

export function updateConversationInstructions(
  conversationId: string,
  instructionFileIds: string[],
  pageId?: string,
) {
  return request<ChatConversation>(
    `${chatPath(pageId)}/${conversationId}/instructions`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ instructionFileIds }),
    },
  );
}

export async function deleteConversation(
  conversationId: string,
  pageId?: string,
) {
  const response = await fetch(
    `${API_BASE_URL}${chatPath(pageId)}/${conversationId}`,
    {
      method: "DELETE",
      credentials: "include",
    },
  );
  if (!response.ok) {
    throw new Error(await readError(response));
  }
}

export async function streamMessage(
  conversationId: string,
  content: string,
  model: ChatModel,
  onEvent: (event: ChatStreamEvent) => void,
  pageId?: string,
  attachments: File[] = [],
  attachmentKeys: string[] = [],
  signal?: AbortSignal,
) {
  const form = new FormData();
  form.append("content", content);
  form.append("model", model);
  attachments.forEach((file) => form.append("attachments", file));
  attachmentKeys.forEach((key) => form.append("attachmentKeys", key));
  const response = await fetch(
    `${API_BASE_URL}${chatPath(pageId)}/${conversationId}/messages/stream`,
    {
      method: "POST",
      credentials: "include",
      body: form,
      signal,
    },
  );
  await consumeStream(response, onEvent);
}

export async function editMessageAndStream(
  conversationId: string,
  messageId: string,
  content: string,
  model: ChatModel,
  onEvent: (event: ChatStreamEvent) => void,
  pageId?: string,
  signal?: AbortSignal,
) {
  const response = await fetch(
    `${API_BASE_URL}${chatPath(pageId)}/${conversationId}/messages/${encodeURIComponent(messageId)}/stream`,
    {
      method: "PUT",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ content, model }),
      signal,
    },
  );
  await consumeStream(response, onEvent);
}

export async function retryAssistantResponse(
  conversationId: string,
  messageId: string,
  onEvent: (event: ChatStreamEvent) => void,
  pageId?: string,
  signal?: AbortSignal,
) {
  const response = await fetch(
    `${API_BASE_URL}${chatPath(pageId)}/${conversationId}/messages/${encodeURIComponent(messageId)}/retry`,
    {
      method: "POST",
      credentials: "include",
      signal,
    },
  );
  await consumeStream(response, onEvent);
}

async function consumeStream(
  response: Response,
  onEvent: (event: ChatStreamEvent) => void,
) {
  if (!response.ok) {
    throw new Error(await readError(response));
  }
  if (!response.body) {
    throw new Error("The chat response could not be streamed");
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";

  while (true) {
    const { done, value } = await reader.read();
    buffer += decoder.decode(value, { stream: !done });
    const frames = buffer.split(/\r?\n\r?\n/);
    buffer = frames.pop() ?? "";
    frames.forEach((frame) => {
      const event = parseSseFrame(frame);
      if (event) onEvent(event);
    });
    if (done) break;
  }

  const finalEvent = parseSseFrame(buffer);
  if (finalEvent) onEvent(finalEvent);
}

export function parseSseFrame(frame: string): ChatStreamEvent | null {
  if (!frame.trim()) return null;
  let eventType = "";
  const data: string[] = [];
  frame.split(/\r?\n/).forEach((line) => {
    if (line.startsWith("event:")) {
      eventType = line.slice(6).trim();
    } else if (line.startsWith("data:")) {
      data.push(line.slice(5).trim());
    }
  });

  if (!eventType || data.length === 0) return null;
  const payload = JSON.parse(data.join("\n")) as Record<string, unknown>;

  // Check for thinking event
  if (eventType === "thinking" && typeof payload.text === "string") {
    return { type: "thinking", text: payload.text };
  }

  // Check for tool call event
  if (
    eventType === "tool_call" &&
    typeof payload.call_id === "string" &&
    typeof payload.tool_name === "string" &&
    typeof payload.arguments === "string"
  ) {
    return {
      type: "tool_call",
      call_id: payload.call_id,
      tool_name: payload.tool_name,
      arguments: payload.arguments,
    };
  }

  // Check for tool result event
  if (
    eventType === "tool_result" &&
    typeof payload.call_id === "string" &&
    typeof payload.result === "string"
  ) {
    return {
      type: "tool_result",
      call_id: payload.call_id,
      result: payload.result,
    };
  }

  // Check for update proposal
  if (
    eventType === "instruction_proposal" &&
    typeof payload.fileId === "string" &&
    typeof payload.fileName === "string" &&
    typeof payload.currentContent === "string" &&
    typeof payload.proposedContent === "string"
  ) {
    return {
      type: "instruction_proposal",
      proposal: {
        fileId: payload.fileId,
        fileName: payload.fileName,
        currentContent: payload.currentContent,
        proposedContent: payload.proposedContent,
      },
    } as const;
  }

  // Check for creation proposal
  if (
    eventType === "instruction_proposal" &&
    typeof payload.name === "string" &&
    typeof payload.content === "string" &&
    !("fileId" in payload)
  ) {
    return {
      type: "instruction_proposal",
      proposal: {
        name: payload.name,
        content: payload.content,
      },
    } as const;
  }

  if (eventType === "delta" && typeof payload.text === "string") {
    return { type: "delta", text: payload.text };
  }

  if (
    eventType === "usage" &&
    typeof payload.input_tokens === "number" &&
    typeof payload.output_tokens === "number" &&
    typeof payload.total_tokens === "number" &&
    typeof payload.cached_input_tokens === "number" &&
    typeof payload.credits_used === "number"
  ) {
    return {
      type: "usage",
      input_tokens: payload.input_tokens,
      output_tokens: payload.output_tokens,
      total_tokens: payload.total_tokens,
      cached_input_tokens: payload.cached_input_tokens,
      credits_used: payload.credits_used,
    };
  }

  if (eventType === "complete") return { type: "complete" };

  if (eventType === "error" && typeof payload.message === "string") {
    return { type: "error", message: payload.message };
  }

  return null;
}
