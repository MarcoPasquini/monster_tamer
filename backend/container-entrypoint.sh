#!/bin/sh
set -eu

if [ -f /run/secrets/db_password ]; then
    export QUARKUS_DATASOURCE_PASSWORD="$(cat /run/secrets/db_password)"
fi

if [ -f /run/secrets/tls_keystore_password ]; then
    export QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_PASSWORD="$(cat /run/secrets/tls_keystore_password)"
fi

if [ -f /run/secrets/truststore_password ]; then
    export JAVA_OPTS_APPEND="$JAVA_OPTS_APPEND -Djavax.net.ssl.trustStore=/run/secrets/truststore.p12 -Djavax.net.ssl.trustStorePassword=$(cat /run/secrets/truststore_password) -Djavax.net.ssl.trustStoreType=PKCS12"
fi

export QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_FILE=/run/secrets/tls_keystore.p12
export QUARKUS_HTTP_SSL_CERTIFICATE_KEY_STORE_FILE_TYPE=PKCS12
export QUARKUS_HTTP_SSL_PORT=8443
export QUARKUS_HTTP_INSECURE_REQUESTS=disabled

exec /opt/jboss/container/java/run/run-java.sh "$@"
