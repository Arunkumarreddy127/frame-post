# Framepost Admin Frontend

Standalone Vite frontend for the Framepost admin console. It provides admin
authentication, generation definitions, and the cost catalogue (USD prices per
generation option combination, used for pre-generation estimates). TBD
combinations have no price until an admin enters one.

## Development

```bash
npm install
npm run dev
```

Set `VITE_API_BASE_URL` when the backend is not available at ``.
The backend must include the admin frontend origin in `FRONTEND_URL`and have`ADMIN_BOOTSTRAP_USERNAME`/`ADMIN_BOOTSTRAP_PASSWORD` set for the first startup.
