import { useCallback, useEffect, useRef, useState } from "react";
import { History, Save } from "lucide-react";
import { errorMessage } from "../../creationApi";
import {
  ApiError,
  getScript,
  getScriptVersion,
  listScriptVersions,
  restoreScriptVersion,
  saveScript,
  saveScriptVersion,
  type Script,
  type ScriptDraft,
  type ScriptVersion,
  type ScriptVersionSummary,
} from "../../scriptApi";
import { formatDate } from "../../format";
import { ScriptBrainstorm, type ApplyAction } from "./ScriptBrainstorm";
import { ScreenplayEditor, type EditorSelection } from "./ScreenplayEditor";
import { insertBlock, replaceSelection } from "./screenplay";

type ScriptWorkspaceProps = {
  pageId?: string;
  creationId: string;
  assetSummary: { total: number; pinned: number };
  onOpenAssets: () => void;
};

type SaveStatus = "saved" | "dirty" | "saving" | "error" | "conflict";

const EMPTY_DRAFT: ScriptDraft = { logline: "", tone: "", targetLength: "", content: "" };
const AUTOSAVE_DELAY_MS = 1200;

function toDraft(script: Script): ScriptDraft {
  return {
    logline: script.logline ?? "",
    tone: script.tone ?? "",
    targetLength: script.targetLength ?? "",
    content: script.content,
  };
}

function sameDraft(a: ScriptDraft, b: ScriptDraft) {
  return (
    a.logline === b.logline &&
    a.tone === b.tone &&
    a.targetLength === b.targetLength &&
    a.content === b.content
  );
}

function wordCount(text: string) {
  const words = text.trim().match(/\S+/g);
  return words ? words.length : 0;
}

