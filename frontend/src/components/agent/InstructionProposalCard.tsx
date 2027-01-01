import { useState } from "react";
import type { InstructionFileProposal } from "../../types";

type Props = {
  proposal: InstructionFileProposal;
  /** Resolves to false when the proposal could not be applied. */
  onApply: (proposal: InstructionFileProposal) => Promise<boolean>;
  onDismiss?: () => void;
};

export function InstructionProposalCard({
  proposal,
  onApply,
  onDismiss,
}: Props) {
  const [busy, setBusy] = useState(false);
  const [decided, setDecided] = useState<"applied" | "dismissed" | null>(null);
  const isUpdate = "fileId" in proposal;
  const title = isUpdate
    ? `Proposed update: ${proposal.fileName}`
    : `Proposed new file: ${proposal.name}`;

  return (
    <article className="chat-message assistant instruction-proposal">
      <span className="chat-message-role">{title}</span>
      {"fileId" in proposal ? (
        <div className="instruction-proposal-diff">
          <div>
            <strong>Current</strong>
            <pre>{proposal.currentContent}</pre>
          </div>
          <div>
            <strong>Proposed</strong>
            <pre>{proposal.proposedContent}</pre>
          </div>
        </div>
      ) : (
        <div className="instruction-proposal-content">
          <strong>Content</strong>
          <pre>{proposal.content}</pre>
        </div>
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
            onClick={() => {
              setBusy(true);
              void onApply(proposal).then((applied) => {
                setBusy(false);
                if (applied) setDecided("applied");
              });
            }}
          >
            Apply
          </button>
          <button
            className="secondary-button small-button"
            type="button"
            disabled={busy}
            onClick={() => {
              setDecided("dismissed");
              onDismiss?.();
            }}
          >
            Dismiss
          </button>
        </div>
      )}
    </article>
  );
}
