import {
  createContext,
  useContext,
  useEffect,
  useRef,
  useState,
} from "react";
import { Link, useLocation } from "react-router-dom";
import { Maximize2, Minimize2, X } from "lucide-react";
import { ChatPanel } from "./ChatPanel";
import { Header } from "./Header";
import { PageSidebar } from "./PageSidebar";
import { WorkspaceTabs } from "./WorkspaceTabs";
import { useFilesWorkspaceContext } from "./files/FilesWorkspaceProvider";
import type { User } from "../types";

const CHAT_OPEN_KEY = "framepost.chatPanelOpen";

type AppShellProps = {
  children: React.ReactNode;
  user: User;
  onLogout: () => Promise<void>;
  pageTitle: string;
  backTo?: string;
  sidebar?: "global" | "page";
  pageId?: string;
  pageName?: string;
  pageProfileImageUrl?: string | null;
  pageNameLoading?: boolean;
  pageNameError?: string;
  chatPanel?: boolean;
};

const WorkspaceShellContext = createContext(false);

function getPageWorkspaceSection(pathname: string, pageId: string) {
  const segments = pathname
    .slice(`/pages/${pageId}`.length)
    .split("/")
    .filter(Boolean);
  const section = segments[0];

  if (!section) return undefined;
  if (section === "productions" && segments.length > 1) {
    return "Production details";
  }

  switch (section) {
    case "create":
      return segments.length > 1 ? "Create workflow" : "Create";
    case "edit":
      return "Edit page";
    case "files":
      return "Files";
    case "generations":
      return "Generations";
    case "library":
      return "Library";
    case "productions":
      return "Productions";
    default:
      return undefined;
  }
}

export function WorkspaceAppShell({
  children,
  user,
  onLogout,
  pageTitle,
  backTo,
  sidebar,
  pageId,
  pageName,
  pageProfileImageUrl,
  pageNameLoading,
  pageNameError,
  chatPanel,
}: AppShellProps) {
  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle={pageTitle}
      backTo={backTo ?? (pageId ? "/pages" : "/home")}
      sidebar={sidebar ?? (pageId ? "page" : "global")}
      pageId={pageId}
      pageName={pageName}
      pageProfileImageUrl={pageProfileImageUrl}
      pageNameLoading={pageNameLoading}
      pageNameError={pageNameError}
      chatPanel={chatPanel}
    >
      <WorkspaceShellContext.Provider value>
        {children}
      </WorkspaceShellContext.Provider>
    </AppShell>
  );
}

export function AppShell(props: AppShellProps) {
  const isNested = useContext(WorkspaceShellContext);
  return isNested ? <>{props.children}</> : <RenderedAppShell {...props} />;
}

