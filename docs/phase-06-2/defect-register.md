## Follow-up release holds

Keep provider cleanup and private-document approval open per media-acceptance.md. Preserve HTTP 503 evidence per hosted-validation.md. Performance outlier did not recur but one request failed without attribution. Browser and regression holds include a post-completion login timeout, incomplete Docker run and frontend timeouts. See test-results.md. BrowserFixture hardcoded PG17 even with rc.pg18. Commit 269aa4e corrects that test configuration. PG18 restoration remains unverified.

# Defect register

- D01 P2 directory test. In OperationsTest.directoryCoverAndPagination the filtered minimum of four routes both calls to RatedDiscovery through ShopPublicService. Reproduce by tracing the condition. Set the ordinary case to zero and retain four for ranked. Require matching results and no duplicates.
- D02 P1 authenticated image compatibility. CloudinaryMedia.url uses f_auto on every public transformation. Earlier Chrome-style 401 and successful explicit formats are supplied observations. Reproduce with an approved synthetic staging object. Provider cause unconfirmed. Require explicit signed variants without exposing avatars.
- D03 P2 image resilience. Fire an error on OptimizedImage and observe immediate placeholder even when an alternate exists. Require bounded alternate selection and terminal callback once, reset on source change.
- D04 acceptance gap, severity pending scope. ShopDocumentRepository has no identified delivery consumer. No evidence of an exposed private endpoint. Verify approved document contract before adding storage or permissions.
- G01 release blocker. Preflight found ingestion enabled on Development while provider acceptance failed. Require approved flag correction, no hosted mutation in this batch.
## Disposition

- D01 fixed f18365a, OperationsTest.directoryCoverAndPagination passed in the 90-case suite. No automated SELECT count ceiling.
- D02 local signing fixed b9b559f, CloudinaryMediaTest passed. Live verification and synthetic cleanup remain P1 gates. Optional harness keeps failed stage when cleanup fails (48a712a).
- D03 fixed ec0cf47 in OptimizedImage, media.test.jsx and media-browser.mjs. Vitest and both Chrome viewports passed.
- D04 negative isolation covered 4ae68e2, verificationMetadataIsNotMedia passed. Positive document workflow unverified.
- G01 still open. Read-only Development configuration confirmed ingestion enabled. No configuration edits.
- G02 P1 availability. Existing Development actuator readiness and liveness each returned 503 on first GET, then 200 on follow-up. Inspect instance and upstream logs before attributing cause or changing supervisor settings. See hosted-validation.md. No runtime fix claimed.
