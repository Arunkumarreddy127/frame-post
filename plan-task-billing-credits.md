# Plan: Task & Billing Details page + Credits

Status: DRAFT. Requirements are still being reviewed; nothing is implemented.

## 1. Goals
- A user page listing past generations: task id, start time, task name, generation type, status, duration, billable duration, estimated credits, actual credits. Filters: search, workflow, status. Totals row and CSV export.
- Store the estimate shown to the user before generation so admins can compare it with the actual cost later.
- Introduce credits. Users request subscription plans (priced in USD/INR) and admins approve them manually, which grants credits; credits are spent on generations. No payment gateway yet.
- One-time backfill from `content_generations` rows that have actual prices; rows without prices are skipped.

## 2. Storage decision
Two new collections. `content_generations` stays unchanged.

- `generation_billing`: one document per generation (`_id` = generationId). Holds the estimate, the actual cost and the credit amounts. It outlives deletion of the content.
- `credit_ledger`: append-only list of credit movements (purchase, spend, refund, adjustment). It is the source of truth for balances.
- `credit_lots`: one document per credit grant, so expiry can be enforced. Fields: `_id`, `userId`, `source` (`SUBSCRIPTION`, `ADJUSTMENT`, later `REFERRAL`), `subscriptionRequestId`, `creditsGranted`, `creditsRemaining`, `grantedAt`, `expiresAt` (null = never), `expiredCredits`. Index `{userId, expiresAt}`.
- The cached balance on `credit_accounts` (`userId`, `balanceCredits`, `reservedCredits`, `updatedAt`) is the sum of non-expired lot remainders. It is updated in the same step as the ledger write and can be rebuilt from lots and ledger.

### 2.1 `generation_billing`
| Field | Notes |
|---|---|
| `_id` | generationId (unique, so writes are idempotent) |
| `userId`, `provider`, `workflowKey`, `generationType`, `taskName`, `providerTaskId` | `taskName` is a snapshot of the workflow label |
| `status`, `startedAt`, `completedAt`, `durationMs`, `billableDurationMs`, `error` | failed runs have billable duration 0 |
| `estimate` | `{ costUsd, credits, priceAccuracy, catalogVersion, pricingInputs }`, written at submit time and never recalculated |
| `actual` | `{ providerCostUsd, providerCoins, credits, usage }`, written on completion or failure |
| `fx` | snapshot of the rates used: `creditsPerInr`, `inrPerUsd`, `creditsPerUsd` |
| `varianceCredits` | actual minus estimate, computed on write |
| `source` | `LIVE` or `BACKFILL` |

Indexes: `{userId, startedAt desc}`, `{workflowKey, startedAt}`, `{status}`, unique `_id`.

### 2.2 `credit_ledger`
| Field | Notes |
|---|---|
| `_id`, `userId`, `type` | `PURCHASE`, `RESERVE`, `SETTLE`, `REFUND`, `ADJUSTMENT` |
| `credits` | signed integer (positive adds, negative spends) |
| `balanceAfter` | running balance |
| `generationId` | for generation-related entries |
| `payment` | `{ currency (USD/INR), amount, gatewayRef }` for purchases |
| `fx` | rates snapshot |
| `idempotencyKey` | unique index, so retries cannot double-charge |
| `createdAt` | |

Index: `{userId, createdAt desc}`.

## 3. Credit conversion
Configuration through environment variables (names to be confirmed):
- `CREDITS_PER_INR` (default 16)
- `INR_PER_USD` (default 90)

Derived: 1 USD = 1440 credits by default.

- Use `BigDecimal`. Credits are stored as integers; rounding is always up on cost (`CEILING`), documented in one place.
- Every billing record and ledger entry stores the rates it used, so changing the env vars later does not rewrite history.
- Do not add the values to docs with secrets; they are not secrets, but keep them out of source defaults beyond the documented ones.

