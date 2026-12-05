import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { AppShell } from "../components/AppShell";
import {
  listProductions,
  createProduction,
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
  const [showNewForm, setShowNewForm] = useState(false);
  const [newName, setNewName] = useState("");
  const [newDescription, setNewDescription] = useState("");
  const [creating, setCreating] = useState(false);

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

  async function handleDelete(id: string) {
    if (!confirm("Delete this production? Its items will stay in the library.")) {
      return;
    }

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
      <header className="app-page-header">
        <div>
          <p className="eyebrow">Productions</p>
          <h1 className="app-page-title">All productions</h1>
          <p className="app-page-description">
            Organize your generated content into named collections.
          </p>
        </div>
      </header>

      {error && <div className="panel error-panel"><p className="error">{error}</p></div>}

      {!showNewForm ? (
        <div style={{ marginBottom: "1.5rem" }}>
          <button
            onClick={() => setShowNewForm(true)}
            className="primary-button"
          >
            + New Production
          </button>
        </div>
      ) : (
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
        <div className="panel">
          <p className="status">No productions yet.</p>
        </div>
      ) : (
        <div className="production-grid">
          {productions.map((prod) => (
            <Link
              key={prod.id}
              to={`${activePageId ? `/pages/${activePageId}` : ""}/productions/${prod.id}`}
              className="production-card"
            >
              <div className="production-cover">
                {prod.coverGenerationId ? (
                  <img
                    src={`data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='200' height='120'%3E%3Crect fill='%23ccc' width='200' height='120'/%3E%3C/svg%3E`}
                    alt="Cover"
                    style={{
                      width: "100%",
                      height: "100%",
                      objectFit: "cover",
                      backgroundColor: "#f0f0f0",
                    }}
                  />
                ) : (
                  <div
                    style={{
                      width: "100%",
                      height: "100%",
                      backgroundColor: "#f0f0f0",
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "center",
                      color: "#999",
                    }}
                  >
                    No items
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
          ))}
        </div>
      )}

      <style>{`
        .production-grid {
          display: grid;
          grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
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
    </AppShell>
  );
}
