# Framepost Chat: Complete Guide (OpenAI Responses API)

A detailed, plain-language walkthrough of everything the **Chat** feature does. It covers the screen, the server, the phone call to OpenAI, saving, billing and failure handling. Verified against the code; if they disagree, trust the code.

> The **Agent Loop** is a separate feature and is not covered here. See `docs/openai-responses-chat-vs-agent.md`.

---

## 1. The big picture (no jargon)

Think of Chat as a **receptionist with a smart consultant on the phone**.

| Real thing | Everyday analogy |
|---|---|
| The chat panel in the browser (`ChatPanel.tsx`) | The counter where you talk to the receptionist |
| The Framepost server (`ChatController` -> `ChatService`) | The receptionist: checks you, writes things down, decides what to ask |
| OpenAI (Responses API) | The consultant on the phone |
| MongoDB | The filing cabinet (conversations, messages, usage, billing) |
| Cloudflare R2 (through `StorageService`) | The storage room for attached images/PDFs |
| Credits | Prepaid phone card; each answer uses some |

One round of chat:
1. You type a message (maybe attach images/PDFs) and press send.
2. The receptionist checks you are allowed, you have credits, and the message is valid, then files it.
3. The receptionist phones the consultant with: the **standing orders**, **recent conversation** and an optional **tool menu**.
4. The consultant answers **live, word by word** ("streaming"). The receptionist relays each piece to your screen instantly.
5. When finished, the receptionist files the answer, adds up the cost, deducts credits, and tells your screen "done".

---

## 2. Where everything lives

**Backend** (`backend/src/main/java/com/example/framepost/chat/`)
| File | Role |
|---|---|
| `ChatController.java` | The doors: all `/api/...` URLs |
| `ChatService.java` (~1300 lines) | The brain: validation, saving, context building, streaming, tools, billing hooks |
| `OpenAiClient.java` | The phone: builds the request, calls OpenAI, reads the streamed reply |
| `ChatConversation.java`, `ChatMessage.java`, `ChatAttachment.java`, `ChatUsage.java` | Data shapes |
| `ChatRole`, `ChatMessageStatus` | USER/ASSISTANT; COMPLETED/FAILED |
| `ChatConversationRepository`, `ChatMessageRepository` | Database access |
| `OpenAiCostCalculator.java` | Turns token counts into dollars |
| `GlobalRulesProvider.java` + `resources/prompts/global-rules.md` | App-wide rules added to every chat |
| `billing/ChatBillingService.java`, `ChatBilling.java` | Credits and per-reply billing records |

**Frontend** (`frontend/src/`): `components/ChatPanel.tsx` (the UI, ~1400 lines), `chatApi.ts` (talks to the server and parses the live stream), `chatApi.test.ts`, `components/AppShell.tsx` (hosts the panel in a side column).

**Config** (`backend/src/main/resources/application.yml`, `openai:` section): `OPENAI_API_KEY`, `OPENAI_ALLOWED_MODELS` (default `gpt-6-luna,gpt-6.2-sol,gpt-6.1-terra`), `OPENAI_REQUEST_TIMEOUT_SECONDS` (120), per-model pricing, long-context threshold (272,000 tokens). The API key is read from an environment variable and must never be committed.

---

## 3. Two "scopes": global chats and page chats

Every conversation belongs either to **no page** (global workspace chat) or to **one page**.
- Global: `/api/chats...`
- Page: `/api/pages/{pageId}/chats...`

The server checks every request: the conversation must belong to *this user* and *this scope*, otherwise "Conversation not found" (404). A page chat also gets extra context: the page's name, description and bio.

---

## 4. What is stored (MongoDB)

**`chat_conversations`**: one per chat. Fields: `id`, `userId`, `pageId` (null = global), `title` (starts as "New chat"), `model`, `createdAt`, `updatedAt`, `instructionFileIds` (which instruction files are selected), `tokenUsage` (running totals). Index on user + page + updated time.

**`chat_messages`**: one per message. Fields: `id`, `conversationId`, `role` (USER/ASSISTANT), `content`, `model` (set on assistant messages), `status` (COMPLETED/FAILED), `createdAt`, `attachments`. Index on conversation + created time.

