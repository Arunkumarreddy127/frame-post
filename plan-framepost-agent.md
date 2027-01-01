# Plan: Framepost Agent

Status: Phases 1–6 implemented behind `FRAMEPOST_AGENT_ENABLED` (default off). Not done: one real image and video run with live providers, and Phase 7 (load testing, gradual enablement, making the agent the default). The "Current state" section below describes the code before this work.

A production-grade agent in the existing chat panel, as easy to use as GitHub Copilot: ask in plain language, watch it work, step in when needed. It can create productions and generate images and videos inside them.

Example: "Create a production for a coffee launch with 3 images and a short video."

## Current state (checked against code)

| Area | Behavior today |
|---|---|
| Live chat path | `ChatController` → `ChatService.streamMessage` / `editMessageAndStream` / `retryAssistantResponse` → `streamAssistantResponse` → `OpenAiClient.streamResponse` |
| Tool loop | `OpenAiClient.streamResponse` loops over tool calls, up to `MAX_TOOL_CONTINUATIONS = 5` |
| Tools | Only the three instruction-file tools, hardcoded in `OpenAiClient` |
| Run lifetime | Tied to the browser's SSE connection, with a 130-second stream timeout |
| Attachments | Images and PDF text from chat messages are sent to the model |
| Tool activity | The live loop sends no tool activity events |
| Approval pattern | Instruction proposals are sent as `instruction_proposal` events and held only in `ChatPanel` state (not persisted) |
| Productions | `ProductionService` supports create, update, delete and add/remove of **existing** generations. Page-scoped or global |
| Image generation | `ImageGenerationService.generate` is synchronous and saves the record only when finished |
| Video generation | `RunningHubGenerationService.start` returns a `PROCESSING` record; completion arrives by webhook or polling |
| Workflows | Run only inside a page (`GenerationService.startWorkflow`) |
| Estimates | `GenerationService` returns USD; `GenerationController.toCredits` applies markup and conversion |
| Billing | `GenerationBillingService.begin` reserves credits at submit and returns 402 when the balance is too low |

### Unused agent path (removed in Phase 1)

No controller reaches this code. Phase 1 deletes it, so the new engine can take its names and the `agent_events` collection.

| Remove | Also update |
|---|---|
| `chat/agent/*`, including `AgentLoopClient` | Imports in `ChatService` |
| `AgentResponseService`, `InstructionToolHandler` | `ChatService` constructor, `InstructionToolHandlerTest` (delete) |
| `ChatService.streamAgentResponse` and helpers used only by it | `ChatServiceTest` mocks |
| The `agentLoopClient` bean | `ChatConfiguration` |

Keep everything the live path uses, including `handleToolCall` and the proposal types. Drop any existing `agent_events` documents; their schema is not carried over.

## Decisions

| Question | Decision |
|---|---|
| Engine | New dedicated agent engine that replaces the live chat loop once it reaches parity |
| Approval modes | Both: **Ask each time** (default) and **Plan with budget** |
| Existing code | Only the unused agent path is removed. Live chat stays as the fallback |
| `chat/agent/AgentLoopClient` | Deleted and replaced by the new engine |
| Messages | The agent saves user and assistant messages as normal `ChatMessage` records, so live chat can continue any conversation |
| Creating a production or adding an item | No approval (free and reversible) |
| Delete or rename productions or generations | Not offered to the agent |
| Video in global (no page) chat | Not available; the agent asks the user to open a page |
| Chained work (image, then animate it) | Each paid step runs after its input exists |
| Model and settings | The agent proposes defaults; the user can edit them on the card |
| Messages during a run | Steer by default, queue as an option (as in Copilot) |
| Chat model charging | After each model call; no further calls once credits run out |
| Backend instances | Design for several |
| Enabling the agent | Environment settings act as the policy: allowlist during rollout, then on for all users with per-user exclusion. No admin UI for enablement |
| Run limits | Configurable in the admin frontend |
| Retention | Messages, transcripts and actions are kept until the conversation is deleted. Replay events expire 30 days after the run ends |
| Background runs | Approved for runs a user starts. Scheduled and unattended runs stay out of scope |

