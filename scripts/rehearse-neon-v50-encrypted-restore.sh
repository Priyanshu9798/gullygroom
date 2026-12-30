#!/usr/bin/env bash
# Approved scope: read Development phase05-staging/neondb; restore to an isolated local PG18 container.
# Run from a capable Linux/WSL shell with GG_BACKUP_DIR and GG_KEY_DIR outside the repository.
set -Eeuo pipefail
umask 077

endpoint=ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech
database=neondb
expected_branch=br-fancy-fire-aw8htf3l
[[ ${GG_CONFIRMED_BRANCH_ID:-} == "$expected_branch" ]] || { echo 'Confirm the Development endpoint-to-branch mapping first.' >&2; exit 1; }
[[ -n ${GG_BACKUP_DIR:-} && -n ${GG_KEY_DIR:-} ]] || { echo 'Set separate private GG_BACKUP_DIR and GG_KEY_DIR paths outside the repository.' >&2; exit 1; }
[[ $(realpath -m "$GG_BACKUP_DIR") != $(realpath -m "$GG_KEY_DIR") ]] || { echo 'Backup and key directories must differ.' >&2; exit 1; }
for tool in age age-keygen pg_dump psql docker sha256sum; do command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }; done
[[ $(pg_dump --version) == *' 18.'* ]] || { echo 'PostgreSQL 18 pg_dump is required.' >&2; exit 1; }
docker image inspect postgres:18-alpine >/dev/null || { echo 'postgres:18-alpine image must be installed before this rehearsal.' >&2; exit 1; }
free_kib=$(awk '/MemAvailable:/ {print $2}' /proc/meminfo)
[[ $free_kib -ge 4194304 ]] || { echo 'At least 4 GiB available RAM required; use the 16 GiB laptop.' >&2; exit 1; }

