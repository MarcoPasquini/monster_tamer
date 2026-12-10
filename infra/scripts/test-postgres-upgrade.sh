#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
PROJECT_NAME="monster-tamer-pg-upgrade-$$"
TEMP_DIR="$(mktemp -d)"
PRE_PR_COMPOSE="$TEMP_DIR/pre-pr.yaml"
UPGRADE_OVERRIDE="$TEMP_DIR/upgrade-override.yaml"
SECRETS_COPY="$TEMP_DIR/secrets"

cleanup() {
    docker compose -p "$PROJECT_NAME" -f "$ROOT_DIR/compose.yaml" -f "$UPGRADE_OVERRIDE" down -v --remove-orphans >/dev/null 2>&1 || true
    docker compose -p "$PROJECT_NAME" -f "$PRE_PR_COMPOSE" down -v --remove-orphans >/dev/null 2>&1 || true
    rm -rf "$TEMP_DIR"
}
trap cleanup EXIT

for command in docker openssl python3; do
    command -v "$command" >/dev/null 2>&1 || { echo "Required command not found: $command" >&2; exit 1; }
done

required_secrets=(
    postgres-admin-password
    iam-db-password
    catalog-db-password
    collection-db-password
    collection-tls-keystore.p12
    collection-tls-keystore-password
    collection-tls-cert.pem
    collection-truststore.p12
    collection-truststore-password
    collection-team-client-secret
    collection-team-client-secret-hash
)

missing_secret=0
for secret in "${required_secrets[@]}"; do
    if [[ ! -f "$ROOT_DIR/.local/secrets/$secret" ]]; then
        missing_secret=1
        break
    fi
done
if [[ "$missing_secret" -eq 1 ]]; then
    "$ROOT_DIR/infra/scripts/generate-local-secrets.sh"
fi

mkdir -p "$SECRETS_COPY"
chmod 700 "$SECRETS_COPY"
cp "$ROOT_DIR/.local/secrets/"* "$SECRETS_COPY/"
chmod 0444 "$SECRETS_COPY/"*

COLLECTION_IMAGE="${COLLECTION_TEAM_IMAGE:-monster-tamer/collection-team-service}:${IMAGE_TAG:-local}"
if ! docker image inspect "$COLLECTION_IMAGE" >/dev/null 2>&1; then
    echo "Building $COLLECTION_IMAGE for upgrade test..."
    docker compose -f "$ROOT_DIR/compose.yaml" build collection-team
fi

# Verify compose.yaml wires postgres-init into all DB-backed services
docker compose -f "$ROOT_DIR/compose.yaml" config --format json | python3 -c '
import json, sys
cfg = json.load(sys.stdin)
assert "postgres-init" in cfg["services"], "postgres-init missing from compose.yaml"
assert cfg["services"]["postgres-init"].get("restart") == "no", "postgres-init must use restart: no"
assert cfg["services"]["postgres-init"]["depends_on"]["postgres"]["condition"] == "service_healthy"
for svc in ("iam", "monster-catalog", "collection-team"):
    dep = cfg["services"][svc]["depends_on"].get("postgres-init", {})
    assert dep.get("condition") == "service_completed_successfully", f"{svc} must depend on postgres-init completion"
'

cat > "$PRE_PR_COMPOSE" <<YAML
services:
  postgres:
    image: postgres:18.7-alpine
    environment:
      POSTGRES_DB: monster_tamer
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD_FILE: /run/secrets/postgres_admin_password
    volumes:
      - postgres-data:/var/lib/postgresql
      - $ROOT_DIR/infra/postgres/01-create-iam.sh:/docker-entrypoint-initdb.d/01-create-iam.sh:ro
      - $ROOT_DIR/infra/postgres/02-create-monster-catalog.sh:/docker-entrypoint-initdb.d/02-create-monster-catalog.sh:ro
    secrets:
      - postgres_admin_password
      - iam_db_password
      - catalog_db_password
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres -d monster_tamer"]
      interval: 2s
      timeout: 3s
      retries: 30
    networks: [backend]

volumes:
  postgres-data:

networks:
  backend:
    driver: bridge

secrets:
  postgres_admin_password:
    file: $SECRETS_COPY/postgres-admin-password
  iam_db_password:
    file: $SECRETS_COPY/iam-db-password
  catalog_db_password:
    file: $SECRETS_COPY/catalog-db-password
YAML

cat > "$UPGRADE_OVERRIDE" <<YAML
networks:
  backend:
    ipam: !reset null

