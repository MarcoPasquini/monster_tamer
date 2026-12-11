#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
BASE_URL="${BASE_URL:-https://localhost:8443}"
CA_CERT="${CA_CERT:-$ROOT_DIR/.local/secrets/traefik-tls-cert.pem}"
COLLECTION_CLIENT_SECRET_FILE="${COLLECTION_CLIENT_SECRET_FILE:-$ROOT_DIR/.local/secrets/collection-team-client-secret}"
ECONOMY_CLIENT_SECRET_FILE="${ECONOMY_CLIENT_SECRET_FILE:-$ROOT_DIR/.local/secrets/economy-service-client-secret}"
CLIENT_ID="monster-tamer-web"
REDIRECT_URI="http://localhost:3000/auth/callback"
PASSWORD="correct-horse"
USERNAME="smoke$(openssl rand -hex 6)"
TEMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TEMP_DIR"' EXIT

for command in curl openssl python3; do
    command -v "$command" >/dev/null 2>&1 || { echo "Required command not found: $command" >&2; exit 1; }
done

json_field() {
    python3 -c 'import json,sys; print(json.load(sys.stdin)[sys.argv[1]])' "$1"
}

register_status="$(curl -sS -o "$TEMP_DIR/register.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$USERNAME\",\"password\":\"$PASSWORD\"}" \
    "$BASE_URL/api/v1/auth/register")"
[[ "$register_status" == "201" ]] || { echo "Registration failed with status $register_status" >&2; exit 1; }

login_status="$(curl -sS -o "$TEMP_DIR/login.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -c "$TEMP_DIR/cookies" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$USERNAME\",\"password\":\"$PASSWORD\"}" \
    "$BASE_URL/api/v1/auth/login")"
[[ "$login_status" == "204" ]] || { echo "Login failed with status $login_status" >&2; exit 1; }

verifier="$(openssl rand -base64 48 | tr '+/' '-_' | tr -d '=\n')"
challenge="$(printf '%s' "$verifier" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=\n')"
authorize_status="$(curl -sS -o "$TEMP_DIR/authorize.json" -D "$TEMP_DIR/authorize-headers" -w '%{http_code}' \
    --cacert "$CA_CERT" -b "$TEMP_DIR/cookies" --get \
    --data-urlencode 'response_type=code' \
    --data-urlencode "client_id=$CLIENT_ID" \
    --data-urlencode "redirect_uri=$REDIRECT_URI" \
    --data-urlencode 'scope=game:read game:write' \
    --data-urlencode 'state=smoke-state' \
    --data-urlencode "code_challenge=$challenge" \
    --data-urlencode 'code_challenge_method=S256' \
    "$BASE_URL/oauth2/authorize")"
[[ "$authorize_status" == "302" ]] || { echo "Authorization failed with status $authorize_status" >&2; exit 1; }

location="$(awk 'tolower($1) == "location:" {print $2}' "$TEMP_DIR/authorize-headers" | tr -d '\r')"
read -r code returned_state < <(python3 -c 'import sys,urllib.parse as u; q=u.parse_qs(u.urlparse(sys.argv[1]).query); print(q["code"][0],q["state"][0])' "$location")
[[ "$returned_state" == "smoke-state" ]] || { echo "OAuth state mismatch" >&2; exit 1; }

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode 'grant_type=authorization_code' \
    --data-urlencode "client_id=$CLIENT_ID" \
    --data-urlencode "code=$code" \
    --data-urlencode "redirect_uri=$REDIRECT_URI" \
    --data-urlencode "code_verifier=$verifier" \
    "$BASE_URL/oauth2/token" > "$TEMP_DIR/token.json"
access_token="$(json_field access_token < "$TEMP_DIR/token.json")"
refresh_token="$(json_field refresh_token < "$TEMP_DIR/token.json")"

bff_status="$(curl -sS -o "$TEMP_DIR/bff.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H "Authorization: Bearer $access_token" \
    "$BASE_URL/api/v1/game/bootstrap")"
