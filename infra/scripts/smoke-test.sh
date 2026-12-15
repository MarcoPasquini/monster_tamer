#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
BASE_URL="${BASE_URL:-https://localhost:8443}"
CA_CERT="${CA_CERT:-$ROOT_DIR/.local/secrets/traefik-tls-cert.pem}"
COLLECTION_CLIENT_SECRET_FILE="${COLLECTION_CLIENT_SECRET_FILE:-$ROOT_DIR/.local/secrets/collection-team-client-secret}"
ECONOMY_CLIENT_SECRET_FILE="${ECONOMY_CLIENT_SECRET_FILE:-$ROOT_DIR/.local/secrets/economy-service-client-secret}"
PROFILE_CLIENT_SECRET_FILE="${PROFILE_CLIENT_SECRET_FILE:-$ROOT_DIR/.local/secrets/player-profile-client-secret}"
ENCOUNTER_CLIENT_SECRET_FILE="${ENCOUNTER_CLIENT_SECRET_FILE:-$ROOT_DIR/.local/secrets/encounter-service-client-secret}"
REDIRECT_URI="http://localhost:3000/auth/callback"
CLIENT_ID="monster-tamer-web"
PASSWORD="correct-horse"
USERNAME="smoke$(openssl rand -hex 6)"
EMAIL="$USERNAME@example.test"
TOKEN_ENDPOINT="$BASE_URL/realms/monster-tamer/protocol/openid-connect/token"
TEMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TEMP_DIR"' EXIT

for command in curl openssl python3 docker; do
    command -v "$command" >/dev/null 2>&1 || { echo "Required command not found: $command" >&2; exit 1; }
done

json_field() {
    python3 -c 'import json,sys; print(json.load(sys.stdin)[sys.argv[1]])' "$1"
}

db_scalar() {
    docker compose --project-directory "$ROOT_DIR" -f "$ROOT_DIR/compose.yaml" \
        exec -T postgres bash -c \
        'PGPASSWORD="$(cat /run/secrets/postgres_admin_password)" PGSSLMODE=verify-full PGSSLROOTCERT=/tmp/postgres-tls/server.crt psql -h 127.0.0.1 -U postgres -d monster_tamer -Atqc "$1"' \
        _ "$1"
}

# Verify PostgreSQL TLS enforcement and plaintext TCP rejection
[[ "$(db_scalar "SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid();")" == "t" ]] || {
    echo "PostgreSQL smoke-test connection did not use TLS" >&2
    exit 1
}
if docker compose --project-directory "$ROOT_DIR" -f "$ROOT_DIR/compose.yaml" \
    exec -T postgres bash -c \
    'PGPASSWORD="$(cat /run/secrets/postgres_admin_password)" PGSSLMODE=disable psql -h 127.0.0.1 -U postgres -d monster_tamer -c "SELECT 1;"' >/dev/null 2>&1; then
    echo "PostgreSQL unexpectedly accepted a plaintext TCP connection" >&2
    exit 1
fi

# Verify Traefik returns explicit 404 Problem Details (never 200 HTML) on internal/admin/actuator paths
for blocked_path in \
    "/internal/v1/collection/starters" \
    "/internal/v1/collection/teams/validate" \
    "/internal/v1/economy/wallets/initialize" \
    "/internal/v1/catalog/species" \
    "/q/health/ready" \
    "/q/metrics" \
    "/q/openapi" \
    "/admin/master/console/" \
    "/realms/master/.well-known/openid-configuration"; do
    blocked_meta="$(curl -sS -o "$TEMP_DIR/blocked.out" -w '%{http_code} %{content_type}' \
        --cacert "$CA_CERT" "$BASE_URL$blocked_path")"
    blocked_status="${blocked_meta%% *}"
    blocked_ct="${blocked_meta#* }"
    [[ "$blocked_status" == "404" && "$blocked_ct" == application/problem+json* ]] || {
        echo "Blocked path $blocked_path returned '$blocked_meta' instead of 404 application/problem+json" >&2
        exit 1
    }
    [[ "$(json_field code < "$TEMP_DIR/blocked.out")" == "RESOURCE_NOT_FOUND" ]] || {
        echo "Blocked path $blocked_path returned unexpected error code" >&2
        exit 1
    }
done

python3 "$ROOT_DIR/infra/scripts/keycloak-onboarding-smoke.py" \
    --base-url "$BASE_URL" \
    --ca-cert "$CA_CERT" \
    --redirect-uri "$REDIRECT_URI" \
    --username "$USERNAME" \
    --email "$EMAIL" \
    --identifier "$USERNAME" \
    --password "$PASSWORD" \
    --output "$TEMP_DIR/token.json"

access_token="$(json_field access_token < "$TEMP_DIR/token.json")"
refresh_token="$(json_field refresh_token < "$TEMP_DIR/token.json")"

python3 - "$BASE_URL" "$TEMP_DIR/token.json" "$USERNAME" <<'PY'
import base64, json, sys, uuid
with open(sys.argv[2]) as source:
    payload = json.load(source)
token_payload = payload["access_token"].split(".")[1]
token_payload += "=" * (-len(token_payload) % 4)
claims = json.loads(base64.urlsafe_b64decode(token_payload))
assert claims["iss"] == sys.argv[1] + "/realms/monster-tamer", claims
assert "monster-tamer-api" in claims["aud"], claims
assert claims["client_id"] == "monster-tamer-web", claims
assert claims["preferred_username"] == sys.argv[3], claims
assert "groups" not in claims, claims
assert "realm_access" not in claims, claims
assert {"openid", "game:read", "game:write"}.issubset(set(claims["scope"].split())), claims
uuid.UUID(claims["sub"])
PY

python3 "$ROOT_DIR/infra/scripts/keycloak-onboarding-smoke.py" \
    --base-url "$BASE_URL" \
    --ca-cert "$CA_CERT" \
    --redirect-uri "$REDIRECT_URI" \
    --username "$USERNAME" \
    --email "$EMAIL" \
    --identifier "$EMAIL" \
    --password "$PASSWORD" \
    --output "$TEMP_DIR/email-token.json" \
    --existing
python3 - "$TEMP_DIR/token.json" "$TEMP_DIR/email-token.json" <<'PY'
import base64, json, sys

def subject(path):
    with open(path) as source:
        token = json.load(source)["access_token"]
    payload = token.split(".")[1]
    payload += "=" * (-len(payload) % 4)
    return json.loads(base64.urlsafe_b64decode(payload))["sub"]

assert subject(sys.argv[1]) == subject(sys.argv[2])
PY

# US-01 Cases 2-3 & US-02 Case 2: verify hosted registration and login reject duplicates, invalid inputs, and wrong credentials
python3 "$ROOT_DIR/infra/scripts/keycloak-onboarding-smoke.py" \
    --base-url "$BASE_URL" \
    --ca-cert "$CA_CERT" \
    --redirect-uri "$REDIRECT_URI" \
    --username "$USERNAME" \
    --email "$EMAIL" \
    --identifier "$USERNAME" \
    --password "$PASSWORD" \
    --verify-auth-negatives

# Verify Keycloak password-recovery SMTP delivery to Mailpit on the private backend network
python3 "$ROOT_DIR/infra/scripts/keycloak-onboarding-smoke.py" \
    --base-url "$BASE_URL" \
    --ca-cert "$CA_CERT" \
    --redirect-uri "$REDIRECT_URI" \
    --username "$USERNAME" \
    --email "$EMAIL" \
    --identifier "$EMAIL" \
    --password "$PASSWORD" \
    --request-password-reset

mailpit_query="$(python3 -c 'import sys, urllib.parse; print(urllib.parse.quote("to:" + sys.argv[1], safe=""))' "$EMAIL")"
mailpit_message_id=""
for _ in {1..15}; do
    if docker compose --project-directory "$ROOT_DIR" -f "$ROOT_DIR/compose.yaml" \
        exec -T player-profile curl -fsS "http://mailpit:8025/api/v1/search?query=$mailpit_query" > "$TEMP_DIR/mailpit-search.json" 2>/dev/null; then
        mailpit_message_id="$(python3 - "$TEMP_DIR/mailpit-search.json" "$EMAIL" <<'PY'
import json, sys
with open(sys.argv[1], encoding="utf-8") as source:
    payload = json.load(source)
target_email = sys.argv[2].lower()
for msg in payload.get("messages") or []:
    sender = ((msg.get("From") or {}).get("Address") or "").lower()
    recipients = [((item or {}).get("Address") or "").lower() for item in (msg.get("To") or [])]
    if sender == "noreply@monster-tamer.local" and target_email in recipients and msg.get("ID"):
        print(msg["ID"])
        break
PY
)"
        if [[ -n "$mailpit_message_id" ]]; then
            break
        fi
    fi
    sleep 1
done
[[ -n "$mailpit_message_id" ]] || { echo "Password-reset email for $EMAIL was not delivered to Mailpit" >&2; exit 1; }

docker compose --project-directory "$ROOT_DIR" -f "$ROOT_DIR/compose.yaml" \
    exec -T player-profile curl -fsS "http://mailpit:8025/api/v1/message/$mailpit_message_id" > "$TEMP_DIR/mailpit-message.json"
python3 - "$TEMP_DIR/mailpit-message.json" "$BASE_URL" "$EMAIL" <<'PY'
import json, sys
with open(sys.argv[1], encoding="utf-8") as source:
    msg = json.load(source)
