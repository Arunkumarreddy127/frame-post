import { FormEvent, useState } from "react";
import {
  errorMessage,
  getDirection,
  getFormat,
  listAssets,
  requestFeedback,
  saveDirection,
  saveFormat,
  updateAsset,
  type Clip,
  type Proposal,
} from "../../creativeApi";

/** Turns "this looked wrong" into one proposed change that the user reviews before it is saved. */
export function FeedbackPanel({ pageId, clips }: { pageId: string; clips: Clip[] }) {
  const [feedback, setFeedback] = useState("");
  const [proposal, setProposal] = useState<Proposal | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [applied, setApplied] = useState("");

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError("");
    try {
      await action();
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy(false);
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    setApplied("");
    void run(async () =>
      setProposal(
        await requestFeedback(
          pageId,
          feedback,
          clips.map(({ order, action, camera, assetIds }) => ({
            order,
            action,
            camera,
            assetIds,
          })),
        ),
      ),
    );
  }

  function apply(change: Proposal) {
    void run(async () => {
      await applyProposal(pageId, change);
      setProposal(null);
      setFeedback("");
      setApplied(
        `Saved. New productions use it; this one keeps its format.${
          change.affectedClips.length
            ? ` Affects clip ${change.affectedClips.join(", ")}.`
            : ""
        }`,
      );
    });
  }

  return (
    <form className="creative-form" onSubmit={submit}>
      <label>
        <span>Something looks wrong?</span>
        <textarea
          rows={2}
          required
          maxLength={2000}
          value={feedback}
          placeholder="e.g. The cat's apron changes colour between clips"
          onChange={(event) => setFeedback(event.target.value)}
        />
      </label>
      <div className="creative-actions">
        <button type="submit" className="secondary-button small-button" disabled={busy}>
          Suggest a fix
        </button>
      </div>
      {proposal && (
        <div className="creative-approval">
          <p>{proposal.reason}</p>
          <div className="creative-diff">
            <div>
              <strong>Now</strong>
              <p>{proposal.before || "Empty"}</p>
            </div>
            <div>
              <strong>Proposed</strong>
              <p>{proposal.after}</p>
            </div>
          </div>
          <div className="creative-actions">
            <button
              type="button"
              className="primary-button small-button"
              disabled={busy}
              onClick={() => apply(proposal)}
            >
              Apply to {proposal.target === "CARD" ? proposal.field : proposal.target.toLowerCase()}
            </button>
            <button
              type="button"
              className="secondary-button small-button"
              onClick={() => setProposal(null)}
            >
              Discard
            </button>
          </div>
        </div>
      )}
      {applied && (
        <p className="status" role="status">
          {applied}
        </p>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </form>
  );
}

async function applyProposal(pageId: string, proposal: Proposal) {
  if (proposal.target === "PATTERN") {
    const format = await getFormat(pageId);
    await saveFormat(pageId, { ...format, storyPattern: proposal.after });
  } else if (proposal.target === "ASSET") {
    const asset = (await listAssets(pageId)).find((item) => item.id === proposal.assetId);
    if (!asset) throw new Error("That asset no longer exists");
    await updateAsset(pageId, asset.id, {
      type: asset.type,
      name: asset.name,
      promptDescription: proposal.after,
      version: asset.version,
    });
  } else if (proposal.field) {
    const card = await getDirection(pageId);
    await saveDirection(pageId, {
      version: card.version,
      [proposal.field]:
        proposal.field === "never"
          ? proposal.after.split("\n").filter((line) => line.trim())
          : proposal.after,
    });
  }
}
