# Phase 09C: frontend performance, focused local assessment

## Decision and scope

**FOCUSED LOCAL IMPLEMENTATION COMPLETE; browser measurement PARTIAL.** Starting branch `feature/phase-09-performance-optimization`, HEAD `03a0bf8c4325b19a04a12d7228ae072db213ee02`. One customer bundle split was implemented; the administrator app required no evidence-supported code change. Option A remains in force: React Query and optimized PostgreSQL, with Redis reserved for security and SMS controls. Phase 09B.2/B.3 remain deferred. This is neither a hosted performance result nor production acceptance.

## Architecture and request inventory

Both applications use React 19, Vite 8, React Router 7, TanStack Query 5, a shared API-client pattern, role guards, route-level `React.lazy`, Suspense skeletons, and Vitest/jsdom. The customer app uses JSX and has public, customer, owner and staff routes in `src/App.jsx`; the separate administrator app uses a TypeScript app shell in `src/App.tsx` and lazy administrator, finance, campaign and security views. Each app creates one QueryClient at its root with `retry: false`, `staleTime: 30s`, and `refetchOnWindowFocus: false`. There is no persistent React Query storage. Customer and administrator clients are separate builds and separate in-memory caches.

The customer API client (`gullygroom_frontend/src/lib/api/client.js`) owns request/refresh coordination; its refresh uses a module-level in-flight promise and browser lock when available. The administrator client has the corresponding coordination in its own module. The server continues to validate live sessions and roles. `useCommand` clears query state on login, logout, demo login and reset in both apps; other commands currently invalidate all queries. This broad invalidation is a candidate for a command-by-command audit, but changing it without complete mutation-to-query coverage could leave prices, bookings or permissions stale. No such policy was changed.

| Workflow | Source and request pattern | Freshness / risk |
| --- | --- | --- |
| Customer home | `features/public/home.jsx`: featured `api.list({})`, key `['shops','featured']` | 60s stale; public list request on cold mount. |
| Discovery/search | `features/public/catalog.jsx`: infinite `api.list(filters,page,signal)`, key `['shops',filters]` | 60s stale; URL filters reset page. Browser AbortSignal passed. Search text updates immediately; live navigation waits 260ms and suggestions wait 220ms. Backend work already begun may survive abort. |
| Detail/media/reviews | `features/public/catalog.jsx`: shop and media queries | Shop 60s; media 120s. Public detail/reviews require separate responses; exact cold request count depends on route and enabled queries. |
| Booking | `features/booking/wizard.jsx`, customer workspace, visits | Shop 60s; availability 0 stale. Quote/hold remain authoritative server operations. No new retry or speculative prefetch was added. |
| Owner/staff | `features/workspace/owner.jsx`, `staff.jsx`, shared `useCommand` | Workspace data and booking mutations may cause broad refetch; narrowing requires mutation coverage. |
| Administrator | `features/workspace/admin`, finance/campaign/security lazy routes, `lib/api/useInbox.js` | Inbox count polls while active at 25s, backs off to at most 120s on errors, with no background polling. No critical polling interval was reduced. |

These are source-level request expectations, **not measured browser request counts**. A cold home route expects at least one featured list query; a repeated mount within its 60s freshness window can reuse that key. The exact number of network requests and bytes on representative routes was not captured because local Chrome headless launch hit a Crashpad profile access-denied error and no seeded backend was running. Before/after API counts and estimated SQL/Redis savings are therefore **not established**; the bundle split alone does not claim backend savings. Phase 09A's 9 SQL executions and approximately three Redis commands for a public list are illustrative per-request multipliers only, not Phase 09C savings.

## Production build evidence

Commands: `npm.cmd run build` in each application before edits, then in the customer application after the split. Vite configuration and dependencies were held constant. Vite's raw and gzip output (decimal kB) was summed across emitted chunks; this sum is **not** the initial download. Build durations vary with local cache and are not a reliable performance comparison.

