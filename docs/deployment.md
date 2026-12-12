# CI/CD and deployment

## Pipeline behavior

- **CI** runs on every push and pull request. It checks the backend with Detekt and Maven `verify`, the frontend with Biome, TypeScript, Bun tests and a production build, and the infrastructure with ShellCheck, Hadolint and Compose validation. A disposable PostgreSQL test provisions a pre-Collection/pre-Encounter/pre-Economy/pre-History volume and repeats provisioning (including password rotation) to verify upgrade safety and idempotency. A disposable full-stack smoke test also covers HTTPS, OAuth, the API gateway, gameplay settlement/history, and the frontend.
- **CD** starts only after the CI workflow succeeds for a push to `master`. It never runs for other branches or pull requests. The nine application images are tagged with both the commit SHA and `latest` in GitHub Container Registry (GHCR), then the server provisions all service database roles/schemas, pulls the commit-tagged images and recreates changed containers.

The CD workflow uses the `production` GitHub environment. Optional environment protection rules can require approval before deployment.

## Server preparation

The examples use a dedicated `deploy` account and `/srv/public-apps/monster-tamer`. Run the account commands with an administrator on the server:

```bash
sudo apt-get update
sudo apt-get install -y default-jdk-headless openssl rsync
sudo useradd --create-home --shell /bin/bash --groups docker deploy
sudo install -d -m 750 -o deploy -g deploy /srv/public-apps
sudo -u deploy mkdir -p /home/deploy/.ssh /home/deploy/bin /home/deploy/.local/state
sudo -u deploy chmod 700 /home/deploy/.ssh
```

Docker-group membership lets the account run Compose. Keep this account dedicated to automated application deployment.

Copy `infra/scripts/deploy-command.sh` to the server through the administrator account, then install it:

```bash
sudo install -o deploy -g deploy -m 755 \
  /home/YOUR_ADMIN_USER/monster-tamer-deploy \
  /home/deploy/bin/monster-tamer-deploy
```

Create `/home/deploy/.ssh/authorized_keys` with the deployment public key on one line. The `restrict` option disables forwarding, PTY allocation and other SSH features; the forced command accepts only this application's upload and deploy operations:

```text
restrict,command="/home/deploy/bin/monster-tamer-deploy" ssh-ed25519 YOUR_PUBLIC_KEY monster-tamer-github-actions-deploy
```

Set ownership and permissions:

```bash
sudo chown -R deploy:deploy /home/deploy/.ssh
sudo chmod 700 /home/deploy/.ssh
sudo chmod 600 /home/deploy/.ssh/authorized_keys
```

The upload command accepts a gzip tar archive containing only `compose.yaml` and `infra`. The deploy command accepts a 40-character commit SHA and the GHCR username. Registry credentials are read from standard input and are not command arguments.

## Application secrets and public URL

Upload the initial Compose bundle as the deploy user:

```bash
COPYFILE_DISABLE=1 tar --no-xattrs -czf deploy.tar.gz compose.yaml infra
ssh monster-tamer-deploy upload < deploy.tar.gz
rm deploy.tar.gz
```

CD checks every required secret and automatically generates missing files with a disposable JDK container before pulling application images—including per-client OAuth 2.0 `client_credentials` secrets (`collection-team-client-secret`, `economy-service-client-secret`, and `player-profile-client-secret`) and their matching OpenBSD `$2a$` bcrypt hashes (`collection-team-client-secret-hash`, `economy-service-client-secret-hash`, and `player-profile-client-secret-hash`, derived via the pure-JDK `infra/scripts/bcrypt-hash.java` helper and mounted only into `iam` alongside `infra/iam/service-clients.properties`). Generation is idempotent and runs as the deploy user. On startup and upgrade, PostgreSQL runs `infra/postgres/postgres-entrypoint.sh` -> `infra/postgres/provision-roles.sh` before reporting healthy (`iam`, `player-profile`, `monster-catalog`, `collection-team`, `encounter`, `economy-progression`, and `encounter-history` wait on `postgres: service_healthy`), and CD also runs `provision-roles.sh` idempotently before recreating application containers. Provisioning creates any missing service role/schema (`CREATE ROLE` / `CREATE SCHEMA IF NOT EXISTS`), converges schema ownership and `search_path`, and applies rotated database passwords (`ALTER ROLE ... WITH LOGIN PASSWORD`) on existing `postgres-data` volumes without manual SQL steps. Do not replace the JWT signing key or delete `postgres-data` while preserving accounts. The host directory remains `0700`; secret files use `0444`, matching Docker secret defaults so non-root containers can read bind-mounted files on Linux.

