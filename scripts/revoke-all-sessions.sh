#!/usr/bin/env bash
# Emergency maintenance only: stop all backend instances first.
set -euo pipefail
set +x
cd "$(dirname "$0")/.."
[[ "${1:-}" == "--backend-stopped" ]] || { echo "Stop all backend instances, then pass --backend-stopped"; exit 2; }
compose=(docker compose -p tecnico-experto -f docker-compose.yml)
"${compose[@]}" exec -T postgres sh -ec 'psql -X -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
BEGIN;
LOCK TABLE users IN SHARE ROW EXCLUSIVE MODE;
WITH revoked AS (
    UPDATE refresh_tokens SET revoked_at=clock_timestamp() WHERE revoked_at IS NULL RETURNING id
)
SELECT count(*) AS revoked_tokens FROM revoked;
INSERT INTO security_audit_events(request_id,action,http_status)
VALUES(gen_random_uuid(),'GLOBAL_SESSION_REVOKE',200);
COMMIT;
SQL
echo "All sessions revoked. Every user must log in again."
