import { useState, type FormEvent } from "react";
import { Pin } from "lucide-react";
import { errorMessage } from "../../creationApi";
import {
  ASSET_KINDS,
  saveAssetMeta,
  type AssetKind,
  type AssetMeta,
} from "../../scriptApi";
import type { CreationItem } from "../../types";

type AssetNotesProps = {
  pageId?: string;
  creationId: string;
  item: CreationItem;
  meta?: AssetMeta;
  onSaved: (itemId: string, meta: AssetMeta | null) => void;
};

/** Lets the user name an asset and describe it so the script assistant can reuse it consistently. */
export function AssetNotes({ pageId, creationId, item, meta, onSaved }: AssetNotesProps) {
  const [editing, setEditing] = useState(false);
  const [name, setName] = useState("");
  const [kind, setKind] = useState<AssetKind | "">("");
  const [description, setDescription] = useState("");
  const [pinned, setPinned] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const isImage = item.generation.outputs.some((output) => output.mediaType === "image");

  function open() {
    setName(meta?.name ?? "");
    setKind(meta?.kind ?? "");
    setDescription(meta?.description ?? "");
    setPinned(meta?.pinned ?? false);
    setError("");
    setEditing(true);
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setError("");
    try {
      const saved = await saveAssetMeta(pageId, creationId, item.id, {
        name,
        kind: kind || null,
        description,
        pinned,
      });
      onSaved(item.id, saved.name || saved.kind || saved.description || saved.pinned ? saved : null);
      setEditing(false);
    } catch (requestError) {
      setError(errorMessage(requestError, "Unable to save asset notes"));
    } finally {
      setBusy(false);
    }
  }

  if (!editing) {
    const kindLabel = ASSET_KINDS.find((entry) => entry.value === meta?.kind)?.label;
    return (
      <button type="button" className="asset-notes-summary" onClick={open}>
        {meta?.name ? <strong>{meta.name}</strong> : <span>Add script notes</span>}
        {kindLabel && <span className="asset-kind">{kindLabel}</span>}
        {meta?.pinned && <Pin size={12} aria-label="Pinned for the script assistant" />}
      </button>
    );
  }

  return (
    <form className="asset-notes-form" onSubmit={submit}>
      <label>
        Name
        <input
          value={name}
          maxLength={80}
          placeholder="Mira, Rooftop garden…"
          onChange={(event) => setName(event.target.value)}
          autoFocus
        />
      </label>
      <label>
        Kind
        <select value={kind} onChange={(event) => setKind(event.target.value as AssetKind | "")}>
          <option value="">Not set</option>
          {ASSET_KINDS.map((entry) => (
            <option key={entry.value} value={entry.value}>
              {entry.label}
            </option>
          ))}
        </select>
      </label>
      <label>
        Description
        <textarea
          rows={3}
          maxLength={1000}
          value={description}
          placeholder="Look, age, mood, materials. Defaults to the generation prompt."
          onChange={(event) => setDescription(event.target.value)}
        />
      </label>
      <label className="asset-notes-pin">
        <input
          type="checkbox"
          checked={pinned}
          onChange={(event) => setPinned(event.target.checked)}
        />
        <span>
          Pin for the script assistant
          {isImage ? " (it also sees the image)" : ""}
        </span>
      </label>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="creation-form-actions">
        <button type="button" className="secondary-button" onClick={() => setEditing(false)} disabled={busy}>
          Cancel
        </button>
        <button className="primary-button" disabled={busy}>
          Save
        </button>
      </div>
    </form>
  );
}
