import { API_BASE_URL } from "./api";
import { json, scoped } from "./creationApi";

export type ScriptMode = "IDEATE" | "OUTLINE" | "DRAFT" | "POLISH";
export type AssetKind = "CHARACTER" | "LOCATION" | "PROP" | "STYLE" | "REFERENCE";

export const ASSET_KINDS: { value: AssetKind; label: string }[] = [
  { value: "CHARACTER", label: "Character" },
  { value: "LOCATION", label: "Location" },
  { value: "PROP", label: "Prop" },
  { value: "STYLE", label: "Style" },
  { value: "REFERENCE", label: "Reference" },
];

export type Script = {
  id: string | null;
  creationId: string;
  logline: string | null;
  tone: string | null;
  targetLength: string | null;
  content: string;
  revision: number;
  updatedAt: string | null;
};

export type ScriptDraft = {
  logline: string;
  tone: string;
  targetLength: string;
  content: string;
};

export type ScriptVersionSummary = {
  number: number;
  label: string;
  characters: number;
  createdAt: string;
};

export type ScriptVersion = {
  number: number;
  label: string;
  content: string;
  createdAt: string;
};

export type ScriptMessage = {
  id: string;
  role: "USER" | "ASSISTANT";
  content: string;
  mode: ScriptMode;
  model: string | null;
  status: "COMPLETED" | "FAILED";
  createdAt: string;
};

export type AssetMeta = {
  itemId: string;
  name: string | null;
  kind: AssetKind | null;
  description: string | null;
  pinned: boolean;
};

export type AssetMetaDraft = {
  name: string;
  kind: AssetKind | null;
  description: string;
  pinned: boolean;
};

export type ScriptStreamEvent =
  | { type: "user"; message: ScriptMessage }
  | { type: "delta"; text: string }
  | { type: "complete"; message: ScriptMessage }
  | { type: "error"; message: string };

export class ApiError extends Error {
  status: number;

  constructor(message: string, status: number) {
    super(message);
    this.status = status;
  }
}

async function call<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    credentials: "include",
    ...init,
  });
  if (!response.ok) {
    throw new ApiError(await readError(response), response.status);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return response.json() as Promise<T>;
}

async function readError(response: Response) {
  const body = await response.json().catch(() => null);
  return body?.detail ?? body?.message ?? "Unable to complete the request";
}

function blankToNull(value: string) {
  return value.trim() === "" ? null : value;
}

export function getScript(pageId: string | undefined, creationId: string) {
  return call<Script>(scoped(pageId, `/creations/${creationId}/script`));
}

export function saveScript(
  pageId: string | undefined,
  creationId: string,
  draft: ScriptDraft,
  baseRevision: number,
  versionLabel?: string,
) {
  return call<Script>(
    scoped(pageId, `/creations/${creationId}/script`),
    json("PUT", {
      logline: blankToNull(draft.logline),
      tone: blankToNull(draft.tone),
      targetLength: blankToNull(draft.targetLength),
      content: draft.content,
      baseRevision,
      versionLabel: versionLabel ?? null,
    }),
  );
}

export function listScriptVersions(pageId: string | undefined, creationId: string) {
  return call<ScriptVersionSummary[]>(
    scoped(pageId, `/creations/${creationId}/script/versions`),
  );
}

export function getScriptVersion(
  pageId: string | undefined,
  creationId: string,
  number: number,
) {
  return call<ScriptVersion>(
    scoped(pageId, `/creations/${creationId}/script/versions/${number}`),
  );
}

export function saveScriptVersion(
  pageId: string | undefined,
  creationId: string,
  label?: string,
) {
  return call<ScriptVersionSummary>(
    scoped(pageId, `/creations/${creationId}/script/versions`),
    json("POST", { label: label ?? null }),
  );
}

export function restoreScriptVersion(
  pageId: string | undefined,
  creationId: string,
  number: number,
) {
  return call<Script>(
    scoped(pageId, `/creations/${creationId}/script/versions/${number}/restore`),
    { method: "POST" },
  );
}

export function listScriptMessages(pageId: string | undefined, creationId: string) {
  return call<ScriptMessage[]>(
    scoped(pageId, `/creations/${creationId}/script/messages`),
  );
}

export function clearScriptMessages(pageId: string | undefined, creationId: string) {
  return call<void>(scoped(pageId, `/creations/${creationId}/script/messages`), {
    method: "DELETE",
  });
}

export function listAssetMeta(pageId: string | undefined, creationId: string) {
  return call<AssetMeta[]>(scoped(pageId, `/creations/${creationId}/asset-meta`));
}

export function saveAssetMeta(
  pageId: string | undefined,
  creationId: string,
  itemId: string,
  draft: AssetMetaDraft,
) {
  return call<AssetMeta>(
    scoped(pageId, `/creations/${creationId}/items/${itemId}/meta`),
    json("PUT", {
      name: blankToNull(draft.name),
      kind: draft.kind,
      description: blankToNull(draft.description),
      pinned: draft.pinned,
    }),
  );
}

export type ScriptStreamRequest = {
  content: string;
  mode: ScriptMode;
  model: string;
  scriptContent: string;
  selection: string | null;
};

export async function streamScriptMessage(
  pageId: string | undefined,
  creationId: string,
  body: ScriptStreamRequest,
  onEvent: (event: ScriptStreamEvent) => void,
  signal?: AbortSignal,
) {
  const response = await fetch(
    `${API_BASE_URL}${scoped(pageId, `/creations/${creationId}/script/messages/stream`)}`,
    { credentials: "include", signal, ...json("POST", body) },
  );
  if (!response.ok) {
    throw new ApiError(await readError(response), response.status);
  }
  if (!response.body) {
    throw new Error("The response could not be streamed");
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
      const event = parseScriptFrame(frame);
      if (event) onEvent(event);
    }
    if (done) break;
  }
  const last = parseScriptFrame(buffer);
  if (last) onEvent(last);
}

export function parseScriptFrame(frame: string): ScriptStreamEvent | null {
  if (!frame.trim()) return null;
  let eventType = "";
  const data: string[] = [];
  for (const line of frame.split(/\r?\n/)) {
    if (line.startsWith("event:")) eventType = line.slice(6).trim();
    else if (line.startsWith("data:")) data.push(line.slice(5).trim());
  }
  if (!eventType || data.length === 0) return null;
  const payload = JSON.parse(data.join("\n")) as Record<string, unknown>;
  switch (eventType) {
    case "user":
      return { type: "user", message: payload.message as ScriptMessage };
    case "delta":
      return { type: "delta", text: String(payload.text ?? "") };
    case "complete":
      return { type: "complete", message: payload.message as ScriptMessage };
    case "error":
      return {
        type: "error",
        message: String(payload.message ?? "Unable to complete the response"),
      };
    default:
      return null;
  }
}
