import { useEffect, useMemo, useState } from "react";
import {
  Coins,
  Save,
  Undo2,
  CheckCircle2,
  AlertCircle,
  ChevronRight,
  ArrowLeft,
  RefreshCw,
} from "lucide-react";
import { errorMessage, request } from "./api";
import { PriceSyncPanel, PriceSyncApplyResult } from "./PriceSyncPanel";

type CostDimension = { name: string; label: string; values: string[] };

type CostCatalog = {
  key: string;
  label: string;
  provider: string;
  generationType: string;
  dimensions: CostDimension[];
  countMultiplier: boolean;
  combinationCount: number;
  pricedCount: number;
};

type PriceAccuracy = "ACCURATE" | "ESTIMATE";

type CostEntry = {
  dimensions: Record<string, string>;
  dimensionsKey: string;
  amountUsd: string;
  updatedBy: string | null;
  updatedAt: string | null;
  priceAccuracy: PriceAccuracy;
};

type CostRow = {
  key: string;
  dimensions: Record<string, string>;
  entry: CostEntry | undefined;
};

type CostDraft = {
  amount: string;
  accuracy: PriceAccuracy;
};

const AMOUNT_PATTERN = /^\d+(\.\d{1,6})?$/;

/** Dimensions shown as column groups; the rest are row labels. Keeps the grid to a few dozen rows. */
const COLUMN_DIMENSIONS: Record<string, string[]> = {
  "gpt-image": ["hasAttachment"],
  "minimax-h3-ff-image-to-video": ["aspectRatio", "instanceType"],
  "minimax-h3-single-image-reference": ["aspectRatio", "instanceType"],
  "qwen-image-2-1": ["aspectRatio", "instanceType"],
  "seedvr2-video-upscale": ["instanceType"],
  "minimax-h3-best-action-turbo-ref2v": ["aspectRatio", "instanceType"],
};

function columnDimensionNames(catalog: CostCatalog) {
  return (
    COLUMN_DIMENSIONS[catalog.key] ??
    catalog.dimensions.slice(-2).map((dimension) => dimension.name)
  );
}

/** Display labels for raw stored values; the stored value is still sent to the API. */
const VALUE_LABELS: Record<string, Record<string, string>> = {
  hasAttachment: { false: "No reference image", true: "With reference image" },
  instanceType: { default: "Default", plus: "Plus", ultra: "Ultra" },
};

function valueLabel(dimensionName: string, value: string) {
  return VALUE_LABELS[dimensionName]?.[value] ?? value;
}

/** Same `name=value|…` key the backend stores, built in definition order. */
function keyOf(dimensions: CostDimension[], values: Record<string, string>) {
  return dimensions
    .map((dimension) => `${dimension.name}=${values[dimension.name]}`)
    .join("|");
}

function combinationsOf(dimensions: CostDimension[]): Record<string, string>[] {
  return dimensions.reduce<Record<string, string>[]>(
    (rows, dimension) =>
      rows.flatMap((row) =>
        dimension.values.map((value) => ({ ...row, [dimension.name]: value })),
      ),
    [{}],
  );
}

function formatTimestamp(value: string | null) {
  return value ? new Date(value).toLocaleString() : "";
}

