# Monster Tamers

Monster Tamers, implemented with React, Kotlin, Quarkus, PostgreSQL, RabbitMQ, Traefik, and Docker Compose.

## Current services

- **IAM** (`backend/services/iam`): account registration and login, OAuth 2.0 Authorization Code + PKCE and Client Credentials, JWT/JWKS, rotating user refresh tokens, and read-only internal service-to-service account search/lookup (`/internal/v1/accounts/**`, `iam:read`).
- **Player Profile** (`backend/services/player-profile`): player display name, seeded avatars, one-time seeded factions, IANA timezone preference, durable forward-recoverable game initialization with deferred atomic profile updates, fencing-token leases, and scheduled background recovery (`collection-team` starter grant + `economy-progression` idempotent wallet initialization via OAuth 2.0 `client_credentials`), and US-28 friend management (IAM username search with exact `totalCount`, brand-new account invitations, idempotent recipient acceptance, decline/cancel/remove) backed by Flyway PostgreSQL (`player_profile` schema) with JWT/scope/`sub` ownership checks.
- **Monster Catalog** (`backend/services/monster-catalog`): global catalog of monster species, elemental types, abilities, and type-effectiveness multipliers backed by Flyway-seeded PostgreSQL (`monster_catalog` schema), JWT verification, and service-owned SVG/ASCII assets.
- **Collection & Team** (`backend/services/collection-team`): player-owned monster instances, active teams (1–3 distinct living owned monsters), starter initialization, knockdown and potion-based healing, idempotent internal purchase/encounter-consequence workflows, `monster-stats` scaling, `monster-catalog` species integration, Flyway PostgreSQL (`collection_team` schema), and JWT/scope/ownership checks.
- **Economy & Progression** (`backend/services/economy-progression`): zero-initialized wallets with idempotent internal wallet initialization (`POST /internal/v1/economy/wallets/initialize`), coin ledger, explicit daily bonus claims, login streaks, calendar status, durable potion-healing and paid level-up purchase orchestration over Collection & Team, and US-21 encounter settlement. Victory rewards scale with opponent max HP and threshold; duplicate bonuses use Collection's actual outcome. Settlement consumes RabbitMQ events idempotently and publishes `encounter.settlement.completed.v1` through a transactional outbox for Encounter History. Potion, level-up and reward rules are configurable.
- **Monster Stats** (`backend/libs/monster-stats`): pure-Kotlin, framework-free deterministic level-scaling policy library shared by `collection-team-service` and `encounter-service`.
- **Service Auth** (`backend/libs/service-auth`): reusable internal-endpoint audience, scope, and caller authorization. Quarkus OIDC client filters provide service-token acquisition and user-token propagation.
- **Encounter** (`backend/services/encounter`): authoritative 1v1 turn-based battle engine, anti-reroll single-opponent preview, harmonic-mean opponent level scaling, persistent action log for safe reconnection, and transactional outbox publishing `encounter.completed.v1` over RabbitMQ AMQPS/TLS.
- **Encounter History** (`backend/services/encounter-history`): immutable settled-encounter read projections consumed from `encounter.settlement.completed.v1` over RabbitMQ AMQPS/TLS with idempotent `processed_events` + unique `encounterId` persistence (`encounter_history` schema), DLQ handling, and JWT/scope/`sub`-owned reverse-chronological queries.
- **Game BFF** (`backend/game-bff`): stateless JWT validation and API error handling. Game bootstrap/preparation aggregation will be added when its authoritative upstream services exist; valid game requests currently receive an explicit API `404`, never fabricated game state.
- **Frontend** (`frontend`): React single-page application served by unprivileged Nginx.
- **PostgreSQL**: persistent service-owned `iam`, `player_profile`, `monster_catalog`, `collection_team`, `encounter`, `economy_progression`, and `encounter_history` schemas provisioned idempotently on startup via `infra/postgres/postgres-entrypoint.sh` and `infra/postgres/provision-roles.sh`.
- **RabbitMQ**: durable topic event broker (`monster-tamer.events`) running in user mode with self-signed AMQPS TLS (`5671`).
- **Traefik**: the only public entry point, with HTTPS, unchanged paths, rate/body limits, security headers, and internal health-aware routing.

## Prerequisites

For the containerized backend:

- Docker with Compose v2
- OpenSSL
- A JDK with `keytool` (used only to generate local trust material)
- `curl`, Python 3 and Docker Compose for the smoke test

