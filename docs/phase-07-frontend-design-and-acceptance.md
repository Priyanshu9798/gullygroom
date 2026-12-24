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
- The customer booking review now renders the backend pricing snapshot breakdown (service, booking fee, commission, online charge, split salon balance and total liability), with a legacy response fallback.
- The admin sign-in form now loads as a separate route chunk. Admin entry JavaScript dropped from the previous 559.50 kB warning to 430.97 kB raw / 136.29 kB gzip; the auth chunk is 127.95 kB raw / 39.37 kB gzip.
- Added a separately lazy-loaded Finance & settlement admin route that uses the live reconciliation, settlement, dispute and infrastructure endpoints. It reports Stratus storage usage as unavailable when the backend has no metric, with loading and retry states and a responsive settlement table.
- The backend now enforces customer first-booking fee waivers, the salon's first-20 booking commission waiver within 30 days, zero-advance confirmation, and verified-phone check-in OTP. These are backend-backed acceptance paths.
- Customer profile exposes live referral attribution status and the customer's notifications view now uses the durable backend inbox with mark-read controls.
- Booking review accepts a campaign code; the API reprices and reserves a non-withdrawable fee/commission waiver atomically with the booking.
- Owner salon-referrals view displays a live salon code and the count toward the 10 genuine completed booking threshold. The separate admin app now exposes live offer configuration, campaign reservation/spend totals and customer/salon reward policy configuration.

## Build and test evidence

- Customer frontend production build: passed. Emitted entry JavaScript was 463.69 kB raw / 144.05 kB gzip. No admin route chunk was emitted.
- The initial admin build emitted a 559.50 kB entry warning. Route splitting reduced the latest entry to 431.61 kB raw / 136.49 kB gzip, with separate finance (9.55 kB) and campaign (6.27 kB) chunks.
- Customer frontend full Vitest run: 144 passed across 14 files.
- Customer ESLint passed after checkout pricing changes. Customer production build passed; entry JavaScript is 463.69 kB raw / 144.05 kB gzip.
- Admin frontend full Vitest run: 140 passed across 14 files, including direct admin route checks for unauthenticated and authorized sessions.
- ESLint passed for both frontends. Admin `tsc --noEmit` passed.
- Headless Chrome rendered the mock-mode admin sign-in screen at 1440×1000 and 390×844. At the mobile viewport, document and body scroll widths both measured 390 px.
- Admin production build after adding the finance route passed: 431.29 kB raw entry, with a separate 7.08 kB raw FinanceDashboard chunk.
- Final customer build passed at 464.39 kB raw / 144.21 kB gzip entry. Final admin build passed at 431.61 kB raw / 136.49 kB gzip entry. Customer Vitest passed 144/144 and admin Vitest passed 141/141; lint passed for both and admin typecheck passed.
- Seeded Edge browser checks passed for customer booking and notifications at 1366 and 390 px, owner at 1366 px, staff at 390 px, and dedicated admin review/moderation at desktop/mobile sizes. Browser queries used accessible labels and named buttons; local screenshots are in `gullygroom_backend/target/phase07-browser/`.
- Sign-in remains available when anonymous session restoration returns 401. The local admin preview proxy removes its browser Origin before forwarding same-origin API traffic; Development CORS and admin access protection still require hosted verification.
- The mobile customer workspace now reserves bottom space for its fixed navigation, so final appointment controls can scroll above the bar. The connected status and footer no longer claim a MySQL backend or a pay-at-shop-only flow. This final presentation change passed lint and production build; a new post-change screenshot was not captured.
- Chrome's accessibility tree exposed the heading, labeled email/password fields, sign-in and quick sign-in buttons.
- The seeded role sweep rendered 68 route/viewport combinations: customer 6 routes, owner 18, staff 3 and admin 7, each at 390 and 1366 px. It captured screenshots and checked overflow, loading state, unlabeled fields, unnamed buttons, image alternatives and page errors. Axe-core reported zero WCAG 2 A/AA and 2.1 AA violations in these rendered states. This does not establish complete manual keyboard or screen-reader acceptance.
- Customer booking now presents backend salon-funded offers before slot search and carries selected offer codes to quotes and holds. Owner offer drafts, admin approval, linked Route account checks and provider action previews use backend APIs. Provider mutations remain disabled by default.
- Final isolated frontend regression after integration passed: customer 144/144 and admin 141/141 Vitest cases. Both lint and production builds passed. The customer entry is 464.50 kB raw / 144.22 kB gzip; the dedicated admin entry is 431.61 kB raw / 136.49 kB gzip, with separate finance and campaign chunks.

## Visual acceptance status

The available local Edge browser verified the authenticated journeys and 68 route/viewport combinations. Screenshots and route observations are under `gullygroom_backend/target/phase07-browser/route-sweep/`. Automated accessibility checks passed for the rendered states. Manual keyboard traversal and screen-reader review remain for hosted acceptance.

## Outstanding work

- Complete manual keyboard, screen-reader and hosted visual acceptance after Development hosting is protected and configured.
- Verify provider actions end to end in Razorpay test mode after credentials and operator approval. Do not enable live Route payouts.
- Use the documented Phase 06.2 Development AppSail service and customer Slate site after environment checks; prepare a separate admin Slate application with approved identity/access protection, MFA and backend origin settings before exposing it. No admin hosting target has been approved yet.
