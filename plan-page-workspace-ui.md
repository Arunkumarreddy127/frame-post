# Plan: Page workspace UI improvements

Findings from a walkthrough of `/pages/:pageId` (Overview, Create, Library, Productions, Image composer, Files, Edit page). Not yet implemented. Video, Upscale, production detail and the file editor were not reviewed.

Status legend: `[ ]` open.

## Workspace shell (all page tabs)
- [ ] 1. Tab strip duplicates the sidebar page links (Overview / Create / Library / Productions). Keep one of the two.
- [ ] 2. Tab strip is narrower than the content card; "Close all" is detached and small.
- [ ] 3. Content shifts a few pixels when tabs appear. Reserve the tab row height.
- [ ] 4. Breadcrumb is small and light; current page is not emphasised and there is no link to the page Overview.
- [ ] 5. Sidebar tree: file names truncate (add tooltip or widen), group labels are tiny low-contrast uppercase, and the active state for "Instruction files" differs from the other rows.
- [ ] 6. Right chat panel history is tightly packed and not visually separated from global chats; "Older" lists ~15 untitled prompts.
- [ ] 7. Three-column layout leaves the centre card ~870px wide, which prevents the two-column composer layout from activating.

## Overview
- [ ] 8. About a third of the card is blank below "Instruction files".
- [ ] 9. Identity (avatar, name, "Page workspace") repeats the sidebar; Bio and description are near-duplicates.
- [ ] 10. "Open files" duplicates the sidebar link. Add useful content: recent generations, production count, quick actions (Create, Open Library).

## Create
- [ ] 11. Cards are tall and uneven; provider descriptions wrap to 5+ lines. Show provider names with a one-line description.
- [ ] 12. "Recommended" badge sits on its own line; make it inline.
- [ ] 13. Chevron floats mid-card, far from the title.

## Image composer
- [ ] 14. Sticky footer overlaps content; the price line runs into the attach/character-count row.
- [ ] 15. "Try an example" chips wrap unevenly; "Insert instruction file" select is heavier than the prompt field.
- [ ] 16. Three nested cards (header, step 01, prompt) push the prompt ~450px down; flatten.
- [ ] 17. Replace the large "Back to Create" button with a breadcrumb or text link.

## Library
- [ ] 18. First video tile has a grey strip under the preview.
- [ ] 19. "1 source" badge overlaps media; play icon is oversized on every video tile.
- [ ] 20. "20 shown · more available" pill is easy to miss and inconsistent with other counters.
- [ ] 21. Filter row controls have different heights.

## Productions
- [ ] 22. Landing on the page leaves it scrolled so the breadcrumb and tab strip are clipped.
- [ ] 23. Cards show an empty "Production" placeholder. Use the first item's thumbnail (needs a cover URL from the API).

## Instruction files
- [ ] 24. Rows are three lines tall; put name, scope and date on one line.
- [ ] 25. The Global group also appears in the sidebar tree on every page, which crowds it.
- [ ] 26. Delete icon is small, far from the name, with weak hover feedback.

## Edit page
- [ ] 27. Info banner sits tight against the heading; its blue left border is heavy.
- [ ] 28. Description and Bio are the same height; no section grouping.
- [ ] 29. Cancel and Save changes sit at opposite corners; group them to the right.
- [ ] 30. Character counters are tiny and low contrast.

## Previously deferred
- Page workspace avatar/thumbnail consistency.
- Library video tile grey gap (see item 18).
- Production cover images (see item 23).
