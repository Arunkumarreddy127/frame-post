import { Link, NavLink } from "react-router-dom";
import {
  MessageSquare,
  Home,
  Sparkles,
  Library,
  Layers,
  Archive,
  Files,
  ChevronDown,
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
  onToggleChat: () => void;
  onLogout: () => Promise<void>;
};

export function Header({
  username,
  email,
  profileImageUrl,
  chatPanel,
  chatOpen,
  onToggleChat,
  onLogout,
}: HeaderProps) {
  return (
    <header className="app-header">
      <div className="app-header-inner">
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
