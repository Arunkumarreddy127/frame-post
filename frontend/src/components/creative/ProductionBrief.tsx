import { FormEvent, useEffect, useState } from "react";
import { errorMessage, getDirection, type CardField, type DirectionCard } from "../../creativeApi";
import { saveProductionBrief } from "../../productionApi";
import type { Production, ProductionStatus } from "../../types";
import "../../styles-creative.css";

const STATUSES: { value: ProductionStatus; label: string }[] = [
  { value: "DRAFT", label: "Draft" },
  { value: "IN_PROGRESS", label: "In progress" },
  { value: "DONE", label: "Done" },
];

const OVERRIDES: { name: CardField; label: string }[] = [
  { name: "audience", label: "Audience" },
  { name: "look", label: "Look" },
  { name: "palette", label: "Palette" },
  { name: "motion", label: "Motion" },
  { name: "tone", label: "Tone" },
  { name: "always", label: "Always (one per line)" },
  { name: "never", label: "Never (one per line)" },
  { name: "aspectRatio", label: "Aspect ratio" },
];

type Props = {
  pageId: string | undefined;
  production: Production;
  onSaved: (production: Production) => void;
};

/** What this production is for, and where its style differs from the page's. */
export function ProductionBrief({ pageId, production, onSaved }: Props) {
  const [brief, setBrief] = useState(production.brief ?? "");
  const [goal, setGoal] = useState(production.goal ?? "");
  const [status, setStatus] = useState(production.status);
  const [overrides, setOverrides] = useState(production.styleOverride);
  const [card, setCard] = useState<DirectionCard | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    setBrief(production.brief ?? "");
    setGoal(production.goal ?? "");
    setStatus(production.status);
    setOverrides(production.styleOverride);
    // Only a saved brief resets the form; background refreshes keep what is being typed.
  }, [production.id, production.version]);

  useEffect(() => {
    if (!pageId) return;
    getDirection(pageId)
      .then(setCard)
      .catch((caught: unknown) => setError(errorMessage(caught)));
  }, [pageId]);

  const dirty =
    brief !== (production.brief ?? "") ||
    goal !== (production.goal ?? "") ||
    status !== production.status ||
    JSON.stringify(overrides) !== JSON.stringify(production.styleOverride);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError("");
    const locked: string[] = card?.lockedFields ?? [];
    try {
      onSaved(
        await saveProductionBrief(pageId, production.id, {
          brief,
          goal,
          status,
          styleOverride: Object.fromEntries(
            Object.entries(overrides).filter(([field]) => !locked.includes(field)),
          ),
          version: production.version,
        }),
      );
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy(false);
    }
  }

  const pageValue = (field: CardField) => {
    const value = card?.[field] ?? "";
    return Array.isArray(value) ? value.join("\n") : value;
  };

  return (
    <form className="panel creative-form" onSubmit={submit}>
      <h2>Brief</h2>
      <label>
        <span>Status</span>
        <select value={status} onChange={(event) => setStatus(event.target.value as ProductionStatus)}>
          {STATUSES.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
      </label>
      <label>
        <span>Goal</span>
        <input value={goal} maxLength={500} onChange={(event) => setGoal(event.target.value)} />
      </label>
      <label>
        <span>Brief</span>
        <textarea rows={4} maxLength={5000} value={brief} onChange={(event) => setBrief(event.target.value)} />
      </label>
      {pageId && (
        <details>
          <summary>
            Style overrides ({Object.values(overrides).filter((value) => value.trim()).length})
          </summary>
          <p className="status">Leave a field empty to use the page's direction.</p>
          {OVERRIDES.map((field) => {
            const locked = card?.lockedFields.includes(field.name) ?? false;
            const value = locked ? "" : (overrides[field.name] ?? "");
            const change = (next: string) => setOverrides({ ...overrides, [field.name]: next });
            return (
              <label key={field.name}>
                <span>
                  {field.label}
                  {locked ? " (locked on the page)" : ""}
                </span>
                {field.name === "aspectRatio" ? (
                  <select value={value} disabled={locked} onChange={(event) => change(event.target.value)}>
                    <option value="">Use the page's</option>
                    {["9:16", "16:9", "1:1"].map((ratio) => (
                      <option key={ratio}>{ratio}</option>
                    ))}
                  </select>
                ) : (
                  <textarea
                    rows={2}
                    maxLength={1500}
                    disabled={locked}
                    placeholder={pageValue(field.name)}
                    value={value}
                    onChange={(event) => change(event.target.value)}
                  />
                )}
              </label>
            );
          })}
        </details>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="creative-actions">
        <button type="submit" className="primary-button" disabled={busy || !dirty}>
          {busy ? "Saving..." : "Save brief"}
        </button>
      </div>
    </form>
  );
}
