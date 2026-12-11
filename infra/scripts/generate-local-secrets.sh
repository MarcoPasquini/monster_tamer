#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SECRETS_DIR="$ROOT_DIR/.local/secrets"
mkdir -p "$SECRETS_DIR"
chmod 700 "$SECRETS_DIR"

for command in openssl keytool java; do
    if ! command -v "$command" >/dev/null 2>&1; then
        echo "Required command not found: $command" >&2
        exit 1
    fi
done

create_password() {
    local file="$1"
    if [[ ! -f "$file" ]]; then
        openssl rand -hex 32 > "$file"
        chmod 0444 "$file"
    fi
}

create_password "$SECRETS_DIR/postgres-admin-password"
create_password "$SECRETS_DIR/keycloak-db-password"
create_password "$SECRETS_DIR/keycloak-admin-password"
create_password "$SECRETS_DIR/keycloak-tls-keystore-password"
create_password "$SECRETS_DIR/economy-service-client-secret"
create_password "$SECRETS_DIR/iam-db-password"
create_password "$SECRETS_DIR/catalog-db-password"
create_password "$SECRETS_DIR/catalog-tls-keystore-password"
create_password "$SECRETS_DIR/economy-db-password"
create_password "$SECRETS_DIR/economy-tls-keystore-password"
create_password "$SECRETS_DIR/economy-truststore-password"
create_password "$SECRETS_DIR/catalog-truststore-password"
create_password "$SECRETS_DIR/collection-db-password"
create_password "$SECRETS_DIR/collection-tls-keystore-password"
create_password "$SECRETS_DIR/collection-truststore-password"
create_password "$SECRETS_DIR/encounter-db-password"
create_password "$SECRETS_DIR/encounter-tls-keystore-password"
create_password "$SECRETS_DIR/encounter-truststore-password"
create_password "$SECRETS_DIR/history-db-password"
create_password "$SECRETS_DIR/history-tls-keystore-password"
create_password "$SECRETS_DIR/history-truststore-password"
create_password "$SECRETS_DIR/profile-db-password"
create_password "$SECRETS_DIR/profile-tls-keystore-password"
create_password "$SECRETS_DIR/profile-truststore-password"
create_password "$SECRETS_DIR/rabbitmq-password"
create_password "$SECRETS_DIR/rabbitmq-tls-keystore-password"
create_password "$SECRETS_DIR/bff-tls-keystore-password"
create_password "$SECRETS_DIR/bff-truststore-password"
create_password "$SECRETS_DIR/traefik-tls-keystore-password"

for optional_secret in google-client-secret facebook-client-secret keycloak-smtp-password; do
    if [[ ! -f "$SECRETS_DIR/$optional_secret" ]]; then
        : > "$SECRETS_DIR/$optional_secret"
        chmod 0444 "$SECRETS_DIR/$optional_secret"
    fi
done

if [[ ! -f "$SECRETS_DIR/collection-team-client-secret" ]]; then
    create_password "$SECRETS_DIR/collection-team-client-secret"
    rm -f "$SECRETS_DIR/collection-team-client-secret-hash"
fi
if [[ ! -f "$SECRETS_DIR/collection-team-client-secret-hash" ]]; then
    java "$ROOT_DIR/infra/scripts/bcrypt-hash.java" \
        < "$SECRETS_DIR/collection-team-client-secret" \
        > "$SECRETS_DIR/collection-team-client-secret-hash"
    chmod 0444 "$SECRETS_DIR/collection-team-client-secret-hash"
fi

if [[ ! -f "$SECRETS_DIR/economy-service-client-secret" ]]; then
    create_password "$SECRETS_DIR/economy-service-client-secret"
    rm -f "$SECRETS_DIR/economy-service-client-secret-hash"