base_url = sys.argv[2].rstrip("/")
target_email = sys.argv[3].lower()
assert ((msg.get("From") or {}).get("Address") or "").lower() == "noreply@monster-tamer.local", msg
recipients = [((item or {}).get("Address") or "").lower() for item in (msg.get("To") or [])]
assert target_email in recipients, msg
body = (msg.get("Text") or "") + "\n" + (msg.get("HTML") or "")
assert f"{base_url}/realms/monster-tamer/" in body, "Reset email missing public realm URL"
PY

bff_status="$(curl -sS -D "$TEMP_DIR/bff.headers" -o "$TEMP_DIR/bff.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/game/bootstrap")"
[[ "$bff_status" == "200" ]] || { echo "Authenticated BFF bootstrap route returned $bff_status instead of 200" >&2; exit 1; }
grep -qi '^cache-control:.*no-store' "$TEMP_DIR/bff.headers" || { echo "BFF bootstrap response missing Cache-Control: no-store" >&2; exit 1; }
python3 -c '
import json, sys
boot = json.load(sys.stdin)
assert boot["onboardingRequired"] is True, boot
assert boot["bootstrapState"] == "ONBOARDING_REQUIRED", boot
assert boot["onboarding"]["starterCatalogStatus"] == "AVAILABLE", boot
assert len(boot["onboarding"]["availableStarters"]) == 12, boot
' < "$TEMP_DIR/bff.json"

bff_unknown_status="$(curl -sS -o "$TEMP_DIR/bff-unknown.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/game/unknown-route")"
[[ "$bff_unknown_status" == "404" && "$(json_field code < "$TEMP_DIR/bff-unknown.json")" == "RESOURCE_NOT_FOUND" ]] || {
    echo "Unknown BFF route returned $bff_unknown_status instead of 404 RESOURCE_NOT_FOUND" >&2
    exit 1
}

for bff_route in "/api/v1/game/bootstrap" "/api/v1/game/preparation"; do
    bff_method_status="$(curl -sS -o "$TEMP_DIR/bff-method.json" -w '%{http_code}' \
        --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
        -X POST "$BASE_URL$bff_route")"
    [[ "$bff_method_status" == "405" && "$(json_field code < "$TEMP_DIR/bff-method.json")" == "METHOD_NOT_ALLOWED" ]] || {
        echo "POST to BFF $bff_route returned $bff_method_status instead of 405 METHOD_NOT_ALLOWED" >&2
        exit 1
    }
done

bff_fallback_method_status="$(curl -sS -o "$TEMP_DIR/bff-fallback-method.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -X POST "$BASE_URL/api/v1/not-a-service")"
[[ "$bff_fallback_method_status" == "405" && "$(json_field code < "$TEMP_DIR/bff-fallback-method.json")" == "METHOD_NOT_ALLOWED" ]] || {
    echo "POST to public BFF fallback returned $bff_fallback_method_status instead of 405 METHOD_NOT_ALLOWED" >&2
    exit 1
}

unauthenticated_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/game/bootstrap")"
[[ "$unauthenticated_status" == "401" ]] || { echo "Unauthenticated BFF route did not return 401" >&2; exit 1; }

economy_unauth_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/economy/wallet")"
[[ "$economy_unauth_status" == "401" ]] || { echo "Unauthenticated economy route did not return 401" >&2; exit 1; }

wallet_status="$(curl -sS -o "$TEMP_DIR/wallet.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/economy/wallet")"
[[ "$wallet_status" == "200" ]] || { echo "Economy wallet request failed with status $wallet_status" >&2; exit 1; }
[[ "$(json_field balanceCoins < "$TEMP_DIR/wallet.json")" == "0" ]] || { echo "Initial wallet balance was not zero" >&2; exit 1; }

curl -sS --fail-with-body --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/economy/daily-bonus" > "$TEMP_DIR/daily-bonus-status.json"
python3 -c '
import json,sys
status=json.load(sys.stdin)
assert status["claimedToday"] is False
assert status["todayRewardCoins"] == 100
assert status["nextDayRewardCoins"] == 125
' < "$TEMP_DIR/daily-bonus-status.json"

claim_key="$(openssl rand -hex 16)"
curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" -H "Idempotency-Key: $claim_key" \
    -X POST "$BASE_URL/api/v1/economy/daily-bonus/claim" > "$TEMP_DIR/daily-bonus-claim.json"
python3 -c '
import json, sys
claim = json.load(sys.stdin)
assert claim["alreadyClaimed"] is False, claim
assert claim["coinsGranted"] == 100, claim
assert claim["walletBalanceCoins"] == 100, claim
' < "$TEMP_DIR/daily-bonus-claim.json"

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" -H "Idempotency-Key: $claim_key" \
    -X POST "$BASE_URL/api/v1/economy/daily-bonus/claim" > "$TEMP_DIR/daily-bonus-retry.json"
python3 -c '
import json, sys
retry = json.load(sys.stdin)
assert retry["alreadyClaimed"] is False, retry
assert retry["walletBalanceCoins"] == 100, retry
' < "$TEMP_DIR/daily-bonus-retry.json"

claim_key_second="$(openssl rand -hex 16)"
curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" -H "Idempotency-Key: $claim_key_second" \
    -X POST "$BASE_URL/api/v1/economy/daily-bonus/claim" > "$TEMP_DIR/daily-bonus-second.json"
python3 -c '
import json, sys
second = json.load(sys.stdin)
assert second["alreadyClaimed"] is True, second
assert second["coinsGranted"] == 100, second
assert second["walletBalanceCoins"] == 100, second
' < "$TEMP_DIR/daily-bonus-second.json"

curl -sS --fail-with-body --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/economy/wallet" > "$TEMP_DIR/claimed-wallet.json"
[[ "$(json_field balanceCoins < "$TEMP_DIR/claimed-wallet.json")" == "100" ]] || { echo "Daily bonus was credited more than once" >&2; exit 1; }

economy_quote_status="$(curl -sS -o "$TEMP_DIR/economy-quote.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/economy/upgrades/quote?ownedMonsterId=11111111-1111-4111-8111-111111111111")"
[[ "$economy_quote_status" == "404" && "$(json_field code < "$TEMP_DIR/economy-quote.json")" == "MONSTER_NOT_FOUND" ]] || {
    echo "Economy upgrade quote for unknown monster did not return 404 MONSTER_NOT_FOUND (got $economy_quote_status)" >&2
    exit 1
}

catalog_unauth_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/catalog/species")"
[[ "$catalog_unauth_status" == "401" ]] || { echo "Unauthenticated catalog route did not return 401" >&2; exit 1; }

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/catalog/species" > "$TEMP_DIR/species.json"
pyrokit_image_url="$(python3 -c '
import json, sys
base_url = sys.argv[1].rstrip("/")
species = json.load(sys.stdin)["species"]
assert len(species) == 12
pyrokit = next((s for s in species if s["code"] == "pyrokit"), None)
assert pyrokit is not None
expected_url = f"{base_url}/api/v1/catalog/assets/species/pyrokit.svg"
actual_url = pyrokit["imageUrl"]
assert actual_url == expected_url, f"Expected {expected_url}, got {actual_url}"
print(actual_url)
' "$BASE_URL" < "$TEMP_DIR/species.json")"
pyrokit_ascii_art_url="$(python3 -c '
import json, sys
base_url = sys.argv[1].rstrip("/")
pyrokit = next(s for s in json.load(sys.stdin)["species"] if s["code"] == "pyrokit")
expected_url = f"{base_url}/api/v1/catalog/assets/species/pyrokit.ascii.v1.json"
actual_url = pyrokit["asciiArtUrl"]
assert actual_url == expected_url, f"Expected {expected_url}, got {actual_url}"
print(actual_url)
' "$BASE_URL" < "$TEMP_DIR/species.json")"

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/catalog/abilities?type=FIRE" > "$TEMP_DIR/abilities.json"
python3 -c 'import json,sys; d=json.load(sys.stdin)["abilities"]; assert len(d)==3' < "$TEMP_DIR/abilities.json"

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/catalog/type-effectiveness?attackingType=FIRE&defendingType=GRASS" > "$TEMP_DIR/effectiveness.json"
python3 -c 'import json,sys; d=json.load(sys.stdin)["entries"]; assert len(d)==1 and d[0]["multiplier"]==2.0' < "$TEMP_DIR/effectiveness.json"

catalog_bad_status="$(curl -sS -o "$TEMP_DIR/catalog-bad.json" -w '%{http_code}' --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" "$BASE_URL/api/v1/catalog/species?type=INVALID")"
[[ "$catalog_bad_status" == "400" && "$(json_field code < "$TEMP_DIR/catalog-bad.json")" == "VALIDATION_FAILED" ]] || {
    echo "Invalid catalog filter did not return 400 VALIDATION_FAILED" >&2
    exit 1
}

roster_unauth_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/roster/monsters")"
[[ "$roster_unauth_status" == "401" ]] || { echo "Unauthenticated roster route did not return 401" >&2; exit 1; }

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/roster/monsters" > "$TEMP_DIR/roster.json"
python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["totalCount"]==0 and d["monsters"]==[]' < "$TEMP_DIR/roster.json"

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/teams/current" > "$TEMP_DIR/team.json"
python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["valid"] is False and "TEAM_EMPTY" in d["validationErrors"]' < "$TEMP_DIR/team.json"

