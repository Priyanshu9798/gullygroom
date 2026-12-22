# GullyGroom

A Jabalpur multi-role salon appointment marketplace built with React, Vite, Tailwind CSS, TanStack Query, and React Router.

## Repository layout

- `gullygroom_frontend/` — Vite + React frontend application using the Spring Boot HTTP API by default
- `gullygroom_backend/` — Spring Boot 4.2.0 API, PostgreSQL/Flyway persistence, Redis, RS256 JWT security, and salon-management services

## Backend

The backend requires Java 21.

```sh
cd gullygroom_backend
$env:JAVA_HOME="C:\Users\priya\.jdks\azul-21.0.8"
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

Set PostgreSQL and Redis from `src/main/resources/application.yml` and the environment-specific profiles. Docker-based Testcontainers are required for PostgreSQL/Redis integration tests.

Module documentation:

- [Module 01 foundation](gullygroom_backend/docs/module-01-foundation.md)
- [Module 02 authentication](gullygroom_backend/docs/module-02-authentication.md)
- [Module 03 salon management](gullygroom_backend/docs/module-03-salon-management.md)
- [Module 03.1 frontend-backend integration](gullygroom_backend/docs/module-03.1-frontend-integration.md)
- [Module 03.2 2Factor SMS integration](gullygroom_backend/docs/module-03.2-sms-integration.md)
- [Module 03.2 stabilization](gullygroom_backend/docs/module-03.2-stabilization.md)
- [Phase 04 project handbook](docs/phase-04/README.md) covers team management, services, chairs and scheduling. Follow the [local setup guide](docs/phase-04/10-deployment-guide.md) to run these workflows.

## Run locally

```sh
cd gullygroom_frontend
npm install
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

- `VITE_DATA_MODE=http` (use `mock` only for legacy demos)
- `VITE_API_BASE_URL=` (API base URL in `http` mode, defaults to `/api/v1`)
- `VITE_BASE_PATH=/` (base URL path for hosting)

## Demo accounts (mock mode)

Demo shortcuts are available on `/login`, and synthetic accounts also accept `Demo123!`:

- `customer@demo.local` — Customer
- `owner@demo.local` — Owner (shops 1/3/5)
- `owner2@demo.local` — Owner (shops 2/4)
- `staff@demo.local` — Staff
- `admin@demo.local` — Admin
