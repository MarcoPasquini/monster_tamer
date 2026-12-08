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
create_password "$SECRETS_DIR/iam-db-password"
create_password "$SECRETS_DIR/iam-tls-keystore-password"
create_password "$SECRETS_DIR/catalog-db-password"
create_password "$SECRETS_DIR/catalog-tls-keystore-password"
create_password "$SECRETS_DIR/catalog-truststore-password"
create_password "$SECRETS_DIR/collection-db-password"
create_password "$SECRETS_DIR/collection-tls-keystore-password"
create_password "$SECRETS_DIR/collection-truststore-password"
create_password "$SECRETS_DIR/bff-tls-keystore-password"
create_password "$SECRETS_DIR/bff-truststore-password"
create_password "$SECRETS_DIR/traefik-tls-keystore-password"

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

if [[ ! -f "$SECRETS_DIR/iam-signing-key.pem" ]]; then
    openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$SECRETS_DIR/iam-signing-key.pem" >/dev/null 2>&1
    chmod 0444 "$SECRETS_DIR/iam-signing-key.pem"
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

create_certificate iam iam
create_certificate monster-catalog catalog
create_certificate collection-team collection
create_certificate game-bff bff
create_certificate traefik traefik

if [[ ! -f "$SECRETS_DIR/catalog-truststore.p12" ]]; then
    keytool -importcert -noprompt \
        -alias iam -file "$SECRETS_DIR/iam-tls-cert.pem" \
        -keystore "$SECRETS_DIR/catalog-truststore.p12" \
        -storetype PKCS12 \
        -storepass "$(cat "$SECRETS_DIR/catalog-truststore-password")" >/dev/null 2>&1
    chmod 0444 "$SECRETS_DIR/catalog-truststore.p12"
fi

if [[ ! -f "$SECRETS_DIR/collection-truststore.p12" ]]; then
    keytool -importcert -noprompt \
        -alias iam -file "$SECRETS_DIR/iam-tls-cert.pem" \
        -keystore "$SECRETS_DIR/collection-truststore.p12" \
        -storetype PKCS12 \
        -storepass "$(cat "$SECRETS_DIR/collection-truststore-password")" >/dev/null 2>&1
    keytool -importcert -noprompt \
        -alias monster-catalog -file "$SECRETS_DIR/catalog-tls-cert.pem" \
        -keystore "$SECRETS_DIR/collection-truststore.p12" \
        -storetype PKCS12 \
        -storepass "$(cat "$SECRETS_DIR/collection-truststore-password")" >/dev/null 2>&1
    chmod 0444 "$SECRETS_DIR/collection-truststore.p12"
fi

if [[ ! -f "$SECRETS_DIR/bff-truststore.p12" ]]; then
    keytool -importcert -noprompt \
        -alias iam -file "$SECRETS_DIR/iam-tls-cert.pem" \
        -keystore "$SECRETS_DIR/bff-truststore.p12" \
        -storetype PKCS12 \
        -storepass "$(cat "$SECRETS_DIR/bff-truststore-password")" >/dev/null 2>&1
    chmod 0444 "$SECRETS_DIR/bff-truststore.p12"
fi

chmod 0444 "$SECRETS_DIR"/*
echo "Local secrets are ready in $SECRETS_DIR"
