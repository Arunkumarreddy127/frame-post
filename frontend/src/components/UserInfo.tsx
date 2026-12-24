import { useEffect, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  ChevronDown,
  CircleHelp,
  CreditCard,
  LogOut,
  ReceiptText,
  UserRound,
} from "lucide-react";
import { getCreditBalance } from "../billingApi";
import {
  ONBOARDING_DISMISS_KEY,
  ONBOARDING_RESET_EVENT,
} from "./Homepage";
import type { CreditBalance } from "../types";

type UserInfoProps = {
  username: string;
  email?: string | null;
  profileImageUrl?: string | null;
  onLogout: () => Promise<void>;
};

export function UserAvatar({
  username,
  profileImageUrl,
  className = "user-avatar",
}: {
  username: string;
  profileImageUrl?: string | null;
  className?: string;
}) {
  return profileImageUrl ? (
    <img className={className} src={profileImageUrl} alt="" />
  ) : (
    <span className={className} aria-hidden="true">
      {username.charAt(0).toUpperCase()}
    </span>
  );
}

export function UserInfo({
  username,
  email,
  profileImageUrl,
  onLogout,
}: UserInfoProps) {
  const [open, setOpen] = useState(false);
  const [balance, setBalance] = useState<CreditBalance | null>(null);
  const [balanceLoading, setBalanceLoading] = useState(false);
  const [balanceError, setBalanceError] = useState("");
  const containerRef = useRef<HTMLDivElement>(null);
  const navigate = useNavigate();

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    setBalanceLoading(true);
    setBalanceError("");
    getCreditBalance()
      .then((result) => {
        if (!cancelled) setBalance(result);
      })
      .catch((caught: Error) => {
        if (!cancelled) setBalanceError(caught.message);
      })
      .finally(() => {
        if (!cancelled) setBalanceLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [open]);

  useEffect(() => {
    if (!open) return;
    function onPointerDown(event: MouseEvent) {
      if (!containerRef.current?.contains(event.target as Node)) {
        setOpen(false);
      }
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") setOpen(false);
    }
    document.addEventListener("mousedown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("mousedown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  return (
    <div className="user-info" ref={containerRef}>
      <button
        type="button"
        className="user-menu-trigger"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((current) => !current)}
      >
        <UserAvatar username={username} profileImageUrl={profileImageUrl} />
        <strong>{username}</strong>
        <ChevronDown
          size={16}
          strokeWidth={1.8}
          className={`user-menu-chevron${open ? " open" : ""}`}
          aria-hidden="true"
        />
      </button>
      {open && (
        <div className="user-menu" role="menu">
          <div className="user-menu-header">
            <strong>{username}</strong>
            {email && <span>{email}</span>}
            <span aria-live="polite">
              Credit balance:{" "}
              {balanceLoading
                ? "Loading…"
                : balanceError
                  ? `Unavailable: ${balanceError}`
                  : balance
                    ? `${balance.credits} credits`
                    : "Unavailable"}
            </span>
          </div>
          <Link
            className="user-menu-item"
            role="menuitem"
            to="/profile"
            onClick={() => setOpen(false)}
          >
            <UserRound size={16} aria-hidden="true" />
            Profile
          </Link>
          <Link
            className="user-menu-item"
            role="menuitem"
            to="/billing/tasks"
            onClick={() => setOpen(false)}
          >
            <ReceiptText size={16} aria-hidden="true" />
            Task &amp; Billing
          </Link>
          <Link
            className="user-menu-item"
            role="menuitem"
            to="/pricing"
            onClick={() => setOpen(false)}
          >
            <CreditCard size={16} aria-hidden="true" />
            Pricing
          </Link>
          <button
            className="user-menu-item"
            role="menuitem"
            type="button"
            title="Show the getting started checklist again"
            onClick={() => {
              setOpen(false);
              window.localStorage.removeItem(ONBOARDING_DISMISS_KEY);
              window.dispatchEvent(new Event(ONBOARDING_RESET_EVENT));
              navigate("/home");
            }}
          >
            <CircleHelp size={16} aria-hidden="true" />
            Getting started
          </button>
          <button
            className="user-menu-item"
            role="menuitem"
            type="button"
            onClick={() => {
              setOpen(false);
              void onLogout();
            }}
          >
            <LogOut size={16} aria-hidden="true" />
            Log out
          </button>
        </div>
      )}
    </div>
  );
}
