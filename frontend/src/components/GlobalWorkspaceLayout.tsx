import { Navigate, Route } from "react-router-dom";
import { WorkspaceAppShell } from "./AppShell";
import { WorkspaceRouteCache } from "./WorkspaceRouteCache";
import { CreatePage } from "../pages/CreatePage";
import { FilesPage } from "../pages/FilesPage";
import { GenerationsPage } from "../pages/GenerationsPage";
import { GenerationComposerPage } from "../pages/GenerationComposerPage";
import { HomePage } from "../pages/HomePage";
import { PageEditorPage } from "../pages/PageEditorPage";
import { PageListPage } from "../pages/PageListPage";
import { LibraryPage } from "../pages/LibraryPage";
import { BillingTasksPage } from "../pages/BillingTasksPage";
import { PricingPage } from "../pages/PricingPage";
import { ProfilePage } from "../pages/ProfilePage";
import { ProductionsPage } from "../pages/ProductionsPage";
import { ProductionDetailPage } from "../pages/ProductionDetailPage";
import type { ShellRouteProps } from "../types";

export function GlobalWorkspaceLayout({ user, onLogout }: ShellRouteProps) {
  return (
    <WorkspaceAppShell
      user={user}
      onLogout={onLogout}
      pageTitle="Workspace"
      sidebar="global"
      backTo="/home"
    >
      <WorkspaceRouteCache>
        <Route
          path="/home"
          element={<HomePage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/pages"
          element={<PageListPage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/pages/new"
          element={
            <PageEditorPage mode="new" user={user} onLogout={onLogout} />
          }
        />
        <Route
          path="/generations"
          element={<GenerationsPage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/productions"
          element={<ProductionsPage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/productions/:productionId"
          element={<ProductionDetailPage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/profile"
          element={<ProfilePage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/billing/tasks"
          element={<BillingTasksPage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/pricing"
          element={<PricingPage user={user} onLogout={onLogout} />}
        />
        <Route path="/chat" element={<Navigate to="/home" replace />} />
        <Route
          path="/files"
          element={<FilesPage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/create"
          element={<CreatePage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/create/:typeId"
          element={<GenerationComposerPage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/library"
          element={<LibraryPage user={user} onLogout={onLogout} />}
        />
        <Route
          path="/"
          element={<Navigate to="/home" replace />}
        />
        <Route
          path="*"
          element={<Navigate to="/home" replace />}
        />
      </WorkspaceRouteCache>
    </WorkspaceAppShell>
  );
}

