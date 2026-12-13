# GullyGroom — Module 02: Authentication, Authorization & User Management

## 1. Implementation Overview

Module 02 builds a production-oriented authentication, authorization, and user management layer on top of the Module 01 foundation:

- **Roles:** `CUSTOMER`, `OWNER`, `STAFF`, `ADMIN` (public registration restricted to `CUSTOMER` and `OWNER`; `STAFF` via `StaffInvitation`; `ADMIN` via `AdminBootstrapRunner` without default passwords).
- **Mandatory Email Verification & Optional Mobile Verification:** 6-digit `SecureRandom` OTPs stored as purpose-bound keyed HMAC-SHA256 hashes (`verification_challenges`), 5-minute TTL, 60-second resend cooldown, max 5 attempts, pessimistic row locking.
- **Password Authentication:** `DaoAuthenticationProvider` + `GullyGroomUserDetailsService` + `BCryptPasswordEncoder` (strength 12, explicit 72-byte UTF-8 ceiling, minimum 12 characters), supporting email or **verified** E.164 mobile login.
- **JWT Access Tokens:** RS256-signed 15-minute JWTs via `NimbusJwtEncoder` / `NimbusJwtDecoder` with issuer, audience, expiry, algorithm, and live DB `account_status` + `password_changed_at` validation (`JwtUserStatusConverter`).
- **Refresh Sessions:** 7-day cryptographically random opaque tokens stored as SHA-256 hashes (`refresh_sessions`) in `HttpOnly` cookies, with rotation, token family tracking, replay detection, multi-device session listing, and `logout` / `logout-all`.
- **CSRF & CORS:** `CookieCsrfTokenRepository.withHttpOnlyFalse()` + `SpaCsrfTokenRequestHandler` (`XSRF-TOKEN` / `X-XSRF-TOKEN`) protecting cookie-backed and public auth endpoints while exempting `Authorization: Bearer` API calls.
- **Redis Rate Limiting:** Atomic Lua `INCR` + `PEXPIRE` per action/IP/identifier, returning `429 Too Many Requests` with `Retry-After`, failing closed (`503`) if Redis is unavailable.

---

## 2. Architecture & Sequence Diagrams

### Registration & Email Verification
```mermaid
sequenceDiagram
    participant C as React Client
    participant A as AuthController
    participant S as AuthService
    participant R as RedisRateLimiter
    participant DB as PostgreSQL
    participant E as EmailSender

    C->>A: POST /api/v1/auth/register (X-XSRF-TOKEN)
    A->>S: register(...)
    S->>R: checkLimit("register", ip:email)
    S->>DB: INSERT users (PENDING_VERIFICATION) + user_profiles
    S->>DB: INSERT verification_challenges (HMAC-SHA256 OTP)
    S->>E: send(EmailMessage)
    A-->>C: 201 Created (RegisterResponse)
    C->>A: POST /api/v1/auth/verify-email {email, otp}
    A->>S: verifyEmail(...)
    S->>DB: SELECT ... FOR UPDATE verification_challenges
    S->>DB: UPDATE consumed_at, users.account_status = ACTIVE
    A-->>C: 200 OK
```

### Login
```mermaid
sequenceDiagram
    participant C as React Client
    participant A as AuthController
    participant AM as AuthenticationManager
    participant DB as PostgreSQL
    participant J as JwtTokenService

    C->>A: POST /api/v1/auth/login {identifier, password}
    A->>AM: authenticate(identifier, password)
    AM->>DB: Load by email OR verified mobile_e164
    AM-->>A: Authenticated principal
    A->>DB: INSERT refresh_sessions (SHA-256 hash, familyId)
    A->>J: issueAccessToken(user) [RS256, 15m]
    A-->>C: 200 OK {accessToken} + Set-Cookie: gg_refresh_token (HttpOnly)
```

### Refresh Token Rotation & Replay Detection
```mermaid
sequenceDiagram
    participant C as React Client
    participant A as AuthController
    participant RS as RefreshSessionService
    participant DB as PostgreSQL

    C->>A: POST /api/v1/auth/refresh (Cookie: gg_refresh_token + X-XSRF-TOKEN)
    A->>RS: rotateSession(rawToken)
    RS->>DB: SELECT ... FOR UPDATE refresh_sessions WHERE token_hash = ?
    alt Token already revoked (Replay!)
        RS->>DB: UPDATE refresh_sessions SET revoked_at = NOW() WHERE token_family_id = ?
        RS-->>C: 401 Unauthorized (Family Revoked)
    else Active & Unexpired
        RS->>DB: Mark old ROTATED, INSERT replacement in same token_family_id
        RS-->>C: 200 OK {newAccessToken} + Set-Cookie: new gg_refresh_token
    end
```

