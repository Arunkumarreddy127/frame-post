import { useEffect, useRef, useState, type KeyboardEvent } from "react";
import { ArrowUp, FileText, Square, Trash2, X } from "lucide-react";
import { listChatModels } from "../../chatApi";
import { errorMessage } from "../../creationApi";
import {
  clearScriptMessages,
  listScriptMessages,
  streamScriptMessage,
  type ScriptMessage,
  type ScriptMode,
} from "../../scriptApi";
import { ChatMarkdown } from "../ChatMarkdown";
import { useConfirm } from "../ConfirmDialog";
import type { EditorSelection } from "./ScreenplayEditor";
import { splitMessage } from "./screenplay";

export type ApplyAction = "cursor" | "append" | "replace";

type ScriptBrainstormProps = {
  pageId?: string;
  creationId: string;
  scriptContent: string;
  selection: EditorSelection | null;
  onClearSelection: () => void;
  canApply: boolean;
  hasBrief: boolean;
  assetSummary: { total: number; pinned: number };
  onOpenAssets: () => void;
  /** Returns an error message when the change could not be applied. */
  onApply: (action: ApplyAction, text: string) => string | null;
};

const MODES: { value: ScriptMode; label: string; hint: string }[] = [
  { value: "IDEATE", label: "Ideate", hint: "Explore premise, characters and stakes" },
  { value: "OUTLINE", label: "Outline", hint: "Structure acts and beats" },
  { value: "DRAFT", label: "Draft", hint: "Write scenes in screenplay format" },
  { value: "POLISH", label: "Polish", hint: "Tighten dialogue, action and pacing" },
];

const SELECTION_ACTIONS = [
  { label: "Rewrite", prompt: "Rewrite the selected passage so it reads better, keeping its meaning." },
  { label: "Expand", prompt: "Expand the selected passage with more visual detail and beats." },
  { label: "Shorten", prompt: "Shorten the selected passage without losing what matters." },
  { label: "Punch up", prompt: "Punch up the selected passage: sharper, more vivid and more cinematic." },
];

