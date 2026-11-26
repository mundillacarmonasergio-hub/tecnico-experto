#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
fw_base=flyway/flyway:13.12.1@sha256:3b4fae57858ee25735230e42f426fd200144fedbe692ea7789aa3e50a7c11657
docker pull "$fw_base"
fw_user="$(docker image inspect --format '{{.Config.User}}' "$fw_base")"
fw_user="${fw_user:-0}"
[[ "$fw_user" =~ ^[a-zA-Z0-9_.:-]+$ ]]
docker build -f deploy/docker/postgres.Dockerfile -t tecnico-postgres-hardened:local deploy/docker
docker build --build-arg ORIGINAL_USER="$fw_user" -f deploy/docker/flyway.Dockerfile -t tecnico-flyway-hardened:local deploy/docker
docker run --rm --entrypoint /bin/sh tecnico-postgres-hardened:local -ec 'test ! -L /usr/local/bin/gosu; cmp /sbin/su-exec /usr/local/bin/gosu; test -s /lib/apk/db/installed'