team_empty_status="$(curl -sS -o "$TEMP_DIR/team-empty.json" -w '%{http_code}' --cacert "$CA_CERT" -X PUT -H "Authorization: Bearer $access_token" -H 'Content-Type: application/json' -d '{"monsterIds":[]}' "$BASE_URL/api/v1/teams/current")"
[[ "$team_empty_status" == "422" && "$(json_field code < "$TEMP_DIR/team-empty.json")" == "TEAM_EMPTY" ]] || {
    echo "Empty team PUT did not return 422 TEAM_EMPTY" >&2
    exit 1
}

internal_public_meta="$(curl -sS -o "$TEMP_DIR/internal-public.json" -w '%{http_code} %{content_type}' --cacert "$CA_CERT" -X POST -H "Authorization: Bearer $access_token" "$BASE_URL/internal/v1/collection/starters")"
[[ "${internal_public_meta%% *}" == "404" && "${internal_public_meta#* }" == application/problem+json* ]] || {
    echo "Internal collection endpoint did not return 404 Problem Details publicly ($internal_public_meta)" >&2
    exit 1
}

internal_economy_meta="$(curl -sS -o "$TEMP_DIR/internal-economy.json" -w '%{http_code} %{content_type}' --cacert "$CA_CERT" -X POST -H "Authorization: Bearer $access_token" "$BASE_URL/internal/v1/economy/wallets/initialize")"
[[ "${internal_economy_meta%% *}" == "404" && "${internal_economy_meta#* }" == application/problem+json* ]] || {
    echo "Internal economy endpoint did not return 404 Problem Details publicly ($internal_economy_meta)" >&2
    exit 1
}

# Verify Keycloak client_credentials service clients, per-scope audience isolation, and rejection of invalid credentials/scopes
if [[ -f "$COLLECTION_CLIENT_SECRET_FILE" ]]; then
    collection_client_secret="$(cat "$COLLECTION_CLIENT_SECRET_FILE")"
    printf 'user = "collection-team:%s"\n' "$collection_client_secret" | \
        curl -sS --fail-with-body --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=catalog:read' \
            "$TOKEN_ENDPOINT" > "$TEMP_DIR/collection-service-token.json"
    service_access_token="$(python3 -c '
import base64, json, sys, uuid
body = json.load(sys.stdin)
assert body["token_type"] == "Bearer", body
assert "refresh_token" not in body, body
token = body["access_token"]
payload = token.split(".")[1]
payload += "=" * (-len(payload) % 4)
claims = json.loads(base64.urlsafe_b64decode(payload))
uuid.UUID(claims["sub"])
assert claims["client_id"] == "collection-team", claims
aud = claims["aud"] if isinstance(claims["aud"], list) else [claims["aud"]]
assert "monster-catalog-internal" in aud, claims
assert "collection-team-internal" not in aud, claims
assert "monster-tamer-api" not in aud, claims
scopes = set(claims["scope"].split())
assert "catalog:read" in scopes and "collection:write" not in scopes, claims
print(token)
' < "$TEMP_DIR/collection-service-token.json")"

    internal_catalog_meta="$(curl -sS -o "$TEMP_DIR/internal-catalog-public.out" -w '%{http_code} %{content_type}' \
        --cacert "$CA_CERT" \
        -H "Authorization: Bearer $service_access_token" \
        "$BASE_URL/internal/v1/catalog/species")"
    if [[ "${internal_catalog_meta%% *}" != "404" || "${internal_catalog_meta#* }" != application/problem+json* ]] || grep -Fq '"pyrokit"' "$TEMP_DIR/internal-catalog-public.out"; then
        echo "Internal catalog endpoint did not return 404 Problem Details publicly ($internal_catalog_meta)" >&2
        exit 1
    fi

    bad_secret_status="$(curl -sS -o "$TEMP_DIR/bad-service-secret.json" -w '%{http_code}' \
        --cacert "$CA_CERT" \
        -u 'collection-team:wrong-secret' \
        -H 'Content-Type: application/x-www-form-urlencoded' \
        --data-urlencode 'grant_type=client_credentials' \
        --data-urlencode 'scope=catalog:read' \
        "$TOKEN_ENDPOINT")"
    bad_secret_error="$(json_field error < "$TEMP_DIR/bad-service-secret.json")"
    [[ "$bad_secret_status" == "401" && ("$bad_secret_error" == "invalid_client" || "$bad_secret_error" == "unauthorized_client") ]] || {
        echo "Invalid service client secret did not return 401 invalid_client/unauthorized_client (got $bad_secret_status $bad_secret_error)" >&2
        exit 1
    }

    bad_scope_status="$(printf 'user = "collection-team:%s"\n' "$collection_client_secret" | \
        curl -sS -o "$TEMP_DIR/bad-service-scope.json" -w '%{http_code}' \
            --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=catalog:read collection:write' \
            "$TOKEN_ENDPOINT")"
    [[ "$bad_scope_status" == "400" && "$(json_field error < "$TEMP_DIR/bad-service-scope.json")" == "invalid_scope" ]] || {
        echo "Excessive service client scope did not return 400 invalid_scope (got $bad_scope_status)" >&2
        exit 1
    }

    service_on_public_catalog="$(curl -sS -o "$TEMP_DIR/service-public-catalog.json" -w '%{http_code}' \
        --cacert "$CA_CERT" \
        -H "Authorization: Bearer $service_access_token" \
        "$BASE_URL/api/v1/catalog/species")"
    [[ "$service_on_public_catalog" == "403" && "$(json_field code < "$TEMP_DIR/service-public-catalog.json")" == "FORBIDDEN" ]] || {
        echo "Service token was not rejected with 403 FORBIDDEN on public catalog route (got $service_on_public_catalog)" >&2
        exit 1
    }

    service_on_public_roster="$(curl -sS -o /dev/null -w '%{http_code}' \
        --cacert "$CA_CERT" \
        -H "Authorization: Bearer $service_access_token" \
        "$BASE_URL/api/v1/roster/monsters")"
    [[ "$service_on_public_roster" == "401" ]] || {
        echo "Catalog-audience service token was not rejected with 401 on collection route (got $service_on_public_roster)" >&2
        exit 1
    }

    service_on_public_history="$(curl -sS -o /dev/null -w '%{http_code}' \
        --cacert "$CA_CERT" \
        -H "Authorization: Bearer $service_access_token" \
        "$BASE_URL/api/v1/history/encounters")"
    [[ "$service_on_public_history" == "401" ]] || {
        echo "Catalog-audience service token was not rejected with 401 on encounter-history route (got $service_on_public_history)" >&2
        exit 1
    }

    service_on_public_profile="$(curl -sS -o /dev/null -w '%{http_code}' \
        --cacert "$CA_CERT" \
        -H "Authorization: Bearer $service_access_token" \
        "$BASE_URL/api/v1/players/me")"
    [[ "$service_on_public_profile" == "401" ]] || {
        echo "Catalog-audience service token was not rejected with 401 on player-profile route (got $service_on_public_profile)" >&2
        exit 1
    }
fi

if [[ -f "$PROFILE_CLIENT_SECRET_FILE" ]]; then
    profile_client_secret="$(cat "$PROFILE_CLIENT_SECRET_FILE")"
    printf 'user = "player-profile:%s"\n' "$profile_client_secret" | \
        curl -sS --fail-with-body --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=collection:write' \
            "$TOKEN_ENDPOINT" > "$TEMP_DIR/profile-collection-token.json"
    python3 -c '
import base64, json, sys, uuid
body = json.load(sys.stdin)
assert body["token_type"] == "Bearer", body
assert "refresh_token" not in body, body
payload = body["access_token"].split(".")[1]
payload += "=" * (-len(payload) % 4)
claims = json.loads(base64.urlsafe_b64decode(payload))
uuid.UUID(claims["sub"])
assert claims["client_id"] == "player-profile", claims
aud = claims["aud"] if isinstance(claims["aud"], list) else [claims["aud"]]
assert "collection-team-internal" in aud and "economy-progression-internal" not in aud, claims
scopes = set(claims["scope"].split())
assert "collection:write" in scopes and "economy:write" not in scopes, claims
' < "$TEMP_DIR/profile-collection-token.json"

    printf 'user = "player-profile:%s"\n' "$profile_client_secret" | \
        curl -sS --fail-with-body --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=economy:write' \
            "$TOKEN_ENDPOINT" > "$TEMP_DIR/profile-economy-token.json"
    python3 -c '
import base64, json, sys, uuid
body = json.load(sys.stdin)
assert body["token_type"] == "Bearer", body
assert "refresh_token" not in body, body
payload = body["access_token"].split(".")[1]
payload += "=" * (-len(payload) % 4)
claims = json.loads(base64.urlsafe_b64decode(payload))
uuid.UUID(claims["sub"])
assert claims["client_id"] == "player-profile", claims
aud = claims["aud"] if isinstance(claims["aud"], list) else [claims["aud"]]
assert "economy-progression-internal" in aud and "collection-team-internal" not in aud, claims
scopes = set(claims["scope"].split())
assert "economy:write" in scopes and "collection:write" not in scopes, claims
' < "$TEMP_DIR/profile-economy-token.json"

    profile_bad_scope="$(printf 'user = "player-profile:%s"\n' "$profile_client_secret" | \
        curl -sS -o "$TEMP_DIR/profile-bad-scope.json" -w '%{http_code}' \
            --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=catalog:read' \
            "$TOKEN_ENDPOINT")"
    [[ "$profile_bad_scope" == "400" && "$(json_field error < "$TEMP_DIR/profile-bad-scope.json")" == "invalid_scope" ]] || {
        echo "Unauthorized scope on player-profile client did not return 400 invalid_scope (got $profile_bad_scope)" >&2
        exit 1
    }