secrets:
  postgres_admin_password:
    file: $SECRETS_COPY/postgres-admin-password
  iam_db_password:
    file: $SECRETS_COPY/iam-db-password
  catalog_db_password:
    file: $SECRETS_COPY/catalog-db-password
  collection_db_password:
    file: $SECRETS_COPY/collection-db-password
  collection_tls_keystore:
    file: $SECRETS_COPY/collection-tls-keystore.p12
  collection_tls_keystore_password:
    file: $SECRETS_COPY/collection-tls-keystore-password
  collection_tls_cert:
    file: $SECRETS_COPY/collection-tls-cert.pem
  collection_truststore:
    file: $SECRETS_COPY/collection-truststore.p12
  collection_truststore_password:
    file: $SECRETS_COPY/collection-truststore-password
  collection_team_client_secret:
    file: $SECRETS_COPY/collection-team-client-secret
  collection_team_client_secret_hash:
    file: $SECRETS_COPY/collection-team-client-secret-hash
YAML

compose_pre() {
    docker compose -p "$PROJECT_NAME" -f "$PRE_PR_COMPOSE" "$@"
}

compose_upgrade() {
    docker compose -p "$PROJECT_NAME" -f "$ROOT_DIR/compose.yaml" -f "$UPGRADE_OVERRIDE" "$@"
}

psql_admin() {
    local compose_fn="$1"
    shift
    "$compose_fn" exec -T postgres psql -v ON_ERROR_STOP=1 -At -U postgres -d monster_tamer "$@"
}

assert_role_login() {
    local role="$1"
    local password="$2"
    local expected_schema="$3"
    local result
    result="$(compose_upgrade run --rm --no-deps -T -e PGPASSWORD="$password" --entrypoint psql postgres-init \
        -v ON_ERROR_STOP=1 -At -h postgres -U "$role" -d monster_tamer -c "SELECT current_user || ':' || current_schema();")"
    [[ "$result" == "$role:$expected_schema" ]] || {
        echo "Role '$role' login/search_path check failed: got '$result', expected '$role:$expected_schema'" >&2
        exit 1
    }
}

assert_no_secrets_in_logs() {
    local logs="$1"
    shift
    local secret_val
    for secret_val in "$@"; do
        if grep -Fq "$secret_val" <<< "$logs"; then
            echo "Secret password leaked in postgres-init logs!" >&2
            exit 1
        fi
    done
}

echo "==> Phase 1: Seeding pre-PR PostgreSQL volume (01-create-iam.sh + 02-create-monster-catalog.sh only)"
compose_pre up --detach --wait postgres

pre_roles="$(psql_admin compose_pre -c "SELECT count(*) FROM pg_roles WHERE rolname IN ('iam', 'monster_catalog');")"
[[ "$pre_roles" == "2" ]] || { echo "Expected iam and monster_catalog roles in pre-PR volume, got $pre_roles" >&2; exit 1; }

pre_collection_role="$(psql_admin compose_pre -c "SELECT count(*) FROM pg_roles WHERE rolname = 'collection_team';")"
[[ "$pre_collection_role" == "0" ]] || { echo "Pre-PR volume unexpectedly has collection_team role" >&2; exit 1; }

pre_collection_schema="$(psql_admin compose_pre -c "SELECT count(*) FROM information_schema.schemata WHERE schema_name = 'collection_team';")"
[[ "$pre_collection_schema" == "0" ]] || { echo "Pre-PR volume unexpectedly has collection_team schema" >&2; exit 1; }

psql_admin compose_pre -c "CREATE TABLE iam.upgrade_sentinel (marker text NOT NULL); INSERT INTO iam.upgrade_sentinel VALUES ('pre-pr-preserved');" >/dev/null

# Stop pre-PR postgres while preserving the named postgres-data volume
compose_pre down --remove-orphans

echo "==> Phase 2: Upgrading existing volume in place via compose.yaml postgres + postgres-init"
compose_upgrade up --detach --wait postgres
compose_upgrade up --no-deps --exit-code-from postgres-init postgres-init

init_logs="$(compose_upgrade logs --no-color postgres-init)"
grep -Fq "PostgreSQL service roles and schemas provisioned successfully." <<< "$init_logs" || {
    echo "postgres-init did not log success banner" >&2
    exit 1
}

admin_pw="$(cat "$SECRETS_COPY/postgres-admin-password")"
iam_pw="$(cat "$SECRETS_COPY/iam-db-password")"
catalog_pw="$(cat "$SECRETS_COPY/catalog-db-password")"
collection_pw="$(cat "$SECRETS_COPY/collection-db-password")"
assert_no_secrets_in_logs "$init_logs" "$admin_pw" "$iam_pw" "$catalog_pw" "$collection_pw"

assert_role_login iam "$iam_pw" iam
assert_role_login monster_catalog "$catalog_pw" monster_catalog
assert_role_login collection_team "$collection_pw" collection_team

