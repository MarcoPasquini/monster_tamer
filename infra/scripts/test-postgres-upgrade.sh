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

for command in docker openssl python3; do
    command -v "$command" >/dev/null 2>&1 || { echo "Required command not found: $command" >&2; exit 1; }
done

# Verify compose.yaml wires postgres-entrypoint.sh, non-root user, TLS secrets, JDBC TLS URLs, and health dependencies.
docker compose -f "$ROOT_DIR/compose.yaml" config --format json | python3 -c '
import json, sys
cfg = json.load(sys.stdin)
pg = cfg["services"]["postgres"]
assert "/infra/postgres/postgres-entrypoint.sh" in pg.get("entrypoint", []), pg.get("entrypoint")
pg_user = pg.get("user")
assert pg_user == "70:70", f"postgres must run as non-root 70:70, got {pg_user}"
hc_test = " ".join(pg.get("healthcheck", {}).get("test", []))
assert "/tmp/postgres-provisioned" in hc_test, hc_test
assert "PGSSLMODE=verify-full" in hc_test, hc_test
pg_secrets = {s["source"] if isinstance(s, dict) else s for s in pg.get("secrets", [])}
expected_secrets = {
    "postgres_admin_password",
    "postgres_tls_cert",
    "postgres_tls_key",
    "keycloak_db_password",
    "profile_db_password",
    "catalog_db_password",
    "collection_db_password",
    "encounter_db_password",
    "economy_db_password",
    "history_db_password",
}
assert expected_secrets.issubset(pg_secrets), f"Missing postgres secrets: {expected_secrets - pg_secrets}"
for svc in ("keycloak", "player-profile", "monster-catalog", "collection-team", "encounter", "economy-progression", "encounter-history"):
    svc_cfg = cfg["services"][svc]
    dep = svc_cfg.get("depends_on", {}).get("postgres", {})
    assert dep.get("condition") == "service_healthy", f"{svc} must wait for healthy postgres"
    svc_secrets = {s["source"] if isinstance(s, dict) else s for s in svc_cfg.get("secrets", [])}
    assert "postgres_tls_cert" in svc_secrets, f"{svc} must mount postgres_tls_cert"
    env = svc_cfg.get("environment", {})
    jdbc_url = env.get("KC_DB_URL") if svc == "keycloak" else env.get("QUARKUS_DATASOURCE_JDBC_URL")
    assert jdbc_url and "sslmode=verify-full" in jdbc_url and "sslrootcert=/run/secrets/postgres_tls_cert.pem" in jdbc_url, (svc, jdbc_url)
'

mkdir -p "$TEMP_DIR/secrets"
chmod 755 "$TEMP_DIR/secrets"
secret_names=(
    postgres_admin_password
    keycloak_db_password
    profile_db_password
    catalog_db_password
    collection_db_password
    encounter_db_password
    economy_db_password
    history_db_password
)
for secret_name in "${secret_names[@]}"; do
    openssl rand -hex 32 > "$TEMP_DIR/secrets/$secret_name"
    chmod 0444 "$TEMP_DIR/secrets/$secret_name"
done

openssl req -x509 -newkey rsa:3072 -nodes -days 3650 \
    -keyout "$TEMP_DIR/secrets/postgres_tls_key.pem" \
    -out "$TEMP_DIR/secrets/postgres_tls_cert.pem" \
    -subj "/CN=postgres" \
    -addext "subjectAltName=DNS:postgres,DNS:localhost,IP:127.0.0.1" >/dev/null 2>&1
chmod 0444 "$TEMP_DIR/secrets/postgres_tls_key.pem" "$TEMP_DIR/secrets/postgres_tls_cert.pem"

start_postgres() {
    local -a entrypoint_args=()
    local -a container_command=()
    local -a extra_run_args=()
    if [[ "${1:-}" == "current" ]]; then
        entrypoint_args=(--entrypoint /usr/bin/env)
        container_command=(bash /infra/postgres/postgres-entrypoint.sh)
        extra_run_args=(--user 70:70 --add-host postgres:127.0.0.1)
    else
        entrypoint_args=(--entrypoint /usr/local/bin/docker-entrypoint.sh)
        container_command=(postgres)
    fi

    docker run --detach \
        --name "$CONTAINER_NAME" \
        "${extra_run_args[@]}" \
        --volume "$VOLUME_NAME:/var/lib/postgresql" \
        --volume "$ROOT_DIR/infra/postgres:/infra/postgres:ro" \
        --volume "$TEMP_DIR/secrets:/run/secrets:ro" \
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
    local ssl_mode="${2:-}"
    docker exec "$CONTAINER_NAME" bash -c '
        PGPASSWORD="$(cat /run/secrets/postgres_admin_password)"
        export PGPASSWORD
        if [[ -n "$2" ]]; then
            export PGSSLMODE="$2"
        elif [[ -r /tmp/postgres-tls/server.crt ]]; then
            export PGSSLMODE=verify-full
        else
            export PGSSLMODE=prefer
        fi
        if [[ -r /tmp/postgres-tls/server.crt ]]; then
            export PGSSLROOTCERT=/tmp/postgres-tls/server.crt
        fi
        psql -h 127.0.0.1 -U postgres -d monster_tamer --tuples-only --no-align --command "$1"
    ' _ "$1" "$ssl_mode"
}