fi

if [[ -f "$ECONOMY_CLIENT_SECRET_FILE" ]]; then
    economy_client_secret="$(cat "$ECONOMY_CLIENT_SECRET_FILE")"
    printf 'user = "economy-progression:%s"\n' "$economy_client_secret" | \
        curl -sS --fail-with-body --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=collection:read collection:write' \
            "$TOKEN_ENDPOINT" > "$TEMP_DIR/economy-service-token.json"
    python3 -c '
import base64, json, sys, uuid
body = json.load(sys.stdin)
assert body["token_type"] == "Bearer", body
assert "refresh_token" not in body, body
payload = body["access_token"].split(".")[1]
payload += "=" * (-len(payload) % 4)
claims = json.loads(base64.urlsafe_b64decode(payload))
uuid.UUID(claims["sub"])
assert claims["client_id"] == "economy-progression", claims
aud = claims["aud"] if isinstance(claims["aud"], list) else [claims["aud"]]
assert "collection-team-internal" in aud and "economy-progression-internal" not in aud, claims
scopes = set(claims["scope"].split())
assert {"collection:read", "collection:write"}.issubset(scopes), claims
' < "$TEMP_DIR/economy-service-token.json"
fi

if [[ -f "$ENCOUNTER_CLIENT_SECRET_FILE" ]]; then
    encounter_client_secret="$(cat "$ENCOUNTER_CLIENT_SECRET_FILE")"
    printf 'user = "encounter:%s"\n' "$encounter_client_secret" | \
        curl -sS --fail-with-body --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=collection:read' \
            "$TOKEN_ENDPOINT" > "$TEMP_DIR/encounter-service-token.json"
    python3 -c '
import base64, json, sys, uuid
body = json.load(sys.stdin)
assert body["token_type"] == "Bearer", body
assert "refresh_token" not in body, body
payload = body["access_token"].split(".")[1]
payload += "=" * (-len(payload) % 4)
claims = json.loads(base64.urlsafe_b64decode(payload))
uuid.UUID(claims["sub"])
assert claims["client_id"] == "encounter", claims
aud = claims["aud"] if isinstance(claims["aud"], list) else [claims["aud"]]
assert "collection-team-internal" in aud and "economy-progression-internal" not in aud, claims
scopes = set(claims["scope"].split())
assert "collection:read" in scopes and "collection:write" not in scopes, claims
' < "$TEMP_DIR/encounter-service-token.json"

    encounter_bad_scope="$(printf 'user = "encounter:%s"\n' "$encounter_client_secret" | \
        curl -sS -o "$TEMP_DIR/encounter-bad-scope.json" -w '%{http_code}' \
            --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=collection:write' \
            "$TOKEN_ENDPOINT")"
    [[ "$encounter_bad_scope" == "400" && "$(json_field error < "$TEMP_DIR/encounter-bad-scope.json")" == "invalid_scope" ]] || {
        echo "Unauthorized scope on encounter client did not return 400 invalid_scope (got $encounter_bad_scope)" >&2
        exit 1
    }
fi

sprite_status="$(curl -sS -o "$TEMP_DIR/pyrokit.svg" -w '%{http_code}' --cacert "$CA_CERT" "$pyrokit_image_url")"
[[ "$sprite_status" == "200" ]] || { echo "Catalog species image failed with status $sprite_status" >&2; exit 1; }
grep -q '<svg' "$TEMP_DIR/pyrokit.svg" || { echo "Catalog species image is not SVG" >&2; exit 1; }

ascii_art_status="$(curl -sS -o "$TEMP_DIR/pyrokit.ascii.v1.json" -w '%{http_code}' --cacert "$CA_CERT" "$pyrokit_ascii_art_url")"
[[ "$ascii_art_status" == "200" ]] || { echo "Catalog species ASCII art failed with status $ascii_art_status" >&2; exit 1; }
python3 -c '
import json, sys
art = json.load(sys.stdin)
assert art["schemaVersion"] == 1
assert art["views"]["front"] and art["views"]["back"]
frames = art["animations"]["idle"]["frames"]
assert len(frames) == 2
assert all(frame["front"] and frame["back"] for frame in frames)
' < "$TEMP_DIR/pyrokit.ascii.v1.json"

encounter_unauth_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/encounters/active")"
[[ "$encounter_unauth_status" == "401" ]] || { echo "Unauthenticated encounter route did not return 401" >&2; exit 1; }

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/encounters/active" > "$TEMP_DIR/encounter-active.json"
python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["active"] is False' < "$TEMP_DIR/encounter-active.json"

encounter_bad_id_status="$(curl -sS -o "$TEMP_DIR/encounter-bad-id.json" -w '%{http_code}' --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" "$BASE_URL/api/v1/encounters/not-a-uuid")"
[[ "$encounter_bad_id_status" == "400" && "$(json_field code < "$TEMP_DIR/encounter-bad-id.json")" == "VALIDATION_FAILED" ]] || {
    echo "Invalid encounter UUID did not return 400 VALIDATION_FAILED" >&2
    exit 1
}

encounter_missing_idem_status="$(curl -sS -o "$TEMP_DIR/encounter-no-idem.json" -w '%{http_code}' --cacert "$CA_CERT" -X POST -H "Authorization: Bearer $access_token" -H 'Content-Type: application/json' -d '{"optionGenerationId":"11111111-1111-4111-8111-111111111111"}' "$BASE_URL/api/v1/encounters")"
[[ "$encounter_missing_idem_status" == "400" && "$(json_field code < "$TEMP_DIR/encounter-no-idem.json")" == "MISSING_IDEMPOTENCY_KEY" ]] || {
    echo "Encounter start without Idempotency-Key did not return 400 MISSING_IDEMPOTENCY_KEY" >&2
    exit 1
}

history_unauth_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/history/encounters")"
[[ "$history_unauth_status" == "401" ]] || { echo "Unauthenticated history route did not return 401" >&2; exit 1; }

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/history/encounters" > "$TEMP_DIR/history-list.json"
python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["totalCount"]==0 and d["entries"]==[] and d["hasMore"] is False' < "$TEMP_DIR/history-list.json"

history_bad_id_status="$(curl -sS -o "$TEMP_DIR/history-bad-id.json" -w '%{http_code}' --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" "$BASE_URL/api/v1/history/encounters/not-a-uuid")"
[[ "$history_bad_id_status" == "400" && "$(json_field code < "$TEMP_DIR/history-bad-id.json")" == "VALIDATION_FAILED" ]] || {
    echo "Invalid history UUID did not return 400 VALIDATION_FAILED" >&2
    exit 1
}

history_missing_status="$(curl -sS -o "$TEMP_DIR/history-missing.json" -w '%{http_code}' --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" "$BASE_URL/api/v1/history/encounters/11111111-1111-4111-8111-111111111111")"
[[ "$history_missing_status" == "404" && "$(json_field code < "$TEMP_DIR/history-missing.json")" == "HISTORY_ENTRY_NOT_FOUND" ]] || {
    echo "Missing history entry did not return 404 HISTORY_ENTRY_NOT_FOUND" >&2
    exit 1
}

history_mutate_status="$(curl -sS -o "$TEMP_DIR/history-mutate.json" -w '%{http_code}' --cacert "$CA_CERT" -X POST -H "Authorization: Bearer $access_token" -H 'Content-Type: application/json' -d '{}' "$BASE_URL/api/v1/history/encounters")"
[[ "$history_mutate_status" == "405" && "$(json_field code < "$TEMP_DIR/history-mutate.json")" == "METHOD_NOT_ALLOWED" ]] || {
    echo "History POST mutation did not return 405 METHOD_NOT_ALLOWED" >&2
    exit 1
}

profile_unauth_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/players/me")"
[[ "$profile_unauth_status" == "401" ]] || { echo "Unauthenticated player-profile route did not return 401" >&2; exit 1; }

friends_unauth_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/friends")"
[[ "$friends_unauth_status" == "401" ]] || { echo "Unauthenticated friends route did not return 401" >&2; exit 1; }

player_id="$(python3 -c '
import base64,json,sys
payload=sys.argv[1].split(".")[1]
payload += "=" * (-len(payload) % 4)
print(json.loads(base64.urlsafe_b64decode(payload))["sub"])
' "$access_token")"

# Onboard two additional Keycloak players (Player B & Player C) to test cross-player ownership,
# real starter/wallet initialization, local projected-username discovery, and US-28 friends
USERNAME_B="smokeb$(openssl rand -hex 6)"
EMAIL_B="$USERNAME_B@example.test"
python3 "$ROOT_DIR/infra/scripts/keycloak-onboarding-smoke.py" \
    --base-url "$BASE_URL" \
    --ca-cert "$CA_CERT" \
    --redirect-uri "$REDIRECT_URI" \
    --username "$USERNAME_B" \
    --email "$EMAIL_B" \
    --identifier "$USERNAME_B" \
    --password "$PASSWORD" \
    --output "$TEMP_DIR/token-b.json"
