# Framepost Documentation Gap Plan

Target: Confluence folder **Project Onboarding Documentation** (folder id `753700`, space `~5e847622caa47a0c19961931`).
Audience: new developers and AI agents. Pages are ordered by learning priority.

## Tracker

This file is the single place to track documentation work. Update it in the same change as the Confluence edit.
Status: `[ ]` not started, `[~]` in progress, `[x]` done, `[!]` blocked (add a note).

**Progress: 8 / 40 done** (update the count when you tick a box)

### Done so far

- [x] S.1 Reorganise and rename sections into learning-priority order (01-10); archive 3 empty pages
- [x] S.2 Rewrite section page bodies and Start Here to match the new tree
- [x] S.3 Documentation Index lists every page in full hierarchy (52 pages); `AGENTS.md` added to the repo root pointing agents to Confluence

- [x] S.4 Admin documentation: new pages Admin Backend Architecture (`3211265`, 04), Admin Data Model (`3047426`, 05), Admin Configuration and Deployment (`2490397`, 05), Admin API Reference (`3080197`, 06), Admin Testing and Troubleshooting (`3244033`, 09); moved Admin Authentication and Authorization (`295275`) to 10 and Admin API and Data Flows (`589946`) to 06; Admin Frontend (`557081`) is now a frontend-only hub; Index updated (57 pages)
- [x] S.5 Admin Frontend hub filled (supersedes 3.2)
- [~] S.6 Start Here (`295220`) admin reading path added to draft; Frontend Overview (`65656`) has no links to correct; draft awaits publication
- [x] S.7 Fix `admin-frontend/README.md` (`VITE_API_BASE_URL` documented as `http://localhost:8080`, code default is empty) - code change, needs approval
- [x] S.8 Update Framepost Agent architecture, API, data model, frontend and security documentation; record user-started background-run scope in the Documentation Index

### Phase 0 - Accuracy audit

- [ ] 0.1 Environment Variables Reference
- [ ] 0.2 Deployment & Infrastructure Guide
- [ ] 0.3 Tool Registration & Integration Guide
- [ ] 0.4 MongoDB Database Schemas vs Data Model
- [ ] 0.5 Performance & Scaling Guide
- [ ] 0.6 Testing & Debugging Guide / Troubleshooting duplicates

### Phase 1 - Start work

- [ ] 1.1 Local Setup & Quick Start
- [ ] 1.2 Repository Layout & Conventions
- [ ] 1.3 Glossary

### Phase 2 - Feature pages

- [ ] 2.1 User Authentication (Google OAuth & sessions)
- [ ] 2.2 Pages Feature
- [ ] 2.3 Productions Feature
- [ ] 2.4 Media Library & Files
- [ ] 2.5 Instruction Files & Global Rules
- [ ] 2.6 Generation Definitions
- [ ] 2.7 AI Cost Tracking & Pricing
- [ ] 2.8 Data Migrations Runbook
- [ ] 2.9 Logging & Request Tracing
- [ ] 2.10 Frontend Structure & Conventions

### Phase 3 - Empty container pages

- [ ] 3.1 End-User Frontend
- [x] 3.2 Admin Frontend (done via S.5)

### Phase 4 - Process and decision docs

- [ ] 4.1 Contribution Workflow
- [ ] 4.2 Architecture Decision Records
- [ ] 4.3 Roadmap & Phase Status

### Phase 5 - Wire-up and clean-up

- [ ] 5.1 Section pages and Documentation Index updated with new children
- [ ] 5.2 Start Here reading order updated
- [ ] 5.3 Related links between overlapping pages
- [ ] 5.4 Old section numbers fixed inside leaf pages
- [ ] 5.5 Duplicate Troubleshooting sections resolved
- [ ] 5.6 Stale root status docs archived (owner approval needed)

### Every time a page is added, moved or renamed

- [ ] Update `02 Documentation Index` (full hierarchy list, total page count, last-updated date)
- [ ] Update `AGENTS.md` only if the entry points or section names change

### Log

