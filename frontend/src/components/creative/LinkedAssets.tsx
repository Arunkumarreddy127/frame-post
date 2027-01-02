import { FormEvent, useCallback, useEffect, useState } from "react";
import {
  errorMessage,
  linkAsset,
  listAssets,
  listRequirements,
  unlinkAsset,
  type Asset,
  type AssetRequirement,
  type AssetType,
  type RequirementInput,
} from "../../creativeApi";
import { PRODUCTION_UPDATED_EVENT } from "../agent/useAgentRuns";
import { ASSET_TYPES } from "./SaveAsAssetDialog";

const STATUS_LABELS = { NEEDED: "Needed", GENERATING: "Generating", READY: "Ready" };

/** The assets a page uses by default, or, with a productionId, what that production uses. */
export function LinkedAssets({ pageId, productionId }: { pageId: string; productionId?: string }) {
  const [items, setItems] = useState<AssetRequirement[] | null>(null);
  const [assets, setAssets] = useState<Asset[]>([]);
  const [choice, setChoice] = useState("");
  const [role, setRole] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    try {
      const [linked, all] = await Promise.all([
        listRequirements(pageId, productionId),
        listAssets(pageId),
      ]);
      setItems(linked);
      setAssets(all.filter((asset) => asset.scope === "PAGE" || asset.scopeId === productionId));
    } catch (caught) {
      setError(errorMessage(caught));
    }
  }, [pageId, productionId]);

  useEffect(() => {
    void load();
    const reload = () => void load();
    window.addEventListener(PRODUCTION_UPDATED_EVENT, reload);
    return () => window.removeEventListener(PRODUCTION_UPDATED_EVENT, reload);
  }, [load]);

  async function change(action: () => Promise<unknown>) {
    setBusy(true);
    setError("");
    try {
      await action();
      await load();
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy(false);
    }
  }

  const save = (input: RequirementInput) => change(() => linkAsset(pageId, productionId, input));

  const update = (item: AssetRequirement, changes: RequirementInput) =>
    save({
      requirementId: item.id,
      assetId: item.assetId,
      type: item.type,
      role: item.role,
      variantId: item.variantId,
      notes: item.notes,
      excluded: item.excluded,
      ...changes,
    });

  function add(event: FormEvent) {
    event.preventDefault();
    const planned = choice.startsWith("type:");
    void save(
      planned
        ? { type: choice.slice(5) as AssetType, role }
        : { assetId: choice, role },
    ).then(() => {
      setChoice("");
      setRole("");
    });
  }

  const linked = new Set(items?.map((item) => item.assetId));

  return (
    <section className="panel creative-panel" aria-label="Linked assets">
      <div>
        <p className="eyebrow">Assets</p>
        <h3>{productionId ? "Used in this production" : "Used by every production"}</h3>
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {!items ? (
        <p className="status">Loading linked assets...</p>
      ) : items.length === 0 ? (
        <p className="status">No assets linked yet.</p>
      ) : (
        <ul className="creative-stack">
          {items.map((item) => {
            const asset = assets.find((candidate) => candidate.id === item.assetId);
            const typeLabel = item.type.toLowerCase();
            const name = asset?.name ?? `New ${typeLabel}`;
            return (
              <li className="creative-actions" key={item.id}>
                <span>
                  <strong>{name}</strong> ({typeLabel}){item.role && `, ${item.role}`}
                </span>
                <span className="status">
                  {item.excluded ? "Left out" : STATUS_LABELS[item.status]}
                  {item.inherited && ", from the page"}
                </span>
                {asset && asset.variants.length > 0 && (
                  <select
                    aria-label={`${name} variant`}
                    value={item.variantId ?? ""}
                    disabled={busy}
                    onChange={(event) => void update(item, { variantId: event.target.value || null })}
                  >
                    <option value="">Any variant</option>
                    {asset.variants.map((variant) => (
                      <option key={variant.id} value={variant.id}>
                        {variant.name}
                      </option>
                    ))}
                  </select>
                )}
                {!item.assetId && (
                  <select
                    aria-label={`Fill new ${typeLabel}`}
                    value=""
                    disabled={busy}
                    onChange={(event) => void update(item, { assetId: event.target.value })}
                  >
                    <option value="">Choose asset</option>
                    {assets
                      .filter((candidate) => candidate.type === item.type && !linked.has(candidate.id))
                      .map((candidate) => (
                        <option key={candidate.id} value={candidate.id}>
                          {candidate.name}
                        </option>
                      ))}
                  </select>
                )}
                {productionId && (
                  <button
                    type="button"
                    className="secondary-button small-button"
                    disabled={busy}
                    onClick={() => void update(item, { excluded: !item.excluded })}
                  >
                    {item.excluded ? "Use again" : "Leave out"}
                  </button>
                )}
                {!item.inherited && !(asset?.scope === "PRODUCTION") && (
                  <button
                    type="button"
                    className="secondary-button small-button"
                    disabled={busy}
                    onClick={() => void change(() => unlinkAsset(pageId, productionId, item.id))}
                  >
                    Remove
                  </button>
                )}
              </li>
            );
          })}
        </ul>
      )}
      <form className="creative-actions" onSubmit={add}>
        <select
          aria-label="Asset to link"
          value={choice}
          required
          onFocus={() => void load()}
          onChange={(event) => setChoice(event.target.value)}
        >
          <option value="">Choose asset</option>
          {assets
            .filter((asset) => !linked.has(asset.id))
            .map((asset) => (
              <option key={asset.id} value={asset.id}>
                {asset.name}
              </option>
            ))}
          {ASSET_TYPES.map((type) => (
            <option key={type.id} value={`type:${type.id}`}>
              Not made yet: {type.label.toLowerCase()}
            </option>
          ))}
        </select>
        <input
          aria-label="Role"
          placeholder="Role (optional)"
          maxLength={200}
          value={role}
          onChange={(event) => setRole(event.target.value)}
        />
        <button type="submit" className="secondary-button small-button" disabled={busy}>
          Link asset
        </button>
      </form>
    </section>
  );
}