## Scope

In: the agent engine, production tools, image and video generation, approvals, status in chat.

Out: publishing, scheduling, analytics, comments, dashboards, Instagram, new upload features, browser upscaling from chat, unattended or recurring agent runs.

## Experience

| Behavior | Description |
|---|---|
| Visible work | Streaming reply, current step, task checklist |
| Control | Stop at any time; steer or queue a message while it works |
| Durable | Closing the tab or reloading does not stop a run |
| Safe | Approval cards, credit budget, clear costs |
| Helpful | Asks questions with clickable choices when unsure |
| Context aware | Knows the current page, open production and selected media |
| Forgiving | Failed steps explain why and can be retried without double charges |

## Architecture

```
ChatPanel ──HTTP──> Run API ──> agent_runs (MongoDB) <── Runner (claims runs)
    ^                                                        │
    └──── SSE (replay from last event) ◄── agent_events ◄── Engine ──> OpenAI
                                                             │
                                                        Tool registry ──> domain services
```

The browser only watches a run. It never owns it.

New package `com.example.framepost.agent`:

| Part | Responsibility |
|---|---|
| `AgentEngine` | Model call, stream parsing, tool dispatch, limits |
| `AgentRunner` | Claims runs, heartbeats, resumes, recovers |
| `AgentRunService` | Start, cancel, follow-up, approve, answer |
| `AgentTool`, `AgentToolRegistry` | One class per tool |
| `ApprovalPolicy` | The only place that decides if a paid tool may run |
| `AgentEventStream` | Saves events and serves SSE with replay |

## Runs

```
QUEUED → RUNNING → COMPLETED | FAILED | CANCELLED
RUNNING ⇄ WAITING_APPROVAL | WAITING_INPUT | WAITING_GENERATION
```

- A waiting run holds no thread. An approval, answer or finished generation queues it again.
- The runner claims a run with an atomic conditional update and a lease, renewed by heartbeat. MongoDB is standalone with no transactions.
- An expired lease returns the run to `QUEUED`. Completed tool calls are never repeated.
- A crash can happen after a tool succeeds but before its result is saved. Every write must be safe to repeat: `create_production` uses an id assigned with the tool call, and adding an existing item counts as success.
- The full model transcript (messages, tool calls, tool results) is saved, so a run can resume without relying on OpenAI keeping it. Check the OpenAI requirements for replaying reasoning items.
- One active run per conversation; at most 2 per user.

### Messages during a run

| Action | Behavior |
|---|---|
| Steer (default) | Joins the current run and is read before the next model call. If the run ends first, it moves to the queue |
| Queue | Waits and starts a new run after the current one ends |
| Stop | Cancels the run and drops the queue |
| Stop and send | Cancels the run and starts a new one with the message |

A steering message while the run is waiting:

| Waiting for | Effect |
|---|---|
| Approval or budget | Rejects everything pending and gives the message to the model as the reason |
| Question | Is the answer |
| Generation | Queues the run immediately; the generation continues |

### Collections

| Collection | Holds |
|---|---|
| `agent_runs` | Owner, scope, conversation, model, status, mode, budget, plan checklist, usage, lease |
| `agent_events` (new schema, replaces the unused one) | Ordered events per run for replay |
| `agent_actions` | Paid or approval-gated calls: tool, arguments, estimate, status, generation id |

Transcripts and actions last as long as their conversation. Replay events expire 30 days after the run ends, once the final messages are saved.

## Tools

Each tool owns its name, description, input schema, availability, risk (`READ`, `WRITE`, `PAID`), `prepare` (validate and estimate) and `execute`. Adding a tool does not change the engine.

| Tool | Approval | Uses |
|---|---|---|
| `list_productions`, `get_production` | No | `ProductionService` |
| `create_production` | No | `ProductionService.create` |
| `add_to_production` | No | `ProductionService.addItem` |
| `list_generation_options` | No | `GenerationService.catalog`, filtered to enabled and configured providers |
| `get_generation` | No | `GenerationService.get` |
| `generate_image` | Per approval mode | `ImageGenerationService.generate` |
| `generate_video` | Per approval mode | `RunningHubGenerationService.start` |
| `ask_user`, `update_plan`, `request_budget` | These pause or inform; they spend nothing | Run state |
| Read, update, create instruction files | Update and create use today's proposal cards | `InstructionService` |

