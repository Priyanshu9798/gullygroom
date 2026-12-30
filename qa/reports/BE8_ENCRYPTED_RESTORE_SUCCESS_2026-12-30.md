# BE.8 Development V50 encrypted backup and isolated restore — 30 December 2026

## Result: PASS

This report supersedes the earlier stopped attempt in `BE8_ENCRYPTED_RESTORE_REHEARSAL_2026-12-30.md`. The operator approved a read-only export of Neon Development `phase05-staging/neondb` and an isolated local PostgreSQL 18 restore. No hosted database, branch, configuration, deployment, or Production resource was changed.

| Evidence | Result |
| --- | --- |
| Project / branch | `lively-surf-17058201` / `phase05-staging` (`br-fancy-fire-aw8htf3l`) |
| Source database / version | `neondb` / PostgreSQL 18.7 |
| Encrypted archive | `%LOCALAPPDATA%\GullyGroom\backups\neondb-phase05-staging-v50-20261230T105751Z.dump.age` |
| Archive SHA-256 | `8E2E825380066A2A26280D6835A239B5F9E1A82958C1EAF7A5DBDEDCC534B025` |
| Archive size / export time | 341,019 bytes / 68.59 seconds |
| Flyway history after restore | 50 entries, highest V50, zero failed; source and restore digest match (`65dcae00357d6d4fd6bbb4d4a140a475`) |
| Aggregate counts after restore | users 11; shops 1; visits 9; payment attempts 2; refunds 0; settlement items 0; media assets 24; private documents 0; staff invitations 1; refresh sessions 192. All matched source at verification time. |
| Structural schema | Column names/types/nullability, index names and constraint names/types matched source; digest `55d8dbe4a6ec345c0ae3afaec05b8a18` |
| Restore duration / container memory | 1.3 seconds / 47.85 MiB of 512 MiB limit |
| Local cleanup | Disposable PostgreSQL 18 container removed; no containers left running |

The archive was produced by PostgreSQL 18 `pg_dump -Fc` streamed directly into `age`; no plaintext dump was written. The private age identity is in `%LOCALAPPDATA%\GullyGroom\keys\` and is separate from the encrypted archive. Both files have an explicit owner-only Windows ACL. The archive hash was independently rechecked after restore. Available physical RAM was approximately 0.55 GiB after cleanup. The scripts enforce 512 MiB available before starting and 256 MiB after the restore container starts.

The first schema comparison used textual PostgreSQL constraint definitions and failed because the hosted and local PostgreSQL 18 builds render equivalent array casts differently. Flyway and row counts already matched. The final structural catalog comparison passed. `pg_restore --single-transaction --exit-on-error` also completed successfully. The rehearsal verifies recoverability of this V50 export; it does not verify V50-to-V59 upgrade behavior or a future backup's freshness.

## Next approval gate

Request explicit approval to create **only an empty** `neondb_v59` database in Neon project `lively-surf-17058201`, Development branch `phase05-staging` (`br-fancy-fire-aw8htf3l`), using the confirmed Development owner role, after checking database quota and target guards. Preserve `neondb`, the encrypted V50 archive, its separate private key, and all branches. This approval must not include Flyway execution, account provisioning, AppSail/Slate deployment, cutover, real provider transactions, Cloudflare changes, or Production access. Those need distinct later approvals and rollback evidence.
