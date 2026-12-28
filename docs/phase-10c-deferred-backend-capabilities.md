# Phase 10C deferred public discovery capabilities

The approved Phase 10C implementation stays within the existing public API. The following are **optional future product/API decisions**, not implemented frontend controls or confirmed production defects. Any change needs separate contract and business-policy approval, representative query plans/index evidence and pagination/visibility regression checks.

| Capability | Current API and user impact | Future contract and query implications | Acceptance and proposed phase |
| --- | --- | --- | --- |
| Service-name search | `q` searches salon name; typing a service name will not retrieve matching salons | Define public search semantics, join/index strategy and ranking, then guard pagination and visibility | Approved service query returns only eligible salons, stable count/order; Phase 10C future backend slice |
| Service-category filter | `/shops` ignores category; mock-only shortcut is hidden in connected mode | Add validated category parameter and efficient service join/exists query | Category matches published available services without duplicate salons; future backend slice |
| Price range | Listing has no authoritative service price | Define whether minimum, any-service or selected-service price applies; query/index and currency rules | Results and shown price use one approved definition; future backend slice |
| Starting-price summary | Public listing has no service price | Add aggregate/projection only after price rule; avoid per-card N+1 | Actual published eligible service minimum matches detail; future backend slice |
| Price sorting | No price sort contract | Define treatment of no-price salons and stable tie ordering; measure query cost | Stable paginated order under approved semantics; future backend slice |
| Distance sorting | No distance search contract | Define origin, coordinate quality, radius, privacy and geospatial query/index | Distance is derived from approved origin and real coordinates; future backend slice |
| Device location | No permission/request flow for location discovery | Separate consent, fallback city, retention/privacy and geolocation policy | Denial and imprecise results handled without blocking discovery; future UX/backend decision |
| Open-now | No verified public hours/timezone search semantics | Define holiday, break, timezone and booking-availability distinction | No misleading availability claim; future backend slice |

There is no application public backend cache, no Caffeine and no new Redis instance. Security Redis remains reserved for security/SMS controls. Phase 10D booking redesign is separate.
