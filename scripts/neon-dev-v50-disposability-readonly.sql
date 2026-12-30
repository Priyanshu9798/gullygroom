-- Run only after the console confirms phase05-staging/neondb. Counts only; no row data.
BEGIN READ ONLY;
SELECT current_database() AS database_name,
       current_setting('server_version') AS postgres_version,
       (SELECT rolcreatedb FROM pg_roles WHERE rolname = current_user) AS role_createdb,
       EXISTS (SELECT 1 FROM pg_database WHERE datname = 'neondb_v59') AS v59_name_taken;
SELECT role, count(*) AS records FROM users GROUP BY role ORDER BY role;
SELECT 'shops' AS resource, count(*) AS records FROM shops
UNION ALL SELECT 'visits', count(*) FROM gg_visits
UNION ALL SELECT 'payment_attempts', count(*) FROM visit_attempts
UNION ALL SELECT 'refunds', count(*) FROM visit_refunds
UNION ALL SELECT 'settlement_items', count(*) FROM settlement_items
UNION ALL SELECT 'media_assets', count(*) FROM media_assets
UNION ALL SELECT 'private_documents', count(*) FROM shop_documents
UNION ALL SELECT 'staff_invitations', count(*) FROM staff_invitations
UNION ALL SELECT 'refresh_sessions', count(*) FROM refresh_sessions
ORDER BY resource;
SELECT version, checksum, success FROM flyway_schema_history
ORDER BY installed_rank;
COMMIT;
