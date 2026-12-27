# Phase 08C backend reliability: local evidence

Branch `feature/phase-08-security-reliability`; base `c374bb5d08ccb4378f01536ee3166cd6758c422a`. Local disposable PostgreSQL and mocked providers only. No hosted, live payment, notification, staging, or deployment work.

## Controls and scope

| Operation | Existing coordination and failure behavior | Local status |
|---|---|---|
| Quote, hold, group booking | Shop row lock, re-quote, staff/chair/customer overlap constraints, request UUID and fingerprint; group work in one transaction | VERIFIED for contention, duplicate hold, rollback, and quote invalidation |
| Visit actions and expiry | Visit row lock serializes state transitions; expiry uses an atomic `FOR UPDATE SKIP LOCKED` update | VERIFIED for owner/customer and cancel/reschedule races, expiry, late capture |
| Capture and webhooks | Visit row lock, unique payment attempt and journal event keys, webhook deduplication; failed journal write rolls back local capture | VERIFIED for targeted concurrent and duplicate cases |
| Refund dispatch | One due row selected `FOR UPDATE SKIP LOCKED`; a durable REVIEW claim commits before the provider POST; response and ledger complete in a second transaction | VERIFIED for competing workers, timeout, and synthetic interruption |
| Settlement transfer | ELIGIBLE to PROCESSING compare-and-set claim before provider action; reconciliation reads provider transfer; refund/dispute eligibility hold | VERIFIED for local reconciliation and deduplication; hosted provider behavior DEFERRED |
| Notifications | Atomic claim with UUID lease, three-attempt cap, recipient and preference checks; expired lease can retry | VERIFIED for competing workers and temporary failure; external email is at-least-once, not exactly-once |
| Offer and retention jobs | Row claims with `SKIP LOCKED`, state transition checks, bounded retries; retention uses a transaction and savepoint | VERIFIED for focused offer reservation; retention source reviewed, concurrent process behavior IMPLEMENTED BUT UNVERIFIED |
| Media and document cleanup | Atomic media claim/retry; document purge and upload reconciliation use leases and fencing | VERIFIED in focused local tests |
| Redis-dependent security | Existing fail-closed authentication/session/rate-limit controls from Phases 08A/08B | Prior local evidence reused; no code change or repeat run |

## Concurrency and partial failure results

Two customers competing for the same staff/time produce one persisted visit. The existing multi-contender test also exercises one capacity at 1, 5, 10, 25 and 50 contenders; it was not repeated. Duplicate submission by one customer returns the same hold. The group rollback test leaves no partial booking. New independent actor tests run owner approval against customer cancellation, and customer cancellation against rescheduling; row locking yields a final CANCELLED visit and one refund where captured. Booking expiry and a late provider capture yield an expired visit and one queued refund. The existing quote token and shop-lock path rechecks availability at hold time.

Concurrent payment verification, and a direct webhook-versus-customer-verification race, each persist one CAPTURED attempt and one capture journal. A direct expiry-versus-verification race leaves the booking EXPIRED, with one late refund and one capture journal. Duplicate capture and duplicate payment/refund webhook cases were exercised. Settlement reconciliation was tested with refund/dispute holds and deduplication. Separate competing refund workers issue one provider call for one due row. A synthetic timeout is classified REVIEW, with no second provider POST. The approved rule requires operator provider reconciliation before any retry of an uncertain refund.

The original refund worker held its transaction across the provider call. A process stop or database commit failure after provider acceptance could roll the local state back to QUEUED. A failing test reproduced this. Under the approved fix, the worker commits a REVIEW claim before sending the POST, then completes the response and ledger in a second transaction. Synthetic interruption leaves REVIEW and a second worker does not POST again. A crash before the POST also leaves REVIEW and requires operator reconciliation. The custom `X-Refund-Idempotency` header is sent but provider enforcement is unverified, so no automated retry is based on it. The extra REVIEW transition is recorded in the refund audit history.

The notification worker's one-row atomic claim prevents two concurrent workers sending the same eligible row. Temporary provider failure retries and eventually accepts in a focused test. A crashed worker can recover after the claim lease, and retry exhaustion sets FAILED. A provider acceptance followed by local completion failure may still produce a duplicate email on retry. This is at-least-once delivery; provider-level exactly-once is unverified. Recipient verification, active account, owner/staff assignment and reminder preference checks run before send. Permanent rejection, invalid recipient, and restart through an actual process stop are source-reviewed but not separately executed in Phase 08C.

Database intermediate failure rollback was verified through the existing payment journal failure test. A new test terminates the active PostgreSQL connection after a write inside a transaction; the write rolls back and a later pooled connection completes a new write. This tests a lost connection, not a full database or host outage. Redis outage was not repeated: security fail-closed Redis behavior has prior Phase 08A/08B local evidence. PostgreSQL row locks and durable claims cover multi-instance coordination where noted. Hosted load, provider behavior, and actual process restart remain deferred acceptance work.