[[ "$bff_status" == "404" ]] || { echo "Authenticated BFF route returned $bff_status instead of 404" >&2; exit 1; }
[[ "$(json_field code < "$TEMP_DIR/bff.json")" == "RESOURCE_NOT_FOUND" ]] || { echo "Unexpected BFF error" >&2; exit 1; }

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
[[ "$(json_field coinsGranted < "$TEMP_DIR/daily-bonus-claim.json")" == "100" ]] || { echo "Daily bonus amount was not 100" >&2; exit 1; }
[[ "$(json_field walletBalanceCoins < "$TEMP_DIR/daily-bonus-claim.json")" == "100" ]] || { echo "Daily bonus was not credited to the wallet" >&2; exit 1; }

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H "Authorization: Bearer $access_token" -H "Idempotency-Key: $claim_key" \
    -X POST "$BASE_URL/api/v1/economy/daily-bonus/claim" > "$TEMP_DIR/daily-bonus-retry.json"
[[ "$(json_field walletBalanceCoins < "$TEMP_DIR/daily-bonus-retry.json")" == "100" ]] || { echo "Daily bonus idempotent retry changed the balance" >&2; exit 1; }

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

unauthenticated_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/game/bootstrap")"
[[ "$unauthenticated_status" == "401" ]] || { echo "Unauthenticated BFF route did not return 401" >&2; exit 1; }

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

internal_public_status="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$CA_CERT" -X POST -H "Authorization: Bearer $access_token" "$BASE_URL/internal/v1/collection/starters")"
[[ "$internal_public_status" != "200" && "$internal_public_status" != "201" ]] || {
    echo "Internal collection endpoint should not be routed publicly" >&2
    exit 1
}

if [[ -f "$COLLECTION_CLIENT_SECRET_FILE" ]]; then
    collection_client_secret="$(cat "$COLLECTION_CLIENT_SECRET_FILE")"
    printf 'user = "collection-team:%s"\n' "$collection_client_secret" | \
        curl -sS --fail-with-body --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=catalog:read' \
            "$BASE_URL/oauth2/token" > "$TEMP_DIR/service-token.json"
    service_access_token="$(python3 -c '
