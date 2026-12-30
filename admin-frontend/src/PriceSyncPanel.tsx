import { useState } from "react";
import { RefreshCw, WandSparkles } from "lucide-react";
import { errorMessage, request } from "./api";

type PriceAccuracy = "ACCURATE" | "ESTIMATE";
type Action = "NEW" | "UPDATE" | "UNCHANGED" | "PROTECTED";

type PriceSyncRow = {
  dimensions: Record<string, string>;
  dimensionsKey: string;
  currentUsd: string | null;
  currentAccuracy: PriceAccuracy | null;
  observedUsd: string;
  generations: number;
  images: number;
  min: string;
  max: string;
  action: Action;
};

type Preview = {
  scanned: number;
  used: number;
  skippedNoCost: number;
  skippedMissingDimension: number;
  skippedUnsupportedValue: number;
  rows: PriceSyncRow[];
};

export type PriceSyncApplyResult = {
  applied: number;
  ignoredUnknown: number;
  ignoredUnobserved: number;
};

type Props = {
  catalogKey: string;
  unitLabel: string;
  hasUnsavedChanges: boolean;
  onApplied: (result: PriceSyncApplyResult) => Promise<void>;
  onClose: () => void;
};

function daysValue(days: string) {
  return days ? Number(days) : null;
}

export function PriceSyncPanel({
  catalogKey,
  unitLabel,
  hasUnsavedChanges,
  onApplied,
  onClose,
}: Props) {
  const [days, setDays] = useState("");
  const [preview, setPreview] = useState<Preview | null>(null);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [overwriteAccurate, setOverwriteAccurate] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function loadPreview() {
    setBusy(true);
    setError("");
    try {
      const query = days ? `?days=${days}` : "";
      const result = await request<Preview>(
        `/api/admin/cost-catalog/catalogs/${encodeURIComponent(catalogKey)}/observed${query}`,
      );
      setPreview(result);
      setSelected(
        new Set(
          result.rows
            .filter((row) => row.action === "NEW" || row.action === "UPDATE")
            .map((row) => row.dimensionsKey),
        ),
      );
    } catch (caught: unknown) {
      setPreview(null);
      setSelected(new Set());
      setError(errorMessage(caught, "Unable to preview observed prices"));
    } finally {
      setBusy(false);
    }
  }

  async function apply() {
    if (!preview || selected.size === 0 || hasUnsavedChanges) return;
    setBusy(true);
    setError("");
    let result: PriceSyncApplyResult;
    try {
      result = await request<PriceSyncApplyResult>(
        `/api/admin/cost-catalog/catalogs/${encodeURIComponent(catalogKey)}/sync`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            dimensionsKeys: [...selected],
            days: daysValue(days),
            overwriteAccurate,
          }),
        },
      );
    } catch (caught: unknown) {
      setError(errorMessage(caught, "Unable to apply observed prices"));
      setBusy(false);
      return;
    }
    try {
      await onApplied(result);
    } catch (caught: unknown) {
      setError(
        errorMessage(caught, "Prices were applied, but the catalogue did not refresh"),
      );
    } finally {
      setBusy(false);
    }
  }

  function toggleSelected(key: string) {
    setSelected((current) => {
      const next = new Set(current);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });
  }

  return (
    <section className="price-sync-panel" aria-label="Sync observed prices">
      <div className="price-sync-heading">
        <div>
          <h2>Sync observed prices</h2>
          <p className="muted">
            Review completed generations and save selected values as estimates.
          </p>
        </div>
        <button className="secondary-button" onClick={onClose} disabled={busy}>
          Close
        </button>
      </div>

      <div className="price-sync-controls">
        <label>
          Observation window
          <select
            value={days}
            onChange={(event) => {
              setDays(event.target.value);
              setPreview(null);
              setSelected(new Set());
            }}
            disabled={busy}
          >
            <option value="">All time</option>
            <option value="90">Last 90 days</option>
            <option value="30">Last 30 days</option>
            <option value="7">Last 7 days</option>
          </select>
        </label>
        <label className="toggle-label">
          <input
            type="checkbox"
            checked={overwriteAccurate}
            onChange={(event) => setOverwriteAccurate(event.target.checked)}
            disabled={busy}
          />
          Overwrite accurate prices
        </label>
        <button
          className="secondary-button"
          onClick={() => void loadPreview()}
          disabled={busy}
        >
          <RefreshCw size={15} />
          {busy && !preview ? "Loading..." : "Preview"}
        </button>
      </div>

      {preview && (
        <>
          <p className="price-sync-summary" role="status">
            Scanned {preview.scanned} · Used {preview.used} · Skipped: no cost{" "}
            {preview.skippedNoCost}, missing dimension{" "}
            {preview.skippedMissingDimension}, unsupported value{" "}
            {preview.skippedUnsupportedValue}
          </p>
          {hasUnsavedChanges && (
            <p className="error">
              Save or discard manual price edits before applying a sync.
            </p>
          )}
          <div className="price-sync-table-wrap">
            <table className="price-sync-table">
              <thead>
                <tr>
                  <th scope="col">Select</th>
                  <th scope="col">Dimensions</th>
                  <th scope="col">Current price</th>
                  <th scope="col">Observed / {unitLabel}</th>
                  <th scope="col">Generations</th>
                  <th scope="col">Images</th>
                  <th scope="col">Min / max</th>
                  <th scope="col">Action</th>
                </tr>
              </thead>
              <tbody>
                {preview.rows.map((row) => {
                  const disabled =
                    row.action === "UNCHANGED" ||
                    (row.action === "PROTECTED" && !overwriteAccurate);
                  return (
                    <tr key={row.dimensionsKey}>
                      <td>
                        <input
                          type="checkbox"
                          aria-label={`Select ${row.dimensionsKey}`}
                          checked={selected.has(row.dimensionsKey)}
                          onChange={() => toggleSelected(row.dimensionsKey)}
                          disabled={disabled || busy}
                        />
                      </td>
                      <td>
                        {Object.entries(row.dimensions)
                          .map(([name, value]) => `${name}: ${value}`)
                          .join(" · ")}
                      </td>
                      <td>
                        {row.currentUsd == null
                          ? "—"
                          : `$${row.currentUsd} · ${row.currentAccuracy ?? "ESTIMATE"}`}
                      </td>
                      <td>${row.observedUsd}</td>
                      <td>{row.generations}</td>
                      <td>{row.images}</td>
                      <td>${row.min} / ${row.max}</td>
                      <td>{row.action}</td>
                    </tr>
                  );
                })}
                {preview.rows.length === 0 && (
                  <tr>
                    <td colSpan={8}>No usable observations in this window.</td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <div className="price-sync-footer">
            <span className="muted">
              {selected.size} selected · selected prices will be marked ESTIMATE
            </span>
            <button
              className="primary"
              onClick={() => void apply()}
              disabled={
                busy || hasUnsavedChanges || selected.size === 0 || !preview
              }
            >
              <WandSparkles size={15} />
              {busy ? "Applying..." : "Apply selected prices"}
            </button>
          </div>
        </>
      )}
      {error && <p className="error">{error}</p>}
    </section>
  );
}