export function ScriptBrainstorm({
  pageId,
  creationId,
  scriptContent,
  selection,
  onClearSelection,
  canApply,
  hasBrief,
  assetSummary,
  onOpenAssets,
  onApply,
}: ScriptBrainstormProps) {
  const [messages, setMessages] = useState<ScriptMessage[]>([]);
  const [streaming, setStreaming] = useState<string | null>(null);
  const [pendingUser, setPendingUser] = useState<string | null>(null);
  const [draft, setDraft] = useState("");
  const [mode, setMode] = useState<ScriptMode>("IDEATE");
  const [models, setModels] = useState<string[]>([]);
  const [model, setModel] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const abortRef = useRef<AbortController | null>(null);
  const bottomRef = useRef<HTMLDivElement>(null);
  const { confirm, dialog: confirmDialog } = useConfirm();
  const busy = streaming !== null || pendingUser !== null;

  useEffect(() => {
    let cancelled = false;
    Promise.all([listScriptMessages(pageId, creationId), listChatModels()])
      .then(([history, available]) => {
        if (cancelled) return;
        setMessages(history);
        setModels(available);
        setModel((current) => current || available[0] || "");
      })
      .catch((requestError: unknown) => {
        if (!cancelled) setError(errorMessage(requestError, "Unable to load the conversation"));
      });
    return () => {
      cancelled = true;
      abortRef.current?.abort();
    };
  }, [pageId, creationId]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ block: "end" });
  }, [messages, streaming, pendingUser]);

  async function send(text: string, sendMode: ScriptMode = mode) {
    const content = text.trim();
    if (!content || busy || !model) return;
    setError("");
    setNotice("");
    setDraft("");
    setPendingUser(content);
    setStreaming("");
    const controller = new AbortController();
    abortRef.current = controller;
    let failed = "";
    try {
      await streamScriptMessage(
        pageId,
        creationId,
        {
          content,
          mode: sendMode,
          model,
          scriptContent,
          selection: selection?.text ?? null,
        },
        (event) => {
          if (event.type === "user") {
            setPendingUser(null);
            setMessages((current) => [...current, event.message]);
          } else if (event.type === "delta") {
            setStreaming((current) => (current ?? "") + event.text);
          } else if (event.type === "complete") {
            setMessages((current) => [...current, event.message]);
          } else if (event.type === "error") {
            failed = event.message;
          }
        },
        controller.signal,
      );
    } catch (requestError) {
      if (!controller.signal.aborted) {
        failed = errorMessage(requestError, "Unable to reach the assistant");
      }
    } finally {
      abortRef.current = null;
      setStreaming(null);
      setPendingUser(null);
    }
    if (failed) setError(failed);
    // Resync so a stopped or failed turn matches what the server stored.
    try {
      setMessages(await listScriptMessages(pageId, creationId));
    } catch {
      /* The next load will resync. */
    }
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      void send(draft);
    }
  }

  async function clear() {
    if (busy || messages.length === 0) return;
    const accepted = await confirm({
      title: "Clear conversation?",
      message: "The brainstorm messages are deleted. The script is not affected.",
      confirmLabel: "Clear",
      danger: true,
    });
    if (!accepted) return;
    try {
      await clearScriptMessages(pageId, creationId);
      setMessages([]);
      setError("");
    } catch (requestError) {
      setError(errorMessage(requestError, "Unable to clear the conversation"));
    }
  }

  function apply(action: ApplyAction, text: string) {
    const problem = onApply(action, text);
    setNotice(problem ?? "");
  }

  const modeHint = MODES.find((entry) => entry.value === mode)?.hint;

  return (
    <aside className="script-brainstorm" aria-label="Brainstorm with AI">
      <header className="script-brainstorm-header">
        <h3>Brainstorm</h3>
        <button
          type="button"
          className="icon-button"
          aria-label="Clear conversation"
          title="Clear conversation"
          onClick={() => void clear()}
          disabled={busy || messages.length === 0}
        >
          <Trash2 size={16} aria-hidden="true" />
        </button>
      </header>

      <div className="script-modes" role="radiogroup" aria-label="Assistant mode">
        {MODES.map((entry) => (
          <button
            key={entry.value}
            type="button"
            role="radio"
            aria-checked={mode === entry.value}
            className={mode === entry.value ? "active" : ""}
            title={entry.hint}
            onClick={() => setMode(entry.value)}
          >
            {entry.label}
          </button>
        ))}
      </div>
      <p className="script-mode-hint">{modeHint}</p>

      <div className="script-thread" aria-live="polite">
        {messages.length === 0 && !busy && (
          <div className="script-thread-empty">
            <FileText size={20} aria-hidden="true" />
            <p>
              Start with an idea. The assistant sees your brief, your script and your assets,
              and can write screenplay text you insert with one click.
            </p>
          </div>
        )}
        {messages.map((message) => (
          <MessageView
            key={message.id}
            message={message}
            canApply={canApply}
            hasSelection={selection !== null}
            onApply={apply}
          />
        ))}
        {pendingUser !== null && <div className="script-message user">{pendingUser}</div>}
        {streaming !== null && (
          <div className="script-message assistant">
            {streaming === "" ? (
              <span className="script-thinking">Thinking…</span>
            ) : (
              <MessageBody
                content={streaming}
                canApply={false}
                hasSelection={false}
                onApply={apply}
              />
            )}
          </div>
        )}
        <div ref={bottomRef} />
      </div>

      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {notice && (
        <p className="script-notice" role="status">
          {notice}
        </p>
      )}

      <div className="script-context" aria-label="What the assistant can see">
        <span className={`script-chip${hasBrief ? "" : " muted"}`}>Brief</span>
        <span className="script-chip">Script</span>
        <button type="button" className="script-chip link" onClick={onOpenAssets}>
          Assets: {assetSummary.total}
          {assetSummary.pinned > 0 ? ` · ${assetSummary.pinned} pinned` : ""}
        </button>
        {selection && (
          <span className="script-chip selection">
            Selection ({selection.text.length} chars)
            <button
              type="button"
              aria-label="Remove selection from context"
              onClick={onClearSelection}
            >
              <X size={12} aria-hidden="true" />
            </button>
          </span>
        )}
      </div>

      {selection && (
        <div className="script-selection-actions" aria-label="Selection actions">
          {SELECTION_ACTIONS.map((action) => (
            <button
              key={action.label}
              type="button"
              className="secondary-button"
              disabled={busy}
              onClick={() => void send(action.prompt, "POLISH")}
            >
              {action.label}
            </button>
          ))}
        </div>
      )}

      <div className="script-composer">
        <textarea
          value={draft}
          rows={3}
          maxLength={8000}
          placeholder={
            selection ? "Ask about the selected passage…" : "Ask, brainstorm, or request a scene…"
          }
          aria-label="Message to the assistant"
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={onKeyDown}
        />
        <div className="script-composer-bar">
          <select
            value={model}
            aria-label="Model"
            onChange={(event) => setModel(event.target.value)}
            disabled={busy || models.length === 0}
          >
            {models.map((entry) => (
              <option key={entry} value={entry}>
                {entry}
              </option>
            ))}
          </select>
          {busy ? (
            <button
              type="button"
              className="script-send"
              aria-label="Stop"
              title="Stop"
              onClick={() => abortRef.current?.abort()}
            >
              <Square size={14} aria-hidden="true" />
            </button>
          ) : (
            <button
              type="button"
              className="script-send"
              aria-label="Send"
              title="Send"
              disabled={!draft.trim() || !model}
              onClick={() => void send(draft)}
            >
              <ArrowUp size={16} aria-hidden="true" />
            </button>
          )}
        </div>
      </div>
      {confirmDialog}
    </aside>
  );
}

