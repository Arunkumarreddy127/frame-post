import { afterEach, describe, expect, it, vi } from "vitest";
import {
  editMessageAndStream,
  parseSseFrame,
  retryAssistantResponse,
  streamMessage,
} from "./chatApi";

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("parseSseFrame", () => {
  it("parses a response delta", () => {
    expect(parseSseFrame('event: delta\ndata: {"text":"Hello"}')).toEqual({
      type: "delta",
      text: "Hello",
    });
  });

  it("parses token usage", () => {
    expect(
      parseSseFrame(
        'event: usage\ndata: {"input_tokens":12,"output_tokens":3,"total_tokens":15,"cached_input_tokens":2,"credits_used":0.001}',
      ),
    ).toEqual({
      type: "usage",
      input_tokens: 12,
      output_tokens: 3,
      total_tokens: 15,
      cached_input_tokens: 2,
      credits_used: 0.001,
    });
  });

  it("parses completion and error events", () => {
    expect(parseSseFrame("event: complete\ndata: {}")).toEqual({
      type: "complete",
    });
    expect(
      parseSseFrame('event: error\ndata: {"message":"Rate limited"}'),
    ).toEqual({ type: "error", message: "Rate limited" });
  });

  it("parses an instruction proposal", () => {
    const proposal = {
      fileId: "f1",
      fileName: "Tone",
      currentContent: "old",
      proposedContent: "new",
    };
    expect(
      parseSseFrame(
        `event: instruction_proposal\ndata: ${JSON.stringify(proposal)}`,
      ),
    ).toEqual({ type: "instruction_proposal", proposal });
  });

  it("sends uploaded images and Library keys as multipart fields", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(
        new Response("event: complete\ndata: {}\n\n", {
          headers: { "Content-Type": "text/event-stream" },
        }),
      );
    vi.stubGlobal("fetch", fetchMock);
    const file = new File([new Uint8Array([1, 2, 3])], "reference.png", {
      type: "image/png",
    });

    await streamMessage(
      "conversation",
      "describe",
      "model",
      () => undefined,
      undefined,
      [file],
      ["outputs/key.png"],
    );

    const [requestUrl, request] = fetchMock.mock.calls[0];
    expect(requestUrl).toContain("/api/chats/conversation/messages/stream");
    expect(request.credentials).toBe("include");
    expect(request.headers).toBeUndefined();
    expect(request.body.get("content")).toBe("describe");
    expect(request.body.get("model")).toBe("model");
    expect(request.body.get("attachments")).toBe(file);
    expect(request.body.get("attachmentKeys")).toBe("outputs/key.png");
  });

  it("edits a user message and starts a replacement response", async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      new Response("event: complete\ndata: {}\n\n", {
        headers: { "Content-Type": "text/event-stream" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);
    const controller = new AbortController();

    await editMessageAndStream(
      "conversation",
      "message-id",
      "updated prompt",
      "model",
      () => undefined,
      "page-id",
      controller.signal,
    );

    const [requestUrl, request] = fetchMock.mock.calls[0];
    expect(requestUrl).toContain(
      "/api/pages/page-id/chats/conversation/messages/message-id/stream",
    );
    expect(request.method).toBe("PUT");
    expect(request.credentials).toBe("include");
    expect(request.signal).toBe(controller.signal);
    expect(JSON.parse(request.body)).toEqual({
      content: "updated prompt",
      model: "model",
    });
  });

  it("retries a failed assistant message with an abort signal", async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      new Response("event: complete\ndata: {}\n\n", {
        headers: { "Content-Type": "text/event-stream" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);
    const controller = new AbortController();

    await retryAssistantResponse(
      "conversation",
      "failed-message",
      () => undefined,
      undefined,
      controller.signal,
    );

    const [requestUrl, request] = fetchMock.mock.calls[0];
    expect(requestUrl).toContain(
      "/api/chats/conversation/messages/failed-message/retry",
    );
    expect(request.method).toBe("POST");
    expect(request.signal).toBe(controller.signal);
  });

  it("parses agent thinking events", () => {
    expect(parseSseFrame('event: thinking\ndata: {"text":"Let me analyze this..."}')).toEqual({
      type: "thinking",
      text: "Let me analyze this...",
    });
  });

  it("parses agent tool call events", () => {
    expect(
      parseSseFrame(
        'event: tool_call\ndata: {"call_id":"tc1","tool_name":"read_file","arguments":"{\\"path\\\":\\"/tmp/file.txt\\"}"}',
      ),
    ).toEqual({
      type: "tool_call",
      call_id: "tc1",
      tool_name: "read_file",
      arguments: '{"path":"/tmp/file.txt"}',
    });
  });

  it("parses agent tool result events", () => {
    expect(
      parseSseFrame(
        'event: tool_result\ndata: {"call_id":"tc1","result":"file contents here"}',
      ),
    ).toEqual({
      type: "tool_result",
      call_id: "tc1",
      result: "file contents here",
    });
  });

  it("ignores frames with missing event type or data", () => {
    expect(parseSseFrame("event: delta")).toBeNull();
    expect(parseSseFrame('data: {"text":"Hello"}')).toBeNull();
    expect(parseSseFrame("")).toBeNull();
    expect(parseSseFrame("   \n   ")).toBeNull();
  });
});

