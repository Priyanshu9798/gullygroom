# GullyGroom Module 03: Salon Management

## Implementation overview

Module 03 adds the salon/location marketplace domain after authentication. The implementation uses a feature-oriented `com.gullygroom.shop` package and preserves PostgreSQL as the authority for ownership, lifecycle state, addresses, schedules, amenities, policies, and audit history.

Implemented surfaces:

- Owner salon CRUD, addresses, weekly hours, holidays, amenities, policies, submission, pause, resume, and archive.
- Public active-salon listing/detail and public amenity catalogue.
- Administrator listing/detail, approval, rejection, suspension, restoration, status history, and amenity catalogue administration.
- Flyway migration `V3__salon_management.sql`.
- Lifecycle and business-hours unit tests.

## Architecture decisions

- JPA entities are never serialized directly; REST contracts are records in `ShopDtos`.
- Owner identity comes from the JWT subject. Owner request DTOs do not contain owner IDs or verification fields.
- Constructor injection is used across services and controllers.
- Service methods own transactions and status-history writes.
- Pessimistic locking is used for administration lifecycle operations; optimistic `@Version` locking protects salon profile updates.
- Dual owner/admin/public services keep authorization and DTO privacy at separate boundaries.
- Redis is not used for public salon reads in this module. PostgreSQL remains authoritative.

## Database design

The migration creates `shops`, `shop_addresses`, `shop_business_hours`, `shop_business_intervals`, `shop_holidays`, `amenities`, `shop_amenities`, `shop_policies`, `shop_documents`, and `shop_status_history`.

```mermaid
erDiagram
    users ||--o{ shops : owns
    users ||--o{ shop_status_history : acts
    shops ||--o| shop_addresses : has
    shops ||--o{ shop_business_hours : has
    shop_business_hours ||--o{ shop_business_intervals : has
    shops ||--o{ shop_holidays : has
    shops ||--o{ shop_amenities : selects
    amenities ||--o{ shop_amenities : categorizes
    shops ||--o| shop_policies : configures
    shops ||--o{ shop_documents : verifies
    shops ||--o{ shop_status_history : logs
```

### Data dictionary

| Table | Purpose | Important constraints |
|---|---|---|
| `shops` | Salon location and lifecycle | Unique public ID/slug, owner FK, status/type checks, optimistic version |
| `shop_addresses` | Authoritative location | Shop primary key, latitude/longitude checks, IANA timezone |
| `shop_business_hours` | One row per weekday | Unique shop/day, day 1-7 check |
| `shop_business_intervals` | One or more local opening intervals | `start_time < end_time`, parent cascade delete |
| `shop_holidays` | Full closures or special-date opening overrides | Valid date range and special-hour pair |
| `amenities` | Administrator-managed catalogue | Unique normalized code |
| `shop_amenities` | Salon/amenity mapping | Composite primary key prevents duplicates |
| `shop_policies` | Future booking configuration | Range checks and at least one payment method |
| `shop_documents` | Verification metadata only | No binary content or external URL trust |
| `shop_status_history` | Actor and transition audit | Actor/shop foreign keys and created timestamp |

Indexes are deliberately limited:

- `idx_shops_owner_id`: owner listing.
- `idx_shops_status`: pending/moderation/admin queues.
- `idx_shops_type_status`: public catalogues by type and status.
- `idx_shop_addresses_city_locality`: city/locality filtering.
- `idx_shop_holidays_shop_dates`: holiday lookup for one shop and date ranges.
- `idx_ssh_shop_created`: status-history newest-first reads.

Unique slug/public-ID constraints prevent duplicate public identity. Slugs are generated from the salon name and collision-suffixed; every create attempt runs in an independent transaction to allow retry after a unique constraint violation.

## Lifecycle

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> PENDING: owner submits
    REJECTED --> DRAFT: owner correction
    PENDING --> ACTIVE: admin approves
    PENDING --> REJECTED: admin rejects
    ACTIVE --> PAUSED: owner pauses
    PAUSED --> ACTIVE: owner resumes
    ACTIVE --> SUSPENDED: admin suspends
    PAUSED --> SUSPENDED: admin suspends
    SUSPENDED --> ACTIVE: admin restores
    SUSPENDED --> PAUSED: admin restores
    DRAFT --> ARCHIVED: owner archives eligible draft
    REJECTED --> ARCHIVED: owner archives
    PAUSED --> ARCHIVED: owner archives