backup_dir=$(realpath -m "$GG_BACKUP_DIR")
key_dir=$(realpath -m "$GG_KEY_DIR")
[[ $backup_dir == */GullyGroom/backups ]] || { echo 'Backup directory must map to LOCALAPPDATA/GullyGroom/backups.' >&2; exit 1; }
[[ "$backup_dir" != "$key_dir" && "$backup_dir" != "$key_dir"/* ]] || { echo 'Key directory cannot be inside backup directory.' >&2; exit 1; }
mkdir -p -- "$backup_dir" "$key_dir"
chmod 700 "$key_dir"
[[ $(stat -c '%a' "$key_dir") == 700 ]] || { echo 'Key directory must have mode 0700.' >&2; exit 1; }
identity="$key_dir/neon-dev-backup-age-identity.txt"
if [[ ! -e $identity ]]; then age-keygen -o "$identity" >/dev/null 2>&1; chmod 600 "$identity"; fi
[[ $(stat -c '%a' "$identity") == 600 ]] || { echo 'Age identity must have mode 0600.' >&2; exit 1; }
recipient=$(age-keygen -y "$identity")
read -r -p 'Development database username: ' PGUSER
read -r -s -p 'Development database password: ' PGPASSWORD; printf '\n' >&2
export PGUSER PGPASSWORD PGHOST="$endpoint" PGPORT=5432 PGDATABASE="$database" PGSSLMODE=require

stamp=$(date -u +%Y%m%dT%H%M%SZ)
archive="$backup_dir/neondb-phase05-staging-v50-$stamp.dump.age"
partial="$archive.partial"
metadata="$backup_dir/neondb-phase05-staging-v50-$stamp.metadata.txt"
container="gg-be8-restore-$stamp"
cleanup() { docker rm -f "$container" >/dev/null 2>&1 || true; unset PGPASSWORD; }
trap cleanup EXIT

source_identity=$(psql -X -A -t -v ON_ERROR_STOP=1 -c "select current_database() || '|' || current_setting('server_version')")
[[ $source_identity == neondb\|18.* ]] || { echo 'Source database or major version mismatch.' >&2; exit 1; }
source_flyway=$(psql -X -A -t -v ON_ERROR_STOP=1 -c "select count(*) || '|' || max(version::int) || '|' || count(*) filter (where not success) from flyway_schema_history")
[[ $source_flyway == '50|50|0' ]] || { echo 'Source Flyway history is not successful V1-V50.' >&2; exit 1; }
source_digest=$(psql -X -A -t -v ON_ERROR_STOP=1 -c "select md5(string_agg(version || ':' || coalesce(checksum::text,'') || ':' || success::text, ',' order by installed_rank)) from flyway_schema_history")
sql="select 'users',count(*) from users union all select 'shops',count(*) from shops union all select 'visits',count(*) from gg_visits union all select 'payment_attempts',count(*) from visit_attempts union all select 'refunds',count(*) from visit_refunds union all select 'settlement_items',count(*) from settlement_items union all select 'media_assets',count(*) from media_assets union all select 'private_documents',count(*) from shop_documents union all select 'staff_invitations',count(*) from staff_invitations union all select 'refresh_sessions',count(*) from refresh_sessions order by 1"
source_counts=$(psql -X -A -t -F '|' -v ON_ERROR_STOP=1 -c "$sql")
schema_sql="select (select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='r') || '|' || (select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='v') || '|' || (select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='i') || '|' || (select count(*) from pg_constraint c join pg_namespace n on n.oid=c.connamespace where n.nspname='public')"
source_schema=$(psql -X -A -t -v ON_ERROR_STOP=1 -c "$schema_sql")
schema_digest_sql="select md5(string_agg(item, E'\\n' order by item)) from (select 'column:'||table_name||'.'||column_name||':'||data_type||':'||is_nullable||':'||coalesce(column_default,'') item from information_schema.columns where table_schema='public' union all select 'index:'||tablename||'.'||indexname||':'||indexdef from pg_indexes where schemaname='public' union all select 'constraint:'||n.nspname||'.'||c.conname||':'||pg_get_constraintdef(c.oid) from pg_constraint c join pg_namespace n on n.oid=c.connamespace where n.nspname='public') x"
source_schema_digest=$(psql -X -A -t -v ON_ERROR_STOP=1 -c "$schema_digest_sql")

export_start=$(date +%s)
pg_dump --format=custom --no-owner --no-acl --serializable-deferrable --host="$endpoint" --dbname="$database" | age -r "$recipient" -o "$partial"
mv -- "$partial" "$archive"
[[ -s $archive ]] || { echo 'Encrypted archive is empty.' >&2; exit 1; }
archive_hash=$(sha256sum "$archive" | awk '{print $1}')
export_seconds=$(($(date +%s)-export_start))
source_counts_after=$(psql -X -A -t -F '|' -v ON_ERROR_STOP=1 -c "$sql")
[[ $source_counts_after == "$source_counts" ]] || { echo 'Source aggregate counts changed during export; archive retained, restore comparison would be inconclusive.' >&2; exit 1; }

docker run -d --name "$container" --network none --memory 2g --cpus 2 -e POSTGRES_HOST_AUTH_METHOD=trust postgres:18-alpine >/dev/null
for attempt in {1..30}; do docker exec -u postgres "$container" pg_isready -q && break; sleep 2; done
docker exec -u postgres "$container" pg_isready -q || { echo 'Isolated restore container did not become ready.' >&2; exit 1; }
docker exec -u postgres "$container" createdb --template template0 gg_restore
restore_start=$(date +%s)
age -d -i "$identity" "$archive" | docker exec -i -u postgres "$container" pg_restore --no-owner --no-acl --exit-on-error --single-transaction --dbname gg_restore
restore_seconds=$(($(date +%s)-restore_start))
target_flyway=$(docker exec -u postgres "$container" psql -X -A -t -d gg_restore -v ON_ERROR_STOP=1 -c "select count(*) || '|' || max(version::int) || '|' || count(*) filter (where not success) from flyway_schema_history")
target_digest=$(docker exec -u postgres "$container" psql -X -A -t -d gg_restore -v ON_ERROR_STOP=1 -c "select md5(string_agg(version || ':' || coalesce(checksum::text,'') || ':' || success::text, ',' order by installed_rank)) from flyway_schema_history")
target_counts=$(docker exec -u postgres "$container" psql -X -A -t -d gg_restore -F '|' -v ON_ERROR_STOP=1 -c "$sql")
target_schema=$(docker exec -u postgres "$container" psql -X -A -t -d gg_restore -v ON_ERROR_STOP=1 -c "$schema_sql")
target_schema_digest=$(docker exec -u postgres "$container" psql -X -A -t -d gg_restore -v ON_ERROR_STOP=1 -c "$schema_digest_sql")
[[ $target_flyway == "$source_flyway" && $target_digest == "$source_digest" && $target_counts == "$source_counts" && $target_schema == "$source_schema" && $target_schema_digest == "$source_schema_digest" ]] || { echo 'Restore validation differs from source; keep archive and investigate.' >&2; exit 1; }
{
  echo "source_project=lively-surf-17058201"
  echo "source_branch=phase05-staging/$expected_branch"
  echo "source_endpoint=$endpoint"
  echo "source_database=$database"
  echo "source_postgresql=$source_identity"
  echo "flyway=$source_flyway"
  echo "flyway_history_md5=$source_digest"
  echo "schema_public_tables_views_indexes_constraints=$source_schema"
  echo "schema_catalog_md5=$source_schema_digest"
  echo "aggregate_counts=$source_counts"
  echo "archive_sha256=$archive_hash"
  echo "export_seconds=$export_seconds"
  echo "restore_seconds=$restore_seconds"
  echo 'restore_result=PASS'
  echo 'restore_target=disposable postgres:18-alpine Docker container, network none'
} > "$metadata"
echo "PASS: encrypted archive $archive; SHA-256 $archive_hash; restore ${restore_seconds}s; metadata $metadata"
