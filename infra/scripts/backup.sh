#!/bin/sh
# Saves the database to infra/backups/. The file holds everything in the bank: keep it private.
set -eu
cd "$(dirname "$0")/.."
mkdir -p backups
umask 077
file="backups/kanz-$(date +%Y%m%d-%H%M%S).dump"
docker compose exec -T db pg_dump -U kanz_admin -d kanz -Fc > "$file.part"
mv "$file.part" "$file"
echo "Saved infra/$file"