| Date       | Change                                                                                                | Pages / files                                                                                 |
| ---------- | ----------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| 2026-12-10 | Reorganised tree, rewrote section bodies                                                              | all section pages                                                                             |
| 2026-12-10 | Index lists full hierarchy; `AGENTS.md` added; plan converted to tracker                              | `589972`, `AGENTS.md`, this file                                                              |
| 2026-12-10 | Admin docs added across sections 04, 05, 06, 09, 10; Admin Frontend hub rewritten; Index now 57 pages | `3211265`, `3047426`, `2490397`, `3080197`, `3244033`, `295275`, `589946`, `557081`, `589972` |
| 2026-12-10 | Added admin contributor reading path to the Start Here draft; Frontend Overview has no stale links | `295220`, `65656` |
| 2027-01-01 | Updated Framepost Agent architecture, API, data model, frontend and security docs; documented user-started background-run scope and rollout status | `720921`, `688141`, `917505`, `229383`, `557081`, `1114113`, `589972` |

## Rules for every item

1. **Source of truth is the code.** Read the listed source files before writing; cite class and file names on the page.
2. **Extend, don't duplicate.** Where a page already covers a topic (see "Existing coverage"), add a section or link to it instead of writing a parallel page.
3. **Stay in approved scope.** Document only what is implemented. Mark planned work as "Not implemented". Do not describe Instagram, publishing, uploads, scheduling, analytics, comments, webhooks or dashboards as features.
4. **Never document secrets.** Variable names only; no values.
5. **Wire in.** Each new page gets added to its section page body, `02 Documentation Index` (in its place in the hierarchy), and `01 Start Here` where relevant.
   5a. **Track.** Tick the item in the Tracker and add a Log row in the same change.
6. **Confluence format.** Call `getContentFormatGuide` (`updateConfluencePage`) before writing. Create child pages with `createConfluenceContent`.

## Current tree (after reorganisation)

```
01 Start Here (+ Product Vision)
02 Documentation Index
03 Product & Workflows (+ Workflow Catalog + 6 workflow pages)
04 Architecture & System Design
05 Data Models & Configuration
06 API Reference & Documentation
07 AI Providers & Integrations
08 Frontend Development (+ Frontend Overview; End-User; Admin x7)
09 Testing & Debugging
10 Security, Performance & Operations (+ Operations, Deployment & Known Limitations)
```

## Existing coverage found in page bodies (reuse, do not rewrite)

| Topic                                                                    | Already covered by                                                                           |
| ------------------------------------------------------------------------ | -------------------------------------------------------------------------------------------- |
| Local startup (`docker compose up -d mongodb`, `./mvnw spring-boot:run`) | Configuration and Deployment (`491570`), Deployment & Infrastructure Guide (`786445`)        |
| Data migrations                                                          | Configuration and Deployment, Data Model (`295246`), Storage and Media Management (`753730`) |
| Cost tracking and limits for chat                                        | Agentic Chat Architecture (`720921`)                                                         |
| Instruction files API and `instructions` collection                      | API Reference (`688141`), MongoDB Database Schemas (`917505`)                                |
| Admin definition operations                                              | Admin Generation Operations (`328022`), Workflow Authoring Guide (`196641`)                  |
| Session auth, CSRF, CORS                                                 | Security & Authentication Deep Dive (`1114113`), API Reference                               |
| Out-of-scope list                                                        | Known Limitations and Scope (`557134`)                                                       |
| GenerationComposer behaviour                                             | UI/UX and Accessibility (`229409`)                                                           |
| Google OAuth                                                             | Mentioned only in Configuration and Deployment (no dedicated page)                           |
| Productions                                                              | Not covered anywhere                                                                         |
| Glossary, ADRs, roadmap, contributing                                    | Not covered anywhere                                                                         |

## Phase 0 - Accuracy audit (do first)

Several generated pages describe infrastructure that may not exist in this repo. Verify each against code and `compose.yaml`; delete or mark unverified content.

