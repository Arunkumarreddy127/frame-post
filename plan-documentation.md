# Framepost Documentation Plan

Track each documentation topic as an individual Confluence page or page group under the project's documentation hierarchy.

## Documentation checklist

- [x] **System Architecture** — Document the React/Vite frontend, Spring Boot backend, MongoDB, Cloudflare R2, OpenAI, and RunningHub boundaries.
- [x] **Generation Lifecycle** — Document request validation, provider execution, persistence, webhooks/polling, SSE updates, and downloads.
- [x] **Data Model** — Document users, pages, conversations, generations, inputs, outputs, ownership, and global/page scope.
- [x] **Agentic Chat Architecture** — Document `AgentLoopClient`, `ToolRegistry`, event persistence, and multi-turn tool execution.
- [x] **API Reference** — Document generation, media, page-scoped, chat, authentication, and event-stream endpoints.
- [x] **Storage and Media Management** — Document `StorageService`, R2 object keys, input/output linking, and download behavior.
- [x] **Workflow Authoring Guide** — Document RunningHub JSON definitions, mappings, transforms, validation, and workflow environment IDs.
- [x] **Configuration and Deployment** — Document environment variables, secrets, OpenAI model allowlists, RunningHub setup, MongoDB, R2, and webhook requirements.
- [x] **UI/UX and Accessibility** — Document `GenerationComposer`, responsive layouts, validation, status feedback, and accessibility practices.
- [x] **Known Limitations and Scope** — Document unverified integrations, migration requirements, and explicitly excluded product features.

## Admin frontend documentation

These pages should live under a separate **Admin Frontend** parent page and should not be mixed with end-user frontend documentation.

- [x] **Admin Frontend Architecture** — Document the admin application structure, routes, shared components, and backend boundaries.
- [x] **Admin Authentication and Authorization** — Document admin login, session handling, roles, permissions, and protected routes.
- [x] **Admin User and Page Management** — Document administrative user, page, ownership, and access-management flows.
- [x] **Admin Generation Operations** — Document generation visibility, status inspection, troubleshooting, and operational controls.
- [x] **Admin API and Data Flows** — Document admin-specific API calls, request/response models, and MongoDB-backed workflows.
- [x] **Admin UI/UX and Accessibility** — Document admin navigation, tables/forms, feedback states, responsive behavior, and accessibility.
- [x] **Admin Limitations and Scope** — Document unavailable controls, destructive-action safeguards, audit expectations, and out-of-scope operations.

## Onboarding-first Confluence hierarchy

The previous Confluence hierarchy is intentionally ignored. Documentation is now organized by the order a new contributor or AI agent should learn the project:

```text
Frame-Post/
└── Project Onboarding Documentation/
    ├── 00 Start Here/
    │   ├── Vision [existing; moved here]
    │   └── Known Limitations and Scope [planned]
    ├── 01 Architecture/
    │   ├── System Architecture [existing; moved here]
    │   ├── Data Model [planned]
    │   ├── Generation Lifecycle [planned]
    │   └── API Reference [planned]
    ├── 02 Product Workflows/
    │   ├── Content-Generation Workflows [existing; moved here]
    │   │   ├── GPT Image Generation [existing]
    │   │   ├── Minimax H3 - FF Image to Video [existing]
    │   │   ├── Minimax H3 - Single Image Reference [existing]
    │   │   ├── Minimax H3 - Best Action Turbo Ref2V [existing]
    │   │   ├── SeedVR2 - Video Upscale [existing]
    │   │   └── Qwen Image 2.1 [existing]
    │   └── Storage and Media Management [planned]
    ├── 03 AI and Integrations/
    │   ├── Agentic Chat Architecture [planned]
    │   ├── Workflow Authoring Guide [planned]
    │   └── Configuration and Deployment [planned]
    ├── 04 Frontends/
    │   ├── End-User Frontend [structure created]/
    │   │   └── UI/UX and Accessibility [planned]
    │   └── Admin Frontend [structure created]/
    │       ├── Admin Frontend Architecture [planned]
    │       ├── Admin Authentication and Authorization [planned]
    │       ├── Admin User and Page Management [planned]
    │       ├── Admin Generation Operations [planned]
    │       ├── Admin API and Data Flows [planned]
    │       ├── Admin UI/UX and Accessibility [planned]
    │       └── Admin Limitations and Scope [planned]
    └── 05 Operations and Scope/
        ├── Configuration and Deployment [planned]
        └── Known Limitations and Scope [planned]
```

The new top-level folder and category pages are structural onboarding containers. Existing pages were moved into their new locations; planned pages will be created and checked off as their documentation is completed.

## Existing documentation

- [x] **Project Vision** — Confluence page created under the project documentation hierarchy.
- [x] **Content-Generation Workflows** — Parent page and individual workflow pages created with configured fields and live database observations.

## Tracking guidance

For each completed item:

1. Create or update the corresponding Confluence page.
2. Verify the page against the current repository implementation.
3. Mark the item complete here.
4. Record any follow-up gaps under **Known Limitations and Scope**.
