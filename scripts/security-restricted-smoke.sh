#!/usr/bin/env bash
# This script is only for disposable GitHub-hosted CI runners.
set -euo pipefail
set +x
umask 077
cd "$(dirname "$0")/.."
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]] || { echo "CI-only disposable smoke test"; exit 2; }
[[ ! -e .env ]] || { echo "Refusing to use local configuration"; exit 2; }
export DB_NAME=security_smoke DB_OWNER_USER=smoke_owner DB_APP_USER=smoke_app DB_PORT=15432 DB_HOST=127.0.0.1
export DW_DB_NAME=security_smoke_dw DW_DB_USER=smoke_dw_owner DW_PORT=15434 DW_HOST=127.0.0.1
export AI_DB_USER=tecnico_ai ETL_DB_USER=tecnico_etl BOOTSTRAP_ADMIN_USERNAME=ci-admin
for key in DB_OWNER_PASSWORD DB_APP_PASSWORD DW_DB_PASSWORD AI_DB_PASSWORD ETL_DB_PASSWORD AI_INTERNAL_TOKEN BOOTSTRAP_ADMIN_PASSWORD SMOKE_WORKER_PASSWORD; do
    value="$(openssl rand -hex 32)"
    export "$key=$value"
    echo "::add-mask::$value"
done
export JWT_SECRET="$(openssl rand -base64 48)"
echo "::add-mask::$JWT_SECRET"
project="restricted-smoke-$GITHUB_RUN_ID"
export HARDENED_DB_VOLUME="$project-$RUNNER_ARCH"
compose=(docker compose --env-file /dev/null -p "$project" -f docker-compose.yml -f docker-compose.analytics.yml)
work="$(mktemp -d)"
pid=""
cleanup() {
    if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true; fi
    "${compose[@]}" down -v --remove-orphans || true
    docker volume rm "$HARDENED_DB_VOLUME" >/dev/null 2>&1 || true
    rm -rf "$work"
}
trap cleanup EXIT
bash scripts/build-hardened-images.sh
docker volume create "$HARDENED_DB_VOLUME" >/dev/null
"${compose[@]}" up -d --wait postgres warehouse
"${compose[@]}" run --rm flyway migrate
DB_SECURITY_PROJECT="$project" bash scripts/configure-db-roles.sh
# Build actual app, but run it with only its own secrets.
(cd backend && mvn -B -DskipTests clean package)
shopt -s nullglob
jars=(backend/target/*.jar)
[[ "${#jars[@]}" == 1 ]] || { echo "Expected exactly one packaged backend JAR"; exit 1; }
env -i PATH="$PATH" HOME="$HOME" \
    DB_HOST="$DB_HOST" DB_NAME="$DB_NAME" DB_PORT="$DB_PORT" \
    DB_APP_USER="$DB_APP_USER" DB_APP_PASSWORD="$DB_APP_PASSWORD" \
    JWT_SECRET="$JWT_SECRET" BOOTSTRAP_ADMIN_USERNAME="$BOOTSTRAP_ADMIN_USERNAME" \
    BOOTSTRAP_ADMIN_PASSWORD="$BOOTSTRAP_ADMIN_PASSWORD" \
    AI_INTERNAL_TOKEN="$AI_INTERNAL_TOKEN" SERVER_PORT=18080 \
    APP_MFA_REQUIRED=false \
    java -jar "${jars[0]}" >"$work/backend.log" 2>&1 &
pid=$!
ready=false
for ((i=0;i<90;i++)); do
    if curl -fsS http://127.0.0.1:18080/actuator/health >/dev/null 2>&1; then ready=true; break; fi
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    sleep 1
done
if [[ "$ready" != true ]]; then
    # Logs contain synthetic fixtures only, but do not print unfiltered exceptions.
    grep -Eo 'SQLSTATE[ :]+[0-9A-Z]{5}|SQL State[ :]+[0-9A-Z]{5}|[A-Za-z0-9_.]+Exception|permission denied for (table|schema|sequence) [A-Za-z0-9_]+|Unable to access jarfile[^[:cntrl:]]*' "$work/backend.log" | sort -u | head -30 || true
    echo "Restricted backend startup failed. Review Hibernate and permissions." >&2
    exit 1
fi
python3 scripts/security-smoke-http.py
# The audit filter writes after the response: poll rather than race the final insert.
audit_ok=false
for ((i=0;i<20;i++)); do
    if "${compose[@]}" exec -T postgres sh -ec 'psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL' | grep -Fx t
SELECT EXISTS (SELECT 1 FROM security_audit_events WHERE action='PRODUCTION_CONFIRM' AND http_status=200)
AND EXISTS (SELECT 1 FROM security_audit_events WHERE action='USER_LIST' AND http_status=403)
AND EXISTS (SELECT 1 FROM security_audit_events WHERE action='LOGOUT' AND http_status=204);
SQL
    then audit_ok=true; break; fi
    sleep 1
done
[[ "$audit_ok" == true ]] || { echo "Audit rows missing"; exit 1; }
python3 -m venv "$work/ai"
"$work/ai/bin/python" -m pip install -r ai-service/requirements-dev.txt
(
    cd ai-service
    env -i PATH="$PATH" HOME="$HOME" DB_HOST="$DB_HOST" DB_PORT="$DB_PORT" DB_NAME="$DB_NAME" \
        AI_DB_USER="$AI_DB_USER" AI_DB_PASSWORD="$AI_DB_PASSWORD" AI_INTERNAL_TOKEN="$AI_INTERNAL_TOKEN" \
        RESTRICTED_DB_SMOKE=1 "$work/ai/bin/python" -m pytest -q tests/test_restricted_db_smoke.py
)
python3 -m venv "$work/analytics"
"$work/analytics/bin/python" -m pip install -r analytics/requirements.txt
(
    cd analytics
    export PATH="$work/analytics/bin:$PATH"
    unset DB_OWNER_PASSWORD DB_APP_PASSWORD AI_DB_PASSWORD JWT_SECRET AI_INTERNAL_TOKEN BOOTSTRAP_ADMIN_PASSWORD SMOKE_WORKER_PASSWORD
    python -m etl.sync
    dbt build --profiles-dir . --project-dir .
    python - <<'PY'
import psycopg
from etl.config import settings
src, dw = settings()
assert src.user == "tecnico_etl"
with psycopg.connect(**src.connection()) as conn:
    assert conn.execute("SELECT current_user").fetchone()[0] == "tecnico_etl"
    try:
        conn.execute("SELECT password_hash FROM public.users")
    except psycopg.errors.InsufficientPrivilege:
        conn.rollback()
    else:
        raise AssertionError("ETL unexpectedly reads credentials")
with psycopg.connect(**dw.connection()) as conn:
    assert conn.execute("SELECT count(*) FROM raw.incidents").fetchone()[0] == 1
    assert conn.execute("SELECT count(*) FROM marts.fct_incident").fetchone()[0] == 1
    assert conn.execute("SELECT count(*) FROM marts.fct_machine_downtime WHERE is_closed").fetchone()[0] == 1
    assert conn.execute("SELECT count(*) FROM marts.bridge_downtime_incident").fetchone()[0] == 1
print("Real restricted ETL and dbt pipeline verified.")
PY
    python scripts/verify_pipeline_e2e.py
)
echo "SECURITY RESTRICTED INTEGRATION VERIFIED"
