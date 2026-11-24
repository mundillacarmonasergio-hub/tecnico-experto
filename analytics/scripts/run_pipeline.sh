#!/usr/bin/env bash
set -euo pipefail
set +x
cd "$(dirname "$0")/.."

if [[ ! -f ../.env ]]; then
  echo "ERROR: falta el .env de la raíz del proyecto" >&2
  exit 1
fi

set -a
# shellcheck disable=SC1091
source ../.env
set +a

python -m pytest -q
python -m etl.sync
dbt build --profiles-dir . --project-dir .
echo "OK: snapshot Raw, Staging, Marts y tests dbt completados"
