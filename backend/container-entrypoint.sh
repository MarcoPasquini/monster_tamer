#!/bin/sh
set -eu

if [ -f /run/secrets/db_password ]; then
    QUARKUS_DATASOURCE_PASSWORD="$(cat /run/secrets/db_password)"
    export QUARKUS_DATASOURCE_PASSWORD
fi

if [ -f /run/secrets/rabbitmq_password ]; then
    RABBITMQ_PASSWORD="$(cat /run/secrets/rabbitmq_password)"
    export RABBITMQ_PASSWORD
fi

if [ -f /run/secrets/economy_service_client_secret_hash ]; then
    ECONOMY_SERVICE_CLIENT_SECRET_HASH="$(cat /run/secrets/economy_service_client_secret_hash)"
    export ECONOMY_SERVICE_CLIENT_SECRET_HASH
fi

if [ -f /run/secrets/tls_keystore_password ]; then
    QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_PASSWORD="$(cat /run/secrets/tls_keystore_password)"
    export QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_PASSWORD
fi

if [ -f /run/secrets/truststore_password ]; then
    JAVA_OPTS_APPEND="$JAVA_OPTS_APPEND -Djavax.net.ssl.trustStore=/run/secrets/truststore.p12 -Djavax.net.ssl.trustStorePassword=$(cat /run/secrets/truststore_password) -Djavax.net.ssl.trustStoreType=PKCS12"
    export JAVA_OPTS_APPEND
fi

if [ -f /run/secrets/oidc_client_secret ]; then
    QUARKUS_OIDC_CLIENT_CREDENTIALS_SECRET="$(cat /run/secrets/oidc_client_secret)"
    export QUARKUS_OIDC_CLIENT_CREDENTIALS_SECRET
fi

if [ -f /run/secrets/collection_team_client_secret_hash ]; then
    COLLECTION_TEAM_SERVICE_CLIENT_SECRET_HASH="$(cat /run/secrets/collection_team_client_secret_hash)"
    export COLLECTION_TEAM_SERVICE_CLIENT_SECRET_HASH
fi

if [ -f /run/secrets/player_profile_client_secret_hash ]; then
    PLAYER_PROFILE_SERVICE_CLIENT_SECRET_HASH="$(cat /run/secrets/player_profile_client_secret_hash)"
    export PLAYER_PROFILE_SERVICE_CLIENT_SECRET_HASH
fi

if [ -f /run/secrets/player_profile_economy_client_secret ]; then
    PROFILE_ECONOMY_CLIENT_SECRET="$(cat /run/secrets/player_profile_economy_client_secret)"
    export PROFILE_ECONOMY_CLIENT_SECRET
fi

if [ -f /run/secrets/player_profile_economy_client_secret_hash ]; then
    PLAYER_PROFILE_ECONOMY_SERVICE_CLIENT_SECRET_HASH="$(cat /run/secrets/player_profile_economy_client_secret_hash)"
    export PLAYER_PROFILE_ECONOMY_SERVICE_CLIENT_SECRET_HASH
fi

if [ -f /run/secrets/player_profile_iam_client_secret ]; then
    PROFILE_IAM_CLIENT_SECRET="$(cat /run/secrets/player_profile_iam_client_secret)"
    export PROFILE_IAM_CLIENT_SECRET
fi

if [ -f /run/secrets/player_profile_iam_client_secret_hash ]; then
    PLAYER_PROFILE_IAM_SERVICE_CLIENT_SECRET_HASH="$(cat /run/secrets/player_profile_iam_client_secret_hash)"
    export PLAYER_PROFILE_IAM_SERVICE_CLIENT_SECRET_HASH
fi

export QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_FILE=/run/secrets/tls_keystore.p12
export QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_FILE_TYPE=PKCS12
export QUARKUS_HTTP_SSL_PORT=8443
export QUARKUS_HTTP_INSECURE_REQUESTS=disabled

exec /opt/jboss/container/java/run/run-java.sh "$@"
