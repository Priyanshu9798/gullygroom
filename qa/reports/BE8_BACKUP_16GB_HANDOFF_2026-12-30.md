# BE.8 Development backup rehearsal handoff — 30 December 2026

## Scope and current stop

The earlier approval covers only a protected encrypted export of Neon Development `phase05-staging/neondb` at V50 and an isolated, disposable PostgreSQL 18 restore. This laptop currently has 5.86 GiB total RAM, **0.47 GiB available**, 49.46 GiB free C: disk and a 2.77 GiB Docker memory budget. PostgreSQL `18-alpine` is cached; `age`/`age-keygen` and `pg_dump` are not on PATH (PostgreSQL 18 Windows binaries exist). The script's 4 GiB available-RAM gate cannot pass here. No export, key, backup directory or restore container was created in this continuation. The verified backend JAR, image and archive remain frozen.

## Corrected rehearsal script

`scripts/rehearse-neon-v50-encrypted-restore.sh` now uses cached `postgres:18-alpine`; checks the private age identity mode; writes an encrypted `.partial` archive before an atomic rename; uses a serializable, deferrable consistent `pg_dump` snapshot; rejects changed source aggregate counts; restores into a fresh database in a network-isolated container with `--single-transaction`; and compares Flyway V50 rows/checksum digest, aggregate counts, schema object counts and a catalog digest of columns, indexes and constraints. The script keeps plaintext dump bytes in pipes only. Bash syntax and whitespace checks passed; **the backup and restore were not executed**.

## Transfer only these two files to the 16 GiB laptop

Copy the script and this instruction file from the local handoff ZIP in ignored `.release-be8/BE8-backup-16gb-handoff.zip`. Verify the ZIP SHA-256 recorded beside it before extracting. Do not copy the Git repository, backend image, Development credential, existing encrypted archives or private age identity as part of this handoff. On the capable laptop, run the script from a local private directory; use the operator's rotated Development credential through its hidden interactive prompt. Do not paste credentials in chat or put them on a command line.

Prerequisites on the capable laptop: WSL/Linux shell, `age`, `age-keygen`, PostgreSQL 18 `pg_dump`/`psql`, Docker with local `postgres:18-alpine`, at least 4 GiB **available** RAM and enough private disk. Confirm from the Neon console that `ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech` still belongs to project `lively-surf-17058201`, Development branch `phase05-staging` / `br-fancy-fire-aw8htf3l`, database `neondb`; the Production default branch is separate. Confirm local backup directory Windows ACLs and protected volume. Set `GG_BACKUP_DIR` to the WSL path of `%LOCALAPPDATA%\GullyGroom\backups` and `GG_KEY_DIR` to a separate private WSL Linux path with mode 0700. The script creates or reuses an age private identity in the latter directory with mode 0600.

Run sequentially in WSL after setting paths and confirming the branch:

```bash
export GG_BACKUP_DIR='/mnt/c/Users/<windows-user>/AppData/Local/GullyGroom/backups'
export GG_KEY_DIR="$HOME/.config/gullygroom/keys"
export GG_CONFIRMED_BRANCH_ID=br-fancy-fire-aw8htf3l
docker pull postgres:18-alpine
bash ./rehearse-neon-v50-encrypted-restore.sh
```

Replace `<windows-user>` with the actual account path. Before the run, use `pg_dump --version`, `age --version`, `docker image inspect postgres:18-alpine` and `awk '/MemAvailable:/ {print $2}' /proc/meminfo` to confirm prerequisites. The script prompts for username and hidden password. It leaves an encrypted `.dump.age` and a metadata text file in the private backup directory and removes its disposable restore container. A failure retains the encrypted archive or `.partial` for investigation; do not mark the rehearsal passed. Confirm the SHA-256 in metadata matches `sha256sum` of the encrypted archive, and keep the identity in its separate protected directory. Do not migrate or modify `neondb` or any Neon branch.

## Conditional next approval: empty Development database only

After `restore_result=PASS` with matching V50 history, aggregate counts, schema digest and recorded restore duration, the next narrowly scoped approval request is:

> Approve creating only empty database `neondb_v59` in Neon project `lively-surf-17058201`, Development branch `phase05-staging` (`br-fancy-fire-aw8htf3l`) on the independently reconfirmed endpoint, owned by the confirmed Development database owner role, after quota confirmation. Preserve `neondb`, existing backup branches and the recovery archive. This does not approve Flyway migration, data copy, synthetic accounts, AppSail/Slate deployment, proxy changes or Production access.

The separate AppSail cutover must use a console-verified atomic image-plus-DB-target change or another reviewed method that never starts the V59 image on V50 or the old V50 image on V59. Capture old image/config/rollback identities and fence financial and notification workers before any later cutover approval. Reconcile post-cutover writes before rollback. No cutover command is safe to issue yet because AppSail's current `DB_URL`, release revision and rollback artifact remain unverified.