Rules:
- Production membership changes are atomic MongoDB updates. Today `addItem` reads and overwrites the whole list, so parallel additions can lose items.
- No tool accepts a user id or page id.
- Every id from the model is loaded through the existing ownership checks.
- `prepare` validates against the generation definition before anything is saved, so the model can correct its own mistakes.
- No tool approves an action.
- Unknown tools, invalid arguments and tool exceptions are returned to the model as results, with no internal details.
- Tool results are compact; full workflow inputs are returned only for the chosen workflow.

## Paid actions

`agent_actions` fields:

```
id, runId, userId, pageId, conversationId, toolName, toolCallId,
status: PENDING → EXECUTING → SUCCEEDED | FAILED
        PENDING → REJECTED | CANCELLED | EXPIRED
workflowKey, instanceType, params, inputKeys, productionId,
estimatedCredits, generationId, error, createdAt, updatedAt, expiresAt (24h)
```

`generationId` is assigned when the action is created.

### Execution

1. Check user, scope, conversation and run.
2. Re-estimate. If the price is now higher than approved, ask again.
3. Atomically change `PENDING` → `EXECUTING`. A second click gets the current state and starts nothing.
4. Call the tool's `execute` with the stored `generationId`:
   - `ImageGenerationService.generate` and `RunningHubGenerationService.start` gain an optional caller-supplied id.
   - Images run in the background.
   - Video uses the existing asynchronous start.
5. Billing is unchanged: `begin` reserves, `complete` or `fail` settles. On 402 the action returns to `PENDING` with the message.
6. Add to the production: video immediately (the record exists), image after success.
7. Mark `SUCCEEDED` or `FAILED` when the generation finishes, and queue the run again.

Waking a run: finishing a generation (webhook, poller or image task) notifies the agent through a listener. A scheduled check of `WAITING_GENERATION` runs is the backup.

Recovery: a scheduled job reconciles stale `EXECUTING` actions against `content_generations`. If the generation is missing after the reservation timeout, mark `FAILED`; the existing billing reconciler releases the credits. Never restart a paid call automatically.

Video after a restart: polling is held only in memory and is not resumed at startup. Without a webhook, the record stays `PROCESSING` even after billing refunds it. Add a job that re-checks `PROCESSING` video generations with RunningHub (a status check only, never a new submission).

## Conversation context

- The prompt includes the scope (page or global), open production, and recent actions with statuses and generation ids, so "add that one" and "animate the second image" work.
- The client sends the open `productionId` with each run; the server verifies ownership.
- Production names, descriptions and other stored text are marked as data, not instructions.

## Edit, retry, delete

- Editing or retrying a message cancels the related run and its `PENDING` actions.
- Executed actions and their results are never undone.
- Deleting a conversation deletes its runs, events and actions, not the generations.

## Approval modes

The user picks the mode in the composer. It is fixed for the length of a run.

### Ask each time (default)
Every paid call shows a card with prompt, settings, estimated credits and balance. The run waits for **Approve**, **Edit** or **Reject**. Reject takes optional instructions ("tell the agent what to change"), which are returned to the model.

### Plan with budget
1. The agent calls `request_budget` with its steps, per-step estimates and total.
2. The user approves a maximum number of credits (editable).
3. Paid calls then run without further clicks while they fit.

Server rules, enforced by `ApprovalPolicy` and never by the prompt:
- Each call atomically reserves its estimate from the remaining budget before it starts.
- A failed generation returns its amount to the budget.
- Asks again when a call exceeds the remaining budget, uses a tool or workflow not in the approved plan, or has no price.
- The budget belongs to one run, cannot be raised by the model and expires after 24 hours.
- The budget covers generations. Chat model usage is billed separately and shown separately.
- Actual cost can exceed an estimate (existing billing behavior). The run stops spending once the actual total reaches the budget, and the card shows the overrun.

