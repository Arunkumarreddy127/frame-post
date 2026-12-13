import { Link, NavLink } from "react-router-dom";
import { MessageSquare } from "lucide-react";
import { UserInfo } from "./UserInfo";

const navigation = [
  { label: "Home", to: "/home" },
  { label: "Files", to: "/files" },
  { label: "Create", to: "/create" },
  { label: "Library", to: "/library" },
  { label: "Pages", to: "/pages" },
  { label: "Productions", to: "/productions" },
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
              >
                {item.label}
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
                <MessageSquare size={17} strokeWidth={2} aria-hidden="true" />
                <span>Chat</span>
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
