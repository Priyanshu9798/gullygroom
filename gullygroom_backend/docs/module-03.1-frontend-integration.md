# GullyGroom Module 03.1: Frontend-Backend Integration

## Baseline and scope

This module integrates the existing React frontend with the verified Modules 01-03 backend. It does not add booking, payment, staff, chair, service, review, image, or advanced-search modules.

Verified baseline:

- Repository is clean at the Module 03 commit.
- Docker Engine is available.
- Maven 32-test suite passes.
- Frontend tests pass at 42 tests.
- Frontend production build succeeds.

## Architecture audit

The frontend originally used a browser `localStorage` mock store and an HTTP adapter that referenced nonexistent bootstrap and future booking endpoints. It now uses:

- `mock` mode: isolated demonstration store with synthetic seed data.
- `http` mode: Spring Boot REST APIs with no mock fallback.
- TanStack Query: server state, caching, invalidation, pagination and retries.
- React external store: existing workspace compatibility data in HTTP mode.
- RFC 9457 ProblemDetail parsing into `DomainError`.
- Route-level lazy loading for public and workspace bundles.

Production mode never reads or writes the synthetic `gullygroom-demo-v1` store.

## API mapping

| Frontend operation | Backend endpoint |
|---|---|
| Register customer/owner | `POST /api/v1/auth/register` |
| Verify email | `POST /api/v1/auth/verify-email` |
| Resend verification | `POST /api/v1/auth/resend-email-otp` |
| Login | `POST /api/v1/auth/login` |
| Restore session | `POST /api/v1/auth/refresh` |
| Logout | `POST /api/v1/auth/logout` |
| Logout all | `POST /api/v1/auth/logout-all` |
| Forgot password | `POST /api/v1/auth/forgot-password` |
| Reset password | `POST /api/v1/auth/reset-password` |
| Current profile | `GET /api/v1/users/me` |
| Update profile | `PATCH /api/v1/users/me` |
| Change password | `POST /api/v1/users/me/change-password` |
| Sessions | `GET /api/v1/users/me/sessions` |
| Public catalogue | `GET /api/v1/shops` |
| Public detail | `GET /api/v1/shops/{slug}` |
| Public amenities | `GET /api/v1/amenities` |
| Owner salons | `/api/v1/owner/shops` |
| Owner address/hours/holidays/amenities/policies | Corresponding owner endpoints from Module 03 |
| Admin moderation | `/api/v1/admin/shops` and `/api/v1/admin/amenities` |

## Authentication sequence

```mermaid
sequenceDiagram
    participant R as React
    participant API as Spring Security
    participant DB as PostgreSQL
    participant Redis as Redis

    R->>API: GET /auth/csrf
    API-->>R: XSRF-TOKEN cookie
    R->>API: POST /auth/register or /auth/login + X-XSRF-TOKEN
    API->>DB: Create account or authenticate
    API->>Redis: Check security limits
    API-->>R: accessToken in JSON + HttpOnly refresh cookie
    R->>API: GET /users/me Authorization Bearer
    API-->>R: role and account state
    R->>API: POST /auth/refresh on reload or 401
    API->>DB: Rotate refresh session
    API-->>R: next accessToken
```

Access tokens remain in JavaScript memory. Refresh tokens remain in `HttpOnly` cookies and are never copied to local storage. Concurrent 401 responses share one refresh promise. Web Locks serialize refresh operations across browser tabs where supported. Cookie refresh/logout requires `X-XSRF-TOKEN`.

## React state

- Mock mode uses the existing engine and seed store.
- HTTP mode uses real APIs and builds only compatible view data.
- TanStack Query owns server responses and caches.
- `useStore` hydrates the session through refresh plus `/users/me`.
- Public catalogue uses query paging and URL filters.
- Unsupported feature methods throw `NOT_AVAILABLE` instead of fake success.

## CORS and CSRF

Production CORS must contain exact HTTPS frontend origins. Credentials are allowed; wildcard origins are prohibited. Bearer API calls are not CSRF-protected, but refresh/logout always require CSRF even when an Authorization header is present.

## Error handling

The API client:

- applies a 15-second timeout;
- supports external `AbortController` signals;
- parses ProblemDetail `detail`, `code`, and `fieldErrors`;
- retries a bearer-authenticated request at most once after refresh;
- prevents login/register/refresh 401 loops;
- exposes HTTP status and user-safe messages.

## Frontend performance

Public catalogue/detail and workspace bundles use route-level lazy imports. Server catalogue queries use one-minute cache and pagination. Search is debounced in the existing search component. Mock-only assets remain demo-only. HTTP mode receives no invented ratings, prices, staff, availability or booking history.

## Environment variables

Frontend:

| Variable | Purpose |
|---|---|
| `VITE_DATA_MODE` | `mock` or `http`; production must use `http` |
| `VITE_API_BASE_URL` | Spring API base, normally `/api/v1` |
| `VITE_BASE_PATH` | Slate/Vite router base |

Backend:

| Variable | Purpose |
|---|---|
| `SERVER_PORT` | Listening port |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | Redis |
| `JWT_PRIVATE_KEY_PEM`, `JWT_PUBLIC_KEY_PEM` | RS256 key pair |
| `OTP_HMAC_SECRET` | Verification OTP hashing |
| `CORS_ALLOWED_ORIGINS` | Exact frontend origin allowlist |
| `AUTH_COOKIE_SECURE`, `AUTH_COOKIE_SAME_SITE` | Refresh cookie |
| `EMAIL_PROVIDER` | `none`, `brevo`, or `resend` |
| `EMAIL_API_KEY`, `EMAIL_FROM_ADDRESS`, `EMAIL_SENDER_NAME` | Email provider |
| `SMS_PROVIDER` | `none` until a real SMS provider is configured |

