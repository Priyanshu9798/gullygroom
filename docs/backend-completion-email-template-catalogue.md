# BE.3 email catalogue — implemented subset and deferred events

**Source subjects:** `VerificationChallengeService`: “Verify your GullyGroom email”; `AuthService`: “Reset your GullyGroom password” and “Your GullyGroom password was changed”; `InvitationService`: “GullyGroom salon invitation”; `AdminMfaService`: “GullyGroom authenticator replaced”. BE.3 retains these subjects and routes their bodies through `GullyGroomEmailTemplates`; supported booking events now use `BookingEmailTemplates` role copy. Compilation and delivery remain unverified. Exact event connections are in [BE.3 coverage](backend-completion-be3-event-coverage.csv).

| Proposed template family | Recipient and basis | Required content/status |
| --- | --- | --- |
| Welcome / email verification / mobile verification | Customer, owner or staff after account event | Welcome is missing; email/mobile OTP exists. State purpose, expiry and ignore-if-unrequested text. |
| Password reset / security alert | Account owner after request or change | Existing reset/change email; expand role-neutral security alerts only for verified security events. Never put a token in subject. |
| Owner registration / salon verification | Owner after authoritative application/status | Proposal; approved/rejected/pending wording must follow actual state. No private document URL in email. |
| Staff invitation | Invited address from owner-authorized invitation | Existing generic invitation with opaque code; new OTP/contract requires BE.5 decision. |
| Booking request / approval / assignment / reschedule / cancellation | Scoped customer, owner and assigned staff as applicable | Existing database events cover several transitions; distinct role copy and current relationship checks needed. |
| Payment required / receipt / failure | Customer; owner only where authorized | Use server-verified state/quote; no success on browser callback. Never disclose owner financial totals to staff. |
| Appointment reminder / review invitation | Customer; scoped staff/owner where justified | Existing reminders and opt-in in-app review; honor preference and obsolete events. |
| Refund initiated / pending / review / completed | Customer and owner only as approved | Current processed/failed event partial; REVIEW and uncertain outcome need careful noncommittal wording. |
| Settlement completed / failure / dispute | Authorized owner and operational admin exception recipients | Proposed; payout execution disabled, so do not send a payout-success claim. |
| Favourite salon offer / administrator offer | Eligible opted-in customer | Missing; only after approved audience, consent and expiry rules. |
| Administrative exception | Responsible administrator, not every routine transaction | Proposal; avoid sensitive details in subject and use authorized monitoring link. |

**Design contract:** near-white canvas and restrained orange accent; responsive semantic HTML plus equivalent plain text; preheader and clear primary action; escaped variable interpolation; allowlisted HTTPS application origin; no secrets, internal traces, unnecessary personal/financial data or unverified prices. Link authorization must be checked on click. Define locale and fallback, accessible contrast, unsubscribe where promotional, preview fixtures and snapshot/content tests before delivery. Template names/subjects above are proposals except the five source subjects listed first; approval of copy and event policy is still required.

**BE.3 implementation annotation:** the shared layout and supported existing-event templates are IMPLEMENTED — VERIFICATION PENDING. Welcome, owner verification, admin exceptions, offers, new financial events and invitation OTP remain deferred. Email-client rendering and actual provider acceptance were not tested.

## BE.4 source update (not executed)

Favourite-salon and GullyGroom customer-fee-waiver promotional templates now use the BE.3 frame, actual offer data, plain text, a preference link and a scoped unsubscribe link. They require explicit category and email consent, current customer eligibility and an active authoritative offer. Promotional sending remains disabled by default. Provider headers, actual email rendering and delivery are unverified. Unsupported promotional events remain deferred.

## BE.5 source update (not executed)

The staff invitation template now renders six numeric digits in six boxes, salon name, Staff role, code and invitation expiry, a scoped staff-dashboard action, equivalent plain text and ignore-if-unexpected guidance. Its link contains the invitation UUID, never the OTP. Current membership acceptance queues separate staff and owner notices. Variable text is escaped and the application URL is checked. The OTP payload is AES-GCM encrypted in a dedicated outbox until a terminal delivery state. Email-client rendering, capture-sender delivery, provider acceptance and browser link behavior remain untested; earlier BE.3 text records the pre-BE.5 baseline.

## BE.6 source update (not executed)

The shared frame now has source-prepared payment-required, verified receipt, pending, refund state, settlement failure and dispute OPEN/ACTION_REQUIRED copy, plus a daily owner digest. Receipt values come from stored capture data; unsupported payment method and GST details are omitted. The refund REVIEW mail waits 15 minutes and rechecks current status. The administrator exception template omits an action URL because a trusted administrator site origin is not established. All template rendering, email-client display and provider delivery evidence remains pending; see [BE.6 templates](backend-completion-be6-email-templates.md).
