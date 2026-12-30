# Plan: Admin "Sync observed prices" (RunningHub + GPT Image, no Confluence)

Status: implemented; README and Confluence documentation updated.

## Goal

From the admin Cost catalogue page, preview prices observed in `content_generations` and apply the selected
ones to `cost_catalog_entries` as `ESTIMATE`.

## Price sources

| | RunningHub | GPT Image |
|---|---|---|
| Filter | `provider=RUNNINGHUB`, `workflowKey={key}`, `status=COMPLETED` | `provider=OPENAI`, `generationType=IMAGE`, `status=COMPLETED` (`workflowKey` is null) |
| Cost | `providerMetadata.usage.consumeMoney` (string) | `providerMetadata.openAiImageUsage.costUsd` (decimal, whole request) |
| Dimensions | `instanceType` from `providerMetadata` (blank means `default`); rest from `inputs` | `model`, `size`, `quality` from `inputs`; `hasAttachment` is true if `inputIds` is not empty |
| Unit price | total cost / generations | total cost / total images (`outputIds.size()`, fallback `inputs.count`) |

GPT Image estimates multiply the catalogue unit price by count, so the synced price must be per image.
Averages are rounded `HALF_UP` to 6 decimal places.

## Changes

### 1. Registry (`backend/.../cost/CostCatalogRegistry.java`)

- Add `medium` and `max` to the `gpt-image` `quality` dimension. The app offers them, but today they can
  never be priced or estimated.
- Existing dimension keys are unaffected. Combinations go from 64 to 96.
- Update `CostCatalogServiceTest.estimateRejectsValuesOutsideTheCatalogue`, which uses `max` as the invalid value.

### 2. New `backend/.../cost/PriceSyncService.java`

- `preview(catalogKey, days)`: query, extract, resolve via `CostCatalogService.resolve`, group, and compare
  with current entries.
  - Row: dimensions, dimensionsKey, currentUsd, currentAccuracy, observedUsd, generations, images, min, max,
    action (`NEW`, `UPDATE`, `UNCHANGED`, `PROTECTED`).
  - Summary: scanned, used, and skipped by reason (no cost, missing dimension, unsupported value).
- `apply(catalogKey, dimensionsKeys, days, overwriteAccurate, username)`:
  - Recompute on the server and keep only the selected keys.
  - Drop `UNCHANGED` rows, and `ACCURATE` rows unless overwrite is requested.
  - Write through `CostCatalogService.save`. Never send a blank amount, because that deletes the price.
  - Ignore and count unknown or unobserved keys.

### 3. API (`backend/.../admin/AdminCostCatalogController.java`)

- `GET  /api/admin/cost-catalog/catalogs/{key}/observed?days=`
- `POST /api/admin/cost-catalog/catalogs/{key}/sync` with `{dimensionsKeys, days, overwriteAccurate}`
- Both use `requireAdmin`. `days` is optional (null means all time) and must be positive.

### 4. Admin UI (`admin-frontend`)

- New `PriceSyncPanel.tsx`, opened from a **Sync observed prices** button in `CostCatalogPage.tsx`.
- Window select: all time (default), 90, 30 or 7 days. Show the summary with skip reasons.
- Table with checkboxes: `NEW` and `UPDATE` preselected, `PROTECTED` disabled unless
  "Overwrite accurate prices" is on.
- Disable the button while there are unsaved manual edits. After apply, reload entries and counts.

### 5. Tests and validation

- `PriceSyncServiceTest`: per-image division, `hasAttachment` derivation, `ACCURATE` protection, skip reasons,
  blank `instanceType`, days filter.
- `mvn -f backend/pom.xml test -Dtest='PriceSyncServiceTest,CostCatalogServiceTest'`
- `npm --prefix admin-frontend run build`
- Manual: preview against local MongoDB, spot check one combination, apply, then check the user-side estimate.

## Order

Registry, service and tests, controller, UI, validation. Then ask whether README and Confluence docs need updating.

## Caveats

- Deleted generations are removed from `content_generations`, so they drop out of averages.
- GPT `costUsd` is computed from the rates in `application.yml`, not from an OpenAI invoice. It is null when a
  model has no rates.
- Reference-image averages mix requests with different numbers of attachments.

## Non-goals

Confluence updates, incremental sync marker, scheduling, and changes to the `sync-workflow-prices` skill.
