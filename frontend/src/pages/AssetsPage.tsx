import { useParams } from "react-router-dom";
import { AppShell } from "../components/AppShell";
import { CastPanel } from "../components/creative/CastPanel";
import { LinkedAssets } from "../components/creative/LinkedAssets";
import type { ShellRouteProps } from "../types";

export function AssetsPage({
  user,
  onLogout,
  pageId: routePageId,
}: ShellRouteProps & { pageId?: string }) {
  const params = useParams<{ pageId?: string }>();
  const pageId = routePageId ?? params.pageId ?? "";

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle="Assets"
      sidebar="page"
      pageId={pageId}
      backTo={`/pages/${pageId}`}
    >
      <section className="panel creative-panel">
        <div className="creative-header">
          <div>
            <p className="eyebrow">Asset library</p>
            <h2 className="app-page-title">Assets</h2>
            <p className="app-page-description">
              Characters, locations, props and styles this page reuses.
            </p>
          </div>
        </div>
        <CastPanel pageId={pageId} />
      </section>
      <LinkedAssets key={pageId} pageId={pageId} />
    </AppShell>
  );
}
