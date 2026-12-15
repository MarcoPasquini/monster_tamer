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
    local server=https://localhost:8443
    local realm=monster-tamer
    local configured=0
    local truststore="/tmp/keycloak-home/kcadm-truststore.p12"
    local truststore_password
    truststore_password="$(cat /proc/sys/kernel/random/uuid)"

    rm -f "$truststore"
    keytool -importcert -noprompt \
        -alias keycloak \
        -file /run/secrets/keycloak_tls_cert.pem \
        -keystore "$truststore" \
        -storetype PKCS12 \
        -storepass "$truststore_password" >/dev/null
    chmod 0600 "$truststore"
    kcadm config truststore --trustpass "$truststore_password" "$truststore"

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

    ensure_encounter_service_client() {
        local existing_id
        existing_id="$(kcadm get clients -r "$realm" -q "clientId=encounter" --fields id | sed -n 's/.*"id"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
        if [[ -n "$existing_id" ]]; then
            return 0
        fi
        kcadm create clients -r "$realm" -f - >/dev/null <<'EOF'
{
  "clientId": "encounter",
  "name": "Encounter service",
  "enabled": true,
  "protocol": "openid-connect",
  "publicClient": false,
  "standardFlowEnabled": false,
  "implicitFlowEnabled": false,
  "directAccessGrantsEnabled": false,
  "serviceAccountsEnabled": true,
  "authorizationServicesEnabled": false,
  "fullScopeAllowed": false,
  "attributes": {
    "client_credentials.use_refresh_token": "false",
    "oauth2.device.authorization.grant.enabled": "false",
    "oidc.ciba.grant.enabled": "false"
  },
  "defaultClientScopes": [],
  "optionalClientScopes": ["collection:read"],
  "protocolMappers": [
    {
      "name": "subject",
      "protocol": "openid-connect",
      "protocolMapper": "oidc-usermodel-property-mapper",
      "config": {
        "user.attribute": "id",
        "claim.name": "sub",
        "jsonType.label": "String",
        "id.token.claim": "true",
        "access.token.claim": "true",
        "introspection.token.claim": "true",
        "userinfo.token.claim": "true"
      }
    },
    {
      "name": "client-id",
      "protocol": "openid-connect",
      "protocolMapper": "oidc-hardcoded-claim-mapper",
      "config": {
        "claim.name": "client_id",
        "claim.value": "encounter",
        "jsonType.label": "String",
        "id.token.claim": "false",
        "access.token.claim": "true",
        "introspection.token.claim": "true"
      }
    }
  ]
}
EOF
    }

    ensure_encounter_service_client
    sync_service_client_secret collection-team /run/secrets/collection_team_client_secret
    sync_service_client_secret economy-progression /run/secrets/economy_service_client_secret
    sync_service_client_secret player-profile /run/secrets/player_profile_client_secret
    sync_service_client_secret encounter /run/secrets/encounter_service_client_secret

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

        ensure_web_client_mapper() {
            local mapper_name="$1"
            local mapper_definition="$2"
            local mapper_id
            mapper_id="$(printf '%s\n' "$mappers_compact" | grep -o "\"id\":\"[^\"]*\",\"name\":\"$mapper_name\"" | sed 's/.*"id":"\([^"]*\)".*/\1/' | head -n 1 || true)"
            if [[ -n "$mapper_id" ]]; then
                printf '%s\n' "$mapper_definition" | kcadm update "clients/$web_client_id/protocol-mappers/models/$mapper_id" -r "$realm" -f -
            else
                printf '%s\n' "$mapper_definition" | kcadm create "clients/$web_client_id/protocol-mappers/models" -r "$realm" -f - >/dev/null
            fi
        }

        ensure_web_client_mapper monster-tamer-api-audience '{
            "name": "monster-tamer-api-audience",
            "protocol": "openid-connect",
            "protocolMapper": "oidc-audience-mapper",
            "config": {
                "included.custom.audience": "monster-tamer-api",
                "id.token.claim": "false",
                "access.token.claim": "true",
                "introspection.token.claim": "true"
            }
        }'
        ensure_web_client_mapper subject '{
            "name": "subject",
            "protocol": "openid-connect",
            "protocolMapper": "oidc-usermodel-property-mapper",
            "config": {
                "user.attribute": "id",
                "claim.name": "sub",
                "jsonType.label": "String",
                "id.token.claim": "true",
                "access.token.claim": "true",
                "introspection.token.claim": "true",
                "userinfo.token.claim": "true"
            }
        }'
        ensure_web_client_mapper username '{
            "name": "username",
            "protocol": "openid-connect",
            "protocolMapper": "oidc-usermodel-property-mapper",
            "config": {
                "user.attribute": "username",
                "claim.name": "preferred_username",
                "jsonType.label": "String",
                "id.token.claim": "true",
                "access.token.claim": "true",
                "introspection.token.claim": "true",
                "userinfo.token.claim": "true"
            }
        }'
    fi

    kcadm update "realms/$realm" -s loginTheme=monster-tamer -s verifyEmail=false
    kcadm update users/profile -r "$realm" -f - >/dev/null <<'EOF'
{
  "attributes": [
    {
      "name": "username",
      "displayName": "${username}",
      "validations": {
        "length": {
          "min": 3,
          "max": 255
        },
        "username-prohibited-characters": {},
        "up-username-not-idn-homograph": {}
      },
      "permissions": {
        "view": ["admin", "user"],
        "edit": ["admin", "user"]
      },
      "multivalued": false
    },
    {
      "name": "email",
      "displayName": "${email}",
      "validations": {
        "email": {},
        "length": {
          "max": 255
        }
      },
      "required": {
        "roles": ["user"]
      },
      "permissions": {
        "view": ["admin", "user"],
        "edit": ["admin", "user"]
      },
      "multivalued": false
    },
    {
      "name": "firstName",
      "displayName": "${firstName}",
      "validations": {
        "length": {
          "max": 255
        },
        "person-name-prohibited-characters": {}
      },
      "permissions": {
        "view": ["admin"],
        "edit": ["admin"]
      },
      "multivalued": false
    },
    {
      "name": "lastName",
      "displayName": "${lastName}",
      "validations": {
        "length": {
          "max": 255
        },
        "person-name-prohibited-characters": {}
      },
      "permissions": {
        "view": ["admin"],
        "edit": ["admin"]
      },
      "multivalued": false
    }
  ],
  "groups": [
    {
      "name": "user-metadata",
      "displayHeader": "User metadata",
      "displayDescription": "Attributes, which refer to user metadata"
    }
  ]
}
EOF
    kcadm update authentication/required-actions/CONFIGURE_TOTP -r "$realm" -s defaultAction=true
    kcadm update authentication/required-actions/VERIFY_EMAIL -r "$realm" -s defaultAction=false
    sync_web_logout_redirects() {
        local logout_redirect_uris="$1"
        local client_json escaped_logout_redirect_uris
        client_json="$(kcadm get "clients/$web_client_id" -r "$realm")"
        if ! printf '%s\n' "$client_json" | grep -q '"post.logout.redirect.uris"'; then
            echo "Keycloak monster-tamer-web client has no post-logout redirect configuration" >&2
            return 1
        fi
        escaped_logout_redirect_uris="$(printf '%s' "$logout_redirect_uris" | sed 's/[\\&]/\\&/g')"
        printf '%s\n' "$client_json" | sed -E "s|\"post.logout.redirect.uris\"[[:space:]]*:[[:space:]]*\"[^\"]*\"|\"post.logout.redirect.uris\": \"${escaped_logout_redirect_uris}\"|" | kcadm update "clients/$web_client_id" -r "$realm" -f -
    }

    if [[ -n "${KEYCLOAK_WEB_REDIRECT_URI:-}" ]]; then
        if [[ -z "$web_client_id" ]]; then
            echo "Keycloak monster-tamer-web client was not imported" >&2
            return 1
        fi
        kcadm update "clients/$web_client_id" -r "$realm" \
            -s "redirectUris=[\"$KEYCLOAK_WEB_REDIRECT_URI\"]"
        sync_web_logout_redirects "${KEYCLOAK_WEB_LOGOUT_REDIRECT_URI:-${KEYCLOAK_PUBLIC_URL}/}"
    elif [[ -n "$web_client_id" ]]; then
        sync_web_logout_redirects "http://localhost:3000/##https://localhost:8443/"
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

    if [[ -n "${KEYCLOAK_SMTP_HOST:-}" ]]; then
        kcadm update "realms/$realm" \
            -s "smtpServer.host=${KEYCLOAK_SMTP_HOST}" \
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
    fi
}

configure_keycloak &
configuration_pid=$!

keycloak_pid=""
trap 'kill "$configuration_pid" "$keycloak_pid" 2>/dev/null || true' TERM INT

/opt/keycloak/bin/kc.sh start --optimized \
    --import-realm \
    --http-enabled=false \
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
