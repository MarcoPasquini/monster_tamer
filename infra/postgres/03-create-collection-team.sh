#!/usr/bin/env bash
set -euo pipefail

collection_password="$(cat /run/secrets/collection_db_password)"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" -v collection_password="$collection_password" <<'SQL'
CREATE ROLE collection_team LOGIN PASSWORD :'collection_password';
CREATE SCHEMA collection_team AUTHORIZATION collection_team;
ALTER ROLE collection_team SET search_path TO collection_team;
SQL
