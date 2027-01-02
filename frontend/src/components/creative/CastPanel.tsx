import { FormEvent, useCallback, useEffect, useState } from "react";
import { Trash2 } from "lucide-react";
import { useConfirm } from "../ConfirmDialog";
import {
  addReference,
  createAsset,
  deleteAsset,
  errorMessage,
  generateAssetImage,
  getImagePlan,
  listAssets,
  removeReference,
  setPrimaryReference,
  updateAsset,
  type Asset,
  type AssetType,
  type ImagePlan,
} from "../../creativeApi";
import { getGeneration } from "../../generationApi";
import type { Generation } from "../../types";

const TYPES: { id: AssetType; label: string }[] = [
  { id: "CHARACTER", label: "Character" },
  { id: "LOCATION", label: "Location" },
  { id: "PROP", label: "Prop" },
];

const EMPTY = { type: "CHARACTER" as AssetType, name: "", promptDescription: "" };

/** The recurring cast, locations and props of a page with their reference images. */
export function CastPanel({ pageId }: { pageId: string }) {
  const [assets, setAssets] = useState<Asset[] | null>(null);
  const [draft, setDraft] = useState(EMPTY);
  const [error, setError] = useState("");
  const { confirm, dialog } = useConfirm();

  useEffect(() => {
    listAssets(pageId)
      .then(setAssets)
      .catch((caught) => setError(errorMessage(caught)));
  }, [pageId]);

  const replace = useCallback(
    (asset: Asset) =>
      setAssets((current) =>
        (current ?? []).map((item) => (item.id === asset.id ? asset : item)),
      ),
    [],
  );

  async function add(event: FormEvent) {
    event.preventDefault();
    setError("");
    try {
      const created = await createAsset(pageId, draft);
      setAssets((current) => [...(current ?? []), created]);
      setDraft(EMPTY);
    } catch (caught) {
      setError(errorMessage(caught));
    }
  }

  async function remove(asset: Asset) {
    const accepted = await confirm({
      title: `Delete ${asset.name}?`,
      message: "Its reference images are removed. Generated images stay in the library.",
      confirmLabel: "Delete",
      danger: true,
    });
    if (!accepted) return;
    try {
      await deleteAsset(pageId, asset.id);
      setAssets((current) => (current ?? []).filter((item) => item.id !== asset.id));
    } catch (caught) {
      setError(errorMessage(caught));
    }
  }

  return (
    <div className="creative-stack">
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {assets === null ? (
        <p className="status">Loading cast...</p>
      ) : assets.length === 0 ? (
        <p className="status">No characters, locations or props yet.</p>
      ) : (
        assets.map((asset) => (
          <AssetCard
            key={`${asset.id}:${asset.version}`}
            pageId={pageId}
            asset={asset}
            onChange={replace}
            onDelete={() => void remove(asset)}
          />
        ))
      )}
      <form className="creative-form creative-card" onSubmit={add}>
        <h4>Add to the cast</h4>
        <AssetFields value={draft} onChange={setDraft} />
        <div className="creative-actions">
          <button type="submit" className="secondary-button">
            Add
          </button>
        </div>
      </form>
      {dialog}
    </div>
  );
}

function AssetFields({
  value,
  onChange,
}: {
  value: typeof EMPTY;
  onChange: (value: typeof EMPTY) => void;
}) {
  return (
    <>
      <div className="creative-row">
        <label>
          <span>Type</span>
          <select
            value={value.type}
            onChange={(event) =>
              onChange({ ...value, type: event.target.value as AssetType })
            }
          >
            {TYPES.map((type) => (
              <option key={type.id} value={type.id}>
                {type.label}
              </option>
            ))}
          </select>
        </label>
        <label>
          <span>Name</span>
          <input
            required
            maxLength={80}
            value={value.name}
            onChange={(event) => onChange({ ...value, name: event.target.value })}
          />
        </label>
      </div>
      <label>
        <span>Description used in prompts</span>
        <textarea
          required
          maxLength={1500}
          rows={3}
          value={value.promptDescription}
          onChange={(event) =>
            onChange({ ...value, promptDescription: event.target.value })
          }
        />
      </label>
    </>
  );
}

