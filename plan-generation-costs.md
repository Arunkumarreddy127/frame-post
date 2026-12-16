# Cost per generation type – plain-English guide + code paths

Status: research only, no repository changes. (Real dollar prices live in MongoDB, set by admins, so none are quoted here.)

## Money basics (everyone)
- Users hold **credits**. Rate: `credits-per-inr=16`, `inr-per-usd=90` → **1 USD = 1,440 credits** (application.yml `framepost.billing`, env-overridable).
- `CreditConversion.creditsForUsd` always **rounds up** to whole credits.
- Lifecycle: **estimate** (shown before) → **reserve** credits at submit (402 if balance too low) → **settle** to real cost on success → **refund** on failure. A background job settles/refunds stuck reservations after 120 min.

## Four cost types
| # | Type | What decides the price | Estimate before | Final charge |
|---|---|---|---|---|
| 1 | **GPT Image** (OpenAI, image) | Admin catalogue `gpt-image`: model × size × quality × has-reference-image, **× number of images (1–4)** | Catalogue price | OpenAI's real token usage × rate card (text-in, image-in, cached, output per million tokens, in application.yml) |
| 2 | **RunningHub videos**: Minimax H3 FF image→video, Minimax H3 multi-image ref2v | Catalogue per workflow: GPU tier (default/plus/ultra) × duration (3–15 s) × longest side × aspect ratio | Exact match, else relaxed: duration+resolution → resolution → duration → any priced row | RunningHub's reported `consumeMoney`; if none reported, the reservation stands |
| 3 | **RunningHub image**: Qwen Image 2.1 | Catalogue: GPU tier × longest side × aspect ratio (1 image per run) | Same matching | Same as #2 |
| 4 | **Video upscale**: SeedVR2 | Catalogue: GPU tier × target resolution (1080/1440/2160) | Same matching | Same as #2 |
| 5 | **Chat** (not a "generation" but billed) | OpenAI tokens (input, cached, output; higher rate for long prompts) × per-model rates in application.yml | none; only needs >0 balance | Actual tokens, rounded up; failed/cancelled replies charged for tokens already used |

Gotchas for non-technical readers:
- No catalogue price → **"unpriced"**: nothing reserved (only needs a positive balance); charged only if provider reports cost, else 0 credits reserved/charged.
- `minimax-h3-single-image-reference` has a workflow JSON but its catalogue entry is commented out in `CostCatalogRegistry` → always unpriced.
- Price rows carry accuracy flag ACCURATE / ESTIMATE / NO_PRICE.
- Estimate vs actual difference is stored as `varianceCredits` (admin billing view).

## Code paths (backend `com.example.framepost`)
**Shared**
- Prices table & dimensions: `cost/CostCatalogRegistry` (definitions), `cost/CostCatalogService` (`estimate`, `estimateByProgressiveMatch`, admin save), `admin/AdminCostCatalogController`.
- Estimate logic: `billing/GenerationPricing` (`runningHub`, `catalog`).
- USD→credits: `billing/CreditConversion`; wallet: `billing/CreditService` (`reserve`, `settle`, `release`).
- Lifecycle: `billing/GenerationBillingService` (`begin` → `complete` / `fail` / `reconcileStuck`).
- Estimate API: `generation/GenerationController` `GET /api/generations/estimate` (RunningHub; needs pageId) and `GET /api/generations/cost-estimate?catalogKey=` → `GenerationService.estimateRunningHub/estimateCatalog`; frontend `frontend/src/generationApi.ts`.
- Submit API: `POST /api/generations` (+ `/pages/{pageId}/generations`), `provider=openai|runninghub`.

**GPT Image**: `GenerationController.create` → `GenerationService.createImage` → `image/ImageGenerationService` (line ~192 `billing.begin`, provider OPENAI, key `gpt-image`) → `image/OpenAiImageClient` (~line 94) → `image/ImageCostCalculator.fromResponse` → `billing.complete(id, null, usage)` (~262) / `billing.fail` (~273).

**RunningHub (Minimax, Qwen, SeedVR2)**: `GenerationController.create` → `GenerationService.startWorkflow` → `runninghub/RunningHubGenerationService` (`reserveCredits` ~210 → `billing.begin`; `startReserved` ~215 → RunningHubClient submit; `attachProviderTaskId` ~296; webhook `RunningHubController` `/api/webhooks/runninghub/{secret}` or polling → `settleBilling` ~396/422 → `billing.complete(id, usage, null)`; failures → `billing.fail`). Workflow definitions: `resources/runninghub/workflows/*.json`, loaded by `WorkflowRegistry`.

**Chat**: `chat/ChatService` → `requireCredits` (~1148) → OpenAI call → `chat/OpenAiCostCalculator.priceUsage` → `chargeBilling` (~1156) / `failBilling` → `billing/ChatBillingService.charge/recordFailure` (ledger entry SETTLE, table `chat_billing`). Agent-loop tool calls live in `chat/agent/*` and have no separate billing code.

**Admin visibility**: `admin/AdminBillingController` (estimate vs actual, totals, export).

## Todos
None – informational deliverable. Optional follow-up: add this to Confluence (needs your approval per AGENTS.md).
