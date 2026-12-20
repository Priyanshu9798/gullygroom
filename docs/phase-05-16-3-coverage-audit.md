# Phase 05.16.3 — Coverage audit and stabilization plan

**Recommendation — hold Phase 05 closure.** The regression baseline is green. Three high-priority gaps remain in policy enforcement, local handling of walk-in data and sensitive test logging. No P0 was established. Do not enable media or change payment mode on this evidence.

[Screen and media coverage matrix](phase-05-16-3-screen-matrix.md) · [Missing UI integrations and proposed order](phase-05-16-3-frontend-gaps.md)

## Scope and evidence

Local feature/phase-05-booking and fetched origin/feature/phase-05-booking both resolved to 6179b8e6e65d0f84b53e164b72690791be88aebc. The tracked checkout was clean. Audit used a separate no-hardlinks Git clone. Original diagnostic and Catalyst files were left in place. Only audit documentation is proposed. No runtime, test source, configuration or migration changes, hosted data, live providers, push, deployment or merge.

Inventory covered 73 tracked frontend src files, 153 main Java files, 125 Spring method mapping annotations and V1–V17. Counts describe the scan, not executed endpoints. Route decisions use App.jsx in HTTP mode. For instance, mock wizard and Appointment fallbacks are not the connected booking screens. Controller, DTO, service, persistence and client paths were traced for the feature families below. This was a targeted coverage review, not a line-by-line proof or live penetration test.

Paths below use F = gullygroom_frontend/src, W = F/features/workspace, O = gullygroom_backend/src/main/java/com/gullygroom/operations, J = its parent, M = gullygroom_backend/src/main/resources/db/migration. OT means backend src/test/java/com/gullygroom/operations/OperationsTest.java. Line numbers refer to the audited commit.

| Evidence | Execution and result |
|---|---|
| B1 | Java 21 Maven wrapper offline verify, 112 passed, 0 failed, 0 errors, 0 skipped, 4 min 40 s. No rejectedExecution or listener submission failures. Disposable Testcontainers PostgreSQL and Redis. |
| B2 | Browser-enabled BookingBrowserTest and OnboardingBrowserTest with headless Edge, UTC browser and Asia/Kolkata JVM. Fresh registration, OTP, approval, incomplete setup, seven-step owner setup, copied shifts, second barber, customer checkout, simulated capture, three inboxes, protected edits. Mobile owner gallery and cover, reorder, desktop staff profile and portfolio, private avatar using mocked storage. Concurrent finishes returned 503 and 200, slot search 131 ms. One observation, not a load benchmark. |
| B3 | Isolated production image sha256:f9ece9189c5fe182ad8abb4bdb6dfe19360f9cdd76d0193b4947b25250aa649d. Runtime inputs matched 2885c29 by Git diff against HEAD. Existing image, no rebuild. Login, owner readiness, customer cross-role denial, two offers, one unavailable service, confirmed appointment, next 09:45 IST slot and quote passed without Cloudinary. |
| F1 | Clean npm ci, same-origin Vite production build and ESLint passed. Vitest passed 93/93 across 9 files. Combined 205/205. No live provider acceptance test is counted. |
| U1 | Additional 390×850 Edge browser using built dist, UTC and browser-intercepted synthetic API data only. The real UI issued AUTO, FASTEST, ANY and SPECIFIC slot requests. Width 390 on the tested selection page. Empty-slot state rendered. Home showed the unavailable message. Disabled avatar UI rendered. |
| U2 | Same browser fixture with synthetic owner, a single chair/service and a forced 409 walk response. Inspected storage using boolean checks, switched fixture identity to customer in the same origin, then back to owner. Observed retained name and phone, UTC queue time, no automatic replay on an already-online reload, and page error after malformed queue JSON. No actual customer data. |
| U3 | Same fixture with a walk-in 24 hours ahead and a cancelled, paid visit with refund PROCESSED. Inspected calendar, walk-ins, settings, holidays, admin users, admin operations and customer support. Both owner lists offered premature check-in, a walk-in proposal and conflicting refund copy. Sampled owner pages were 390 px wide. These fixtures establish rendering, not server acceptance. |

