# GullyGroom

A Jabalpur multi-role salon appointment marketplace built with React, Vite, Tailwind CSS, TanStack Query, and React Router.

## Repository layout

- `gullygroom_frontend/` — Vite + React frontend application (mock mode via `localStorage`, plus HTTP API adapter boundary for Spring Boot)

## Run locally

```sh
cd gullygroom_frontend
npm install --legacy-peer-deps
npm run dev
```

Available scripts inside `gullygroom_frontend/`:

- `npm run dev` — start the Vite dev server on port 3000
- `npm run build` — build production assets to `dist/`
- `npm run preview` — preview the production build locally
- `npm run lint` — run ESLint
- `npm run test` — run Vitest unit and routing tests

## Configuration

Copy `gullygroom_frontend/.env.example` to `gullygroom_frontend/.env` if overriding defaults:

- `VITE_DATA_MODE=mock` (`mock` for local demo data, `http` for backend API mode)
- `VITE_API_BASE_URL=` (API base URL in `http` mode, defaults to `/api/v1`)
- `VITE_BASE_PATH=/` (base URL path for hosting)

## Demo accounts (mock mode)

Demo shortcuts are available on `/login`, and synthetic accounts also accept `Demo123!`:

- `customer@demo.local` — Customer
- `owner@demo.local` — Owner (shops 1/3/5)
- `owner2@demo.local` — Owner (shops 2/4)
- `staff@demo.local` — Staff
- `admin@demo.local` — Admin
