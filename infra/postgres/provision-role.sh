#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 3 ]]; then
    echo "Usage: $0 <role_name> <schema_name> <secret_file>" >&2
    exit 1
fi

role_name="$1"
schema_name="$2"
secret_file="$3"

POSTGRES_USER="${POSTGRES_USER:-postgres}"
POSTGRES_DB="${POSTGRES_DB:-monster_tamer}"
POSTGRES_PASSWORD_FILE="${POSTGRES_PASSWORD_FILE:-/run/secrets/postgres_admin_password}"

if [[ -z "${PGPASSWORD:-}" ]]; then
    if [[ ! -r "$POSTGRES_PASSWORD_FILE" ]]; then
        echo "PostgreSQL admin password file is not readable: $POSTGRES_PASSWORD_FILE" >&2
        exit 1
    fi
    PGPASSWORD="$(cat "$POSTGRES_PASSWORD_FILE")"
    if [[ -z "$PGPASSWORD" ]]; then
        echo "PostgreSQL admin password file is empty: $POSTGRES_PASSWORD_FILE" >&2
        exit 1
    fi
    export PGPASSWORD
fi

if [[ ! -r "$secret_file" ]]; then
    echo "Secret file for role '$role_name' is not readable: $secret_file" >&2
    exit 1
fi

role_password="$(cat "$secret_file")"
if [[ -z "$role_password" ]]; then
    echo "Secret file for role '$role_name' is empty: $secret_file" >&2
    exit 1
fi

ROLE_NAME="$role_name" \
SCHEMA_NAME="$schema_name" \
ROLE_PASSWORD="$role_password" \
psql -q -X -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv role_name ROLE_NAME
\getenv schema_name SCHEMA_NAME
\getenv role_password ROLE_PASSWORD
BEGIN;
SET LOCAL app.role_name = :'role_name';
SET LOCAL app.schema_name = :'schema_name';
SET LOCAL app.role_password = :'role_password';
DO $$
DECLARE
    v_role text := current_setting('app.role_name');
    v_schema text := current_setting('app.schema_name');
    v_password text := current_setting('app.role_password');
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_role) THEN
        EXECUTE format('CREATE ROLE %I LOGIN PASSWORD %L', v_role, v_password);
    ELSE
        EXECUTE format('ALTER ROLE %I WITH LOGIN PASSWORD %L', v_role, v_password);
    END IF;

    EXECUTE format('CREATE SCHEMA IF NOT EXISTS %I AUTHORIZATION %I', v_schema, v_role);
    EXECUTE format('ALTER SCHEMA %I OWNER TO %I', v_schema, v_role);
    EXECUTE format('ALTER ROLE %I SET search_path TO %I', v_role, v_schema);
END
$$;
COMMIT;
SQL
