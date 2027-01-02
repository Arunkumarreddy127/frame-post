import type { StyleCatalog, StyleChoices, StyleOption } from "../../creativeApi";

const CUSTOM = "__custom__";

type StyleChoiceFieldsProps = {
  catalog: StyleCatalog;
  value: StyleChoices;
  onChange: (value: StyleChoices) => void;
};

/** Art style, movement, mood and frame dropdowns. Each defaults to Auto and allows custom text. */
export function StyleChoiceFields({ catalog, value, onChange }: StyleChoiceFieldsProps) {
  const main = value.movements[0] ?? null;
  const extras = value.movements.slice(1);

  return (
    <div className="style-choices">
      <StyleSelect
        label="Art style"
        options={catalog.artStyle}
        value={value.artStyle}
        onChange={(artStyle) => onChange({ ...value, artStyle })}
      />
      <StyleSelect
        label="Main movement"
        options={catalog.movement}
        value={main}
        onChange={(movement) =>
          onChange({
            ...value,
            movements:
              movement === null
                ? []
                : [movement, ...extras.filter((extra) => extra !== movement)],
          })
        }
      />
      <StyleSelect
        label="Mood"
        options={catalog.mood}
        value={value.mood}
        onChange={(mood) => onChange({ ...value, mood })}
      />
      <StyleSelect
        label="Frame"
        options={catalog.frame}
        value={value.frame}
        allowCustom={false}
        onChange={(frame) => onChange({ ...value, frame })}
      />
      {main !== null && (
        <div className="style-extra-movements" role="group" aria-label="Also include movements">
          <span>Also include</span>
          {catalog.movement
            .filter((option) => option.id !== main)
            .map((option) => (
              <label key={option.id}>
                <input
                  type="checkbox"
                  checked={extras.includes(option.id)}
                  onChange={(event) =>
                    onChange({
                      ...value,
                      movements: event.target.checked
                        ? [main, ...extras, option.id]
                        : [main, ...extras.filter((extra) => extra !== option.id)],
                    })
                  }
                />
                {option.name}
              </label>
            ))}
        </div>
      )}
    </div>
  );
}

function StyleSelect({
  label,
  options,
  value,
  onChange,
  allowCustom = true,
}: {
  label: string;
  options: StyleOption[];
  value: string | null;
  onChange: (value: string | null) => void;
  allowCustom?: boolean;
}) {
  const custom = value !== null && !options.some((option) => option.id === value);

  return (
    <label>
      <span>{label}</span>
      <select
        value={value === null ? "" : custom ? CUSTOM : value}
        onChange={(event) => {
          const next = event.target.value;
          // An empty custom value keeps the text box open until the user types.
          onChange(next === "" ? null : next === CUSTOM ? "" : next);
        }}
      >
        <option value="">Auto</option>
        {options.map((option) => (
          <option key={option.id} value={option.id}>
            {option.name}
          </option>
        ))}
        {allowCustom && <option value={CUSTOM}>Custom…</option>}
      </select>
      {custom && (
        <input
          aria-label={`Custom ${label.toLowerCase()}`}
          value={value}
          maxLength={500}
          onChange={(event) => onChange(event.target.value)}
        />
      )}
    </label>
  );
}
