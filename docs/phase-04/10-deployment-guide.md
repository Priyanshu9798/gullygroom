# Local setup and release checks

1. Use Java 21, Docker and Node with npm. From gullygroom_backend run `docker compose up -d` for PostgreSQL and Redis. Configure DB_URL (JDBC), DB_USERNAME, DB_PASSWORD and REDIS_HOST, REDIS_PORT, REDIS_PASSWORD to match the services. Default local ports are 5432 and 6379. Follow the existing backend profile configuration for JWT keys, OTP_HMAC_SECRET and EMAIL_PROVIDER. Keep credentials outside Git.
2. Use an isolated development database with the dev profile. Set APP_DEMO_SALON=true only for disposable fixtures. The seed creates The Royal Barber Studio without login credentials. Use verified accounts for authenticated checks. STAFF_INVITATION_TTL defaults to 48 hours.
3. Run `.\mvnw.cmd spring-boot:run` from the backend. Flyway applies V4 at startup. Check the migration log and GET /api/v1/shops/royal-barber-dev/services on port 8080 with the seed enabled.
4. In gullygroom_frontend set VITE_DATA_MODE=http, VITE_BASE_PATH=/ and VITE_API_BASE_URL=http://localhost:8080/api/v1 for direct local access. Run `npm ci` and `npm run dev`. Open http://localhost:3000. A same-origin proxy can use /api/v1 instead.
5. Run the [test suite](08-testing-report.md). Build a clean backend checkout with `docker build -t gullygroom:phase04-final .` and build frontend assets with `npm run build`.

## Before an authorized release

Back up PostgreSQL and verify restore, btree_gist availability and installation rights. Have the database administrator provision the extension if needed. Validate Flyway history and rehearse V3 to V4 on a copy. No Redis migration or new worker is required. Disable demo seeding. Verify HTTPS, allowed origins, secure cookies, CSRF, forwarded headers, multipart limits and the real invitation email provider. Deploy the API before the matching frontend. Check login, tenant isolation, public visibility and leave decisions. Monitor errors, database contention and mail failures.

For rollback, stop new writes and check compatibility of legacy invitation readers with DECLINED and membership rows before reverting application builds. Preserve additive tables and history. Prefer a forward migration for data fixes. Rehearse recovery from backup if compatibility fails. No hosted deployment was performed.
