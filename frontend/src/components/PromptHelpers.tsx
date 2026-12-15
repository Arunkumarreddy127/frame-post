type PromptHelpersProps = {
  examples: string[];
  disabled?: boolean;
  onInsert: (text: string) => void;
};

export function PromptHelpers({
  examples,
  disabled = false,
  onInsert,
}: PromptHelpersProps) {
  return (
    <div className="prompt-helpers">
      <div className="prompt-examples" role="group" aria-label="Example prompts">
        <span className="prompt-helpers-label">Try an example:</span>
        {examples.map((example) => (
          <button
            key={example}
            type="button"
            className="prompt-example-chip"
            disabled={disabled}
            onClick={() => onInsert(example)}
          >
            {example}
          </button>
        ))}
      </div>
    </div>
  );
}
