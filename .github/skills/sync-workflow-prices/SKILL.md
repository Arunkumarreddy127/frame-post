---
name: sync-workflow-prices
description: Read observed generation prices for one workflowKey from the MongoDB `content_generations` collection and populate that workflow's "Pricing combination table" on its Confluence page under Workflow Catalog, recording a last-synced timestamp so the next run is incremental. Use when asked to sync, refresh, or update workflow prices in Confluence.
---

# Sync workflow prices to Confluence

Populates the **Pricing combination table** of one workflow page (child of
[Workflow Catalog](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/295162/Workflow+Catalog),
page id `295162`, site `arunkumarreddy127.atlassian.net`) from observed RunningHub costs.

Input: a `workflowKey` (e.g. `qwen-image-2-1`). If missing, ask the user which one.
Scope: RunningHub workflows only (OpenAI generations carry no `usage.consumeMoney`). Read-only on MongoDB.

Workflow pages and keys (verify with `searchConfluence` `ancestor = 295162`; the key is on each page as `Workflow key:`):

| Page | id | workflowKey |
| --- | --- | --- |
| Minimax H3 - FF Image to Video | 720897 | minimax-h3-ff-image-to-video |
| Qwen Image 2.1 | 589865 | qwen-image-2-1 |
| Minimax H3 - Single Image Reference | 589843 | minimax-h3-single-image-reference |
| Minimax H3 - Best Action Turbo Ref2V | 491546 | minimax-h3-best-action-turbo-ref2v |
| SeedVR2 - Video Upscale | 327913 | seedvr2-video-upscale |

## Sync marker (the saved date/time)

Each page carries one line directly under the intro text of `## Pricing combination table`:

```
**Prices last synced:** 2026-12-13T15:10:36.771Z (createdAt of newest generation included)
```

- The value is the `createdAt` of the newest generation included, NOT the wall-clock run time, so no generation is skipped or double counted.
- Read it first and pass it as `--since`. If absent, this is a full first run (omit `--since`).
- Write it back in the same edit as the table update. If no new priced generations exist, leave the marker unchanged and report "nothing new".

## Steps

1. **Read the page**: `getConfluenceContent` (cloudId `arunkumarreddy127.atlassian.net`, `content_format` html, `detail` full). Keep the `snapshotToken`. Note the marker, and the table's dimensions (e.g. longest side × aspect ratio); the paragraph above the table states which inputs are priced (steps/CFG are not).
2. **Fetch data** (once: `python3 -m pip install pymongo`; reads `MONGODB_URI`/`MONGODB_DATABASE` from env or repo `.env`; never print or commit them):
   ```
   python3 .github/skills/sync-workflow-prices/fetch_prices.py \
     --workflow-key <workflowKey> [--since <marker>] --group-by <dim1>,<dim2>
   ```
   `--group-by` takes input names matching the table's priced dimensions. `groups[]` gives `count`, `average`, `min`, `max`, `instanceType` (generation tier) per combination; top-level `latestCreatedAt` is the new marker. Price = `providerMetadata.usage.consumeMoney` (USD); generations without it are counted in `unpricedSkipped` and ignored.
3. **Merge** into table cells:
   - Cell format: `$<avg> (<tier>)`, e.g. `$0.0091 (default)`; match any existing cell style on the page.
   - First run: replace `TBD`. Incremental run: an existing price cannot be re-weighted unless its sample count is recorded, so include `n=<count>` in cells (e.g. `$0.0091 (default, n=9)`) and combine by weighted average on later runs; if an existing cell has no `n`, ask the user before overwriting it.
   - Cells with no data stay `TBD`; don't touch combinations absent from the data.
   - Observed inputs that map to no table cell (e.g. retired `megapixels`) are not forced in; mention them in the report.
   - Multiple tiers for one combination: list each, e.g. `$0.0091 (default, n=9); $0.020 (plus, n=2)`.
4. **Update Confluence**: call `getContentFormatGuide` (via `executeRead`) once, then `updateConfluenceContent` with the `snapshotToken`, changing only the table cells and the marker line (`dryRun` first if unsure). On `snapshot_stale`, re-read and reapply.
5. **Report** briefly: workflowKey, marker used, generations scanned/priced/skipped, cells changed, new marker.

## Rules

- Touch only the Pricing combination table and marker; leave other page content intact.
- The admin Cost catalogue (`cost_catalog_entries`) is the stored source of truth; the Confluence table is an observed reference. Never write to MongoDB.
- Never put credentials or connection strings in Confluence or the repo.