assert_role_login() {
    local role="$1"
    local password="$2"
    local expected_schema="$3"
    local pg_ip
    pg_ip="$(docker exec "$CONTAINER_NAME" sh -c 'hostname -i | awk "{print \$1}"')"
    local result
    result="$(docker exec --env PGPASSWORD="$password" --env PGSSLMODE="verify-full" --env PGSSLROOTCERT="/run/secrets/postgres_tls_cert.pem" "$CONTAINER_NAME" \
        psql -v ON_ERROR_STOP=1 -At -h postgres -U "$role" -d monster_tamer \
        -c "SELECT current_user || ':' || current_schema() || ':' || (SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid());")"
    [[ "$result" == "$role:$expected_schema:true" ]] || {
        echo "Role '$role' TLS verify-full login check failed: got '$result', expected '$role:$expected_schema:true'" >&2
        exit 1
    }
    local remote_result
    remote_result="$(docker exec --env PGPASSWORD="$password" --env PGSSLMODE="verify-ca" --env PGSSLROOTCERT="/run/secrets/postgres_tls_cert.pem" "$CONTAINER_NAME" \
        psql -v ON_ERROR_STOP=1 -At -h "$pg_ip" -U "$role" -d monster_tamer \
        -c "SELECT current_user || ':' || current_schema() || ':' || (SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid());")"
    [[ "$remote_result" == "$role:$expected_schema:true" ]] || {
        echo "Role '$role' remote TLS login check failed: got '$remote_result', expected '$role:$expected_schema:true'" >&2
        exit 1
    }
    if docker exec --env PGPASSWORD="$password" --env PGSSLMODE="disable" "$CONTAINER_NAME" \
        psql -v ON_ERROR_STOP=1 -At -h "$pg_ip" -U "$role" -d monster_tamer -c "SELECT 1;" >/dev/null 2>&1; then
        echo "Plaintext TCP connection for role '$role' was unexpectedly accepted!" >&2
        exit 1
    fi
}

assert_no_secrets_in_logs() {
    local logs
    logs="$(docker logs "$CONTAINER_NAME" 2>&1)"
    local secret_val
    for secret_val in "$@"; do
        if grep -Fq "$secret_val" <<< "$logs"; then
            echo "Secret password leaked in PostgreSQL container logs!" >&2
            exit 1
        fi
    done
}

admin_pw="$(cat "$TEMP_DIR/secrets/postgres_admin_password")"
keycloak_pw="$(cat "$TEMP_DIR/secrets/keycloak_db_password")"
profile_pw="$(cat "$TEMP_DIR/secrets/profile_db_password")"
catalog_pw="$(cat "$TEMP_DIR/secrets/catalog_db_password")"
collection_pw="$(cat "$TEMP_DIR/secrets/collection_db_password")"
encounter_pw="$(cat "$TEMP_DIR/secrets/encounter_db_password")"
economy_pw="$(cat "$TEMP_DIR/secrets/economy_db_password")"
history_pw="$(cat "$TEMP_DIR/secrets/history_db_password")"

# Initialize a persistent volume with only the roles/schemas available before Collection, Encounter, Economy & History.
start_postgres
wait_for_postgres
docker exec --env PGHOST=127.0.0.1 "$CONTAINER_NAME" bash /infra/postgres/00-create-keycloak.sh
docker exec --env PGHOST=127.0.0.1 "$CONTAINER_NAME" bash /infra/postgres/02-create-monster-catalog.sh
[[ "$(query_scalar "SELECT count(*) FROM pg_roles WHERE rolname IN ('player_profile', 'collection_team', 'encounter', 'economy_progression', 'encounter_history')")" == "0" ]]
[[ "$(query_scalar "SELECT count(*) FROM information_schema.schemata WHERE schema_name IN ('player_profile', 'collection_team', 'encounter', 'economy_progression', 'encounter_history')")" == "0" ]]
query_scalar "CREATE TABLE monster_catalog.upgrade_sentinel (marker text NOT NULL); INSERT INTO monster_catalog.upgrade_sentinel VALUES ('pre-upgrade-preserved');" >/dev/null
docker stop "$CONTAINER_NAME" >/dev/null
docker rm "$CONTAINER_NAME" >/dev/null

