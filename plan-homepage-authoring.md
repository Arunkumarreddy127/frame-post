# Plan: Admin-authorable homepage

**Status:** Planned. Not yet approved to build.

## Goal

Admins can turn each homepage component on or off, reorder them and edit their titles from the admin frontend. Settings apply to all users.

## Components

| Key | Default order | Default title | Status |
|---|---|---|---|
| `greeting` | 1 | Hello, {username} | Existing |
| `checklist` | 2 | Getting started | Existing; a user's own dismissal still applies |
| `quickPrompt` | 3 | None | Existing; split from the Continue section |
| `createTypes` | 4 | Create | New; data from `getCatalog()` |
| `continue` | 5 | Continue | Existing |
| `recentCreations` | 6 | Recent creations | New; `listGenerations({}, { limit: 8 })`, image and video, links to Library |
| `shortcuts` | 7 | Shortcuts | Existing |

When `recentCreations` is on, `continue` hides its "Latest generation" card to avoid duplication.

A new kind of component still needs a code change. After that, admins can control it without a redeploy.

## Backend (`com.example.framepost.homepage`)

- One MongoDB document in `homepage_settings`: ordered `sections[{key, enabled, title}]`, `updatedBy`, `updatedAt`.
- Known keys and defaults are defined in code. With no document, return the defaults. Keys added later get their default; unknown stored keys are ignored.
- `GET /api/homepage`: signed-in users, using the same session check as other user endpoints.
- `GET` and `PUT /api/admin/homepage`: `AdminAuthService.requireSession`, as in `AdminMarkupController`. `SecurityConfiguration` permits all requests, so each handler must check the session.
- `PUT` replaces the whole list. Reject unknown, duplicate or missing keys and titles over 80 characters. A blank title means the default. Last write wins.

## Admin frontend

- `HomepageSettingsPage.tsx`, with a `/homepage` route and sidebar link in `main.tsx`.
- Each row has a switch, title input and up/down buttons (no drag-and-drop dependency).
- One Save button, plus Reset to defaults.

## User frontend

- Split `Homepage.tsx` into one component per key and render from the settings.
- Replace `{username}` in the greeting title. Render titles as plain text.
- If the settings request fails, use the defaults. Wait for it to resolve before rendering sections, to avoid flicker.
- Fetch data only for enabled sections.

## Steps

1. Backend settings, endpoints and service tests (defaults, merge, validation).
2. Split the existing homepage with no visual change.
3. Render from the settings.
4. Add the two new components.
5. Build the admin page.
6. Verify: backend tests, `npm run build` in both apps, `npm test` in `frontend`, and a manual toggle, reorder and rename check.

## Follow-up

Ask before updating Confluence (05 Data Models & Configuration, 06 API Reference, 08 Frontend Development) and the 02 Documentation Index.
