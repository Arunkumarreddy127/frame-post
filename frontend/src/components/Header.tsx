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
  { label: "Home", to: "/home", icon: Home },
  { label: "Create", to: "/create", icon: Sparkles },
  { label: "Library", to: "/library", icon: Library },
  { label: "Productions", to: "/productions", icon: Archive },
  { label: "Pages", to: "/pages", icon: Layers },
  { label: "Files", to: "/files", icon: Files },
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
                end
                className={({ isActive }) =>
                  isActive ? "header-nav-link active" : "header-nav-link"
                }
                title={item.label}
              >
                <item.icon size={18} strokeWidth={1.8} aria-hidden="true" />
                <span>{item.label}</span>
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