```

The transition policy is in `ShopLifecyclePolicy`. Owners cannot approve or restore suspended applications. Administrators use explicit transitions and cannot approve arbitrary states. Every service transition writes `ShopStatusHistory`.

### Future booking implications

- `ACTIVE`: eligible for future public discovery and booking.
- `PAUSED`: hidden from new booking behavior and resumeable by owner.
- `SUSPENDED`: excluded publicly and not restorable by owner.
- `ARCHIVED`: terminal from normal owner operations and excluded publicly.
- `DRAFT/PENDING/REJECTED`: never returned in public catalogue queries.

## Business hours and time

`BusinessHoursValidator` rejects duplicate weekdays, closed days with intervals, open days without intervals, equal/reversed time ranges, overnight ranges, and overlaps. Overnight schedules are explicitly unsupported. Database intervals are local wall-clock `TIME` values. The address stores IANA timezone `Asia/Kolkata` by default. Actual future appointment instances must use timezone-aware instants, while recurrence remains local wall-clock.

Holiday ranges use `[startDate, endDate]` overlap semantics. A holiday override cannot overlap another override for the same shop. Regular weekly hours are superseded by a special-date override. Closure precedence is: matching special-date closure → matching special-date opening → regular weekday hours. Closing changes affect future availability and must invalidate no in-progress booking implementation (none exists in this module).

## Public and owner DTO boundaries

Public detail responses expose public ID, slug, profile, public contact, address, amenities, weekly hours, and a policy summary. Public responses do not expose owner IDs, verification documents, verified-by IDs, private audit history, or latest rejection reason.

Owner and administrator responses include the owner-facing status and profile fields. `OwnerShopResponse` is separate from JPA entities and never accepts owner, status, verification, or verified-by fields as request input.

## API endpoints

Owner:

- `POST /api/v1/owner/shops`
- `GET /api/v1/owner/shops`
- `GET /api/v1/owner/shops/{shopId}`
- `PATCH /api/v1/owner/shops/{shopId}`
- `PUT /api/v1/owner/shops/{shopId}/address`
- `GET|PUT /api/v1/owner/shops/{shopId}/business-hours`
- `POST|GET /api/v1/owner/shops/{shopId}/holidays`
- `PATCH|DELETE /api/v1/owner/shops/{shopId}/holidays/{holidayId}`
- `PUT /api/v1/owner/shops/{shopId}/amenities`
- `GET|PUT /api/v1/owner/shops/{shopId}/policies`
- `POST /api/v1/owner/shops/{shopId}/submit`
- `POST /api/v1/owner/shops/{shopId}/pause`
- `POST /api/v1/owner/shops/{shopId}/resume`
- `POST /api/v1/owner/shops/{shopId}/archive`

Public:

- `GET /api/v1/shops?city=&locality=&shopType=&q=&amenity=&page=&size=`
- `GET /api/v1/shops/{slug}`
- `GET /api/v1/amenities`

Administrator:

- `GET /api/v1/admin/shops?status=&page=&size=`
- `GET /api/v1/admin/shops/{shopId}`
- `POST /api/v1/admin/shops/{shopId}/approve`
- `POST /api/v1/admin/shops/{shopId}/reject`
- `POST /api/v1/admin/shops/{shopId}/suspend`
- `POST /api/v1/admin/shops/{shopId}/restore`
- `GET /api/v1/admin/shops/{shopId}/status-history`
- `POST /api/v1/admin/amenities`
- `PATCH /api/v1/admin/amenities/{amenityId}`

## Authorization matrix

| Operation | CUSTOMER | STAFF | OWNER | ADMIN |
|---|---|---|---|---|
| Create/update own salon | Deny | Deny | Allow | Allow policy endpoint only if also owner |
| Read/update Shop 2 from Owner A | Deny | Deny | Deny | Allow by moderation role |
| Public catalogue/detail | Allow | Allow | Allow | Allow |
| Approve/reject/suspend/restore | Deny | Deny | Deny | Allow |
| Manage amenities | Deny | Deny | Deny | Allow |

Service-level ownership checks also verify `ownerUserId == JWT subject`; URL IDs alone never establish ownership.

## Concurrency

- Profile update requests may send `version`; mismatches return HTTP 409.
- Admin lifecycle writes use `findByIdForUpdate` to serialize contrary transitions.
- Slug uniqueness is enforced in PostgreSQL and retried independently.
- Holiday and amenity mappings use database constraints.
- Business-hours replacement deletes existing rows and validates the full schedule before replacement.

## Redis and caching

No public catalogue cache is enabled. This avoids stale visibility after approval/suspension and keeps the first implementation safe. Redis remains available for Module 02 rate limits. A future public cache should use keys by slug/filter page, short TTL, and database-commit invalidation.

## Frontend integration contract

### Existing frontend DTO discrepancies

The mock frontend uses `id`, `ownerId`, `area`, `address`, `approval`, `operational`, integer hours, and a daily break object. The backend uses `publicId`, authenticated owner ID, `locality/city/addressLine1`, lifecycle `status`, IANA timezone, `LocalTime` intervals, and no gallery/image fields. Image uploads and mock approval histories are out of scope.

Examples:

Create salon:

```json
{
  "name": "Jabalpur Cuts",
  "description": "Modern neighbourhood barbershop",
  "shopType": "GENTS",
  "contactEmail": "contact@jabalpurcuts.in",
  "contactMobile": "+919876543210",
  "websiteUrl": "https://jabalpurcuts.in",
  "businessRegNumber": "MP-UP-1234"
}
```

Address:

```json
{
  "addressLine1": "12 Civic Centre",
  "locality": "Wright Town",
  "city": "Jabalpur",
  "state": "Madhya Pradesh",
  "postalCode": "482002",
  "countryCode": "IN",
  "latitude": 23.168000,
  "longitude": 79.932000,
  "timezone": "Asia/Kolkata"
}
```

Business hours:

```json
{
  "days": [
    {
      "dayOfWeek": 1,
      "closed": false,
      "intervals": [
        {"startTime": "09:00:00", "endTime": "13:00:00"},
        {"startTime": "14:00:00", "endTime": "20:00:00"}
      ]
    },
    {"dayOfWeek": 7, "closed": true, "intervals": []}
  ]
}
```

The frontend should map loading to skeleton/spinners, empty lists to explicit empty states, validation/409/403 responses to field or action errors, and success to refreshed TanStack Query data.

## Verification documents

`shop_documents` stores metadata and a `storageKey`; it does not store base64 or arbitrary trusted external URLs. Submission does not yet require production object-storage documents because secure upload is deferred to Module 05.

## Known limitations

- No image upload or secure verification-document upload.
- No staff scheduling, chairs, services, payments, or appointment slot generation.
- No Redis GEO/PostGIS nearby search.
- No full-text relevance ranking.
- No actual booking availability calculation.
- Docker is required for the current Testcontainers suite.

## Test status

Baseline compilation initially found and fixed an undefined `action` variable in `RedisRateLimiter`.

Final command run with Docker Desktop available:

```text
mvnw.cmd clean verify
Tests run: 32, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