To generate or repair missing files manually, run:

```bash
cd /srv/public-apps/monster-tamer
./infra/scripts/generate-local-secrets.sh
```

For production, use certificates trusted by clients rather than the generated self-signed certificates. Keep `.local/secrets` outside all uploaded archives and back it up securely.

Create `/srv/public-apps/monster-tamer/.env` with the externally visible HTTPS URL and the SPA callback:

```dotenv
IAM_JWT_ISSUER=https://monsters.example.com
IAM_OAUTH_REDIRECT_URIS=https://monsters.example.com/auth/callback
# Optional override when hosting catalog assets on a separate CDN/bucket (defaults to ${IAM_JWT_ISSUER}/api/v1/catalog/assets):
# CATALOG_ASSETS_BASE_URL=https://cdn.monsters.example.com
HTTP_PORT=80
HTTPS_PORT=8443
```

If Traefik terminates TLS on a different external port or sits behind another proxy, make the issuer, callback and exposed ports match that public configuration. The issuer must be identical in IAM-issued tokens and Game BFF validation.

## Tailscale access from GitHub Actions

The example server is Tailscale-only. Create a Tailscale OAuth client with writable `auth_keys` scope for `tag:cicd`. Define the tag owner in the tailnet policy and allow the CI tag to reach the server on port 22. For example, merge these entries into the existing policy rather than replacing its other rules:

```json
{
  "tagOwners": {
    "tag:cicd": ["autogroup:admin"]
  },
  "acls": [
    {
      "action": "accept",
      "src": ["tag:cicd"],
      "dst": ["100.100.69.108:22"]
    }
  ]
}
```

The GitHub Action creates an ephemeral, tagged runner and removes it when the job ends. No public SSH port is required.

## GitHub configuration

Create the `production` environment in the repository settings and add these secrets:

| Secret | Value |
| --- | --- |
| `DEPLOY_HOST` | Server Tailscale IP or MagicDNS hostname |
| `DEPLOY_SSH_PRIVATE_KEY` | Complete private key matching only the restricted deploy public key |
| `DEPLOY_SSH_HOST_KEY` | Verified server host key in `known_hosts` format |
| `TS_OAUTH_CLIENT_ID` | Tailscale OAuth client ID |
| `TS_OAUTH_SECRET` | Tailscale OAuth client secret |

Optionally set `DEPLOY_USER` (default `deploy`) and `DEPLOY_PORT` (default `22`) as environment variables.

Obtain the host key with `ssh-keyscan -t ed25519 HOST`, but compare its fingerprint with `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` on the server before storing it. For a non-default SSH port, the `known_hosts` entry must use `[HOST]:PORT` format.

GHCR authentication uses the workflow's `GITHUB_TOKEN`; no long-lived registry PAT is stored on the server. The deploy command refreshes the login on every run, so private GHCR images remain supported.

## Deployment and recovery

A normal deployment requires no server command: merge or push the tested commit to `master`. CD uploads the exact Compose and `infra` files from that commit, pulls images tagged with its full SHA, and waits for container health checks. On every startup, including upgrades with an existing `postgres-data` volume, PostgreSQL runs the idempotent role/schema provisioning scripts before reporting healthy; dependent services wait for that health check.

To roll back, set the image variables to the GHCR image names and `IMAGE_TAG` to a previously published commit SHA, then run:

```bash
cd /srv/public-apps/monster-tamer
docker compose pull iam player-profile monster-catalog collection-team encounter economy-progression encounter-history game-bff frontend
docker compose up --detach --wait --remove-orphans
```

Do not use `docker compose down -v`: the `postgres-data` volume contains persistent accounts.
