#!/bin/sh
# Creates infra/.env with strong random values. Does nothing if the file already exists.
set -eu
cd "$(dirname "$0")/.."
if [ -f .env ]; then echo "infra/.env already exists, nothing changed."; exit 0; fi
random() { openssl rand -hex 32; }
umask 077
sed -e "s/^DB_ADMIN_PASSWORD=$/DB_ADMIN_PASSWORD=$(random)/" -e "s/^DB_PASSWORD=$/DB_PASSWORD=$(random)/" -e "s/^KANZ_SECRET=$/KANZ_SECRET=$(random)/" .env.example > .env
echo "Created infra/.env"