### Password Reset
```mermaid
sequenceDiagram
    participant C as React Client
    participant A as AuthController
    participant DB as PostgreSQL
    participant E as EmailSender

    C->>A: POST /api/v1/auth/forgot-password {email}
    A->>DB: Invalidate old tokens, INSERT password_reset_tokens (SHA-256)
    A->>E: send(resetToken)
    A-->>C: 200 OK (Generic message)
    C->>A: POST /api/v1/auth/reset-password {token, newPassword}
    A->>DB: Lock token, update password_hash & password_changed_at, revoke all refresh_sessions
    A-->>C: 200 OK
```

---

## 3. Database ER Diagram & Data Dictionary

```mermaid
erDiagram
    users ||--|| user_profiles : "1:1"
    users ||--o{ verification_challenges : "1:N"
    users ||--o{ refresh_sessions : "1:N"
    users ||--o{ password_reset_tokens : "1:N"
    users ||--o{ auth_audit_events : "1:N"
    users ||--o{ staff_invitations : "invites"

    users {
        bigint id PK
        varchar email UK
        varchar mobile_e164 UK
        varchar password_hash
        varchar role
        varchar account_status
        boolean email_verified
        boolean mobile_verified
        timestamptz password_changed_at
        bigint version
    }
    user_profiles {
        bigint user_id PK,FK
        varchar full_name
        varchar reminder_channel
        int reminder_lead_minutes
    }
    verification_challenges {
        uuid id PK
        bigint user_id FK
        varchar purpose
        varchar otp_hmac_hash
        int attempt_count
        timestamptz expires_at
        timestamptz consumed_at
    }
    refresh_sessions {
        uuid id PK
        bigint user_id FK
        uuid token_family_id
        varchar token_hash UK
        timestamptz expires_at
        timestamptz revoked_at
        uuid replaced_by_session_id
    }
    password_reset_tokens {
        uuid id PK
        bigint user_id FK
        varchar token_hash UK
        timestamptz expires_at
        timestamptz consumed_at
    }
    staff_invitations {
        uuid id PK
        varchar email
        bigint invited_by_user_id FK
        varchar token_hash UK
        varchar status
        timestamptz expires_at
    }
    auth_audit_events {
        bigint id PK
        bigint user_id FK
        varchar event_type
        varchar outcome
        varchar correlation_id
    }
```

---

## 4. Security Architecture & Key Decisions

- **Spring Security Annotations:** `@EnableWebSecurity`, `@EnableMethodSecurity`, `@PreAuthorize("hasRole('ADMIN')")` on `UserService.updateAccountStatus`, `@AuthenticationPrincipal Jwt` on protected controllers.
- **BCrypt:** Strength 12 (`BCRYPT_STRENGTH`), minimum 12 characters, explicit `<= 72` UTF-8 byte validation before hashing/matching so multi-byte passwords are never silently truncated.
- **JWT Validation:** `JwtDecoder` validates RS256 signature, `exp`/`nbf`, `iss`, and `aud`; `JwtUserStatusConverter` additionally checks live `users.account_status == ACTIVE` and `pwd_at >= user.passwordChangedAt`.
- **CSRF vs CORS:** CORS restricts origins (`CORS_ALLOWED_ORIGINS`); CSRF (`XSRF-TOKEN` cookie + `X-XSRF-TOKEN` header) protects cookie-backed `/refresh`, `/logout`, `/login`, `/register` while exempting stateless `Authorization: Bearer` requests.
- **Transaction Boundaries:** `verifyOtp` uses `@Transactional(noRollbackFor = BusinessRuleException.class)` so failed attempt counts persist; `rotateSession` uses `noRollbackFor = InsufficientAuthenticationException.class` so replay family revocations persist.

---

## 5. Frontend Authentication Integration Contract

