#!/usr/bin/env bash
# Verificación local del paso 8F. No guarda credenciales ni JWT en archivos.
set -euo pipefail
set +x  # Evitar trazas de comandos con contraseñas.

base_url="${BACKEND_BASE_URL:-http://127.0.0.1:8080}"
machine_uid="${1:-PRENSA-03}"

read -r -p "Usuario de Técnico Experto: " login_user
read -r -s -p "Contraseña: " login_pass
printf '\n'

login_json="$(LOGIN_USER="$login_user" LOGIN_PASS="$login_pass" python3 -c \
  'import json,os;print(json.dumps({"username":os.environ["LOGIN_USER"],"password":os.environ["LOGIN_PASS"]}))')"
unset login_pass login_user

printf 'Iniciando sesión en Spring Boot...\n'
access_token="$(curl --fail-with-body -sS -X POST \
  "$base_url/api/auth/login" \
  -H 'Content-Type: application/json' \
  -d "$login_json" | python3 -c \
  'import json,sys;print(json.load(sys.stdin)["accessToken"])')"
unset login_json

printf 'Buscando documentación asociada a %s...\n' "$machine_uid"
curl --fail-with-body -sS -X POST \
  "$base_url/api/machines/$machine_uid/knowledge/search" \
  -H "Authorization: Bearer $access_token" \
  -H 'Content-Type: application/json' \
  -d '{"query":"¿Qué identificador ficticio aparece en la segunda página?","topK":5}' \
  | python3 -m json.tool
unset access_token
