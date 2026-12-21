# Database audit

V1 foundation, V2 identity, V3 salons, V4–5 workplace, V6–15 appointments and operations, V16–18 queue, media and policy, V19–27 reviews and retention. No migration edits or new migration required. Prior preflight matched hosted V1–18 against the v10 manifest. Reconfirm before cutover. Use [database design](../phase-06-database-design.md) and PostgresIntegrationTest for migration history, populated reconciliation and idempotent rerun.

Production Hikari maximum 15, acquisition ceiling 5 seconds. Hibernate validates the schema, open-in-view disabled. Redis connect and command limits 2 seconds. No new cache. Booking time and authorization must be evaluated under current constraints. Existing directory projection reuses the unique address join, retaining count filters and ranked order. [Prior SQL traces](../phase-05-18-hosted-reliability.md) remain historical evidence. No tuning based solely on cross-region location.

Latest read-only verification supersedes the prior V18 check. The linked Development database now matches V1–27. See [hosted inspection](hosted-validation.md).
