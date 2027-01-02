import { FormEvent, useCallback, useEffect, useState } from "react";
import { Trash2 } from "lucide-react";
import { useConfirm } from "../ConfirmDialog";
import {
  ASSET_ATTRIBUTES,
  addReference,
  createAsset,
  deleteAsset,
  errorMessage,
  generateAssetImage,
  getImagePlan,
  librarySource,
  listAssets,
  removeReference,
  setPrimaryReference,
  updateAsset,
  type Asset,
  type AssetType,
  type ImagePlan,
} from "../../creativeApi";
import { getGeneration } from "../../generationApi";
import { listProductions } from "../../productionApi";
import type { Generation, Production } from "../../types";
import { LibraryPicker } from "../library/LibraryPicker";
import { ASSET_TYPES } from "./SaveAsAssetDialog";

type AssetForm = {
  type: AssetType;
  name: string;
  promptDescription: string;
  attributes: Record<string, string>;
  variants: { id?: string; name: string; description: string }[];
};

const EMPTY: AssetForm = {
  type: "CHARACTER",
  name: "",
  promptDescription: "",
  attributes: {},
  variants: [],
};

const toForm = (asset: Asset): AssetForm => ({
  type: asset.type,
  name: asset.name,
  promptDescription: asset.promptDescription,
  attributes: asset.attributes,
  variants: asset.variants,
});

/** Only the fields the chosen type has are sent. */
const toInput = (form: AssetForm) => ({
  ...form,
  attributes: Object.fromEntries(
    ASSET_ATTRIBUTES[form.type]
      .map(({ key }) => [key, form.attributes[key] ?? ""])
      .filter(([, value]) => value.trim()),
  ),
});

