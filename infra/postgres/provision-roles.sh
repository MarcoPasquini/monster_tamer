#!/usr/bin/env bash
set -euo pipefail

export PGHOST="${PGHOST:-postgres}"
export PGPORT="${PGPORT:-5432}"
export POSTGRES_USER="${POSTGRES_USER:-postgres}"
export POSTGRES_DB="${POSTGRES_DB:-monster_tamer}"
if [[ -z "${PGSSLMODE:-}" && -r /tmp/postgres-tls/server.crt ]]; then
    export PGSSLMODE="verify-full"
    export PGSSLROOTCERT="${PGSSLROOTCERT:-/tmp/postgres-tls/server.crt}"
fi
PGPASSWORD="$(cat /run/secrets/postgres_admin_password)"
export PGPASSWORD

for script in /infra/postgres/[0-9][0-9]-*.sh; do
    [[ -f "$script" ]] || continue
    bash "$script"
done
