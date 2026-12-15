import React from "react";

export type PageHeaderProps = {
  eyebrow?: string;
  title: string;
  description?: string;
  primaryAction?: {
    label: string;
    onClick: () => void;
    icon?: React.ReactNode;
    disabled?: boolean;
  };
  layout?: "default" | "compact";
};

export function PageHeader({
  eyebrow,
  title,
  description,
  primaryAction,
  layout = "default",
}: PageHeaderProps) {
  return (
    <header className={`page-header page-header-${layout}`}>
      <div className="page-header-content">
        {eyebrow && <p className="page-header-eyebrow">{eyebrow}</p>}
        <h1 className="page-header-title">{title}</h1>
        {description && (
          <p className="page-header-description">{description}</p>
        )}
      </div>
      {primaryAction && (
        <button
          type="button"
          className="primary-action-button"
          onClick={primaryAction.onClick}
          disabled={primaryAction.disabled}
        >
          {primaryAction.icon && (
            <span
              className="primary-action-button-icon"
              aria-hidden="true"
            >
              {primaryAction.icon}
            </span>
          )}
          <span>{primaryAction.label}</span>
        </button>
      )}
    </header>
  );
}
