# Phase 10C.2 salon discovery implementation

Status: **locally implemented; rendered visual and connected backend acceptance pending**. Branch `feature/phase-10-frontend-design-system`, baseline HEAD `7e19e2cde208823c80ce91773d77d99d364c6ef2`. The user approved the discovery layout, compact cards, inline filters, existing amenity API, original category drawings where supported, and deferred backend search features. No Git checkpoint is authorized in this phase.

## Implemented

- `/shops` uses an editorial introduction, location label, existing debounced `SearchBar`, normal-flow filter disclosure, actual result count, supported sort, compact cards, pagination, and the existing public shell. Cards continue to use the real photo delivery and favourite hook. The mock catalogue retains its supported category shortcuts, occasion planner, distance and price controls; those mock-only controls are not presented as connected HTTP capabilities.
- Connected HTTP filters map to the existing `GET /shops` contract: salon-name `q`, city, locality (`area`), shop type, one amenity code, minimum rating, and top-rated sort. URL state persists across reloads; changing a filter removes the page parameter. The amenities catalogue uses `GET /amenities` with a five-minute React Query stale window and has loading, empty, error and retry states. Saved salons are filtered only among **loaded** results and are labelled that way.
- Live listing cards show an actual reputation only if returned. They never invent a service price, service count, distance, offer, verification or live availability. A missing connected cover uses the original branded salon illustration; the HTTP mapper no longer assigns a stock editorial photo to a real salon.
- The layout is three columns on wide screens, two at tablet widths and compact horizontal cards on phones. Filters expand in document flow. Existing bottom navigation remains on discovery.

## Evidence and limits

Three unique connected discovery/photo test methods pass: amenity code and search/URL preservation with pagination reset and top-rated sort; Load more with guest save control; and missing-cover original illustration. The updated 15-method mock route suite passes in its last execution; earlier executions and failures are recorded in [Phase 10C.4](phase-10c4-responsive-verification.md). Customer build and lint pass. Tests use synthetic responses and do not prove a running backend accepts every filter combination. Browser screenshots are blocked by local Chrome/Edge GPU-process failure. Design acceptance requires rendered review and actual connected HTTP checks.

See [deferred capabilities](phase-10c-deferred-backend-capabilities.md) for service-name/category, price, distance and location features requiring a later API decision. The approved React Query plus PostgreSQL architecture, security Redis isolation, booking route and all authorization controls remain in place.