function MessageView({
  message,
  canApply,
  hasSelection,
  onApply,
}: {
  message: ScriptMessage;
  canApply: boolean;
  hasSelection: boolean;
  onApply: (action: ApplyAction, text: string) => void;
}) {
  if (message.role === "USER") {
    return <div className="script-message user">{message.content}</div>;
  }
  return (
    <div className={`script-message assistant${message.status === "FAILED" ? " failed" : ""}`}>
      <MessageBody
        content={message.content}
        canApply={canApply && message.status === "COMPLETED"}
        hasSelection={hasSelection}
        onApply={onApply}
      />
    </div>
  );
}

function MessageBody({
  content,
  canApply,
  hasSelection,
  onApply,
}: {
  content: string;
  canApply: boolean;
  hasSelection: boolean;
  onApply: (action: ApplyAction, text: string) => void;
}) {
  return (
    <>
      {splitMessage(content).map((part, index) =>
        part.type === "text" ? (
          <ChatMarkdown key={index} content={part.text} copyable={false} />
        ) : (
          <div className="script-suggestion" key={index}>
            <pre>{part.text}</pre>
            {part.complete && (
              <div className="script-suggestion-actions">
                <button type="button" disabled={!canApply} onClick={() => onApply("cursor", part.text)}>
                  Insert at cursor
                </button>
                <button type="button" disabled={!canApply} onClick={() => onApply("append", part.text)}>
                  Add to end
                </button>
                <button
                  type="button"
                  disabled={!canApply || !hasSelection}
                  title={hasSelection ? undefined : "Select text in the script first"}
                  onClick={() => onApply("replace", part.text)}
                >
                  Replace selection
                </button>
                <button type="button" onClick={() => void navigator.clipboard?.writeText(part.text)}>
                  Copy
                </button>
              </div>
            )}
          </div>
        ),
      )}
    </>
  );
}
