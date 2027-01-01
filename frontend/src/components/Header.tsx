import { useEffect, useState } from "react";
import { Link, NavLink, useLocation } from "react-router-dom";
import {
  MessageSquare,
  Home,
  Sparkles,
  Library,
  Layers,
  Archive,
  Files,
  ChevronDown,
  Menu,
  X,
} from "lucide-react";
import { UserInfo } from "./UserInfo";

const navigation = [
  { label: "Home", to: "/home", icon: Home, hint: "Your starting point" },
  { label: "Create", to: "/create", icon: Sparkles, hint: "Generate images and videos" },
  { label: "Library", to: "/library", icon: Library, hint: "Browse your generated and uploaded media" },
  { label: "Productions", to: "/productions", icon: Archive, hint: "Collect finished results into named sets" },
  { label: "Pages", to: "/pages", icon: Layers, hint: "Workspaces for a project or character" },
  {
    label: "Instruction files",
    to: "/files",
    icon: Files,
    hint: "Reusable instructions the chat can follow",
  },
];

type HeaderProps = {
  username: string;
  email?: string | null;
  profileImageUrl?: string | null;
  chatPanel: boolean;
  chatOpen: boolean;
  chatAttention?: boolean;
  onToggleChat: () => void;
  onLogout: () => Promise<void>;
};

export function Header({
  username,
  email,
  profileImageUrl,
  chatPanel,
  chatOpen,
  chatAttention,
  onToggleChat,
  onLogout,
}: HeaderProps) {
  const [menuOpen, setMenuOpen] = useState(false);
  const { pathname } = useLocation();

  useEffect(() => {
    setMenuOpen(false);
  }, [pathname]);

  return (
    <header className="app-header">
      <div className="app-header-inner">
        <button
          type="button"
          className="mobile-nav-toggle"
          aria-expanded={menuOpen}
          aria-controls="mobile-nav-menu"
          aria-label={menuOpen ? "Close navigation" : "Open navigation"}
          onClick={() => setMenuOpen((open) => !open)}
        >
          {menuOpen ? (
            <X size={20} strokeWidth={1.8} aria-hidden="true" />
          ) : (
            <Menu size={20} strokeWidth={1.8} aria-hidden="true" />
          )}
        </button>
        <LinkBrand />
        <div className="app-header-main">
          <nav className="header-nav" aria-label="Main navigation">
            {navigation.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to !== "/pages"}
                className={({ isActive }) =>
                  isActive ? "header-nav-link active" : "header-nav-link"
                }
                title={item.hint}
              >
                <item.icon size={18} strokeWidth={1.8} aria-hidden="true" />
                <span className="header-nav-label" data-label={item.label}>{item.label}</span>
              </NavLink>
            ))}
          </nav>
          <div className="app-header-right">
            {chatPanel && (
              <button
                type="button"
                className={`chat-toggle${chatOpen ? " active" : ""}`}
                aria-pressed={chatOpen}
                aria-label={chatOpen ? "Hide chat" : "Show chat"}
                title={chatOpen ? "Hide chat" : "Show chat"}
                onClick={onToggleChat}
              >
                <MessageSquare size={18} strokeWidth={1.8} aria-hidden="true" />
                <span>{chatOpen ? "Hide" : "Show"} Chat</span>
                {chatAttention && (
                  <span
                    className="attention-dot"
                    role="status"
                    aria-label="An agent task needs you"
                  />
                )}
              </button>
            )}
            <UserInfo
              username={username}
              email={email}
              profileImageUrl={profileImageUrl}
              onLogout={onLogout}
            />
          </div>
        </div>
      </div>
      <nav
        id="mobile-nav-menu"
        className="mobile-nav-menu"
        aria-label="Main navigation"
        hidden={!menuOpen}
      >
        {navigation.map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            end={item.to !== "/pages"}
            className={({ isActive }) => (isActive ? "active" : undefined)}
          >
            <item.icon size={18} strokeWidth={1.8} aria-hidden="true" />
            <span>{item.label}</span>
          </NavLink>
        ))}
      </nav>
    </header>
  );
}

function LinkBrand() {
  return (
    <Link className="brand-mark" to="/home" aria-label="Framepost home">
      FRAMEPOST
    </Link>
  );
}
