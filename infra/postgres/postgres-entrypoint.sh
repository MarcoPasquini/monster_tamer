#!/usr/bin/env bash
set -euo pipefail

READY_MARKER="/tmp/postgres-provisioned"
rm -f "$READY_MARKER"

docker-entrypoint.sh postgres "$@" &
pg_pid=$!

forward_signal() {
    kill -TERM "$pg_pid" 2>/dev/null || true
    wait "$pg_pid" 2>/dev/null || true
}
trap forward_signal TERM INT

while ! pg_isready -h 127.0.0.1 -p 5432 -U "${POSTGRES_USER:-postgres}" -d "${POSTGRES_DB:-monster_tamer}" >/dev/null 2>&1; do
    if ! kill -0 "$pg_pid" 2>/dev/null; then
        wait "$pg_pid"
        exit $?
    fi
    sleep 0.5
done

if ! PGHOST="127.0.0.1" PGPORT="5432" bash /infra/postgres/provision-roles.sh; then
    echo "PostgreSQL role/schema provisioning failed" >&2
    kill -TERM "$pg_pid" 2>/dev/null || true
    wait "$pg_pid" 2>/dev/null || true
    exit 1
fi

touch "$READY_MARKER"
wait "$pg_pid"
