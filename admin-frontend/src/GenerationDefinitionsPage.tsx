import { useEffect, useMemo, useState } from "react";
import { FileCog, Plus, ArrowLeft, ChevronRight, RefreshCw, Save, Trash2 } from "lucide-react";
import { errorMessage, request } from "./api";

type GenerationDefinition = {
  key: string;
  provider: string;
  operation: string;
  tool: string;
  label: string;
  description: string;
  group: string;
  enabled: boolean;
  inputs: unknown[];
  execution: Record<string, unknown>;
  output: Record<string, unknown>;
  version?: number;
};

type DefinitionDraft = Omit<
  GenerationDefinition,
  "inputs" | "execution" | "output"
> & {
  inputs: string;
  execution: string;
  output: string;
};

function toDraft(definition: GenerationDefinition): DefinitionDraft {
  return {
    key: definition.key,
    provider: definition.provider,
    operation: definition.operation,
    tool: definition.tool,
    label: definition.label,
    description: definition.description,
    group: definition.group,
    enabled: definition.enabled,
    inputs: JSON.stringify(definition.inputs, null, 2),
    execution: JSON.stringify(definition.execution, null, 2),
    output: JSON.stringify(definition.output, null, 2),
    version: definition.version,
  };
}

function emptyDraft(): DefinitionDraft {
  return {
    key: "new-definition",
    provider: "OPENAI",
    operation: "IMAGE_GENERATION",
    tool: "IMAGE",
    label: "New definition",
    description: "",
    group: "AI",
    enabled: false,
    inputs: JSON.stringify(
      [{ name: "prompt", type: "textarea", label: "Prompt", required: true }],
      null,
      2,
    ),
    execution: JSON.stringify({ type: "OPENAI_IMAGE" }, null, 2),
    output: JSON.stringify(
      { type: "image", contentType: "image/png", extensions: ["png"] },
      null,
      2,
    ),
  };
}