## 4. Spend lifecycle
1. Submit: compute `estimate` (existing cost catalogue plus `PriceAccuracy`) and convert to credits. Show it in the GenerationComposer.
2. Reserve the estimated credits (`RESERVE`) atomically (conditional update: `balance - reserved >= estimate`); reject with an "insufficient credits" error if too low. Enforcement is on from the first release.
3. Completion: compute actual credits from provider usage (`RunningHubUsage.consumeMoney` or coins, or `ImageUsage.costUsd`), then `SETTLE` (release the reservation, deduct actual).
4. Failure: release the reservation in full (`REFUND`); billable duration 0.
5. `credit_accounts` tracks `balanceCredits` and `reservedCredits`; available = balance - reserved.
6. A recovery job (or startup sweep) releases reservations for generations stuck in PROCESSING past a timeout.
7. If actual exceeds the reservation, the difference is still deducted (balance may go slightly negative; accepted), and if it is lower the difference is returned.
8. Spending draws from lots in order of soonest expiry first (lots without expiry last). Reservations and settlements record which lots were used, so a refund returns credits to the same lot unless it has expired meanwhile.
9. Expiry: a scheduled job (and a check at read time) writes an `EXPIRE` ledger entry and zeroes the lot's remainder after `expiresAt`. Credits reserved by an in-flight generation are not expired until it settles.

## 4a. Subscriptions and manual approval (replaces payment gateway for now)
No payment gateway is integrated. Admins manage plans; users request them; admins approve manually.

New collections:
- `subscription_plans`: `_id`, `name`, `description`, `credits`, `priceUsd`, `priceInr`, `active`, `sortOrder`, `creditValidityDays` (null = credits never expire), `recurrence` (`NONE`, `MONTHLY`, `YEARLY`), `createdAt`, `updatedAt`. Admin CRUD. Users only see active plans.
- `subscription_requests`: `_id`, `userId`, `planId`, snapshot of the plan (`name`, `credits`, `priceUsd`, `priceInr`, `creditValidityDays`, `recurrence`), `kind` (`NEW`, `RENEWAL`), `status` (`PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`), `requestedAt`, `decidedAt`, `decidedBy`, `adminNote`, `ledgerEntryId`, `lotId`.
- `user_subscriptions`: one active document per user and plan for recurring plans. Fields: `userId`, `planId`, plan snapshot, `status` (`ACTIVE`, `CANCELLED`, `EXPIRED`), `currentPeriodStart`, `currentPeriodEnd`, `nextRenewalAt`, `cancelAtPeriodEnd`.

Rules:
- Plan details are snapshotted into the request, so editing a plan later doesn't change pending requests.
- Approval is a single transaction-like step: set the request to APPROVED only if it is still PENDING (conditional update), then append a `PURCHASE` ledger entry with idempotency key `subscription-request:<id>` and increment the balance. Double clicks cannot double-grant.
- Reject and cancel (by the user, while pending) allocate nothing.
- Ledger `payment` field records `method=MANUAL`, plan and request id; gateway fields stay empty until a gateway is added.
- The plan `credits` value is stored directly (admins enter credits). The USD/INR price is informational; the conversion rates are only used for generation costs and optionally for suggesting credits from a price in the admin form.
- Limit a user to one PENDING request per plan to avoid spam.

## 4b. Expiry and recurrence
- Approving a request creates a `credit_lots` entry with `expiresAt = approvedAt + creditValidityDays` (or null), plus the `PURCHASE` ledger entry.
- Recurring plans: approval of a `NEW` request also creates or extends a `user_subscriptions` document with a period of one month or year.
- Without a gateway, renewals cannot be charged automatically. When `nextRenewalAt` arrives, a scheduled job creates a `RENEWAL` request in `PENDING` for admin approval (the admin confirms payment was received). Approving it grants a new lot and advances the period. If it isn't approved within a grace period (configurable, e.g. `SUBSCRIPTION_RENEWAL_GRACE_DAYS`), the subscription becomes `EXPIRED`.
- Once a gateway exists, the same renewal job can charge automatically and skip the admin step; the data model doesn't change.
- Users can cancel (`cancelAtPeriodEnd`), which stops renewal requests; already granted credits remain until their expiry.
- Users see their credit lots' expiry dates (credits only) and the next renewal date; the user sees a warning for credits expiring soon.
- Admin can adjust credits with an explicit optional expiry.

