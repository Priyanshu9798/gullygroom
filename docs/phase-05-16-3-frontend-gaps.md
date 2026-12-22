# Phase 05.16.3 — Frontend integrations and implementation order

[Findings, reproduction steps and path key](phase-05-16-3-coverage-audit.md) · [Coverage matrix](phase-05-16-3-screen-matrix.md)

## Missing or incomplete connections

Priorities below refer to remediation or scope review. Existence of an API does not require exposing it to a new audience.

| Priority | Surface | Evidence | Decision or verification needed |
|---|---|---|---|
| P1 | Owner policy editor and appointment rules | D01, settings update shop_policies while allocation reads shops | Establish authoritative server semantics first. Show effective values after reload and test conflict cases |
| P2 | Salon holidays | D07, J/shop/OwnerShopController.java GET and POST /api/v1/owner/shops/{shopId}/holidays, PATCH and DELETE on a holiday ID | Separate full closures from individual leave. Test an existing appointment and a different tenant |
| P2 | Visit actions and payment state | D08–09, U3 shared visit controls | Align action eligibility and refund wording with server state. Cover pending, processed, failed and duplicate callbacks |
| P2 | History beyond the server cap | D10, search over a bounded response | Requires server pagination or search. Test the 301st item and stable ordering |
| P2 | Admin user status and operations | D11, UserController status write, no connected directory, mock operations unavailable | Confirm approved operations before any API expansion. Keep account data minimized and audit privileged changes |
| P2 | Gallery and portfolio replacement | D12, MediaEditor.jsx:131–141 omits prior ID for multiple items | Test a full collection, failed replacement, retained order and cleanup |
| P2 | Public gallery failure feedback | F/features/public/catalog.jsx:1042–1050,1153 returns or supplies an empty array when media data is absent or invalid | Test a failed gallery request versus a genuinely empty collection. Keep booking usable and distinguish retryable failures. Static risk, no reproduced outage |
| P2 | Capability copy | D06, home and onboarding | Bind to actual connected capabilities. Test enabled and unavailable states independently |
| P3 | Account sessions | D14, UserController.java:92–116 and client.js:683 | Review profile list, individual revocation and logout-all scope |
| P3 | Amenities and archive | OwnerShopController.java PUT /{shopId}/amenities and POST /{shopId}/archive under owner shops. No complete connected workflow verified | Confirm intended scope before surfacing either. Archive requires authorization, confirmation and future-visit safeguards |
| P3 | Admin photo visibility | W/admin.jsx:392, public delivery filters in O/MediaLibrary.java:218–230 | Confirm whether approval requires unpublished media. Never expose unpublished originals through public URLs |

The last three scope questions do not authorize additional modules. The public gallery risk and scope checks are separate from the numbered defect count. Mock booking components, a separate calendar grid and standalone calls to every menu or quote endpoint are not prerequisites for a working connected booking flow. Logo and chair images would require a new type decision. No provider activation is needed for this plan.

## Recommended order after approval

1. **Contain data exposure (D03, D02).** Remove sensitive test output at its source and scan captured output with synthetic canaries. Decide offline retention and sign-out behavior before changing storage. Verify a second identity on the same device cannot recover a prior identity's contact data. Keep meaningful error reporting.
2. **Resolve booking policy authority (D01).** Agree precedence for conflicting persisted values, defaults and existing bookings. Exercise both editors, reload, slots, holds and confirmation against the same limits, including concurrent attempts. Review any data migration separately.
3. **Make offline recovery reliable (D04, D05, D13).** Test invalid records, stale entries, account switches, reconnect, retries and duplicate prevention with a UTC browser and Kolkata salon. Require an actionable recovery path and explicit local times.
4. **Align lifecycle and scheduling (D07–D10).** Run owner, customer, delegated receptionist and barber scenarios across upcoming, grouped, offline and cancelled visits. Require server denial for forbidden mutations, protected confirmed bookings and accurate refund states. Verify older history.
5. **Connect approved UI gaps (D06, D11, D12, D14).** Resolve scope questions before implementing admin or session controls. Test media at mobile and desktop widths with mocked storage, reload, rejected files, denied cross-tenant requests and disabled provider. Verify booking remains available during media failure.
6. **Repeat acceptance.** Run the audit commands on a clean checkout, repeat fresh onboarding and browser fixtures against disposable dependencies, and convert reproduced failures into assertions. Reconcile the baseline 112 backend and 93 frontend cases with any additions. Review unresolved gaps before closure. No deployment or external account access is part of this sequence.