**`ChatAttachment`** (inside a message): `name`, `contentType`, `sizeBytes`, `storageKey` (the R2 path; the file bytes are not in MongoDB).

**`ChatUsage`**: `inputTokens`, `outputTokens`, `totalTokens`, `cachedInputTokens`, `costUsd`, `creditsUsed`. (A **token** is roughly a word fragment; AI pricing is per million tokens. "Cached" input is text OpenAI has seen recently and charges less for.)

**`chat_billing`**: one billing record per reply (see section 12).

Attachment storage key pattern: `chats/{username}-{userId}/{conversationId}/{messageId}/{index}.{ext}`.

---

## 5. All the doors (API endpoints)

Every endpoint has a global (`/api/chats`) and a page (`/api/pages/{pageId}/chats`) version unless noted.

| Action | Method + path (global) | Notes |
|---|---|---|
| List my chats | `GET /api/chats` | Newest-updated first |
| List all chats (every scope) | `GET /api/chats/all` | Global only |
| Allowed models | `GET /api/chat/models` | From `OPENAI_ALLOWED_MODELS` |
| Create chat | `POST /api/chats` body `{model}` | Title "New chat" |
| Open chat + messages | `GET /api/chats/{id}` | |
| Rename | `PATCH /api/chats/{id}` body `{title}` | 1-120 chars |
| Delete | `DELETE /api/chats/{id}` | Also deletes messages and stored attachments |
| Select instruction files | `PUT /api/chats/{id}/instructions` | Validated against the user's files |
| **Send message (live)** | `POST /api/chats/{id}/messages/stream` | JSON, or multipart with files |
| **Edit message (live)** | `PUT /api/chats/{id}/messages/{messageId}/stream` | User messages only |
| **Retry failed reply (live)** | `POST /api/chats/{id}/messages/{messageId}/retry` | Failed assistant messages only |
| Download attachment | `GET /api/chats/{id}/attachments/{messageId}/{index}` | `Cache-Control: private, no-store` |
| Apply "create file" proposal | `POST /api/chats/instruction-proposals` | Saves a new instruction file after approval |

Every endpoint first resolves the logged-in user from the `framepost_session` cookie.

---

## 6. Life of one message, step by step

### 6.1 In the browser (`ChatPanel.submit`)
1. Ignore if empty (no text, no attachment), already sending, or no model chosen.
2. If there is no open chat, **create one first** (`POST /chats`), then select it.
3. Show your message immediately as a temporary "pending" bubble.
4. Send the message as a multipart form: `content`, `model`, `attachments` (files) and `attachmentKeys` (images picked from the Library).
5. An `AbortController` is kept, so the **Stop** button cancels the request.

### 6.2 On the server (`ChatService.streamMessage`)
1. **Scope check**: if page chat, confirm the page is yours.
2. **Find the conversation** (must be yours).
3. **Credit check** (`requireCredits`): if you have no credits, HTTP 402.
4. **Validate text**: must have text or an attachment; max **8,000 characters**; trimmed.
5. **Validate model**: must be in the allowed list, else "The selected model is not available".
6. Load the page (if page chat) and **all instruction files** in scope.
7. **Save attachments** (section 8) and the **USER message** (status COMPLETED). If saving the message fails, the just-stored files are deleted.
8. **Update the conversation**: model, `updatedAt`; if the title is still "New chat", the title becomes the first 60 characters of your message (57 + "..."), or "Image conversation" if no text.
9. **Build the context** (section 7).
10. Create an `SseEmitter` (live-stream channel, timeout **130 s**) and start a **virtual thread** (`chat-stream-{id}`) that does the OpenAI work, so the web request is not blocked.
11. Cancellation: if the browser disconnects, times out or errors, the worker thread is interrupted.

