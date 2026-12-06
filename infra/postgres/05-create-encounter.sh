#!/usr/bin/env bash
set -euo pipefail

encounter_password="$(cat /run/secrets/encounter_db_password)"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" -v encounter_password="$encounter_password" <<'SQL'
CREATE ROLE encounter LOGIN PASSWORD :'encounter_password';
CREATE SCHEMA encounter AUTHORIZATION encounter;
ALTER ROLE encounter SET search_path TO encounter;
SQL
