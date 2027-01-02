import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { Archive, Check, Pencil, Plus, Trash2, X } from "lucide-react";
import { AppShell } from "../components/AppShell";
import { useConfirm } from "../components/ConfirmDialog";
import { EpisodeForm } from "../components/creative/EpisodeForm";
import { getFormat, type Format } from "../creativeApi";
import { PageHeader } from "../components/PageHeader";
import {
  listProductions,
  createProduction,
  updateProduction,
  deleteProduction,
} from "../productionApi";
import { formatDateTime } from "../format";
import type { Production, ShellRouteProps } from "../types";

type ProductionsPageProps = ShellRouteProps & {
  pageId?: string;
};

export function ProductionsPage({
  user,
  onLogout,
  pageId,
}: ProductionsPageProps) {
  const { pageId: routePageId } = useParams<{ pageId?: string }>();
  const activePageId = pageId ?? routePageId;

  const [productions, setProductions] = useState<Production[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const { confirm, dialog: confirmDialog } = useConfirm();
  const [showNewForm, setShowNewForm] = useState(false);
  const [newName, setNewName] = useState("");
  const [newDescription, setNewDescription] = useState("");
  const [creating, setCreating] = useState(false);
  const [renamingId, setRenamingId] = useState<string | null>(null);
  const [renameValue, setRenameValue] = useState("");
  const [format, setFormat] = useState<Format | null>(null);
  const [fromFormat, setFromFormat] = useState(true);
  const navigate = useNavigate();

  useEffect(() => {
    setFormat(null);
    if (!activePageId) return;
    getFormat(activePageId)
      .then((next) => setFormat(next.storyPattern ? next : null))
      .catch(() => undefined);
  }, [activePageId]);

  async function loadProductions() {
    try {
      setLoading(true);
      setError("");
      const data = await listProductions(activePageId);
      setProductions(data);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Unable to load productions"
      );
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadProductions();
  }, [activePageId]);

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    if (!newName.trim()) return;

    try {
      setCreating(true);
      const created = await createProduction(
        activePageId,
        newName.trim(),
        newDescription.trim() || undefined
      );
      setProductions([created, ...productions]);
      setNewName("");
      setNewDescription("");
      setShowNewForm(false);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Unable to create production"
      );
    } finally {
      setCreating(false);
    }
  }

  async function handleRename(event: React.FormEvent, prod: Production) {
    event.preventDefault();
    const name = renameValue.trim();
    if (!name || name === prod.name) {
      setRenamingId(null);
      return;
    }
    try {
      const updated = await updateProduction(
        activePageId,
        prod.id,
        name,
        prod.description || undefined,
      );
      setProductions((current) =>
        current.map((entry) => (entry.id === prod.id ? updated : entry)),
      );
      setRenamingId(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to rename production");
    }
  }

  async function handleDelete(id: string) {
    const accepted = await confirm({
      title: "Delete this production?",
      message: "Its items will stay in the library.",
      confirmLabel: "Delete production",
      danger: true,
    });
    if (!accepted) return;

    try {
      await deleteProduction(activePageId, id);
      setProductions(productions.filter((p) => p.id !== id));
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Unable to delete production"
      );
    }
  }

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle="Productions"
      sidebar={activePageId ? "page" : "global"}
      pageId={activePageId}
    >
      <PageHeader
        eyebrow="Productions"
        title="All productions"
        description="Organize your generated content into named collections."
        primaryAction={
          !showNewForm
            ? {
                label: "New Production",
                icon: <Plus size={16} />,
                onClick: () => setShowNewForm(true),
              }
            : undefined
        }
      />

      {error && <div className="panel error-panel"><p className="error">{error}</p></div>}

      {showNewForm && format && (
        <div className="creative-actions" role="group" aria-label="New production type">
          {([true, false] as const).map((option) => (
            <button
              type="button"
              key={String(option)}
              className={fromFormat === option ? "primary-button small-button" : "secondary-button small-button"}
              aria-pressed={fromFormat === option}
              onClick={() => setFromFormat(option)}
            >
              {option ? "From format" : "Blank"}
            </button>
          ))}
        </div>
      )}

      {showNewForm && format && fromFormat && activePageId && (
        <div className="panel creative-panel">
          <EpisodeForm
            pageId={activePageId}
            format={format}
            onCreated={(id) => navigate(`/pages/${activePageId}/productions/${id}`)}
          />
          <button type="button" className="secondary-button" onClick={() => setShowNewForm(false)}>
            Cancel
          </button>
        </div>
      )}

      {showNewForm && !(format && fromFormat) && (
        <form onSubmit={handleCreate} className="panel" style={{ marginBottom: "1.5rem" }}>
          <div style={{ marginBottom: "1rem" }}>
            <label>Production Name *</label>
            <input
              type="text"
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              placeholder="e.g. Fall campaign"
              maxLength={120}
              autoFocus
            />
          </div>
          <div style={{ marginBottom: "1rem" }}>
            <label>Description (optional)</label>
            <textarea
              value={newDescription}
              onChange={(e) => setNewDescription(e.target.value)}
              placeholder="Describe this production..."
              maxLength={2000}
              rows={3}
            />
          </div>
          <div style={{ display: "flex", gap: "0.5rem" }}>
            <button type="submit" className="primary-button" disabled={creating}>
              {creating ? "Creating..." : "Create"}
            </button>
            <button
              type="button"
              className="secondary-button"
              onClick={() => {
                setShowNewForm(false);
                setNewName("");
                setNewDescription("");
              }}
            >
              Cancel
            </button>
          </div>
        </form>
      )}

      {loading ? (
        <p className="status">Loading productions...</p>
      ) : productions.length === 0 ? (
        <div className="empty-state">
          <p>
            Productions group your best results into named sets, such as a
            campaign or a shoot. Create one, then add generations to it.
          </p>
          <button
            className="primary-button"
            type="button"
            onClick={() => setShowNewForm(true)}
          >
            Create a production
          </button>
        </div>
      ) : (
        <div className="production-grid">
          {productions.map((prod) => (
            <div key={prod.id} className="production-card-wrap">
              <Link
                to={`${activePageId ? `/pages/${activePageId}` : ""}/productions/${prod.id}`}
                className="production-card"
              >
                <div className="production-cover">
                  {prod.coverUrl ? (
                    prod.coverMediaType === "video" ? (
                      <video
                        className="production-cover-media"
                        src={prod.coverUrl}
                        preload="metadata"
                        muted
                        playsInline
                      />
                    ) : (
                      <img
                        className="production-cover-media"
                        src={prod.coverUrl}
                        alt=""
                        loading="lazy"
                      />
                    )
                  ) : (
                  <div className="production-cover-empty">
                    <Archive size={28} strokeWidth={1.5} aria-hidden="true" />
                    <span>{prod.itemCount === 0 ? "No items yet" : "Production"}</span>
                  </div>
                  )}
                </div>
                <div className="production-info">
                  <h3>{prod.name}</h3>
                  {prod.description && <p className="description">{prod.description}</p>}
                  <p className="item-count">{prod.itemCount} item{prod.itemCount !== 1 ? "s" : ""}</p>
                </div>
                <div className="production-meta">
                  <small>{formatDateTime(prod.updatedAt)}</small>
                </div>
              </Link>
              {renamingId === prod.id ? (
                <form
                  className="production-rename"
                  onSubmit={(event) => void handleRename(event, prod)}
                >
                  <input
                    value={renameValue}
                    maxLength={120}
                    onChange={(event) => setRenameValue(event.target.value)}
                    aria-label={`New name for ${prod.name}`}
                    autoFocus
                    onKeyDown={(event) => {
                      if (event.key === "Escape") setRenamingId(null);
                    }}
                  />
                  <button type="submit" className="icon-button" aria-label="Save name" title="Save" disabled={!renameValue.trim()}>
                    <Check size={16} aria-hidden="true" />
                  </button>
                  <button type="button" className="icon-button" aria-label="Cancel rename" title="Cancel" onClick={() => setRenamingId(null)}>
                    <X size={16} aria-hidden="true" />
                  </button>
                </form>
              ) : (
                <div className="production-card-actions">
                  <button
                    type="button"
                    className="icon-button"
                    aria-label={`Rename ${prod.name}`}
                    title="Rename"
                    onClick={() => {
                      setRenamingId(prod.id);
                      setRenameValue(prod.name);
                    }}
                  >
                    <Pencil size={15} aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    className="icon-button danger-icon"
                    aria-label={`Delete ${prod.name}`}
                    title="Delete"
                    onClick={() => void handleDelete(prod.id)}
                  >
                    <Trash2 size={15} aria-hidden="true" />
                  </button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      <style>{`
        .production-grid {
          display: grid;
          gap: 1rem;
        }
        .production-card {
          display: flex;
          flex-direction: column;
          gap: 0.5rem;
          text-decoration: none;
          color: inherit;
          border: 1px solid #e0e0e0;
          border-radius: 8px;
          overflow: hidden;
          transition: transform 0.2s, box-shadow 0.2s;
        }
        .production-card:hover {
          transform: translateY(-2px);
          box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
        }
        .production-cover {
          width: 100%;
          height: 150px;
          overflow: hidden;
          background-color: #f9f9f9;
        }
        .production-cover-media {
          display: block;
          width: 100%;
          height: 100%;
          object-fit: cover;
        }
        .production-info {
          padding: 0.75rem;
          flex: 1;
          display: flex;
          flex-direction: column;
          gap: 0.5rem;
        }
        .production-info h3 {
          margin: 0;
          font-size: 1rem;
          font-weight: 500;
        }
        .production-info .description {
          margin: 0;
          font-size: 0.875rem;
          color: #666;
          display: -webkit-box;
          -webkit-line-clamp: 1;
          -webkit-box-orient: vertical;
          overflow: hidden;
        }
        .production-info .item-count {
          margin: 0;
          font-size: 0.875rem;
          color: #999;
        }
        .production-meta {
          padding: 0 0.75rem 0.75rem;
          border-top: 1px solid #f0f0f0;
        }
      `}</style>
      {confirmDialog}
    </AppShell>
  );
}