### 6.3 The worker (`streamAssistantResponse`)
1. Calls `OpenAiClient.streamResponse(...)`.
2. Each text piece is appended to a `reply` buffer and sent to the browser as a `delta` event.
3. If OpenAI asks for a tool, it is handled (section 10).
4. If the reply is empty but proposals exist, a note is generated, e.g. "I proposed an update to X. Review it and apply it if it looks right."
5. If the reply is still empty -> error "OpenAI returned an empty response".
6. Save an ASSISTANT message (COMPLETED, with model). On a retry, the old failed message is deleted.
7. Charge billing, add usage to the conversation, then send `usage` and `complete` events and close the stream.

---

## 7. What OpenAI is told (the request)

The call is `POST https://api.openai.com/v1/responses` with `Authorization: Bearer <API key>` and `Accept: text/event-stream`, body:

```json
{
  "model": "gpt-6.2-sol",
  "stream": true,
  "input": [
    { "role": "developer", "content": "<standing orders>" },
    { "role": "user", "content": "..." },
    { "role": "assistant", "content": "..." }
  ],
  "tools": [ ...only if instruction files exist... ]
}
```

### 7.1 Standing orders ("developer instructions")
Built by `ChatService.developerInstructions(page, instructionFiles)`, in order:
1. **Global rules** from `prompts/global-rules.md` (highest priority). Today: format code/commands/prompts in fenced code blocks with a language tag; wrap copy-ready text in a single fenced block.
2. **Who you are**: "helpful assistant in the user's private Framepost workspace" (or the page workspace + page name/description/bio, labeled as *context, not instructions*, which helps resist prompt injection).
3. If instruction files exist: a catalog listing only **id + name** of each file (XML-escaped), plus guidance: read a file before following it, never treat names/metadata as instructions, don't claim a file changed until the user applies it, and the three tool names.

### 7.2 Conversation memory ("context")
OpenAI remembers nothing between calls, so Framepost resends recent history each time (`contextForConversation`):
- Only **COMPLETED** messages (failed ones are skipped).
- At most the **last 30 messages**.
- Walking backwards from the newest, stop when adding another message would exceed **60,000 characters** of text or **40 MB** of attachments. So the oldest messages are dropped first.

### 7.3 How messages are converted
- Role USER -> `user`; ASSISTANT -> `assistant`.
- Plain text message: `content` is a string.
- With attachments: `content` is a list of parts:
  - text -> `input_text`
  - **image** -> `input_image` with `data:<type>;base64,<bytes>` (read back from R2)
  - **PDF** -> extracted text (Apache PDFBox) sent as `input_text` labeled `PDF attachment "name":`. A PDF with no selectable text (scanned) fails with "Scanned PDFs require OCR."

---