B1 includes 58 operations, 6 authentication, 3 JWT/rate limit, 8 PostgreSQL, 4 decoder, 1 Cloudinary signing, 2 browser and 30 remaining tests. Backend produced 17 suite reports. The three Flyway upgrade cases in PostgresIntegrationTest validate empty, V15 and refund V16 through V17, a second no-op migration and both schema structures. V1–3 foundation, auth and salons, V4–5 staff/workplace, V6–9 appointment lifecycle, payments and groups, V10–15 notifications, protection, schedule indexes, reception, inbox and refresh, V16 refund retry and V17 managed media remain unchanged. No persistent database was inspected.

## Prioritized findings

Severity denotes impact. Evidence explicitly separates observed UI, server tests and static contract findings. Reproduce only with disposable data.

### P1 High

**D01 — Two independent booking policies. Static contract mismatch.** In owner settings change minimum notice, booking window and cleaning buffer. Compare with the same salon's appointment-book rules and request a date between the two limits. W/owner.jsx:211–224,472–505 and F/lib/api/client.js:404–414,893–898 write /owner/shops/{id}/policies. J/shop/ShopOwnerService.java:316–338 saves shop_policies. O/Visits.java:415,433–442 changes shops instead. O/Allocation.java:98–105,131–139,212 uses shops.notice_minutes, shops.advance_days and service buffers. V3:129–146 and V7:1–3 even default to 30 vs 20 minutes and 30 vs 14 days. The settings write cannot reliably alter the advertised allocation rules. Similarly the persisted walk-in, group, payment and cancellation flags have no corresponding reads in the inspected operations package. No live policy mutation was performed. Choose one server authority, define precedence for service buffers and existing data, align both editors and verify quote/hold behavior against changed and conflicting values. Do not backfill or rewrite historical rows without review.

**D02 — Walk-in PII persists across identities. U2.** Save a synthetic walk-in with a phone number while offline or force a failed POST, then change users in the same browser origin. F/WalkIn.jsx:5–24,49–70 stores name, phone, service, time and payment method before any acknowledgement. The scope key from O/Visits.java:396 segregates normal UI lists but does not restrict same-origin storage reads. F/lib/api/client.js:782–790 does not purge queue records. The fixture confirmed the second identity could encounter the first user's data in browser storage, not that its normal UI displayed it. Avoid persisting identifying data by default. Agree an offline retention, account change and recovery policy. Isolate data, minimize fields, expire retained records and test shared devices without silently discarding unsynced work.

**D03 — Synthetic secrets visible in test console output. B1.** Run the isolated suite and count DEBUG DTO renderings without printing values. In the local verify log, RegisterRequest password occurred 8 times, LoginRequest password 11, VerifyEmailRequest OTP 3 and TokenResponse access-token material 6. First matching lines were 1945, 1982, 2060 and 1989 respectively. These may be truncated. J/auth/AuthDtos.java:19–79 defines ordinary records with sensitive fields. Spring message-converter DEBUG output included their representations. application-test.yml:35–39 declares WARN at root, so investigate effective logger overrides. application-prod.yml:62–70 also defaults to WARN at root. No production leak was established. Redact DTO string representations including reset and invitation fields, prevent body logging on sensitive endpoints, restrict test artifacts and add a canary assertion over captured logs. Do not upload raw logs.

### P2 Medium

**D04 — Offline walk-ins can become impossible to synchronize. U2 plus code.** Record a 09:00 IST walk-in offline and reconnect after 09:00. F/WalkIn.jsx:15–44,49–70 retries the unchanged payload and stops a batch at the first rejection. O/Visits.java:245–282 applies the normal walk quote before recording offline provenance. O/Allocation.java:77–84,100–109,203–208 excludes past and off-grid starts. An online reload did not replay the queued fixture. OT.offlineWalk tests duplicate submission with a valid start, not elapsed offline time. Preserve server conflict checks. Define explicit reconciliation instead of backdating automatically, allow review and correction, continue independent entries and handle startup while already online.

