# Phase 10A frontend architecture audit

**Source-level audit and design proposal only.** Starting branch `feature/phase-09-performance-optimization` at `716fb4683a8b1efb959eb4121cb2df686f561668`. No branch, application source, dependency, route or backend contract changed. [Route inventory](phase-10a-route-feature-inventory.csv) enumerates 63 source-defined paths across both apps, including expanded route loops; a route's presence means **Implemented in source**, not browser or hosted acceptance. [Component inventory](phase-10a-component-inventory.csv) records reuse and migration risks.

## Actual technology and structure

Both apps use React 19.2, Vite 8.1.7, React Router 7.18.7, TanStack Query 5.101.1, Tailwind 4.3.5 with a large `styles.css`, Radix Dialog/Slot, class-variance-authority, Lucide icons, Sonner toasts, React Hook Form, Zod and Recharts. Customer is primarily JSX; administrator uses a TSX route root with mixed JSX feature files and TypeScript tooling. No Motion, GSAP or Three.js dependency is present. Vitest and Testing Library cover both apps; Phase 09C reported 144 unique customer and 147 unique administrator passing tests. Administrator lint had 52 formatting errors and two warnings in unchanged files; this is existing debt. No tests or builds were run for this documentation phase.

`App.jsx` and `App.tsx` define role routes and lazy chunks. Customer `Shell` wraps public and workspaces; admin has a separate route root. Customer auth is lazy. `RequireRole` checks role and HTTP workspace state; admin MFA has its own gate. Both `App` roots create React Query clients with default 30-second stale time, no retry and no focus refetch. Specialized hooks override freshness: discovery 60 seconds; availability zero stale; notifications zero stale; public media 120 seconds. `useCommand` clears query state for identity changes and otherwise invalidates queries. `features/operations/api.js` keys reads by `['operations', path]` and invalidates that family after mutation. Keep these semantics until each command's query families are audited.

Customer HTTP mode uses `lib/api/client.js` for `/api/v1` requests, CSRF acquisition, cookie credentials, coordinated token refresh, bounded availability retry and typed problem handling. It also supports a local mock mode; mock `localStorage` state must not be mistaken for HTTP token storage or real marketplace data. Preserve real HTTP integration in production views. The administrator client mirrors request handling and has explicit MFA/reauth flows. Backend remains the authority for session validity, role, tenant and fresh MFA.

## Major integration map

The route CSV gives the representative endpoint and query state per page. Exact command payload shapes remain defined in current `client.js`, `Visits.jsx`, feature modules and backend controllers; this audit does not redefine DTOs.

| Page family | Actual request examples | Data and authorization boundary | Loading/error/invalidation |
| --- | --- | --- | --- |
| Home and discovery | `GET /api/v1/shops`, `GET /api/v1/shops/{slug}`, services/reviews/media reads | Public active salon projection; no fake availability or rating | Query keys `shops`, `shop`, `public-media`; skeleton/error states and cancellation in search. |
| Authentication and profile | `POST /api/v1/auth/login`, register, verify-email, reset; `GET/PATCH /api/v1/users/me` | CSRF for mutations; live PostgreSQL session; role guard | HTTP client refresh coordination; identity commands clear query state; toasts on command error. |
| Booking | `GET /api/v1/visits/options`, `POST /api/v1/visits/slots`, `/quote`, `/visits`; `GET /api/v1/visits?owner=false` | CUSTOMER; authoritative availability, price and idempotency remain server-side | Availability key includes shop/services/date/staff with zero stale; booking page has explicit request/loading/error handling. |
| Customer account | `GET /api/v1/favourites`, `/notifications/page`, `/visits?owner=false` | Customer row ownership; notifications keyed by user/cursor | Inbox zero stale and user-scoped invalidation; command mutations invalidate query families. |
| Owner and staff | `GET /api/v1/owner/shops/{shop}/staff`, `/visits/readiness/{shop}/details`, `/staff/memberships` | OWNER shop scope; STAFF role plus membership | Operations key by path and broad invalidation; route guard is not server authorization. |
| Administrator | `GET /api/v1/admin/monitoring`, finance reconciliation/settlements/disputes and admin shop reads | ADMIN live session, MFA and fresh MFA for sensitive commands | View-specific queries; finance actions use explicit requests and refetch. Preserve review statuses. |

## Feature coverage by role

| Role | Source-implemented features | Partial or unavailable route distinction |
| --- | --- | --- |
| Customer | Home, search/discovery/detail, services, booking steps and history, favourites, notifications, profile, auth, reviews through visit and salon views | Payment is embedded in `Visits.jsx` checkout/verification, **not** a separate payment route. Some account/support presentation depends on data mode; hosted behavior unverified. |
| Owner | Dashboard, calendar/walk-ins, service/staff/schedule management, holidays, reviews, referrals, offers, settings/onboarding/approval, photo and document panels | Media and verification are nested panels rather than standalone routes. Dashboard service-value estimates must not be relabeled as settled revenue. No standalone owner finance route was found. |
| Staff | Dashboard, booking detail, leave, profile and memberships | Staff operations are role-scoped; broader owner tools are not implied. Runtime permission behavior remains unverified in this audit. |
| Administrator | Login/recovery, dashboard, approvals, shops, users, operations, finance, security/MFA, campaigns and monitoring within finance | Verification documents appear inside approval review; monitoring is not a separate frontend route. Fresh-MFA finance actions remain protected by existing flow. |

Every listed feature is **Implemented in source** unless the distinction column says otherwise. Browser rendering, end-to-end API behavior and visual acceptance are **Unverified** here; the inventory does not mark missing standalone routes as implemented screens.

## Source findings and limits

The two apps duplicate much CSS, primitives, images and workspace modules. This is a consolidation candidate, but a shared package now would be an architectural change. The CSS already has OKLCH semantic tokens, focus-visible rules, responsive breakpoints at 640/767/1100/1600 px and reduced-motion rules. Existing DM Sans/Manrope load via Google Fonts links in `index.html`; font transfer and fallback flashes were not measured. The customer route root and `client.js` coordinate several feature families and are migration hot spots. Some owner routes wrap `RequireRole` more than once; source cleanup is possible only after route behavior tests. Shop imagery uses responsive variants and fixed dimensions; Phase 09D found no measured basis for a format or storage change.

Accessibility evidence is **partial source evidence**: labels, native controls, combobox/option roles, `aria-pressed`, alert/status regions, Radix dialogs and reduced-motion styles exist. Browser keyboard traversal, focus order/traps/return, screen-reader announcements, live suggestion behavior, 320-px reflow, touch-target size and actual color contrast of all current states were **not tested**. Search suggestions and administrator reauth dialogs are priority manual journeys. No WCAG 2.2 AA conformance claim is made. Phase 09E.1 Chrome/Edge minimal-page launch failure still blocks visual and Core Web Vitals acceptance.

Use the [design system proposal](phase-10a-design-system.md), [motion proposal](phase-10a-motion-design-system.md) and [migration plan](phase-10a-frontend-migration-plan.md) for Phase 10B approval. The marketplace needs customer editorial discovery and practical owner/staff/admin workspaces, rather than one layout imposed on every role.
