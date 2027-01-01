import { afterEach, describe, expect, it, vi } from "vitest";
import { applyDelta, decideAction, parseRunFrame } from "./agentApi";

afterEach(() => vi.unstubAllGlobals());

describe("agentApi", () => {
  it("parses run events with their sequence and ignores pings", () => {
    expect(
      parseRunFrame('id:7\nevent:run_status\ndata:{"status":"RUNNING"}'),
    ).toEqual({
      type: "run_status",
      sequence: 7,
      data: { status: "RUNNING" },
    });
    expect(parseRunFrame(":ping")).toBeNull();
  });

  it("does not duplicate replayed text and detects gaps", () => {
    expect(applyDelta("Hello", { delta: " there", offset: 5 })).toBe(
      "Hello there",
    );
    expect(applyDelta("Hello there", { delta: " there", offset: 5 })).toBe(
      "Hello there",
    );
    expect(applyDelta("Hello", { delta: "!", offset: 9 })).toBeNull();
    // The reply restarts after the user steers the run.
    expect(applyDelta("", { delta: "New", offset: 0 })).toBe("New");
  });

  it("sends a decision for the call id within the action id", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response("{}"));
    vi.stubGlobal("fetch", fetchMock);

    await decideAction("run", "run:call_1", "reject", { instructions: "no" });

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toContain("/api/runs/run/actions/call_1");
    expect(JSON.parse(init.body)).toEqual({
      decision: "reject",
      instructions: "no",
    });
  });
});
