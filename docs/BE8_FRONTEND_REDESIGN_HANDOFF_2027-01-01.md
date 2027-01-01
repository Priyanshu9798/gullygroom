# Frontend redesign handoff — verified Development contract

This handoff is for presentation work on the Customer and Admin Slate apps. Preserve the deployed backend contract at source commit `8a9c0041862fc134f141093b39fcd3ad4fb92399`. Customer Development deployment `26956000000013014` and unchanged Admin build `26956000000013057` are the visual and functional baseline. A redesign needs its own branch, affected tests and separate Development approval. Do not change payment policy or authorization in visual work.

## API and session contract

- Both apps use same-origin `/api/v1` (`VITE_API_BASE_URL=/api/v1`, `VITE_DATA_MODE=http`) through the existing custom-domain proxy. API responses must be JSON, not Slate's SPA HTML fallback. Do not embed the direct AppSail hostname or provider credentials in browser bundles.
- Preserve cookie-backed refresh sessions, bearer access tokens, CSRF acquisition for mutations, MFA step-up, role checks, logout revocation and redirect. The shared client retries bounded safe reads after 502/503/504 and exposes manual recovery; it must never blindly retry booking, payment, refund, invitation or other writes. Logout or account switch cancels old retry context.
- Preserve HTTP 401 login recovery, 403 role denial, 409 conflict/requote and server deadline handling. Display authoritative server quote, paise-to-INR conversion, payment state and reconciliation status. Never infer payment success merely because Checkout closes.
- The full route inventory is `qa/reports/BE8_API_ACCEPTANCE_MATRIX_2026-12-30.csv` (219 mappings: 90 GET, 129 non-GET). Authorized-write rows remain incompletely probed. Treat the matrix and current controller code as the contract; do not assume every route is accepted merely because a screen exists. Booking details: `docs/phase-05-api-contract.md`; invitations: `docs/backend-completion-be5-api-contract.md`; reviews: `docs/phase-06-api-contract.md`; business flow inventory: `docs/gullygroom-business-workflow-matrix.md`.

## Role journeys to preserve

| Role | Required flow and boundaries |
| --- | --- |
| Visitor / Customer | Discover salons, services, staff, prices and reviews; register, email OTP, sign in and recover. Request `/visits/slots`, recheck `/visits/quote`, hold, view appointment, owner proposal, reschedule/cancel, pay an authoritative SPLIT token when required, check payment, receive notices, check in and review after eligibility. Customer A must not see or mutate Customer B data. |
| Owner | Register salon, manage services, chairs, staff, schedules/holidays and policy; invite/revoke staff; approve/decline/propose/cancel bookings; assign staff and manage attendance; view owner notifications and settlement digests. Owner-only settlement digest returned 200 for Owner and 403 for Customer/Staff after the verified fix. Foreign Owner access must remain denied. |
| Staff | Accept a six-digit invitation OTP after verified sign-in, view assigned work and schedule, manage permitted leave/check-in/start/finish actions, and see only current active membership data. No Owner financial or cross-shop controls. |
| Admin | Complete MFA before protected workspace access; approve salons and moderate content; inspect Platform Settings, audit history, finance and notification incidents. Keep accessible Sign out on desktop/mobile; revoke the session and redirect to login. Sensitive settings need fresh MFA and reason. Keep synthetic Administrator cleanup as a launch gate. |

## Checkout and safety states

Booking screens must retain `REQUESTED`, `PAY`, `CONFIRMED`, `DONE`, `CANCELLED`, `EXPIRED` and `DECLINED`, plus owner proposal and attendance states. `POST /api/v1/visits/{id}/order` returns `{key,order_id,amount,currency}`; Checkout success calls `/verify`, while uncertain results use `/sync`/Check payment. Preserve duplicate callback safety and the server payment deadline. Razorpay Test Mode and live mode share UI structure; never hard-code a “Test” label in a live-capable build. The supported launch policy is SPLIT only: online token per server quote, remainder offline at salon. FULL_ONLINE and Route payouts remain disabled. Keep private documents disabled until scanner acceptance.

## Redesign acceptance checklist

1. Map every existing navigation destination, form, error, empty/loading state, keyboard path, responsive breakpoint and role-specific action before replacing components.
2. Preserve existing API paths, method, CSRF and request shapes. Do not merge Customer and Admin deployments or change the Cloudflare route as part of UI work.
3. Run affected Customer/Admin component, API-client, cold-start, auth, booking, MFA and accessibility tests. Verify desktop/mobile role journeys with synthetic accounts and server state. A generic HTTP 400 does not prove authorization.
4. Pin separate Customer and Admin build IDs, asset hashes and rollback revisions. Release only after backend compatibility and same-origin API JSON checks; keep Production and real provider dispatch untouched until separate approval.

Verified Development evidence and remaining blockers are in `qa/reports/BE8_PAYMENT_MODE_FRESH_ACCEPTANCE_2027-01-01.md`, `qa/reports/BE8_SPLIT_PRODUCTION_DEPLOYMENT_RUNBOOK_2027-01-01.md`, and `docs/gullygroom-master-outstanding-work.csv`. Those reports are evidence, not a license to close unverified register rows.
