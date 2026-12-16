import { useEffect, useState } from "react";
import { Save, Undo2, AlertCircle } from "lucide-react";
import { errorMessage, request } from "./api";

type MarkupSettingView = {
  key: string;
  percent: string;
  source: string;
};

type MarkupSettingsView = {
  effectiveDefault: string;
  overrides: MarkupSettingView[];
};

type MarkupDraft = {
  percent: string;
};

const PERCENT_PATTERN = /^\d+(\.\d{1,2})?$/;

function formatPercent(value: string | null) {
  return value ? parseFloat(value).toString() : "200";
}

export function MarkupPage() {
  const [settings, setSettings] = useState<MarkupSettingsView | null>(null);
  const [error, setError] = useState("");
  const [savingKey, setSavingKey] = useState<string | null>(null);
  const [drafts, setDrafts] = useState<Record<string, MarkupDraft>>({});

  useEffect(() => {
    loadSettings();
  }, []);

  async function loadSettings() {
    try {
      const loaded = await request<MarkupSettingsView>("/api/admin/markup");
      setSettings(loaded);
      setError("");
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to load markup settings"
      );
    }
  }

  function getDraft(key: string): MarkupDraft {
    if (drafts[key]) {
      return drafts[key];
    }
    const override = settings?.overrides.find((o) => o.key === key);
    return {
      percent: override?.percent ?? settings?.effectiveDefault ?? "200",
    };
  }

  function setDraft(key: string, draft: MarkupDraft) {
    setDrafts({ ...drafts, [key]: draft });
  }

  async function saveMarkup(key: string) {
    setSavingKey(key);
    try {
      const draft = getDraft(key);
      if (!PERCENT_PATTERN.test(draft.percent)) {
        setError("Invalid percent format");
        return;
      }
      const updated = await request<MarkupSettingsView>(`/api/admin/markup/${key}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ percent: draft.percent }),
      });
      setSettings(updated);
      setDrafts((prev) => {
        const next = { ...prev };
        delete next[key];
        return next;
      });
      setError("");
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to save markup"
      );
    } finally {
      setSavingKey(null);
    }
  }

  async function deleteMarkup(key: string) {
    if (key === "default") {
      setError("Cannot delete the default markup");
      return;
    }
    setSavingKey(key);
    try {
      const updated = await request<MarkupSettingsView>(`/api/admin/markup/${key}`, {
        method: "DELETE",
      });
      setSettings(updated);
      setDrafts((prev) => {
        const next = { ...prev };
        delete next[key];
        return next;
      });
      setError("");
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to delete markup"
      );
    } finally {
      setSavingKey(null);
    }
  }

  if (!settings) {
    return (
      <div>
        {error && <p className="error">{error}</p>}
        <p className="muted">Loading markup settings...</p>
      </div>
    );
  }

  const generationKeys = [
    "gpt-image",
    "minimax-h3-ff-image-to-video",
    "minimax-h3-best-action-turbo-ref2v",
    "qwen-image-2-1",
    "seedvr2-video-upscale",
  ];

  const allKeys = ["default", "chat", ...generationKeys];

  return (
    <section className="markup-page">
      <div className="page-header">
        <p className="eyebrow">BILLING</p>
        <h1 className="app-page-title">Markup settings</h1>
        <p className="app-page-description">
          Configure per-generation and application-level markup percentages to adjust user pricing.
          Formula: credits = ceil(USD × (1 + markup/100) × creditsPerUsd)
        </p>
      </div>

      {error && (
        <div className="alert error">
          <AlertCircle size={16} /> {error}
        </div>
      )}

      <div className="card">
        <h2>Application-level markup</h2>
        <p className="muted">
          Default markup applied to all generations that don't have a per-key override.
        </p>
        <div className="markup-input-group">
          <div className="markup-input">
            <label>
              Markup %
              <input
                type="number"
                min="0"
                max="1000"
                step="0.01"
                value={getDraft("default").percent}
                onChange={(e) =>
                  setDraft("default", { percent: e.target.value })
                }
                placeholder="200"
              />
            </label>
          </div>
          <button
            className="primary"
            onClick={() => saveMarkup("default")}
            disabled={savingKey === "default"}
          >
            <Save size={15} />
            {savingKey === "default" ? "Saving..." : "Save"}
          </button>
        </div>
      </div>

      <div className="card">
        <h2>Per-generation overrides</h2>
        <p className="muted">
          Leave empty or delete to use the application-level markup instead.
        </p>
        <div className="markup-table">
          <table>
            <thead>
              <tr>
                <th>Generation</th>
                <th>Override %</th>
                <th>Effective %</th>
                <th>Source</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {["chat", ...generationKeys].map((key) => {
                const override = settings.overrides.find((o) => o.key === key);
                const draft = getDraft(key);
                const effective = override ? override.percent : settings.effectiveDefault;
                return (
                  <tr key={key}>
                    <td className="key-col">
                      <strong>{key}</strong>
                    </td>
                    <td className="input-col">
                      <input
                        type="number"
                        min="0"
                        max="1000"
                        step="0.01"
                        value={draft.percent}
                        onChange={(e) =>
                          setDraft(key, { percent: e.target.value })
                        }
                        placeholder={settings.effectiveDefault}
                      />
                    </td>
                    <td className="effective-col">{effective}%</td>
                    <td className="source-col">
                      <span className={`source-badge ${(override?.source ?? "DEFAULT").toLowerCase()}`}>
                        {override?.source ?? "DEFAULT"}
                      </span>
                    </td>
                    <td className="actions-col">
                      <button
                        className="primary small"
                        onClick={() => saveMarkup(key)}
                        disabled={savingKey === key}
                      >
                        {savingKey === key ? "..." : <Save size={14} />}
                      </button>
                      {override && (
                        <button
                          className="secondary small"
                          onClick={() => deleteMarkup(key)}
                          disabled={savingKey === key}
                          title="Use default"
                        >
                          {savingKey === key ? "..." : <Undo2 size={14} />}
                        </button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  );
}