React (`gullygroom_frontend`) should integrate as follows:
1. Call `GET /api/v1/auth/csrf` on app boot (or before the first state-changing auth call); send the returned `token` using the returned `headerName` on `POST /api/v1/auth/*`, and include credentials so the CSRF cookie or session is retained.
2. `POST /api/v1/auth/register` -> navigate to `/verify-email` -> `POST /api/v1/auth/verify-email` (`POST /api/v1/auth/resend-email-otp` for resend).
3. `POST /api/v1/auth/login` with `credentials: "include"` -> store `accessToken` **in memory only** (React state/context, never `localStorage`), then fetch `GET /api/v1/users/me` with `Authorization: Bearer <accessToken>`.
4. On page reload, obtain fresh CSRF metadata before `POST /api/v1/auth/refresh` (`credentials: "include"` + the returned CSRF header name) to obtain a fresh in-memory `accessToken`, then `GET /api/v1/users/me`.
5. **Single-flight refresh coordination:** Share a single in-flight `refreshPromise` in `client.js` so concurrent `401` responses trigger only **one** `POST /api/v1/auth/refresh` call (avoiding false-positive replay detection), then retry each failed request once with the new `accessToken`.
6. Parse RFC 9457 `ProblemDetail` (`body.detail ?? body.message`, `body.code`, `body.fieldErrors`).

---

## 6. Actual Automated Test Results (Dec 12, 2026)

Executed `.\mvnw.cmd clean verify` with Docker Desktop (`postgres:17.12-alpine` and `redis:7.4.12-alpine` Testcontainers):
- **Total:** **23 tests run, 0 failures, 0 errors, 0 skipped** (`BUILD SUCCESS`, `01:03 min`).
  - `AuthIntegrationTest` (5 tests): registration, OTP verification, login, refresh rotation, replay detection, logout, CSRF, `ADMIN`/`STAFF` rejection, concurrent registration, mobile OTP & login, password reset + session revocation, suspension mid-session, staff invitation acceptance, role escalation rejection.
  - `JwtAndRateLimitIntegrationTest` (3 tests): expired/wrong-issuer/wrong-audience/forged-signature JWT rejection, Redis rate limiting (`429` + `Retry-After`), Redis unavailability (`503`), email provider outage (`503`), BCrypt 72-byte rejection.
  - `PostgresIntegrationTest` (5 tests), `RedisIntegrationTest` (1 test), `SwaggerProductionDisabledTest` (1 test), `GlobalExceptionHandlerTest` (6 tests), `ProductionEnvironmentValidatorTest` (2 tests).

---

## 7. Provider Configuration Guide & Known Limitations

- **Email/SMS Providers:** `LoggingEmailSender` and `LoggingSmsSender` are `@Profile("!prod")` non-sending adapters. In `prod`, `ProdFallbackNotificationConfig` throws `503 ServiceUnavailableException` if no real provider bean (`Brevo`, `Resend`, `ZeptoMail`, `SES`, `MSG91`, `Fast2SMS`, `Twilio`, `2Factor`) is wired.
- **India SMS (DLT):** Production SMS deployment in India requires TRAI DLT entity/template registration (`templateKey` + `SMS_SENDER_ID`).
- **Known Limitations:** Frontend `gullygroom_frontend` still operates in `mock` mode until its `client.js` HTTP adapter is updated to the Module 02 contract.

---

## 8. Interview Questions & Answers (30+)

