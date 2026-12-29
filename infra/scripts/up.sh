#!/bin/sh
# Builds the server and starts everything. Kanz answers at http://localhost:8080, the inbox at http://localhost:8025.
set -eu
cd "$(dirname "$0")/../.."
sh infra/scripts/setup.sh
./gradlew :server:installDist --quiet
docker compose -f infra/docker-compose.yml up -d --build --wait db server mail
docker compose -f infra/docker-compose.yml ps