access_token_b="$(json_field access_token < "$TEMP_DIR/token-b.json")"
player_b_id="$(python3 -c '
import base64,json,sys
payload=sys.argv[1].split(".")[1]
payload += "=" * (-len(payload) % 4)
print(json.loads(base64.urlsafe_b64decode(payload))["sub"])
' "$access_token_b")"

USERNAME_C="smokec$(openssl rand -hex 6)"
EMAIL_C="$USERNAME_C@example.test"
python3 "$ROOT_DIR/infra/scripts/keycloak-onboarding-smoke.py" \
    --base-url "$BASE_URL" \
    --ca-cert "$CA_CERT" \
    --redirect-uri "$REDIRECT_URI" \
    --username "$USERNAME_C" \
    --email "$EMAIL_C" \
    --identifier "$USERNAME_C" \
    --password "$PASSWORD" \
    --output "$TEMP_DIR/token-c.json"
access_token_c="$(json_field access_token < "$TEMP_DIR/token-c.json")"
player_c_id="$(python3 -c '
import base64,json,sys
payload=sys.argv[1].split(".")[1]
payload += "=" * (-len(payload) % 4)
print(json.loads(base64.urlsafe_b64decode(payload))["sub"])
' "$access_token_c")"

python3 - "$BASE_URL" "$CA_CERT" "$access_token" "$player_id" "$access_token_b" "$player_b_id" "$USERNAME" "$USERNAME_B" "$access_token_c" "$player_c_id" "$USERNAME_C" <<'PY'
import json
import ssl
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid

base_url, ca_cert, token_a, player_a, token_b, player_b, name_a, name_b, token_c, player_c, name_c = sys.argv[1:]
context = ssl.create_default_context(cafile=ca_cert)


def call(token, method, path, body=None, key=None, expected=(200,)):
    headers = {"Authorization": f"Bearer {token}", "Accept": "application/json"}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    if key is not None:
        headers["Idempotency-Key"] = key
    req = urllib.request.Request(base_url + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, context=context) as resp:
            status = resp.status
            raw = resp.read()
            payload = json.loads(raw) if raw else None
    except urllib.error.HTTPError as err:
        status = err.code
        raw = err.read()
        payload = json.loads(raw) if raw else None
    assert status in expected, f"{method} {path}: expected {expected}, got {status}: {payload}"
    return payload


avatars = call(token_a, "GET", "/api/v1/players/avatars")["avatars"]
assert len(avatars) == 4
assert [a["code"] for a in avatars] == ["moon-traveler", "mushroom-scout", "cactus-ranger", "kettle-explorer"]
assert all(
    a["imageKey"].endswith(".png") and a["imageUrl"].startswith(base_url + "/api/v1/players/assets/avatars/")
    for a in avatars
)
for avatar in avatars:
    with urllib.request.urlopen(urllib.request.Request(avatar["imageUrl"], method="GET"), context=context) as asset_resp:
        assert asset_resp.status == 200
        assert asset_resp.headers.get("Content-Type", "").startswith("image/png")
        assert asset_resp.headers.get("Cache-Control") == "public, max-age=31536000, immutable"
        assert asset_resp.read(8) == b"\x89PNG\r\n\x1a\n"
call(token_a, "GET", "/api/v1/players/factions", expected=(404,))

me_before = call(token_a, "GET", "/api/v1/players/me")
assert me_before["playerId"] == player_a and me_before["username"] == name_a
assert me_before["initialized"] is False and me_before["version"] == 0

# Identity is derived strictly from JWT sub (ignoring client-supplied playerId)
me_spoof = call(token_a, "GET", f"/api/v1/players/me?playerId={player_b}")
assert me_spoof["playerId"] == player_a

# GET /api/v1/players/me is strictly read-only: player C is not searchable, and uninitialized sender cannot invite (422)
me_c = call(token_c, "GET", "/api/v1/players/me")
assert me_c["playerId"] == player_c and me_c["version"] == 0
inactive_search = call(token_a, "GET", "/api/v1/players/search?query=" + urllib.parse.quote(name_c))
assert inactive_search["totalCount"] == 0
inactive_invite = call(token_a, "POST", "/api/v1/friends/requests", {"targetPlayerId": player_c}, expected=(422,))
assert inactive_invite["code"] == "PLAYER_NOT_INITIALIZED"

# US-04 profile customization projects preferred_username locally and supports Unicode accented display names
unicode_name_a = f"Nicolò_{name_a[-6:]}"
updated_a = call(
    token_a,
    "PATCH",
    "/api/v1/players/me",
    {
        "displayName": unicode_name_a,
        "avatarId": avatars[0]["id"],
        "timezone": "UTC",
        "expectedVersion": 0,
    },
)
assert updated_a["version"] == 1 and updated_a["username"] == name_a and updated_a["displayName"] == unicode_name_a
assert updated_a["avatar"]["id"] == avatars[0]["id"] and updated_a["avatar"]["imageUrl"] == avatars[0]["imageUrl"]

# Player C PATCH without initialization keeps initialized=False, so player C stays hidden and cannot send invites
patched_c = call(token_c, "PATCH", "/api/v1/players/me", {"timezone": "UTC"})
assert patched_c["initialized"] is False
patched_uninit_search = call(token_a, "GET", "/api/v1/players/search?query=" + urllib.parse.quote(name_c))
assert patched_uninit_search["totalCount"] == 0 and len(patched_uninit_search["players"]) == 0
patched_uninit_invite = call(token_c, "POST", "/api/v1/friends/requests", {"targetPlayerId": player_a}, expected=(422,))
assert patched_uninit_invite["code"] == "PLAYER_NOT_INITIALIZED"

# Invalid display name and removed factionId field are rejected
bad_name = call(token_a, "PATCH", "/api/v1/players/me", {"displayName": "<script>"}, expected=(400,))
assert bad_name["code"] == "VALIDATION_FAILED"
removed_faction = call(token_a, "PATCH", "/api/v1/players/me", {"factionId": "62222222-2222-4222-8222-000000000001"}, expected=(400,))
assert removed_faction["code"] == "MALFORMED_REQUEST"

# Rejected initialization with unknown species leaves player B's profile untouched and hidden from search
bad_init = call(
    token_b,
    "POST",
    "/api/v1/players/me/initialization",
    {
        "starterSpeciesIds": ["51111111-1111-4111-8111-999999999999"],
        "displayName": "ShouldNotPersist",
        "avatarId": avatars[0]["id"],
    },
    key=str(uuid.uuid4()),
    expected=(422,),
)
assert bad_init["code"] == "UNKNOWN_SPECIES"
me_b_after_reject = call(token_b, "GET", "/api/v1/players/me")
assert me_b_after_reject["displayName"] is None and me_b_after_reject["avatar"] is None and me_b_after_reject["initialized"] is False
failed_init_search_b = call(token_a, "GET", "/api/v1/players/search?query=" + urllib.parse.quote(name_b))
assert failed_init_search_b["totalCount"] == 0

# Real cross-service initialization for player B: Player Profile -> Keycloak client_credentials -> Collection -> Catalog & Economy
init_key = str(uuid.uuid4())
init_body = {
    "starterSpeciesIds": ["51111111-1111-4111-8111-000000000001"],
    "displayName": f"Rival_{name_b[-6:]}",
    "avatarId": avatars[1]["id"],
}
init_res = call(token_b, "POST", "/api/v1/players/me/initialization", init_body, key=init_key, expected=(201,))
assert init_res["status"] == "COMPLETED" and init_res["replayed"] is False
assert init_res["profile"]["initialized"] is True and init_res["profile"]["username"] == name_b
assert init_res["walletBalanceCoins"] == 0
assert init_res["walletOperationId"] is not None
assert len(init_res["grantedStarters"]) == 1 and init_res["grantedStarters"][0]["speciesCode"] == "pyrokit"

# Initialized sender cannot invite uninitialized target (404), and uninitialized sender still fails (422) even when target is initialized
uninit_target_invite = call(token_b, "POST", "/api/v1/friends/requests", {"targetPlayerId": player_c}, expected=(404,))
assert uninit_target_invite["code"] == "PLAYER_NOT_FOUND"
uninit_sender_invite = call(token_a, "POST", "/api/v1/friends/requests", {"targetPlayerId": player_b}, expected=(422,))
assert uninit_sender_invite["code"] == "PLAYER_NOT_INITIALIZED"

# Player C completes initialization without setting displayName so player C becomes discoverable by projected username
init_c = call(
    token_c,
    "POST",
    "/api/v1/players/me/initialization",
    {"starterSpeciesIds": ["51111111-1111-4111-8111-000000000001"]},
    key=str(uuid.uuid4()),
    expected=(201,),
)
assert init_c["status"] == "COMPLETED" and init_c["profile"]["initialized"] is True and init_c["profile"]["displayName"] is None

