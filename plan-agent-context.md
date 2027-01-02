# Plan: Layered context for the Framepost agent (Phase 1)

Status: proposal. Not implemented.
Series, scenes and shots are Phase 2: see [`plan-series-scenes-shots.md`](plan-series-scenes-shots.md).

## Decisions
- Layers apply to the **agent only**. Normal chat is unchanged.
- Each page has a **single owner**. No collaboration or sharing.
- One agent with layered context. Roles are prompt modules, not separate agents.

## Terminology
| Term | Meaning |
|---|---|
| Page | The workspace that owns content, style and assets |
| Production | One deliverable piece of content inside a page. The name used in code, API, database, tools and UI |
| Episode | Phase 2 only: a Production that belongs to a Series. Not a separate entity |

Phase 1 does not use "episode" in code, UI or prompts.

## Context layers
```
Application (agent role and safety rules)   versioned repo files
└─ Page                                     style bible
   └─ Production                            brief
```

| Level | Context | Assets it pins |
|---|---|---|
| Application | Role, workflow, safety and spend rules, skills (for example shot direction) | None |
| Page | Audience, tone, visual style, palette, aspect ratio, do and avoid, default generators | Brand and style references, recurring characters, locations, props |
| Production | Brief, goal, status, style overrides | Items specific to this production |

Precedence: application rules > current user request > production > page.
- Structured style fields merge per key; the nearest level wins.
- `locked` fields are not overridden silently. An explicit request may depart from one for a single output, with a visible notice.
- User-authored context is creative direction and can never override application rules.

## Assets
An asset is a lasting identity (a character, a location). A generation is one attempt that may supply images for it.

### Model
One `assets` collection with a `type` field: shared fields plus a typed `attributes` block per kind. A new type needs no new collection, API or tool.

```java
record Asset(String id, String userId, String pageId,
             AssetScope scope, String scopeId,   // PAGE or PRODUCTION
             AssetType type,                     // CHARACTER, LOCATION, PROP, STYLE
             String name,
             String promptDescription,           // used in generation prompts
             AssetAttributes attributes,         // typed per kind
             List<AssetReference> references,
             List<AssetVariant> variants,
             long version, Instant createdAt, Instant updatedAt) {}

record AssetReference(String id, String storageKey,    // the asset's own copy
                      String generationId, String outputId,  // source, if a generation
                      String variantId, boolean primary) {}
```

| Type | Typed fields |
|---|---|
| Character | Role, age range, appearance, wardrobe, personality |
| Location | Interior or exterior, layout, lighting, time of day |
| Prop | Material, size, colour |
| Style | Palette, medium, things to avoid |

- Assets belong to a page; content outside a page has none.
- `AssetRequirement` (embedded in page or production): assetId (empty while only planned), type, role, variantId, notes, status (`NEEDED`, `GENERATING`, `READY`).
- Define once, reference by id. A production inherits page assets and may add, pick a variant, or exclude.

### Reference images
- Sources: completed generation outputs, Library files and chat attachments. No new upload feature.
- The file is **copied** into asset-owned storage through `StorageService`, because deleting a generation removes files no other generation uses, and deleting a chat removes its attachments. Ownership checks must accept the new asset key prefix.
- Image outputs only at first. Video references can come later.
- Generations must belong to the same page as the asset.

### Creating and filling assets
1. Asset library form on the page.
2. "Save as asset" on a completed generation output, or add it to an existing asset as a reference or variant.
3. From chat: the agent proposes the asset and the user saves it.
4. Accepting a generated image for a `NEEDED` requirement marks it `READY`.

A generation prompt usually describes a whole scene, so it only seeds `promptDescription`; the user trims it before saving.

### Usage tracking
`content_generations` gains an optional `assetRefs` (assetId, version, variantId). No migration or bulk import: assets are created only from what the user chooses.

