import type { ReactNode } from "react";
import { Link, NavLink } from "react-router-dom";
import {
  Archive,
  ArrowLeft,
  Compass,
  Library,
  LayoutDashboard,
  Shapes,
  Sparkles,
} from "lucide-react";
import { SidebarFilesLink } from "./SidebarFilesLink";
import { useFilesWorkspaceContext } from "./files/FilesWorkspaceProvider";

type PageSidebarProps = {
  pageId?: string;
  pageName?: string;
  pageProfileImageUrl?: string | null;
  pageNameLoading?: boolean;
  filesExplorer?: ReactNode;
};

const navigation = [
  { label: "Direction", suffix: "direction", icon: Compass },
  { label: "Assets", suffix: "assets", icon: Shapes },
  { label: "Create", suffix: "create", icon: Sparkles },
  { label: "Library", suffix: "library", icon: Library },
  { label: "Productions", suffix: "productions", icon: Archive },
];

export function PageSidebar({
  pageId,
  pageName,
  pageProfileImageUrl,
  pageNameLoading,
  filesExplorer,
}: PageSidebarProps) {
  const { pageTabs } = useFilesWorkspaceContext();
  const pagePath = pageId ? `/pages/${pageId}` : "/pages";
  const displayName =
    pageName ?? (pageNameLoading ? "Loading page..." : "Page unavailable");
  const overviewTab = pageTabs.find(
    (tab) => tab.label === "Overview" && tab.pageId === pageId,
  );

  return (
    <aside className="app-sidebar">
      <Link to="/pages" className="sidebar-back" aria-label="Back to Pages">
        <ArrowLeft
          className="sidebar-back-icon"
          size={18}
          strokeWidth={1.8}
          aria-hidden="true"
        />
        <span className="sidebar-link-label">All pages</span>
      </Link>
      <section className="page-workspace-group" aria-label="Page workspace">
        <div className="page-workspace-card">
          <span className="page-workspace-label">Page workspace</span>
          <Link
            to={pagePath}
            className="page-workspace-identity"
            aria-label={`Open ${displayName} overview`}
          >
            {pageProfileImageUrl ? (
              <img
                className="page-workspace-avatar"
                src={pageProfileImageUrl}
                alt=""
              />
            ) : (
              <span className="page-workspace-avatar" aria-hidden="true">
                {pageName?.trim().charAt(0).toUpperCase() || "P"}
              </span>
            )}
            <span
              className="page-workspace-name"
              role={pageNameLoading ? "status" : undefined}
              title={pageName}
            >
              {displayName}
            </span>
          </Link>
        </div>
        <nav
          className="sidebar-nav page-workspace-nav"
          aria-label="Page navigation"
        >
          <NavLink
            to={overviewTab?.to ?? pagePath}
            end
            aria-label="Overview"
            className={({ isActive }) =>
              isActive ? "sidebar-link active" : "sidebar-link"
            }
          >
            <LayoutDashboard
              className="sidebar-link-icon"
              size={18}
              strokeWidth={1.8}
              aria-hidden="true"
            />
            <span className="sidebar-link-label">Overview</span>
          </NavLink>
          <SidebarFilesLink to={`${pagePath}/files`} explorer={filesExplorer} />
          {navigation.map((item) => {
            const pageTab = pageTabs.find(
              (tab) => tab.label === item.label && tab.pageId === pageId,
            );
            return (
              <NavLink
                key={item.suffix}
                to={pageTab?.to ?? `${pagePath}/${item.suffix}`}
                aria-label={item.label}
                className={({ isActive }) =>
                  isActive ? "sidebar-link active" : "sidebar-link"
                }
              >
                <item.icon
                  className="sidebar-link-icon"
                  size={18}
                  strokeWidth={1.8}
                  aria-hidden="true"
                />
                <span className="sidebar-link-label">{item.label}</span>
              </NavLink>
            );
          })}
        </nav>
      </section>
    </aside>
  );
}
