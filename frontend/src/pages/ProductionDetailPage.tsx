import { useCallback, useEffect, useState } from "react";
import { ChevronRight, Clapperboard, Image, Paperclip } from "lucide-react";
import { Link, useParams } from "react-router-dom";
import { AppShell } from "../components/AppShell";
import { useConfirm } from "../components/ConfirmDialog";
import { ClipBoard } from "../components/creative/ClipBoard";
import { confirmProductionDelete } from "../components/creative/confirmProductionDelete";
import { LinkedAssets } from "../components/creative/LinkedAssets";
import { ProductionBrief } from "../components/creative/ProductionBrief";
import { LibraryPicker } from "../components/library/LibraryPicker";
import { MediaTile } from "../components/media/MediaTile";
import { MediaViewer } from "../components/media/MediaViewer";
import { getCatalog } from "../generationApi";
import {
  getProduction,
  listProductionItems,
  updateProduction,
  deleteProduction,
  removeProductionItem,
  addProductionItem,
} from "../productionApi";
import { formatDateTime } from "../format";
import type {
  Production,
  ProductionItem,
  MediaItem,
  CatalogGenerationType,
  ShellRouteProps,
} from "../types";
import { GenerationComposerPage } from "./GenerationComposerPage";
import { PRODUCTION_UPDATED_EVENT } from "../components/agent/useAgentRuns";

type ProductionDetailPageProps = ShellRouteProps & {
  pageId?: string;
};

