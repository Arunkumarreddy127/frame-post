import { describe, expect, it } from "vitest";
import {
  classifyScreenplay,
  displayLine,
  insertBlock,
  replaceSelection,
  splitMessage,
} from "./screenplay";

describe("classifyScreenplay", () => {
  it("recognises scene headings, action, characters, dialogue and transitions", () => {
    const text = [
      "INT. KITCHEN - NIGHT",
      "",
      "MIRA stares at the cold tea.",
      "",
      "MIRA (V.O.)",
      "(quietly)",
      "It was never about the tea.",
      "More words.",
      "",
      "CUT TO:",
      "",
      "EXT. ROOF - DAWN",
    ].join("\n");

    expect(classifyScreenplay(text)).toEqual([
      "scene",
      "blank",
      "action",
      "blank",
      "character",
      "parenthetical",
      "dialogue",
      "dialogue",
      "blank",
      "transition",
      "blank",
      "scene",
    ]);
  });

  it("treats an uppercase line with nothing under it as action, not a character", () => {
    expect(classifyScreenplay("MIRA")).toEqual(["action"]);
    expect(classifyScreenplay("RUN\n\nHe runs.")).toEqual(["action", "blank", "action"]);
  });

  it("supports forced elements", () => {
    expect(classifyScreenplay(".the attic\n\n@mira\nHello\n\n> FADE OUT.\n\n!INT. not a heading")).toEqual([
      "scene",
      "blank",
      "character",
      "dialogue",
      "blank",
      "transition",
      "blank",
      "action",
    ]);
  });

  it("does not treat a heading-like word inside a paragraph as a scene", () => {
    expect(classifyScreenplay("She walks.\nINT. is not here")).toEqual(["action", "action"]);
  });

  it("strips forced markers for display", () => {
    expect(displayLine(".the attic", "scene")).toBe("the attic");
    expect(displayLine("@mira", "character")).toBe("mira");
    expect(displayLine("> FADE OUT.", "transition")).toBe("FADE OUT.");
    expect(displayLine("!INT. x", "action")).toBe("INT. x");
    expect(displayLine("plain", "action")).toBe("plain");
  });
});

describe("splitMessage", () => {
  it("separates prose from screenplay blocks", () => {
    const parts = splitMessage(
      "Here is a draft:\n\n```screenplay\nINT. ROOM - DAY\n\nMIRA waits.\n```\n\nWant it darker?",
    );

    expect(parts).toEqual([
      { type: "text", text: "Here is a draft:\n\n" },
      { type: "screenplay", text: "INT. ROOM - DAY\n\nMIRA waits.", complete: true },
      { type: "text", text: "\n\nWant it darker?" },
    ]);
  });

  it("marks a block that is still streaming as incomplete", () => {
    const parts = splitMessage("Draft:\n```screenplay\nINT. ROOM");

    expect(parts[1]).toEqual({ type: "screenplay", text: "INT. ROOM", complete: false });
  });

  it("leaves messages without blocks as text", () => {
    expect(splitMessage("Just talking.")).toEqual([{ type: "text", text: "Just talking." }]);
  });
});

describe("insertBlock", () => {
  it("separates the block from surrounding text with blank lines", () => {
    const result = insertBlock("INT. A - DAY\nHello\nWorld", 13, "NEW");

    expect(result.content).toBe("INT. A - DAY\n\nNEW\n\nHello\nWorld");
    expect(result.content.slice(result.selection.start, result.selection.end)).toBe("NEW");
  });

  it("does not add padding at the edges or where blank lines already exist", () => {
    expect(insertBlock("", 0, "NEW").content).toBe("NEW");
    expect(insertBlock("A\n\nB", 3, "NEW").content).toBe("A\n\nNEW\n\nB");
    expect(insertBlock("A", 99, "NEW").content).toBe("A\n\nNEW");
  });
});

describe("replaceSelection", () => {
  it("replaces the selected range", () => {
    const result = replaceSelection("one two three", { start: 4, end: 7, text: "two" }, "2");

    expect(result?.content).toBe("one 2 three");
    expect(result?.selection).toEqual({ start: 4, end: 5 });
  });

  it("finds the text again if it moved, and gives up if it is gone", () => {
    expect(replaceSelection("xx one two", { start: 4, end: 7, text: "two" }, "2")?.content).toBe("xx one 2");
    expect(replaceSelection("nothing", { start: 0, end: 3, text: "two" }, "2")).toBeNull();
  });
});
