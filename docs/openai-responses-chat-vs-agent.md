# OpenAI Responses API: Chat vs Agent Loop (Framepost)

A plain-language explainer. Verified against the code; if they disagree, trust the code.

## The analogy
OpenAI is a very smart consultant in another office. Framepost is your assistant who phones them.
- The **Responses API** is the phone line (`https://api.openai.com/v1/responses`).
- Each call carries: which model to ask, standing orders (developer instructions), the conversation so far, and a menu of "tools" the consultant may ask us to use.
- The answer comes back **streaming**, word by word, like live typing.

## A. Chat (`OpenAiClient.streamResponse`, used by `ChatService`)
Files: `chat/OpenAiClient.java`, `chat/ChatService.java`, `chat/ChatController.java`
1. The user sends a message to `POST /api/chats/{id}/messages/stream` (or the `/pages/{pageId}/...` version).
2. `ChatService` saves it and builds the context (history; attached images become base64, PDFs become extracted text).
3. Standing orders (`developerInstructions`) = global rules + page info (name/bio) + a list of the user's instruction files (titles only, not contents).
4. `OpenAiClient` calls the Responses API with `stream: true`.
5. Words are pushed to the browser live as Server-Sent Events (`delta`, `usage`, `complete`, `error`).
6. If instruction files are selected, three tools are offered: `read_instruction_file`, `update_instruction_file`, `create_instruction_file`. When the AI asks to read a file, Framepost returns the content and calls OpenAI again using `previous_response_id` plus a `function_call_output`.
7. Update/create are only **proposals**; the user must approve before anything is saved.
8. Hard cap: 5 tool follow-ups (`MAX_TOOL_CONTINUATIONS`), otherwise an error.
9. Finish: save the assistant message, total tokens and cost (`OpenAiCostCalculator`), bill, send `complete`. On failure, save a FAILED message "Unable to complete the response."

Summary: a short, bounded conversation with a few optional file-lookup tools.

## B. Agent Loop (`AgentLoopClient.runAgent`, `AgentResponseService`)
Files: `chat/agent/*` (`AgentLoopClient`, `ToolRegistry`, `ToolDefinition`, `InstructionToolFactory`, `AgentLoopLimits`, `AgentLoopCallbacks`, `AgentEvent`, `SseEventBuilder`), `chat/AgentResponseService.java`, `ChatService.streamAgentResponse` / `executeAgentLoop`

Same phone line, but a general "think -> use a tool -> think again" loop:
1. Tools live in a `ToolRegistry` (a menu); any tool can be registered. Today it holds the same three instruction-file tools.
2. Loop: ask OpenAI. If it returns no tool calls, done. Otherwise run each requested tool, send results back (via `previous_response_id`), repeat.
3. Guard rails (`AgentLoopLimits.defaults()`): max **10 steps**, **120 s** timeout. A 100,000-token budget is declared but not enforced in the loop.
4. A failing tool does not crash the loop: the error text is handed back to the AI so it can adapt.
5. Each moment fires a callback: thinking, text delta, tool_call, tool_result, error. `AgentResponseService` saves each as an `AgentEvent` in MongoDB (a replayable record) and streams it live to the browser.
6. It runs on a virtual thread; if the browser disconnects, the thread is interrupted.
7. End: save the final assistant message, update usage, send `usage` and `complete` (with `agent_event_ids`).

## C. Key differences
| | Chat | Agent loop |
|---|---|---|
| Tool rounds | max 5 | max 10 + 120 s timeout |
| Tools | hard-coded 3 file tools | pluggable registry |
| Visibility | text only | records every thought/tool step as events |
| Tool failure | exception | fed back to the AI |
| Billing | `chargeBilling` | usage added to conversation; no `chargeBilling` call in `AgentResponseService` |
| Wired to API? | Yes (controller routes) | **No controller route calls it today.** `ChatService.streamAgentResponse` is public but unreferenced; the frontend only has event-parsing tests (`chatApi.test.ts`) |

## D. Function tools in plain words
OpenAI cannot see your database or files. A *function tool* is a menu item we hand OpenAI: "If you need something, ask for it by this name with these blanks filled in." OpenAI never runs anything itself; it only **asks**. Framepost decides whether to do it and reports back.

Each tool has a **name**, a plain-English **description** (how the AI decides when to use it) and a **parameter form** (JSON schema; `additionalProperties: false` means no extra fields).

Round trip (like ordering through a waiter):
1. Framepost sends the question and the tool menu.
2. OpenAI replies "I'd like `read_instruction_file` with `file_id=abc`" (stream event `response.output_item.done`, item type `function_call`, with a `call_id` ticket number).
3. Framepost validates, does the work, gets a result string.
4. Framepost sends `function_call_output` with the same `call_id` and `previous_response_id` (OpenAI recalls the earlier turn; history is not resent).
5. OpenAI continues: more tool requests, or the final answer.

| Tool | Kind | What it does | Safety |
|---|---|---|---|
| `read_instruction_file` (`file_id`) | read | Returns file name and content | Only files selected for this conversation, else error text |
| `update_instruction_file` | write (proposal only) | Records a proposed full replacement | Nothing saved until the user approves; max 20,000 chars (agent handler) |
| `create_instruction_file` | write (proposal only) | Records a proposed new file | Nothing saved until approved; name 1-100 chars |

The system prompt tells the AI to call read first, since it initially sees only file titles.

Where defined:
- Chat: hard-coded in `OpenAiClient.requestBody` (when `offerInstructionTool`), handled by `ChatService.handleToolCall` (emits an `instruction_proposal` SSE event).
- Agent: `InstructionToolFactory` builds `ToolDefinition`s (id, name, description, schema, `RiskLevel` READ/WRITE/DESTRUCTIVE) registered in `ToolRegistry`; handled by `InstructionToolHandler`.

## E. Things to know
- Parameter names differ between the paths. Chat: update = `file_id` + `content`, create = `name` + `content`. Agent: update = `file_id` + `proposed_content`, create = `file_name` + `content`. Each side is internally consistent, but the definitions are duplicated.
- `RiskLevel` exists but is not enforced anywhere.
- The agent loop's `maxTokens` limit is not enforced.
