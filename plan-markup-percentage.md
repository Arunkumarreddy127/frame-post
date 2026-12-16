# Plan: Markup percentage per generation + application-level fallback

Status: PLAN ONLY, not implemented. Builds on `plan-generation-costs.md`.

## Decisions (confirmed with product owner)
- **Scope:** one markup per cost catalogue key — `gpt-image`, `minimax-h3-ff-image-to-video`, `minimax-h3-best-action-turbo-ref2v`, `qwen-image-2-1`, `seedvr2-video-upscale` — plus `chat`.
- **Applies to:** the credits the user is shown (estimate), reserved and charged. Formula: `credits = ceil(usd × (1 + markup/100) × creditsPerUsd)`. Provider USD cost stays raw everywhere (catalogue, `providerCostUsd`, admin cost reports).
- **Fallback:** a single application-level markup used when a key has no override. Stored in MongoDB, editable in the admin UI. Env var `FRAMEPOST_DEFAULT_MARKUP_PERCENT` (default **200**, i.e. price × 3) is only the initial value used until an admin saves one.
- **Resolution order:** per-key override → application-level value (DB) → env default (200). An admin can clear an override to go back to the fallback.
- **History:** the markup used is snapshotted on each billing record, so later edits never change past estimates or charges.

## Design
### Backend (`com.example.framepost`)
1. **Storage** (`billing/`): new `MarkupSetting` document in collection `markup_settings` with `_id` (`"default"` or a catalogue key / `"chat"`), `percent` (Decimal128), `updatedBy`, `updatedAt`. Index not needed beyond `_id`.
2. **`MarkupService`**: `percentFor(key)` (override → default → env), `save(key, percent|null, admin)` (null/blank deletes the override; `default` can't be deleted), `views()` for admin (each key with override, effective value, source OVERRIDE/DEFAULT). Validate `0 ≤ percent ≤ 1000`, max 2 decimals. Short in-memory cache invalidated on save.
3. **`BillingProperties`**: add `defaultMarkupPercent` (env default 200, must be ≥ 0), wired in `application.yml`.
4. **`CreditConversion`**: add `creditsForUsd(BigDecimal usd, BigDecimal markupPercent)`; keep the old signature only if still needed (it is no longer called without markup).
5. **Apply at the 5 call sites** that convert USD→credits:
   - `GenerationBillingService.begin` — resolve markup for the catalogue key (`gpt-image` for OpenAI, workflow key for RunningHub), compute estimated credits with it, store `markupPercent` in `Estimate`.
   - `GenerationBillingService.complete` — charge using the markup stored on the record at `begin` (not the current one). Reservation fallback behaviour is unchanged.
   - `GenerationController.toCredits` (`/api/generations/estimate`, `/cost-estimate`) — same markup so the shown estimate equals what is reserved. Add `markupPercent` to `CreditEstimate` only if the UI should show it (default: not shown to users).
   - `ChatBillingService.record` — resolve key `chat`, store `markupPercent` on `ChatBilling`.
   - `GenerationBillingBackfill` — keep legacy behaviour (markup 0, flagged as backfill) so history is not rewritten.
6. **Records:** add `markupPercent` to `GenerationBilling.Estimate` and `ChatBilling` (nullable; null = no markup was applied, for old rows). Include in admin billing responses and CSV export.
7. **Admin API** (`admin/AdminMarkupController`, same `requireAdmin` cookie pattern as `AdminCostCatalogController`):
   - `GET /api/admin/markup` → default + per-key list.
   - `PUT /api/admin/markup/default` `{percent}`.
   - `PUT /api/admin/markup/{key}` `{percent}`; `DELETE /api/admin/markup/{key}` to fall back. Unknown keys → 404 (valid keys = `CostCatalogRegistry` keys + `chat`).

### Admin frontend (`admin-frontend/src`)
- New `MarkupPage.tsx` (sidebar link in `main.tsx` next to Cost catalogue): top card "Application-level markup" with a single % input; table of the six generations with columns *Generation, Override %, Effective %, Source*, inline edit, and a "Use default" button per row. Reuse the styles/patterns in `CostCatalogPage.tsx`.
- Show the markup used in `BillingPage.tsx` / `ChatBillingPanel.tsx` rows.

### User frontend
- No change expected; estimates already come from the backend in credits. Confirm after implementation that `generationApi.ts` consumers still display the (now marked-up) credits.

## Edge cases to handle
- Unpriced generations: no USD → no credits, markup irrelevant.
- Failed generation: full reservation refunded (unchanged).
- Chat failure partial charge: apply the same chat markup.
- Credit rounding: round up once, after markup (not before).
- `reconcileStuck`: settles using the markup stored on the billing record.
- Markup 0% is valid (pass-through); negative is rejected.

## Tests (backend, JUnit)
- `CreditConversion`: 200% turns $0.10 into ceil(0.10×3×1440)=432; 0% unchanged; rounding up.
- `MarkupService`: override beats default; delete override falls back; env default used when no DB doc; validation errors.
- `GenerationBillingService`: estimate, reserve and settle all use the snapshotted markup even if the setting changes mid-flight.
- Controller: non-admin gets 401/403; unknown key 404.

## Todos
1. Add `defaultMarkupPercent` to `BillingProperties` + `application.yml`.
2. `MarkupSetting` document, repository, `MarkupService` (+ cache).
3. Extend `CreditConversion` with markup.
4. Add `markupPercent` to `GenerationBilling.Estimate` and `ChatBilling`; update `begin`, `complete`, `ChatBillingService`, `GenerationController.toCredits`; keep backfill unmarked.
5. `AdminMarkupController` endpoints.
6. Admin UI: `MarkupPage`, sidebar link, markup column in billing views.
7. Tests as above; run `mvn test` and the admin/frontend builds.
8. Documentation: ask the user before updating the Confluence page "Generation Costs and Code Paths" and the 02 Documentation Index.

## Open points to confirm at implementation time
- Whether users should ever see the markup % (assumed no, only credits).
- Whether admin billing reports should also show a "margin" column (markup credits vs raw cost).