Visibility:
- Users: credits only (balance, estimate, actual, plan credits and price). Plan prices are shown on the pricing page, since users must see what they pay.
- Admins: credits plus USD (provider cost, estimate, variance) in billing views.
- User billing APIs must not return `providerCostUsd` or `providerCoins`; those fields are included only on admin endpoints.

## 5. Backfill (one-time)
- Runs as a migration in the style of `ContentGenerationsMigration` (idempotent, guarded by a marker).
- Source: `content_generations` where `providerMetadata.usage.consumeMoney/consumeCoins` or `openAiImageUsage.costUsd` is present. Rows without a price are skipped and counted in the log.
- Creates `generation_billing` rows with `source=BACKFILL`, no `estimate`, actual credits converted at the current rates (rates snapshot stored).
- Does not write ledger entries (no balance impact); decision to confirm.
- Dry-run mode logs counts without writing.

## 6. API (user scope)
- `GET /api/billing/tasks`: paging, search (id or name), workflow, status, date range; returns rows and totals (record count, billable duration, estimated credits, actual credits).
- `GET /api/billing/tasks/export`: CSV of the same filter.
- `GET /api/credits/balance` and `GET /api/credits/ledger`.
- `GET /api/subscription-plans`: active plans for the pricing page.
- `POST /api/subscription-requests` (plan id), `GET /api/subscription-requests` (own), `POST /api/subscription-requests/{id}/cancel`.
- Admin (`/api/admin/...`): plan CRUD; list requests filtered by status; approve and reject (with note); manually adjust credits (`ADJUSTMENT`); billing task list including USD cost, estimate and variance.

## 7. Frontend
- User app: "Task & Billing Details" page (filters, totals bar, table, CSV export, optional custom columns, credits only); pricing page with plans and a "Request" button showing request status; balance and estimated credits in the GenerationComposer, with an insufficient-credits message.
- Admin frontend: plans management, pending requests queue with approve/reject, billing view with USD and estimate vs actual.
- "Regenerate" action is out of scope unless requested.

## 8. Decisions and remaining questions
Decided:
- No payment gateway or webhooks now; manual admin approval of subscription requests.
- Users see credits only; admins also see USD.
- Credits are reserved at submit and deducted on completion.
- Backfilled rows do not touch balances (assumed).
- Env vars `CREDITS_PER_INR` (16) and `INR_PER_USD` (90); credits round up.
- Actual cost above the reservation may push the balance slightly negative.
- Plans can expire and recur (section 4b).
- Starter credits are out of scope; referral credits (referrer and referred both rewarded) are a later plan. The ledger type `ADJUSTMENT` plus a `REFERRAL` type and lots with `source` already allow it.

Decided: unused credits roll over; each lot expires on its own `creditValidityDays`. Admin notification when a request arrives is out of scope (admins check the queue).

## 8b. As implemented (differences from the design above)
- Balance is derived: sum of unexpired `credit_lots.creditsRemaining` minus `credit_accounts.debtCredits`. There is no cached balance or reserved counter. Reserving takes credits from lots immediately (soonest expiry first) and records the lot allocations on `generation_billing`; a refund returns them to the same lots.
- Ledger idempotency keys: `reserve-<id>`, `settle-<id>`, `refund-<id>`, `subscription-request:<id>`.
- An unpriced generation reserves 0 but needs a positive balance; if no actual cost is reported, the reserved amount is charged.
- Estimate logic moved to `GenerationPricing` and is shared by the estimate endpoints and billing.
- Backfill: profile `migrate-generation-billing`, optional `--dry-run`; safe to re-run.
- Jobs (`BillingJobs`): lot expiry and stuck-reservation reconciliation every 10 minutes, subscription renewals hourly.
- Chat replies are charged in app credits and recorded in `chat_billing`.

## 9. Implementation order
1. Credit config and conversion service plus tests.
2. `generation_billing` model, repository, indexes; write estimate at submit and actuals at completion for OpenAI and RunningHub.
3. Backfill migration.
4. Credit accounts, lots and ledger; reservation, settlement, release, stuck-reservation recovery, expiry job.
5. Subscription plans, requests, admin approval, recurring subscriptions and renewal requests.
6. User billing API and the Task & Billing page; pricing page; composer estimate and balance.
7. Admin UI: plans, requests, billing with USD.
8. Update Confluence pages only with approval.