# Reuse that volume through the current entrypoint, as an upgraded deployment does.
start_postgres current
wait_for_provisioning
[[ "$(query_scalar "SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid();" verify-full)" == "t" ]] || {
    echo "PostgreSQL admin TLS verify-full check failed" >&2
    exit 1
}
if docker exec "$CONTAINER_NAME" bash -c \
    'PGPASSWORD="$(cat /run/secrets/postgres_admin_password)" PGSSLMODE=disable psql -h 127.0.0.1 -U postgres -d monster_tamer -c "SELECT 1;"' >/dev/null 2>&1; then
    echo "PostgreSQL unexpectedly accepted a plaintext 127.0.0.1 TCP connection!" >&2
    exit 1
fi
[[ "$(query_scalar "SELECT count(*) FROM pg_roles WHERE rolname IN ('keycloak', 'player_profile', 'monster_catalog', 'collection_team', 'encounter', 'economy_progression', 'encounter_history')" verify-full)" == "7" ]]
[[ "$(query_scalar "SELECT count(*) FROM information_schema.schemata WHERE schema_name IN ('keycloak', 'player_profile', 'monster_catalog', 'collection_team', 'encounter', 'economy_progression', 'encounter_history')" verify-full)" == "7" ]]
ownership_count="$(query_scalar "
SELECT count(*)
FROM pg_namespace n
JOIN pg_roles r ON r.oid = n.nspowner
WHERE (n.nspname = 'keycloak' AND r.rolname = 'keycloak')
   OR (n.nspname = 'player_profile' AND r.rolname = 'player_profile')
   OR (n.nspname = 'monster_catalog' AND r.rolname = 'monster_catalog')
   OR (n.nspname = 'collection_team' AND r.rolname = 'collection_team')
   OR (n.nspname = 'encounter' AND r.rolname = 'encounter')
   OR (n.nspname = 'economy_progression' AND r.rolname = 'economy_progression')
   OR (n.nspname = 'encounter_history' AND r.rolname = 'encounter_history');
")"
[[ "$ownership_count" == "7" ]] || { echo "Schema ownership check failed: expected 7, got $ownership_count" >&2; exit 1; }
[[ "$(query_scalar "SELECT marker FROM monster_catalog.upgrade_sentinel;")" == "pre-upgrade-preserved" ]]

assert_role_login keycloak "$keycloak_pw" keycloak
assert_role_login player_profile "$profile_pw" player_profile
assert_role_login monster_catalog "$catalog_pw" monster_catalog
assert_role_login collection_team "$collection_pw" collection_team
assert_role_login encounter "$encounter_pw" encounter
assert_role_login economy_progression "$economy_pw" economy_progression
assert_role_login encounter_history "$history_pw" encounter_history
assert_no_secrets_in_logs "$admin_pw" "$keycloak_pw" "$profile_pw" "$catalog_pw" "$collection_pw" "$encounter_pw" "$economy_pw" "$history_pw"

# A second administrative pass must preserve the existing installation without errors.
docker exec --env PGHOST=127.0.0.1 "$CONTAINER_NAME" bash /infra/postgres/provision-roles.sh
[[ "$(query_scalar "SELECT count(*) FROM pg_roles WHERE rolname IN ('keycloak', 'player_profile', 'monster_catalog', 'collection_team', 'encounter', 'economy_progression', 'encounter_history')")" == "7" ]]
[[ "$(query_scalar "SELECT count(*) FROM information_schema.schemata WHERE schema_name IN ('keycloak', 'player_profile', 'monster_catalog', 'collection_team', 'encounter', 'economy_progression', 'encounter_history')")" == "7" ]]
[[ "$(query_scalar "SELECT marker FROM monster_catalog.upgrade_sentinel;")" == "pre-upgrade-preserved" ]]

# Password rotation with special characters must converge without leaking secrets.
rotated_pw="rot'\$%\\$(openssl rand -hex 12)"
chmod 0644 "$TEMP_DIR/secrets/collection_db_password"
printf '%s\n' "$rotated_pw" > "$TEMP_DIR/secrets/collection_db_password"
chmod 0444 "$TEMP_DIR/secrets/collection_db_password"

docker exec --env PGHOST=127.0.0.1 "$CONTAINER_NAME" bash /infra/postgres/provision-roles.sh
assert_role_login collection_team "$rotated_pw" collection_team
pg_ip="$(docker exec "$CONTAINER_NAME" sh -c 'hostname -i | awk "{print \$1}"')"
if docker exec --env PGPASSWORD="$collection_pw" --env PGSSLMODE="verify-ca" --env PGSSLROOTCERT="/run/secrets/postgres_tls_cert.pem" "$CONTAINER_NAME" \
    psql -v ON_ERROR_STOP=1 -At -h "$pg_ip" -U collection_team -d monster_tamer -c "SELECT 1;" >/dev/null 2>&1; then
    echo "Old collection_team password still worked after password rotation!" >&2
    exit 1
fi
assert_no_secrets_in_logs "$admin_pw" "$keycloak_pw" "$profile_pw" "$catalog_pw" "$collection_pw" "$encounter_pw" "$economy_pw" "$history_pw" "$rotated_pw"

echo "PostgreSQL existing-volume provisioning, idempotency, and password-rotation test passed"
