#!/usr/bin/env bash
set -euo pipefail

DEPLOY_ROOT="${DEPLOY_ROOT:-/srv/public-apps/monster-tamer}"
REGISTRY_NAMESPACE=ghcr.io/marcopasquini
SSH_COMMAND="${SSH_ORIGINAL_COMMAND:-}"

fail() {
    printf 'Deployment rejected: %s\n' "$1" >&2
    exit 1
}

read -r action revision registry_actor extra <<< "$SSH_COMMAND"
[[ -z "${extra:-}" ]] || fail "unexpected arguments"

case "$action" in
    upload)
        [[ -z "${revision:-}" && -z "${registry_actor:-}" ]] || fail "upload takes no arguments"
        staging="$(mktemp -d "$HOME/.local/state/monster-tamer-upload.XXXXXX")"
        next_command="$HOME/bin/monster-tamer-deploy.next"
        trap 'rm -rf "$staging" "$next_command"' EXIT
        archive="$staging/bundle.tar.gz"
        cat > "$archive"
        while IFS= read -r path; do
            [[ "$path" != /* && "$path" != *..* ]] || fail "unsafe archive path: $path"
            case "$path" in
                compose.yaml | compose.frontend.yaml | infra/ | infra/*) ;;
                *) fail "unexpected archive path: $path" ;;
            esac
        done < <(tar -tzf "$archive")
        tar -xzf "$archive" -C "$staging"
        mkdir -p "$DEPLOY_ROOT"
        rsync -a --delete "$staging/infra/" "$DEPLOY_ROOT/infra/"
        install -m 0644 "$staging/compose.yaml" "$DEPLOY_ROOT/compose.yaml"
        install -m 0644 "$staging/compose.frontend.yaml" "$DEPLOY_ROOT/compose.frontend.yaml"
        install -m 0755 "$staging/infra/scripts/deploy-command.sh" "$next_command"
        mv "$next_command" "$HOME/bin/monster-tamer-deploy"
        ;;
    deploy)
        [[ "$revision" =~ ^[0-9a-f]{40}$ ]] || fail "invalid revision"
        [[ "$registry_actor" =~ ^[A-Za-z0-9-]+$ ]] || fail "invalid registry actor"
        mkdir -p "$DEPLOY_ROOT"
        cd "$DEPLOY_ROOT"
        required_secrets=(
            postgres-admin-password
            postgres-tls-cert.pem
            postgres-tls-key.pem
            keycloak-db-password
            keycloak-admin-password
            keycloak-tls-cert.pem
            keycloak-tls-key.pem
            keycloak-smtp-password
            google-client-secret
            facebook-client-secret
            collection-team-client-secret
            economy-service-client-secret
            player-profile-client-secret
            encounter-service-client-secret
            profile-db-password
            profile-tls-keystore.p12
            profile-tls-keystore-password
            profile-tls-cert.pem
            profile-truststore.p12
            profile-truststore-password
            catalog-db-password
            catalog-tls-keystore.p12
            catalog-tls-keystore-password
            catalog-tls-cert.pem
            catalog-truststore.p12
            catalog-truststore-password
            collection-db-password
            collection-tls-keystore.p12
            collection-tls-keystore-password
            collection-tls-cert.pem
            collection-truststore.p12
            collection-truststore-password
            encounter-db-password
            encounter-tls-keystore.p12
            encounter-tls-keystore-password
            encounter-tls-cert.pem
            encounter-truststore.p12
            encounter-truststore-password
            economy-db-password
            economy-tls-keystore.p12
            economy-tls-keystore-password
            economy-tls-cert.pem
            economy-truststore.p12
            economy-truststore-password
            history-db-password
            history-tls-keystore.p12
            history-tls-keystore-password
            history-tls-cert.pem
            history-truststore.p12
            history-truststore-password
            rabbitmq-password
            rabbitmq-tls-cert.pem
            rabbitmq-tls-key.pem
            bff-tls-keystore.p12
            bff-tls-keystore-password
            bff-tls-cert.pem
            bff-truststore.p12
            bff-truststore-password
            traefik-tls-cert.pem
            traefik-tls-key.pem
        )
        docker run --rm \
            --user "$(id -u):$(id -g)" \
            --env HOME=/tmp \
            --volume "$DEPLOY_ROOT:/workspace" \
            --workdir /workspace \
            --entrypoint /workspace/infra/scripts/generate-local-secrets.sh \
            maven:3.9.11-eclipse-temurin-25
        missing_secrets=()
        for secret in "${required_secrets[@]}"; do
            if [[ ! -f ".local/secrets/$secret" ]]; then
                missing_secrets+=("$secret")
            fi
        done
        if (( ${#missing_secrets[@]} > 0 )); then
            fail "missing secrets after generation: ${missing_secrets[*]}"
        fi
        if [[ -d .local/secrets ]]; then
            chmod 0444 .local/secrets/*
        fi
        export IMAGE_TAG="$revision"
        export KEYCLOAK_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-keycloak"
        export PLAYER_PROFILE_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-player-profile-service"
        export MONSTER_CATALOG_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-monster-catalog-service"
        export COLLECTION_TEAM_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-collection-team-service"
        export ENCOUNTER_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-encounter-service"
        export ECONOMY_PROGRESSION_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-economy-progression-service"
        export ENCOUNTER_HISTORY_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-encounter-history-service"
        export GAME_BFF_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-game-bff"
        export FRONTEND_IMAGE="$REGISTRY_NAMESPACE/monster-tamer-frontend"
        docker login ghcr.io --username "$registry_actor" --password-stdin
        docker compose -f compose.yaml pull keycloak player-profile monster-catalog collection-team encounter economy-progression encounter-history game-bff
        docker compose -f compose.frontend.yaml pull frontend
        docker compose -f compose.yaml up --detach --wait postgres
        docker compose -f compose.yaml exec -T -e PGHOST=127.0.0.1 postgres bash /infra/postgres/provision-roles.sh
        docker compose -f compose.yaml up --detach --wait --remove-orphans
        docker compose -f compose.frontend.yaml up --detach --wait
        docker compose -f compose.yaml ps
        docker compose -f compose.frontend.yaml ps
        ;;
    *)
        fail "unsupported command"
        ;;
esac