| #   | Page                                                               | Suspect content                                                                     | Verify against                                                            |
| --- | ------------------------------------------------------------------ | ----------------------------------------------------------------------------------- | ------------------------------------------------------------------------- |
| 0.1 | Environment Variables Reference (`950273`)                         | Cache, Email, Analytics & Monitoring, Database Performance variables                | `.env.example`, `backend/.../config/*Properties.java`, `application*.yml` |
| 0.2 | Deployment & Infrastructure Guide (`786445`)                       | Kubernetes, HPA, Ingress, Prometheus, ELK, GitHub Actions pipeline, Dockerfiles     | `compose.yaml`, `.github/`, repo for Dockerfiles                          |
| 0.3 | Tool Registration & Integration Guide (`295301`)                   | "Built-in tools" (database query, file ops, web search, API call, image generation) | `agent/AgentToolRegistry.java`, `AgentTool.java`, `PaidTool.java`, tool implementations |
| 0.4 | MongoDB Database Schemas (`917505`) vs Data Model (`295246`)       | Collection list, field names, TTL policies                                          | `@Document` classes, `*Indexes.java`                                      |
| 0.5 | Performance & Scaling Guide (`1081345`)                            | Numeric limits and caching claims                                                   | Properties classes, services                                              |
| 0.6 | Testing & Debugging Guide (`1146881`), Troubleshooting (`1179649`) | Duplicate "Troubleshooting Common Issues" sections; test commands                   | `backend/src/test`, `frontend` test scripts; keep one copy and link       |

Acceptance: each page lists only verified items; unverified sections are removed or tagged "Unverified".

## Phase 1 - High priority (start work)

### 1.1 Local Setup & Quick Start (new, under 01 Start Here)

- Consolidate from `491570` and `786445`; link, don't copy.
- Prerequisites (Java 21, Maven wrapper, Node, Docker), `compose.yaml`, `.env.example`, run backend, frontend, admin-frontend, run tests, first sign-in, first generation smoke test.
- Sources: `compose.yaml`, `backend/pom.xml`, `frontend/package.json`, `admin-frontend/package.json`, `.env.example`, `README.md`, `QUICK_REFERENCE.md`.

### 1.2 Repository Layout & Conventions (new, under 01 Start Here)

- Map: `backend/` packages (`admin`, `auth`, `chat`, `config`, `generation`, `image`, `instruction`, `logging`, `page`, `production`, `runninghub`, `storage`), `frontend/src`, `admin-frontend/src`, `docs/planning`, `resources/` (RunningHub workflow JSON), `pricing/`, `logs/`.
- Conventions: Java 21 + Spring Boot + Maven; React + TypeScript + Vite; MongoDB; storage only via `StorageService`; secrets in env vars; scope rules.
- Sources: `.github/copilot-instructions.md`, package listings.

### 1.3 Glossary (new, under 01 Start Here)

- Terms: Page, Production, Content generation, Content input/output, Generation definition, Workflow key, RunningHub, GenerationComposer (`.image-gen-prompt`, not `.chat-composer`), Library file, Instruction file, Agent loop, Tool registry, Agent event.
- Each term links to its deep page.

## Phase 2 - Feature pages with no coverage

| #    | New page                                      | Parent                                | Source files                                                                                                                                  | Notes                                                                                        |
| ---- | --------------------------------------------- | ------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------- |
| 2.1  | User Authentication (Google OAuth & sessions) | 10 Security, Performance & Operations | `auth/*`, `config/GoogleOAuthProperties.java`, `AuthProperties.java`, `SecurityConfiguration.java`, `frontend` auth usage                     | Link to Admin Authentication (`295275`); avoid repeating CSRF/CORS from `1114113`            |
| 2.2  | Pages Feature                                 | 03 Product & Workflows                | `page/*`, `PageListPage.tsx`, `PageDetailPage.tsx`, `PageEditorPage.tsx`, `docs/planning/page-content-fetching-plan.md`                       | Page-scoped route rule already in API Reference; link to it                                  |
| 2.3  | Productions Feature                           | 03 Product & Workflows                | `production/*`, `ProductionsPage.tsx`, `ProductionDetailPage.tsx`, `productionApi.ts`                                                         | Entirely undocumented; include indexes and API                                               |
| 2.4  | Media Library & Files                         | 03 Product & Workflows                | `LibraryPage.tsx`, `FilesPage.tsx`, `generation/LibraryFile*.java`, `MediaItemResponse.java`, `docs/planning/media-library-create-ux-plan.md` | Link to Storage and Media Management for key layout                                          |
| 2.5  | Instruction Files & Global Rules              | 07 AI Providers & Integrations        | `instruction/*`, `chat/GlobalRulesProvider.java`, `chat/InstructionToolHandler.java`, `instructionApi.ts`, root `*_INSTRUCTIONS.md`           | Extend, not replace, API Reference "Instruction files" section                               |
| 2.6  | Generation Definitions (data-driven composer) | 07 AI Providers & Integrations        | `generation/GenerationDefinition*.java`, `admin/AdminGenerationDefinitionController.java`, `GenerationComposerPage.tsx`, `generationApi.ts`   | Bridge between Workflow Authoring Guide and Admin Generation Operations; link both           |
| 2.7  | AI Cost Tracking & Pricing                    | 07 AI Providers & Integrations        | `chat/OpenAiCreditCalculator.java`, `ChatUsage.java`, `runninghub/RunningHubUsage.java`, `pricing/*.csv`                                      | Reuse "Limits and cost tracking" from `720921` by linking                                    |
| 2.8  | Data Migrations Runbook                       | 10 Security, Performance & Operations | `ContentGenerationsMigration`, `ContentMediaMigration`, `VideoGenerationsMigration`, `StorageKeysMigration`                                   | Consolidate scattered notes; one page listing each migration, trigger, idempotency, rollback |
| 2.9  | Logging & Request Tracing                     | 09 Testing & Debugging                | `logging/RequestLoggingFilter.java`, `logs/`, logging config                                                                                  | Link from Testing & Debugging Guide                                                          |
| 2.10 | Frontend Structure & Conventions              | 08 Frontend Development               | `frontend/src/{components,hooks,pages,*Api.ts,types.ts}`, `styles.css`, `styles-enhanced.css`, `admin-frontend/src`                           | Fill empty parents (below)                                                                   |

