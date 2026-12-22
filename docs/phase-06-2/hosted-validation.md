# IMG-10 and IMG-16 follow-up

The owner provided the deployed gullygroom-proxy source in chat. Its fixed origins are https://gullygroom-frontend-ambthhjm.onslate.in and https://gullygroom-backend-50048924081.development.catalystappsail.in. It routes all actuator paths, has no fetch deadline and strips static cookies before evaluating response cacheability. No hosted mutation.

Direct Slate inspection on 2026-12-22 IST returned 200 for / and /assets/index-BHfFk4sh.js with public, max-age=31536000 for both. Content types text/html and application/javascript respectively. Both HEAD responses contained Set-Cookie and Vary accept-encoding. No cookie values recorded. The Worker already overrides HTML. Do not blindly add public shared caching.

Local review changes are the pure functions in edge-policy.mjs. Automatic execution review blocked writes of the full proxy implementation. No deployable entry point was created. Apply the following integration to the existing Worker only after review.

1. Call route(url.pathname, request.method) before selecting the existing fixed origin. Return 404 with no-store for deny. Keep the two constants, pathname/search assignment and API credential forwarding. Keep Host removal and static credential stripping. Never route direct CDN requests through this Worker.
2. Keep redirect manual and API fetch no-store. Supply signal from upstreamDeadline() to the one fetch. Return no-store 504 on deadline and no-store 502 on other upstream failure. No request replay. Validate runtime support and streamed-body timeout handling on a nonproduction fixture.
3. Replace response header construction and the old cache branch with responsePolicy(url, target, response, isApi) while preserving the original Server-Timing append, X-GG-Upstream-Ms and X-GG-Edge writes. It rewrites same-upstream redirects to the site origin and rejects other origins. Inventory external redirect dependencies before activation.
4. Only an eligible successful hashed asset with measured long public lifetime may get immutable. Cookie-bearing assets get browser-private caching. HTML revalidates. API, errors and private responses use no-store. Test the composed Worker in an isolated runtime before promotion. Four policy tests via node --test docs/phase-06-2/edge-policy.test.mjs passed. No assertion of deployed behavior.

No new AppSail instance logs or immutable hosted identity were supplied. Existing 503 windows below remain unexplained. Obtain deployment digest, instance lifecycle, supervisor and upstream records at the recorded UTC times before attribution. No hosted allocation change or repeated health probes.

## Earlier hosted record

# Hosted inspection, 21 December 2026

The Phase 06.2 candidate is undeployed. Existing Development project gullygroom 75931000000070001, AppSail gullygroom-backend, Slate gullygroom-frontend. Last visible successful AppSail deployment 75931000000115007 at 2026-12-21T07:51:10.197Z. Metadata did not attest a source commit, registry digest or image tag. Slate build URL/revision and Cloudflare routing/custom domain unverified.

Read-only configuration showed memory 2048 MB, port 9000, MEDIA_INGESTION_ENABLED=true. Preserve Neon and owner-confirmed Upstash Mumbai. Endpoint-matched SELECT of installed_rank,version,script,checksum,success from public.flyway_schema_history returned 27 successful entries in order matching the V1–27 manifest. No pending migrations. The previous V18 preflight is obsolete.

Existing URL https://gullygroom-backend-50048924081.development.catalystappsail.in. Initial direct /actuator/health/readiness HTTP 503 in 876.412 ms and /actuator/health/liveness HTTP 503 in 148.051 ms. Follow-up at approximately 15:17:14 UTC both HTTP 200 UP. Readiness 813.323 ms correlation 8d08328b-e05e-4b28-b5b4-4d650e98f5f3, liveness 137.692 ms correlation 3d9e7a57-8e69-435a-8165-391215640c19. First failure headers unavailable. Check AppSail instance start/stop, Nginx upstream errors, worker events and dependency spans around both windows. No evidence tying these 503s specifically to memory, cold starts or Cloudflare. No new release smoke or monitoring window.

## R5 follow-up, 21 December 2026 UTC

Development metadata refreshed read-only. Deployment 75931000000115007 is still the last successful record, 07:51:10.197 UTC, 2048 MB, port 9000. No digest, CPU quota, live process, boot trace, exit or restart history returned. No new release deployed. Idle relative to this observer only, other traffic and platform suspension unknown. Eight direct GETs in two short groups, no keep-alive loop.

|UTC|GET|HTTP|ms|Submitted correlation ID|
|---|---|---:|---:|---|
|15:27:10|readiness|503|740|5ffbc144-6ee2-4456-a0a3-8cb59d588488|
|15:27:12|liveness|503|117|b29a1688-2405-4cfc-9096-e22e9aa3f4eb|
|15:27:13|shops|503|94|c29aa4ab-51e4-45a8-9f91-7c50f6df4163|
|15:27:14|readiness|503|112|386656c8-ca77-478b-bae6-09a378358364|
|15:27:50|readiness|200|699|e9766c8d-0fd3-44ab-ac19-1a4c042c05d2|
|15:27:51|liveness|200|115|0f3ad55c-0a77-4747-8499-a5d5e8885caa|
|15:27:53|shops|200|2226|a269e0d4-b221-4562-9371-12387988b1e5|
|15:27:56|readiness|200|576|e5f92ebd-b5f4-4198-8927-e47c7797ca71|

All four failures returned UNAVAILABLE and Retry-After 5 without echoing the submitted ID. All warm responses echoed it. Warm actuator status was UP. This matches nginx-zoho.conf's internal handler mapping 502/504 to 503. Durations preclude exhausting the configured 25s read timeout. This differs from isolated DB and Redis interruptions where liveness remained 200. It does not prove the upstream returned connection refused, the deployed proxy is identical, or an instance was starting.

### Provider support request, not sent

For the above deployment please correlate 15:26:30–15:28:15 UTC with gateway and instance IDs, proxy upstream status and connect timings, idle eviction, restart and exit events, effective CPU and memory limits, bind timing, JVM and Flyway logs, Hikari and Redis events. Check direct /actuator/health/readiness, /actuator/health/liveness and /api/v1/shops. Confirm which layer emitted the unavailable response and whether any scheduled instance was replaced. Redact credentials, cookies and customer content. Keep memory unchanged. No artificial traffic or redeployment proposed.
