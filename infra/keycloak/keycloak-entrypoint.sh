#!/usr/bin/env bash
set -euo pipefail

mkdir -p /tmp/keycloak-home
export HOME=/tmp/keycloak-home
export JAVA_OPTS="${JAVA_OPTS:-} -Duser.home=/tmp/keycloak-home"
kcadm() {
    /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/keycloak-home/kcadm.config
}

read_secret() {
    local path="$1"
    if [[ -f "$path" ]]; then
        tr -d '\r\n' < "$path"
    fi
}

export KC_BOOTSTRAP_ADMIN_USERNAME="${KEYCLOAK_ADMIN_USERNAME:-admin}"
KC_BOOTSTRAP_ADMIN_PASSWORD="$(read_secret /run/secrets/keycloak_admin_password)"
if [[ -z "$KC_BOOTSTRAP_ADMIN_PASSWORD" ]]; then
    echo "Keycloak bootstrap admin password is required" >&2
    exit 1
fi
export KC_BOOTSTRAP_ADMIN_PASSWORD
KC_DB_PASSWORD="$(read_secret /run/secrets/keycloak_db_password)"
export KC_DB_PASSWORD

configure_keycloak() {
    local server=http://127.0.0.1:8080
    local realm=monster-tamer
    local configured=0

    for _ in {1..90}; do
        if kcadm config credentials \
            --server "$server" \
            --realm master \
            --user "$KC_BOOTSTRAP_ADMIN_USERNAME" \
            --password "$KC_BOOTSTRAP_ADMIN_PASSWORD"; then
            configured=1
            break
        fi
        sleep 2
    done
    if [[ "$configured" != "1" ]]; then
        echo "Keycloak administration did not become available" >&2
        return 1
    fi

    sync_service_client_secret() {
        local client_name="$1"
        local secret_path="$2"
        local service_secret
        service_secret="$(read_secret "$secret_path")"
        if [[ -z "$service_secret" ]]; then
            return 0
        fi
        local client_id
        client_id="$(kcadm get clients -r "$realm" -q "clientId=$client_name" --fields id | sed -n 's/.*"id"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
        if [[ -z "$client_id" ]]; then
            echo "Keycloak $client_name client was not imported" >&2
            return 1
        fi
        kcadm update "clients/$client_id" -r "$realm" -s "secret=$service_secret"
    }

    sync_service_client_secret collection-team /run/secrets/collection_team_client_secret
    sync_service_client_secret economy-progression /run/secrets/economy_service_client_secret
    sync_service_client_secret player-profile /run/secrets/player_profile_client_secret

    local legacy_group_id legacy_role web_client_id mappers_compact legacy_mapper legacy_mapper_id
    legacy_group_id="$(kcadm get groups -r "$realm" -q exact=true -q search=clans --fields id | sed -n 's/.*"id"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
    if [[ -n "$legacy_group_id" ]]; then
        kcadm delete "groups/$legacy_group_id" -r "$realm"
    fi
    for legacy_role in clan-member clan-leader; do
        kcadm delete "roles/$legacy_role" -r "$realm" >/dev/null 2>&1 || true
    done

    web_client_id="$(kcadm get clients -r "$realm" -q clientId=monster-tamer-web --fields id | sed -n 's/.*"id"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
    if [[ -n "$web_client_id" ]]; then
        mappers_compact="$(kcadm get "clients/$web_client_id/protocol-mappers/models" -r "$realm" --fields id,name | tr -d '\n\r ')"
        for legacy_mapper in clan-groups realm-roles; do
            legacy_mapper_id="$(printf '%s\n' "$mappers_compact" | grep -o "\"id\":\"[^\"]*\",\"name\":\"$legacy_mapper\"" | sed 's/.*"id":"\([^"]*\)".*/\1/' | head -n 1 || true)"
            if [[ -n "$legacy_mapper_id" ]]; then
                kcadm delete "clients/$web_client_id/protocol-mappers/models/$legacy_mapper_id" -r "$realm"
            fi
        done
    fi

    kcadm update "realms/$realm" -s attributes.userProfileEnabled=false -s loginTheme=monster-tamer
    kcadm update authentication/required-actions/CONFIGURE_TOTP -r "$realm" -s defaultAction=true
    kcadm update authentication/required-actions/VERIFY_EMAIL -r "$realm" -s defaultAction=true
    if [[ -n "${KEYCLOAK_WEB_REDIRECT_URI:-}" ]]; then
        if [[ -z "$web_client_id" ]]; then
            echo "Keycloak monster-tamer-web client was not imported" >&2
            return 1
        fi
        kcadm update "clients/$web_client_id" -r "$realm" \
            -s "redirectUris=[\"$KEYCLOAK_WEB_REDIRECT_URI\"]" \
            -s "attributes.post.logout.redirect.uris=${KEYCLOAK_WEB_LOGOUT_REDIRECT_URI:-$KEYCLOAK_WEB_REDIRECT_URI}"
    fi

    local provider provider_id provider_secret provider_client_id
    for provider in google facebook; do
        provider_id="${provider^^}_CLIENT_ID"
        provider_client_id="${!provider_id:-}"
        provider_secret="$(read_secret "/run/secrets/${provider}_client_secret")"
        if [[ -n "$provider_client_id" && -n "$provider_secret" ]]; then
            kcadm update "identity-provider/instances/$provider" -r "$realm" \
                -s enabled=true \
                -s "config.clientId=$provider_client_id" \
                -s "config.clientSecret=$provider_secret"
        fi
    done

    kcadm update "realms/$realm" \
        -s "smtpServer.host=${KEYCLOAK_SMTP_HOST:-mailpit}" \
        -s "smtpServer.port=${KEYCLOAK_SMTP_PORT:-1025}" \
        -s "smtpServer.from=${KEYCLOAK_SMTP_FROM:-noreply@monster-tamer.local}" \
        -s "smtpServer.starttls=${KEYCLOAK_SMTP_STARTTLS:-false}" \
        -s "smtpServer.ssl=${KEYCLOAK_SMTP_SSL:-false}" \
        -s "smtpServer.auth=${KEYCLOAK_SMTP_AUTH:-false}"

    if [[ "${KEYCLOAK_SMTP_AUTH:-false}" == "true" ]]; then
        kcadm update "realms/$realm" \
            -s "smtpServer.user=${KEYCLOAK_SMTP_USERNAME}" \
            -s "smtpServer.password=$(read_secret /run/secrets/keycloak_smtp_password)"
    fi
}

configure_keycloak &
configuration_pid=$!

keycloak_pid=""
trap 'kill "$configuration_pid" "$keycloak_pid" 2>/dev/null || true' TERM INT

/opt/keycloak/bin/kc.sh start --optimized \
    --import-realm \
    --http-enabled=true \
    --http-port=8080 \
    --https-port=8443 \
    --hostname="${KEYCLOAK_PUBLIC_URL:-https://localhost:8443}" \
    --proxy-headers=forwarded \
    --hostname-strict=false \
    --https-certificate-file=/run/secrets/keycloak_tls_cert.pem \
    --https-certificate-key-file=/run/secrets/keycloak_tls_key.pem &
keycloak_pid=$!

set +e
wait "$configuration_pid"
status=$?
set -e
if [[ "$status" != "0" ]]; then
    kill "$keycloak_pid" 2>/dev/null || true
    exit "$status"
fi

set +e
wait "$keycloak_pid"
status=$?
set -e
kill "$configuration_pid" 2>/dev/null || true
exit "$status"
