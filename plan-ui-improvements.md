# Plan: UI improvements

Source: UX walkthrough of `http://localhost:5173/` (Home, Files, Create, Library, Pages, page workspace, Productions).
Scope rule: visual and interaction polish only. No new product features (see AGENTS.md).
Status legend: `[ ]` not started, `[~]` in progress, `[x]` done, `[!]` blocked.

## How to track status

- The checkbox on each item (U1...U14) is the single source of truth. Change it when work starts, finishes or is blocked.
- When an item changes state, append the PR/commit and a short note to its line, for example `- [x] **U2 ...** (PR #123, 2026-12-20)`. For `[!]`, say what blocks it.
- Add a row to the Progress log below for every state change.
- Update the Summary counts when items change state.

### Summary

| Phase | Total | Not started | In progress | Done | Blocked |
|---|---|---|---|---|---|
| 1 Consistency foundations | 4 | 4 | 0 | 0 | 0 |
| 2 Page-specific polish | 5 | 5 | 0 | 0 | 0 |
| 3 Accessibility | 3 | 3 | 0 | 0 | 0 |
| 4 Responsive and feedback | 2 | 2 | 0 | 0 | 0 |
| **Total** | 14 | 14 | 0 | 0 | 0 |

### Progress log

| Date | Item | Change | Reference / notes |
|---|---|---|---|
| 2026-12-15 | all | Plan created, all items not started | - |

## Goal

A consistent, accessible, responsive interface where primary actions, headers and cards look and behave the same on every page.

## Phase 1 - Consistency foundations

- [ ] **U1 Page header pattern.** Single component for eyebrow, title, description and primary action. Use `h1` for every page title (Library and Pages currently use `h2`). Drop eyebrows that duplicate the title.
- [ ] **U2 Primary button style.** One style for "New page", "New file", "+ New Production": same fill, size, optional leading icon, no "+" in label text.
- [ ] **U3 Layout width and spacing.** Cap content width or use a responsive grid so list pages do not leave large empty areas. Align card radius, padding and gaps across Home, Create, Pages, Productions.
- [ ] **U4 Navigation.** Reorder to follow the workflow (Home, Create, Library, Productions, Pages, Files), add icons, show a dropdown indicator on the user chip, and make the Chat toggle label match its state.

## Phase 2 - Page-specific polish

- [ ] **U5 Library.**
  - Metadata under thumbnails: prompt snippet, created date, model.
  - Search and sort controls.
  - Pagination or infinite scroll (replace the implied 20-item cap).
  - Consistent filter capitalisation ("All media", "Outputs", "Inputs").
  - Tooltips for "Has source" and "Group by generation".
  - Higher-contrast "1 source" badge.
  - Consistent thumbnail aspect ratio with cover cropping.
- [ ] **U6 Productions cards.** Collage of the first four items, item count, last-updated date, fixed footer padding and divider.
- [ ] **U7 Files list.** Larger hit targets for edit and delete, a content preview line, and a scope label that adds information once non-global files exist.
- [ ] **U8 Create forms.** Remove the redundant "PROMPT" label next to "Describe your creation". Review required `*` marks on defaulted fields. Show the character counter only near the limit. Add shortcuts in the prompt toolbar.
- [ ] **U9 Page workspace.** Clearer separation between page overview, instruction files and the page-scoped sidebar. Consistent tab strip styling.

## Phase 3 - Accessibility

- [ ] **U10 Contrast audit** of grey helper text, eyebrow labels and badges against WCAG AA.
- [ ] **U11 Focus and labels.** Visible focus rings on all interactive elements. Accessible names on icon-only buttons. Remove the duplicated "Attach images or PDFs" element in the chat composer.
- [ ] **U12 Click targets.** One clear target per list item; no nested clickable regions.

## Phase 4 - Responsive and feedback

- [ ] **U13 Chat panel responsiveness.** Below roughly 1100px it becomes a drawer. Add a mobile navigation menu.
- [ ] **U14 Loading and status.** Skeleton loaders for lists and media grids. Toasts for generation started, completed and failed. Persistent in-progress indicator for long generations.

## Notes

- Existing `frontend/src/styles-enhanced.css` already contains shared styling; extend it rather than adding a parallel stylesheet. Verify before editing.
- The GenerationComposer (`.image-gen-prompt`) is a distinct component from the chat `.chat-composer`; U8 and U11 must be applied to the correct one.

## Acceptance

- Every page uses the shared header and button styles.
- Lighthouse or axe checks show no contrast or missing-name errors on the audited pages.
- Layout works from 360px to 1920px wide.

## Documentation follow-up

If this ships, ask the user whether Confluence "08 Frontend Development" and the 02 Documentation Index need updating (AGENTS.md).