For a host-side Maven build, use JDK 25 or newer. The Maven wrapper downloads the pinned Maven version. IAM tests require Docker because they start a disposable PostgreSQL container.

## Get started

Generate local-only secrets and distinct self-signed TLS certificates:

```bash
./infra/scripts/generate-local-secrets.sh
```

The script is idempotent and writes only to `.local/secrets`, which is ignored by Git. It also generates a service-client secret and bcrypt hash for Economy-to-Collection authorization. Do not delete these files while retaining the database volume: database passwords, service credentials, and the JWT signing key must remain stable across restarts. Deployment environments should provide their own certificates, trust roots, and secrets instead.

Build and start everything:

```bash
docker compose up --build -d
docker compose ps
```

Traefik serves the frontend and API on `https://localhost:8443`; HTTP port 80 redirects to HTTPS. IAM, Game BFF, frontend, and PostgreSQL ports are not published directly to the host. The local certificate is self-signed, so clients must trust `.local/secrets/traefik-tls-cert.pem` explicitly.

Run the complete HTTPS OAuth smoke test:

```bash
./infra/scripts/smoke-test.sh
```

It performs registration, login, S256 authorization, token exchange, JWT-authenticated Player Profile, Catalog, Collection, Encounter, Economy, Encounter History, and BFF access, OAuth 2.0 `client_credentials` service-token issuance and audience-isolation checks, real end-to-end game initialization (`player-profile` -> `collection-team` + `economy-progression`), cross-player `403 OWNERSHIP_VIOLATION` and US-28 friend lifecycle checks, static species asset checks, refresh rotation/replay rejection, JWKS/metadata checks, and unknown-API error checks without printing secrets. For deterministic battle/settlement assertions, the gameplay section seeds a high-level roster/team fixture for player A, then exercises a real encounter, reconnect and action replay, US-21 settlement, wallet/ledger/outbox assertions, immutable Encounter History recording/detail checks, healing and level-up happy paths, idempotent purchase replays, insufficient funds and full-HP rejection.

Test upgrading an existing pre-Profile/pre-Collection/pre-Encounter/pre-Economy/pre-History PostgreSQL volume in place (startup role/schema provisioning across all seven services, idempotent rerun, and password rotation):

```bash
./infra/scripts/test-postgres-upgrade.sh
```

Stop the stack while preserving accounts and signing keys:

```bash
docker compose down
```

The named `postgres-data` volume is preserved. Do not use `down -v` unless intentionally deleting local account data.

## OAuth 2.0 flow

1. `POST /api/v1/auth/register` creates an account and returns `201` with its UUID and normalized username.
2. `POST /api/v1/auth/login` validates credentials and returns `204` with a `Secure`, `HttpOnly`, `SameSite=Lax` IAM session cookie. Login alone does not issue an access token.
3. `GET /oauth2/authorize` requires that session plus:
   - `response_type=code`
   - `client_id=monster-tamer-web`
   - the exact configured `redirect_uri` (local default: `http://localhost:3000/auth/callback`)
   - a nonempty `state`
   - `scope=game:read game:write` or a subset
   - a `code_challenge` and `code_challenge_method=S256`
4. The registered callback receives a short-lived, single-use `code` and the unchanged `state`. The SPA must validate `state` before continuing. If the IAM session is missing, expired or revoked, a validated request instead returns `error=login_required` to that callback so the SPA can return to sign-in without exposing a raw API error.
5. `POST /oauth2/token` accepts only form-encoded standard grants:
   - `authorization_code`, with client ID, code, original redirect URI, and PKCE `code_verifier`.
   - `refresh_token`, with client ID, current refresh token, and optionally a narrowed `scope`.
   - `client_credentials`, authenticated with `client_secret_basic`, for configured backend service clients only.
6. Successful user token responses contain `access_token`, `token_type`, `expires_in`, `refresh_token`, and `scope`, with `Cache-Control: no-store`. Client-credentials responses omit `refresh_token`. Browser access and refresh tokens belong in memory, not `localStorage` or refresh cookies. A browser reload can repeat authorization with the IAM session cookie.

`GET /.well-known/jwks.json` publishes public RSA keys. `GET /.well-known/oauth-authorization-server` publishes RFC 8414 metadata. User access tokens are 15-minute RS256 JWTs with the `at+jwt` type, stable account UUID subject, issuer, audience, client, scope, times, `jti`, and `kid`. Service tokens use the configured service client ID as subject, a client-specific internal audience, and a five-minute default lifetime. User refresh tokens expire after 30 days by default and rotate on every use. Replaying an authorization code or rotated refresh token revokes the associated active token family.

