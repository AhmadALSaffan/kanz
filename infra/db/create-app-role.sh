#!/bin/sh
# Runs once, when the database is first created. Table permissions are set by the migrations.
set -eu
psql -v ON_ERROR_STOP=1 -v password="$KANZ_APP_PASSWORD" -U "$POSTGRES_USER" -d "$POSTGRES_DB" <<'SQL'
create role kanz_app login password :'password' nosuperuser nocreatedb nocreaterole connection limit 20;
revoke all on database kanz from public;
grant connect on database kanz to kanz_app;
revoke create on schema public from public;
SQL