export function CostCatalogPage() {
  const [catalogs, setCatalogs] = useState<CostCatalog[]>([]);
  const [selectedKey, setSelectedKey] = useState<string | null>(null);
  const [entries, setEntries] = useState<CostEntry[]>([]);
  const [drafts, setDrafts] = useState<Record<string, CostDraft>>({});
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [onlyUnpriced, setOnlyUnpriced] = useState(false);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [syncOpen, setSyncOpen] = useState(false);

  const catalog = catalogs.find((item) => item.key === selectedKey);

  async function reloadCatalogs() {
    setCatalogs(
      await request<CostCatalog[]>("/api/admin/cost-catalog/catalogs"),
    );
  }

  async function loadEntries(key: string) {
    setEntries(
      await request<CostEntry[]>(
        `/api/admin/cost-catalog/catalogs/${encodeURIComponent(key)}/entries`,
      ),
    );
  }

  useEffect(() => {
    reloadCatalogs()
      .catch((caught: unknown) =>
        setError(errorMessage(caught, "Unable to load cost catalogues")),
      )
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => {
    if (!selectedKey) return;
    setDrafts({});
    setFilters({});
    setOnlyUnpriced(false);
    setSyncOpen(false);
    setMessage("");
    setError("");
    loadEntries(selectedKey).catch((caught: unknown) =>
      setError(errorMessage(caught, "Unable to load prices")),
    );
  }, [selectedKey]);

  const savedByKey = useMemo(
    () => new Map(entries.map((entry) => [entry.dimensionsKey, entry])),
    [entries],
  );

  const rows = useMemo<CostRow[]>(() => {
    if (!catalog) return [];
    return combinationsOf(catalog.dimensions).map((values) => {
      const key = keyOf(catalog.dimensions, values);
      return { key, dimensions: values, entry: savedByKey.get(key) };
    });
  }, [catalog, savedByKey]);

  const amountOf = (row: CostRow) =>
    drafts[row.key]?.amount ?? row.entry?.amountUsd ?? "";
  const accuracyOf = (row: CostRow) =>
    drafts[row.key]?.accuracy ?? row.entry?.priceAccuracy ?? "ESTIMATE";
  const isDirty = (row: CostRow) => {
    const draft = drafts[row.key];
    if (!draft) return false;
    return (
      draft.amount.trim() !== (row.entry?.amountUsd ?? "") ||
      draft.accuracy !== (row.entry?.priceAccuracy ?? "ESTIMATE")
    );
  };

  const dirtyRows = rows.filter(isDirty);
  const invalidRows = dirtyRows.filter((row) => {
    const value = amountOf(row).trim();
    return value !== "" && !AMOUNT_PATTERN.test(value);
  });

  const columnNames = catalog ? columnDimensionNames(catalog) : [];
  const rowDimensions = (catalog?.dimensions ?? []).filter(
    (d) => !columnNames.includes(d.name),
  );
  const columnDimensions = columnNames
    .map((name) =>
      catalog?.dimensions.find((dimension) => dimension.name === name),
    )
    .filter((dimension): dimension is CostDimension => Boolean(dimension));
  const matchesFilters = (
    dimensions: CostDimension[],
    values: Record<string, string>,
  ) =>
    dimensions.every(
      (dimension) =>
        !filters[dimension.name] ||
        values[dimension.name] === filters[dimension.name],
    );

  const rowByKey = new Map(rows.map((row) => [row.key, row]));
  const cellFor = (values: Record<string, string>) =>
    catalog ? rowByKey.get(keyOf(catalog.dimensions, values)) : undefined;

  const visibleColumns = combinationsOf(columnDimensions).filter((values) =>
    matchesFilters(columnDimensions, values),
  );
  const gridLines = combinationsOf(rowDimensions)
    .filter((values) => matchesFilters(rowDimensions, values))
    .map((values) => ({
      key: rowDimensions.map((dimension) => values[dimension.name]).join("|"),
      values,
      cells: visibleColumns.map((column) => cellFor({ ...values, ...column })),
    }))
    .filter(
      (line) =>
        !onlyUnpriced ||
        line.cells.some((cell) => cell && amountOf(cell) === ""),
    );
  const visibleCellCount = gridLines.length * visibleColumns.length;

  /** Column-group headers for one level; consecutive columns sharing a prefix are merged. */
  function headerGroups(level: number) {
    const groups: { key: string; label: string; span: number }[] = [];
    visibleColumns.forEach((column) => {
      const key = columnDimensions
        .slice(0, level + 1)
        .map((d) => column[d.name])
        .join("|");
      const last = groups[groups.length - 1];
      if (last && last.key === key) last.span += 1;
      else
        groups.push({
          key,
          label: valueLabel(
            columnDimensions[level].name,
            column[columnDimensions[level].name],
          ),
          span: 1,
        });
    });
    return groups;
  }

  function updateAmount(row: CostRow, value: string) {
    setSyncOpen(false);
    setDrafts((current) => ({
      ...current,
      [row.key]: {
        amount: value,
        accuracy: current[row.key]?.accuracy ?? accuracyOf(row),
      },
    }));
    setMessage("");
    setError("");
  }

  function updateAccuracy(row: CostRow, accuracy: PriceAccuracy) {
    setSyncOpen(false);
    setDrafts((current) => ({
      ...current,
      [row.key]: { amount: amountOf(row), accuracy },
    }));
    setMessage("");
    setError("");
  }

  async function save() {
    if (!catalog || dirtyRows.length === 0 || invalidRows.length > 0) return;
    const payload = dirtyRows.map((row) => ({
      dimensions: row.dimensions,
      amountUsd: amountOf(row).trim(),
      priceAccuracy: accuracyOf(row),
    }));
    setBusy(true);
    setMessage("");
    setError("");
    try {
      const saved = await request<CostEntry[]>(
        `/api/admin/cost-catalog/catalogs/${encodeURIComponent(catalog.key)}/entries`,
        {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ entries: payload }),
        },
      );
      setEntries(saved);
      setDrafts({});
      setMessage(
        `Saved ${payload.length} price change${payload.length === 1 ? "" : "s"}.`,
      );
      await reloadCatalogs();
    } catch (caught: unknown) {
      setError(errorMessage(caught, "Unable to save prices"));
    } finally {
      setBusy(false);
    }
  }

  if (loading) return <p className="muted">Loading cost catalogues…</p>;

  if (!selectedKey || !catalog) {
    if (error) {
      return (
        <section className="cost-page">
          <p className="error">{error}</p>
        </section>
      );
    }

    return (
      <section className="cost-page">
        <div className="cost-heading">
          <p className="eyebrow">COST CATALOGUE</p>
          <h1 className="app-page-title">Generation pricing</h1>
          <p className="app-page-description">
            Select a workflow to manage pricing for all parameter combinations.
          </p>
        </div>

        <div className="cost-list">
          {catalogs.length === 0 ? (
            <p className="muted">No cost catalogues are configured.</p>
          ) : (
            catalogs.map((item) => (
              <button
                key={item.key}
                className="cost-list-item"
                onClick={() => setSelectedKey(item.key)}
              >
                <div className="cost-list-item-header">
                  <Coins size={18} />
                  <div className="cost-list-item-info">
                    <strong>{item.label}</strong>
                    <small className="muted">
                      {item.provider} • {item.generationType}
                    </small>
                  </div>
                </div>
                <div className="cost-list-item-meta">
                  <span className="cost-list-progress">
                    {item.pricedCount} of {item.combinationCount} priced
                  </span>
                  <ChevronRight size={16} className="cost-list-arrow" />
                </div>
              </button>
            ))
          )}
        </div>
      </section>
    );
  }

  return (
    <section className="cost-page">
      <div className="cost-heading">
        <button
          className="cost-back-button"
          onClick={() => setSelectedKey(null)}
        >
          <ArrowLeft size={18} /> All workflows
        </button>
        <p className="eyebrow">COST CATALOGUE</p>
        <h1 className="app-page-title">{catalog.label}</h1>
        <p className="app-page-description">
          Set the USD price for each combination. Mark prices as{" "}
          <strong>✓ Accurate</strong> (verified) or <strong>~ Estimate</strong>{" "}
          (pending verification).
        </p>
      </div>
      <section className="cost-panel">
        <div className="cost-toolbar">
          <div className="cost-column-filters">
            {columnDimensions.map((dimension) => (
              <label key={dimension.name}>
                {dimension.label}
                <select
                  value={filters[dimension.name] ?? ""}
                  onChange={(event) =>
                    setFilters((current) => ({
                      ...current,
                      [dimension.name]: event.target.value,
                    }))
                  }
                >
                  <option value="">All</option>
                  {dimension.values.map((value) => (
                    <option key={value} value={value}>
                      {valueLabel(dimension.name, value)}
                    </option>
                  ))}
                </select>
              </label>
            ))}
          </div>
          <button
            className="secondary-button"
            onClick={() => setSyncOpen(true)}
            disabled={dirtyRows.length > 0 || busy}
          >
            <RefreshCw size={15} />
            Sync observed prices
          </button>
          <label className="toggle-label">
            <input
              type="checkbox"
              checked={onlyUnpriced}
              onChange={(event) => setOnlyUnpriced(event.target.checked)}
            />
            Unpriced only
          </label>
        </div>

        {syncOpen && (
          <PriceSyncPanel
            catalogKey={catalog.key}
            unitLabel={catalog.countMultiplier ? "image" : "generation"}
            hasUnsavedChanges={dirtyRows.length > 0}
            onClose={() => setSyncOpen(false)}
            onApplied={async (result: PriceSyncApplyResult) => {
              await Promise.all([loadEntries(catalog.key), reloadCatalogs()]);
              setDrafts({});
              setSyncOpen(false);
              setMessage(
                `Applied ${result.applied} price${result.applied === 1 ? "" : "s"}; ignored ${result.ignoredUnknown} unknown and ${result.ignoredUnobserved} unobserved selection${result.ignoredUnobserved === 1 ? "" : "s"}.`,
              );
            }}
          />
        )}

        {catalog.countMultiplier && (
          <p className="muted cost-note">
            Prices are per image. Estimates are multiplied by the image count
            (1–4).
          </p>
        )}

        <p className="cost-summary" role="status">
          {gridLines.length} rows × {visibleColumns.length} columns (
          {visibleCellCount} prices shown) · {catalog.pricedCount} of{" "}
          {catalog.combinationCount} priced · {dirtyRows.length} unsaved
        </p>

        <div className="cost-table-wrap">
          <table className="cost-table">
            <thead>
              {columnDimensions.length > 0 && (
                <>
                  {columnDimensions.map((dimension, level) => (
                    <tr key={dimension.name}>
                      {level === 0 &&
                        rowDimensions.map((rowDimension, index) => (
                          <th
                            key={rowDimension.name}
                            scope="col"
                            rowSpan={columnDimensions.length}
                            className="cost-row-label cost-row-header"
                            style={{ left: `${index * 6.5}rem` }}
                          >
                            <span>{rowDimension.label}</span>
                            <select
                              value={filters[rowDimension.name] ?? ""}
                              aria-label={`Filter ${rowDimension.label}`}
                              onChange={(event) =>
                                setFilters((current) => ({
                                  ...current,
                                  [rowDimension.name]: event.target.value,
                                }))
                              }
                            >
                              <option value="">All</option>
                              {rowDimension.values.map((value) => (
                                <option key={value} value={value}>
                                  {valueLabel(rowDimension.name, value)}
                                </option>
                              ))}
                            </select>
                          </th>
                        ))}
                      {headerGroups(level).map((group) => (
                        <th
                          key={group.key}
                          scope="colgroup"
                          colSpan={group.span}
                          className={`cost-group cost-group-level-${level}`}
                        >
                          <span>{group.label}</span>
                        </th>
                      ))}
                    </tr>
                  ))}
                </>
              )}
            </thead>
            <tbody>
              {gridLines.map((line) => (
                <tr key={line.key}>
                  {rowDimensions.map((dimension, index) => (
                    <th
                      key={dimension.name}
                      scope="row"
                      className="cost-row-label"
                      style={{ left: `${index * 6.5}rem` }}
                    >
                      {line.values[dimension.name]}
                    </th>
                  ))}
                  {line.cells.map((cell, index) => {
                    if (!cell) return <td key={index} />;
                    const value = amountOf(cell);
                    const accuracy = accuracyOf(cell);
                    const dirty = isDirty(cell);
                    const invalid =
                      dirty &&
                      value.trim() !== "" &&
                      !AMOUNT_PATTERN.test(value.trim());
                    const title = cell.entry
                      ? `Updated by ${cell.entry.updatedBy ?? "unknown"} · ${formatTimestamp(cell.entry.updatedAt)}`
                      : "Not priced (TBD)";

                    const isEmpty = value.trim() === "";
                    const borderClass = isEmpty
                      ? "empty"
                      : accuracy === "ACCURATE"
                        ? "accurate"
                        : "estimate";

                    return (
                      <td
                        key={cell.key}
                        className={`${dirty ? "dirty " : ""}price-cell ${borderClass}`}
                        title={title}
                      >
                        <div className="price-input-group">
                          <input
                            inputMode="decimal"
                            className={invalid ? "invalid" : undefined}
                            placeholder="TBD"
                            aria-label={`Price for ${cell.key}`}
                            value={value}
                            disabled={syncOpen || busy}
                            onChange={(event) =>
                              updateAmount(cell, event.target.value)
                            }
                          />
                          <button
                            type="button"
                            className={`accuracy-toggle ${isEmpty ? "accuracy-toggle-empty" : `accuracy-toggle-${accuracy.toLowerCase()}`}`}
                            onClick={() =>
                              updateAccuracy(
                                cell,
                                accuracy === "ACCURATE"
                                  ? "ESTIMATE"
                                  : "ACCURATE",
                              )
                            }
                            disabled={isEmpty || syncOpen || busy}
                            aria-label={`Toggle accuracy for ${cell.key}: currently ${accuracy}`}
                            title={
                              isEmpty
                                ? "Enter a price first"
                                : `Click to toggle between Accurate and Estimate`
                            }
                          >
                            <span className="toggle-icon">
                              {accuracy === "ACCURATE" ? (
                                <CheckCircle2 size={14} />
                              ) : (
                                <AlertCircle size={14} />
                              )}
                            </span>
                            <span className="toggle-label">
                              {accuracy === "ACCURATE"
                                ? "✓ Accurate"
                                : "~ Estimate"}
                            </span>
                          </button>
                        </div>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <div className="editor-footer">
          <div>
            {invalidRows.length > 0 && (
              <p className="error">
                Enter a non-negative amount with up to 6 decimal places (or
                leave blank to clear).
              </p>
            )}
            {message && <p className="success">{message}</p>}
            {error && <p className="error">{error}</p>}
          </div>
          <div className="editor-actions">
            <button
              className="secondary-button"
              onClick={() => setDrafts({})}
              disabled={dirtyRows.length === 0 || busy || syncOpen}
            >
              <Undo2 size={15} /> Discard
            </button>
            <button
              className="primary"
              onClick={() => void save()}
              disabled={
                dirtyRows.length === 0 || invalidRows.length > 0 || busy || syncOpen
              }
            >
              <Save size={15} />
              {busy
                ? "Saving..."
                : `Save ${dirtyRows.length} change${dirtyRows.length === 1 ? "" : "s"}`}
            </button>
          </div>
        </div>
      </section>
    </section>
  );
}
