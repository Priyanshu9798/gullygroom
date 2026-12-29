# BE.4 migration and rollback plan

Apply unexecuted BE.3 V52 before additive V53 and V54. V53 adds opt-out-by-default marketing preferences and append-only consent changes. V54 adds campaign/outbox/unsubscribe tables, unique recipient and publication keys, worker indexes and triggers on the two existing offer tables. No old offer or inbox row is rewritten. Old application versions ignore the new tables; new application code requires both migrations before its schedulers start. Disable `PROMOTIONAL_EMAIL_ENABLED` during rollout and until local/hosted acceptance. Roll back application binaries while leaving additive schema in place; do not drop consent/audit rows as an emergency rollback. Pause workers and reconcile accepted emails before re-enabling after an incident.

Actual Flyway order, PostgreSQL syntax, constraints, trigger rollback, lock behavior and query plans are NOT EXECUTED and require the second-laptop harness.
