---
name: sync-workflow-prices
description: Read observed generation prices for one workflowKey from the MongoDB `content_generations` collection and populate that workflow's "Pricing combination table" on its Confluence page under Workflow Catalog, recording a last-synced timestamp so the next run is incremental. Use when asked to sync, refresh, or update workflow prices in Confluence.
---

# Sync workflow prices to Confluence

Populates the **Pricing combination table** of one workflow page (child of
[Workflow Catalog](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/295162/Workflow+Catalog),
page id `295162`, site `arunkumarreddy127.atlassian.net`) from observed RunningHub costs.

Input: a `workflowKey` (e.g. `qwen-image-2-1`). If missing, ask the user which one.
Scope: RunningHub workflows only (OpenAI generations carry no `usage.consumeMoney`). Part 1 (Steps 1-5) only reads MongoDB; Part 2 (Catalogue step) writes `cost_catalog_entries`.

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

## Steps (Part 1: Mongo generations -> Confluence)

1. **Read the page**: `getConfluenceContent` (cloudId `arunkumarreddy127.atlassian.net`, `content_format` html, `detail` full). Keep the `snapshotToken`. Note the marker, and the table's dimensions (e.g. longest side × aspect ratio); the paragraph above the table states which inputs are priced (steps/CFG are not).
2. **Fetch data** (once: `python3 -m pip install pymongo`; reads `MONGODB_URI`/`MONGODB_DATABASE` from env or repo `.env`; never print or commit them):
   ```
   python3 .github/skills/sync-workflow-prices/fetch_prices.py \
     --workflow-key <workflowKey> [--since <marker>] --group-by <dim1>,<dim2>
   ```
   `--group-by` takes input names matching the table's priced dimensions. `groups[]` gives `count`, `average`, `min`, `max`, `prices` (every individual price), `instanceType` (generation tier) per combination; top-level `latestCreatedAt` is the new marker. Price = `providerMetadata.usage.consumeMoney` (USD); generations without it are counted in `unpricedSkipped` and ignored.
3. **Merge** into table cells:
   - Cell format: `$<avg> ($<p1>, $<p2>, ...) (<tier>, n=<count>)`, where the bracketed list is every individual price (`groups[].prices`, ascending, 3 decimals unless more are needed), e.g. `$0.108 ($0.106, $0.110) (default, n=2)`. With a single sample omit the list: `$0.018 (default, n=1)`.
   - First run: replace `TBD`. Incremental run: parse the existing cell's price list (or `n` and average), append the new prices, and recompute the average; if an existing cell has no `n` or list, ask the user before overwriting it.
   - Cells with no data stay `TBD`; don't touch combinations absent from the data.
   - Observed inputs that map to no table cell (e.g. retired `megapixels`) are not forced in; mention them in the report.
   - Multiple tiers for one combination: list each, e.g. `$0.108 ($0.106, $0.110) (default, n=2); $0.1525 ($0.149, $0.156) (plus, n=2)`.
4. **Update Confluence**: call `getContentFormatGuide` (via `executeRead`) once, then `updateConfluenceContent` with the `snapshotToken`, changing only the table cells and the marker line (`dryRun` first if unsure). On `snapshot_stale`, re-read and reapply.
5. **Report** briefly: workflowKey, marker used, generations scanned/priced/skipped, cells changed, new marker.

## Part 2: Confluence -> `cost_catalog_entries` (Catalogue step)

Run after Part 1 succeeds, or when the user asks to push Confluence prices into the catalogue. Only for workflowKeys in `CostCatalogRegistry.java` (currently `minimax-h3-ff-image-to-video`, `minimax-h3-best-action-turbo-ref2v`, `qwen-image-2-1`, `seedvr2-video-upscale`); otherwise stop and say there is no catalogue.

1. Re-read the page's pricing table(s) (`getConfluenceContent`, html). Convert every populated cell (`$0.016 (default, n=1)` or `$0.108 ($0.106, $0.110) (default, n=2)`) into an entry: `amountUsd` = the leading average (ignore the bracketed list); cells that are `TBD`/empty are skipped; a cell listing several tiers yields one entry per tier.
2. Dimensions: take the catalogue's dimension names **in definition order** from `CostCatalogRegistry.java` (e.g. qwen: `instanceType`, `longestSide`, `aspectRatio`). Map row/column headers and the tier in the cell to those names; every value must be one of the registry's allowed values, otherwise skip it and report. Pages with several tables (e.g. per duration) must contribute the table's fixed dimension too.
3. `priceAccuracy` is `ESTIMATE` (observed average); never set `ACCURATE`.
4. Write `{"catalogKey": "<workflowKey>", "entries": [...]}` to a temp file outside the repo and **dry run first**:
   ```
   python3 .github/skills/sync-workflow-prices/apply_catalog.py /tmp/<workflowKey>.json
   ```
   Show the user the plan (insert/update/skip-accurate/unchanged) and get confirmation, then re-run with `--apply`. Existing `ACCURATE` (admin-entered) prices are skipped unless the user explicitly asks for `--overwrite-accurate`.
5. Report counts per action. Delete the temp file.

The script mirrors `CostCatalogService.save` (dimensionsKey in definition order, Decimal128 amount, `updatedBy` = `sync-workflow-prices-skill`, ESTIMATE default). It never deletes entries.

## Rules

- Touch only the Pricing combination table and marker; leave other page content intact.
- The admin Cost catalogue (`cost_catalog_entries`) is the stored source of truth. Write to it only via `apply_catalog.py`, only after a confirmed dry run, and never overwrite ACCURATE entries by default. Writes to any other collection are forbidden.
- Never put credentials or connection strings in Confluence or the repo.