1. **Why store opaque refresh tokens in `HttpOnly` cookies instead of `localStorage`?** `HttpOnly` cookies are inaccessible to JavaScript, mitigating XSS token theft, while short-lived access JWTs stay in memory.
2. **Why store SHA-256 hashes of refresh tokens in PostgreSQL?** If the database is leaked, attackers cannot replay raw refresh tokens.
3. **How does refresh token rotation + family tracking detect replay?** Each login starts a `token_family_id`. Rotating marks the old row `ROTATED` and inserts a child in the same family. Presenting a `ROTATED` token revokes the entire family.
4. **Why is single-flight refresh coordination needed on the frontend?** Two parallel `401` retries calling `/refresh` simultaneously would cause the second request to present an already-rotated token and trigger replay revocation.
5. **Why use `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) on refresh and OTP verification?** It serializes concurrent requests on the same row, preventing race conditions on attempt counts and single-use consumption.
6. **Why `noRollbackFor = BusinessRuleException.class` on `verifyOtp`?** Spring rolls back `@Transactional` on `RuntimeException` by default, which would undo `attempt_count++` on wrong OTPs.
7. **Why key OTP hashes with HMAC-SHA256 + `challengeId` + `purpose`?** 6-digit OTPs have low entropy (10^6); keyed HMAC prevents offline rainbow-table cracking, and binding `challengeId` + `purpose` prevents cross-purpose reuse.
8. **Why `BCrypt` 72-byte check?** BCrypt silently truncates inputs beyond 72 UTF-8 bytes; rejecting `> 72` bytes explicitly avoids false matches.
9. **Why `toEpochMilli()` for `pwd_at` in JWTs?** Sub-second password resets within the same second would otherwise pass `>=` epoch-second checks.
10. **How are suspended/deleted users blocked before JWT expiry?** `JwtUserStatusConverter` checks live `users.account_status` and `password_changed_at` on every authenticated request.
11. **Why disable CSRF only for `Authorization: Bearer` requests?** Browsers never attach `Bearer` headers automatically, whereas cookie-backed `/refresh` and `/logout` are vulnerable to CSRF without `X-XSRF-TOKEN`.
12. **Why `CookieCsrfTokenRepository.withHttpOnlyFalse()`?** The SPA needs to read `XSRF-TOKEN` from `document.cookie` to echo it in `X-XSRF-TOKEN`.
13. **Why not trust `X-Forwarded-For` blindly?** Clients can spoof `X-Forwarded-For` to bypass IP rate limits; `TrustedProxyIpResolver` only reads it when `remoteAddr` is a configured trusted proxy.
14. **Why use a Redis Lua script for rate limiting?** `INCR` + `PEXPIRE` in a single Lua script is atomic, preventing race conditions where a key increments without an expiry.
15. **What happens if Redis is down during login?** `RedisRateLimiter` fails closed with `503 Service Unavailable` so attackers cannot bypass brute-force protection.
16. **Why keep `email_verified` and `account_status` separate?** Verifying an email must transition `PENDING_VERIFICATION -> ACTIVE`, never `SUSPENDED -> ACTIVE`.
17. **Why `REQUIRES_NEW` vs `REQUIRED` in `AuthAuditService`?** `REQUIRED` shares the uncommitted `users` row during `register` (avoiding `fk_aae_user` violations), while failed logins throw outside uncommitted user inserts.
18. **Why return generic messages on `/forgot-password` and `/resend-email-otp`?** Prevents attackers from enumerating registered email addresses.
19. **Why allow `STAFF` only via `StaffInvitation`?** Prevents privilege escalation via public `/register`.
20. **Why require recent authentication for changing a verified mobile?** Protects account takeover if an unlocked session is left unattended.
21. **Why use `NimbusJwtEncoder`/`NimbusJwtDecoder` from Spring Security?** Maintained by the Spring team with built-in `JwtIssuerValidator`, `JwtTimestampValidator`, and algorithm pinning (`RS256`).
22. **Why validate `aud` in `JwtDecoder`?** Prevents tokens issued for another service from being accepted by GullyGroom.
23. **Why `ON DELETE RESTRICT` on `users` foreign keys?** Preserves auditability and prevents accidental cascade deletion of security/booking history.
24. **Why normalize emails to lowercase and phones to E.164?** Ensures consistent uniqueness constraints and prevents duplicate accounts via casing or formatting differences.
25. **Why `ApplicationRunner` for `AdminBootstrapRunner` instead of hardcoded seed SQL?** Avoids shipping default admin passwords in source control or Flyway migrations.
26. **Why `ProdFallbackNotificationConfig` in `prod`?** Guarantees simulated `LoggingEmailSender` never reports `accepted=true` in production.
27. **Why `Clock.systemUTC()` bean?** Makes time-dependent expiry, cooldown, and JWT tests deterministic and timezone-safe.
28. **Why `12` as default BCrypt strength?** Balances ~250ms brute-force resistance against login latency.
29. **Why `UUID` for `refresh_sessions.id` and `verification_challenges.id`?** Prevents sequential ID enumeration in session management APIs.
30. **Why separate `user_profiles` from `users`?** Keeps authentication credentials and security flags isolated from mutable display/notification preferences.
