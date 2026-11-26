#!/usr/bin/env bash
# Restore drill ONLY: no published ports, no production volumes, no source mutation.
set -euo pipefail
set +x
umask 077
cd "$(dirname "$0")/.."
[[ $# == 2 ]] || { echo "Usage: bash scripts/verify-db-backup.sh BACKUP_DIR AGE_IDENTITY_FILE"; exit 2; }
backup="$(cd "$1" && pwd -P)"
identity="$(cd "$(dirname "$2")" && pwd -P)/$(basename "$2")"
[[ -f "$identity" && ! -L "$identity" && -r "$identity" ]] || { echo "Missing private age identity"; exit 1; }
command -v age >/dev/null || { echo "Install age first"; exit 1; }
[[ -f "$backup/manifest.txt" && -f "$backup/SHA256SUMS" && -f "$backup/operational.dump.age" ]] || exit 1
[[ "$(sed -n '1p' "$backup/manifest.txt")" == format=tecnico-backup-v1 ]] || exit 1
scope="$(sed -n '3p' "$backup/manifest.txt")"
case "$scope" in
  scope=--all) names=(operational warehouse) ;;
  scope=--operational) names=(operational) ;;
  *) echo "Invalid backup scope"; exit 1 ;;
esac
# Never let untrusted checksum manifests name arbitrary paths.
[[ "$(wc -l < "$backup/SHA256SUMS" | tr -d ' ')" == "${#names[@]}" ]] || exit 1
for name in "${names[@]}"; do
    [[ -f "$backup/$name.dump.age" && ! -L "$backup/$name.dump.age" ]] || exit 1
    grep -Eq "^[0-9a-f]{64}  \\./$name\\.dump\\.age$" "$backup/SHA256SUMS" || exit 1
done
(
    cd "$backup"
    if command -v sha256sum >/dev/null; then
        sha256sum -c SHA256SUMS
    else
        shasum -a 256 -c SHA256SUMS
    fi
)
# Use a local hardened image (same PG major and pgvector); never pull silently.
image=tecnico-postgres-hardened:local
docker image inspect "$image" >/dev/null
container=""
cleanup() {
    if [[ -n "$container" ]]; then docker rm -f -v "$container" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT
for name in "${names[@]}"; do
    container="tecnico-drill-$(openssl rand -hex 12)"
    # No external connectivity, no mounts, no host ports. The anonymous data
    # volume belongs only to this disposable container and is removed by cleanup.
    docker run -d --name "$container" --network none --security-opt no-new-privileges:true \
        -e POSTGRES_DB=restore_drill -e POSTGRES_USER=restore_owner \
        -e POSTGRES_HOST_AUTH_METHOD=trust "$image" >/dev/null
    ready=false
    for ((i=0;i<90;i++)); do
        if docker exec "$container" pg_isready -h 127.0.0.1 -U restore_owner -d restore_drill >/dev/null 2>&1; then
            ready=true
            break
        fi
        sleep 1
    done
    [[ "$ready" == true ]] || { echo "Drill initialization failed"; exit 1; }
    # No credentials from the source are imported. Ownership/ACL restoration
    # requires explicit role provisioning in the actual recovery procedure.
    # A failed decrypt/restore must never be treated as a successful drill.
    if ! age -d -i "$identity" "$backup/$name.dump.age" |
        docker exec -i "$container" pg_restore --exit-on-error --single-transaction \
            --no-owner --no-acl -U restore_owner -d restore_drill >/dev/null 2>&1; then
        echo "Restore failed for $name (details suppressed to protect data)" >&2
        exit 1
    fi
    docker exec -i "$container" psql -X -qAt -v ON_ERROR_STOP=1 -U restore_owner -d restore_drill <<'SQL'
SELECT count(*) AS restored_tables FROM pg_tables
WHERE schemaname NOT IN ('pg_catalog','information_schema');
SQL
    if [[ "$name" == operational ]]; then
        docker exec -i "$container" psql -X -qAt -v ON_ERROR_STOP=1 -U restore_owner -d restore_drill <<'SQL'
DO $$
BEGIN
    IF to_regclass('public.users') IS NULL
        OR to_regclass('public.incidents') IS NULL
        OR to_regclass('public.machine_downtimes') IS NULL
        OR to_regclass('public.knowledge_chunks') IS NULL
        OR to_regclass('public.security_audit_events') IS NULL
        OR to_regclass('public.admin_mfa') IS NULL
        OR NOT EXISTS (SELECT 1 FROM pg_extension WHERE extname='vector')
        OR NOT EXISTS (SELECT 1 FROM public.flyway_schema_history WHERE version='14' AND success)
        OR EXISTS (SELECT 1 FROM public.flyway_schema_history WHERE NOT success)
    THEN RAISE EXCEPTION 'Operational schema validation failed'; END IF;
END $$;
SELECT '[1,2,3]'::vector <-> '[1,2,4]'::vector;
-- Recovered refresh sessions must never become active after an actual recovery.
UPDATE public.refresh_tokens SET revoked_at=clock_timestamp() WHERE revoked_at IS NULL;
SQL
    fi
    # CI-only synthetic fixture check; never print actual restored values.
    if [[ "${BACKUP_DRILL_FIXTURE:-0}" == 1 ]]; then
        docker exec -i "$container" psql -X -qAt -v ON_ERROR_STOP=1 -U restore_owner -d restore_drill <<'SQL' | grep -Fx 't'
SELECT count(*)=1 AND min(payload)='backup-roundtrip' FROM public.backup_probe WHERE id=1;
SQL
    fi
    echo "RESTORE VERIFIED: $name"
    docker rm -f -v "$container" >/dev/null
    container=""
done
echo "Encrypted backup restored successfully in disposable containers."
