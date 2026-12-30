import { useEffect, useState } from "react";
import { ArrowDown, ArrowUp, RotateCcw, Save } from "lucide-react";
import { request, errorMessage } from "./api";
import "./HomepageSettingsPage.css";

type SectionKey =
  | "greeting"
  | "checklist"
  | "quickPrompt"
  | "createTypes"
  | "continue"
  | "recentCreations"
  | "shortcuts";

type HomepageSection = {
  key: SectionKey;
  enabled: boolean;
  title: string;
};

type HomepageSettings = {
  sections: HomepageSection[];
  updatedBy: string | null;
  updatedAt: string | null;
};

const DEFAULT_SECTIONS: HomepageSection[] = [
  { key: "greeting", enabled: true, title: "Hello, {username}" },
  { key: "checklist", enabled: true, title: "Getting started" },
  { key: "quickPrompt", enabled: true, title: "" },
  { key: "createTypes", enabled: true, title: "Create" },
  { key: "continue", enabled: true, title: "Continue" },
  { key: "recentCreations", enabled: true, title: "Recent creations" },
  { key: "shortcuts", enabled: true, title: "Shortcuts" },
];

const LABELS: Record<SectionKey, string> = {
  greeting: "Greeting",
  checklist: "Getting started checklist",
  quickPrompt: "Quick prompt",
  createTypes: "Create types",
  continue: "Continue",
  recentCreations: "Recent creations",
  shortcuts: "Shortcuts",
};

export function HomepageSettingsPage() {
  const [sections, setSections] = useState<HomepageSection[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    let active = true;
    request<HomepageSettings>("/api/admin/homepage")
      .then((settings) => {
        if (active) setSections(settings.sections);
      })
      .catch((caught: unknown) => {
        if (active) setError(errorMessage(caught, "Unable to load homepage settings"));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  function updateSection(index: number, patch: Partial<HomepageSection>) {
    setSections((current) =>
      current.map((section, sectionIndex) =>
        sectionIndex === index ? { ...section, ...patch } : section,
      ),
    );
    setMessage("");
  }

  function moveSection(index: number, direction: -1 | 1) {
    const target = index + direction;
    if (target < 0 || target >= sections.length) return;
    setSections((current) => {
      const next = [...current];
      [next[index], next[target]] = [next[target], next[index]];
      return next;
    });
    setMessage("");
  }

  async function persist(nextSections: HomepageSection[], successMessage: string) {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const settings = await request<HomepageSettings>("/api/admin/homepage", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ sections: nextSections }),
      });
      setSections(settings.sections);
      setMessage(successMessage);
    } catch (caught) {
      setError(errorMessage(caught, "Unable to save homepage settings"));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="homepage-settings-page">
      <header className="homepage-settings-header">
        <p className="eyebrow">FRAMEPOST ADMIN</p>
        <h1 className="app-page-title">Homepage</h1>
        <p className="app-page-description">
          Control the sections and order shown on every creator's homepage.
        </p>
      </header>

      {error && <p className="error" role="alert">{error}</p>}
      {message && <p className="homepage-settings-message" role="status">{message}</p>}

      {loading ? (
        <p className="muted">Loading homepage settings...</p>
      ) : (
        <>
          <div className="homepage-settings-list">
            {sections.map((section, index) => (
              <article className="homepage-settings-row" key={section.key}>
                <div className="homepage-settings-order">
                  <button
                    className="secondary"
                    type="button"
                    aria-label={`Move ${LABELS[section.key]} up`}
                    disabled={index === 0 || busy}
                    onClick={() => moveSection(index, -1)}
                  >
                    <ArrowUp size={15} aria-hidden="true" />
                  </button>
                  <button
                    className="secondary"
                    type="button"
                    aria-label={`Move ${LABELS[section.key]} down`}
                    disabled={index === sections.length - 1 || busy}
                    onClick={() => moveSection(index, 1)}
                  >
                    <ArrowDown size={15} aria-hidden="true" />
                  </button>
                </div>
                <label className="homepage-settings-toggle">
                  <input
                    type="checkbox"
                    role="switch"
                    checked={section.enabled}
                    disabled={busy}
                    onChange={(event) =>
                      updateSection(index, { enabled: event.target.checked })
                    }
                  />
                  <span className="homepage-settings-switch" aria-hidden="true" />
                  <span>{LABELS[section.key]}</span>
                </label>
                <label className="homepage-settings-title">
                  <span>Title</span>
                  <input
                    value={section.title}
                    maxLength={80}
                    disabled={busy}
                    placeholder="No title"
                    onChange={(event) =>
                      updateSection(index, { title: event.target.value })
                    }
                  />
                </label>
              </article>
            ))}
          </div>
          <div className="homepage-settings-actions">
            <button
              className="primary"
              type="button"
              disabled={busy}
              onClick={() => void persist(sections, "Homepage settings saved.")}
            >
              <Save size={15} aria-hidden="true" />
              {busy ? "Saving..." : "Save"}
            </button>
            <button
              className="secondary"
              type="button"
              disabled={busy}
              onClick={() =>
                void persist(
                  DEFAULT_SECTIONS,
                  "Homepage settings reset to defaults.",
                )
              }
            >
              <RotateCcw size={15} aria-hidden="true" />
              Reset to defaults
            </button>
          </div>
        </>
      )}
    </section>
  );
}