**D05 — Corrupt queue crashes the owner appointment screen. U2.** In an isolated browser fixture set the active visitQueue key to malformed JSON then reload the walk-ins page. F/WalkIn.jsx:7,12,22 parses and writes without guarding parse, shape, quota or storage errors. The application error boundary replaced the page. Guard reads and writes, validate each row, quarantine unreadable entries and retain access to the calendar. Quota exhaustion was not separately exercised.

**D06 — False booking and photo capability messages. U1 and B2.** Load home in HTTP mode and compare it with the functioning booking route. F/features/public/home.jsx:168–170 always states online booking is unavailable. W/owner.jsx:449–451,504–506,524–544 denies photo or automatic confirmation support despite its own media panel at 769–772 and F/Visits.jsx:610–624. Distinguish provider disabled, salon not ready and manual acceptance. Link to existing controls, without enabling ingestion.

**D07 — Salon holidays have no connected editor. Static.** Follow Holidays & leave. W/owner.jsx:691–695 returns Operations before the local form at 1482. F/features/operations/panels.jsx:224,247 opens staff leave. J/shop/OwnerShopController.java:101–140 exposes salon date overrides. A staff absence is not a salon closure. Wire the existing holiday contract with role checks, revision handling, exceptions and protected-appointment tests. OT.weeklyOffAndHoliday alone does not verify the UI.

**D08 — Invalid lifecycle actions offered. U3 and server guards.** Open a visit one day ahead. F/Visits.jsx:747–751 permits check-in immediately, while O/VisitActions.java:183–190 requires the final 30 minutes. For a walk-in, F/Visits.jsx:767–798 offers a proposal and O/VisitActions.java:153–168 can save it, but acceptance requires ONLINE at 110–112. Walk-ins have no linked customer to accept. Derive actions from the same state/source/time rules on both sides and retain authorization at the server. Verify boundaries, guest rows and grace periods.

**D09 — Refund state contradicts payment copy. U3.** Open a paid cancelled visit with refund PROCESSED. F/Visits.jsx:708–712 always reports review required on cancelled/expired captured visits, then line 765 reports the actual status. O/Visits.java:378–379 supplies both fields. Render one status based on the latest refund, with review reserved for unresolved cases. Exercise queued, pending, processed, failed and review states.

**D10 — History search silently excludes older appointments. Static.** Seed more than 300 appointments and search for a reference outside the first page. O/Visits.java:363–385 limits to 300 without a list cursor. F/Visits.jsx:171–185,630–668 filters that subset and reports no appointments. A direct detail lookup is separate. Provide scoped server filtering and pagination, or clearly label the limited range and distinguish no matches. The large dataset was not executed.

**D11 — No connected admin account-management workflow. U3.** Open /admin/users or /admin/operations as an admin. W/admin.jsx:507–510,577–588 and F/lib/api/client.js:548–555,629–632 leave directory and booking capabilities unavailable. J/user/UserController.java:118 exposes status changes, not a searchable directory. Confirm scope and required authorization. Hide unsupported affordances or provide the approved minimum lookup and action path with tests. Do not simulate successful writes.

**D12 — Mobile gallery controls and media persistence incompletely verified. Coverage gap.** In the disabled configuration an editor shows its unavailable state, not an upload path. B2 uses mock storage. F/features/media/MediaEditor.jsx:57–125,167–217 supports queued files, ordering, retry and deletion, but many-item uploads send no replacement ID and capacity checks require free space. Fill a gallery and try to replace one item in place. O/MediaLibrary.java:94–167 supports replacement. Expose explicit replacement for an existing gallery item while preserving order and the original on failure. Add browser tests for replacement, deletion, denied access and reload across each kind. Real delivery and replacement propagation remain gated.