ownership_check="$(psql_admin compose_upgrade -c "
SELECT count(*)
FROM pg_namespace n
JOIN pg_roles r ON r.oid = n.nspowner
WHERE (n.nspname = 'iam' AND r.rolname = 'iam')
   OR (n.nspname = 'monster_catalog' AND r.rolname = 'monster_catalog')
   OR (n.nspname = 'collection_team' AND r.rolname = 'collection_team');
")"
[[ "$ownership_check" == "3" ]] || { echo "Schema ownership check failed: expected 3, got $ownership_check" >&2; exit 1; }

sentinel="$(psql_admin compose_upgrade -c "SELECT marker FROM iam.upgrade_sentinel;")"
[[ "$sentinel" == "pre-pr-preserved" ]] || { echo "Existing pre-PR data lost after upgrade: '$sentinel'" >&2; exit 1; }

echo "==> Phase 3: Starting collection-team against upgraded volume and verifying Flyway + /q/health/ready"
compose_upgrade up --detach --wait --no-deps collection-team

ready_json="$(compose_upgrade exec -T collection-team curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/health/ready)"
python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["status"]=="UP", d' <<< "$ready_json"

flyway_status="$(compose_upgrade exec -T -e PGPASSWORD="$collection_pw" postgres \
    psql -v ON_ERROR_STOP=1 -At -h 127.0.0.1 -U collection_team -d monster_tamer \
    -c "SELECT count(*) FROM flyway_schema_history WHERE version IN ('1', '2') AND success = true;")"
[[ "$flyway_status" == "2" ]] || {
    echo "Unexpected Flyway migration count (expected V1 and V2 succeeded): '$flyway_status'" >&2
    exit 1
}

knockdown_col_count="$(compose_upgrade exec -T -e PGPASSWORD="$collection_pw" postgres \
    psql -v ON_ERROR_STOP=1 -At -h 127.0.0.1 -U collection_team -d monster_tamer \
    -c "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'collection_team' AND table_name = 'owned_monsters' AND column_name = 'knockdown_until';")"
[[ "$knockdown_col_count" == "0" ]] || {
    echo "Expected V2 migration to remove knockdown_until column, found count=$knockdown_col_count" >&2
    exit 1
}

table_count="$(compose_upgrade exec -T -e PGPASSWORD="$collection_pw" postgres \
    psql -v ON_ERROR_STOP=1 -At -h 127.0.0.1 -U collection_team -d monster_tamer \
    -c "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'collection_team' AND table_name IN ('owned_monsters', 'teams', 'team_slots', 'collection_operations');")"
[[ "$table_count" == "4" ]] || { echo "Expected 4 migrated tables in collection_team schema, got $table_count" >&2; exit 1; }

echo "==> Phase 4: Verifying postgres-init idempotency and password rotation"
compose_upgrade up --force-recreate --no-deps --exit-code-from postgres-init postgres-init

rerun_logs="$(compose_upgrade logs --no-color postgres-init)"
assert_no_secrets_in_logs "$rerun_logs" "$admin_pw" "$iam_pw" "$catalog_pw" "$collection_pw"

sentinel_after_rerun="$(psql_admin compose_upgrade -c "SELECT marker FROM iam.upgrade_sentinel;")"
[[ "$sentinel_after_rerun" == "pre-pr-preserved" ]] || { echo "Sentinel changed after idempotent rerun" >&2; exit 1; }

rotated_pw="rot'\$%\\$(openssl rand -hex 12)"
chmod 0644 "$SECRETS_COPY/collection-db-password"
printf '%s\n' "$rotated_pw" > "$SECRETS_COPY/collection-db-password"
chmod 0444 "$SECRETS_COPY/collection-db-password"

compose_upgrade up --force-recreate --no-deps --exit-code-from postgres-init postgres-init

rotation_logs="$(compose_upgrade logs --no-color postgres-init)"
assert_no_secrets_in_logs "$rotation_logs" "$admin_pw" "$iam_pw" "$catalog_pw" "$collection_pw" "$rotated_pw"

assert_role_login collection_team "$rotated_pw" collection_team
if compose_upgrade run --rm --no-deps -T -e PGPASSWORD="$collection_pw" --entrypoint psql postgres-init \
    -v ON_ERROR_STOP=1 -At -h postgres -U collection_team -d monster_tamer -c "SELECT 1;" >/dev/null 2>&1; then
    echo "Old collection_team password still worked after password rotation!" >&2
    exit 1
fi

compose_upgrade up --detach --wait --force-recreate --no-deps collection-team
rotated_ready_json="$(compose_upgrade exec -T collection-team curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/health/ready)"
python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["status"]=="UP", d' <<< "$rotated_ready_json"

echo "PostgreSQL existing-volume upgrade, Flyway migration, idempotency, and password-rotation test passed"