export function ProductionDetailPage({
  user,
  onLogout,
  pageId,
}: ProductionDetailPageProps) {
  const { pageId: routePageId, productionId } = useParams<{
    pageId?: string;
    productionId?: string;
  }>();
  const activePageId = pageId ?? routePageId;

  const [production, setProduction] = useState<Production | null>(null);
  const [items, setItems] = useState<ProductionItem[]>([]);
  const [viewing, setViewing] = useState<MediaItem | null>(null);
  const { confirm, dialog: confirmDialog } = useConfirm();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [editing, setEditing] = useState(false);
  const [editName, setEditName] = useState("");
  const [editDescription, setEditDescription] = useState("");
  const [libraryPickerOpen, setLibraryPickerOpen] = useState(false);
  const [generationTypes, setGenerationTypes] = useState<CatalogGenerationType[]>([]);
  const [workflowError, setWorkflowError] = useState("");
  const [composerType, setComposerType] = useState<string | null>(null);

  useEffect(() => {
    getCatalog()
      .then((catalog) => {
        setGenerationTypes(catalog.generationTypes);
      })
      .catch((caught: unknown) =>
        setWorkflowError(
          caught instanceof Error ? caught.message : "Unable to load generators",
        ),
      );
  }, []);

  async function loadProduction(showLoading = true) {
    if (!productionId) return;
    try {
      if (showLoading) setLoading(true);
      setError("");
      const data = await getProduction(activePageId, productionId);
      setProduction(data);
      setEditName(data.name);
      setEditDescription(data.description || "");

      const itemsData = await listProductionItems(activePageId, productionId);
      setItems(itemsData);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Unable to load production"
      );
    } finally {
      if (showLoading) setLoading(false);
    }
  }

  useEffect(() => {
    void loadProduction();
  }, [activePageId, productionId]);

  // The agent adds items in the background. Edit fields are left as the user has them.
  useEffect(() => {
    if (!productionId) return;
    let active = true;
    const refresh = () => {
      Promise.all([
        getProduction(activePageId, productionId),
        listProductionItems(activePageId, productionId),
      ])
        .then(([data, itemsData]) => {
          if (!active) return;
          setProduction(data);
          setItems(itemsData);
        })
        .catch(() => undefined);
    };
    window.addEventListener(PRODUCTION_UPDATED_EVENT, refresh);
    return () => {
      active = false;
      window.removeEventListener(PRODUCTION_UPDATED_EVENT, refresh);
    };
  }, [activePageId, productionId]);

  const hasProcessingItems = items.some(
    (item) => item.generation.status === "PROCESSING",
  );
  const mediaItems = items.flatMap((item) => item.generation.outputs.slice(0, 1));

  useEffect(() => {
    if (!productionId || !hasProcessingItems) return;
    let active = true;
    const timer = window.setInterval(() => {
      listProductionItems(activePageId, productionId)
        .then((updatedItems) => {
          if (active) setItems(updatedItems);
        })
        .catch((caught: unknown) => {
          if (active) {
            setError(
              caught instanceof Error
                ? caught.message
                : "Unable to refresh production items",
            );
          }
        });
    }, 2000);
    return () => {
      active = false;
      window.clearInterval(timer);
    };
  }, [activePageId, hasProcessingItems, productionId]);

  const reloadItems = useCallback(() => {
    if (!productionId) return;
    listProductionItems(activePageId, productionId)
      .then(setItems)
      .catch(() => undefined);
  }, [activePageId, productionId]);

  async function handleUpdate(e: React.FormEvent) {
    e.preventDefault();
    if (!production || !editName.trim()) return;

    try {
      const updated = await updateProduction(
        activePageId,
        production.id,
        editName.trim(),
        editDescription.trim() || undefined
      );
      setProduction(updated);
      setEditing(false);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Unable to update production"
      );
    }
  }

  async function handleDelete() {
    if (!production) return;
    try {
      const assets = await confirmProductionDelete(confirm, activePageId, production.id);
      if (!assets) return;
      await deleteProduction(activePageId, production.id, assets);
      window.location.href = activePageId ? `/pages/${activePageId}/productions` : `/productions`;
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Unable to delete production"
      );
    }
  }

  async function handleAddItem(generationId: string) {
    if (!production) return;

    try {
      const added = await addProductionItem(
        activePageId,
        production.id,
        generationId
      );
      setItems([...items, added]);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Unable to add item (may already be in this production)"
      );
    }
  }

  async function handleRemoveItem(generationId: string) {
    if (!production) return;
    const accepted = await confirm({
      title: "Remove from this production?",
      message: "The item stays in the library.",
      confirmLabel: "Remove",
      danger: true,
    });
    if (!accepted) return;

    try {
      await removeProductionItem(activePageId, production.id, generationId);
      setItems(items.filter((item) => item.generationId !== generationId));
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Unable to remove item"
      );
    }
  }

  if (loading) {
    return (
      <AppShell
        user={user}
        onLogout={onLogout}
        pageTitle="Loading..."
        sidebar={activePageId ? "page" : "global"}
        pageId={activePageId}
        backTo={activePageId ? `/pages/${activePageId}/productions` : `/productions`}
      >
        <p className="status">Loading production...</p>
      </AppShell>
    );
  }

  if (error || !production) {
    return (
      <AppShell
        user={user}
        onLogout={onLogout}
        pageTitle="Production not found"
        sidebar={activePageId ? "page" : "global"}
        pageId={activePageId}
        backTo={activePageId ? `/pages/${activePageId}/productions` : `/productions`}
      >
        <div className="panel error-panel">
          <p className="error">{error || "Production not found."}</p>
          <Link
            to={
              activePageId
                ? `/pages/${activePageId}/productions`
                : `/productions`
            }
            className="primary-button"
          >
            ← Back to Productions
          </Link>
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle={production.name}
      sidebar={activePageId ? "page" : "global"}
      pageId={activePageId}
      backTo={activePageId ? `/pages/${activePageId}/productions` : `/productions`}
    >
      <Link
        to={activePageId ? `/pages/${activePageId}/productions` : "/productions"}
        className="back-link"
      >
        ← Back to Productions
      </Link>
      <form className="app-page-header production-detail-header" onSubmit={handleUpdate}>
        <div>
          <p className="eyebrow">Production</p>
          {editing ? (
            <>
              <input
                className="app-page-title production-inline-title"
                aria-label="Production title"
                type="text"
                value={editName}
                onChange={(event) => setEditName(event.target.value)}
                maxLength={120}
                autoFocus
              />
              <textarea
                className="app-page-description production-inline-description"
                aria-label="Production description"
                placeholder="Description (optional)"
                value={editDescription}
                onChange={(event) => setEditDescription(event.target.value)}
                maxLength={2000}
                rows={2}
              />
            </>
          ) : (
            <>
              <h1 className="app-page-title">{production.name}</h1>
              {production.description && (
                <p className="app-page-description">{production.description}</p>
              )}
            </>
          )}
        </div>
        <div style={{ display: "flex", gap: "0.5rem" }}>
          {editing ? (
            <>
              <button
                type="submit"
                className="primary-button"
                disabled={!editName.trim()}
              >
                Save
              </button>
              <button
                type="button"
                onClick={() => setEditing(false)}
                className="secondary-button"
              >
                Cancel
              </button>
            </>
          ) : (
            <button
              type="button"
              onClick={() => {
                setEditName(production.name);
                setEditDescription(production.description || "");
                setEditing(true);
              }}
              className="secondary-button"
            >
              Edit
            </button>
          )}
          <button
            type="button"
            onClick={handleDelete}
            className="secondary-button danger"
          >
            Delete
          </button>
        </div>
      </form>

      {error && <div className="panel error-panel"><p className="error">{error}</p></div>}

      <ProductionBrief
        key={`brief-${production.id}`}
        pageId={activePageId}
        production={production}
        onSaved={setProduction}
      />

      {activePageId && (
        <LinkedAssets
          key={`assets-${production.id}`}
          pageId={activePageId}
          productionId={production.id}
        />
      )}

      {activePageId && (
        <ClipBoard
          key={`clips-${production.id}`}
          pageId={activePageId}
          productionId={production.id}
          onGenerated={reloadItems}
        />
      )}

      <div className="production-outlet">
        {composerType ? (
          <GenerationComposerPage
            user={user}
            onLogout={onLogout}
            pageId={activePageId}
            typeId={composerType}
            productionId={production.id}
            embedded
            onBack={() => setComposerType(null)}
            onGenerationAdded={() => {
              setComposerType(null);
              void loadProduction(false);
            }}
          />
        ) : (
          <section className="panel production-generators">
            <div>
              <h2>Generate content</h2>
              <p>Choose an image generator or a workflow by its output media type.</p>
            </div>
            {workflowError && <p className="error" role="alert">{workflowError}</p>}
            <ul className="create-list">
              {generationTypes.map((type) => (
                <li key={type.id}>
                  <button
                    className="create-item production-generator-card"
                    type="button"
                    onClick={() => setComposerType(type.id)}
                  >
                    <span className="create-item-icon">
                      {type.id.toLowerCase() === "video" ? (
                        <Clapperboard size={20} strokeWidth={1.8} aria-hidden="true" />
                      ) : (
                        <Image size={20} strokeWidth={1.8} aria-hidden="true" />
                      )}
                    </span>
                    <span className="create-item-text">
                      <strong>{type.label}</strong>
                      <span>
                        {type.providers.length} provider
                        {type.providers.length !== 1 ? "s" : ""}
                      </span>
                    </span>
                    <ChevronRight
                      className="create-item-chevron"
                      size={18}
                      aria-hidden="true"
                    />
                  </button>
                </li>
              ))}
              <li>
                <button
                  className="create-item production-generator-card"
                  type="button"
                  onClick={() => setLibraryPickerOpen(true)}
                >
                  <span className="create-item-icon">
                    <Paperclip size={20} strokeWidth={1.8} aria-hidden="true" />
                  </span>
                  <span className="create-item-text">
                    <strong>Add from Library</strong>
                    <span>Existing media</span>
                  </span>
                  <ChevronRight
                    className="create-item-chevron"
                    size={18}
                    aria-hidden="true"
                  />
                </button>
              </li>
            </ul>
          </section>
        )}
      </div>

      {libraryPickerOpen && (
        <LibraryPicker
          pageId={activePageId}
          accept={[]}
          mediaTypes={["image", "video"]}
          excludeGenerationIds={items.map((item) => item.generationId)}
          limit={1}
          onClose={() => setLibraryPickerOpen(false)}
          onSelect={([item]) => {
            setLibraryPickerOpen(false);
            if (item) void handleAddItem(item.generationId);
          }}
        />
      )}

      {items.length === 0 ? (
        <div className="panel">
          <p className="status">No items in this production yet.</p>
        </div>
      ) : (
        <div className="media-grid">
          {items.map((item) => {
            const output = item.generation.outputs[0];
            const mediaType =
              item.generation.mediaType === "VIDEO" ? "Video" : "Image";
            const statusLabel =
              item.generation.status === "PROCESSING"
                ? "Generating..."
                : item.generation.status === "FAILED"
                  ? "Generation failed"
                  : "No output";

            return (
              <article
                className="library-card production-media-card"
                key={item.generationId}
              >
                {output ? (
                  <MediaTile
                    item={output}
                    alt={output.name}
                    className="library-media-tile production-media-tile"
                    onOpen={() => setViewing(output)}
                  />
                ) : (
                  <div className="media-tile library-media-tile production-media-tile">
                    <div className="media-tile-preview">
                      <span className="production-media-placeholder">
                        {statusLabel}
                      </span>
                    </div>
                  </div>
                )}
                <div className="library-card-caption production-media-caption">
                  <h3 className="library-name" title={output?.name ?? statusLabel}>
                    {output?.name ?? statusLabel}
                  </h3>
                  <div className="library-metadata-row">
                    <span className="library-metadata-label">{mediaType}</span>
                    <span className="library-metadata-label">
                      {item.generation.status.toLowerCase()}
                    </span>
                    <span className="library-metadata-label">
                      {formatDateTime(item.generation.createdAt)}
                    </span>
                  </div>
                  <button
                    type="button"
                    onClick={() => handleRemoveItem(item.generationId)}
                    className="secondary-button danger-button production-remove-button"
                  >
                    Remove
                  </button>
                </div>
              </article>
            );
          })}
        </div>
      )}

      <style>{`
        .production-generators {
          display: grid;
          gap: 1rem;
          margin-bottom: 1.5rem;
        }
        .production-generators h2 {
          margin: 0;
        }
        .production-generator-card {
          width: 100%;
          text-align: left;
        }
      `}</style>
      {confirmDialog}
      {viewing && (
        <MediaViewer
          item={viewing}
          items={mediaItems}
          onSelect={setViewing}
          onClose={() => setViewing(null)}
        />
      )}
    </AppShell>
  );
}
