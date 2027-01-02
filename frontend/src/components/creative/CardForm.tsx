import { FormEvent, useEffect, useState } from "react";
import {
  draftDirection,
  errorMessage,
  saveDirection,
  type CardField,
  type DirectionCard,
  type StyleCatalog,
} from "../../creativeApi";
import { StyleChoiceFields } from "./StyleChoiceFields";

type CardFormProps = {
  pageId: string;
  card: DirectionCard;
  catalog: StyleCatalog;
  onSaved: (card: DirectionCard) => void;
};

const TEXT_FIELDS = [
  { name: "look", label: "Look (style, palette, lighting)" },
  { name: "motion", label: "Motion (characters and camera)" },
  { name: "tone", label: "Tone" },
] as const;

/** The direction card: what the page's content always looks and feels like. */
export function CardForm({ pageId, card, catalog, onSaved }: CardFormProps) {
  const [form, setForm] = useState(card);
  const [never, setNever] = useState(card.never.join("\n"));
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    setForm(card);
    setNever(card.never.join("\n"));
  }, [card]);

  const dirty =
    JSON.stringify(form) !== JSON.stringify(card) || never !== card.never.join("\n");

  async function run(name: string, action: () => Promise<DirectionCard>) {
    setBusy(name);
    setError("");
    try {
      onSaved(await action());
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy("");
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    void run("save", () =>
      saveDirection(pageId, {
        ...form,
        never: never.split("\n").filter((line) => line.trim()),
      }),
    );
  }

  const redraft = (field: CardField) => (
    <button
      type="button"
      className="secondary-button small-button"
      disabled={Boolean(busy) || dirty || !card.idea}
      title={card.idea ? "Draft this field again" : "Draft the card from an idea first"}
      onClick={() => void run(field, () => draftDirection(pageId, { field }))}
    >
      {busy === field ? "Drafting..." : "Redraft"}
    </button>
  );

  return (
    <form className="creative-form" onSubmit={submit}>
      {card.conflicts.length > 0 && (
        <div className="creative-notice" role="status">
          <strong>Your dropdown choices differ from the screenshots</strong>
          <ul>
            {card.conflicts.map((conflict) => (
              <li key={conflict}>{conflict}</li>
            ))}
          </ul>
        </div>
      )}
      <StyleChoiceFields
        catalog={catalog}
        value={form.choices}
        onChange={(choices) => setForm({ ...form, choices })}
      />
      {TEXT_FIELDS.map((field) => (
        <div className="creative-field" key={field.name}>
          <label>
            <span>{field.label}</span>
            <textarea
              rows={3}
              maxLength={1500}
              value={form[field.name]}
              onChange={(event) =>
                setForm({ ...form, [field.name]: event.target.value })
              }
            />
          </label>
          {redraft(field.name)}
        </div>
      ))}
      <div className="creative-field">
        <label>
          <span>Never (one per line)</span>
          <textarea rows={3} value={never} onChange={(event) => setNever(event.target.value)} />
        </label>
        {redraft("never")}
      </div>
      <label>
        <span>Aspect ratio</span>
        <select
          value={form.aspectRatio}
          onChange={(event) => setForm({ ...form, aspectRatio: event.target.value })}
        >
          <option value="">Not set</option>
          {["9:16", "16:9", "1:1"].map((value) => (
            <option key={value}>{value}</option>
          ))}
        </select>
      </label>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="creative-actions">
        <button
          type="submit"
          className="primary-button"
          disabled={Boolean(busy) || !dirty}
        >
          {busy === "save" ? "Saving..." : "Save direction"}
        </button>
      </div>
    </form>
  );
}