fi
if [[ ! -f "$SECRETS_DIR/economy-service-client-secret-hash" ]]; then
    java "$ROOT_DIR/infra/scripts/bcrypt-hash.java" \
        < "$SECRETS_DIR/economy-service-client-secret" \
        > "$SECRETS_DIR/economy-service-client-secret-hash"
    chmod 0444 "$SECRETS_DIR/economy-service-client-secret-hash"
fi

if [[ ! -f "$SECRETS_DIR/player-profile-client-secret" ]]; then
    create_password "$SECRETS_DIR/player-profile-client-secret"
    rm -f "$SECRETS_DIR/player-profile-client-secret-hash"
fi
if [[ ! -f "$SECRETS_DIR/player-profile-client-secret-hash" ]]; then
    java "$ROOT_DIR/infra/scripts/bcrypt-hash.java" \
        < "$SECRETS_DIR/player-profile-client-secret" \
        > "$SECRETS_DIR/player-profile-client-secret-hash"
    chmod 0444 "$SECRETS_DIR/player-profile-client-secret-hash"
fi

if [[ ! -f "$SECRETS_DIR/player-profile-economy-client-secret" ]]; then
    create_password "$SECRETS_DIR/player-profile-economy-client-secret"
    rm -f "$SECRETS_DIR/player-profile-economy-client-secret-hash"
fi
if [[ ! -f "$SECRETS_DIR/player-profile-economy-client-secret-hash" ]]; then
    java "$ROOT_DIR/infra/scripts/bcrypt-hash.java" \
        < "$SECRETS_DIR/player-profile-economy-client-secret" \
        > "$SECRETS_DIR/player-profile-economy-client-secret-hash"
    chmod 0444 "$SECRETS_DIR/player-profile-economy-client-secret-hash"
fi

if [[ ! -f "$SECRETS_DIR/player-profile-iam-client-secret" ]]; then
    create_password "$SECRETS_DIR/player-profile-iam-client-secret"
    rm -f "$SECRETS_DIR/player-profile-iam-client-secret-hash"
fi
if [[ ! -f "$SECRETS_DIR/player-profile-iam-client-secret-hash" ]]; then
    java "$ROOT_DIR/infra/scripts/bcrypt-hash.java" \
        < "$SECRETS_DIR/player-profile-iam-client-secret" \
        > "$SECRETS_DIR/player-profile-iam-client-secret-hash"
    chmod 0444 "$SECRETS_DIR/player-profile-iam-client-secret-hash"
fi



create_certificate() {
    local name="$1"
    local secret_prefix="$2"
    local key="$SECRETS_DIR/$secret_prefix-tls-key.pem"
    local cert="$SECRETS_DIR/$secret_prefix-tls-cert.pem"
    local keystore="$SECRETS_DIR/$secret_prefix-tls-keystore.p12"
    local password_file="$SECRETS_DIR/$secret_prefix-tls-keystore-password"

    if [[ -f "$key" && -f "$cert" && -f "$keystore" ]]; then
        return
    fi

    openssl req -x509 -newkey rsa:3072 -nodes -days 3650 \
        -keyout "$key" -out "$cert" \
        -subj "/CN=$name" \
        -addext "subjectAltName=DNS:$name,DNS:localhost" >/dev/null 2>&1
    openssl pkcs12 -export \
        -inkey "$key" -in "$cert" -out "$keystore" \
        -passout "pass:$(cat "$password_file")" >/dev/null 2>&1
    chmod 0444 "$key" "$keystore"
    chmod 644 "$cert"
}

import_cert_if_missing() {
    local keystore="$1"
    local password_file="$2"
    local alias_name="$3"
    local cert_file="$4"

    if [[ ! -f "$cert_file" ]]; then
        return
    fi
    if [[ -f "$keystore" ]]; then
        if keytool -list -alias "$alias_name" -keystore "$keystore" -storetype PKCS12 \
            -storepass "$(cat "$password_file")" >/dev/null 2>&1; then
            return
        fi
        chmod 0644 "$keystore"
    fi
    keytool -importcert -noprompt \
        -alias "$alias_name" -file "$cert_file" \
        -keystore "$keystore" \
        -storetype PKCS12 \
        -storepass "$(cat "$password_file")" >/dev/null 2>&1
    chmod 0444 "$keystore"
}