function AssetCard({
  pageId,
  asset,
  onChange,
  onDelete,
}: {
  pageId: string;
  asset: Asset;
  onChange: (asset: Asset) => void;
  onDelete: () => void;
}) {
  const [form, setForm] = useState({
    type: asset.type,
    name: asset.name,
    promptDescription: asset.promptDescription,
  });
  const [plan, setPlan] = useState<ImagePlan | null>(null);
  const [candidates, setCandidates] = useState<Generation[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const dirty =
    form.type !== asset.type ||
    form.name !== asset.name ||
    form.promptDescription !== asset.promptDescription;

  const candidateIds = asset.candidateGenerationIds.slice(0, 6).join(",");
  const [poll, setPoll] = useState(0);

  useEffect(() => {
    if (!candidateIds) return;
    let active = true;
    Promise.all(
      candidateIds
        .split(",")
        // A generation that never started or was deleted is left out.
        .map((id) => getGeneration(id, pageId).catch(() => null)),
    ).then((found) => {
      if (active) setCandidates(found.filter((item): item is Generation => item !== null));
    });
    return () => {
      active = false;
    };
  }, [pageId, candidateIds, poll]);

  const processing = candidates.some((item) => item.status === "PROCESSING");
  useEffect(() => {
    if (!processing) return;
    const timer = window.setTimeout(() => setPoll((value) => value + 1), 3000);
    return () => window.clearTimeout(timer);
  }, [processing, poll]);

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

  const change = (action: () => Promise<Asset>) =>
    run(async () => onChange(await action()));

  return (
    <article className="creative-card">
      <form
        className="creative-form"
        onSubmit={(event) => {
          event.preventDefault();
          void change(() =>
            updateAsset(pageId, asset.id, { ...form, version: asset.version }),
          );
        }}
      >
        <AssetFields value={form} onChange={setForm} />
        <div className="creative-actions">
          {dirty && (
            <button type="submit" className="primary-button small-button" disabled={busy}>
              Save
            </button>
          )}
          <button
            type="button"
            className="secondary-button small-button"
            disabled={busy || dirty}
            onClick={() =>
              void run(async () => setPlan(await getImagePlan(pageId, asset.id)))
            }
          >
            Create reference image
          </button>
          <button
            type="button"
            className="icon-button danger-icon"
            aria-label={`Delete ${asset.name}`}
            title="Delete"
            onClick={onDelete}
          >
            <Trash2 size={15} aria-hidden="true" />
          </button>
        </div>
      </form>

      {plan && (
        <div className="creative-approval">
          <label>
            <span>Model</span>
            <select
              value={plan.model}
              onChange={(event) => {
                const model = event.target.value;
                void run(async () =>
                  setPlan(await getImagePlan(pageId, asset.id, model)),
                );
              }}
            >
              {plan.models.map((model) => (
                <option key={model}>{model}</option>
              ))}
            </select>
          </label>
          <label>
            <span>Prompt</span>
            <textarea
              rows={5}
              maxLength={7000}
              value={plan.prompt}
              onChange={(event) => setPlan({ ...plan, prompt: event.target.value })}
            />
          </label>
          <div className="creative-actions">
            <button
              type="button"
              className="primary-button small-button"
              disabled={busy}
              onClick={() =>
                void run(async () => {
                  const next = await generateAssetImage(
                    pageId,
                    asset.id,
                    plan.model,
                    plan.prompt,
                  );
                  setPlan(null);
                  onChange(next);
                })
              }
            >
              {busy ? "Generating..." : `Generate${creditsLabel(plan.credits)}`}
            </button>
            <button
              type="button"
              className="secondary-button small-button"
              onClick={() => setPlan(null)}
            >
              Cancel
            </button>
          </div>
        </div>
      )}

      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      {asset.references.length > 0 && (
        <ul className="creative-thumbs" aria-label={`${asset.name} reference images`}>
          {asset.references.map((reference) => (
            <li key={reference.id}>
              <img src={reference.url} alt={`${asset.name} reference`} />
              {reference.primary ? (
                <span className="status">In use</span>
              ) : (
                <button
                  type="button"
                  className="secondary-button small-button"
                  onClick={() =>
                    void change(() =>
                      setPrimaryReference(pageId, asset.id, reference.id),
                    )
                  }
                >
                  Use this
                </button>
              )}
              <button
                type="button"
                className="secondary-button small-button"
                onClick={() =>
                  void change(() => removeReference(pageId, asset.id, reference.id))
                }
              >
                Remove
              </button>
            </li>
          ))}
        </ul>
      )}

      {candidates.some(
        (item) => !asset.references.some((reference) => reference.generationId === item.id),
      ) && (
        <ul className="creative-thumbs" aria-label={`${asset.name} new images`}>
          {candidates
            .filter(
              (item) =>
                !asset.references.some((reference) => reference.generationId === item.id),
            )
            .map((item) => (
              <li key={item.id}>
                {item.status === "COMPLETED" && item.outputs[0] ? (
                  <>
                    <img src={item.outputs[0].url} alt={`${asset.name} candidate`} />
                    <button
                      type="button"
                      className="primary-button small-button"
                      disabled={busy || dirty}
                      onClick={() =>
                        void change(() => addReference(pageId, asset.id, item.id))
                      }
                    >
                      Approve
                    </button>
                  </>
                ) : (
                  <span className="status">
                    {item.status === "FAILED" ? (item.error ?? "Failed") : "Generating..."}
                  </span>
                )}
              </li>
            ))}
        </ul>
      )}
    </article>
  );
}

export function creditsLabel(credits: number | null) {
  return credits === null ? "" : ` (about ${credits} credits)`;
}
