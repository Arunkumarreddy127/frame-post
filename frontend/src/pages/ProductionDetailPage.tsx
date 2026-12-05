import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { AppShell } from "../components/AppShell";
import {
  getProduction,
  listProductionItems,
  updateProduction,
  deleteProduction,
  removeProductionItem,
  addProductionItem,
} from "../productionApi";
import { listGenerations } from "../generationApi";
import { formatDateTime } from "../format";
import type {
  Production,
  ProductionItem,
  Generation,
  ShellRouteProps,
} from "../types";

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
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [editing, setEditing] = useState(false);
  const [editName, setEditName] = useState("");
  const [editDescription, setEditDescription] = useState("");
  const [showLibraryPicker, setShowLibraryPicker] = useState(false);
  const [libraryItems, setLibraryItems] = useState<Generation[]>([]);
  const [libraryLoading, setLibraryLoading] = useState(false);

  async function loadProduction() {
    if (!productionId) return;
    try {
      setLoading(true);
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
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadProduction();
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
    if (
      !production ||
      !confirm(
        "Delete this production? Its items will stay in the library."
      )
    ) {
      return;
    }

    try {
      await deleteProduction(activePageId, production.id);
      window.location.href = activePageId ? `/pages/${activePageId}/productions` : `/productions`;
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Unable to delete production"
      );
    }
  }

  async function handleAddFromLibrary() {
    try {
      setLibraryLoading(true);
      const gens = await listGenerations({
        pageId: activePageId,
        globalOnly: false,
      });
      setLibraryItems(gens.items);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Unable to load library items"
      );
    } finally {
      setLibraryLoading(false);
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
      setShowLibraryPicker(false);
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
            Back to Productions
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
      <header className="app-page-header">
        <div>
          <p className="eyebrow">Production</p>
          <h1 className="app-page-title">{production.name}</h1>
          {production.description && (
            <p className="app-page-description">{production.description}</p>
          )}
        </div>
        <div style={{ display: "flex", gap: "0.5rem" }}>
          <button
            onClick={() => setEditing(!editing)}
            className="secondary-button"
          >
            {editing ? "Cancel" : "Edit"}
          </button>
          <button onClick={handleDelete} className="secondary-button danger">
            Delete
          </button>
        </div>
      </header>

      {error && <div className="panel error-panel"><p className="error">{error}</p></div>}

      {editing && (
        <form onSubmit={handleUpdate} className="panel" style={{ marginBottom: "1.5rem" }}>
          <div style={{ marginBottom: "1rem" }}>
            <label>Production Name *</label>
            <input
              type="text"
              value={editName}
              onChange={(e) => setEditName(e.target.value)}
              maxLength={120}
              autoFocus
            />
          </div>
          <div style={{ marginBottom: "1rem" }}>
            <label>Description (optional)</label>
            <textarea
              value={editDescription}
              onChange={(e) => setEditDescription(e.target.value)}
              maxLength={2000}
              rows={3}
            />
          </div>
          <div style={{ display: "flex", gap: "0.5rem" }}>
            <button type="submit" className="primary-button">
              Save
            </button>
            <button
              type="button"
              className="secondary-button"
              onClick={() => setEditing(false)}
            >
              Cancel
            </button>
          </div>
        </form>
      )}

      <div style={{ marginBottom: "1.5rem" }}>
        {!showLibraryPicker ? (
          <button
            onClick={() => {
              setShowLibraryPicker(true);
              void handleAddFromLibrary();
            }}
            className="primary-button"
          >
            + Add from Library
          </button>
        ) : (
          <div className="panel">
            <h3 style={{ marginTop: 0 }}>Select items to add</h3>
            {libraryLoading ? (
              <p className="status">Loading library...</p>
            ) : libraryItems.length === 0 ? (
              <p className="status">No items available.</p>
            ) : (
              <div
                style={{
                  display: "grid",
                  gridTemplateColumns: "repeat(auto-fill, minmax(100px, 1fr))",
                  gap: "0.5rem",
                  marginBottom: "1rem",
                }}
              >
                {libraryItems.map((gen) => {
                  const alreadyAdded = items.some(
                    (item) => item.generationId === gen.id
                  );
                  return (
                    <button
                      key={gen.id}
                      onClick={() => handleAddItem(gen.id)}
                      disabled={alreadyAdded}
                      style={{
                        padding: "0.5rem",
                        fontSize: "0.875rem",
                        opacity: alreadyAdded ? 0.5 : 1,
                        cursor: alreadyAdded ? "default" : "pointer",
                      }}
                      className="secondary-button"
                    >
                      {alreadyAdded ? "✓ Added" : "Add"}
                    </button>
                  );
                })}
              </div>
            )}
            <button
              onClick={() => setShowLibraryPicker(false)}
              className="secondary-button"
            >
              Done
            </button>
          </div>
        )}
      </div>

      {items.length === 0 ? (
        <div className="panel">
          <p className="status">No items in this production yet.</p>
        </div>
      ) : (
        <div className="media-grid">
          {items.map((item) => (
            <div key={item.generationId} className="media-item" style={{ position: "relative" }}>
              <div
                style={{
                  width: "100%",
                  paddingBottom: "100%",
                  position: "relative",
                  backgroundColor: "#f0f0f0",
                }}
              >
                <img
                  src={`data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='200' height='200'%3E%3Crect fill='%23ddd' width='200' height='200'/%3E%3C/svg%3E`}
                  alt={item.generation.id}
                  style={{
                    position: "absolute",
                    top: 0,
                    left: 0,
                    width: "100%",
                    height: "100%",
                    objectFit: "cover",
                  }}
                />
              </div>
              <button
                onClick={() => handleRemoveItem(item.generationId)}
                className="secondary-button danger"
                style={{
                  position: "absolute",
                  top: "0.5rem",
                  right: "0.5rem",
                  padding: "0.25rem 0.5rem",
                  fontSize: "0.75rem",
                }}
              >
                Remove
              </button>
            </div>
          ))}
        </div>
      )}

      <style>{`
        .media-grid {
          display: grid;
          grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
          gap: 1rem;
        }
        .secondary-button.danger {
          background-color: #f5f5f5;
          color: #d32f2f;
          border-color: #d32f2f;
        }
      `}</style>
    </AppShell>
  );
}