| Artifact | Before | After | Interpretation |
| --- | ---: | ---: | --- |
| Customer entry JS raw / gzip | 464.50 / 144.22 kB | 336.17 / 105.22 kB | 128.33 / 39.00 kB less in entry chunk. |
| Customer auth route JS raw / gzip | Bundled in entry | 128.05 / 39.35 kB | Loaded on auth route; extra chunk request. |
| Customer all JS raw / gzip | 1,216.56 / 364.31 kB, 18 chunks | 1,217.27 / 366.01 kB, 21 chunks | Total emitted output essentially unchanged. |
| Customer CSS raw / gzip | 80.06 / 15.25 kB | 80.06 / 15.25 kB | Unchanged. |
| Administrator entry JS raw / gzip | 436.55 / 138.67 kB | No source change | Finance, campaign and security routes already split. |
| Administrator all JS raw / gzip | 672.24 / 212.90 kB, 9 chunks | No source change | Full application output. |
| Administrator CSS raw / gzip | 82.32 / 15.49 kB | No source change | No new measurement required. |

Customer chart chunk was 381.67 kB raw / 101.48 kB gzip in both builds and was already lazy in owner workspace. Brotli comparison and actual navigation transfer sizes were not captured. The pre-edit customer build took 2.75s, after build 1.20s, and administrator build 1.69s; these are single local build observations, not runtime latency gains.

### Confirmed change

`App.jsx` formerly imported `AuthPage` and `RequireRole` from one eager `features/auth/auth.jsx` module. That module imports React Hook Form, Zod and its resolver, so public entry loading carried sign-in code. `RequireRole` now lives in its own module; the auth form is lazy loaded on auth routes. The original guard behavior and named export remain available. Direct-route routing tests now await the lazy screen. No route, backend contract, auth state, session policy or UI copy changed. The extra auth chunk can increase login route loading; its browser impact remains unmeasured.

## Search, booking, rendering and media findings

The search bar already has trailing live navigation debounce (260ms), suggestions debounce (220ms), URL-driven filters, pagination reset and an AbortSignal for list requests. React Query keys separate filter states, so a late old response cannot populate a new filter key. No search timing change was justified without a browser interaction trace. Availability remains zero stale. The booking and finance flows were not changed. The existing chart lazy load and page-sized lists avoid an obvious initial owner-chart download; no measured long-task or list-render profile justified memoization or virtualization.

`OptimizedImage` supplies dimensions, lazy loading by default and high fetch priority for marked priority images. The production output includes responsive WebP assets, including a 96.08 kB raw 1024px image and 66.51 kB hero asset. Browser image requests, LCP, CLS, INP and storage latency were not measured. Phase 09D should profile actual image variants and priority on local production pages before changing the pipeline.

## Verification and remaining work

- Customer focused routing/auth/workspace test run: 35 passing methods. An earlier run of the same 35 had 3 failures from lazy-screen test timing and moved export; those were fixed. Full customer suite: 144 passing methods, including the same 35. **Unique customer methods: 144; passing executions: 179 across the two green runs; one earlier failing run of 35.**
- Administrator full suite: 147 passing methods in one run. **Total unique methods across applications: 291; successful executions: 326.** Mocked/jsdom tests do not prove hosted API behavior.
- Customer production build and lint passed after change. Administrator baseline build, tests and typecheck passed. Administrator lint reports 52 pre-existing formatting errors and two warnings in unchanged files; no administrator source was edited.
- A local production preview and headless Chrome check were attempted, but Chrome hit a Crashpad profile access-denied error and returned no DOM or network trace. No mobile viewport profile, real backend route request count, network waterfall, rendering duration, LCP/CLS/INP or hosted test was obtained. This focused phase does not claim those gates.

Future work: capture production-build browser traces with synthetic local backend data; count cold/warm requests by route and actor; profile chart and large lists; audit each command invalidation against its query families before narrowing; retain immediate availability and privileged monitoring freshness. Preserve Phase 08 security, recovery, financial acceptance, observability and hosted gates.
