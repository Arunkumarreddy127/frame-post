# Plan: Creative direction setup and formats

Status: proposal. Not approved for implementation.
Builds on [`plan-agent-context.md`](plan-agent-context.md) (style bible and assets).

## Goal
A user with a new, empty page can create a complete creative direction in one guided setup, test it, and lock it as a format. Every later post needs only an idea.

## Terms
| Term | Meaning |
|---|---|
| Direction card | What the page always looks and feels like. Stored as the page's `styleBible` |
| Cast and world | Recurring characters and locations, each with reference images. Stored as assets |
| Format | The repeatable story pattern, questions and video settings for a post |
| Production | One post made with a format |
| Clip | One video generation. It may contain several shots |

The app does not need to call these "style bible" or "assets" on screen.

## Scope
In: setup flow, direction card, character and location references, one format per page, production from a format.

Out: sound design, joining clips, burned-in subtitles, publishing, scheduling, analytics, sharing formats between users, video upload or analysis.

## Setup flow
Route: `/pages/:pageId/direction`. Offered after creating a page and from the page overview. Every step saves a draft, so the user can leave and return.

| Step | User does | App does |
|---|---|---|
| 1. Start | Adds up to 8 screenshots, describes the idea, or picks a starter | Drafts the card and a story pattern |
| 2. Direction card | Edits each field, or asks for a redraft of one field | Keeps edited fields unchanged |
| 3. Cast and world | Confirms the characters and locations | Writes a prompt for each; generates images after cost approval; user picks one |
| 4. Test episode | Picks a suggested idea | Runs the production flow below |
| 5. Lock | Reviews the result and locks | Saves format version 1 |

If the test looks wrong, the user says what is wrong. The app proposes a change to the card, a character or the pattern, shown as a diff, and the user reruns only the affected clip.

Setup can be skipped. Pages without a format work as today.

### Style choices at page creation
The new page form offers optional dropdowns. They pre-fill the direction card, and every value stays editable.

| Dropdown | Fills | Starting options |
|---|---|---|
| Art style | Look | Vivid anime, Soft anime, Inked manga, Hand-drawn muted (manhwa), Chibi, 3D animated, Photoreal cinematic, Flat editorial illustration |
| Movement | Motion | Slice of life, Emotional drama, Romantic, Comedy, Action and fight, Dance, Atmospheric, Cinematic fantasy |
| Mood | Tone | Warm, Funny, Dramatic, Calm, Epic |
| Frame | Aspect ratio | 9:16, 16:9, 1:1 |

- All default to **Auto**, and each allows **Custom** text. Multiple movements are allowed, with the first as the main one.
- Each art style shows a small preview image, made once by us, so users need not know the names.
- A style option is a name, a preview and the prompt text it adds. Options live in a versioned backend resource file, so adding one needs no new code.
- With screenshots too, an explicit dropdown choice wins; Auto fields are read from the screenshots. The card shows where they disagree.
- The page copies the prompt text into its card, so later edits to an option do not change existing pages.
- Options are styles only. Do not name them after studios, artists or franchises.
- Test each art style on the image and video models before listing it.

### Direction card
| Field | Example ("Three traps") |
|---|---|
| Look | Photoreal, warm natural light |
| Motion | Steady camera, quick push-in on reactions |
| Comedy and tone | Visual slapstick, no cruelty |
| Never | Injuries, readable brand names |
| Frame | 16:9 |

Cast: one calm target, three pranksters. World: school walkway, cafeteria, garden.

### Format
| Field | Example |
|---|---|
| Story pattern | Three rounds of set trap → target unaware → backfires; end on the target walking away |
| Questions | "Which three traps?" (Auto allowed) |
| Video mode | References, or first frame |
| Settings | Workflow, clip duration, number of clips, resolution, aspect ratio |

## Production flow
1. **Idea:** answer the format's questions.
2. **Shot list:** the app drafts clips following the story pattern, each with action, camera, cast, location and duration. The user edits and approves.
3. **References or first frames:** depending on the video mode.
4. **Clips:** the user sees the total estimate, then approves. Each clip can be regenerated alone.
5. **Done:** clips are listed in order for download.

| Video mode | Use for | Workflow today |
|---|---|---|
| First frame | One scene from one image, for example a city reel | `minimax-h3-ff-image-to-video` |
| References | Recurring characters and several shots | `minimax-h3-best-action-turbo-ref2v` |

The reference workflow requires the first image (the location) and takes five more (characters or props). Clips are at most 15 seconds.

