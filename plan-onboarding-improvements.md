# Plan: New-user onboarding improvements

Source: UX walkthrough of `http://localhost:5173/` (Home, Files, Create, Library, Pages, page workspace, Productions).
Scope rule: frontend UX only. No uploads, publishing, scheduling, analytics, comments, webhooks or dashboard features (see AGENTS.md).
Status legend: `[ ]` not started, `[~]` in progress, `[x]` done, `[!]` blocked.

## How to track status

- The checkbox on each item (O1...O15) is the single source of truth. Change it when work starts, finishes or is blocked.
- When an item changes state, append the PR/commit and a short note to its line, for example `- [x] **O3 ...** (PR #123, 2026-12-20)`. For `[!]`, say what blocks it.
- Add a row to the Progress log below for every state change.
- Update the Summary counts when items change state.

### Summary

| Phase | Total | Not started | In progress | Done | Blocked |
|---|---|---|---|---|---|
| 1 Orient the user | 4 | 0 | 0 | 4 | 0 |
| 2 Reduce decisions on Create | 4 | 0 | 0 | 4 | 0 |
| 3 Chat panel and workspace clarity | 4 | 0 | 0 | 4 | 0 |
| 4 Safety and help | 3 | 1 | 0 | 2 | 0 |
| **Total** | 15 | 1 | 0 | 14 | 0 |

### Progress log

| Date | Item | Change | Reference / notes |
|---|---|---|---|
| 2026-12-15 | all | Plan created, all items not started | - |
| 2026-12-15 | O1-O4 | Done (uncommitted). Checklist derives from data; dismissal in `localStorage` (`framepost.onboarding.dismissed`). Quick prompt uses new `?prompt=` param on the composer. Pages empty state already existed; Files empty state is the editor-area text. | frontend/src/components/Homepage.tsx |
| 2026-12-15 | O5-O8 | Done (uncommitted). "Recommended" = first provider in the catalog (frontend convention, backend has no flag). Provider section moved below the prompt. Sticky submit bar via CSS. Example prompts and instruction-file insert in `PromptHelpers.tsx` (inserts file content into the prompt). | CreatePage.tsx, GenerationComposerPage.tsx |
| 2026-12-15 | O9-O12 | Done (uncommitted). Backend returns model ids only (strings), so model hints are a frontend heuristic on the id (Fast / Balanced / Most capable) shown in the dropdown and a tooltip. Chat collapses only on a first visit with no chats. History grouped Today/Yesterday/Previous 7 days/Older; checkbox renamed "Include chats from all pages". Breadcrumb in AppShell; sidebar already labelled "Page workspace". | ChatPanel.tsx, AppShell.tsx |
| 2026-12-15 | O13-O14 | Done (uncommitted). Pages, Files, Library and generation deletes already used the confirm dialog; production delete used native `confirm` (now ConfirmDialog) and production item removal had no confirm (added). "Getting started" user-menu item re-shows the checklist. Icon-only buttons audited; added missing tooltips. O15 not started: needs approval of O1 first. | ProductionsPage.tsx, ProductionDetailPage.tsx, UserInfo.tsx |

## Goal

A first-time user can reach their first generated image within a few minutes, understands what Pages, Files, Library and Productions are for, and is never left on an empty or ambiguous screen.

## Phase 1 - Orient the user (highest impact)

- [x] **O1 Home first-run checklist.** On `/home`, show a 4-step checklist: create a page, add an instruction file, generate a first image, save it to a Production. Tick steps from existing data (pages, files, generations, production items). Hide it when all are done or when dismissed.
- [x] **O2 Home "continue" section.** Recent page, recent generation and a quick prompt entry so Home is not a dead end.
- [x] **O3 Plain-language labels.** Rename "Files" to "Instruction files" (nav, page title, Home card). Add a one-line purpose under each nav destination's page title and a `title` tooltip on nav links.
- [x] **O4 Empty states with a call to action.** Pages, Files, Library, Productions (replace the "No items" grey box). Each states what the area is for and offers one primary action.

## Phase 2 - Reduce decisions on Create

- [x] **O5 Create hub guidance.** Short description per type and provider, with a "Recommended" badge. Replace the bare "2 providers" text.
- [x] **O6 Image/Video form order.** Prompt first, provider preselected to the recommended one. Provider switch stays available but is secondary.
- [x] **O7 Sticky submit bar.** Submit button and estimated cost stay visible while the form scrolls.
- [x] **O8 Example prompts and instruction-file picker** inline in the prompt area.

## Phase 3 - Chat panel and workspace clarity

- [x] **O9 Chat welcome state.** Empty-chat message with three suggested prompts. Collapsed by default for users with no chat history.
- [x] **O10 Friendly model labels.** Show a plain description next to model ids in the model dropdown (for example "Fast", "Balanced", "Most capable") if the backend exposes enough information; otherwise tooltip only.
- [x] **O11 Chat history titles.** Group by date, truncate consistently and rename the "All chats" checkbox to describe its scope.
- [x] **O12 Page workspace breadcrumb.** Show `Pages > <page name>` and label the left sidebar as page-scoped.

## Phase 4 - Safety and help

- [x] **O13 Destructive action confirmation or undo.** Pages, Files (trash icons), and any Library or Production delete.
- [x] **O14 Help entry point.** "Take the tour" and "?" link in the user menu. Tooltips on icon-only buttons (attach, browse library, instruction files).
- [ ] **O15 Optional guided tour** (only if O1 is accepted and approved): 4-step highlight tour of nav, Create, chat and Library.

## Open questions

1. Where is onboarding completion stored (user document in MongoDB vs `localStorage`)? Needs a backend decision if per-user.
2. Should the checklist derive state from data, or be explicit flags the user dismisses?
3. Does the backend expose model/provider descriptions, or are they frontend constants?

## Acceptance

- A new account with no data sees a checklist on Home and meaningful empty states everywhere.
- No screen has an icon-only control without an accessible name.
- Existing users with data do not see the checklist unless steps are incomplete.

## Documentation follow-up

If this ships, ask the user whether Confluence "08 Frontend Development" and the 02 Documentation Index need updating (AGENTS.md).