create_certificate keycloak keycloak
create_certificate player-profile profile
create_certificate monster-catalog catalog
create_certificate collection-team collection
create_certificate encounter encounter
create_certificate encounter-history history
create_certificate rabbitmq rabbitmq
create_certificate economy-progression economy
create_certificate game-bff bff
create_certificate traefik traefik

import_cert_if_missing "$SECRETS_DIR/catalog-truststore.p12" "$SECRETS_DIR/catalog-truststore-password" keycloak "$SECRETS_DIR/keycloak-tls-cert.pem"

import_cert_if_missing "$SECRETS_DIR/collection-truststore.p12" "$SECRETS_DIR/collection-truststore-password" keycloak "$SECRETS_DIR/keycloak-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/collection-truststore.p12" "$SECRETS_DIR/collection-truststore-password" monster-catalog "$SECRETS_DIR/catalog-tls-cert.pem"

import_cert_if_missing "$SECRETS_DIR/economy-truststore.p12" "$SECRETS_DIR/economy-truststore-password" keycloak "$SECRETS_DIR/keycloak-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/economy-truststore.p12" "$SECRETS_DIR/economy-truststore-password" collection-team "$SECRETS_DIR/collection-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/economy-truststore.p12" "$SECRETS_DIR/economy-truststore-password" rabbitmq "$SECRETS_DIR/rabbitmq-tls-cert.pem"

import_cert_if_missing "$SECRETS_DIR/encounter-truststore.p12" "$SECRETS_DIR/encounter-truststore-password" keycloak "$SECRETS_DIR/keycloak-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/encounter-truststore.p12" "$SECRETS_DIR/encounter-truststore-password" monster-catalog "$SECRETS_DIR/catalog-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/encounter-truststore.p12" "$SECRETS_DIR/encounter-truststore-password" rabbitmq "$SECRETS_DIR/rabbitmq-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/encounter-truststore.p12" "$SECRETS_DIR/encounter-truststore-password" collection-team "$SECRETS_DIR/collection-tls-cert.pem"

import_cert_if_missing "$SECRETS_DIR/history-truststore.p12" "$SECRETS_DIR/history-truststore-password" keycloak "$SECRETS_DIR/keycloak-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/history-truststore.p12" "$SECRETS_DIR/history-truststore-password" rabbitmq "$SECRETS_DIR/rabbitmq-tls-cert.pem"

import_cert_if_missing "$SECRETS_DIR/profile-truststore.p12" "$SECRETS_DIR/profile-truststore-password" keycloak "$SECRETS_DIR/keycloak-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/profile-truststore.p12" "$SECRETS_DIR/profile-truststore-password" collection-team "$SECRETS_DIR/collection-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/profile-truststore.p12" "$SECRETS_DIR/profile-truststore-password" economy-progression "$SECRETS_DIR/economy-tls-cert.pem"

import_cert_if_missing "$SECRETS_DIR/bff-truststore.p12" "$SECRETS_DIR/bff-truststore-password" keycloak "$SECRETS_DIR/keycloak-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/bff-truststore.p12" "$SECRETS_DIR/bff-truststore-password" player-profile "$SECRETS_DIR/profile-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/bff-truststore.p12" "$SECRETS_DIR/bff-truststore-password" encounter "$SECRETS_DIR/encounter-tls-cert.pem"
import_cert_if_missing "$SECRETS_DIR/bff-truststore.p12" "$SECRETS_DIR/bff-truststore-password" encounter-history "$SECRETS_DIR/history-tls-cert.pem"

chmod 0444 "$SECRETS_DIR"/*
echo "Local secrets are ready in $SECRETS_DIR"
