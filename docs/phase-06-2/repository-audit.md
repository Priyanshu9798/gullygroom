# Phase 06.2 repository audit

Baseline da520b6538049383bd2bd2f7b08c62ea4c9287ba. Clean fix/phase-06-2-stabilization. Release branch unchanged, 7337368 ancestor. See [Phase 05 stabilization](../phase-05-stabilization-report.md) and [Phase 06 evidence](../phase-06-release-candidate.md). This is a risk-based review. Source presence alone does not establish acceptance.

The Maven monolith uses Java 21, Spring Boot 4.2.0, Security, JWT, Hibernate/JPA and JDBC. Shop metadata uses repositories while operations uses explicit SQL and transaction locks. Redis protects authentication limits. PostgreSQL Flyway V1–27 owns schema changes. The React 19 frontend uses Vite 8.1.7, React Router 7 and Tailwind 4. Features span auth, public, workspace, operations, booking and media with review and walk-in screens in src. Only HTTP mode counts toward release acceptance.

Dockerfile.zoho replaces the inherited JAR and verifies its checksum. start-zoho.sh supervises Java on 8080 and nginx on 9000. Existing external release metadata targets AppSail and Slate Development. Deployment remains gated. No payment or Phase 07 changes.

Prioritize provider safety and access boundaries before delivery optimizations. No live provider credentials in shell. A prior optional CloudinaryStagingAcceptance report records a failure at its final stage wrapper. This does not isolate a provider root cause. No ShopDocument consumer beyond entity and repository located. Document delivery cannot be asserted from metadata.