# Idempotent replay returns same operationId; second key returns 409 GAME_ALREADY_INITIALIZED
init_replay = call(token_b, "POST", "/api/v1/players/me/initialization", init_body, key=init_key, expected=(201,))
assert init_replay["replayed"] is True and init_replay["operationId"] == init_res["operationId"]
init_dup = call(token_b, "POST", "/api/v1/players/me/initialization", init_body, key=str(uuid.uuid4()), expected=(409,))
assert init_dup["code"] == "GAME_ALREADY_INITIALIZED"

# Verify starter actually persisted in Collection & Team for player B
roster_b = call(token_b, "GET", "/api/v1/roster/monsters")
assert roster_b["totalCount"] == 1 and roster_b["monsters"][0]["speciesCode"] == "pyrokit"

# US-28 search by locally projected Keycloak username: finds initialized players B and C, reports real totalCount > limit
search_b = call(token_a, "GET", "/api/v1/players/search?query=" + urllib.parse.quote(name_b))
assert search_b["totalCount"] == 1 and search_b["players"][0]["player"]["playerId"] == player_b
assert search_b["players"][0]["player"]["username"] == name_b

search_c = call(token_a, "GET", "/api/v1/players/search?query=" + urllib.parse.quote(name_c))
assert search_c["totalCount"] == 1 and search_c["players"][0]["player"]["playerId"] == player_c
assert search_c["players"][0]["player"]["username"] == name_c and search_c["players"][0]["player"]["displayName"] is None

search_limited = call(token_a, "GET", "/api/v1/players/search?query=smoke&limit=1")
assert len(search_limited["players"]) == 1 and search_limited["totalCount"] >= 2

# Initialized player C can now be invited by initialized player B and cancelled
req_c = call(token_b, "POST", "/api/v1/friends/requests", {"targetPlayerId": player_c}, expected=(201,))
assert req_c["otherPlayer"]["username"] == name_c
call(token_b, "DELETE", f"/api/v1/friends/requests/{req_c['friendshipId']}", expected=(204,))

# Full friend lifecycle B <-> C with idempotent accept retry and ownership check (keeps A uninitialized for SQL roster seeding)
req = call(token_b, "POST", "/api/v1/friends/requests", {"targetPlayerId": player_c}, expected=(201,))
friendship_id = req["friendshipId"]
sender_accept = call(token_b, "POST", f"/api/v1/friends/requests/{friendship_id}/accept", expected=(403,))
assert sender_accept["code"] == "OWNERSHIP_VIOLATION"

accepted = call(token_c, "POST", f"/api/v1/friends/requests/{friendship_id}/accept")
assert accepted["status"] == "ACCEPTED"
accepted_retry = call(token_c, "POST", f"/api/v1/friends/requests/{friendship_id}/accept")
assert accepted_retry["status"] == "ACCEPTED" and accepted_retry["acceptedAt"] == accepted["acceptedAt"]
sender_accept_after = call(token_b, "POST", f"/api/v1/friends/requests/{friendship_id}/accept", expected=(403,))
assert sender_accept_after["code"] == "OWNERSHIP_VIOLATION"

overview_b = call(token_b, "GET", "/api/v1/friends")
assert len(overview_b["friends"]) == 1 and overview_b["friends"][0]["otherPlayer"]["playerId"] == player_c
assert overview_b["friends"][0]["otherPlayer"]["username"] == name_c
call(token_b, "DELETE", f"/api/v1/friends/{player_c}", expected=(204,))
overview_c = call(token_c, "GET", "/api/v1/friends")
assert len(overview_c["friends"]) == 0
PY

# Verify Economy wallet initialization actually persisted a row in economy_progression.wallets for player B
wallet_b_rows="$(db_scalar "SELECT count(*) FROM economy_progression.wallets WHERE player_id = '$player_b_id' AND balance_coins = 0;")"
[[ "$wallet_b_rows" == "1" ]] || {
    echo "Expected 1 persisted wallet row in economy_progression.wallets for player B, got '$wallet_b_rows'" >&2
    exit 1
}

# Seed a high-level 5-monster roster fixture for player A and mark its profile initialized
# so the post-battle/settlement/history and BFF bootstrap/preparation assertions remain deterministic.
heal_monster_id="$(python3 -c 'import uuid; print(uuid.uuid4())')"
upgrade_monster_id="$(python3 -c 'import uuid; print(uuid.uuid4())')"
battle_monster_1_id="$(python3 -c 'import uuid; print(uuid.uuid4())')"
battle_monster_2_id="$(python3 -c 'import uuid; print(uuid.uuid4())')"
battle_monster_3_id="$(python3 -c 'import uuid; print(uuid.uuid4())')"
gameplay_team_id="$(python3 -c 'import uuid; print(uuid.uuid4())')"
docker compose --project-directory "$ROOT_DIR" -f "$ROOT_DIR/compose.yaml" \
    exec -T postgres bash -c \
    'PGPASSWORD="$(cat /run/secrets/postgres_admin_password)" PGSSLMODE=verify-full PGSSLROOTCERT=/tmp/postgres-tls/server.crt psql -h 127.0.0.1 -U postgres -d monster_tamer -v ON_ERROR_STOP=1' <<SQL
UPDATE player_profile.player_profiles
SET initialized = TRUE, initialized_at = NOW(), updated_at = NOW()
WHERE player_id = '$player_id';
INSERT INTO collection_team.owned_monsters
    (id, player_id, species_id, level, current_hp, status, acquired_at, updated_at, version)
VALUES
    ('$heal_monster_id', '$player_id', '51111111-1111-4111-8111-000000000001', 10, 50, 'AVAILABLE', NOW(), NOW(), 0),
    ('$upgrade_monster_id', '$player_id', '51111111-1111-4111-8111-000000000003', 10, 282, 'AVAILABLE', NOW(), NOW(), 0),
    ('$battle_monster_1_id', '$player_id', '51111111-1111-4111-8111-000000000002', 80, 1793, 'AVAILABLE', NOW(), NOW(), 0),
    ('$battle_monster_2_id', '$player_id', '51111111-1111-4111-8111-000000000009', 80, 2115, 'AVAILABLE', NOW(), NOW(), 0),
    ('$battle_monster_3_id', '$player_id', '51111111-1111-4111-8111-000000000007', 80, 1446, 'AVAILABLE', NOW(), NOW(), 0);
INSERT INTO collection_team.teams (id, player_id, version, created_at, updated_at)
VALUES ('$gameplay_team_id', '$player_id', 1, NOW(), NOW());
INSERT INTO collection_team.team_slots (team_id, slot_position, player_id, owned_monster_id)
VALUES
    ('$gameplay_team_id', 1, '$player_id', '$battle_monster_1_id'),
    ('$gameplay_team_id', 2, '$player_id', '$battle_monster_2_id'),
    ('$gameplay_team_id', 3, '$player_id', '$battle_monster_3_id');
SQL

python3 - "$BASE_URL" "$CA_CERT" "$access_token" "$heal_monster_id" "$upgrade_monster_id" "$battle_monster_1_id" "$TEMP_DIR/gameplay.json" <<'PY'
import json
import ssl
import sys
import time
import urllib.error
import urllib.request
import uuid

base_url, ca_cert, token, heal_id, upgrade_id, full_hp_id, output_path = sys.argv[1:]
context = ssl.create_default_context(cafile=ca_cert)


def call(method, path, body=None, key=None, expected=(200,)):
    headers = {"Authorization": f"Bearer {token}", "Accept": "application/json"}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    if key is not None:
        headers["Idempotency-Key"] = key
    request = urllib.request.Request(base_url + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, context=context) as response:
            status = response.status
            payload = json.load(response)
    except urllib.error.HTTPError as error:
        status = error.code
        payload = json.load(error)
    assert status in expected, f"{method} {path}: expected {expected}, got {status}: {payload}"
    return payload


full_hp = call(
    "POST",
    "/api/v1/economy/purchases/heal",
    {"ownedMonsterId": full_hp_id, "potionTier": "BASE"},
    str(uuid.uuid4()),
    (422,),
)
assert full_hp["code"] == "MONSTER_ALREADY_FULL_HP"
insufficient = call(
    "POST",
    "/api/v1/economy/purchases/upgrade",
    {"ownedMonsterId": upgrade_id, "expectedSuccessfulUpgradeCount": 0},
    str(uuid.uuid4()),
    (422,),
)
assert insufficient["code"] == "INSUFFICIENT_FUNDS"

options_key = str(uuid.uuid4())
options = call("POST", "/api/v1/encounters/options", key=options_key)
assert len(options["options"]) == 1
start_key = str(uuid.uuid4())
start_body = {"optionGenerationId": options["optionGenerationId"]}
encounter = call("POST", "/api/v1/encounters", start_body, start_key, (201,))
replayed_start = call("POST", "/api/v1/encounters", start_body, start_key, (201,))
assert replayed_start["encounterId"] == encounter["encounterId"]
encounter_id = encounter["encounterId"]
first_action = None