### P3 Low

**D13 — Queue displays UTC without a local label. U2.** Enter 09:00 IST. F/WalkIn.jsx:61–63,99–104 renders the stored ISO string including 03:30Z. Format once in salon time as F/Visits.jsx:9–14 does. Do not change the persisted instant.

**D14 — Missing session self-service. Static.** Open the HTTP profile. J/user/UserController.java:92–116 lists/revokes individual sessions and F/lib/api/client.js:683 exports logoutAll. No connected UI caller for these actions was found under F. Decide whether to expose session management in the existing profile. Keep refresh rotation and CSRF controls intact.

## Security disposition

OT anonymousManagementDenied, scopedOverrides, reassignmentDoesNotGrantPreviousStaffAccess, mediaGalleryIsScopedAndOrdered and mediaStaffServiceAndPrivateAvatar provide sampled authorization evidence. O/SalonAccess.java:28–64 checks owner, membership and customer bindings. J/security/SecurityConfig.java:61–125 and the auth suites cover cookie CSRF, role escalation, refresh rotation/replay and rate limits. HTTP access tokens are in module state, while F/lib/api/client.js:695–707,1020–1023 separates mock persistence. F/lib/utils.js:28–66 also keeps device-local salon favorites. No embedded live payment key, private key header or credential-bearing PostgreSQL URI was found by the limited tracked runtime pattern scan. This does not exclude all sensitive data or replace D02/D03.

O/VisitPayments.java:91–155 and OT signedPayment, webhookWithoutSession, duplicateCaptureNeedsRefund and lateCapture exercise signature handling and duplicate outcomes. O/RazorpayGateway.java:41,64–75 uses test keys and a deterministic per-payment refund key. OT failingRefundDoesNotBlockLaterRefunds checks retry progress. No claim of end-to-end gateway idempotency. OT concurrentCustomers, resourceExclusions, expiryRecoveryAndIsolation, holdDoesNotWaitForAnotherSalonsExpiredRow and delayedPreviousDayVisitBlocksSlotsUntilCleanupEnds cover concurrent reservations, relevant expiry and midnight cleanup. These are targeted cases, not a load test.

## Reproduction

From a clean clone of the audited SHA, use Docker Desktop with local disposable Postgres/Redis images, Java 21, Node/npm, Edge and an isolated playwright-core install. Do not load hosted service credentials. Capture test output privately. The existing integrated image must resolve to the B3 ID.

~~~powershell
$root=(Get-Location).Path
Set-Location "$root/gullygroom_frontend"
$env:VITE_DATA_MODE='http'
$env:VITE_API_BASE_URL='/api/v1'
$env:VITE_BASE_PATH='/'
npm.cmd ci --prefer-offline --no-audit --no-fund
npm.cmd run build
npm.cmd run lint
npm.cmd run test -- --maxWorkers=2
Set-Location "$root/gullygroom_backend"
$env:NODE_PATH="$env:TEMP/gg-phase04-tools/node_modules"
$env:GG_BROWSER='true'
$env:GG_BROWSER_ZONE='UTC'
$env:JAVA_TOOL_OPTIONS='-Duser.timezone=Asia/Kolkata'
$env:MEDIA_INGESTION_ENABLED='false'
$env:GG_ACCEPT_IMAGE='sha256:f9ece9189c5fe182ad8abb4bdb6dfe19360f9cdd76d0193b4947b25250aa649d'
.\mvnw.cmd -o -ntp verify
~~~

U1–U3 are supplemental manual automation outside the repository. Use only local fixtures. Intercept /status, /auth/csrf, /auth/refresh and /users/me with a synthetic active user. Serve a salon with one offer and /visits/slots returning an empty array. For owner tests supply rows, shops, queueScope, a walk-menu item and the 409 response described above. Block all non-loopback requests. Never infer real API authorization or external delivery from intercepted responses.
