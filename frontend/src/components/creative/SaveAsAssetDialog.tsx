import { FormEvent, useEffect, useState } from "react";
import { createPortal } from "react-dom";
import {
  addReference,
  createAsset,
  errorMessage,
  listAssets,
  type Asset,
  type AssetType,
  type ReferenceSource,
} from "../../creativeApi";

export const ASSET_TYPES: { id: AssetType; label: string }[] = [
  { id: "CHARACTER", label: "Character" },
  { id: "LOCATION", label: "Location" },
  { id: "PROP", label: "Prop" },
  { id: "STYLE", label: "Style" },
];

/** Keeps an image as the reference of a new or existing page asset. */
export function SaveAsAssetDialog({
  pageId,
  source,
  onClose,
}: {
  pageId: string;
  source: ReferenceSource;
  onClose: () => void;
}) {
  const [assets, setAssets] = useState<Asset[] | null>(null);
  const [assetId, setAssetId] = useState("");
  const [variantId, setVariantId] = useState("");
  const [type, setType] = useState<AssetType>("CHARACTER");
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [busy, setBusy] = useState(false);
  const [saved, setSaved] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    listAssets(pageId)
      .then(setAssets)
      .catch((caught) => setError(errorMessage(caught)));
  }, [pageId]);

  const selected = assets?.find((asset) => asset.id === assetId);

  async function save(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError("");
    try {
      let target = selected;
      if (!target) {
        const created = await createAsset(pageId, {
          type,
          name,
          promptDescription: description,
        });
        setAssets((current) => [...(current ?? []), created]);
        // A retry after a failed image copy reuses the asset instead of adding another.
        setAssetId(created.id);
        target = created;
      }
      await addReference(pageId, target.id, {
        ...source,
        variantId: variantId || undefined,
      });
      setSaved(target.name);
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy(false);
    }
  }

  return createPortal(
    <div
      className="confirm-layer save-asset-layer"
      onMouseDown={(event) => {
        event.stopPropagation();
        onClose();
      }}
      onKeyDown={(event) => {
        if (event.key === "Escape") {
          event.stopPropagation();
          onClose();
        }
      }}
    >
      <div
        className="panel confirm-dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby="save-asset-title"
        onMouseDown={(event) => event.stopPropagation()}
      >
        <h3 id="save-asset-title">Save as asset</h3>
        {saved ? (
          <>
            <p className="status" role="status">
              Saved to {saved}.
            </p>
            <div className="confirm-dialog-actions">
              <button type="button" className="primary-button" autoFocus onClick={onClose}>
                Done
              </button>
            </div>
          </>
        ) : (
          <form className="creative-form" onSubmit={save}>
            <label>
              <span>Asset</span>
              <select
                autoFocus
                value={assetId}
                onChange={(event) => {
                  setAssetId(event.target.value);
                  setVariantId("");
                }}
              >
                <option value="">New asset</option>
                {assets?.map((asset) => (
                  <option key={asset.id} value={asset.id}>
                    {asset.name}
                  </option>
                ))}
              </select>
            </label>
            {selected ? (
              selected.variants.length > 0 && (
                <label>
                  <span>Variant</span>
                  <select
                    value={variantId}
                    onChange={(event) => setVariantId(event.target.value)}
                  >
                    <option value="">Default look</option>
                    {selected.variants.map((variant) => (
                      <option key={variant.id} value={variant.id}>
                        {variant.name}
                      </option>
                    ))}
                  </select>
                </label>
              )
            ) : (
              <>
                <label>
                  <span>Type</span>
                  <select
                    value={type}
                    onChange={(event) => setType(event.target.value as AssetType)}
                  >
                    {ASSET_TYPES.map((item) => (
                      <option key={item.id} value={item.id}>
                        {item.label}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  <span>Name</span>
                  <input
                    required
                    maxLength={80}
                    value={name}
                    onChange={(event) => setName(event.target.value)}
                  />
                </label>
                <label>
                  <span>Description used in prompts</span>
                  <textarea
                    required
                    maxLength={1500}
                    rows={3}
                    value={description}
                    onChange={(event) => setDescription(event.target.value)}
                  />
                </label>
              </>
            )}
            {error && (
              <p className="error" role="alert">
                {error}
              </p>
            )}
            <div className="confirm-dialog-actions">
              <button type="button" className="secondary-button" onClick={onClose}>
                Cancel
              </button>
              <button
                type="submit"
                className="primary-button"
                disabled={busy || assets === null}
              >
                {busy ? "Saving..." : "Save"}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>,
    document.body,
  );
}
