#!/usr/bin/env bash
# Explicit maintenance operation. Does not delete volumes or cut over automatically.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
[[ "${1:-}" == "--writers-stopped" ]] || { echo "Stop backend, AI, analytics and any other writers; rerun with --writers-stopped"; exit 2; }
[[ -f .env ]] || { echo "Missing .env"; exit 1; }
unset COMPOSE_FILE COMPOSE_PROJECT_NAME
legacy=(docker compose -p tecnico-experto -f docker-compose.legacy.yml)
export HARDENED_DB_VOLUME=tecnico-experto_pgdata_hardened
stage=(docker compose -p tecnico-experto-restore -f docker-compose.yml)
old_id="$("${legacy[@]}" ps -q postgres)"
[[ -n "$old_id" ]] && [[ "$(docker inspect --format '{{.State.Running}}' "$old_id")" == true ]] || { echo "Legacy PostgreSQL must already be running"; exit 1; }
old_volume="$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "/var/lib/postgresql/data"}}{{.Name}}{{end}}{{end}}' "$old_id")"
[[ "$old_volume" == tecnico-experto_pgdata ]] || { echo "Unexpected source volume; aborting"; exit 1; }
if docker volume inspect "$HARDENED_DB_VOLUME" >/dev/null 2>&1; then
  echo "Target volume exists: refusing to overwrite. Review previous migration."
  exit 1
fi
docker image inspect tecnico-postgres-hardened:local tecnico-flyway-hardened:local >/dev/null
mkdir -p data/db-backups
backup="$(mktemp -d data/db-backups/hardened.XXXXXXXX)"
dump="$backup/operational.dump"
echo "Backup directory: $backup"
"${legacy[@]}" exec -T postgres sh -ec 'pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' > "$dump"
[[ -s "$dump" ]]
"${legacy[@]}" exec -T postgres pg_restore --list < "$dump" > "$backup/archive-list.txt"
counts() {
  "$@" exec -T postgres sh -ec 'psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
SELECT format('SELECT %L, count(*) FROM %I.%I;', schemaname || '.' || tablename, schemaname, tablename)
FROM pg_tables WHERE schemaname='public' ORDER BY tablename
\gexec
SQL
}
counts "${legacy[@]}" > "$backup/source-counts.txt"
export DB_PORT=15432
docker volume create "$HARDENED_DB_VOLUME" >/dev/null
"${stage[@]}" up -d --wait postgres
"${stage[@]}" exec -T postgres sh -ec 'pg_restore --clean --if-exists --exit-on-error --single-transaction -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < "$dump"
counts "${stage[@]}" > "$backup/restored-counts.txt"
diff -u "$backup/source-counts.txt" "$backup/restored-counts.txt"
# Compare counts before upgrading only the restored copy.
"${stage[@]}" run --rm flyway migrate
"${stage[@]}" run --rm flyway validate
"${stage[@]}" exec -T postgres sh -ec 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
DO $
BEGIN
    IF NOT EXISTS (SELECT 1 FROM public.flyway_schema_history WHERE version='14' AND success)
        OR EXISTS (SELECT 1 FROM public.flyway_schema_history WHERE NOT success)
    THEN RAISE EXCEPTION 'Expected V14 schema not validated'; END IF;
END $;
SELECT extversion FROM pg_extension WHERE extname='vector';
SELECT '[1,2,3]'::vector <-> '[1,2,4]'::vector;
SQL
"${stage[@]}" stop postgres
printf 'RESTORE VERIFIED\n' > "$backup/RESTORE_VERIFIED"
echo "RESTORE VERIFIED. Original database remains running; no volume removed."
echo "Backup: $backup"