Container-backed authentication, PostgreSQL, Redis, and Swagger tests passed:

- `AuthIntegrationTest`: 5
- `JwtAndRateLimitIntegrationTest`: 3
- `PostgresIntegrationTest`: 5
- `RedisIntegrationTest`: 1
- `SwaggerProductionDisabledTest`: 1

Unit and exception tests also passed:

- `GlobalExceptionHandlerTest`: 6
- `ProductionEnvironmentValidatorTest`: 2
- `ShopLifecyclePolicyTest`: 4
- `BusinessHoursValidatorTest`: 5

## Module 02 hardening audit

Module 02 changes in the current implementation include independent IP/identity Redis bucket keys, absolute refresh-session expiry, refresh-session revocation, CSRF matching for refresh/logout, live account/status JWT conversion, and audit/transaction work in authentication services. The Redis compile defect found during baseline verification was fixed by logging the actual rule name. Remaining environment-dependent concurrency/Docker tests require Docker Desktop.

## Interview revision

1. Why use a modular monolith? It limits deployment complexity while preserving feature boundaries.
2. Why PostgreSQL for salons? PostgreSQL provides FKs, constraints, transactions, and locking.
3. Why UUID public IDs? They avoid exposing database IDs and remain link-safe.
4. Why server-generated slugs? Slugs are public stable identifiers owned by the server.
5. How are duplicate slugs handled? Unique constraint plus independent retry transactions.
6. What is the lifecycle purpose? It separates draft, review, publication, moderation, and archival.
7. Why separate owner/admin services? It applies least-privilege and policy boundaries.
8. How is owner authorization enforced? JWT subject plus `findByIdAndOwnerUserId`.
9. Why not accept owner ID? It prevents privilege escalation and mass assignment.
10. What does optimistic locking protect? Concurrent profile updates.
11. What does pessimistic locking protect? Concurrent contradictory lifecycle transitions.
12. Why is status history append-only? It provides accountability and transition audit.
13. Why no ON DELETE CASCADE for shops? It prevents accidental destruction of location/audit data.
14. Why TIMESTAMPTZ? Audit timestamps represent absolute instants.
15. Why LocalTime weekly schedules? Recurring opening hours are wall-clock values.
16. Why IANA timezone? It interprets local dates and future instants correctly.
17. Why reject overnight intervals? The model explicitly supports recurring same-day intervals only.
18. How are overlapping intervals detected? Sorted intervals and adjacent end/start comparisons.
19. How do holidays override weekly hours? Matching date overrides regular weekday recurrence.
20. Why normalize amenities? It avoids duplicate/arbitrary strings and supports catalogue constraints.
21. Why unique amenity mappings? Composite PK prevents duplicate relationships.
22. Why at least one payment method? It prevents future booking configurations with no payable path.
23. Why is public contact public? The requirement allows public business contact, not owner-private contact.
24. Why not expose documents? Signed storage metadata may reveal private evidence.
25. Why paginate? It prevents unbounded data and memory use.
26. Why deterministic sorting? It makes pages stable for identical inputs.
27. Why bounded page size? It prevents abusive resource consumption.
28. Why no public cache yet? Avoid measurable stale-visibility complexity before real need.
29. Why invalidate future caches on lifecycle changes? Suspended/archived salons must disappear immediately.
30. Why retain documents metadata in PostgreSQL? It avoids binaries and supports later object storage.