for _ in range(100):
    if encounter["status"] != "ACTIVE":
        break
    active = next(monster for monster in encounter["teamMonsters"] if monster["active"])
    if encounter["phase"] == "AWAITING_SWITCH" or not active["alive"]:
        target = next(
            monster for monster in encounter["teamMonsters"]
            if monster["alive"] and not monster["active"]
        )
        action = {"type": "SWITCH", "targetOwnedMonsterId": target["ownedMonsterId"]}
    else:
        ability = max(active["abilities"], key=lambda item: item["power"] * item["accuracy"])
        action = {"type": "ATTACK", "abilityId": ability["id"]}
    command_id = str(uuid.uuid4())
    action.update({"commandId": command_id, "expectedVersion": encounter["version"]})
    result = call("POST", f"/api/v1/encounters/{encounter_id}/actions", action, command_id)
    if first_action is None:
        replay = call("POST", f"/api/v1/encounters/{encounter_id}/actions", action, command_id)
        assert replay["sequenceNumber"] == result["sequenceNumber"]
        assert replay["encounter"]["version"] == result["encounter"]["version"]
        first_action = result
        if result["encounter"]["status"] == "ACTIVE":
            reconnected = call("GET", "/api/v1/encounters/active")
            assert reconnected["active"] is True
            assert reconnected["encounter"]["encounterId"] == encounter_id
            assert reconnected["encounter"]["version"] == result["encounter"]["version"]
    encounter = result["encounter"]

assert encounter["status"] == "VICTORY", encounter
for _ in range(60):
    wallet = call("GET", "/api/v1/economy/wallet")
    if wallet["balanceCoins"] > 100:
        break
    time.sleep(1)
else:
    raise AssertionError("Encounter reward was not settled within 60 seconds")
rewarded_balance = wallet["balanceCoins"]

roster = call("GET", "/api/v1/roster/monsters")
fainted_count = sum(1 for monster in encounter["teamMonsters"] if not monster["alive"])
expected_min_roster = max(3, 5 - fainted_count)
assert roster["totalCount"] in (expected_min_roster, expected_min_roster + 1), roster
before_heal = next(monster for monster in roster["monsters"] if monster["id"] == heal_id)
heal_key = str(uuid.uuid4())
heal_body = {"ownedMonsterId": heal_id, "potionTier": "BASE"}
heal = call("POST", "/api/v1/economy/purchases/heal", heal_body, heal_key)
assert heal["healedAmountHp"] == 25
assert heal["currentHp"] == min(before_heal["maxHp"], before_heal["currentHp"] + 25)
assert heal["walletBalanceCoins"] == rewarded_balance - 100
heal_replay = call("POST", "/api/v1/economy/purchases/heal", heal_body, heal_key)
assert heal_replay["operationId"] == heal["operationId"]
assert heal_replay["walletBalanceCoins"] == heal["walletBalanceCoins"]

before_upgrade = next(monster for monster in roster["monsters"] if monster["id"] == upgrade_id)
upgrade_key = str(uuid.uuid4())
upgrade_body = {"ownedMonsterId": upgrade_id, "expectedSuccessfulUpgradeCount": 0}
upgrade = call("POST", "/api/v1/economy/purchases/upgrade", upgrade_body, upgrade_key)
assert upgrade["newLevel"] == before_upgrade["level"] + 1
assert upgrade["successfulUpgradeCount"] == 1
assert upgrade["walletBalanceCoins"] == rewarded_balance - 600
upgrade_replay = call("POST", "/api/v1/economy/purchases/upgrade", upgrade_body, upgrade_key)
assert upgrade_replay["operationId"] == upgrade["operationId"]
assert upgrade_replay["walletBalanceCoins"] == upgrade["walletBalanceCoins"]

final_wallet = call("GET", "/api/v1/economy/wallet")
assert final_wallet["balanceCoins"] == rewarded_balance - 600
final_roster = call("GET", "/api/v1/roster/monsters")
upgraded = next(monster for monster in final_roster["monsters"] if monster["id"] == upgrade_id)
assert upgraded["level"] == before_upgrade["level"] + 1
active = call("GET", "/api/v1/encounters/active")
assert active["active"] is False

with open(output_path, "w") as output:
    json.dump({
        "encounterId": encounter_id,
        "rewardedBalance": rewarded_balance,
        "finalBalance": final_wallet["balanceCoins"],
    }, output)
PY

settled_encounter_id="$(json_field encounterId < "$TEMP_DIR/gameplay.json")"
settlement_row="$(db_scalar "SELECT status || '|' || (base_reward_coins + duplicate_bonus_coins) FROM economy_progression.encounter_settlements WHERE encounter_id = '$settled_encounter_id'")"
[[ "$settlement_row" == COMPLETED\|* ]] || { echo "Encounter settlement did not complete: $settlement_row" >&2; exit 1; }
reward_coins="${settlement_row#*|}"

# Verify public GET /api/v1/economy/settlements/{encounterId} status, ownership (403), and missing (404)
curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/economy/settlements/$settled_encounter_id" > "$TEMP_DIR/settlement-status.json"
settlement_wallet_tx_id="$(python3 -c '
import json, sys, uuid
encounter_id = sys.argv[1]
reward_coins = int(sys.argv[2])
data = json.load(sys.stdin)
assert data["encounterId"] == encounter_id, data
assert data["status"] == "COMPLETED", data
assert data["outcome"] == "VICTORY", data
assert data["settledAt"], data
assert data["rewards"]["totalCoins"] == reward_coins, data
tx_id = data["rewards"]["walletTransactionId"]
assert tx_id, data
uuid.UUID(tx_id)
assert data["consequences"]["acquisitionOutcome"] in ("ACQUIRED", "UPGRADED", "DUPLICATE_BONUS_ELIGIBLE"), data
print(tx_id)
' "$settled_encounter_id" "$reward_coins" < "$TEMP_DIR/settlement-status.json")"

settlement_foreign_status="$(curl -sS -o "$TEMP_DIR/settlement-foreign.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H "Authorization: Bearer $access_token_b" \
    "$BASE_URL/api/v1/economy/settlements/$settled_encounter_id")"
[[ "$settlement_foreign_status" == "403" && "$(json_field code < "$TEMP_DIR/settlement-foreign.json")" == "OWNERSHIP_VIOLATION" ]] || {
    echo "Foreign settlement status check did not return 403 OWNERSHIP_VIOLATION (got $settlement_foreign_status)" >&2
    exit 1
}

settlement_missing_status="$(curl -sS -o "$TEMP_DIR/settlement-missing.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/economy/settlements/11111111-1111-4111-8111-111111111111")"
[[ "$settlement_missing_status" == "404" && "$(json_field code < "$TEMP_DIR/settlement-missing.json")" == "SETTLEMENT_NOT_FOUND" ]] || {
    echo "Missing settlement status check did not return 404 SETTLEMENT_NOT_FOUND (got $settlement_missing_status)" >&2
    exit 1
}

foreign_quote_status="$(curl -sS -o "$TEMP_DIR/foreign-quote.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H "Authorization: Bearer $access_token_b" \
    "$BASE_URL/api/v1/economy/upgrades/quote?ownedMonsterId=$upgrade_monster_id")"
[[ "$foreign_quote_status" == "403" && "$(json_field code < "$TEMP_DIR/foreign-quote.json")" == "OWNERSHIP_VIOLATION" ]] || {
    echo "Foreign monster upgrade quote did not return 403 OWNERSHIP_VIOLATION (got $foreign_quote_status)" >&2
    exit 1
}
rewarded_balance="$(json_field rewardedBalance < "$TEMP_DIR/gameplay.json")"
final_balance="$(json_field finalBalance < "$TEMP_DIR/gameplay.json")"
[[ "$rewarded_balance" == "$((100 + reward_coins))" ]] || { echo "Wallet does not match the persisted US-21 reward" >&2; exit 1; }
[[ "$final_balance" == "$((rewarded_balance - 600))" ]] || { echo "Purchase replay changed the final wallet balance" >&2; exit 1; }
[[ "$(db_scalar "SELECT COUNT(*) FROM economy_progression.wallet_transactions t JOIN economy_progression.encounter_settlements s ON s.id = t.operation_reference WHERE s.encounter_id = '$settled_encounter_id' AND t.transaction_type = 'ENCOUNTER_REWARD'")" == "1" ]] || {
    echo "Encounter reward ledger entry was not written exactly once" >&2
    exit 1
}
for _ in $(seq 1 30); do
    outbox_status="$(db_scalar "SELECT o.status FROM economy_progression.economy_outbox_events o JOIN economy_progression.encounter_settlements s ON s.id = o.aggregate_id WHERE s.encounter_id = '$settled_encounter_id'")"
    [[ "$outbox_status" == "PUBLISHED" ]] && break
    sleep 1
done
[[ "$outbox_status" == "PUBLISHED" ]] || { echo "Settlement outbox event was not published" >&2; exit 1; }

history_recorded=0
for _ in $(seq 1 30); do
    curl -sS --fail-with-body --cacert "$CA_CERT" \
        -H "Authorization: Bearer $access_token" \
        "$BASE_URL/api/v1/history/encounters" > "$TEMP_DIR/history-after.json"
    if python3 -c '
import json, sys
encounter_id = sys.argv[1]
reward_coins = int(sys.argv[2])
data = json.load(sys.stdin)
if data["totalCount"] == 1:
    entry = data["entries"][0]
    assert entry["encounterId"] == encounter_id, entry
    assert entry["outcome"] == "VICTORY", entry
    assert entry["rewards"]["totalCoins"] == reward_coins, entry
    sys.exit(0)
sys.exit(1)
' "$settled_encounter_id" "$reward_coins" < "$TEMP_DIR/history-after.json"; then
        history_recorded=1
        break
    fi
    sleep 1