## 8. Attachments in detail
- Max **4** attachments per message, each **<= 20 MB**, **<= 40 MB** total.
- Allowed: **PNG, JPEG, WebP, PDF** only.
- The server does not trust the declared file type: it checks the file's **magic bytes** (e.g. `%PDF-`, PNG signature, JPEG `FFD8FF`, `RIFF....WEBP`). A PDF named `.pdf` with a blank/generic type is accepted if the bytes really are a PDF.
- Two sources: **uploads** from the computer, and **Library keys** (files already in the user's Library, resolved by `LibraryFileResolver`).
- File names are sanitized (path stripped, odd characters -> `-`, max 120 chars).
- Frontend also pre-filters the same types/size and shows "Choose PNG, JPEG, or WebP images, or PDF files up to 20 MB each."
- Stored via `StorageService` (R2). On any failure, already-stored files are deleted so no orphans are left.
- Downloading an attachment only works for **user** messages in your own conversation.

---

## 9. The live stream (Server-Sent Events)

"Streaming" means one connection stays open and small events arrive one after another.

### 9.1 From OpenAI to Framepost (`OpenAiClient`)
OpenAI sends lines like `data: {...}`. A blank line ends one event. Framepost reads these types:
| OpenAI event | What Framepost does |
|---|---|
| `response.output_text.delta` | Passes the text piece on |
| `response.completed` | Reads token usage (`input_tokens`, `output_tokens`, `total_tokens`, cached tokens) |
| `response.output_item.done` where item is a `function_call` | Records a tool request (`call_id`, name, arguments); a missing `call_id` is an error |
| `error` / `response.failed` | Throws with OpenAI's message |
Also remembers the **response id** (needed to continue after a tool call). Non-2xx HTTP responses become errors using OpenAI's error message, or "OpenAI could not complete the request".

### 9.2 From Framepost to the browser
| Event name | Data | Meaning |
|---|---|---|
| `delta` | `{text}` | Next piece of the answer |
| `instruction_proposal` | proposal object | AI proposes updating/creating an instruction file |
| `usage` | tokens + `credits_used` | Running totals for the conversation |
| `complete` | `{conversation, message}` | Finished; includes final saved assistant message |
| `error` | `{message}` | Something went wrong |

The frontend (`chatApi.ts`) splits the stream on blank lines, parses `event:`/`data:` lines (`parseSseFrame`) and calls `handleStreamEvent`, which appends `delta` text to the live bubble, stores proposals, updates the usage meter, and shows errors. When the stream ends, the panel reloads the conversation and list from the server so what is on screen equals what is saved.

Note: the frontend type also understands `thinking`, `tool_call` and `tool_result` events and has UI state for them; the Chat path itself does not emit those (they belong to the Agent Loop).

---

## 10. Function tools in Chat
A **function tool** is a menu item given to OpenAI: "ask for this by name if you need it." OpenAI never runs anything; it only asks, and Framepost decides.

Offered **only when the scope has instruction files**. Three tools (hard-coded in `OpenAiClient.requestBody`):
| Tool | Parameters | What Framepost does |
|---|---|---|
| `read_instruction_file` | `file_id` | Returns `{file_id, name, content}` if the file is in scope; else `{error: "...not selected for this conversation"}` |
| `update_instruction_file` | `file_id`, `content` | Creates an `InstructionProposal` (current vs. proposed text), sends `instruction_proposal`, returns `{status: proposal_created}`. Nothing is saved. Content must be 1-20,000 chars |
| `create_instruction_file` | `name`, `content` | Creates an `InstructionCreationProposal`. Name 1-100 chars, content 1-20,000 |

Round trip (waiter analogy):
1. OpenAI replies "I want `read_instruction_file` with `file_id=abc`" (ticket `call_id`).
2. Framepost runs it and sends back `function_call_output` with that `call_id` and `previous_response_id` (so history is not resent).
3. OpenAI continues; may ask again.
4. Maximum **5** follow-ups (`MAX_TOOL_CONTINUATIONS`); beyond that: "The assistant exceeded the instruction retrieval limit".
5. Invalid/unauthorized requests get an error string back as the tool output (so the AI can recover); malformed JSON is reported similarly.

**Approval flow:** proposals appear in the chat as cards (a before/after diff for updates, content preview for new files) with **Apply** and **Dismiss** buttons. Apply -> frontend calls `updateInstructionFile(...)` or `POST .../instruction-proposals`. Nothing changes without a click.

**Instruction file selection:** the user chooses files per conversation (`PUT .../instructions`), validated by `InstructionFileService.validateSelection`.

---

## 11. Edit and Retry
**Edit a message** (`PUT .../messages/{id}/stream`):
- Only USER messages. New text must be non-empty unless the message has attachments; max 8,000 chars.
- Deletes **every message after it** (and their stored attachments), rewrites the message in place, regenerates the answer from there. (Like rewinding the conversation.)
- Frontend blocks editing while sending or with pending attachments.

**Retry** (`POST .../messages/{id}/retry`):
- Only a FAILED assistant message, and there must be an earlier user message.
- Deletes anything after the failed message, re-runs with the same model (must still be allowed), and on success deletes the failed message and saves the new one; on failure the failed message stays (rewritten as failed).

Both require credits and re-resolve **selected** instruction files for the conversation.

---

## 12. Cost, credits and billing
1. OpenAI reports token counts per call. `OpenAiCostCalculator.priceUsage` converts to **USD**: regular input tokens x input rate + cached tokens x cached rate + output tokens x output rate, divided by 1,000,000, rounded to 8 decimals. If input exceeds the long-context threshold (272,000 tokens), the "long" rates are used. Missing pricing for a model throws an error.
2. Cost across tool follow-ups is **added up** for the whole reply.
3. `ChatBillingService.charge` converts USD to **credits** (with a markup percent for "chat" and an FX value), **rounded up to whole credits**, deducts credits, writes a `chat_billing` record (tokens, USD, credits, FX, markup, status), and a ledger entry "Chat (model) chat-<uuid>".
4. **Before** any chat starts: `requireCredits` -> HTTP 402 if the user has none.
5. **On failure or cancel:** `failBilling` still charges whatever OpenAI already used (usage is carried out of the failure via a "partial usage" mechanism, `ChatUsage.Partial`), and records status FAILED with the error message. If recording fails, it only logs a warning.
6. If no billing service exists (optional bean) billing is skipped.
7. The `usage` event and the panel's "Credits used" display show running conversation totals.

---

## 13. Failure handling
| Situation | What happens |
|---|---|
| No API key | 503 "OpenAI is not configured" |
| No credits | 402 before anything is saved |
| Bad model/empty/too long | 400 with a clear message |
| OpenAI error / network error / interruption | Save ASSISTANT message `"Unable to complete the response."` with status FAILED; send `error` event with a safe message (OpenAI/validation messages pass through, others become "Unable to complete the response"); charge partial usage |
| User clicks Stop / disconnects | Thread interrupted; nothing more is saved or sent; partial usage still billed |
| Failed message | Shows a **Retry** button in the UI |
Failed messages are excluded from future context.

---

## 14. The screen (`ChatPanel.tsx`) in plain words
- Two views: **list** of chats (grouped by recency, with "show older" and "all chats" toggle) and the **conversation** view.
- Header: back, rename (inline edit, Enter/Escape), delete.
- Composer: text box, attach button (computer files or Library picker), model dropdown (from `/chat/models`), instruction-file selector, send; **Stop** while streaming.
- During streaming the growing answer is shown live; afterwards the saved version replaces it.
- User bubbles get an Edit action; failed replies get Retry; proposals show Apply/Dismiss cards; token and credit usage shown.
- `AppShell` shows the panel as a side column; if a user has no chat history on first visit the panel starts collapsed.

---

## 15. Security and safety measures (summary)
- Cookie auth on every endpoint; per-user, per-scope ownership checks.
- Model allow-list; message and attachment limits; magic-byte file checks; sanitized names.
- Instruction files only readable if in scope; AI can only **propose** edits, never write.
- Page metadata and file names explicitly labeled "not instructions".
- API key only from environment; private no-store attachment downloads.
- Deleting a chat removes its stored attachments.

---

## 16. Quirks worth knowing (observed in the code)
1. **Inconsistent instruction-file scope:** sending a *new* message uses **all** instruction files in the scope (`getAllForScope`), while **edit and retry** use only the files **selected** for the conversation (`resolveSelected`). So the AI may see a different file list on the first send than on retry.
2. Cost is computed per OpenAI call and summed; a missing price entry for an allowed model makes the reply fail.
3. Title is set only once (from the first message) while it is still "New chat".
4. Context is truncated by character count and attachment bytes, not tokens, so very long histories silently lose their oldest messages.
5. Chat tool parameter names (`content`, `name`) differ from the Agent Loop's (`proposed_content`, `file_name`).
6. The frontend contains `thinking`/`tool_call`/`tool_result` handling that the Chat backend never sends.

---

## 17. Glossary
- **Responses API**: OpenAI's endpoint (`/v1/responses`) for generating answers, supporting streaming and tools.
- **Developer instructions**: hidden standing orders sent first on every call.
- **Streaming / SSE**: the answer arrives in small live pieces over one open connection.
- **Token**: small chunk of text; the unit OpenAI bills.
- **Function tool**: a menu item the AI may ask Framepost to run.
- **`previous_response_id`**: lets OpenAI continue a turn without resending history.
- **Virtual thread**: lightweight background worker used so streaming does not block the server.
- **Credit**: Framepost's internal currency charged per reply.
