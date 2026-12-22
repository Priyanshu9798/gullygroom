## Follow-up scans through 550c0e6

Gitleaks found no additional findings in Git patches from 555fe97 through 550c0e6. Redacted output for the first failed local HTTP test log (%TEMP%/gg06/imghttp, untracked) flagged generic-api-key on the MockMvc Set-Cookie XSRF-TOKEN header. This is a disposable CSRF value from the isolated test response. No credential was reproduced or committed. No findings in imghttp2, imgdocui or imgdocui2. Do not publish raw test logs.

# IMG-14 local credential check

Gitleaks 8.30.1 Windows x64 release verified against the release asset SHA256. Used --redact=100 and --log-opts=--all across 152 reachable commits at 68c9c98 including tracked deployment documents, scripts and SQL. One match only.

|Path|Commit|Category|Verification|
|---|---|---|---|
|gullygroom_backend/src/test/java/com/gullygroom/config/ProductionEnvironmentValidatorTest.java|431cb3d7b983b62765d547ec75bf5910a0f03be0|private-key|Test placeholder. Body length 11, no usable key identified.|

Separate scans of frontend dist, Surefire reports, current img* test/build logs, Docker Config.Env and untruncated history of local 5917088c1245 and zoho-v10 returned zero findings. No raw report containing source text retained. This covers local reachable history and the selected artifacts. Unreachable objects, remote-only commits, external accounts and uninspected Docker layers are outside this evidence. No production credential confirmed. If confirmed later, restrict access, notify the owner privately, obtain approval for revocation and rotation, rebuild affected artifacts, then coordinate history remediation and clone replacement separately.

## Previous evidence

# Security and dependency boundaries

Spring Security config permits anonymous salon GETs, public health and defined authentication routes. Other requests require authentication. JwtUserStatusConverter checks password change and role against server state. RedisRateLimiter uses atomic Lua and fails closed on unavailable or invalid state. No CSRF exemptions added. The HTTP client keeps the CSRF token in memory and checks the cookie. The demo store localStorage path is separate from HTTP hydration. Preserve the [offline contract](../phase-05-offline-privacy-contract.md).

Public media is selected by entity and state. Avatar and moderation evidence handlers use private no-store responses. Published review images are gated by the review lookup and served no-store. MediaLibrary refuses foreign asset IDs and omits AVATAR and REVIEW from ordinary variants. No new public route or upload grant was exposed. Production logging, all role transitions, CDN cache behavior and all secret histories have not been independently certified. See [previous security review](../phase-06-security-review.md).

Release gate G01 remains open. Do not enable live ingestion. Private document metadata has a repository but no identified controller for downloading documents. Negative API and media isolation checks cannot prove a positive owner or administrator download workflow.
