# CI/CD and deployment

## Pipeline behavior

- **CI** runs on every push and pull request. It checks the backend with Detekt, SpotBugs with FindSecurityBugs, and Maven `verify` (including live Keycloak, PostgreSQL, and RabbitMQ Testcontainers integration tests), the frontend with Biome, TypeScript, Bun tests and a production build, and the infrastructure with ShellCheck, Hadolint and Compose validation. Semgrep performs static security analysis and uploads SARIF results to GitHub code scanning where permissions allow. Trivy separately scans Maven and Bun dependencies and all nine application images, failing on fixable high- or critical-severity vulnerabilities. A disposable PostgreSQL test provisions a pre-Profile/pre-Collection/pre-Encounter/pre-Economy/pre-History volume and repeats provisioning (including password rotation) to verify upgrade safety and idempotency. A disposable full-stack smoke test also covers HTTPS, Keycloak OIDC, service-to-service client credentials, the API gateway, gameplay initialization/settlement/history, and the frontend.
- **Dependabot** checks Maven, Bun, GitHub Actions, Dockerfiles, and Compose images weekly. Updates use a seven-day cooldown.

SpotBugs uses the high-severity threshold because its medium-severity Java rules produce extensive false positives on Kotlin-generated null checks and collections. `config/spotbugs/exclude.xml` suppresses only the systematic Kotlin nullability mismatch. Backend and frontend runtime images apply available OS package updates during the build, and CI/CD pulls fresh base images. Image-specific Trivy exceptions live in `config/trivy/image.ignore` and must have an expiration date.

- **CD** starts only after the CI workflow succeeds for a push to `master`. It never runs for other branches or pull requests. The nine application images (`keycloak`, the six domain services, `game-bff`, and `frontend`) are tagged with both the commit SHA and `latest` in GitHub Container Registry (GHCR), then the server provisions all service database roles/schemas, pulls the commit-tagged images and recreates changed containers.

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

The upload command accepts a gzip tar archive containing only `compose.yaml`, `compose.frontend.yaml`, and `infra`. It also atomically refreshes `/home/deploy/bin/monster-tamer-deploy`, so subsequent deployments use the forced command from the uploaded commit. The deploy command accepts a 40-character commit SHA and the GHCR username. Registry credentials are read from standard input and are not command arguments.

When upgrading a server whose forced command predates upload-managed updates or does not accept `compose.frontend.yaml`, repeat the installation command above once with the current `infra/scripts/deploy-command.sh` before the first split-stack deployment. This one-time step replaces older commands that may still reference removed services such as `iam` or reject the frontend Compose file; later CD uploads keep the command synchronized automatically.

## Application secrets and public URL

Upload the initial Compose bundle as the deploy user:

```bash
COPYFILE_DISABLE=1 tar --no-xattrs -czf deploy.tar.gz compose.yaml compose.frontend.yaml infra
ssh monster-tamer-deploy upload < deploy.tar.gz
rm deploy.tar.gz
```

CD checks every required secret and automatically generates missing files with a disposable JDK container before pulling application images—including the four confidential Keycloak service-client secrets (`collection-team-client-secret`, `economy-service-client-secret`, `player-profile-client-secret`, and `encounter-service-client-secret`, mounted into Keycloak for startup synchronization and into each respective calling service as `/run/secrets/oidc_client_secret`). Generation is idempotent and runs as the deploy user. On startup and upgrade, PostgreSQL runs `infra/postgres/postgres-entrypoint.sh` -> `infra/postgres/provision-roles.sh` before reporting healthy (`keycloak`, `player-profile`, `monster-catalog`, `collection-team`, `encounter`, `economy-progression`, and `encounter-history` wait on `postgres: service_healthy`), and CD also runs `provision-roles.sh` idempotently before recreating application containers. Provisioning creates any missing service role/schema (`CREATE ROLE` / `CREATE SCHEMA IF NOT EXISTS`), converges schema ownership and `search_path`, and applies rotated database passwords (`ALTER ROLE ... WITH LOGIN PASSWORD`) on existing `postgres-data` volumes without manual SQL steps. Do not delete `postgres-data` while preserving accounts. The host directory remains `0700`; secret files use `0444`, matching Docker secret defaults so non-root containers can read bind-mounted files on Linux.

