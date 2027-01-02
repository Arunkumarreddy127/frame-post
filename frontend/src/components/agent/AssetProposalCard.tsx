import { useState } from "react";
import {
  createAsset,
  errorMessage,
  listAssets,
  updateAsset,
  type AssetType,
} from "../../creativeApi";

/** A proposed new asset, or change to one, saved only when the user says so. */
export function AssetProposalCard({
  proposal,
  pageId,
  onApplied,
}: {
  proposal: Record<string, string>;
  pageId: string;
  onApplied: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [decided, setDecided] = useState<"saved" | "dismissed" | null>(null);
  const [error, setError] = useState("");
  const type = proposal.assetType as AssetType;
  const attributes = Object.fromEntries(
    (proposal.attributes ?? "")
      .split("\n")
      .filter((line) => line.includes(":"))
      .map((line) => {
        const colon = line.indexOf(":");
        return [line.slice(0, colon), line.slice(colon + 1).trim()];
      }),
  );

  async function apply() {
    setBusy(true);
    setError("");
    try {
      const input = { type, name: proposal.name, promptDescription: proposal.after };
      if (proposal.assetId) {
        const asset = (await listAssets(pageId)).find((item) => item.id === proposal.assetId);
        if (!asset || asset.promptDescription !== proposal.before) {
          setError("This asset changed since the proposal. Ask the agent again.");
          return;
        }
        await updateAsset(pageId, asset.id, {
          ...input,
          version: asset.version,
          attributes: { ...asset.attributes, ...attributes },
        });
      } else {
        await createAsset(pageId, { ...input, attributes });
      }
      setDecided("saved");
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
        Proposed {proposal.assetId ? "asset change" : "new asset"}: {proposal.name} (
        {type.toLowerCase()})
      </span>
      {proposal.reason && <p>{proposal.reason}</p>}
      <div className="instruction-proposal-diff">
        {proposal.assetId && (
          <div>
            <strong>Current</strong>
            <pre>{proposal.before}</pre>
          </div>
        )}
        <div>
          <strong>Proposed</strong>
          <pre>
            {proposal.attributes ? `${proposal.after}\n\n${proposal.attributes}` : proposal.after}
          </pre>
        </div>
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {decided ? (
        <p className="agent-cost" role="status">
          {decided === "saved" ? "Saved" : "Dismissed"}
        </p>
      ) : (
        <div className="instruction-editor-actions">
          <button
            className="secondary-button small-button"
            type="button"
            disabled={busy}
            onClick={() => void apply()}
          >
            Save asset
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
