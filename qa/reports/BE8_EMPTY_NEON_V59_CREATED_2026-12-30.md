# BE.8 empty Development database creation — 30 December 2026

## Result: PASS

The operator explicitly approved creation of **only** the empty `neondb_v59` database. Before creation, the operator confirmed in the Neon console that project `lively-surf-17058201` / Development branch `phase05-staging` (`br-fancy-fire-aw8htf3l`) maps to endpoint `ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech` and that project capacity suffices for one empty database. The read-only SQL preflight used TLS hostname verification with system trust roots and confirmed `neondb` on PostgreSQL 18.7, current role and owner `neondb_owner`, `CREATEDB=true`, and `neondb_v59` absent. Two non-template databases used approximately 22 MB. The precise project storage limit was not supplied; capacity evidence is the operator's console confirmation.

`CREATE DATABASE neondb_v59 OWNER neondb_owner TEMPLATE template0` completed. A separate TLS-verified connection to `neondb_v59` returned PostgreSQL 18.7 and owner `neondb_owner`, with **zero public tables, zero public views, and no Flyway history**. Credentials were read from the local protected vault and were not printed or stored in the repository.

The existing Development `neondb` V50 database, encrypted export, age identity, and Neon branches were not modified by this operation. No Flyway migration, synthetic account creation, AppSail/Slate deployment, Cloudflare change, provider transaction, or Production access occurred. The prior encrypted V50 restore proof is in `BE8_ENCRYPTED_RESTORE_SUCCESS_2026-12-30.md`.

## Next gates

Keep V50-to-V59 upgrade acceptance open. A separate approval is required before Flyway V1–V59 migration into `neondb_v59`. Before that approval, recheck the database name, branch and endpoint, candidate V1–V59 checksums and order, migration credentials, and rollback scope. Separate approvals remain required for synthetic accounts, backend configuration and deployment, both Slate deployments, and cutover. Do not point the current backend at this empty database.
