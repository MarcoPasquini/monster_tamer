#!/usr/bin/env bash
set -euo pipefail

catalog_password="$(cat /run/secrets/catalog_db_password)"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v role_name="monster_catalog" \
    -v schema_name="monster_catalog" \
    -v role_password="$catalog_password" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'role_name', :'role_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'role_name')
\gexec

SELECT format('CREATE SCHEMA IF NOT EXISTS %I AUTHORIZATION %I', :'schema_name', :'role_name')
\gexec

SELECT format('ALTER ROLE %I SET search_path TO %I', :'role_name', :'schema_name')
\gexec
SQL
