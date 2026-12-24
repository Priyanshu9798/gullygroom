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

## Build and test evidence

- Customer frontend production build: passed. Emitted entry JavaScript was 463.69 kB raw / 144.05 kB gzip. No admin route chunk was emitted.
- Admin frontend production build: passed. Emitted entry JavaScript was 559.50 kB raw / 174.74 kB gzip; its admin screen chunk was 50.91 kB raw / 16.00 kB gzip. Vite reported the entry chunk above 500 kB.
- Customer frontend full Vitest run: 144 passed across 14 files.
- Customer ESLint passed after checkout pricing changes. Customer production build passed; entry JavaScript is 463.69 kB raw / 144.05 kB gzip.
- Admin frontend full Vitest run: 140 passed across 14 files, including direct admin route checks for unauthenticated and authorized sessions.
- ESLint passed for both frontends. Admin `tsc --noEmit` passed.
- Axe checks and browser-driven visual checks have not been completed.
- No updated admin build was run in this continuation; the previous 559.50 kB raw admin entry warning remains unresolved.

## Visual acceptance status

Baseline screenshots and performance measurements were not captured before editing. No Playwright/browser automation tool was available in the current tool environment, so desktop and mobile screenshots, viewport checks at 360/390/768/1024/1440 px, primary journey interaction, keyboard review and before/after performance comparison remain outstanding. No visual acceptance claim is made.

## Outstanding work

- Complete the required redesign review across all customer, owner, staff and admin screens.
- Build the real-data finance/configuration and settlement views after their backend modules are complete.
- Add admin-specific modules only after their backend APIs exist; do not fill financial or operational views with sample figures.
- Reduce or split the admin entry bundle and verify the new app with browser interaction and accessibility tooling.
- Configure and verify separate admin hosting with approved identity/access protection and backend origin settings before exposing it.
