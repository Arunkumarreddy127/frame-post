import type { ReactNode } from "react";
import { NavLink } from "react-router-dom";
import { CreditCard, ReceiptText, UserRound } from "lucide-react";

const ITEMS = [
  { to: "/profile", label: "Profile", icon: UserRound },
  { to: "/billing/tasks", label: "Task & Billing", icon: ReceiptText },
  { to: "/pricing", label: "Pricing", icon: CreditCard },
];

export function AccountLayout({ children }: { children: ReactNode }) {
  return (
    <div className="account-layout">
      <nav className="account-nav" aria-label="Account">
        {ITEMS.map(({ to, label, icon: Icon }) => (
          <NavLink
            key={to}
            to={to}
            className={({ isActive }) =>
              `account-nav-item${isActive ? " active" : ""}`
            }
          >
            <Icon size={16} aria-hidden="true" />
            {label}
          </NavLink>
        ))}
      </nav>
      <div className="account-content">{children}</div>
    </div>
  );
}
