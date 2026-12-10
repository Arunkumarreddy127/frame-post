# AGENTS.md - Guidance for AI agents and new contributors

## Documentation lives on Confluence

Technical documentation for Framepost is on Confluence, not in this repository.

- **Start here:** [01 Start Here](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/295220)
- **Full page tree:** [02 Documentation Index](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/589972) (lists every page in hierarchy order)
- **Folder:** [Project Onboarding Documentation](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/folder/753700/Project+Onboarding+Documentation)

The Documentation Index is the source of truth for page names and links. If a link here goes stale, use the index.

## Before changing code

1. Read **Product Vision** (scope) and **Known Limitations and Scope** first.
2. Read the section that matches your task:

| Task | Read |
|---|---|
| Understand the product or a workflow | 03 Product & Workflows |
| Trace a request, generation or agent loop | 04 Architecture & System Design |
| Touch MongoDB, storage or env vars | 05 Data Models & Configuration |
| Add or change an API | 06 API Reference & Documentation |
| Add a provider workflow or agent tool | 07 AI Providers & Integrations |
| Change the user or admin UI | 08 Frontend Development |
| Test or debug | 09 Testing & Debugging |
| Auth, performance, deployment | 10 Security, Performance & Operations |

3. If the code and a Confluence page disagree, trust the code and tell the user so the page can be corrected.

## Accessing Confluence

If an Atlassian MCP server is available, read pages by URL or by id (the number at the end of the page URL). Otherwise open the links above in a browser.

## Keeping docs current

- When repository changes may affect documented behavior, ask the user whether the relevant Confluence page and the **02 Documentation Index** need to be updated. Update them only with the user's approval.
- Outstanding documentation work and its status are tracked in [`plan-documentation-gaps.md`](plan-documentation-gaps.md). Update the status there when you finish an item.
- Some generated pages are flagged for verification in that plan (Phase 0). Treat their claims about Kubernetes, caching, email, analytics and built-in agent tools as unverified until checked against code.

## Project rules

- Frontend: React, TypeScript, Vite. Backend: Java 21, Spring Boot, Maven.
- Persistence: MongoDB. Media: Cloudflare R2 only through the `StorageService` abstraction.
- Keep secrets in environment variables. Never commit `.env` or credentials, and never put secret values in documentation.
- Do not add Instagram, publishing, uploads, scheduling, analytics, comments, webhooks or dashboard functionality without explicit approval.
- Keep changes focused on explicitly requested features.
- Full workspace instructions and terminology (for example **GenerationComposer**) are in [`.github/copilot-instructions.md`](.github/copilot-instructions.md).
