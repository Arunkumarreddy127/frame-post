import { FormEvent, useState } from "react";
import { createFromFormat, errorMessage, type Format } from "../../creativeApi";

type FromFormatFormProps = {
  pageId: string;
  format: Format;
  onCreated: (productionId: string) => void;
};

/** The few questions a format asks before each post. */
export function FromFormatForm({ pageId, format, onCreated }: FromFormatFormProps) {
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState("");

  async function submit(event: FormEvent) {
    event.preventDefault();
    setCreating(true);
    setError("");
    try {
      onCreated((await createFromFormat(pageId, answers)).productionId);
    } catch (caught) {
      setError(errorMessage(caught));
      setCreating(false);
    }
  }

  const set = (key: string, value: string) =>
    setAnswers((current) => ({ ...current, [key]: value }));

  return (
    <form className="creative-form" onSubmit={submit}>
      <label>
        <span>Idea for this post</span>
        <input
          value={answers.idea ?? ""}
          maxLength={500}
          onChange={(event) => set("idea", event.target.value)}
          placeholder="Leave empty to let the draft choose"
        />
      </label>
      {format.ideas.length > 0 && (
        <div className="creative-chips">
          {format.ideas.map((idea) => (
            <button
              type="button"
              className="secondary-button small-button"
              key={idea}
              onClick={() => set("idea", idea)}
            >
              {idea}
            </button>
          ))}
        </div>
      )}
      {format.questions.map((question) => (
        <label key={question.id}>
          <span>{question.label}</span>
          <input
            value={answers[question.id] ?? ""}
            maxLength={500}
            required={!question.allowAuto}
            placeholder={question.allowAuto ? "Auto" : undefined}
            onChange={(event) => set(question.id, event.target.value)}
          />
        </label>
      ))}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="creative-actions">
        <button type="submit" className="primary-button" disabled={creating}>
          {creating ? "Creating..." : "Create production"}
        </button>
      </div>
    </form>
  );
}