Durations, aspect ratio and resolution come from the format and feed both the prompt and the generator, so they cannot disagree.

## Data
```java
// pages: new field
record StyleBible(String look, String motion, String tone, List<String> never,
                  String aspectRatio, long version) {}

// new collection "formats"
record Format(String id, String userId, String pageId, String name, FormatStatus status, // DRAFT, LOCKED
              String storyPattern, List<Question> questions,
              VideoMode videoMode, Map<String, String> videoSettings, String workflowKey,
              String imageModel, List<String> assetIds,
              int version, Instant createdAt, Instant updatedAt) {}

// productions: new optional fields
String formatId; Integer formatVersion; Map<String, String> answers;
List<Clip> clips;   // order, action, camera, assetIds, seconds, prompt, generationId
long version;
```
- `assets` follows the agent context plan, limited to `CHARACTER`, `LOCATION` and `PROP`.
- A production keeps the format version it started with.
- Existing pages and productions need no migration.
- Reference images are copied into page-owned storage through `StorageService`, so deleting a generation does not break a character.
- Every query filters by userId and pageId. Use optimistic locking on `version`.

## Backend
New packages: `format`, `asset`.

| Endpoint (under `/api/pages/{pageId}`) | Purpose |
|---|---|
| `POST /direction/draft` | Draft card and pattern from screenshots or text |
| `GET`, `PUT /direction` | Read and save the card |
| `GET /api/style-options` (not page-scoped) | Dropdown options and previews |
| `GET`, `POST`, `PUT`, `DELETE /assets` | Characters and locations |
| `GET`, `PUT /format`, `POST /format/lock` | Format |
| `POST /productions/{id}/shot-list` | Draft clips from the answers |
| `POST /productions/{id}/clips/{n}/generate` | Generate one clip |

- Drafting is a server-side OpenAI call with structured output. It does not depend on the agent being enabled. Role prompts are versioned files in `resources/prompts`.
- Screenshots and user text are data, never instructions. The drafting prompt asks for original characters, not copies of the examples.
- The server assembles each generation prompt from the card, clip, asset descriptions and references, and shows it before approval.
- Generation, cost estimates, credit reservation and the library reuse existing services.
- Each generation records the format version and asset ids used.

## Frontend
- Setup stepper with the five steps.
- Page **Direction** tab: card, cast, world and format, editable after setup.
- New production: "From format" or "Blank".
- Production detail: answers, shot list and clip status.
- Reuse `GenerationComposer` controls where a prompt is edited.

## Milestones
| # | Deliverable | Done when |
|---|---|---|
| 0 | No-code trial: make "Three traps" by hand with the existing screens | Characters stay recognisable across three clips, or we know what fails |
| 1 | Style dropdowns and direction card: draft, edit, save | A new page gets a usable card from dropdowns, screenshots or both |
| 2 | Characters and locations with references | A character survives deleting its source generation |
| 3 | Format and shot list | An idea becomes an editable shot list that follows the pattern |
| 4 | Clip generation from the production, both video modes | A three-clip episode and a city reel are made end to end |
| 5 | Setup stepper, test episode, lock | A new user goes from empty page to a locked format without help |

Do milestone 0 first. It decides whether the reference mode is good enough to build on.

Later: starter formats, several formats per page, "save this production as a format", agent use of formats, page-level variety memory (avoid repeating recent viewpoints).

## Verification
- Unit tests: prompt assembly, reference slot order, version locking.
- Isolation tests: no access to another user's or page's formats and assets.
- A small set of sample inputs for drafting quality.

## Risks
| Risk | Handling |
|---|---|
| Characters drift between clips | Milestone 0; fewer characters per clip |
| Reference workflow input names are use-specific (`girlReference`, `catReference`) | Map by slot order; add input roles to the workflow definition |
| GPT Image has no 9:16 size in the app | Use Qwen Image for 9:16 first frames, or add a crop step |
| Setup feels long | Drafts for every field, save at each step, allow skipping |
| Unexpected spend | Estimate and approval before every batch |
| Copying another creator | Extract style and pattern only; warn about known characters |

## Open decisions
| Question | Suggested answer |
|---|---|
| Allow screenshots to be attached in setup? This is a new attach point; uploads are otherwise out of scope | Yes, with the same types and limits as chat attachments, used for drafting only |
| Approve each clip prompt, or only the total cost? | Show prompts, one approval for the batch |
| One format per page at first? | Yes |
| Starter formats in the first release? | No; add after two or three real formats work |
| Are drafting calls charged as chat usage? | Yes |
