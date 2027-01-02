import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { API_BASE_URL } from "../api";
import { AppShell } from "../components/AppShell";
import { formatDateTime } from "../format";
import { listGenerations } from "../generationApi";
import { listProductions } from "../productionApi";
import type { Generation, Page, ShellRouteProps } from "../types";

export function PageDetailPage({ user, onLogout }: ShellRouteProps) {
  const { pageId } = useParams();
  const [page, setPage] = useState<Page | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [recent, setRecent] = useState<Generation[]>([]);
  const [productionCount, setProductionCount] = useState<number | null>(null);

  useEffect(() => {
    if (!pageId) return;
    let active = true;
    listGenerations({ pageId }, { limit: 6 })
      .then((result) => active && setRecent(result.items))
      .catch(() => undefined);
    listProductions(pageId)
      .then((items) => active && setProductionCount(items.length))
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [pageId]);

  useEffect(() => {
    async function loadPage() {
      if (!pageId) return;
      try {
        const response = await fetch(`${API_BASE_URL}/api/pages/${pageId}`, {
          credentials: "include",
        });
        if (!response.ok) {
          throw new Error("Page not found");
        }
        setPage(await response.json());
      } catch (requestError) {
        setError(
          requestError instanceof Error
            ? requestError.message
            : "Unable to load page",
        );
      } finally {
        setLoading(false);
      }
    }

    void loadPage();
  }, [pageId]);

  if (loading) {
    return (
      <AppShell
        user={user}
        onLogout={onLogout}
        pageTitle="Loading..."
        sidebar="page"
        pageId={pageId}
        backTo="/pages"
      >
        <p className="status">Loading page...</p>
      </AppShell>
    );
  }

  if (error || !page) {
    return (
      <AppShell
        user={user}
        onLogout={onLogout}
        pageTitle="Page not found"
        sidebar="page"
        pageId={pageId}
        backTo="/pages"
      >
        <div className="panel error-panel">
          <p className="error">{error || "Page not found."}</p>
          <Link to="/pages" className="primary-button">
            Back to pages
          </Link>
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle={page.name}
      sidebar="page"
      pageId={pageId}
      backTo="/pages"
    >
      <section className="panel page-detail-panel">
        <div className="page-detail-header">
          <h2 className="app-page-title">Overview</h2>
          <Link
            to={`/pages/${page.id}/edit`}
            className="secondary-button small-button"
          >
            Edit page
          </Link>
        </div>
        <p className="page-detail-copy app-page-description">
          {page.description}
        </p>
        {page.bio &&
          !page.description?.trim().includes(page.bio.trim()) &&
          !page.bio.trim().includes(page.description?.trim() ?? "\0") && (
          <div className="detail-block">
            <h3>Bio</h3>
            <p>{page.bio}</p>
          </div>
        )}
        <div className="meta-grid">
          <div>
            <span className="meta-label">Created</span>
            <strong>{formatDateTime(page.createdAt)}</strong>
          </div>
          <div>
            <span className="meta-label">Updated</span>
            <strong>{formatDateTime(page.updatedAt)}</strong>
          </div>
        </div>
      </section>
      <section className="panel page-instructions-panel">
        <h3>Instruction files</h3>
        <p>
          Create and manage instruction files for conversations in this page.
          They can be selected per chat and edited by the assistant.
        </p>
      </section>
      <section className="panel page-recent">
        <h3>Recent generations</h3>
        {recent.length === 0 ? (
          <p className="status">No generations yet.</p>
        ) : (
          <ul className="page-recent-grid">
            {recent.map((generation) => {
              const output = generation.outputs[0];
              return (
                <li key={generation.id}>
                  <Link to={`/pages/${pageId}/library`} className="page-recent-tile">
                    {output?.mediaType === "video" ? (
                      <video src={output.url} preload="metadata" muted playsInline />
                    ) : output ? (
                      <img src={output.url} alt="" loading="lazy" />
                    ) : (
                      <span>{generation.status.toLowerCase()}</span>
                    )}
                  </Link>
                </li>
              );
            })}
          </ul>
        )}
        {productionCount !== null && (
          <p className="page-recent-count">
            <Link to={`/pages/${pageId}/productions`}>
              {productionCount} production{productionCount === 1 ? "" : "s"}
            </Link>
          </p>
        )}
      </section>
      <section className="panel page-quick-actions">
        <h3>Quick actions</h3>
        <div className="page-quick-actions-row">
          <Link to={`/pages/${pageId}/create`} className="primary-button small-button">
            Create
          </Link>
          <Link to={`/pages/${pageId}/direction`} className="secondary-button small-button">
            Direction
          </Link>
          <Link to={`/pages/${pageId}/library`} className="secondary-button small-button">
            Open Library
          </Link>
          <Link to={`/pages/${pageId}/productions`} className="secondary-button small-button">
            Productions
          </Link>
        </div>
      </section>
    </AppShell>
  );
}
