import { useEffect, useState } from "react";
import { listInstructionFiles } from "../instructionApi";
import type { InstructionFile } from "../types";

type PromptHelpersProps = {
  pageId?: string;
  examples: string[];
  disabled?: boolean;
  onInsert: (text: string) => void;
};

export function PromptHelpers({
  pageId,
  examples,
  disabled = false,
  onInsert,
}: PromptHelpersProps) {
  const [files, setFiles] = useState<InstructionFile[]>([]);

  useEffect(() => {
    let active = true;
    listInstructionFiles(pageId)
      .then((loaded) => active && setFiles(loaded))
      .catch(() => active && setFiles([]));
    return () => {
      active = false;
    };
  }, [pageId]);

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
      {files.length > 0 && (
        <label className="prompt-instruction-picker">
          <span className="prompt-helpers-label">Insert instruction file</span>
          <select
            value=""
            disabled={disabled}
            onChange={(event) => {
              const file = files.find((item) => item.id === event.target.value);
              if (file) onInsert(file.content);
            }}
          >
            <option value="">Choose a file…</option>
            {files.map((file) => (
              <option key={file.id} value={file.id}>
                {file.name}
              </option>
            ))}
          </select>
        </label>
      )}
    </div>
  );
}
