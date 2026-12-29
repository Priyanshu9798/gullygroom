# BE.4 offer notification design — proposal only

`Favourites` stores customer–salon favourites. `SalonOffers` supports owner draft and administrator status transitions; only ACTIVE/time-valid/budget-valid offers can affect quoting. `OfferCampaigns` creates administrator campaigns, including ACTIVE, with code, validity, budget and redemption checks. No source-verified publish event, promotional preference, bulk recipient query or sender for either offer type was found.

## Favourite salon offer

At a committed transition to ACTIVE, write one durable publication event keyed by offer ID and activation occurrence. A bounded worker selects currently active favourite customers in pages, applies offer eligibility and affirmative promotional consent, and inserts recipient records with `(offer, activation, customer)` uniqueness. Recheck ACTIVE, time window, eligibility, consent and current favourite membership immediately before delivery; removing a favourite before send suppresses it. Expiration or suspension cancels queued delivery. No message for draft, rejected or expired offers. Use a customer-authorized salon/offer link and avoid exposing other recipients.

## Administrator offer

An active admin campaign needs a separately approved audience/eligibility rule. Current quote-by-code/redemption checks do not define who may be contacted. After that rule and consent exist, use the same bounded event/recipient pattern with campaign ID and activation occurrence. Do not infer that all customers are eligible or send admins' routine campaigns to every account.

## Acceptance and decisions

Requires approval of promotional opt-in/unsubscribe, eligibility/audience, reactivation semantics, database schema for durable fan-out, email/SMS channel and spend cap. Prefer in-app first; email only with explicit consent and an unsubscribe path. Test draft/paused/expired transitions, duplicate worker execution, removal of favourite, concurrent opt-out, cross-tenant selection, batch bounds and stale-link behavior with capture-only sender. No implementation or migration occurred in BE.2.
