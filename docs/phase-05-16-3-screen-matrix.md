# Phase 05.16.3 — Screen and feature coverage

[Audit and evidence key](phase-05-16-3-coverage-audit.md) · [Integration backlog](phase-05-16-3-frontend-gaps.md)

HTTP routes at 6179b8e. Implemented means the named behavior ran locally. Partial includes code traced without full execution or a limited workflow. Missing means no connected control was found. Mock-only means demo functionality has no equivalent connected action. Broken applies to the specific contradiction or failure described. B1–B3, F1 and U1–U3 denote the runs in the audit. Unmarked source references are static observations. A passing API test gives no assurance about touch controls or layout.

## Public, identity and customer

| Screen or flow | Coverage | Evidence and limits |
|---|---|---|
| / | Broken message | F/features/public/home.jsx:168 and U1 show unconditional unavailable copy despite B2 checkout. D06 |
| /shops | Partial | App.jsx:91 and F/features/public/catalog.jsx:404 select connected discovery. No exhaustive search, empty and retry browser run |
| /shops/:shopId | Partial | F/features/public/catalog.jsx:1038–1153 and operations.test.jsx cover service selection and unavailable reasons. B3 exercised mixed availability. Gallery errors can look empty |
| /register, /register/owner, /verify-email | Implemented | B2 new identities and OTP. AuthIntegrationTest covers duplicate and concurrent registration |
| /register/staff | Partial | AuthIntegrationTest covers staff invitation redemption and role escalation. No separate mobile invitation journey |
| /login | Implemented | B2/B3 login and B1 refresh replay, CSRF and logout tests. D03 concerns test output |
| /forgot-password, /reset-password | Partial | AuthIntegrationTest mobileVerificationAndLoginAndPasswordResetAndSuspensionFlow exercises server reset. Browser failure and expiry UX unverified |
| /booking/:shopId/services | Implemented for tested selection | App.jsx:109–154 routes all three steps to Visits. B2 successful service choice, U1 mode changes. Mock wizard is excluded |
| /booking/:shopId/slot | Implemented for tested availability | F/Visits.jsx:105–143,266–308 and U1 empty results, B2 successful selection. D01 affects advertised limits |
| /booking/:shopId/review and /booking/confirmation/:bookingId | Implemented for simulated checkout | B2 confirmed booking, F/Visits.jsx:220–245. RazorpayGateway.java:41 test key guard. No live settlement evidence |
| Group checkout | Partial | F/Visits.jsx:423–544, O/Visits.java:293–359 and OT groupRollback. Atomic failure covered, full browser success and retry unverified |
| /account/bookings and /account/bookings/:bookingId | Partial | App.jsx:220–239, F/Visits.jsx:709–824. History limit D10. U3 refund contradiction observed in shared UI D09. Customer cancellation and rescheduling combinations need browser coverage |
| /account/profile | Partial | F/lib/api/client.js:791–826 profile, password and phone verification. B2 avatar. D14 session controls missing |
| /account/favorites | Partial | W/customer.jsx:623 and F/lib/utils.js:28–66 browser storage. Cross-device persistence unproven |
| /account/notifications, all authenticated roles | Implemented for booking delivery to inbox | B2 three inboxes. F/Notifications.jsx:29–102 read, read-all and reminder preferences traced only. External delivery unverified |
| /account/support and /owner/support | Partial | W/customer.jsx:594–611 and U3 customer view. No verified end-to-end ticket submission |
| /403, /404, /session-expired, /unexpected-error and unknown URL | Partial | App.jsx:557–588 defines error views and fallback. B3 role denial covers server behavior only |

## Allocation choices

All four request values reached the intercepted slot URL in U1 via F/Visits.jsx:188–217,312–396. This proves dispatch only.

| Mode | Coverage | Evidence and open test |
|---|---|---|
| SPECIFIC | Implemented | O/Allocation.java:95 requires a selection. B2/B3 selected staff. Retest disabled memberships during hold |
| AUTO | Partial | O/Allocation.java:117–124 workload ordering and OT helper around 685. Repeat with unequal loads and ties |
| ANY | Partial | Candidate path in O/Allocation.java:95–139. No dedicated ANY result assertion identified. Verify eligibility with multiple free barbers |
| FASTEST | Partial | O/Allocation.java:163,248 completion comparison. Assert differing duration and start-time results through checkout |

## Owner, barber, reception and admin

