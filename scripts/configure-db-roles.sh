#!/usr/bin/env bash
set -euo pipefail
set +x
cd "$(dirname "$0")/.."
if [[ -f .env ]]; then
  set -a
  source .env
  set +a
fi
: "${AI_DB_PASSWORD:?Falta AI_DB_PASSWORD}"
: "${ETL_DB_PASSWORD:?Falta ETL_DB_PASSWORD}"
: "${DB_APP_USER:?Falta DB_APP_USER}"
: "${DB_OWNER_USER:?Falta DB_OWNER_USER}"
: "${DB_NAME:?Falta DB_NAME}"
[[ "${AI_DB_USER:-}" == tecnico_ai && "${ETL_DB_USER:-}" == tecnico_etl ]] || { echo "Use tecnico_ai y tecnico_etl"; exit 1; }
[[ "$DB_APP_USER" != "$DB_OWNER_USER" && "$DB_APP_USER" != tecnico_ai && "$DB_APP_USER" != tecnico_etl && "$DB_OWNER_USER" != tecnico_ai && "$DB_OWNER_USER" != tecnico_etl ]] || { echo "Service roles must be distinct"; exit 1; }
[[ "$AI_DB_PASSWORD" =~ ^[0-9a-fA-F]{48,128}$ && "$ETL_DB_PASSWORD" =~ ^[0-9a-fA-F]{48,128}$ && "$AI_DB_PASSWORD" != "$ETL_DB_PASSWORD" && "$AI_DB_PASSWORD" != "${DB_APP_PASSWORD:-}" && "$ETL_DB_PASSWORD" != "${DB_APP_PASSWORD:-}" && "$AI_DB_PASSWORD" != "${DB_OWNER_PASSWORD:-}" && "$ETL_DB_PASSWORD" != "${DB_OWNER_PASSWORD:-}" ]] || { echo "Generate independent hex passwords with openssl rand -hex 32"; exit 1; }
project="${DB_SECURITY_PROJECT:-tecnico-experto}"
compose=(docker compose -p "$project" -f docker-compose.yml)
# Never print provisioning SQL/error output because it can contain passwords.
if ! {
  printf '\\set ai_password %s\n\\set etl_password %s\n' "$AI_DB_PASSWORD" "$ETL_DB_PASSWORD"
  cat db/security/roles.sql
} | "${compose[@]}" exec -T postgres sh -ec 'psql -X -q -v ON_ERROR_STOP=1 -v app_user="$APP_DB_USER" -v db="$POSTGRES_DB" -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >/dev/null 2>&1; then
  echo "Role provisioning failed. Transaction rolled back if not committed; do not start services. Check database, roles and migrations." >&2
  exit 1
fi
"${compose[@]}" exec -T postgres sh -ec 'psql -X -q -v ON_ERROR_STOP=1 -v app_user="$APP_DB_USER" -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < db/security/verify.sql
for role in tecnico_ai tecnico_etl; do
  if [[ "$role" == tecnico_ai ]]; then pw="$AI_DB_PASSWORD"; else pw="$ETL_DB_PASSWORD"; fi
  printf '%s\n' "$pw" | "${compose[@]}" exec -T postgres sh -ec 'IFS= read -r PGPASSWORD; export PGPASSWORD; psql -X -qAt -h 127.0.0.1 -U "$1" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -c "SELECT current_user"' sh "$role" | grep -Fx "$role"
done
echo "DATABASE SERVICE ROLES VERIFIED"