## Phase 3 - Fill empty container pages

| Page              | Id       | Problem      | Action                                                                                                                                                               |
| ----------------- | -------- | ------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| End-User Frontend | `229383` | Only a title | Add routes table (`/create`, `/create/gpt-image-gen`, `/create/rh/:workflowKey`, pages, library, files, productions, chat), page-to-API map, links to 2.10 and UI/UX |
| Admin Frontend    | `557081` | Only a title | Add summary of 7 child pages and the current limited capability (see `327970`)                                                                                       |

## Phase 4 - Process and decision docs

| #   | Page                          | Parent                          | Content                                                                                                                                                                                                                       |
| --- | ----------------------------- | ------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 4.1 | Contribution Workflow         | 01 Start Here                   | Branching, commits, PR checklist, test commands, doc-update rule. Confirm with the owner; do not invent policy                                                                                                                |
| 4.2 | Architecture Decision Records | 04 Architecture & System Design | Why MongoDB, Cloudflare R2 behind `StorageService`, RunningHub workflows, OpenAI Responses API agent loop, session cookie auth. Take rationale from git history and `docs/planning`; mark unknown rationale as "Not recorded" |
| 4.3 | Roadmap & Phase Status        | 01 Start Here                   | Phase 1 complete (agent loop); upcoming work only if approved by the owner                                                                                                                                                    |

## Phase 5 - Wire-up and clean-up

1. Update section pages 03, 04, 05, 07, 08, 09, 10 and `02 Documentation Index` with new children.
2. Update `01 Start Here` reading order to include 1.1-1.3 and 4.1/4.3.
3. Add "Related" links between overlapping pages (Admin Generation Operations ↔ Generation Definitions; Security ↔ User Authentication).
4. Fix leftover old section numbers inside leaf pages (e.g. "Related components" links).
5. Remove or link the duplicate "Troubleshooting Common Issues" sections.
6. Repo clean-up: root has many stale status docs (`DOCUMENTATION_*_COMPLETE.md`, `CONFLUENCE_STRUCTURE_UPDATE.md`, `plan-tech-documentation.md`). Ask the owner before archiving; `plan-tech-documentation.md` still describes the old numbering.

## Execution order

1. Phase 0 (accuracy) - prevents building on wrong content.
2. Phase 1 (1.1-1.3) - highest onboarding value.
3. Phase 2: 2.1, 2.3, 2.2, 2.4 first (user-facing features), then 2.5-2.10.
4. Phase 3, then Phase 4, then Phase 5.

## Definition of done

- Every item above exists once, with code citations, and is linked from its section page, the index and Start Here.
- No page describes features absent from the code.
- Index "Total pages" and "Last updated" lines match the tree.
- A new contributor can run the app and find any package's doc in under two clicks from Start Here.