## Engine limits

Admins set these in the admin frontend. All are enforced by the server.

| Limit | Default | Allowed range |
|---|---|---|
| Model steps per run | 30 | 1–100 |
| Active time per run (excluding waiting) | 10 minutes | 1–60 minutes |
| Tokens per run | Unset until real runs are measured | 10,000–5,000,000 |
| Paid calls per run | 10 | 0–50 (0 blocks generation) |
| Retries for temporary provider errors | 2, with backoff; never for paid calls | 0–5 |
| Active runs per user | 2 | 1–10 |

### Admin settings

- Value used: the admin setting, otherwise the environment default. "Reset to default" removes the admin setting.
- Stored in an `agent_settings` collection with who changed it and when.
- `GET` and `PUT /api/admin/agent-limits`, behind the admin session check, following `AdminMarkupController`. The server rejects values outside the allowed range.
- A page in `admin-frontend` shows each limit, its default, its range and the last change.
- Per-run limits are copied onto the run when it starts, so a change affects new runs only. Active runs per user is checked when starting a run.
- Values are read from MongoDB at run start, not cached in memory, so all instances see a change.

Reaching a limit ends the run with a summary of what was done and a **Continue** button.

Chat model usage is charged after each model call. When credits run out, the run makes no further model calls and says why. Generations already submitted continue.

## API