export function GenerationDefinitionsPage() {
  const [definitions, setDefinitions] = useState<GenerationDefinition[]>([]);
  const [selectedKey, setSelectedKey] = useState<string | null>(null);
  const [draft, setDraft] = useState<DefinitionDraft | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  async function loadDefinitions(selectKey?: string) {
    setLoading(true);
    setError("");
    try {
      const result = await request<GenerationDefinition[]>(
        "/api/admin/generation-definitions",
      );
      setDefinitions(result);
      if (selectKey) {
        const selected = result.find((item) => item.key === selectKey);
        if (selected) {
          setSelectedKey(selectKey);
          setDraft(toDraft(selected));
        }
      }
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to load definitions",
      );
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadDefinitions();
  }, []);

  function selectDefinition(key: string) {
    const definition = definitions.find((item) => item.key === key);
    if (!definition) return;
    setSelectedKey(key);
    setDraft(toDraft(definition));
    setMessage("");
    setError("");
  }

  function updateDraft(field: keyof DefinitionDraft, value: string | boolean) {
    setDraft((current) => (current ? { ...current, [field]: value } : current));
    setMessage("");
    setError("");
  }

  async function saveDefinition() {
    if (!draft) return;
    setBusy(true);
    setMessage("");
    setError("");
    try {
      const parseField = (field: "inputs" | "execution" | "output") => {
        try {
          return JSON.parse(draft[field]);
        } catch {
          throw new Error(`${field} must contain valid JSON`);
        }
      };
      const definition: GenerationDefinition = {
        key: draft.key.trim(),
        provider: draft.provider,
        operation: draft.operation,
        tool: draft.tool,
        label: draft.label.trim(),
        description: draft.description.trim(),
        group: draft.group.trim(),
        enabled: draft.enabled,
        inputs: parseField("inputs"),
        execution: parseField("execution"),
        output: parseField("output"),
      };
      if (!definition.key || !definition.label)
        throw new Error("Key and label are required");
      if (selectedKey && definition.key !== selectedKey) {
        throw new Error("The key cannot be changed for an existing definition");
      }
      const exists = Boolean(selectedKey);
      const saved = await request<GenerationDefinition>(
        exists
          ? `/api/admin/generation-definitions/${encodeURIComponent(selectedKey!)}`
          : "/api/admin/generation-definitions",
        {
          method: exists ? "PUT" : "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(definition),
        },
      );
      setMessage("Definition saved.");
      await loadDefinitions(saved.key);
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to save definition",
      );
    } finally {
      setBusy(false);
    }
  }

  async function deleteDefinition() {
    if (!selectedKey || !window.confirm(`Delete ${selectedKey}?`)) return;
    setBusy(true);
    setError("");
    try {
      await request<void>(
        `/api/admin/generation-definitions/${encodeURIComponent(selectedKey!)}`,
        { method: "DELETE" },
      );
      setMessage("Definition deleted.");
      await loadDefinitions();
      setSelectedKey(null);
      setDraft(null);
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to delete definition",
      );
    } finally {
      setBusy(false);
    }
  }

  const selectedDefinition = useMemo(
    () => definitions.find((item) => item.key === selectedKey),
    [definitions, selectedKey],
  );

  if (loading) return <p className="muted">Loading definitions…</p>;

  if (selectedKey === null || !draft) {
    if (error) {
      return (
        <section className="definitions-page">
          <p className="error">{error}</p>
        </section>
      );
    }

    return (
      <section className="definitions-page">
        <div className="definitions-heading">
          <div>
            <p className="eyebrow">CONFIGURATION</p>
            <h1 className="app-page-title">Generation definitions</h1>
            <p className="app-page-description">
              Select a tool to configure its parameters, or create a new one.
            </p>
          </div>
          <button
            className="primary icon-button"
            onClick={() => {
              setSelectedKey("");
              setDraft(emptyDraft());
              setMessage("");
              setError("");
            }}
            title="Create new definition"
          >
            <Plus size={18} /> Create definition
          </button>
        </div>

        <div className="definitions-list">
          {definitions.length === 0 ? (
            <p className="muted">No definitions configured yet.</p>
          ) : (
            definitions.map((definition) => (
              <button
                key={definition.key}
                className="definition-list-item"
                onClick={() => selectDefinition(definition.key)}
              >
                <div className="definition-list-item-header">
                  <FileCog size={18} />
                  <div className="definition-list-item-info">
                    <strong>{definition.label || definition.key}</strong>
                    <small className="muted">{definition.provider} • {definition.operation}</small>
                  </div>
                </div>
                <div className="definition-list-item-meta">
                  <span className={`status-pill${definition.enabled ? " enabled" : ""}`}>
                    {definition.enabled ? "Enabled" : "Disabled"}
                  </span>
                  <ChevronRight size={16} className="definition-list-arrow" />
                </div>
              </button>
            ))
          )}
        </div>
      </section>
    );
  }

  return (
    <section className="definitions-page">
      <div className="definitions-heading">
        <button className="definitions-back-button" onClick={() => { setSelectedKey(null); setDraft(null); }}>
          <ArrowLeft size={18} /> All definitions
        </button>
        <div>
          <p className="eyebrow">
            {selectedDefinition ? "EDIT DEFINITION" : "NEW DEFINITION"}
          </p>
          <h1 className="app-page-title">{draft.label || "Untitled definition"}</h1>
        </div>
        <label className="toggle-label">
          <input
            type="checkbox"
            checked={draft.enabled}
            onChange={(event) =>
              updateDraft("enabled", event.target.checked)
            }
          />
          <span>Enabled</span>
        </label>
      </div>

      <section className="definition-panel">
        <div className="editor-form">
          <label>
            Key
            <input
              value={draft.key}
              readOnly={Boolean(selectedKey)}
              onChange={(event) => updateDraft("key", event.target.value)}
            />
          </label>
          <label>
            Label
            <input
              value={draft.label}
              onChange={(event) =>
                updateDraft("label", event.target.value)
              }
            />
          </label>
          <label>
            Provider
            <select
              value={draft.provider}
              onChange={(event) =>
                updateDraft("provider", event.target.value)
              }
            >
              <option>OPENAI</option>
              <option>RUNNINGHUB</option>
            </select>
          </label>
          <label>
            Operation
            <select
              value={draft.operation}
              onChange={(event) =>
                updateDraft("operation", event.target.value)
              }
            >
              <option>IMAGE_GENERATION</option>
              <option>VIDEO_GENERATION</option>
              <option>UPSCALE</option>
            </select>
          </label>
          <label>
            Tool
            <input
              value={draft.tool}
              onChange={(event) =>
                updateDraft("tool", event.target.value)
              }
            />
          </label>
          <label>
            Group
            <input
              value={draft.group}
              onChange={(event) =>
                updateDraft("group", event.target.value)
              }
            />
          </label>
          <label className="wide">
            Description
            <textarea
              rows={3}
              value={draft.description}
              onChange={(event) =>
                updateDraft("description", event.target.value)
              }
            />
          </label>
          <label>
            Inputs JSON
            <textarea
              className="json-input"
              rows={10}
              value={draft.inputs}
              onChange={(event) =>
                updateDraft("inputs", event.target.value)
              }
            />
          </label>
          <label>
            Execution JSON
            <textarea
              className="json-input"
              rows={10}
              value={draft.execution}
              onChange={(event) =>
                updateDraft("execution", event.target.value)
              }
            />
          </label>
          <label>
            Output JSON
            <textarea
              className="json-input"
              rows={5}
              value={draft.output}
              onChange={(event) =>
                updateDraft("output", event.target.value)
              }
            />
          </label>
        </div>

        <div className="editor-footer">
          <div>
            {message && <p className="success">{message}</p>}
            {error && <p className="error">{error}</p>}
          </div>
          <div className="editor-actions">
            {selectedKey && (
              <button
                className="secondary-button"
                onClick={() => void deleteDefinition()}
                disabled={busy}
              >
                <Trash2 size={15} /> Delete
              </button>
            )}
            <button
              className="primary"
              onClick={() => void saveDefinition()}
              disabled={busy}
            >
              <Save size={15} /> {busy ? "Saving..." : "Save"}
            </button>
          </div>
        </div>
      </section>
    </section>
  );
}
