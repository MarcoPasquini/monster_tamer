#!/usr/bin/env bash
set -euo pipefail

encounter_password="$(cat /run/secrets/encounter_db_password)"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v role_name="encounter" \
    -v schema_name="encounter" \
    -v role_password="$encounter_password" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'role_name', :'role_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'role_name')
\gexec

SELECT format('CREATE SCHEMA IF NOT EXISTS %I AUTHORIZATION %I', :'schema_name', :'role_name')
\gexec

SELECT format('ALTER ROLE %I SET search_path TO %I', :'role_name', :'schema_name')
\gexec
SQL
