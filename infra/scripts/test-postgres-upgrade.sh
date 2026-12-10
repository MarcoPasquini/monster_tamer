#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
POSTGRES_IMAGE="${POSTGRES_TEST_IMAGE:-postgres:18.7-alpine}"
TEST_ID="monster-tamer-postgres-upgrade-$$"
CONTAINER_NAME="$TEST_ID"
VOLUME_NAME="$TEST_ID"
TEMP_DIR="$(mktemp -d)"

cleanup() {
    docker rm -f "$CONTAINER_NAME" >/dev/null 2>&1 || true
    docker volume rm "$VOLUME_NAME" >/dev/null 2>&1 || true
    rm -rf "$TEMP_DIR"
}
trap cleanup EXIT

for command in docker openssl; do
    command -v "$command" >/dev/null 2>&1 || { echo "Required command not found: $command" >&2; exit 1; }
done

mkdir -p "$TEMP_DIR/secrets"
chmod 700 "$TEMP_DIR/secrets"
secret_names=(
    postgres_admin_password
    iam_db_password
    catalog_db_password
    encounter_db_password
)
secret_mounts=()
for secret_name in "${secret_names[@]}"; do
    openssl rand -hex 32 > "$TEMP_DIR/secrets/$secret_name"
    secret_mounts+=(--volume "$TEMP_DIR/secrets/$secret_name:/run/secrets/$secret_name:ro")
done

start_postgres() {
    local -a entrypoint_args=()
    local -a container_command=()
    if [[ "${1:-}" == "current" ]]; then
        entrypoint_args=(--entrypoint /usr/bin/env)
        container_command=(bash /infra/postgres/postgres-entrypoint.sh)
    else
        entrypoint_args=(--entrypoint /usr/local/bin/docker-entrypoint.sh)
        container_command=(postgres)
    fi

    docker run --detach \
        --name "$CONTAINER_NAME" \
        --volume "$VOLUME_NAME:/var/lib/postgresql" \
        --volume "$ROOT_DIR/infra/postgres:/infra/postgres:ro" \
        "${secret_mounts[@]}" \
        --env POSTGRES_DB=monster_tamer \
        --env POSTGRES_USER=postgres \
        --env POSTGRES_PASSWORD_FILE=/run/secrets/postgres_admin_password \
        "${entrypoint_args[@]}" \
        "$POSTGRES_IMAGE" \
        "${container_command[@]}" >/dev/null
}

wait_for_postgres() {
    for _ in {1..60}; do
        if docker exec "$CONTAINER_NAME" pg_isready -h 127.0.0.1 -U postgres -d monster_tamer >/dev/null 2>&1; then
            return
        fi
        sleep 1
    done
    echo "PostgreSQL did not become ready during the upgrade test" >&2
    return 1
}

wait_for_provisioning() {
    for _ in {1..60}; do
        if docker exec "$CONTAINER_NAME" test -f /tmp/postgres-provisioned; then
            return
        fi
        sleep 1
    done
    echo "PostgreSQL provisioning did not complete during the upgrade test" >&2
    return 1
}

query_scalar() {
    docker exec "$CONTAINER_NAME" bash -c \
        'PGPASSWORD="$(cat /run/secrets/postgres_admin_password)" psql -h 127.0.0.1 -U postgres -d monster_tamer --tuples-only --no-align --command "$1"' \
        _ "$1"
}

# Initialize a persistent volume with only the roles/schemas available before Encounter.
start_postgres
wait_for_postgres
docker exec --env PGHOST=127.0.0.1 "$CONTAINER_NAME" bash /infra/postgres/01-create-iam.sh
docker exec --env PGHOST=127.0.0.1 "$CONTAINER_NAME" bash /infra/postgres/02-create-monster-catalog.sh
[[ "$(query_scalar "SELECT count(*) FROM pg_roles WHERE rolname = 'encounter'")" == "0" ]]
[[ "$(query_scalar "SELECT count(*) FROM information_schema.schemata WHERE schema_name = 'encounter'")" == "0" ]]
docker stop "$CONTAINER_NAME" >/dev/null
docker rm "$CONTAINER_NAME" >/dev/null

# Reuse that volume through the current entrypoint, as an upgraded deployment does.
start_postgres current
wait_for_provisioning
[[ "$(query_scalar "SELECT count(*) FROM pg_roles WHERE rolname IN ('iam', 'monster_catalog', 'encounter')")" == "3" ]]
[[ "$(query_scalar "SELECT count(*) FROM information_schema.schemata WHERE schema_name IN ('iam', 'monster_catalog', 'encounter')")" == "3" ]]
docker exec "$CONTAINER_NAME" bash -c \
    'PGPASSWORD="$(cat /run/secrets/encounter_db_password)" psql -h 127.0.0.1 -U encounter -d monster_tamer --command "SELECT 1" >/dev/null'

# A second administrative pass must preserve the existing installation without errors.
docker exec --env PGHOST=127.0.0.1 "$CONTAINER_NAME" bash /infra/postgres/provision-roles.sh
[[ "$(query_scalar "SELECT count(*) FROM pg_roles WHERE rolname IN ('iam', 'monster_catalog', 'encounter')")" == "3" ]]
[[ "$(query_scalar "SELECT count(*) FROM information_schema.schemata WHERE schema_name IN ('iam', 'monster_catalog', 'encounter')")" == "3" ]]

echo "PostgreSQL existing-volume provisioning test passed"
