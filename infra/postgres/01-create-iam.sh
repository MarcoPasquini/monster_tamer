#!/usr/bin/env bash
set -euo pipefail

iam_password="$(cat /run/secrets/iam_db_password)"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" -v iam_password="$iam_password" <<'SQL'
CREATE ROLE iam LOGIN PASSWORD :'iam_password';
CREATE SCHEMA iam AUTHORIZATION iam;
ALTER ROLE iam SET search_path TO iam;
SQL