## Email and SMS provider evaluation

| Provider | Integration | India/sender requirements | Cost consideration |
|---|---|---|---|
| Brevo | API key and sender domain | Sender/domain verification; DLT for SMS | Tier and sending-volume dependent |
| Resend | API key and verified domain | Domain verification; SMS not a primary product | Tier and sending-volume dependent |
| ZeptoMail | Zoho transaction account and API key | Domain/DNS verification | Zoho plan dependent |
| Amazon SES | AWS IAM credentials and approved identity | Domain verification and sandbox/production approval | Pay-per-email/transfer |
| MSG91 | API key/template configuration | TRAI DLT entity/sender/template registration | Indian route plan dependent |
| 2Factor | API and template configuration | DLT sender/template registration | Route/OTP plan dependent |
| Twilio | Account SID/auth token | Messaging compliance and approved sender | Pay-per-SMS plus sender charges |

Brevo and Resend HTTP adapters are implemented behind `EMAIL_PROVIDER=brevo|resend`. Configure a valid API key and a sender address/domain verified in that same provider account; check the provider dashboard for account restrictions and recipient limits. Rejected requests return 503 and backend logs include only the provider and upstream HTTP status (never credentials, recipient addresses, OTPs, or response bodies). Amazon SES and the SMS providers require approved paid accounts and verified senders; no credentials or paid resources are included. Production has a hard 503 fallback if no real email adapter is selected. SMS remains optional and unavailable SMS calls return a service-unavailable result rather than simulated success.

## Unimplemented features

In HTTP mode, the frontend reports the following as unavailable:

- appointment booking and slot generation;
- staff/chair/service management;
- payments/refunds/coupons;
- reviews and favorites backed by backend data;
- multiple image uploads;
- Redis GEO/PostGIS search;
- live queues and advanced analytics.

## Zoho deployment preparation

Frontend Slate:

- build with `VITE_DATA_MODE=http`;
- set `VITE_API_BASE_URL=/api/v1` for same-origin reverse routing or a verified HTTPS AppSail URL;
- enable SPA fallback to `index.html`;
- configure `VITE_BASE_PATH` if hosted below a subpath.

Backend AppSail:

- Java 21 executable JAR;
- expose `SERVER_PORT`;
- external PostgreSQL and Redis endpoints;
- TLS and exact CORS origins;
- RS256 private/public PEM variables;
- health probe `/actuator/health`;
- HTTPS cookie `Secure=Lax/None` according to origin deployment;
- liveness/readiness logs and rollback JAR.

No paid deployment or resources are activated in this module.

## Test status

- Backend Maven: `32` tests, `0` failures, `0` errors.
- Frontend lint: previously completed with 10 Fast Refresh warnings and no errors.
- Frontend Vitest: `42` tests pass.
- Frontend production build: succeeds.
- E2E acceptance: blocked until real provider credentials and running HTTP-mode server are available.

## Security verification checklist

- JWT subject and role remain backend-authorized.
- Owner salon writes use owner-specific service checks.
- Public DTO excludes verification documents and private owner data.
- Access token is memory-only.
- Refresh cookie is `HttpOnly`.
- CSRF protects public cookie-backed auth actions.
- CORS uses explicit origins.
- Refresh replay and revocation remain backend-protected.
- Production never silently enables mock data.

## Interview revision

1. Why separate mock and HTTP data modes? It prevents development state from leaking into production.
2. Why keep access tokens in memory? It reduces persistent theft risk.
3. Why keep refresh tokens in HttpOnly cookies? JavaScript cannot read them.
4. Why single-flight refresh? It prevents rotated refresh replay.
5. Why Web Locks? They coordinate refresh across tabs.
6. Why parse ProblemDetail? It provides standardized status and validation behavior.
7. Why retry 401 once? It refreshes one expired access token without loops.
8. Why not retry refresh itself? Repeated refresh replay may revoke a family.
9. Why exact CORS origins? Wildcards are unsafe with credentials.
10. Why CSRF for refresh/logout? HttpOnly cookies are still automatically attached.
11. Why bearer calls exempt from CSRF? A browser cannot attach a token header without script access.
12. Why no mock fallback in HTTP mode? Silent production demo data is security/error misleading.
13. Why map backend shop to a view shape? It preserves existing UI while production has real data.
14. Why public slugs instead of numeric IDs? Stable shareable public identity.
15. Why owner numeric ID for mutations? Backend mutation endpoints use internal ownership IDs.
16. Why 15-second timeout? It bounds hanging requests.
17. Why TanStack Query? It deduplicates and caches server state.
18. Why route lazy loading? It reduces initial JavaScript.
19. Why debounce search? It limits API calls.
20. Why server pagination? It avoids loading all salons.
21. Why no booking UI in HTTP? The backend module is absent.
22. Why provider adapters behind profiles? Logging adapters must not run in production.
23. Why fail production email provider config? It avoids pretending delivery succeeded.
24. Why domain verification for email/SMS? It establishes authorized sender identity.
25. Why DLT for India SMS? TRAI requires entity/template registration.
26. Why health checks? Deployment readiness needs database and process liveness.
27. Why HTTPS for cookies? It protects refresh credentials in transit.
28. Why rollback JAR? It restores the prior executable quickly.