## Delivery to the model
| Tier | Content | Starting token budget |
|---|---|---|
| Pinned, stable | Role, rules, page style | About 3k, excluding tool schemas |
| Pinned, focus | Production brief and required assets | About 2k |
| Manifest | Id and one line for sibling productions and assets | About 1.5k |
| On demand | Full records, reference images, instruction files | Tool results, capped per call |
| History | Recent messages plus a compact summary of older ones and earlier tool outcomes | About 15k |

Order stable to volatile so OpenAI prompt caching applies. Over budget, trim manifests and history first, never application rules or locked style, and record what was dropped.

## Focus
- A run request carries `focus {type, id}`. The server checks ownership and derives the parent chain.
- The open route wins, then the conversation's saved focus, then none.
- The composer shows a clearable chip with the current production.
- The focus is saved on the conversation, including "none", so clearing it persists. It is not derived from earlier runs.
- Creating a production through the agent saves it as the focus. A deleted production is ignored.

### Known bug this fixes (milestone 1)
A production the agent creates is set only on the current run. A later run has `productionId: null` unless the chat is open on `/productions/{id}`, so `AgentActionService` does not add its images or videos to the production.
- Test: create a production, generate in a later message, and check the output is added. Also check that clearing the focus stays cleared.
- Workaround until then: open the production before sending the message.
- Outputs already left out are not backfilled.

## Backend
Packages: `asset`, `agent/context`.

```java
interface ContextProvider {
    int order();
    Optional<ContextBlock> provide(ContextRequest request); // user, page, focus, budget
}
```

- `ContextAssembler` runs providers, applies budgets and escaping, and returns blocks and a manifest. It replaces `AgentEngine.prompt()`.
- Each run stores a `ContextSnapshot`: block names, entity versions, token counts, dropped items, role prompt version.
- `pages` gains `styleBible`. `productions` gains `brief`, `status`, `styleOverride`, `assetRequirements`, `version`. New collection `assets`.
- MongoDB has no transactions: use optimistic locking on `version` and idempotent cascading deletes. Every query filters by userId and pageId.
- Tools: `get_context`, `list_assets`, `get_asset`, `view_asset_reference`, `link_asset`, `propose_asset`, `propose_style_change`. Linking applies directly; new or changed assets and style changes are proposals the user applies.
- `GenerationPromptComposer`: image and video models never see the agent's context, so the server combines the request, asset descriptions, merged style and reference images into each workflow's inputs. The approval card shows the final prompt. The generation stores the snapshot id.

## Frontend
Page: Style tab and Asset library. Production detail: brief and assets. Chat: focus chip and "context used" panel. Proposals shown as diffs.

## Ready for Phase 2
- `ContextLevel` is an extensible type: `APPLICATION`, `PAGE`, `PRODUCTION` now.
- Focus and asset scope use `type` + `id`, so new levels need no schema change.
- Providers are independent, so a new level is a new provider.
- Phase 1 adds no series, scene or shot fields.

## Production readiness
- Escape and delimit all stored text. Page fields are currently inserted unescaped into the developer message.
- Metrics: tokens per layer, cached-token share, tool fetch count, proposal acceptance.
- Golden tests for assembled context, isolation tests across users and pages, and a small eval set for style and character consistency.
- Feature flag per layer. No vector search unless manifests outgrow their budget.

## Milestones
| # | Deliverable | Done when |
|---|---|---|
| 1 | Approved scope, instruction-selection fix, assembler, snapshot, focus | Golden tests pass |
| 2 | Application role prompts and page style bible | Agent follows page style without being told |
| 3 | Production brief and overrides | Production work reflects the brief |
| 4a | Character assets: data, API, library screen, "Save as asset" with copied images | A saved character survives deleting its source generation |
| 4b | Production links, requirements, context delivery | The agent uses the linked character |
| 4c | Use in generation and `assetRefs` | A character is reused across generations |
| 4d | Location, prop and style assets | Each type works through the same path |
| 5 | Prompt composer and provenance | Every output traces to a snapshot |
| 6 | History compaction, metrics, evals | Budgets hold in long chats |

Instruction selection: new messages, edits and retries offer every instruction file in scope; selection does not limit which in-scope files are included.