/** The recurring characters, locations, props and styles of a page with their reference images. */
export function CastPanel({ pageId }: { pageId: string }) {
  const [assets, setAssets] = useState<Asset[] | null>(null);
  const [productions, setProductions] = useState<Production[]>([]);
  const [draft, setDraft] = useState(EMPTY);
  const [productionId, setProductionId] = useState("");
  const [error, setError] = useState("");
  const { confirm, dialog } = useConfirm();

  useEffect(() => {
    listAssets(pageId)
      .then(setAssets)
      .catch((caught) => setError(errorMessage(caught)));
    listProductions(pageId)
      .then(setProductions)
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
      const created = await createAsset(pageId, {
        ...toInput(draft),
        productionId: productionId || undefined,
      });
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
        <p className="status">Loading assets...</p>
      ) : assets.length === 0 ? (
        <p className="status">No characters, locations, props or styles yet.</p>
      ) : (
        assets.map((asset) => (
          <AssetCard
            key={`${asset.id}:${asset.version}`}
            pageId={pageId}
            asset={asset}
            onlyFor={
              asset.scope === "PRODUCTION"
                ? (productions.find((item) => item.id === asset.scopeId)?.name ??
                  "one production")
                : null
            }
            onChange={replace}
            onDelete={() => void remove(asset)}
          />
        ))
      )}
      <form className="creative-form creative-card" onSubmit={add}>
        <h4>Add an asset</h4>
        <AssetFields value={draft} onChange={setDraft} />
        {productions.length > 0 && (
          <label>
            <span>Available to</span>
            <select
              value={productionId}
              onChange={(event) => setProductionId(event.target.value)}
            >
              <option value="">The whole page</option>
              {productions.map((item) => (
                <option key={item.id} value={item.id}>
                  Only {item.name}
                </option>
              ))}
            </select>
          </label>
        )}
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
  value: AssetForm;
  onChange: (value: AssetForm) => void;
}) {
  const changeVariant = (index: number, change: Partial<AssetForm["variants"][number]>) =>
    onChange({
      ...value,
      variants: value.variants.map((variant, position) =>
        position === index ? { ...variant, ...change } : variant,
      ),
    });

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
            {ASSET_TYPES.map((type) => (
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
      <details>
        <summary>Details and variants</summary>
        <div className="creative-form">
          {ASSET_ATTRIBUTES[value.type].map(({ key, label }) => (
            <label key={key}>
              <span>{label}</span>
              <input
                maxLength={500}
                value={value.attributes[key] ?? ""}
                onChange={(event) =>
                  onChange({
                    ...value,
                    attributes: { ...value.attributes, [key]: event.target.value },
                  })
                }
              />
            </label>
          ))}
          {value.variants.map((variant, index) => (
            <div className="creative-row" key={variant.id ?? index}>
              <label>
                <span>Variant name</span>
                <input
                  required
                  maxLength={80}
                  value={variant.name}
                  onChange={(event) => changeVariant(index, { name: event.target.value })}
                />
              </label>
              <label>
                <span>What changes</span>
                <input
                  required
                  maxLength={500}
                  value={variant.description}
                  onChange={(event) =>
                    changeVariant(index, { description: event.target.value })
                  }
                />
              </label>
              <button
                type="button"
                className="secondary-button small-button"
                onClick={() =>
                  onChange({
                    ...value,
                    variants: value.variants.filter((_, position) => position !== index),
                  })
                }
              >
                Remove
              </button>
            </div>
          ))}
          {value.variants.length < 10 && (
            <button
              type="button"
              className="secondary-button small-button"
              onClick={() =>
                onChange({
                  ...value,
                  variants: [...value.variants, { name: "", description: "" }],
                })
              }
            >
              Add variant
            </button>
          )}
        </div>
      </details>
    </>
  );
}

function AssetCard({
  pageId,
  asset,
  onlyFor,
  onChange,
  onDelete,
}: {
  pageId: string;
  asset: Asset;
  onlyFor: string | null;
  onChange: (asset: Asset) => void;
  onDelete: () => void;
}) {
  const [form, setForm] = useState(() => toForm(asset));
  const [variantId, setVariantId] = useState("");
  const [picking, setPicking] = useState(false);
  const [plan, setPlan] = useState<ImagePlan | null>(null);
  const [candidates, setCandidates] = useState<Generation[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const dirty = JSON.stringify(form) !== JSON.stringify(toForm(asset));
  const variantName = (id: string | null) =>
    asset.variants.find((variant) => variant.id === id)?.name;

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
            updateAsset(pageId, asset.id, { ...toInput(form), version: asset.version }),
          );
        }}
      >
        {onlyFor && <p className="status">Only for {onlyFor}</p>}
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

      <div className="creative-actions">
        {asset.variants.length > 0 && (
          <label>
            <span>New images are for </span>
            <select value={variantId} onChange={(event) => setVariantId(event.target.value)}>
              <option value="">Default look</option>
              {asset.variants.map((variant) => (
                <option key={variant.id} value={variant.id}>
                  {variant.name}
                </option>
              ))}
            </select>
          </label>
        )}
        <button
          type="button"
          className="secondary-button small-button"
          disabled={busy || dirty}
          onClick={() => setPicking(true)}
        >
          Add from Library
        </button>
      </div>
      {picking && (
        <LibraryPicker
          pageId={pageId}
          accept={[]}
          mediaTypes={["image"]}
          limit={1}
          onClose={() => setPicking(false)}
          onSelect={([item]) => {
            setPicking(false);
            if (item) {
              void change(() =>
                addReference(pageId, asset.id, {
                  ...librarySource(item),
                  variantId: variantId || undefined,
                }),
              );
            }
          }}
        />
      )}

      {asset.references.length > 0 && (
        <ul className="creative-thumbs" aria-label={`${asset.name} reference images`}>
          {asset.references.map((reference) => (
            <li key={reference.id}>
              <img src={reference.url} alt={`${asset.name} reference`} />
              {variantName(reference.variantId) && (
                <span className="status">{variantName(reference.variantId)}</span>
              )}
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
                        void change(() =>
                          addReference(pageId, asset.id, {
                            generationId: item.id,
                            variantId: variantId || undefined,
                          }),
                        )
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
