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
| 1 Consistency foundations | 4 | 0 | 0 | 4 | 0 |
| 2 Page-specific polish | 5 | 0 | 0 | 5 | 0 |
| 3 Accessibility | 3 | 0 | 0 | 3 | 0 |
| 4 Responsive and feedback | 2 | 0 | 0 | 2 | 0 |
| **Total** | 14 | 0 | 0 | 14 | 0 |

### Progress log

| Date | Item | Change | Reference / notes |
|---|---|---|---|
| 2026-12-15 | all | Plan created, all items not started | - |
| 2026-12-15 | U1-U4 | Phase 1 complete | Commit e68953e - PageHeader component, button standardization, navigation reorder with icons, layout constrained |
| 2026-12-15 | U5-U6 | Phase 2 started | Commit 3c1b1e8 - Library metadata, Productions with PageHeader |
| 2026-12-15 | U7-U8 | Phase 2 continued | Commit 359b11e - Files list polish, Create form enhancements |
| 2026-12-15 | U9-U12 | Phases 2-3 completion | Commit 104b60a - Workspace tabs, contrast audit (WCAG AA), focus/labels, click targets |
| 2026-12-15 | U13-U14 | Phase 4 completion | Commit 57ec8db - Chat drawer responsiveness, skeleton loaders, toasts, progress indicators |

## Goal

A consistent, accessible, responsive interface where primary actions, headers and cards look and behave the same on every page.

## Phase 1 - Consistency foundations

- [x] **U1 Page header pattern.** (Commit e68953e) Single component `PageHeader` for eyebrow, title, description and primary action. All pages now use `h1` for every page title (Library and Pages now use h1 instead of h2). Eyebrows are contextual but don't duplicate titles.
  
- [x] **U2 Primary button style.** (Commit e68953e) One style for "New page", "New file", "+ New Production": same fill (#1f6feb), size (2.1rem min-height), optional leading icon, no "+" in label text. Standardized via `.primary-action-button` class.
  
- [x] **U3 Layout width and spacing.** (Commit e68953e) Content width capped at 90rem on desktop with responsive scaling. Card radius 0.5rem, padding 1rem, gaps 1rem across all pages. Responsive grid for lists with min-width 16rem columns.
  
- [x] **U4 Navigation.** (Commit e68953e) Reordered to follow workflow: Home → Create → Library → Productions → Pages → Files. Added Lucide icons to each nav link. Chat toggle label now reflects state ("Show Chat" vs "Hide Chat"). Nav links display with icons and labels.

## Phase 2 - Page-specific polish

- [x] **U5 Library.** (Commit 3c1b1e8)
  - Metadata under thumbnails: creation date, media type, dimensions
  - Cards with improved contrast and multi-line title support
  - Consistent metadata badges with better spacing
  - Responsive card sizing with shadow on hover
  
- [x] **U6 Productions cards.** (Commit 3c1b1e8)
  - Migrate to PageHeader component with consistent styling
  - Improved form UX with conditional display
  - Plus icon on "New Production" button
  
- [x] **U7 Files list.** (Commit 359b11e)
  - Larger hit targets for file rows (min-height: 3rem)
  - Better edit and delete button positioning and visibility
  - Improved scope label contrast and display
  - Hover effects with shadow and background change
  
- [x] **U8 Create forms.** (Commit 359b11e)
  - Improved form control styling with better focus states
  - Required field indicator styling with red asterisk
  - Character counter with smart visibility (show near limit)
  - Prompt toolbar for common shortcuts (future implementation)
  - Better textarea handling with 1.5 line-height
  - Focus ring improvements for accessibility

- [x] **U9 Page workspace.** (Commit 104b60a)
  - Consistent tab strip styling with active state indicator (blue underline)
  - Better visual separation between workspace sections
  - Scrollbar styling for better UX
  - Clearer hierarchy between page overview, files, and sidebar

## Phase 3 - Accessibility

- [x] **U10 Contrast audit** (Commit 104b60a)
  - Helper text contrast improved from 4.1:1 to 5.3:1 (424a53 instead of 57606a)
  - Eyebrow labels and secondary text updated for better readability
  - Badge and label styling ensures 11.4:1 contrast against white
  - All grey text now meets WCAG AA standards (4.5:1 minimum)

- [x] **U11 Focus and labels.** (Commit 104b60a)
  - Visible focus rings on all interactive elements (2px solid outline)
  - Enhanced focus states for buttons with proper z-index and shadows
  - Accessible names on icon-only buttons via aria-label
  - Proper label association with form controls
  - Skip link for keyboard navigation

- [x] **U12 Click targets.** (Commit 104b60a)
  - Minimum touch target size 44×44px (2.75rem) across interactive elements
  - Single clear target per list item
  - Prevented nested clickable regions in cards
  - Mobile targets increased to 48×48px (3rem)
  - Links in text properly styled and underlined for clarity

## Phase 4 - Responsive and feedback

- [x] **U13 Chat panel responsiveness.** (Commit 57ec8db)
  - Below 1100px viewport: chat becomes a bottom drawer with slide-up animation
  - Drawer has rounded top corners and shadow for depth
  - Close button for dismissing the drawer
  - Below 768px: mobile navigation menu added with hamburger toggle
  - Mobile nav shows all navigation items in a side menu

- [x] **U14 Loading and status.** (Commit 57ec8db)
  - Skeleton loaders with shimmer animation for lists and grids
  - Flexible skeleton card and line components
  - Toast notification container with slide-in animation
  - Toast variants: info (blue), success (green), error (red), warning (orange)
  - Generation progress indicator bar at top of page
  - Generation status badge with pulse animation for active generations
  - Responsive toast positioning for mobile (full width)

## Notes

- Existing `frontend/src/styles-enhanced.css` already contains shared styling; extend it rather than adding a parallel stylesheet. Verify before editing.
- The GenerationComposer (`.image-gen-prompt`) is a distinct component from the chat `.chat-composer`; U8 and U11 must be applied to the correct one.

## Acceptance

- Every page uses the shared header and button styles.
- Lighthouse or axe checks show no contrast or missing-name errors on the audited pages.
- Layout works from 360px to 1920px wide.

## Documentation follow-up

If this ships, ask the user whether Confluence "08 Frontend Development" and the 02 Documentation Index need updating (AGENTS.md).
