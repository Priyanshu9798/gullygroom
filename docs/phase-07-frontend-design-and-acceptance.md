# Phase 07 frontend design and acceptance

## Design decisions

- Kept the existing React 19, Vite, Tailwind 4 and Radix-based implementation.
- Added the specified GullyGroom orange as a reusable token and used it for small brand accents. Primary text and focus colors retain the existing contrast-oriented values.
- Restored native scrollbar visibility so keyboard, touchpad and low-vision users can see scrollable regions.
- Updated booking and homepage payment copy to distinguish the local demo from the connected service. The connected service may request an online advance; the UI must not promise pay-at-salon-only.
- Split the Super Admin application entry point into `gullygroom_admin/`. It reuses the existing administrative screens, API client, session handling and server authorization. Customer routes no longer declare admin pages, and the public build does not emit the admin screen chunk.

## Implemented frontend scope

- Existing admin overview, salon approvals and review, salons, users, operations, account controls, review moderation and private document review are present in the dedicated app.
- The dedicated app entry point is TypeScript. Existing shared screens remain JavaScript to avoid a broad conversion.
- The separate Vite app runs on port 3001 in development and proxies `/api` to the local backend on port 8080. A separately hosted build needs an approved API origin and hosting access controls.
- This is a separate application and build boundary. Separate hosting is not configured. It does not add MFA, network-level identity protection, direct-origin controls or new server-side admin policy.
- The customer booking review now renders the backend pricing snapshot breakdown (service, booking fee, commission, online charge, split salon balance and total liability), with a legacy response fallback. This is one checkout surface, not completion of the requested whole-product redesign.
- The admin sign-in form now loads as a separate route chunk. Admin entry JavaScript dropped from the previous 559.50 kB warning to 430.97 kB raw / 136.29 kB gzip; the auth chunk is 127.95 kB raw / 39.37 kB gzip.
- Added a separately lazy-loaded Finance & settlement admin route that uses the live reconciliation, settlement, dispute and infrastructure endpoints. It reports Stratus storage usage as unavailable when the backend has no metric, with loading and retry states and a responsive settlement table.
- The backend now enforces customer first-booking fee waivers, the salon's first-20 booking commission waiver within 30 days, zero-advance confirmation, and verified-phone check-in OTP. These are backend-backed acceptance paths; the complete customer, owner and staff redesign remains outstanding.

## Build and test evidence

- Customer frontend production build: passed. Emitted entry JavaScript was 463.69 kB raw / 144.05 kB gzip. No admin route chunk was emitted.
- Admin frontend production build: passed. Emitted entry JavaScript was 559.50 kB raw / 174.74 kB gzip; its admin screen chunk was 50.91 kB raw / 16.00 kB gzip. Vite reported the entry chunk above 500 kB.
- Customer frontend full Vitest run: 144 passed across 14 files.
- Customer ESLint passed after checkout pricing changes. Customer production build passed; entry JavaScript is 463.69 kB raw / 144.05 kB gzip.
- Admin frontend full Vitest run: 140 passed across 14 files, including direct admin route checks for unauthenticated and authorized sessions.
- ESLint passed for both frontends. Admin `tsc --noEmit` passed.
- Headless Chrome rendered the mock-mode admin sign-in screen at 1440×1000 and 390×844. At the mobile viewport, document and body scroll widths both measured 390 px.
- Admin production build after adding the finance route passed: 431.29 kB raw entry, with a separate 7.08 kB raw FinanceDashboard chunk.
- Chrome's accessibility tree exposed the heading, labeled email/password fields, sign-in and quick sign-in buttons. Axe-core is not installed, and complete route-by-route browser and axe checks remain outstanding.

## Visual acceptance status

Baseline screenshots and performance measurements were not captured before editing. The available local Chrome browser verified the login screen at desktop and mobile sizes. The full viewport matrix, authenticated admin journeys, keyboard review and axe-core checks remain outstanding, so no complete visual acceptance claim is made.

## Outstanding work

- Complete the required redesign review across all customer, owner and staff screens and remaining admin screens.
- Add configuration and settlement actions only after local operator permissions and provider workflows have passed regression review; actual financial values must continue to come from backend APIs.
- Add admin-specific modules only after their backend APIs exist; do not fill financial or operational views with sample figures.
- Verify authenticated admin routes with browser interaction and complete an axe-core accessibility audit when that tool is available.
- Configure and verify separate admin hosting with approved identity/access protection and backend origin settings before exposing it.