## Account API and validation

- Usernames are trimmed and lowercased. They must be 3–32 characters matching `[a-z0-9._-]`.
- Passwords must contain 12–72 characters and at most 72 UTF-8 bytes. Only bcrypt hashes are stored.
- Duplicate normalized usernames return `409 USERNAME_ALREADY_EXISTS`.
- Unknown usernames and wrong passwords both return `401 INVALID_CREDENTIALS` with the same detail.
- Account API failures use RFC 9457 `application/problem+json`, stable error codes, field errors where applicable, and `X-Correlation-ID`.
- OAuth protocol errors use standard `error` and `error_description` fields. Unvalidated redirect URIs are never used for error redirects.

## Build and test

Run all unit, architecture, REST/OAuth, disposable-PostgreSQL integration tests, and RabbitMQ messaging tests:

```bash
./mvnw clean verify
```

Run one module:

```bash
./mvnw -pl backend/libs/monster-stats verify
./mvnw -pl backend/libs/service-auth verify
./mvnw -pl backend/services/iam test
./mvnw -pl backend/services/player-profile verify
./mvnw -pl backend/services/monster-catalog verify
./mvnw -pl backend/services/collection-team -am verify
./mvnw -pl backend/services/encounter verify
./mvnw -pl backend/services/economy-progression verify
./mvnw -pl backend/services/encounter-history verify
./mvnw -pl backend/game-bff test
```

Test idempotent PostgreSQL provisioning from an existing volume using a disposable container and credentials:

```bash
./infra/scripts/test-postgres-upgrade.sh
```

Run frontend static analysis, type checking, unit tests, and a production build:

```bash
cd frontend
bun install --frozen-lockfile
bun run check
bun run typecheck
bun test
bun run build
```

Each backend application exposes health, metrics, and generated OpenAPI on its internal HTTPS listener. Examples from inside the Compose network:

```bash
docker compose exec iam curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/health/ready
docker compose exec iam curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/openapi
docker compose exec player-profile curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/openapi
docker compose exec monster-catalog curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/openapi
docker compose exec collection-team curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/openapi
docker compose exec encounter curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/openapi
docker compose exec economy-progression curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/openapi
docker compose exec encounter-history curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/openapi
docker compose exec game-bff curl -fsS --cacert /run/secrets/public_cert.pem https://localhost:8443/q/openapi
```

## Repository layout

```text
backend/
├── pom.xml
├── container-entrypoint.sh
├── libs/monster-stats/          # Pure Kotlin deterministic level stat-scaling library
├── libs/service-auth/           # Internal service JWT authorization policy
├── services/iam/                # Domain, application, adapters, migrations, tests
├── services/player-profile/     # Profiles, avatars, factions, durable initialization, US-28 friends
├── services/monster-catalog/    # Species, abilities, type effectiveness, migrations, tests
├── services/collection-team/    # Owned monsters, teams, knockdown/healing, internal workflows, migrations, tests
├── services/encounter/          # Opponent preview, battle state machine, action log, outbox
├── services/economy-progression/ # Wallet, daily claims, purchases, and US-21 settlement workflows
├── services/encounter-history/   # Immutable settled-encounter projections, RabbitMQ consumer, REST queries
└── game-bff/                    # Stateless edge security and API baseline
infra/
├── iam/                   # Registered OAuth 2.0 service-client configuration (bcrypt hashes from secrets)
├── postgres/              # Idempotent startup role/schema provisioning
├── rabbitmq/              # AMQPS TLS broker configuration
├── scripts/               # Local secrets (with pure-JDK bcrypt helper), HTTPS smoke test, upgrade test, CD helper
└── traefik/               # Static and dynamic gateway configuration
compose.yaml               # Full production-like local stack
frontend/                  # React application and unprivileged Nginx image
```

Architecture and API ownership rules are in `docs/architecture`. The [authentication guide](docs/architecture/authentication/authentication.md) explains the IAM/OAuth design, current flows and planned Google/Facebook sign-on. The [deployment guide](docs/deployment.md) documents CI checks, GHCR publishing, the master-only CD trigger, Tailscale access, restricted SSH deployment, and server setup. Secrets, private keys, generated certificates, build output, and local data are not committed.