import base64, json, sys
body = json.load(sys.stdin)
assert body["token_type"] == "Bearer", body
assert body["scope"] == "catalog:read", body
assert "refresh_token" not in body, body
token = body["access_token"]
payload = token.split(".")[1]
payload += "=" * (-len(payload) % 4)
claims = json.loads(base64.urlsafe_b64decode(payload))
assert claims["sub"] == "collection-team", claims
assert claims["client_id"] == "collection-team", claims
assert claims["aud"] in ("monster-catalog-internal", ["monster-catalog-internal"]), claims
assert claims["scope"] == "catalog:read", claims
print(token)
' < "$TEMP_DIR/service-token.json")"

    internal_catalog_meta="$(curl -sS -o "$TEMP_DIR/internal-catalog-public.out" -w '%{http_code} %{content_type}' \
        --cacert "$CA_CERT" \
        -H "Authorization: Bearer $service_access_token" \
        "$BASE_URL/internal/v1/catalog/species")"
    if [[ "$internal_catalog_meta" == 200*application/json* ]] || grep -Fq '"pyrokit"' "$TEMP_DIR/internal-catalog-public.out"; then
        echo "Internal catalog endpoint should not be routed publicly ($internal_catalog_meta)" >&2
        exit 1
    fi

    bad_secret_status="$(curl -sS -o "$TEMP_DIR/bad-service-secret.json" -w '%{http_code}' \
        --cacert "$CA_CERT" \
        -u 'collection-team:wrong-secret' \
        -H 'Content-Type: application/x-www-form-urlencoded' \
        --data-urlencode 'grant_type=client_credentials' \
        --data-urlencode 'scope=catalog:read' \
        "$BASE_URL/oauth2/token")"
    [[ "$bad_secret_status" == "401" && "$(json_field error < "$TEMP_DIR/bad-service-secret.json")" == "invalid_client" ]] || {
        echo "Invalid service client secret did not return 401 invalid_client" >&2
        exit 1
    }

    bad_scope_status="$(printf 'user = "collection-team:%s"\n' "$collection_client_secret" | \
        curl -sS -o "$TEMP_DIR/bad-service-scope.json" -w '%{http_code}' \
            --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=catalog:read collection:write' \
            "$BASE_URL/oauth2/token")"
    [[ "$bad_scope_status" == "400" && "$(json_field error < "$TEMP_DIR/bad-service-scope.json")" == "invalid_scope" ]] || {
        echo "Excessive service client scope did not return 400 invalid_scope" >&2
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
fi

if [[ -f "$ECONOMY_CLIENT_SECRET_FILE" ]]; then
    economy_client_secret="$(cat "$ECONOMY_CLIENT_SECRET_FILE")"
    printf 'user = "economy-progression:%s"\n' "$economy_client_secret" | \
        curl -sS --fail-with-body --cacert "$CA_CERT" -K - \
            -H 'Content-Type: application/x-www-form-urlencoded' \
            --data-urlencode 'grant_type=client_credentials' \
            --data-urlencode 'scope=collection:read collection:write' \
            "$BASE_URL/oauth2/token" > "$TEMP_DIR/economy-service-token.json"
    python3 -c '
import base64, json, sys
body = json.load(sys.stdin)
assert body["token_type"] == "Bearer", body
assert set(body["scope"].split()) == {"collection:read", "collection:write"}, body
assert "refresh_token" not in body, body
payload = body["access_token"].split(".")[1]
payload += "=" * (-len(payload) % 4)
claims = json.loads(base64.urlsafe_b64decode(payload))
assert claims["sub"] == "economy-progression", claims
assert claims["client_id"] == "economy-progression", claims
assert claims["aud"] in ("collection-team-internal", ["collection-team-internal"]), claims
assert set(claims["scope"].split()) == {"collection:read", "collection:write"}, claims
' < "$TEMP_DIR/economy-service-token.json"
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

curl -sS --fail-with-body --cacert "$CA_CERT" \
    -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode 'grant_type=refresh_token' \
    --data-urlencode "client_id=$CLIENT_ID" \
    --data-urlencode "refresh_token=$refresh_token" \
    --data-urlencode 'scope=game:read' \
    "$BASE_URL/oauth2/token" > "$TEMP_DIR/refreshed.json"
[[ "$(json_field scope < "$TEMP_DIR/refreshed.json")" == "game:read" ]] || { echo "Refresh scope narrowing failed" >&2; exit 1; }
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

replay_status="$(curl -sS -o "$TEMP_DIR/replay.json" -w '%{http_code}' \
    --cacert "$CA_CERT" -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode 'grant_type=refresh_token' \
    --data-urlencode "client_id=$CLIENT_ID" \
    --data-urlencode "refresh_token=$refresh_token" \
    "$BASE_URL/oauth2/token")"
[[ "$replay_status" == "400" ]] || { echo "Refresh-token replay did not fail" >&2; exit 1; }
[[ "$(json_field error < "$TEMP_DIR/replay.json")" == "invalid_grant" ]] || { echo "Unexpected replay error" >&2; exit 1; }

curl -sS --fail --cacert "$CA_CERT" "$BASE_URL/.well-known/jwks.json" > /dev/null
curl -sS --fail --cacert "$CA_CERT" "$BASE_URL/.well-known/oauth-authorization-server" > /dev/null

unknown_status="$(curl -sS -o "$TEMP_DIR/unknown.json" -w '%{http_code}' --cacert "$CA_CERT" "$BASE_URL/api/v1/not-a-service")"
[[ "$unknown_status" == "404" && "$(json_field code < "$TEMP_DIR/unknown.json")" == "RESOURCE_NOT_FOUND" ]] || {
    echo "Unknown API route did not return the expected Problem Details" >&2
    exit 1
}

echo "HTTPS OAuth smoke test passed"
