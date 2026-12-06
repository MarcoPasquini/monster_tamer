#!/usr/bin/env bash
set -euo pipefail

rabbitmq_password="$(cat /run/secrets/rabbitmq_password)"
cat > /tmp/rabbitmq.conf <<EOF
listeners.tcp = none
listeners.ssl.default = 5671
ssl_options.cacertfile = /run/secrets/rabbitmq_tls_cert.pem
ssl_options.certfile = /run/secrets/rabbitmq_tls_cert.pem
ssl_options.keyfile = /run/secrets/rabbitmq_tls_key.pem
ssl_options.versions.1 = tlsv1.3
ssl_options.versions.2 = tlsv1.2
ssl_options.verify = verify_none
ssl_options.fail_if_no_peer_cert = false
default_user = monster_tamer
default_pass = ${rabbitmq_password}
default_vhost = /
loopback_users.guest = false
EOF
chmod 0600 /tmp/rabbitmq.conf
export RABBITMQ_CONFIG_FILE=/tmp/rabbitmq.conf
exec docker-entrypoint.sh rabbitmq-server