export function ScriptWorkspace({
  pageId,
  creationId,
  assetSummary,
  onOpenAssets,
}: ScriptWorkspaceProps) {
  const [draft, setDraft] = useState<ScriptDraft>(EMPTY_DRAFT);
  const [loaded, setLoaded] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [status, setStatus] = useState<SaveStatus>("saved");
  const [statusMessage, setStatusMessage] = useState("");
  const [view, setView] = useState<"write" | "page">("write");
  const [selection, setSelection] = useState<EditorSelection | null>(null);
  const [highlight, setHighlight] = useState<{ start: number; end: number; nonce: number } | null>(null);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [versions, setVersions] = useState<ScriptVersionSummary[]>([]);
  const [preview, setPreview] = useState<ScriptVersion | null>(null);
  const [historyBusy, setHistoryBusy] = useState(false);
  const [historyError, setHistoryError] = useState("");

  const textareaRef = useRef<HTMLTextAreaElement | null>(null);
  const draftRef = useRef(draft);
  const savedRef = useRef<ScriptDraft>(EMPTY_DRAFT);
  const revisionRef = useRef(0);
  const savingRef = useRef(false);
  const conflictRef = useRef(false);
  const labelRef = useRef<string | null>(null);
  const caretRef = useRef<number | null>(null);

  const applyLoaded = useCallback((script: Script) => {
    const next = toDraft(script);
    draftRef.current = next;
    savedRef.current = next;
    revisionRef.current = script.revision;
    conflictRef.current = false;
    labelRef.current = null;
    setDraft(next);
    setStatus("saved");
    setStatusMessage("");
  }, []);

  useEffect(() => {
    let cancelled = false;
    setLoaded(false);
    setLoadError("");
    getScript(pageId, creationId)
      .then((script) => {
        if (cancelled) return;
        applyLoaded(script);
        setLoaded(true);
      })
      .catch((requestError: unknown) => {
        if (!cancelled) setLoadError(errorMessage(requestError, "Unable to load the script"));
      });
    return () => {
      cancelled = true;
    };
  }, [pageId, creationId, applyLoaded]);

  const flush = useCallback(async () => {
    if (savingRef.current || conflictRef.current) return;
    savingRef.current = true;
    try {
      while (!sameDraft(draftRef.current, savedRef.current)) {
        const sent = draftRef.current;
        const label = labelRef.current;
        labelRef.current = null;
        setStatus("saving");
        try {
          const saved = await saveScript(
            pageId,
            creationId,
            sent,
            revisionRef.current,
            label ?? undefined,
          );
          revisionRef.current = saved.revision;
          savedRef.current = sent;
        } catch (requestError) {
          if (label) labelRef.current = label;
          if (requestError instanceof ApiError && requestError.status === 409) {
            conflictRef.current = true;
            setStatus("conflict");
          } else {
            setStatus("error");
            setStatusMessage(errorMessage(requestError, "Unable to save the script"));
          }
          return;
        }
      }
      setStatus("saved");
      setStatusMessage("");
    } finally {
      savingRef.current = false;
    }
  }, [pageId, creationId]);

  const flushRef = useRef(flush);
  flushRef.current = flush;

  useEffect(() => {
    if (!loaded || conflictRef.current || sameDraft(draft, savedRef.current)) return;
    const timer = window.setTimeout(() => void flushRef.current(), AUTOSAVE_DELAY_MS);
    return () => window.clearTimeout(timer);
  }, [draft, loaded]);

  useEffect(() => {
    return () => {
      void flushRef.current();
    };
  }, []);

  useEffect(() => {
    if (status === "saved") return;
    function warn(event: BeforeUnloadEvent) {
      event.preventDefault();
    }
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [status]);

  function update(patch: Partial<ScriptDraft>) {
    const next = { ...draftRef.current, ...patch };
    draftRef.current = next;
    setDraft(next);
    if (!conflictRef.current) setStatus("dirty");
  }

  async function reload() {
    try {
      applyLoaded(await getScript(pageId, creationId));
      setPreview(null);
    } catch (requestError) {
      setStatusMessage(errorMessage(requestError, "Unable to reload the script"));
    }
  }

  function handleSelection(next: EditorSelection | null, caret: number) {
    caretRef.current = caret;
    setSelection(next);
  }

  function applyText(action: ApplyAction, text: string): string | null {
    if (preview) return "Leave the version preview before editing.";
    const current = draftRef.current.content;
    let result: { content: string; selection: { start: number; end: number } } | null;
    if (action === "replace") {
      if (!selection) return "Select text in the script first.";
      result = replaceSelection(current, selection, text);
      if (!result) return "The selected text is no longer in the script.";
    } else {
      const position = action === "append" ? current.length : (caretRef.current ?? current.length);
      result = insertBlock(current, position, text);
    }
    labelRef.current = "Before AI edit";
    update({ content: result.content });
    setView("write");
    setHighlight({ ...result.selection, nonce: Date.now() });
    void flush();
    return null;
  }

  async function openHistory() {
    const next = !historyOpen;
    setHistoryOpen(next);
    if (!next) return;
    setHistoryError("");
    try {
      setVersions(await listScriptVersions(pageId, creationId));
    } catch (requestError) {
      setHistoryError(errorMessage(requestError, "Unable to load versions"));
    }
  }

  async function runHistory(action: () => Promise<void>) {
    setHistoryBusy(true);
    setHistoryError("");
    try {
      await flush();
      await action();
      setVersions(await listScriptVersions(pageId, creationId));
    } catch (requestError) {
      setHistoryError(errorMessage(requestError, "Unable to complete the request"));
    } finally {
      setHistoryBusy(false);
    }
  }

  function saveVersion() {
    return runHistory(async () => {
      await saveScriptVersion(pageId, creationId);
    });
  }

  function previewVersion(number: number) {
    return runHistory(async () => {
      setPreview(await getScriptVersion(pageId, creationId, number));
    });
  }

  function restore(number: number) {
    return runHistory(async () => {
      applyLoaded(await restoreScriptVersion(pageId, creationId, number));
      setPreview(null);
    });
  }

  if (loadError) {
    return (
      <p className="error" role="alert">
        {loadError}
      </p>
    );
  }
  if (!loaded) {
    return <div className="page-card skeleton-card" aria-busy="true" aria-label="Loading script" />;
  }

  const shownContent = preview ? preview.content : draft.content;
  const hasBrief = Boolean(draft.logline.trim() || draft.tone.trim() || draft.targetLength.trim());

  return (
    <div className="script-workspace">
      <section className="script-document" aria-label="Script document">
        <header className="script-toolbar">
          <div className="script-toolbar-left">
            <div className="creation-view-switch" role="group" aria-label="Script view">
              <button
                type="button"
                className={view === "write" ? "is-active" : ""}
                aria-pressed={view === "write"}
                onClick={() => setView("write")}
              >
                Write
              </button>
              <button
                type="button"
                className={view === "page" ? "is-active" : ""}
                aria-pressed={view === "page"}
                onClick={() => setView("page")}
              >
                Page view
              </button>
            </div>
            <span className="script-meta">{wordCount(shownContent)} words</span>
          </div>
          <div className="script-toolbar-right">
            <span className={`script-status status-${status}`} role="status">
              {status === "saved" && "Saved"}
              {status === "saving" && "Saving…"}
              {status === "dirty" && "Unsaved changes"}
              {status === "error" && (
                <>
                  {statusMessage || "Couldn't save"}{" "}
                  <button type="button" className="link-button" onClick={() => void flush()}>
                    Retry
                  </button>
                </>
              )}
              {status === "conflict" && "Changed elsewhere"}
            </span>
            <button
              type="button"
              className="secondary-button"
              onClick={() => void saveVersion()}
              disabled={historyBusy || preview !== null || draft.content.trim() === ""}
            >
              <Save size={14} aria-hidden="true" /> Save version
            </button>
            <button
              type="button"
              className="secondary-button"
              aria-expanded={historyOpen}
              onClick={() => void openHistory()}
            >
              <History size={14} aria-hidden="true" /> History
            </button>
          </div>
        </header>

        {status === "conflict" && (
          <div className="script-banner warning" role="alert">
            This script was changed in another tab or window, so saving is paused.
            <button type="button" className="secondary-button" onClick={() => void reload()}>
              Reload latest (discards your unsaved changes)
            </button>
          </div>
        )}

        {historyOpen && (
          <div className="script-history" aria-label="Script versions">
            {historyError && (
              <p className="error" role="alert">
                {historyError}
              </p>
            )}
            {versions.length === 0 ? (
              <p className="script-history-empty">
                No versions yet. Versions are saved when you click Save version and before AI edits.
              </p>
            ) : (
              <ul>
                {versions.map((version) => (
                  <li key={version.number}>
                    <div>
                      <strong>{version.label}</strong>
                      <small>
                        v{version.number} · {formatDate(version.createdAt)} ·{" "}
                        {version.characters.toLocaleString()} chars
                      </small>
                    </div>
                    <div className="script-history-actions">
                      <button
                        type="button"
                        className="secondary-button"
                        disabled={historyBusy}
                        onClick={() => void previewVersion(version.number)}
                      >
                        Preview
                      </button>
                      <button
                        type="button"
                        className="secondary-button"
                        disabled={historyBusy}
                        onClick={() => void restore(version.number)}
                      >
                        Restore
                      </button>
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}

        {preview && (
          <div className="script-banner" role="status">
            Previewing version {preview.number} ({preview.label}). It is read-only.
            <span className="script-banner-actions">
              <button
                type="button"
                className="secondary-button"
                disabled={historyBusy}
                onClick={() => void restore(preview.number)}
              >
                Restore this version
              </button>
              <button type="button" className="secondary-button" onClick={() => setPreview(null)}>
                Back to draft
              </button>
            </span>
          </div>
        )}

        <details className="script-brief">
          <summary>
            Film brief
            <small>
              {hasBrief
                ? [draft.tone.trim(), draft.targetLength.trim(), draft.logline.trim()]
                    .filter(Boolean)
                    .join(" · ")
                    .slice(0, 90)
                : "Add a logline, tone and length so the assistant knows the film"}
            </small>
          </summary>
          <div className="script-brief-fields">
            <label>
              Logline
              <textarea
                rows={2}
                maxLength={1000}
                value={draft.logline}
                placeholder="One or two sentences: who wants what, and what stands in the way?"
                onChange={(event) => update({ logline: event.target.value })}
              />
            </label>
            <label>
              Tone / genre
              <input
                maxLength={200}
                value={draft.tone}
                placeholder="Noir thriller, warm and nostalgic…"
                onChange={(event) => update({ tone: event.target.value })}
              />
            </label>
            <label>
              Target length
              <input
                maxLength={200}
                value={draft.targetLength}
                placeholder="90 seconds, 8 scenes…"
                onChange={(event) => update({ targetLength: event.target.value })}
              />
            </label>
          </div>
        </details>

        <ScreenplayEditor
          value={shownContent}
          onChange={(content) => update({ content })}
          onSelectionChange={handleSelection}
          textareaRef={textareaRef}
          readOnly={preview !== null}
          view={view}
          highlight={highlight}
        />
      </section>

      <ScriptBrainstorm
        pageId={pageId}
        creationId={creationId}
        scriptContent={draft.content}
        selection={preview ? null : selection}
        onClearSelection={() => setSelection(null)}
        canApply={preview === null}
        hasBrief={hasBrief}
        assetSummary={assetSummary}
        onOpenAssets={onOpenAssets}
        onApply={applyText}
      />
    </div>
  );
}
