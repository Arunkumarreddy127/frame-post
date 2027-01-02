import { useState } from "react";
import { errorMessage, getDirection, saveDirection, type CardField } from "../../creativeApi";

const LIST_FIELDS = ["never", "always"];

const FIELD_LABELS: Record<CardField, string> = {
  look: "Look",
  motion: "Motion",
  tone: "Tone",
  never: "Never",
  aspectRatio: "Aspect ratio",
  audience: "Audience",
  palette: "Palette",
  always: "Always",
};

/** A proposed change to one field of the page's direction, applied only when the user says so. */
export function StyleProposalCard({
  proposal,
  pageId,
  onApplied,
}: {
  proposal: Record<string, string>;
  pageId: string;
  onApplied: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [decided, setDecided] = useState<"applied" | "dismissed" | null>(null);
  const [error, setError] = useState("");
  const field = proposal.field as CardField;

  async function apply() {
    setBusy(true);
    setError("");
    try {
      const card = await getDirection(pageId);
      const value = card[field];
      const current = Array.isArray(value) ? value.join("\n") : value;
      if (current !== proposal.before) {
        setError("This field changed since the proposal. Ask the agent again.");
        return;
      }
      await saveDirection(pageId, {
        version: card.version,
        [field]: LIST_FIELDS.includes(field)
          ? proposal.after.split("\n").filter((line) => line.trim())
          : proposal.after,
      });
      setDecided("applied");
      onApplied();
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy(false);
    }
  }

  return (
    <article className="chat-message assistant instruction-proposal">
      <span className="chat-message-role">
        Proposed direction change: {FIELD_LABELS[field] ?? field}
        {proposal.locked === "true" && " (locked field)"}
      </span>
      {proposal.reason && <p>{proposal.reason}</p>}
      <div className="instruction-proposal-diff">
        <div>
          <strong>Current</strong>
          <pre>{proposal.before || "Not set"}</pre>
        </div>
        <div>
          <strong>Proposed</strong>
          <pre>{proposal.after}</pre>
        </div>
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {decided ? (
        <p className="agent-cost" role="status">
          {decided === "applied" ? "Applied" : "Dismissed"}
        </p>
      ) : (
        <div className="instruction-editor-actions">
          <button
            className="secondary-button small-button"
            type="button"
            disabled={busy}
            onClick={() => void apply()}
          >
            Apply
          </button>
          <button
            className="secondary-button small-button"
            type="button"
            disabled={busy}
            onClick={() => setDecided("dismissed")}
          >
            Dismiss
          </button>
        </div>
      )}
    </article>
  );
}
