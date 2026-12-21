# Phase 06 API contract

Base path /api/v1. Authentication and CSRF use the existing request client and Spring configuration. All writes require a valid session and anti-forgery token. No customer identifier in request bodies is authoritative. All identifiers below are scoped by server-side checks. Stale or consumed opportunities return 409. Missing resources can return 404. Role denial is 403. Invalid business values return 422 or binding errors. A denied moderation action never grants publication authority.

|Method and path|Caller and request|Result|
|---|---|---|
|GET /reviews/visits/{visit}|Receipt party|Confirmation flags and customer-owned content revisions, or unavailable|
|PUT /reviews/visits/{visit}/confirm/{kind}|Customer RECEIVED or linked barber PERFORMED|204, idempotent proof|
|POST /reviews/visits/{visit}/{subject}|Verified active customer after RECEIVED on an eligible completed online root. PERFORMED is independent. SALON or BARBER, JSON rating and optional text|Review UUID|
|PUT /reviews/{id}?revision=N|Author, rating and text|204 before edit cutoff|
|DELETE /reviews/{id}?revision=N|Author|204, irreversible content erasure|
|GET /shops/{slug}/reviews|Public, page from zero, order NEWEST, HIGHEST or LOWEST, optional staff membership|Summary, distribution, up to 20 reviews and more flag|
|GET /shops|Public, existing filters plus minimumRating 0–5 and topRated boolean|Summary cards with reputation.votes and average if rated|
|GET /shops/{slug}/staff and GET /visits/options|Public team or customer offers|Additional votes and average|
|GET /reviews/owner/{shop}|Current owner, zero-based page|20 published reviews and reply metadata|
|PUT /reviews/{id}/reply|Owner, text and revision|New revision|
|DELETE /reviews/{id}/reply?revision=N|Replying owner|New revision|
|POST /reviews/{id}/reports/{category}|Active non-author, SPAM, ABUSE, IMAGE, FAKE, PRIVACY, HARASSMENT or OTHER|Submitted, unique per actor and review|
|POST /reviews/{id}/appeal|Original author, text and revision|One appeal after moderation|
|GET /reviews/queue|Active ADMIN, zero-based page|20 moderation targets, categories and appeal state|
|GET /reviews/queue/{review}/photos/{asset}|Active ADMIN with an open report or hidden/removed review|Private JPEG with no-store, unavailable on mismatched or resolved targets.|
|POST /reviews/{id}/decision|Active ADMIN, action, reason code and revision|HIDE, REMOVE, DISMISS, RESTORE or START_APPEAL, ACCEPT_APPEAL, REJECT_APPEAL, CLOSE_APPEAL|
|GET /favourites?before=N|Customer, initial cursor 0|Newest 30, total and more flag. Next cursor is final row ID|
|GET /favourites/membership?slug=S&staff=N|Customer. Omit staff for salon|Exact saved status for one target beyond the displayed page|
|PUT or DELETE /favourites/{slug}?staff=N|Customer. Omit staff for salon|Explicit saved state|
|POST /notifications/optional/{kind}/{enabled}|Customer, REVIEW or REBOOK, boolean|Preference saved. Existing notification pages also return optional flags|
|GET /reputation|Owner with shop or personal barber without shop. days 7, 30, 90 or ISO start and end|Lifetime and date-filtered metrics|

Use existing /media routes with kind REVIEW, numeric media_target and shop from the author response. Authorization grants expire in five minutes. Private thumbnail retrieval uses the existing owner-only preview path. Public JPEG retrieval at /shops/{slug}/review-photos/{id} checks active original salon and current publication on every request. No direct browser signature or provider credentials.

GET /visits adds repeat_services to completed online roots. Historical selections are untrusted hints. The existing options, slot, quote, hold, payment and confirmation endpoints remain authoritative. No existing Phase 05 contract is retired.

## Confirmed fraud restriction (V25)

An active ADMIN can POST to `/api/v1/reviews/eligibility/{visit}/restrict` with a nonzero UUID in `caseReference` and `independentlyConfirmed` set to true. The moderation queue includes the visit UUID and restricted flag. Use the visit from a verified independent case. A report, moderation reason or refund does not establish fraud. The server records the administrator, visit, case reference, timestamp and fixed reason. It relies on the administrator to verify the external case.

The decision covers both review subjects for one receipt. It suppresses waiting reminders and marks unread optional reminders obsolete. V26 also returns the decision UUID with the restricted flag. A repeated or unavailable decision conflicts. Deleting authored content remains available.

## Correction (V26)

Active ADMIN users can retrieve the current decision, case reference and timestamp with GET `/api/v1/reviews/eligibility/{visit}/restriction`. After verifying the case, POST to `/api/v1/reviews/eligibility/{visit}/reverse` with the displayed decision UUID in `decision` and a required `reason` of WRONG_VISIT, CASE_OVERTURNED or EVIDENCE_CORRECTED. Use the authenticated CSRF-protected client. A stale or repeated decision conflicts. Reload the case before taking further action.

The receipt lock serializes changes. The original administrator, timestamp, reference and reason stay intact. The correction records its own actor, timestamp and reason. It never changes review visibility, deadlines, appeals, consent or booking state. Only waiting work paused by that exact incident can resume, subject to current consent and normal dispatcher checks. Previously delivered messages, historical V25 suppressions without provenance and work cancelled by opt-out are never replayed.

## V27 review eligibility and public cover contract

The public shop detail response includes `cover`, a width-to-signed-variant map for the current READY cover, empty when unavailable. The listing and detail share the existing media adapter. Original, private and review asset URLs are never part of this field. GET review status retains both confirmation flags. Only customer receipt is required for the two editor opportunities and the optional initial review reminder. Barber confirmation remains independent. Rebooking and returning-customer metrics retain both proofs.

Operational assets and review assets use independent per-salon limits `MEDIA_SHOP_LIMIT` and `MEDIA_REVIEW_SHOP_LIMIT`. Each defaults to 100 and is bounded to 1–10000. A live pending grant consumes a slot. One replacement may share the original's slot and requires that READY original at finalization. Duplicate successors conflict. An expired grant cannot finalize. Three slots per review and the existing actor grant rate still apply.
