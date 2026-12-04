#!/usr/bin/env bash
set -euo pipefail

catalog_password="$(cat /run/secrets/catalog_db_password)"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" -v catalog_password="$catalog_password" <<'SQL'
CREATE ROLE monster_catalog LOGIN PASSWORD :'catalog_password';
CREATE SCHEMA monster_catalog AUTHORIZATION monster_catalog;
ALTER ROLE monster_catalog SET search_path TO monster_catalog;
SQL
