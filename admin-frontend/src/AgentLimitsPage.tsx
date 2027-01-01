import { FormEvent, useEffect, useState } from "react";
import { Save, Undo2 } from "lucide-react";
import { errorMessage, request } from "./api";

type AgentLimit = {
  key: string;
  label: string;
  value: number | null;
  defaultValue: number | null;
  min: number;
  max: number;
  custom: boolean;
  updatedBy: string | null;
  updatedAt: string | null;
};

const PATH = "/api/admin/agent-limits";

export function AgentLimitsPage() {
  const [limits, setLimits] = useState<AgentLimit[] | null>(null);
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const [error, setError] = useState("");
  const [savingKey, setSavingKey] = useState<string | null>(null);

  useEffect(() => {
    request<AgentLimit[]>(PATH)
      .then(setLimits)
      .catch((requestError) =>
        setError(errorMessage(requestError, "Unable to load agent limits")),
      );
  }, []);

  async function save(key: string, value: number | null) {
    setSavingKey(key);
    setError("");
    try {
      setLimits(
        await request<AgentLimit[]>(PATH, {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ [key]: value }),
        }),
      );
      setDrafts(({ [key]: _saved, ...rest }) => rest);
    } catch (requestError) {
      setError(errorMessage(requestError, "Unable to save the agent limit"));
    } finally {
      setSavingKey(null);
    }
  }

  return (
    <section className="markup-page">
      <div className="page-header">
        <p className="eyebrow">AGENT</p>
        <h1 className="app-page-title">Agent limits</h1>
        <p className="app-page-description">
          Limits applied to each Framepost Agent task. Changes apply to tasks
          started afterwards. Reset returns a limit to its server default.
        </p>
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {!limits ? (
        !error && <p className="muted">Loading agent limits...</p>
      ) : (
        limits.map((limit) => {
          const draft = drafts[limit.key] ?? limit.value?.toString() ?? "";
          const busy = savingKey !== null;
          return (
            <form
              className="card"
              key={limit.key}
              onSubmit={(event: FormEvent) => {
                event.preventDefault();
                void save(limit.key, Number(draft));
              }}
            >
              <label>
                {limit.label}
                <input
                  type="number"
                  required
                  step={1}
                  min={limit.min}
                  max={limit.max}
                  placeholder="No limit"
                  value={draft}
                  onChange={(event) =>
                    setDrafts({ ...drafts, [limit.key]: event.target.value })
                  }
                />
              </label>
              <p className="muted">
                Allowed {limit.min.toLocaleString()} to{" "}
                {limit.max.toLocaleString()} · Server default{" "}
                {limit.defaultValue?.toLocaleString() ?? "no limit"}
                {limit.custom &&
                  limit.updatedBy &&
                  ` · Set by ${limit.updatedBy}`}
              </p>
              <button type="submit" className="primary" disabled={busy}>
                <Save size={15} /> Save
              </button>{" "}
              <button
                type="button"
                className="secondary-button"
                disabled={busy || !limit.custom}
                onClick={() => void save(limit.key, null)}
              >
                <Undo2 size={15} /> Reset
              </button>
            </form>
          );
        })
      )}
    </section>
  );
}
