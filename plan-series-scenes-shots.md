# Plan: Series, scenes and shots (Phase 2 roadmap)

Status: roadmap. Not approved for implementation.
Builds on [`plan-agent-context.md`](plan-agent-context.md) (Phase 1).

## Hierarchy
```
Page
├─ Series                     new
│  └─ Production (Episode)    existing entity, gains seriesId and episodeNumber
│     └─ Scene                new
│        └─ Shot              new
└─ Production (standalone)    unchanged
```

## Terminology
- The entity stays **Production** in code, database, API and tool names.
- **Episode** is a display label for a production that has a `seriesId`: "Episode 3". Standalone productions stay "Production".
- The agent is told: "Open production: Episode 3 of series X". Requests for an "episode" resolve to a production.
- No seasons in the first version: episodes sit directly under a series and are numbered 1, 2, 3. A `seasonNumber` can be added later; existing episodes would count as season 1.

## What each level holds
| Level | Context | Assets it pins |
|---|---|---|
| Series | Premise, format, story arc, world rules, style overrides, episode template | Recurring characters, locations, props |
| Production (Episode) | Adds script, episode number, continuity summary | Guest characters, one-off items |
| Scene | Location, time, mood, action, dialogue | Cast, set and props present |
| Shot | Size, angle, movement, duration, action, status | Reference frames, chosen output |

Precedence: application rules > current user request > shot > scene > production > series > page.

## Data model
- New collections: `series`, `scenes`, `shots`.
- `productions` gains `seriesId`, `episodeNumber`, `script`, `continuitySummary`. All optional, so no migration is needed.
- Scenes and shots are separate documents with a sparse `position` and a `version`.
- Unique index on (seriesId, episodeNumber), only where `seriesId` exists.
- `ContextLevel` and asset scope gain `SERIES`, `SCENE`, `SHOT`.
- Deletes cascade idempotently. Deleting a series needs an explicit choice: keep its episodes as standalone productions, or delete them.

## Context and tools
- New providers for series, scene and shot.
- Token budget: focused scene and shot are pinned; sibling scenes, shots and episodes appear as manifests.
- Tools: `list_scenes`, `list_shots`, `create_scene_list`, `create_shot_list` (drafts the user approves), `propose_bible_change`, `generate_for_shot`.
- The prompt composer adds shot action and camera direction. Each generation stores its `shotId`.
- Shot direction instructions become an agent skill.

## Frontend
Page: Series list. Series: bible and episodes. Production detail: Script, Scenes, Shots and Assets tabs. Focus chip: "Series / Episode 3 / Scene 2".

## Milestones
| # | Deliverable | Done when |
|---|---|---|
| 1 | Approved scope; series and episode numbering | Standalone productions are unaffected |
| 2 | Scenes | A script becomes a reviewed scene list |
| 3 | Shot lists | A scene becomes a reviewed shot list |
| 4 | Per-shot generation | Every output traces to a shot |
| 5 | Continuity summaries | Episode N respects episode N-1 |
