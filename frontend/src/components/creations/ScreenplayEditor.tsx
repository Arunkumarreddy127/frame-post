import {
  useLayoutEffect,
  useMemo,
  useRef,
  type ChangeEvent,
  type RefObject,
  type SyntheticEvent,
} from "react";
import { classifyScreenplay, displayLine } from "./screenplay";

export type EditorSelection = { start: number; end: number; text: string };

type ScreenplayEditorProps = {
  value: string;
  onChange: (value: string) => void;
  onSelectionChange: (selection: EditorSelection | null, caret: number) => void;
  textareaRef: RefObject<HTMLTextAreaElement | null>;
  readOnly?: boolean;
  view: "write" | "page";
  /** Select this range after the value updates. A new nonce re-applies the same range. */
  highlight?: { start: number; end: number; nonce: number } | null;
};

export function ScreenplayEditor({
  value,
  onChange,
  onSelectionChange,
  textareaRef,
  readOnly = false,
  view,
  highlight,
}: ScreenplayEditorProps) {
  const backdropRef = useRef<HTMLDivElement>(null);
  const lines = useMemo(() => value.split("\n"), [value]);
  const kinds = useMemo(() => classifyScreenplay(value), [value]);

  useLayoutEffect(() => {
    const textarea = textareaRef.current;
    if (!highlight || !textarea || view !== "write") return;
    textarea.focus();
    textarea.setSelectionRange(highlight.start, highlight.end);
    const before = value.slice(0, highlight.start).split("\n").length - 1;
    const lineHeight = parseFloat(getComputedStyle(textarea).lineHeight) || 24;
    textarea.scrollTop = Math.max(0, before * lineHeight - textarea.clientHeight / 3);
    // Applied once per nonce, not on every keystroke.
  }, [highlight?.nonce, view]);

  function syncScroll(event: SyntheticEvent<HTMLTextAreaElement>) {
    if (backdropRef.current) {
      backdropRef.current.scrollTop = event.currentTarget.scrollTop;
    }
  }

  function reportSelection(event: SyntheticEvent<HTMLTextAreaElement>) {
    const { selectionStart, selectionEnd, value: text } = event.currentTarget;
    onSelectionChange(
      selectionStart === selectionEnd
        ? null
        : {
            start: selectionStart,
            end: selectionEnd,
            text: text.slice(selectionStart, selectionEnd),
          },
      selectionEnd,
    );
  }

  if (view === "page") {
    return (
      <div className="screenplay-page" aria-label="Formatted script">
        {value.trim() === "" ? (
          <p className="screenplay-empty">Nothing written yet.</p>
        ) : (
          lines.map((line, index) =>
            kinds[index] === "blank" ? (
              <div className="sp-blank" key={index} />
            ) : (
              <p className={`sp-${kinds[index]}`} key={index}>
                {displayLine(line, kinds[index])}
              </p>
            ),
          )
        )}
      </div>
    );
  }

  return (
    <div className="screenplay-editor">
      <div className="screenplay-backdrop" ref={backdropRef} aria-hidden="true">
        {lines.map((line, index) => (
          <span className={`sp-line sp-line-${kinds[index]}`} key={index}>
            {line}
            {"\n"}
          </span>
        ))}
      </div>
      <textarea
        ref={textareaRef}
        className="screenplay-input"
        value={value}
        readOnly={readOnly}
        spellCheck
        aria-label="Script"
        placeholder={
          "INT. LOCATION - DAY\n\nAction lines describe what we see.\n\nCHARACTER\nDialogue goes here."
        }
        onChange={(event: ChangeEvent<HTMLTextAreaElement>) => onChange(event.target.value)}
        onScroll={syncScroll}
        onSelect={reportSelection}
      />
    </div>
  );
}
