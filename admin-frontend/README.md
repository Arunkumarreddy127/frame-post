# Framepost Admin Frontend

Standalone Vite frontend for the Framepost admin console.

## Development

```bash
npm install
npm run dev
```

Set `VITE_API_BASE_URL` when the backend is not available at `http://localhost:8080`.
The backend must include the admin frontend origin in `FRONTEND_URL` and have
`ADMIN_BOOTSTRAP_USERNAME` / `ADMIN_BOOTSTRAP_PASSWORD` set for the first startup.
