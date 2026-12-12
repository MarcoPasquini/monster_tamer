#!/usr/bin/env bash
set -euo pipefail

rabbitmq_password="$(cat /run/secrets/rabbitmq_password)"

# Build RabbitMQ SHA-256 salted password hash (4-byte salt + SHA-256(salt || password), base64)
salt_file="/tmp/rabbitmq.salt"
hash_file="/tmp/rabbitmq.hash"
openssl rand 4 > "$salt_file"
{
    cat "$salt_file"
    printf '%s' "$rabbitmq_password"
} | openssl dgst -sha256 -binary > "$hash_file"
password_hash="$(cat "$salt_file" "$hash_file" | openssl base64 -A)"
rm -f "$salt_file" "$hash_file"

cat > /tmp/definitions.json <<EOF
{
  "vhosts": [
    {
      "name": "/"
    }
  ],
  "users": [
    {
      "name": "monster_tamer",
      "password_hash": "${password_hash}",
      "hashing_algorithm": "rabbit_password_hashing_sha256",
      "tags": []
    }
  ],
  "permissions": [
    {
      "user": "monster_tamer",
      "vhost": "/",
      "configure": ".*",
      "write": ".*",
      "read": ".*"
    }
  ],
  "exchanges": [
    {
      "name": "monster-tamer.events",
      "vhost": "/",
      "type": "topic",
      "durable": true,
      "auto_delete": false,
      "internal": false,
      "arguments": {}
    },
    {
      "name": "monster-tamer.events.dlq",
      "vhost": "/",
      "type": "topic",
      "durable": true,
      "auto_delete": false,
      "internal": false,
      "arguments": {}
    }
  ],
  "queues": [
    {
      "name": "economy.encounter-settlement.v1",
      "vhost": "/",
      "durable": true,
      "auto_delete": false,
      "arguments": {
        "x-dead-letter-exchange": "monster-tamer.events.dlq",
        "x-dead-letter-routing-key": "economy.encounter-settlement.v1.dlq"
      }
    },
    {
      "name": "economy.encounter-settlement.v1.dlq",
      "vhost": "/",
      "durable": true,
      "auto_delete": false,
      "arguments": {}
    },
    {
      "name": "history.encounter-settlement.v1",
      "vhost": "/",
      "durable": true,
      "auto_delete": false,
      "arguments": {}
    },
    {
      "name": "history.encounter-settlement.v1.dlq",
      "vhost": "/",
      "durable": true,
      "auto_delete": false,
      "arguments": {}
    }
  ],
  "bindings": [
    {
      "source": "monster-tamer.events",
      "vhost": "/",
      "destination": "economy.encounter-settlement.v1",
      "destination_type": "queue",
      "routing_key": "encounter.completed.v1",
      "arguments": {}
    },
    {
      "source": "monster-tamer.events.dlq",
      "vhost": "/",
      "destination": "economy.encounter-settlement.v1.dlq",
      "destination_type": "queue",
      "routing_key": "economy.encounter-settlement.v1.dlq",
      "arguments": {}
    },
    {
      "source": "monster-tamer.events",
      "vhost": "/",
      "destination": "history.encounter-settlement.v1",
      "destination_type": "queue",
      "routing_key": "encounter.settlement.completed.v1",
      "arguments": {}
    },
    {
      "source": "monster-tamer.events.dlq",
      "vhost": "/",
      "destination": "history.encounter-settlement.v1.dlq",
      "destination_type": "queue",
      "routing_key": "history.encounter-settlement.v1.dlq",
      "arguments": {}
    }
  ]
}
EOF
chmod 0600 /tmp/definitions.json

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
loopback_users.guest = false
definitions.import_backend = local_filesystem
definitions.local.path = /tmp/definitions.json
EOF
chmod 0600 /tmp/rabbitmq.conf
export RABBITMQ_CONFIG_FILE=/tmp/rabbitmq.conf
exec docker-entrypoint.sh rabbitmq-server
