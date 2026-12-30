# BE.8 hosted Development functional acceptance — 30 December 2026

**Continuation:** The slot lookup and Admin workspace logout defects below were fixed and retested later the same day. See `BE8_V59_HOSTED_DEFECT_FIXES_2026-12-30.md` for current deployment identities and results. The findings below preserve the pre-fix evidence.

Scope: existing V59 AppSail deployment `75931000000136414`, Customer Slate build `26956000000009155`, Admin Slate build `26956000000012217`, and isolated Development `neondb_v59`. Existing V50 `neondb`, Cloudflare routing, and Production were not changed. Six synthetic, email-verified accounts (Customer A/B, Owner A/B, Staff, Admin) were inserted only after a guarded V59/empty-database check. Passwords are in a local DPAPI vault, not this repository. Provider dispatch remained non-sending; no real financial transaction occurred.

## Actual results

| Area | Verified result | Evidence |
|---|---|---|
| Authentication | Six CSRF/login/current-user checks HTTP 200; six refreshes HTTP 200; six logouts HTTP 204; six post-logout refreshes HTTP 401. Wrong-role MFA status HTTP 403. | `qa/evidence/be8-v59-hosted-auth-2026-12-30.json` |
| Administrator MFA | Fresh enrolment and confirmation HTTP 200; eight recovery codes returned; pre-MFA Admin shops HTTP 403, post-MFA HTTP 200. Browser MFA challenge and dashboard navigation passed. | Auth, functional, browser evidence |
| Shop setup | Owner A/B created separate shops; both submitted and Admin approved; two services, two chairs, two holidays persisted. Cross-owner shop reads HTTP 404; Customer and Staff owner reads HTTP 403. | `qa/evidence/be8-v59-hosted-functional-2026-12-30.json` |
| Staff invitation | Owner A queued invitation HTTP 202; Staff accepted HTTP 204; DB state `ACCEPTED`, accepted user 5. Foreign owner and customer requests HTTP 403. Invite email job entered `REVIEW` with `UNKNOWN_OUTCOME`; joined jobs remained queued. | `qa/evidence/be8-v59-hosted-invitation-2026-12-30.json` |
| Booking setup | Owner self staff created HTTP 201, service assignment and seven-day schedule HTTP 204. Slot search first timed out after 25 seconds, then returned HTTP 503 after a bounded safe-read retry with 60-second timeout. No booking was created. Direct and proxied status endpoints subsequently returned HTTP 200 JSON. | `qa/evidence/be8-v59-hosted-booking-2026-12-30.json` |
| Customer browser | Login, reload session recovery, 390px layout without overflow, logout HTTP 204 and redirect `/login`; no browser JS errors. | `qa/evidence/be8-v59-hosted-browser-customer-2026-12-30.json` |
| Admin browser | MFA challenge and HTTP 200 verification, dashboard after reload, no overflow or JS errors. **Defect:** no visible logout control in the Admin workspace. API logout was verified separately. | `qa/evidence/be8-v59-hosted-browser-2026-12-30.json` |

Initial hosted auth requests encountered a cold-start 503; readiness later returned HTTP 200 on the direct AppSail URL and both domains. Previous local customer 30/30 and admin 34/34 safe-read recovery tests remain valid for unchanged source. This run did not exercise an actual 503-to-recovery sequence in a browser.

## Open and blocked acceptance

- Registration and OTP delivery are unverified. The production-profile fallback with `EMAIL_PROVIDER=none` returns 503 for delivery. A reviewed capture-only email sink is required to test OTP without sending mail.
- Booking slot search returned 503 after the saved setup; investigate AppSail application logs, query timing, and proxy timeout before resuming booking, rescheduling, cancellation, review, or notification journeys. The status endpoint being healthy does not clear this failure.
- Admin workspace has no visible logout button. Fix and affected frontend test are required before hosted UI logout acceptance; no deployment was changed in this run.
- Invite worker `REVIEW`/queued outcomes need bounded recovery verification. Do not interpret them as delivered email.
- Mocked hosted payment, refund, and settlement workflows remain unexecuted because a verified non-sending provider fixture was not available. Do not issue real provider calls or blind financial retries.
- Redis failure handling in an isolated fixture, Customer B booking isolation, Owner/Staff browser journeys, actual browser cold-start recovery, mobile Admin responsiveness, and the complete 219-route acceptance remain open.
- Synthetic fixture registration by guarded SQL proves role workflows, not public registration or OTP. Existing Development synthetic accounts and data were preserved.

Keep the master production blockers open. Neither a generic HTTP 400 nor an unexecuted test is counted as authorization success.