function RenderedAppShell({
  children,
  user,
  onLogout,
  backTo = "/home",
  sidebar = "global",
  pageId,
  pageName,
  pageProfileImageUrl,
  pageNameLoading,
  pageNameError,
  chatPanel = true,
}: AppShellProps) {
  const { filesExplorer } = useFilesWorkspaceContext();
  const firstVisit = useRef(
    window.localStorage.getItem(CHAT_OPEN_KEY) === null,
  );
  const [chatOpen, setChatOpen] = useState(() => {
    const stored = window.localStorage.getItem(CHAT_OPEN_KEY);
    // First visit: keep the content area roomy on narrower screens.
    if (stored !== null) return stored !== "false";
    // Page workspaces already have a sidebar, so start with the chat closed.
    return !pageId && window.innerWidth >= 1280;
  });
  const [chatExpanded, setChatExpanded] = useState(false);
  const [chatAttention, setChatAttention] = useState(false);

  useEffect(() => {
    window.localStorage.setItem(CHAT_OPEN_KEY, String(chatOpen));
  }, [chatOpen]);

  const { pathname } = useLocation();
  const pageWorkspaceSection =
    sidebar === "page" && pageId
      ? getPageWorkspaceSection(pathname, pageId)
      : undefined;
  useEffect(() => {
    window.scrollTo(0, 0);
  }, [pathname]);

  const toggleChat = () => {
    firstVisit.current = false;
    setChatOpen((current) => {
      const next = !current;
      if (!next) setChatExpanded(false);
      return next;
    });
  };

  const showChat = chatPanel && chatOpen;

  return (
    <div className="shell app-shell">
      <Header
        username={user.username}
        email={user.email}
        profileImageUrl={user.profileImageUrl}
        chatPanel={chatPanel}
        chatOpen={showChat}
        chatAttention={chatAttention}
        onToggleChat={toggleChat}
        onLogout={onLogout}
      />
      <div
        className={`app-body${showChat ? " has-chat" : ""}${sidebar === "page" ? "" : " no-sidebar"}`}
      >
        {sidebar === "page" ? (
          <PageSidebar
            pageId={pageId}
            pageName={pageName}
            pageProfileImageUrl={pageProfileImageUrl}
            pageNameLoading={pageNameLoading}
            filesExplorer={filesExplorer}
          />
        ) : null}
        <main className="app-main">
          <div className="app-main-surface">
            {sidebar === "page" && pageName && (
              <nav className="page-breadcrumb" aria-label="Breadcrumb">
                <Link to="/pages">Pages</Link>
                {pageId && pathname !== `/pages/${pageId}` ? (
                  <Link
                    className="page-breadcrumb-item"
                    to={`/pages/${pageId}`}
                  >
                    <span aria-hidden="true">&gt;&nbsp;</span>
                    {pageName}
                  </Link>
                ) : (
                  <span className="page-breadcrumb-item" aria-current="page">
                    <span aria-hidden="true">&gt;&nbsp;</span>
                    {pageName}
                  </span>
                )}
                {pageWorkspaceSection && (
                  <span
                    className="page-breadcrumb-item"
                    aria-current="page"
                  >
                    <span aria-hidden="true">&gt;&nbsp;</span>
                    {pageWorkspaceSection}
                  </span>
                )}
              </nav>
            )}
            <WorkspaceTabs />
            {pageNameError && sidebar === "page" && (
              <p className="page-workspace-error error" role="alert">
                Unable to load page name: {pageNameError}
              </p>
            )}
            {children}
          </div>
        </main>
        {chatPanel && (
          <>
            {showChat && (
              <button
                type="button"
                className={`app-chat-backdrop${chatExpanded ? " app-chat-backdrop-expanded" : ""}`}
                aria-label="Close chat"
                onClick={toggleChat}
              />
            )}
            <aside
              className={`app-chat${chatExpanded ? " app-chat-expanded" : ""}`}
              hidden={!chatOpen}
            >
              <div className="app-chat-header">
                <span>Chat</span>
                <div className="app-chat-header-actions">
                  <button
                    type="button"
                    className="app-chat-expand-button"
                    aria-label={chatExpanded ? "Collapse chat" : "Expand chat"}
                    aria-pressed={chatExpanded}
                    onClick={() => setChatExpanded((current) => !current)}
                  >
                    {chatExpanded ? (
                      <Minimize2 size={18} strokeWidth={1.8} aria-hidden="true" />
                    ) : (
                      <Maximize2 size={18} strokeWidth={1.8} aria-hidden="true" />
                    )}
                  </button>
                  <button
                    type="button"
                    className="app-chat-close-button"
                    aria-label="Close chat"
                    onClick={toggleChat}
                  >
                    <X size={18} strokeWidth={1.8} aria-hidden="true" />
                  </button>
                </div>
              </div>
              <ChatPanel
                pageId={pageId}
                onAttentionChange={setChatAttention}
                onNoHistory={() => {
                  // First visit with no chats: start collapsed.
                  if (firstVisit.current) {
                    setChatOpen(false);
                  }
                }}
              />
            </aside>
          </>
        )}
      </div>
    </div>
  );
}
