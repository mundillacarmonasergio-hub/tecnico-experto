#!/usr/bin/env bash
# Online logical backups; never starts, stops or deletes source containers/volumes.
set -euo pipefail
set +x
umask 077
cd "$(dirname "$0")/.."
[[ $# == 1 && ( "$1" == --all || "$1" == --operational ) ]] || { echo "Usage: bash scripts/backup-databases.sh --all|--operational"; exit 2; }
command -v age >/dev/null || { echo "Install age first"; exit 1; }
: "${BACKUP_RECIPIENT:?Set BACKUP_RECIPIENT to an age public recipient}"
[[ "$BACKUP_RECIPIENT" =~ ^age1[0-9a-z]+$ ]] || { echo "Expected native age public recipient"; exit 1; }
project="${BACKUP_PROJECT:-tecnico-experto}"
[[ "$project" =~ ^[a-z0-9][a-z0-9_-]*$ ]] || exit 2
# Select only running containers with the exact Compose project/service labels.
get_container() {
    local id
    id="$(docker ps --filter "label=com.docker.compose.project=$project" --filter "label=com.docker.compose.service=$1" --format '{{.ID}}')"
    [[ "$id" =~ ^[0-9a-f]{12,64}$ ]] || { echo "Expected exactly one running $1 container" >&2; return 1; }
    printf '%s\n' "$id"
}
pg="$(get_container postgres)"
dw=""
if [[ "$1" == --all ]]; then dw="$(get_container warehouse)"; fi
root="${BACKUP_ROOT:-$PWD/data/db-backups}"
mkdir -p "$root"
[[ ! -L "$root" && -d "$root" ]] || exit 1
chmod 700 "$root"
stage="$(mktemp -d "$root/.pending.XXXXXXXX")"
trap 'if [[ -n "$stage" && -d "$stage" ]]; then rm -rf -- "$stage"; fi' EXIT
backup() {
    local id="$1" name="$2"
    # Stream custom-format snapshot directly into authenticated age encryption.
    # Neither the plaintext dump nor a DB password is written to disk by this script.
    docker exec "$id" sh -ec 'pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' |
        age -r "$BACKUP_RECIPIENT" -o "$stage/$name.dump.age"
    [[ -s "$stage/$name.dump.age" ]]
}
backup "$pg" operational
if [[ -n "$dw" ]]; then backup "$dw" warehouse; fi
# Manifest deliberately contains no credentials, usernames or business data.
(
    cd "$stage"
    printf 'format=tecnico-backup-v1\ncreated_utc=%s\n' "$(date -u +%FT%TZ)" > manifest.txt
    printf 'scope=%s\n' "$1" >> manifest.txt
    if command -v sha256sum >/dev/null; then
        sha256sum ./*.dump.age > SHA256SUMS
    else
        shasum -a 256 ./*.dump.age > SHA256SUMS
    fi
)
name="backup-$(date -u +%Y%m%dT%H%M%SZ)-${stage##*.}"
final="$root/$name"
[[ ! -e "$final" ]] || exit 1
mv "$stage" "$final"
stage=""
printf 'Encrypted backup: %s\n' "$final"