| Failure or recovery case | Result | Boundary |
|---|---|---|
| Duplicate booking, payment, webhook, refund worker, notification worker | VERIFIED | Disposable PostgreSQL and provider mocks |
| Refund timeout or interrupted worker after durable claim | VERIFIED | REVIEW persists; operator reconciles before another POST |
| Notification provider failure and lease retry | VERIFIED | External delivery is at-least-once |
| PostgreSQL connection loss during write and later recovery | VERIFIED | One terminated backend connection, not a whole database restart |
| Redis outage during authenticated access | VERIFIED from Phase 08A/08B | Prior fail-closed evidence reused; no affected code changed |
| Redis outage inside booking transaction | NOT APPLICABLE | Booking holds use PostgreSQL; request authentication and quota checks are the Redis-dependent boundary |
| Full database host outage, real process restart, hosted provider outage | DEFERRED | Requires operational environment and acceptance evidence |

## Local verification ledger

All commands below ran from `gullygroom_backend`, with disposable PostgreSQL and `-DforkCount=0` for the documented local JVM limit. The initial red timeout regression failed as expected (1 test, 1 failure) before the fix. An initial notification worker run stopped during Mockito setup (1 error); the test stub was corrected and the single case passed on rerun. One early Maven attempt had a sandbox dependency access error before tests started and is not counted as a test execution.

| Command suffix after `mvn -q` | Result |
|---|---|
| `-Dtest=OperationsTest#concurrentCustomers+approvalCancellationRace+groupRollback+expiryRecoveryAndIsolation+concurrentPaymentVerificationPostsOneCaptureJournal+journalPersistenceFailureRollsBackPaymentCapture -DforkCount=0 test` | 6 PASS |
| `-Dtest=OperationsTest#uncertainRefundTimeoutRequiresReviewBeforeAnotherProviderPost -DforkCount=0 test` | 1 expected red failure before fix |
| `-Dtest=OperationsTest#uncertainRefundTimeoutRequiresReviewBeforeAnotherProviderPost+failingRefundDoesNotBlockLaterRefunds -DforkCount=0 test` | 2 PASS |
| `-Dtest=OperationsTest#competingRefundWorkersClaimQueuedPaymentOnce+competingNotificationWorkersClaimOneDelivery -DforkCount=0 test` | 1 PASS, 1 setup error; notification case corrected |
| `-Dtest=OperationsTest#competingNotificationWorkersClaimOneDelivery -DforkCount=0 test` | 1 PASS |
| `-Dtest=OperationsTest#ownerConfirmationAndCustomerCancellationSerialize+customerCancellationAndRescheduleSerialize+bookingHold+lateCapture+duplicateCaptureNeedsRefund+emailRetryIsIndependent+documentPurgeConcurrentClaims+concurrentReconciliationFencesStaleUploadWorker -DforkCount=0 test` | 8 PASS |
| `-Dtest=OperationsTest#failedPaymentAndRefundWebhooks+fullOnlineSettlementReconciliationHonorsRefundDisputeHoldsAndDeduplicates+campaignReservationsAreAtomicAndReleasedUsesCanRetry+mediaReplacementPreservesOldUntilVerifiedAndRetriesDeletion+documentPurgeLeaseRecovery -DforkCount=0 test` | 5 PASS |
| `-Dtest=OperationsTest#interruptedRefundRemainsReviewBeforeAnotherWorkerRuns -DforkCount=0 test` | 1 expected red failure before durable claim: QUEUED instead of REVIEW |
| `-Dtest=OperationsTest#interruptedRefundRemainsReviewBeforeAnotherWorkerRuns+uncertainRefundTimeoutRequiresReviewBeforeAnotherProviderPost+failingRefundDoesNotBlockLaterRefunds+competingRefundWorkersClaimQueuedPaymentOnce+capturedCancellationRefund -DforkCount=0 test` | First run: 4 PASS, 1 outdated audit-count assertion; final run: 5 PASS |
| `-Dtest=OperationsTest#lostDatabaseConnectionRollsBackWriteAndPoolRecovers -DforkCount=0 test` | 1 PASS |
| `-Dtest=OperationsTest#webhookAndCustomerVerificationPostOneCaptureJournal -DforkCount=0 test` | 1 PASS |
| `-Dtest=OperationsTest#expiryAndPaymentVerificationLeaveOneLateRefund -DforkCount=0 test` | 1 PASS |

**Exact counts:** 28 unique test methods passed; 35 successful test executions, including 7 repeated passes of methods counted in the unique total. There were two expected red failures before refund fixes, one notification Mockito setup error subsequently corrected, and one outdated audit-count assertion subsequently corrected. None remained in the final affected runs. The earlier five-case refund run and final five-case refund run are separate executions of the same command. The non-test Maven sandbox failure is excluded from test counts.

## Exit and hosted gates

**Phase 08C LOCAL COMPLETE.** `mvn -q -DskipTests package`, `git diff --check`, `git diff --cached --check`, whitespace inspection of the three new documents, and a targeted sensitive-file pattern scan passed. The future extraction boundary assessment is in [future-booking-service-extraction.md](future-booking-service-extraction.md). No microservice was created.

Production readiness remains blocked by Phase 07 hosted financial acceptance and synthetic administrator cleanup; hosted ingress, edge WAF/network DDoS, MFA acceptance, storage/provider behavior, normal forked CI, and multi-instance operational acceptance remain deferred.
