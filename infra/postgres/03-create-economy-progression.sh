#!/usr/bin/env bash
set -euo pipefail

economy_password="$(cat /run/secrets/economy_db_password)"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" -v economy_password="$economy_password" <<'SQL'
SELECT format('CREATE ROLE economy_progression LOGIN PASSWORD %L', :'economy_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'economy_progression')
\gexec
ALTER ROLE economy_progression LOGIN PASSWORD :'economy_password';
CREATE SCHEMA IF NOT EXISTS economy_progression AUTHORIZATION economy_progression;
ALTER SCHEMA economy_progression OWNER TO economy_progression;
ALTER ROLE economy_progression SET search_path TO economy_progression;
SQL
