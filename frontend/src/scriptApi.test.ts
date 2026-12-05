import { afterEach, describe, expect, it, vi } from "vitest";
import {
  ApiError,
  parseScriptFrame,
  saveAssetMeta,
  saveScript,
} from "./scriptApi";

afterEach(() => {
  vi.unstubAllGlobals();
});

function stubFetch(status: number, body: unknown) {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(JSON.stringify(body), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

describe("scriptApi", () => {
  it("sends the base revision and turns blank idea fields into null", async () => {
    const fetchMock = stubFetch(200, { revision: 3 });

    await saveScript(
      "page-1",
      "creation-1",
      { logline: " ", tone: "Noir", targetLength: "", content: "INT. ROOM" },
      2,
      "Before AI insert",
    );

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toContain("/api/pages/page-1/creations/creation-1/script");
    expect(JSON.parse(init.body)).toEqual({
      logline: null,
      tone: "Noir",
      targetLength: null,
      content: "INT. ROOM",
      baseRevision: 2,
      versionLabel: "Before AI insert",
    });
  });

  it("raises an ApiError carrying the status on conflicts", async () => {
    stubFetch(409, { detail: "The script was changed elsewhere." });

    const error = await saveScript(
      undefined,
      "creation-1",
      { logline: "", tone: "", targetLength: "", content: "" },
      0,
    ).catch((caught: unknown) => caught);

    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).status).toBe(409);
    expect((error as ApiError).message).toBe("The script was changed elsewhere.");
  });

  it("saves asset notes against the item", async () => {
    const fetchMock = stubFetch(200, {});

    await saveAssetMeta(undefined, "creation-1", "item-1", {
      name: "Mira",
      kind: "CHARACTER",
      description: "",
      pinned: true,
    });

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toContain("/api/creations/creation-1/items/item-1/meta");
    expect(init.method).toBe("PUT");
    expect(JSON.parse(init.body)).toEqual({
      name: "Mira",
      kind: "CHARACTER",
      description: null,
      pinned: true,
    });
  });

  it("parses stream frames", () => {
    expect(parseScriptFrame('event: delta\ndata: {"text":"Hi"}')).toEqual({
      type: "delta",
      text: "Hi",
    });
    expect(parseScriptFrame('event: error\ndata: {"message":"Nope"}')).toEqual({
      type: "error",
      message: "Nope",
    });
    expect(parseScriptFrame("")).toBeNull();
    expect(parseScriptFrame('event: other\ndata: {}')).toBeNull();
  });
});
