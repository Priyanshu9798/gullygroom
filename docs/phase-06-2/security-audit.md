# Security and dependency boundaries

Spring Security config permits anonymous salon GETs, public health and defined authentication routes. Other requests require authentication. JwtUserStatusConverter checks password change and role against server state. RedisRateLimiter uses atomic Lua and fails closed on unavailable or invalid state. No CSRF exemptions added. The HTTP client keeps the CSRF token in memory and checks the cookie. The demo store localStorage path is separate from HTTP hydration. Preserve the [offline contract](../phase-05-offline-privacy-contract.md).

Public media is selected by entity and state. Avatar and moderation evidence handlers use private no-store responses. Published review images are gated by the review lookup and served no-store. MediaLibrary refuses foreign asset IDs and omits AVATAR and REVIEW from ordinary variants. No new public route or upload grant was exposed. Production logging, all role transitions, CDN cache behavior and all secret histories have not been independently certified. See [previous security review](../phase-06-security-review.md).

Release gate G01 remains open. Do not enable live ingestion. Private document metadata has a repository but no identified controller for downloading documents. Negative API and media isolation checks cannot prove a positive owner or administrator download workflow.
