#!/usr/bin/env bash
# Use from a trusted local console, with backend stopped; no network enrollment.
set -euo pipefail
set +x
umask 077
cd "$(dirname "$0")/.."
[[ -t 0 && -t 2 ]] || { echo "Requires a private interactive terminal"; exit 1; }
[[ $# -ge 1 && $# -le 2 && "$1" =~ ^[a-z0-9._-]{3,50}$ ]] || { echo "Usage: bash scripts/provision-admin-mfa.sh USERNAME [--reset]"; exit 2; }
mode=enroll
if [[ $# == 2 ]]; then
  [[ "$2" == --reset ]] || exit 2
  mode=reset
fi
set -a
source .env
set +a
: "${APP_MFA_ENCRYPTION_KEY:?Generate an independent key: openssl rand -base64 32}"
compose=(docker compose -p tecnico-experto -f docker-compose.yml)
admin="$("${compose[@]}" exec -T postgres sh -ec 'psql -X -qAt -v ON_ERROR_STOP=1 -v name="$1" -U "$POSTGRES_USER" -d "$POSTGRES_DB"' sh "$1" <<'SQL'
SELECT id FROM users WHERE username=:'name' AND enabled AND role='ADMIN';
SQL
)"
[[ "$admin" =~ ^[0-9a-f-]{36}$ ]] || { echo "Active admin not found"; exit 1; }
if [[ "$mode" == enroll ]]; then
  existing="$("${compose[@]}" exec -T postgres sh -ec 'psql -X -qAt -v ON_ERROR_STOP=1 -v id="$1" -U "$POSTGRES_USER" -d "$POSTGRES_DB"' sh "$admin" <<'SQL'
SELECT count(*) FROM admin_mfa WHERE user_id=:'id'::uuid;
SQL
)"
  [[ "$existing" == 0 ]] || { echo "Already enrolled; --reset required"; exit 1; }
fi
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
javac -d "$tmp" backend/src/main/java/com/tecnicoexperto/auth/Totp.java scripts/MfaProvision.java
java -cp "$tmp" MfaProvision "$admin" > "$tmp/variables.sql"
if ! {
  cat "$tmp/variables.sql"
  printf '\\set mode %s\n' "$mode"
  cat <<'SQL'
\set ON_ERROR_STOP on
BEGIN;
SELECT id FROM users WHERE id=:'mfa_user'::uuid AND enabled AND role='ADMIN' FOR UPDATE;
INSERT INTO admin_mfa(user_id,version,encrypted_secret,last_used_step)
SELECT id, :'mfa_version'::uuid, :'mfa_cipher', :'mfa_step'::bigint
FROM users WHERE id=:'mfa_user'::uuid AND enabled AND role='ADMIN'
ON CONFLICT (user_id) DO UPDATE SET version=excluded.version,
    encrypted_secret=excluded.encrypted_secret, last_used_step=excluded.last_used_step,
    enrolled_at=now()
WHERE :'mode'='reset'
RETURNING user_id AS enrolled_user
\gset
UPDATE refresh_tokens SET revoked_at=now()
WHERE user_id=:'enrolled_user'::uuid AND revoked_at IS NULL;
INSERT INTO security_audit_events(request_id,action,resource_id,http_status)
VALUES(gen_random_uuid(), CASE WHEN :'mode'='reset' THEN 'MFA_RESET' ELSE 'MFA_ENROLL' END, :'enrolled_user', 200);
COMMIT;
SQL
} | "${compose[@]}" exec -T postgres sh -ec 'psql -X -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >/dev/null 2>&1; then
  echo "MFA provisioning failed; no successful enrollment confirmed." >&2
  exit 1
fi
echo "MFA registered; previous sessions revoked. Use the next code for login."
