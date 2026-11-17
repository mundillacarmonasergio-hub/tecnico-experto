#!/usr/bin/env bash
set -euo pipefail

BASE="http://localhost:8080/api/auth/browser"
JAR="$(mktemp)"
chmod 600 "$JAR"
trap 'rm -f "$JAR"; unset PW' EXIT

printf 'Contraseña del usuario admin: '
IFS= read -rs PW
printf '\n'

csrf() {
  curl -fsS -b "$JAR" -c "$JAR" "$BASE/csrf" \
    | python3 -c 'import json,sys; print(json.load(sys.stdin)["token"])'
}

expect() {
  local actual="$1" expected="$2" what="$3"
  printf '%s: HTTP %s (esperado %s)\n' "$what" "$actual" "$expected"
  if [[ "$actual" != "$expected" ]]; then
    printf 'FALLO: %s\n' "$what" >&2
    exit 1
  fi
}

CSRF="$(csrf)"
BODY="$(PW="$PW" python3 -c 'import os,json; print(json.dumps({"username":"admin","password":os.environ["PW"]}))')"
unset PW

LOGIN_STATUS="$(curl -sS -o /dev/null -w '%{http_code}' -b "$JAR" -c "$JAR" \
  -X POST "$BASE/login" -H 'Content-Type: application/json' \
  -H "X-XSRF-TOKEN: $CSRF" --data-binary "$BODY")"
unset BODY
expect "$LOGIN_STATUS" 200 'Login'

WITHOUT_CSRF="$(curl -sS -o /dev/null -w '%{http_code}' -b "$JAR" -c "$JAR" \
  -X POST "$BASE/refresh" -H 'Content-Type: application/json' --data '{}')"
expect "$WITHOUT_CSRF" 403 'Refresh sin CSRF'

CSRF="$(csrf)"
REFRESH_STATUS="$(curl -sS -o /dev/null -w '%{http_code}' -b "$JAR" -c "$JAR" \
  -X POST "$BASE/refresh" -H 'Content-Type: application/json' \
  -H "X-XSRF-TOKEN: $CSRF" --data '{}')"
expect "$REFRESH_STATUS" 200 'Refresh con CSRF'

CSRF="$(csrf)"
LOGOUT_STATUS="$(curl -sS -o /dev/null -w '%{http_code}' -b "$JAR" -c "$JAR" \
  -X POST "$BASE/logout" -H 'Content-Type: application/json' \
  -H "X-XSRF-TOKEN: $CSRF" --data '{}')"
expect "$LOGOUT_STATUS" 204 'Logout'

CSRF="$(csrf)"
AFTER_LOGOUT="$(curl -sS -o /dev/null -w '%{http_code}' -b "$JAR" -c "$JAR" \
  -X POST "$BASE/refresh" -H 'Content-Type: application/json' \
  -H "X-XSRF-TOKEN: $CSRF" --data '{}')"
expect "$AFTER_LOGOUT" 401 'Refresh después del logout'

printf '\nPruebas HTTP básicas del flujo de cookies: OK\n'
