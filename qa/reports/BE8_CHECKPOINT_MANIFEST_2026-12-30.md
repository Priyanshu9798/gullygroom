# Proposed BE.8 regression checkpoint manifest

Branch: `verification/be8-local-acceptance`
Base: `4d2a5a5004266f3a5a585ef4a83161f60a237f0e`
Suggested message: `fix: establish green BE.8 local regression baseline`

Stage exactly these 36 paths after approval:

```text
docs/gullygroom-master-outstanding-work.md
gullygroom_admin/.prettierrc
gullygroom_admin/src/features/auth/AdminMfaGate.jsx
gullygroom_admin/src/features/auth/RequireRole.jsx
gullygroom_admin/src/features/workspace/SecuritySettings.jsx
gullygroom_admin/src/test/SecuritySettings.test.jsx
gullygroom_admin/src/test/http-workspace.test.jsx
gullygroom_backend/src/main/java/com/gullygroom/operations/BookingEmailTemplates.java
gullygroom_backend/src/main/java/com/gullygroom/operations/BookingInbox.java
gullygroom_backend/src/main/java/com/gullygroom/operations/OperationalMetrics.java
gullygroom_backend/src/main/java/com/gullygroom/operations/PhotoIngestion.java
gullygroom_backend/src/main/java/com/gullygroom/operations/SettlementDigestWorker.java
gullygroom_backend/src/main/java/com/gullygroom/operations/VisitPayments.java
gullygroom_backend/src/main/resources/db/migration/V59__fix_promotional_publication_trigger.sql
gullygroom_backend/src/test/java/com/gullygroom/PostgresIntegrationTest.java
gullygroom_backend/src/test/java/com/gullygroom/common/exception/GlobalExceptionHandlerTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/BookingNotificationPolicyTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationalMetricsTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/Phase09aPerformanceTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/PhotoIngestionTest.java
gullygroom_frontend/.prettierrc
gullygroom_frontend/src/Notifications.jsx
gullygroom_frontend/src/Promotions.jsx
gullygroom_frontend/src/features/operations/panels.jsx
gullygroom_frontend/src/features/workspace/NotificationPreferences.jsx
gullygroom_frontend/src/features/workspace/customer.jsx
gullygroom_frontend/src/test/financial-notifications.test.jsx
gullygroom_frontend/src/test/http-workspace.test.jsx
gullygroom_frontend/src/test/notification-preferences.test.jsx
gullygroom_frontend/src/test/phase10c-discovery.test.jsx
gullygroom_frontend/src/test/promotions.test.jsx
gullygroom_frontend/src/test/staff-invitation-otp.test.jsx
qa/reports/CHECKPOINT_BE8_PROGRESS_2026-12-29.md
qa/reports/CHECKPOINT_BE8_PROGRESS_2026-12-30.md
qa/reports/BE8_CHECKPOINT_MANIFEST_2026-12-30.md
```

Keep `qa/reports/backend-failure-ledger.csv` locally as triage evidence; exclude its raw stack traces and SQL from the commit. Exclude all `target/`, `dist/`, `node_modules/`, `.env*`, credential material, database dumps and runtime logs. No historical migration is modified. This checkpoint records a green automated baseline; connected role HTTP journeys and other BE.8 gates remain open.
