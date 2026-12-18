# test-repodae

## Running the frontend locally

Use Node.js 22.12 or later with npm. From the repository root, run

```sh
cd frontend
npm ci
npm run dev
```

Open [http://localhost:5173](http://localhost:5173) or the local URL printed by Vite if the port is busy.
The dashboard uses mock data by default, so you can run it without the backend.

For subsequent runs, use `npm run dev` from `frontend/`. Run `npm ci` again if `package-lock.json` changes.
Press `Ctrl+C` to stop the server.
