export type LineKind =
  | "blank"
  | "scene"
  | "action"
  | "character"
  | "parenthetical"
  | "dialogue"
  | "transition";

export type MessagePart =
  | { type: "text"; text: string }
  | { type: "screenplay"; text: string; complete: boolean };

const SCENE_HEADING = /^(INT|EXT|EST|INT\.?\/EXT|EXT\.?\/INT|I\/E)[. ]/i;
const FENCE = /```screenplay[^\S\r\n]*\r?\n([\s\S]*?)(?:\r?\n```|$)/g;

function isUppercase(text: string) {
  return /[A-Z]/.test(text) && text === text.toUpperCase();
}

function isCharacterCue(line: string) {
  const withoutExtension = line.replace(/\s*\([^)]*\)\s*$/, "").trim();
  return withoutExtension.length > 0 && isUppercase(withoutExtension);
}

/** Classifies each line of Fountain-style screenplay text so it can be styled. */
export function classifyScreenplay(text: string): LineKind[] {
  const lines = text.split("\n");
  const kinds: LineKind[] = [];
  let inDialogue = false;
  for (let index = 0; index < lines.length; index++) {
    const line = lines[index].replace(/\r$/, "");
    const trimmed = line.trim();
    const previousBlank = index === 0 || lines[index - 1].trim() === "";
    const nextBlank = index === lines.length - 1 || lines[index + 1].trim() === "";

    if (trimmed === "") {
      inDialogue = false;
      kinds.push("blank");
    } else if (inDialogue) {
      kinds.push(/^\(.*\)$/.test(trimmed) ? "parenthetical" : "dialogue");
    } else if (trimmed.startsWith("!")) {
      kinds.push("action");
    } else if (trimmed.startsWith(".") && !trimmed.startsWith("..")) {
      kinds.push("scene");
    } else if (previousBlank && SCENE_HEADING.test(trimmed)) {
      kinds.push("scene");
    } else if (trimmed.startsWith(">") && !trimmed.endsWith("<")) {
      kinds.push("transition");
    } else if (previousBlank && nextBlank && isUppercase(trimmed) && trimmed.endsWith("TO:")) {
      kinds.push("transition");
    } else if (
      previousBlank &&
      !nextBlank &&
      (trimmed.startsWith("@") || isCharacterCue(trimmed))
    ) {
      kinds.push("character");
      inDialogue = true;
    } else {
      kinds.push("action");
    }
  }
  return kinds;
}

/** Removes Fountain's forced-element markers for display. */
export function displayLine(line: string, kind: LineKind) {
  if (kind === "scene" && line.trim().startsWith(".") && !line.trim().startsWith("..")) {
    return line.trim().slice(1);
  }
  if (kind === "character" && line.trim().startsWith("@")) return line.trim().slice(1);
  if (kind === "transition" && line.trim().startsWith(">")) return line.trim().slice(1).trim();
  if (kind === "action" && line.trim().startsWith("!")) return line.trim().slice(1);
  return line;
}

/** Splits an assistant message into prose and screenplay blocks the user can insert. */
export function splitMessage(content: string): MessagePart[] {
  const parts: MessagePart[] = [];
  let cursor = 0;
  for (const match of content.matchAll(FENCE)) {
    const start = match.index ?? 0;
    if (start > cursor) parts.push({ type: "text", text: content.slice(cursor, start) });
    const closed = /\r?\n```$/.test(match[0]);
    parts.push({ type: "screenplay", text: match[1].replace(/\s+$/, ""), complete: closed });
    cursor = start + match[0].length;
  }
  if (cursor < content.length) parts.push({ type: "text", text: content.slice(cursor) });
  return parts.filter((part) => part.type === "screenplay" || part.text.trim() !== "");
}

/** Inserts a block at a position, keeping a blank line between it and its neighbours. */
export function insertBlock(content: string, position: number, block: string) {
  const at = Math.max(0, Math.min(position, content.length));
  const before = content.slice(0, at);
  const after = content.slice(at);
  const prefix = before === "" || before.endsWith("\n\n") ? "" : before.endsWith("\n") ? "\n" : "\n\n";
  const suffix = after === "" ? "" : after.startsWith("\n\n") ? "" : after.startsWith("\n") ? "\n" : "\n\n";
  const inserted = prefix + block + suffix;
  const start = before.length + prefix.length;
  return {
    content: before + inserted + after,
    selection: { start, end: start + block.length },
  };
}

/** Replaces the selected text. The range is re-found by its text if the script moved. */
export function replaceSelection(
  content: string,
  selection: { start: number; end: number; text: string },
  replacement: string,
) {
  let start = selection.start;
  if (content.slice(start, selection.end) !== selection.text) {
    start = content.indexOf(selection.text);
    if (start < 0) return null;
  }
  const end = start + selection.text.length;
  return {
    content: content.slice(0, start) + replacement + content.slice(end),
    selection: { start, end: start + replacement.length },
  };
}
