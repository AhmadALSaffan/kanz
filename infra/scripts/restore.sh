#!/bin/sh
# Puts a backup back: sh infra/scripts/restore.sh backups/kanz-....dump
# REPLACES everything in the database, so it asks first and saves the current state.
set -eu
cd "$(dirname "$0")/.."
file="${1:?Give the backup file, for example backups/kanz-20270101-120000.dump}"
[ -f "$file" ] || { echo "No such file: infra/$file"; exit 1; }
if [ "${2:-}" != "--yes" ]; then printf 'This replaces the whole database. Type "replace" to go on: '; read -r answer; [ "$answer" = "replace" ] || exit 1; fi
sh scripts/backup.sh
docker compose stop server
docker compose exec -T db pg_restore -U kanz_admin -d kanz --clean --if-exists --single-transaction < "$file"
docker compose start server
echo "Restored $file"