To generate or repair missing files manually, run:

```bash
cd /srv/public-apps/monster-tamer
./infra/scripts/generate-local-secrets.sh
```

For production, use certificates trusted by clients rather than the generated self-signed certificates. Keep `.local/secrets` outside all uploaded archives and back it up securely.

Create `/srv/public-apps/monster-tamer/.env` with the externally visible HTTPS URL and the SPA callback:

```dotenv
KEYCLOAK_PUBLIC_URL=https://monsters.example.com
KEYCLOAK_WEB_REDIRECT_URI=https://monsters.example.com/auth/callback
KEYCLOAK_WEB_LOGOUT_REDIRECT_URI=https://monsters.example.com/
# Optional override when hosting catalog/profile assets on a separate CDN/bucket (defaults to ${KEYCLOAK_PUBLIC_URL}/api/v1/catalog/assets and .../api/v1/players/assets):
# CATALOG_ASSETS_BASE_URL=https://cdn.monsters.example.com
# PROFILE_ASSETS_BASE_URL=https://cdn.monsters.example.com/players
HTTP_PORT=80
HTTPS_PORT=8443
```

If Traefik terminates TLS on a different external port or sits behind another proxy, make the public URL, callbacks and exposed ports match that configuration. Resource servers validate the issuer `${KEYCLOAK_PUBLIC_URL}/realms/monster-tamer`. The realm import registers local development callbacks; the two `KEYCLOAK_WEB_*_URI` values configure the deployed callback and post-logout destination.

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

A normal deployment requires no server command: merge or push the tested commit to `master`. CD uploads the exact backend Compose, frontend Compose, and `infra` files from that commit, pulls images tagged with its full SHA, starts the backend before the frontend, and waits for container health checks. On every startup, including upgrades with an existing `postgres-data` volume, PostgreSQL runs the idempotent role/schema provisioning scripts before reporting healthy; dependent services wait for that health check.

To roll back, set the image variables to the GHCR image names and `IMAGE_TAG` to a previously published commit SHA, then run:

```bash
cd /srv/public-apps/monster-tamer
docker compose -f compose.yaml pull keycloak player-profile monster-catalog collection-team encounter economy-progression encounter-history game-bff
docker compose -f compose.frontend.yaml pull frontend
docker compose -f compose.yaml up --detach --wait --remove-orphans
docker compose -f compose.frontend.yaml up --detach --wait
```

Do not use `docker compose down -v`: the `postgres-data` volume contains Keycloak accounts and gameplay state.

## Keycloak providers and email

Keycloak reads its bootstrap admin, database, service-client and optional provider credentials from `.local/secrets`. `KEYCLOAK_ADMIN_USERNAME` defaults to `admin`; the admin console and master realm are not publicly routed.

Local Compose sends email to the private Mailpit service, which captures messages for development and does not deliver them to real inboxes. Production requires an external transactional email provider with SMTP support. Set `KEYCLOAK_SMTP_HOST`, `KEYCLOAK_SMTP_PORT`, `KEYCLOAK_SMTP_FROM`, TLS options and, when required, `KEYCLOAK_SMTP_AUTH=true`, `KEYCLOAK_SMTP_USERNAME` and `.local/secrets/keycloak-smtp-password`. Until those settings are supplied, password recovery remains a local-only capability.

Google/Facebook sign-in is enabled only when `KEYCLOAK_GOOGLE_CLIENT_ID` or `KEYCLOAK_FACEBOOK_CLIENT_ID` and the matching `.local/secrets/google-client-secret` or `facebook-client-secret` are present. Register each provider's exact Keycloak broker callback in the provider console. Keep provider credentials out of Git, frontend configuration and logs.
