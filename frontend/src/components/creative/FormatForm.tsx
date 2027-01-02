import { FormEvent, useState } from "react";
import {
  errorMessage,
  saveFormat,
  type Format,
  type VideoMode,
} from "../../creativeApi";

const DURATIONS = ["3", "4", "5", "6", "7", "8", "10", "12", "15"];
const SIDES: Record<VideoMode, string[]> = {
  REFERENCES: ["512", "768", "864", "1024", "1344", "1536", "1920", "2560"],
  FIRST_FRAME: ["864", "1024", "1344", "1536", "1920", "2560"],
};

type FormatFormProps = {
  pageId: string;
  format: Format;
  imageModels: string[];
  onSaved: (format: Format) => void;
};

/** The repeatable shape of a post: story pattern, per-post questions and video settings. */
export function FormatForm({ pageId, format, imageModels, onSaved }: FormatFormProps) {
  const [form, setForm] = useState(format);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");

  const settings = form.videoSettings;
  const setSettings = (next: Partial<Format["videoSettings"]>) =>
    setForm({ ...form, videoSettings: { ...settings, ...next } });
  const sides = SIDES[form.videoMode];
  const dirty = JSON.stringify(form) !== JSON.stringify(format);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSaving(true);
    setError("");
    try {
      const saved = await saveFormat(pageId, form);
      setForm(saved);
      onSaved(saved);
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setSaving(false);
    }
  }

  return (
    <form className="creative-form" onSubmit={submit}>
      <label>
        <span>Format name</span>
        <input
          required
          maxLength={80}
          value={form.name}
          onChange={(event) => setForm({ ...form, name: event.target.value })}
        />
      </label>
      <label>
        <span>Story pattern</span>
        <textarea
          rows={4}
          maxLength={3000}
          value={form.storyPattern}
          placeholder="e.g. Setup, small problem, funny payoff"
          onChange={(event) => setForm({ ...form, storyPattern: event.target.value })}
        />
      </label>
      <fieldset>
        <legend>Questions before each post</legend>
        {form.questions.map((question, index) => (
          <div className="creative-row" key={question.id || index}>
            <input
              required
              maxLength={200}
              aria-label={`Question ${index + 1}`}
              value={question.label}
              onChange={(event) =>
                setForm({
                  ...form,
                  questions: form.questions.map((item, position) =>
                    position === index ? { ...item, label: event.target.value } : item,
                  ),
                })
              }
            />
            <label className="creative-check">
              <input
                type="checkbox"
                checked={question.allowAuto}
                onChange={(event) =>
                  setForm({
                    ...form,
                    questions: form.questions.map((item, position) =>
                      position === index
                        ? { ...item, allowAuto: event.target.checked }
                        : item,
                    ),
                  })
                }
              />
              Allow Auto
            </label>
            <button
              type="button"
              className="secondary-button small-button"
              onClick={() =>
                setForm({
                  ...form,
                  questions: form.questions.filter((_, position) => position !== index),
                })
              }
            >
              Remove
            </button>
          </div>
        ))}
        {form.questions.length < 3 && (
          <button
            type="button"
            className="secondary-button small-button"
            onClick={() =>
              setForm({
                ...form,
                questions: [...form.questions, { id: "", label: "", allowAuto: true }],
              })
            }
          >
            Add question
          </button>
        )}
      </fieldset>
      <div className="creative-row">
        <label>
          <span>Video mode</span>
          <select
            value={form.videoMode}
            onChange={(event) => {
              const videoMode = event.target.value as VideoMode;
              setForm({
                ...form,
                videoMode,
                videoSettings: {
                  ...settings,
                  longestSide: SIDES[videoMode].includes(settings.longestSide)
                    ? settings.longestSide
                    : "864",
                },
              });
            }}
          >
            <option value="REFERENCES">Reference images (recurring cast)</option>
            <option value="FIRST_FRAME">First frame (one image per clip)</option>
          </select>
        </label>
        <label>
          <span>Clips per post</span>
          <input
            type="number"
            min={1}
            max={12}
            value={settings.clipCount}
            onChange={(event) => setSettings({ clipCount: Number(event.target.value) })}
          />
        </label>
        <label>
          <span>Seconds per clip</span>
          <select
            value={settings.duration}
            onChange={(event) => setSettings({ duration: event.target.value })}
          >
            {DURATIONS.map((value) => (
              <option key={value}>{value}</option>
            ))}
          </select>
        </label>
        <label>
          <span>Longest side (px)</span>
          <select
            value={settings.longestSide}
            onChange={(event) => setSettings({ longestSide: event.target.value })}
          >
            {sides.map((value) => (
              <option key={value}>{value}</option>
            ))}
          </select>
        </label>
        <label>
          <span>Aspect ratio</span>
          <select
            value={settings.aspectRatio}
            onChange={(event) => setSettings({ aspectRatio: event.target.value })}
          >
            {["9:16", "16:9", "1:1"].map((value) => (
              <option key={value}>{value}</option>
            ))}
          </select>
        </label>
        <label>
          <span>GPU</span>
          <select
            value={settings.instanceType}
            onChange={(event) => setSettings({ instanceType: event.target.value })}
          >
            <option value="default">Default</option>
            <option value="plus">Plus</option>
          </select>
        </label>
        {form.videoMode === "FIRST_FRAME" && (
          <label>
            <span>First frame model</span>
            <select
              value={form.imageModel}
              onChange={(event) => setForm({ ...form, imageModel: event.target.value })}
            >
              {[...new Set([form.imageModel, ...imageModels])].map((model) => (
                <option key={model}>{model}</option>
              ))}
            </select>
          </label>
        )}
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="creative-actions">
        <button
          type="submit"
          className="secondary-button"
          disabled={saving || (!dirty && format.lockVersion !== null)}
        >
          {saving ? "Saving..." : "Save format"}
        </button>
      </div>
    </form>
  );
}
