# GullyGroom Module 03.2: Optional 2Factor SMS Verification

## Official provider verification

The official 2Factor documentation exposes a custom OTP SMS POST route:

`https://2factor.in/API/V1/{api_key}/SMS/{10-digit-mobile}/{6-digit-otp}`

Official sources:

- [2Factor SMS OTP API documentation](https://2factor.in/API/DOCS/SMS_OTP.html)
- [2Factor API documentation](https://2factor.in/api-docs)

This route accepts an application-generated OTP. GullyGroom therefore keeps OTP generation and verification in PostgreSQL with keyed HMAC-SHA256, purpose binding, five-minute expiry, 60-second resend cooldown, and five attempts. 2Factor is only the SMS transport.

No provider-generated OTP API or independent provider verification flow is used. The API key is not written into logs or public URLs. It appears only in the server-side provider URL construction.

## Implementation

- `SmsSender` remains the provider-independent notification SPI.
- `TwoFactorSmsSender` is selected by `SMS_PROVIDER=2factor` and `SPRING_PROFILES_ACTIVE=prod`.
- SMS delivery fails closed when `SMS_ENABLED=false`, credentials are missing, Redis is unavailable, or 2Factor returns an invalid credential/balance/rate-limit/timeout response.
- `SmsLimitService` atomically reserves global daily and monthly sends in Redis.
- `RedisRateLimiter` applies independent IP, account, and normalized mobile buckets for send and verify operations.
- Email registration and login remain independent of SMS.
- Verified mobile and password login remains supported.
- Unverified mobile numbers cannot be used as authentication identifiers.
- Verified mobile changes require the current password.
- The frontend provides +91 entry, send, OTP, resend, verification status, and unavailable/disabled messaging.

## Environment

```dotenv
SMS_PROVIDER=2factor
SMS_API_KEY=
SMS_SENDER_ID=
SMS_TEMPLATE_ID=
SMS_DLT_ENTITY_ID=
SMS_ENABLED=false
SMS_DAILY_LIMIT=100
SMS_MONTHLY_LIMIT=1000
```

`SMS_SENDER_ID`, `SMS_TEMPLATE_ID`, and `SMS_DLT_ENTITY_ID` are compliance onboarding identifiers. The official custom-OTP route documented by 2Factor does not require them as query parameters; do not add them as invented API parameters.

## DLT compliance

Before live production delivery:

1. Register the GullyGroom principal entity with the applicable telecom operator/DLT platform.
2. Register the sender header.
3. Register and approve the mobile-verification content template.
3. Confirm template/entity IDs and sender availability with 2Factor support.
4. Configure the approved IP allowlist only after confirming AppSail outbound IP behavior.
5. Enable `SMS_ENABLED=true` only after credential and balance verification.
6. Obtain explicit owner approval before purchasing credits or sending live SMS.

Sandboxes and test access do not authorize unrestricted production traffic.

## Redis limits

Global key examples:

- `gg:sms:daily:20261213`
- `gg:sms:monthly:2026-12`

The Lua reservation increments both counters atomically and rolls back reservation on either configured limit. TTLs prevent stale counters. Redis failures fail closed for SMS sends.

Independent request buckets use account, normalized mobile E.164, and trusted-resolved client IP. Rejected provider responses, provider timeouts, and balance failures are returned as safe `503`-class application errors.

## Testing

Mocked tests cover:

- successful custom-OTP delivery;
- invalid credentials;
- insufficient balance;
- provider timeout;
- incorrect mobile and OTP syntax;
- disabled SMS provider;
- atomic daily/monthly reservation allow and deny cases;
- fail-closed Redis behavior;
- verified mobile login and verified mobile change password reauthentication.

Final local verification:

- Maven: 39 tests, 0 failures, 0 errors, 0 skipped.
- Frontend: 42 tests, 0 failures.
- Frontend lint: 0 errors.
- Frontend build: successful.

Live SMS delivery is not claimed or tested. It requires owner approval and credentials.

## Interview revision

1. Why keep OTP generation in GullyGroom? It preserves one HMAC-based verification system.
2. Why use 2Factor only as transport? It keeps email/SMS/provider abstraction and avoids provider-owned verification state.
3. Why store OTP HMAC hashes, not OTPs? Database disclosure must not reveal usable codes.
4. Why purpose-bind challenges? It prevents email OTP reuse for mobile verification.
5. Why expire in five minutes? It limits code exposure lifetime.
6. Why resend cooldown? It reduces abuse and provider cost.
7. Why maximum five attempts? It limits brute-force probability.
8. Why atomic Redis spending counters? Daily/monthly concurrent requests must share a single count.
9. Why Lua rather than INCR plus application checks? It makes check-and-reserve atomic.
10. Why fail closed? SMS abuse and provider cost are security-sensitive.
11. Why separate IP/account/mobile limits? Each dimension has different abuse patterns.
12. Why normalize mobile numbers? Different textual forms must map to one unique E.164 identity.
13. Why password reauthentication for mobile changes? A refreshed JWT proves current identity, not recent password knowledge.
14. Why DLT template registration? Indian commercial SMS traffic is governed by registered entity, sender, and content rules.
15. Why no paid fallback? Automatic fallback could multiply charges and bypass cost limits.
