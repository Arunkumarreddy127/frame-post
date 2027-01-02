import { listAssets } from "../../creativeApi";
import type { Confirm } from "../ConfirmDialog";

/**
 * Asks before deleting a production, including what happens to assets made only for it.
 * Returns null when cancelled, otherwise what to do with those assets.
 */
export async function confirmProductionDelete(
  confirm: Confirm,
  pageId: string | undefined,
  productionId: string,
): Promise<"move" | "delete" | null> {
  const owned = pageId
    ? (await listAssets(pageId)).filter(
        (asset) => asset.scope === "PRODUCTION" && asset.scopeId === productionId,
      )
    : [];
  let remove = false;
  const accepted = await confirm({
    title: "Delete this production?",
    message: owned.length
      ? `Its items will stay in the library. Assets made for it (${owned
          .map((asset) => asset.name)
          .join(", ")}) move to the page unless you delete them.`
      : "Its items will stay in the library.",
    confirmLabel: "Delete production",
    danger: true,
    checkbox: owned.length
      ? { label: "Also delete its assets", onChange: (checked) => (remove = checked) }
      : undefined,
  });
  if (!accepted) return null;
  return remove ? "delete" : "move";
}
