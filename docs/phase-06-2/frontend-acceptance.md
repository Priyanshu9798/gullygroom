# Frontend acceptance

HTTP build with VITE_DATA_MODE=http, VITE_API_BASE_URL=/api/v1 and VITE_BASE_PATH=/. Use the [existing feature map](../phase-06-frontend-coverage.md) and [stabilization evidence](../phase-05-stabilization-report.md). App routing, auth, booking rules, workspace, inbox, media, reviews, reputation, favourites, visits and offline tests pass. Vitest ran 142 in 14 files. ESLint exit 0. Vite build 3.71 s, main chunk 464.70 kB (144.19 kB gzip), chart chunk 381.67 kB (101.48 kB gzip).

Chrome was run with GG_BROWSER_CHANNEL=chrome and NODE_PATH pointing to installed playwright-core, then node media-browser.mjs from gullygroom_frontend. Seven scenarios at 390 and 1366 CSS pixels each passed. The isolated Vite harness intercepts local image requests. It uses PNG success bytes to check selection and error lifecycle. Real WebP/JPEG codec and provider negotiation remain separate checks. No claim of a physical mobile device, a full per-role route sweep or a fresh Lighthouse comparison.

## R7 route-to-role matrix

Source App.jsx and src/test/browser/role-sweep.cjs. On disposable data, both 1366x850 and 390x850 browser sessions completed the 30 selected routes below. A route pass checks path retention, nontrivial body, absence of selected error messages, page errors and HTTP 5xx. One reload per role and viewport was asserted. This does not prove every control works. An initial repeated hard-load sweep triggered refresh HTTP 429. Switched to reused login contexts and SPA navigation with explicit reloads. The expanded run reached all 60 view checks but later timed out in the distinct post-completion customer login. Treat the combined journey as open until a clean rerun.

|Role|Paths relative to prefix|Evidence and limitations|
|---|---|---|
|Administrator /admin|dashboard, approvals, shops, users, operations|Both widths and heading assertions. Status suspension and reactivation via API. approvals/:shopId decision screen not separately accepted.|
|Customer /account|bookings, bookings/:bookingId, profile, favorites, notifications, support|Both widths. Cookie removal then direct profile navigation required login. No claim of a real expired-token timer.|
|Owner /owner|dashboard, calendar, walk-ins, services, staff, staff/:staffId/schedule, holidays, reviews, settings, bookings/:bookingId, profile, support, chairs, readiness, schedule, barber|Both widths. Onboarding fixture separately exercises media and holiday changes. approval and onboarding pages did not receive paired route checks.|
|Staff /staff|dashboard, leave, profile|Both widths. bookings/:bookingId addressed in existing booking flow, not both widths in sweep.|
|Receptionist|staff/dashboard with delegated access|No separate role. API menu denied before and after owner delegation. Staff browser registered one synthetic walk-in, conflicting submission returned 409, owner-only staff management denied via API.|
|Public|/, /shops, /shops/:shopId, /login, /register, /register/staff, /register/owner, /verify-email, /forgot-password, /reset-password|Shop discovery and login exercised during journeys. Registration via fixture APIs. Full form, password-reset and both-width matrix incomplete.|
|Booking /booking|:shopId/services, :shopId/slot, :shopId/review, confirmation/:bookingId|Existing booking journey evidence. Reschedule and cancellation browser parity not certified.|
|System|/403, /404, /session-expired, /unexpected-error, wildcard|Cross-role redirects to 403 checked at each width. Remaining error routes, loading and empty states not comprehensively exercised.|

Media authorization checks in the sweep also reject customer and unrelated staff attempts to create salon cover tickets. No direct production credentials.
