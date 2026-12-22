# Health Monitoring Platform

## Running the frontend locally

Use Node.js 22.12 or later with npm. From the repository root, run

```sh
cd frontend
npm ci
npm run dev
```

Open [http://localhost:5173](http://localhost:5173) or the local URL printed by Vite if the port is busy.
The development server uses mock data by default, so you can run it without the backend.

For subsequent runs, use `npm run dev` from `frontend/`. Run `npm ci` again if `package-lock.json` changes.
Press `Ctrl+C` to stop the server.

## Connecting the dashboard to the API

Production builds use the [services API](contracts/openapi.yaml) by default.
To use the same API during development, add the following line to `frontend/.env.local`
and restart `npm run dev` from `frontend/`.

```dotenv
VITE_USE_MOCKS=false
```

Vite proxies `/api` to `http://localhost:8080`. The backend must implement
`GET /api/v1/services?healthType=all&criticality=all`. To use another API root,
set `VITE_API_BASE_URL` to the URL ending in `/api` (the client appends `/v1/services`).
Set `VITE_USE_MOCKS=true` to explicitly use local data. Vite reads these settings
at startup or build time.

The dashboard refreshes on filter changes, on **Refresh now**, and 30 seconds after
each request completes. Refreshing reads the latest snapshot without triggering a poll.