Global and `/pages/{pageId}` variants:

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/chats/{cid}/runs` | Start a run (message, attachments, mode, open production) |
| GET | `/api/chats/{cid}/runs/active` | Restore after reload |
| GET | `/api/runs/{runId}/events` | SSE, resumes from `Last-Event-ID` |
| POST | `/api/runs/{runId}/cancel` | Stop |
| POST | `/api/runs/{runId}/messages` | Send during a run: `steer` (default), `queue` or `stop_and_send` |
| POST | `/api/runs/{runId}/actions/{actionId}` | Approve, edit or reject |
| POST | `/api/runs/{runId}/budget` | Approve or reject a budget |
| POST | `/api/runs/{runId}/answers` | Answer a question |

Events: `run_status`, `delta`, `tool_started`, `tool_finished`, `plan_updated`, `approval_required`, `budget_requested`, `question`, `instruction_proposal`, `production_updated`, `usage`, `error`. Tool events carry a friendly label, not raw arguments or results.

Cancel stops the model stream and starts no new tools. Generations already submitted continue and are billed as normal unless the provider supports cancelling them.

## Frontend

- Same chat panel, with a mode selector.
- Components: step list, task checklist, approval card, budget card (spent and remaining), question choices, result previews, Stop and Continue.
- Composer stays usable during a run. Send steers; a menu offers Queue and Stop and send. Queued messages are shown and can be removed.
- Reconnects automatically and rebuilds the view from events.
- Indicator when a closed or background conversation needs attention.
- Keyboard and screen-reader accessible; card buttons disable while a request is in flight.
- `types.ts`, `chatApi.ts`: run and action types, events and endpoints.
- `ChatPanel.tsx`: render cards under their message and restore them on conversation open. New card components show prompt, settings, estimate, balance, status, result and a link to the production.
- `production_updated` refreshes open production pages.

## Production readiness

| Area | Requirement |
|---|---|
| No double charges | Generation id assigned before the call; idempotent approve; paid calls never auto-retried |
| Recovery | Lease expiry, reconciliation of stale actions, existing billing reconciler |
| Security | Ownership checks in every tool and endpoint; stored content treated as data; approval only from user endpoints |
| Abuse and cost | Per-user rate, concurrency and run limits; credit check before each model step |
| Observability | Run, step and tool logs with ids; metrics for success rate, latency, tokens, credits, approvals, stuck runs |
| Privacy | No keys or attachment content in logs; conversation deletion removes runs, events and actions |
| Operations | Feature flag per environment; per-user allowlist and exclusion; kill switch; graceful shutdown releases leases |
| Scaling | Works with several instances: leases for runs, event streams also poll MongoDB |
| Quality | Unit tests, real-MongoDB concurrency tests for claim and budget, and a fixed set of agent scenarios run before changing prompts or models |

## Testing

| Level | Cases |
|---|---|
| Engine and tools (`mvn test`) | Dispatch by name; duplicate names; unknown tool, invalid arguments and exceptions returned to the model; paid tools never execute without approval; limits; ownership and scope rejection |
| Runs and actions | Claim and lease recovery; concurrent approve starts once; budget overspend blocked; 402; price increase; expiry; cancel on edit/retry; provider failure refunds; steer, queue and message while waiting; out of credits mid-run |
| Regression | `ChatServiceTest`, `ProductionServiceTest`, `ImageGenerationServiceTest`, `RunningHubGenerationServiceTest` |
| Admin limits | Admin session required; out-of-range values rejected; reset restores the default; running runs keep their limits; `npm run build` in `admin-frontend` |
| Frontend (`npm test`, `npm run build`) | Event parsing; card states; restore after reload |
| Manual | One real image and one real video with live providers |

## Parity checklist (before replacing live chat)

- [ ] Images and PDF attachments reach the model.
- [ ] Instruction read, update and create, with cards.
- [ ] Global rules and page name, description and bio in the prompt.
- [ ] Instruction file selection matches live chat for send, edit and retry.
- [ ] Edit and retry, including cancelling related pending actions.
- [ ] Token usage, chat billing and partial charges on failure.
- [ ] Existing conversations open and continue.

## Phases

| Phase | Delivers | Exit criteria |
|---|---|---|
| 1. Engine | Remove unused agent path; runs, runner, events, registry, cancel, reconnect, minimal chat client | A run survives reload and server restart |
| 2. Parity | Checklist above, behind a flag | Same results as live chat on shared test cases |
| 3. Productions | Production tools, context, activity UI | Create and fill a production from chat |
| 4. Generations | Image and video, **Ask each time**, admin run limits page | Exactly one generation and charge per approval; an admin limit change applies to the next run |
| 5. Agent experience | Checklist, questions, follow-ups, **Plan with budget** | "3 images and a video" completes within an approved budget; overspend is blocked |
| 6. Media | Attachments and earlier outputs as inputs | "Make an image, then animate it" works |
| 7. Rollout | Load and failure tests, metrics, gradual enablement | Agent becomes default; live chat remains as fallback |

### Phase notes

- **1:** remove the unused path first, as its own change, with `mvn test` passing. The feature flag `FRAMEPOST_AGENT_ENABLED` defaults to off. The minimal client only starts, streams, reconnects and stops a run. Run limits come from environment defaults until the admin page ships in Phase 4.
- **3:** make production membership updates atomic.
- **4:** extract credit estimation from `GenerationController` into a service; video is page-only; add the `PROCESSING` video re-check job; check that productions display items still processing or failed.
- **4:** a message typed while an approval is pending rejects it; this ships with the cards, before general steering.
- **5:** "follow-ups" covers steer, queue and stop and send.
- **6:** earlier outputs use `LibraryFileResolver`. Chat attachments are not Library files, so they need a resolver that checks ownership and copies them as generation inputs.

## Risks

| Risk | Mitigation |
|---|---|
| Much larger than adding tools to live chat | Ship by phase behind a flag |
| Two chat paths drift during migration | Freeze new live chat features; shared test cases |
| Unwanted spend in budget mode | Server-side reservation, plan allowlist, caps, Ask each time as default |
| Runs stuck in a waiting state | Expiry and reconciliation |
| Higher model cost from long transcripts | Token limit, compact tool results, summarize old steps |
| Model picks an unsuitable workflow or settings | Clear catalog descriptions, server validation, editable card |
| Unpriced workflows reserve 0 credits | Show "no estimate available"; never covered by a budget |
| Server restart during image generation | Recovery job and billing reconciler; no automatic restart |

## Before building

- Record the approved scope change on Confluence: background agent runs started by a user.
- Confirm the default values and ranges in the limits table. Set the token limit after Phase 2 measurements.
- After each phase, update the Confluence pages for architecture, API, data models, frontend and security, plus the Documentation Index.