done
[[ "$history_recorded" == "1" ]] || { echo "Settled encounter was not recorded in Encounter History within 30s" >&2; exit 1; }

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/history/encounters/$settled_encounter_id" > "$TEMP_DIR/history-detail.json"
python3 -c '
import json, sys
encounter_id = sys.argv[1]
reward_coins = int(sys.argv[2])
expected_wallet_tx_id = sys.argv[3]
detail = json.load(sys.stdin)
assert detail["encounterId"] == encounter_id, detail
assert detail["outcome"] == "VICTORY", detail
assert detail["rewards"]["totalCoins"] == reward_coins, detail
assert detail["rewards"]["walletTransactionId"] == expected_wallet_tx_id, detail
assert len(detail["team"]) == 3, detail
assert detail["opponent"]["abilities"], detail
' "$settled_encounter_id" "$reward_coins" "$settlement_wallet_tx_id" < "$TEMP_DIR/history-detail.json"

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/game/bootstrap" > "$TEMP_DIR/bff-ready-bootstrap.json"
python3 -c '
import json, sys
encounter_id = sys.argv[1]
expected_coins = int(sys.argv[2])
boot = json.load(sys.stdin)
assert boot["onboardingRequired"] is False, boot
assert boot["bootstrapState"] == "READY", boot
assert boot["economy"]["coins"] == expected_coins, boot
assert boot["collection"]["status"] == "AVAILABLE" and boot["collection"]["totalCount"] >= 3, boot
assert boot["collection"]["upgradeQuotesStatus"] == "AVAILABLE", boot
assert boot["team"]["status"] == "AVAILABLE" and len(boot["team"]["data"]["slots"]) >= 1, boot
assert boot["encounter"]["historyStatus"] == "AVAILABLE", boot
assert boot["encounter"]["latestCompletedEncounter"]["encounterId"] == encounter_id, boot
assert boot["warnings"] == [], boot
assert boot["degradedServices"] == [], boot
' "$settled_encounter_id" "$final_balance" < "$TEMP_DIR/bff-ready-bootstrap.json"

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token_b" \
    "$BASE_URL/api/v1/game/bootstrap" > "$TEMP_DIR/bff-player-b-bootstrap.json"
python3 -c '
import json, sys
boot = json.load(sys.stdin)
assert boot["onboardingRequired"] is False, boot
assert boot["bootstrapState"] == "READY", boot
assert boot["economy"]["coins"] == 0, boot
assert boot["collection"]["status"] == "AVAILABLE" and boot["collection"]["totalCount"] == 1, boot
assert boot["collection"]["upgradeQuotesStatus"] == "AVAILABLE", boot
assert boot["collection"]["monsters"][0]["speciesCode"] == "pyrokit", boot
assert boot["collection"]["monsters"][0]["nextUpgradeQuote"]["priceCoins"] == 500, boot
assert boot["team"]["status"] == "AVAILABLE", boot
assert boot["warnings"] == [], boot
assert boot["degradedServices"] == [], boot
' < "$TEMP_DIR/bff-player-b-bootstrap.json"

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/game/preparation" > "$TEMP_DIR/bff-preparation.json"
python3 -c '
import json, sys
expected_coins = int(sys.argv[1])
prep = json.load(sys.stdin)
assert prep["economy"]["coins"] == expected_coins, prep
assert prep["economy"]["potionsStatus"] == "AVAILABLE" and len(prep["economy"]["potions"]) == 3, prep
assert prep["collection"]["totalCount"] >= 3, prep
assert prep["collection"]["upgradeQuotesStatus"] == "AVAILABLE", prep
assert prep["activeEncounter"]["active"] is False, prep
assert prep["encounterPreview"]["status"] in ("AVAILABLE", "BLOCKED_INVALID_TEAM"), prep
assert prep["warnings"] == [], prep
assert prep["degradedServices"] == [], prep
' "$final_balance" < "$TEMP_DIR/bff-preparation.json"

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode 'grant_type=refresh_token' \
    --data-urlencode "client_id=$CLIENT_ID" \
    --data-urlencode "refresh_token=$refresh_token" \
    --data-urlencode 'scope=game:read' \
    "$TOKEN_ENDPOINT" > "$TEMP_DIR/refreshed.json"
python3 -c 'import json,sys; scopes=set(json.load(sys.stdin)["scope"].split()); assert "game:read" in scopes and "game:write" not in scopes' < "$TEMP_DIR/refreshed.json" || { echo "Refresh scope narrowing failed" >&2; exit 1; }
readonly_token="$(json_field access_token < "$TEMP_DIR/refreshed.json")"

encounter_scope_status="$(curl -sS -o "$TEMP_DIR/encounter-scope.json" -w '%{http_code}' --cacert "$CA_CERT" -X POST -H "Authorization: Bearer $readonly_token" "$BASE_URL/api/v1/encounters/options")"
[[ "$encounter_scope_status" == "403" && "$(json_field code < "$TEMP_DIR/encounter-scope.json")" == "INSUFFICIENT_SCOPE" ]] || {
    echo "Encounter POST with read-only scope did not return 403 INSUFFICIENT_SCOPE" >&2
    exit 1
}

economy_scope_status="$(curl -sS -o "$TEMP_DIR/economy-scope.json" -w '%{http_code}' --cacert "$CA_CERT" -X POST -H "Authorization: Bearer $readonly_token" -H "Idempotency-Key: scope-test-key" "$BASE_URL/api/v1/economy/daily-bonus/claim")"
[[ "$economy_scope_status" == "403" && "$(json_field code < "$TEMP_DIR/economy-scope.json")" == "INSUFFICIENT_SCOPE" ]] || {
    echo "Economy POST with read-only scope did not return 403 INSUFFICIENT_SCOPE" >&2
    exit 1
}

history_readonly_status="$(curl -sS -o "$TEMP_DIR/history-readonly.json" -w '%{http_code}' --cacert "$CA_CERT" -H "Authorization: Bearer $readonly_token" "$BASE_URL/api/v1/history/encounters")"
[[ "$history_readonly_status" == "200" ]] || {
    echo "History GET with read-only scope did not return 200 (got $history_readonly_status)" >&2
    exit 1
}

profile_readonly_status="$(curl -sS -o "$TEMP_DIR/profile-readonly.json" -w '%{http_code}' --cacert "$CA_CERT" -H "Authorization: Bearer $readonly_token" "$BASE_URL/api/v1/players/me")"
[[ "$profile_readonly_status" == "200" ]] || {
    echo "Profile GET with read-only scope did not return 200 (got $profile_readonly_status)" >&2
    exit 1
}

profile_scope_status="$(curl -sS -o "$TEMP_DIR/profile-scope.json" -w '%{http_code}' --cacert "$CA_CERT" -X PATCH -H "Authorization: Bearer $readonly_token" -H 'Content-Type: application/json' -d '{"displayName":"ScopeBlocked"}' "$BASE_URL/api/v1/players/me")"
[[ "$profile_scope_status" == "403" && "$(json_field code < "$TEMP_DIR/profile-scope.json")" == "INSUFFICIENT_SCOPE" ]] || {
    echo "Profile PATCH with read-only scope did not return 403 INSUFFICIENT_SCOPE (got $profile_scope_status)" >&2
    exit 1
}

replay_status="$(curl -sS -o "$TEMP_DIR/replay.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode 'grant_type=refresh_token' \
    --data-urlencode "client_id=$CLIENT_ID" \
    --data-urlencode "refresh_token=$refresh_token" \
    "$TOKEN_ENDPOINT")"
[[ "$replay_status" == "400" ]] || { echo "Refresh-token replay did not fail" >&2; exit 1; }
[[ "$(json_field error < "$TEMP_DIR/replay.json")" == "invalid_grant" ]] || { echo "Unexpected replay error" >&2; exit 1; }

curl -sS --fail --cacert "$CA_CERT" "$BASE_URL/realms/monster-tamer/protocol/openid-connect/certs" > /dev/null
curl -sS --fail --cacert "$CA_CERT" "$BASE_URL/realms/monster-tamer/.well-known/openid-configuration" > "$TEMP_DIR/discovery.json"
python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["issuer"].endswith("/realms/monster-tamer"); assert "S256" in d["code_challenge_methods_supported"]' < "$TEMP_DIR/discovery.json"

unknown_status="$(curl -sS -o "$TEMP_DIR/unknown.json" -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/not-a-service")"
[[ "$unknown_status" == "404" && "$(json_field code < "$TEMP_DIR/unknown.json")" == "RESOURCE_NOT_FOUND" ]] || {
    echo "Unknown API route did not return the expected Problem Details" >&2
    exit 1
}

tampered_token="${access_token}tampered"
tampered_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" \
    -H "Authorization: Bearer $tampered_token" "$BASE_URL/api/v1/game/bootstrap")"
[[ "$tampered_status" == "401" ]] || { echo "Tampered access token did not return 401" >&2; exit 1; }
if docker compose logs --no-color game-bff | grep -Fq "$tampered_token"; then
    echo "Game BFF logged a bearer token" >&2
    exit 1
fi
if docker compose logs --no-color traefik | grep -q '"RequestPath":'; then
    echo "Traefik logged a request path that can contain OAuth credentials" >&2
    exit 1
fi

echo "HTTPS Keycloak OIDC end-to-end smoke test passed"