| Screen | Coverage | Evidence and limits |
|---|---|---|
| /owner/onboarding, /owner/approval | Implemented for tested setup | B2 new salon, approval and setup. W/owner.jsx:449–544 photo capability copy D06 |
| /owner/dashboard and /owner/readiness | Implemented for readiness | B2 incomplete to complete setup, B3 readiness. W/owner.jsx:710–772 dashboard. Walk-in storage failures can affect shared visits D05 |
| /owner/settings | Broken policy contract | U3 renders settings. D01 traces independent policy writes. Salon publication and appointment acceptance require separate checks |
| /owner/services | Implemented for creation and assignment | B2 and F/features/operations/resources.jsx. Protected edits tested in B2. Image control coverage below |
| /owner/staff | Implemented for tested team | B2 owner and second barber. F/test/operations.test.jsx covers invitation behavior. Delegation requires explicit rights |
| /owner/chairs | Implemented for tested setup | B2 chair setup and protected edits. resources.jsx maintenance controls traced only |
| /owner/schedule and /owner/staff/:staffId/schedule | Implemented for copied shifts | B2 UTC browser, Kolkata JVM. operations.test.jsx split shifts and stale revisions. No full DST matrix |
| /owner/holidays | Missing salon closures | U3 staff leave shown instead. D07 |
| /owner/calendar | Partial | App.jsx:295 and U3 show the same visit list as walk-ins. No independent calendar grid verified |
| /owner/walk-ins and offline replay | Broken failure recovery | U2 forced conflict and corrupted queue. D02, D04, D05, D13. No claim that every online entry fails |
| /owner/bookings/:bookingId | Partial | F/Visits.jsx:715–824 and O/VisitActions.java:110–224 approval, decline, check-in and proposals. U3 invalid options D08. Verify online-only and group restrictions |
| /owner/profile | Partial | App.jsx:399–425 account view. No customer avatar entitlement inferred |
| /owner/reviews | Mock-only | W/owner.jsx:696–705 HTTP placeholder. Excluded from scope |
| /owner/barber and /staff/dashboard | Partial | App.jsx:426–492, W/staff.jsx:28 and MyTeam. Membership and invitations traced, B2 staff inbox and media |
| /staff/profile and /staff/leave | Partial | F/features/operations/panels.jsx:440–471 profile and leave. B2 profile media. Leave decisions need joint owner and barber browser run |
| /staff/bookings/:bookingId | Partial | Shared Visits and O/Visits.java:63–94,396–415 scoped access. No full per-state browser pass |
| Reception within staff views | Partial | Active delegated membership, no independent global receptionist role. OT receptionistIsExplicitAndRevocable and visits.test.jsx delegated entry. Offline risks apply |
| /admin/dashboard | Partial | App.jsx:495–549 and W/admin.jsx. No reconciliation of aggregate counts |
| /admin/approvals and /admin/approvals/:shopId | Implemented for approval | B2 approval. W/admin.jsx:46–54 and F/lib/api/client.js:908–946 history and rejection traced. No unpublished gallery workflow established |
| /admin/shops | Partial | Same client supports suspend and restore. Browser transitions and subsequent visibility unverified |
| /admin/users | Missing connected management | U3 and D11. Server status action alone cannot populate a directory |
| /admin/operations | Mock-only actions | W/admin.jsx:586–715 and U3 connected unavailable state. No administrative action credited |

## Media by surface

F/features/media/MediaEditor.jsx:57–125,131–245 is the shared implementation. Source shows loading, disabled and error feedback, preview, cancellation, queue, retry, deletion and ordering. Single items submit the prior ID. Multiple items append with no replacement ID. F1 media.test.jsx exercises invalid input, fallback and cancellation or retry paths at component level. These common checks apply to every editor below. Per-surface errors, deletion, replacement, permission denial and persistence after a full reload remain unverified in the browser unless stated. B2 storage is mocked.

| Surface and authority | Upload and preview | Replace, delete and order | Mobile, persistence and evidence |
|---|---|---|---|
| Customer profile AVATAR, self only | Partial, B2 upload and U1 disabled state | Single and delete traced | Mobile B2. W/customer.jsx:934–936. Private response no-store in MediaController. OT mediaStaffServiceAndPrivateAvatar |
| Owner dashboard COVER, own salon | Partial, B2 upload | Single and delete traced. OT mediaReplacementPreservesOldUntilVerifiedAndRetriesDeletion covers server lifecycle | Mobile B2. W/owner.jsx:769–772 |
| Owner dashboard GALLERY | Partial, B2 multiple uploads | B2 reorder, delete traced, in-place replacement missing D12 | Mobile B2. OT mediaGalleryIsScopedAndOrdered |
| Owner existing SERVICE | Partial, editor traced for persisted service | Single and delete traced | resources.jsx:407–414. OT mediaStaffServiceAndPrivateAvatar. Mobile and saved public rendering unverified |
| Linked barber BARBER, including eligible owner-barber | Partial, B2 staff upload | Single and delete traced | Desktop B2. panels.jsx:440–471. No separate owner-barber mobile run |
| Linked barber PORTFOLIO | Partial, B2 staff upload | Reorder and delete traced, replacement missing D12 | Desktop B2. Same panel. Separate mobile and reload checks due |
| Reception and admin | No independent editor entitlement found | No salon-wide rights inferred from delegation | Linked staff may use own profile. W/admin.jsx:392 photo gallery unavailable. Verify moderation requirements separately |
| Public discovery, shop and service cards | Partial, read-only | No edit actions expected | directory.jsx:35–88 legacy fallback. F/features/public/catalog.jsx:1042–1050,1153 empty fallback. Public propagation after mutation unverified |
| Salon logo and chair | Unsupported types | No editor or storage type | O/MediaLibrary.java kind inventory and V17. Static branding is separate. No schema expansion proposed |

O/MediaLibrary.java:56–72,94–170,184–230 covers membership, claims, ordering, private avatar access and active public targets. V17 stores metadata. F/features/media/upload.js:1–43 submits bytes through the backend. PhotoIngestion uses bounded worker execution and a decoder timeout. OT mediaRejectsUntrustedOrExpiredUploads and mediaQuotasAndRate cover selected refusals. These checks do not establish live provider enforcement, metadata removal on delivery or complete cross-tenant coverage. Ingestion remained disabled for external providers.
