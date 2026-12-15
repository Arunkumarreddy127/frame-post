import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { API_BASE_URL } from "../api";
import { AppShell } from "../components/AppShell";
import { formatDateTime } from "../format";
import type { Page, ShellRouteProps } from "../types";

export function PageDetailPage({ user, onLogout }: ShellRouteProps) {
  const { pageId } = useParams();
  const [page, setPage] = useState<Page | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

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
          <div className="page-detail-identity">
            {page.profileImageUrl ? (
              <img
                className="page-detail-avatar"
                src={page.profileImageUrl}
                alt=""
              />
            ) : (
              <span className="page-detail-avatar" aria-hidden="true">
                {page.name.trim().charAt(0).toUpperCase() || "P"}
              </span>
            )}
            <div>
              <p className="eyebrow">Page workspace</p>
              <h2 className="app-page-title">{page.name}</h2>
            </div>
          </div>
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
        {page.bio && page.bio.trim() !== page.description?.trim() && (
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
        <Link
          to={`/pages/${pageId}/files`}
          className="secondary-button small-button"
        >
          Open files
        </Link>
      </section>
    </AppShell>
  );
}
