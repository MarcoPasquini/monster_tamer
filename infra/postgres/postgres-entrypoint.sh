#!/usr/bin/env bash
set -euo pipefail

READY_MARKER="/tmp/postgres-provisioned"
TLS_DIR="/tmp/postgres-tls"
TLS_CERT="$TLS_DIR/server.crt"
TLS_KEY="$TLS_DIR/server.key"
HBA_FILE="$TLS_DIR/pg_hba.conf"

rm -f "$READY_MARKER"

if [[ ! -r /run/secrets/postgres_tls_cert.pem || ! -r /run/secrets/postgres_tls_key.pem ]]; then
    echo "PostgreSQL TLS secrets are missing or unreadable" >&2
    exit 1
fi

mkdir -p "$TLS_DIR"
cp /run/secrets/postgres_tls_cert.pem "$TLS_CERT"
cp /run/secrets/postgres_tls_key.pem "$TLS_KEY"
chmod 0644 "$TLS_CERT"
chmod 0600 "$TLS_KEY"

cat > "$HBA_FILE" <<'HBA'
# Local Unix socket connections (required for initdb/bootstrap inside the container)
local   all             all                                     peer
# Loopback and Docker network TCP connections require TLS + SCRAM-SHA-256
hostssl all             all             127.0.0.1/32            scram-sha-256
hostssl all             all             ::1/128                 scram-sha-256
hostssl all             all             0.0.0.0/0               scram-sha-256
hostssl all             all             ::/0                    scram-sha-256
HBA
chmod 0644 "$HBA_FILE"

if [[ "$(id -u)" == "0" ]]; then
    chown -R 70:70 "$TLS_DIR"
fi

docker-entrypoint.sh postgres \
    -c ssl=on \
    -c "ssl_cert_file=$TLS_CERT" \
    -c "ssl_key_file=$TLS_KEY" \
    -c "hba_file=$HBA_FILE" \
    "$@" &
pg_pid=$!

forward_signal() {
    kill -TERM "$pg_pid" 2>/dev/null || true
    wait "$pg_pid" 2>/dev/null || true
}
trap forward_signal TERM INT

while ! PGSSLMODE="verify-full" PGSSLROOTCERT="$TLS_CERT" \
    pg_isready -h 127.0.0.1 -p 5432 -U "${POSTGRES_USER:-postgres}" -d "${POSTGRES_DB:-monster_tamer}" >/dev/null 2>&1; do
    if ! kill -0 "$pg_pid" 2>/dev/null; then
        wait "$pg_pid"
        exit $?
    fi
    sleep 0.5
done

if ! PGHOST="127.0.0.1" PGPORT="5432" PGSSLMODE="verify-full" PGSSLROOTCERT="$TLS_CERT" \
    bash /infra/postgres/provision-roles.sh; then
    echo "PostgreSQL role/schema provisioning failed" >&2
    kill -TERM "$pg_pid" 2>/dev/null || true
    wait "$pg_pid" 2>/dev/null || true
    exit 1
fi

touch "$READY_MARKER"
wait "$pg_pid"
