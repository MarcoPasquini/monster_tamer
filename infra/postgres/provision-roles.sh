#!/usr/bin/env bash
set -euo pipefail

export PGHOST="${PGHOST:-postgres}"
export PGPORT="${PGPORT:-5432}"
export POSTGRES_USER="${POSTGRES_USER:-postgres}"
export POSTGRES_DB="${POSTGRES_DB:-monster_tamer}"
PGPASSWORD="$(cat /run/secrets/postgres_admin_password)"
export PGPASSWORD

for script in /infra/postgres/[0-9][0-9]-*.sh; do
    [[ -f "$script" ]] || continue
    bash "$script"
done
