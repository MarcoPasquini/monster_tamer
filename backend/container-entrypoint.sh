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

if [ -f /run/secrets/service_client_secret ]; then
    ECONOMY_SERVICE_CLIENT_SECRET="$(cat /run/secrets/service_client_secret)"
    export ECONOMY_SERVICE_CLIENT_SECRET
fi

if [ -f /run/secrets/economy_service_client_secret_hash ]; then
    IAM_SERVICE_CLIENTS_CLIENTS_ECONOMY_PROGRESSION_SECRET_HASH="$(cat /run/secrets/economy_service_client_secret_hash)"
    export IAM_SERVICE_CLIENTS_CLIENTS_ECONOMY_PROGRESSION_SECRET_HASH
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

export QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_FILE=/run/secrets/tls_keystore.p12
export QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_FILE_TYPE=PKCS12
export QUARKUS_HTTP_SSL_PORT=8443
export QUARKUS_HTTP_INSECURE_REQUESTS=disabled

exec /opt/jboss/container/java/run/run-java.sh "$@"
