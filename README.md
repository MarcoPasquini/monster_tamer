# Monster Tamers

Monster Tamers, implemented with React, Kotlin, Quarkus, Keycloak, PostgreSQL, RabbitMQ, Traefik, and Docker Compose.

## Current services

- **Keycloak** (`infra/keycloak`): realm `monster-tamer`, hosted username/email registration and login, OAuth 2.0 Authorization Code + PKCE (`monster-tamer-web`), OIDC, rotating refresh tokens, TOTP, password policies, optional Google/Facebook identity providers, and confidential service accounts (`collection-team`, `economy-progression`, `encounter`, `player-profile`) using per-target optional scopes and audience mappers.
- **Player Profile** (`backend/services/player-profile`): player Unicode `displayName`, locally projected Keycloak `preferred_username` (`username` exposed on `/api/v1/players/me`), seeded avatars with public static PNG assets and `imageUrl`, IANA timezone preference, durable forward-recoverable game initialization with deferred atomic profile updates, fencing-token leases, and scheduled background recovery (`collection-team` starter grant + `economy-progression` idempotent wallet initialization via Keycloak `client_credentials`), and US-33/US-34 friend management (initialized-only sender/target enforcement with `422 PLAYER_NOT_INITIALIZED`, local projected-username search with exact `totalCount`—intentionally omitting uninitialized accounts to avoid Keycloak coupling—idempotent recipient acceptance, decline/cancel/remove) backed by Flyway PostgreSQL (`player_profile` schema) with Keycloak JWT/scope/`sub` ownership checks.
- **Monster Catalog** (`backend/services/monster-catalog`): global catalog of 29 monster species, elemental types, 65 abilities, and type-effectiveness multipliers backed by Flyway-seeded PostgreSQL (`monster_catalog` schema), Keycloak JWT verification, internal `catalog:read` endpoints, and service-owned PNG sprite assets.
- **Collection & Team** (`backend/services/collection-team`): player-owned monster instances, active teams (1–3 distinct living owned monsters), starter initialization, knockdown and potion-based healing, chronological multi-KO and upgraded `previousLevel` consequence workflows, `POST /internal/v1/collection/teams/validate`, `monster-stats` scaling, `monster-catalog` species integration via Keycloak `client_credentials`, Flyway PostgreSQL (`collection_team` schema), and JWT/scope/ownership checks.
- **Encounter** (`backend/services/encounter`): authoritative 1v1 turn-based battle engine (`POST /internal/v1/collection/teams/validate` via `encounter` Keycloak `client_credentials`), anti-reroll single-opponent preview, harmonic-mean opponent level scaling, chronological combat KO order (`knockedOutOrder`), immediate `0 HP` update on penalized flight, persistent action log for safe reconnection, and transactional outbox publishing `encounter.completed.v1` over RabbitMQ AMQPS/TLS.
- **Economy & Progression** (`backend/services/economy-progression`): zero-initialized wallets with idempotent internal wallet initialization (`POST /internal/v1/economy/wallets/initialize`), coin ledger, configurable daily bonus claims (`economy.daily-bonus.*`, `alreadyClaimed`, cross-day `Idempotency-Key` protection), login streaks, calendar status, durable potion-healing and paid level-up purchase orchestration over Collection & Team via Keycloak `client_credentials`, and US-24 encounter settlement (propagating `walletTransactionId` and `upgradedMonster.previousLevel`). Victory rewards scale with opponent max HP and threshold; duplicate bonuses use Collection's actual outcome. Settlement consumes RabbitMQ events idempotently and publishes `encounter.settlement.completed.v1` through a transactional outbox for Encounter History. Potion, level-up and reward rules are configurable.
- **Encounter History** (`backend/services/encounter-history`): immutable settled-encounter read projections (`BIGINT`/`Long` coins, `walletTransactionId`, `upgradedMonster.previousLevel`) consumed from `encounter.settlement.completed.v1` over RabbitMQ AMQPS/TLS with idempotent `processed_events` + unique `encounterId` persistence (`encounter_history` schema), DLQ handling, and JWT/scope/`sub`-owned reverse-chronological queries.
- **Monster Stats** (`backend/libs/monster-stats`): pure-Kotlin, framework-free deterministic level-scaling policy library shared by `collection-team-service` and `encounter-service`.
- **Service Auth** (`backend/libs/service-auth`): centralized Keycloak OIDC verification defaults (`quarkus-oidc`), conditional OIDC client defaults (`KeycloakOidcClientConfigInterceptor`), declarative public (`@RequireGameAccess`) and internal (`@RequireServiceClient`) authorization filters, verified player claim extraction (`JwtClaims`, `AuthenticatedPlayerResolver`), and reusable test JWT helpers (`test-jar`).
- **Game BFF** (`backend/game-bff`): stateless Keycloak JWT validation, Mutiny parallel read-only aggregation (`GET /api/v1/game/bootstrap`, `GET /api/v1/game/preparation`) with bearer token/`X-Correlation-ID` propagation, graceful uninitialized (`404`) and partial-failure (`warnings`/`degradedServices`/`SETTLEMENT_PENDING`) degradation, `Cache-Control: no-store`, and RFC 9457 Problem Details (`400`, `401`, `403`, `404`, `405`, `502`, `503`, `504`).
- **Frontend** (`frontend`): React single-page application served by unprivileged Nginx, using Keycloak-hosted authentication and in-memory tokens, a shared authenticated game shell, the interactive Monster Catalog, first-time display-name/one-starter initialization with idempotent retry and durable recovery states, a read-only Base Camp showing the saved profile, roster, current team and wallet, a deep-linked Collection screen with owned-monster details, and a versioned team editor with ordered local drafts, add/remove/replace/reorder controls, validation, cancel and conflict recovery. The Base Camp also includes the UTC daily-bonus calendar and explicit idempotent claims. Owned-monster details also support immediate, idempotent potion healing and quoted level upgrades with wallet/roster/team synchronization. The encounter flow includes a locked single-opponent preview, idempotent start/actions, attack/switch/flight controls, forced substitutions, reconnect recovery, persisted turn logs, and immediate results followed by final settled rewards and collection consequences from Encounter History. The History screen provides reverse-chronological pages, outcome filters, and immutable detail snapshots. The Profile screen supports display-name/avatar/timezone editing, player search, friend requests, and friend management.
- **PostgreSQL**: persistent service-owned `keycloak`, `player_profile`, `monster_catalog`, `collection_team`, `encounter`, `economy_progression`, and `encounter_history` schemas provisioned idempotently on startup via `infra/postgres/postgres-entrypoint.sh` and `infra/postgres/provision-roles.sh`.
- **RabbitMQ**: durable topic event broker (`monster-tamer.events`) running in user mode with self-signed AMQPS TLS (`5671`).
- **Mailpit**: private-network SMTP capture running as non-root (`65532:65532`, read-only filesystem) for local password-recovery testing.
- **Traefik**: the only public entry point, with HTTPS, unchanged paths, rate/body limits, security headers, and internal health-aware routing.

## Prerequisites

For the containerized stack:

- Docker with Compose v2
- OpenSSL
- A JDK with `keytool` (used only to generate local trust material)
- `curl`, Python 3 and Docker Compose for the smoke test

For a host-side Maven build, use JDK 25 or newer. The Maven wrapper downloads the pinned Maven version. Backend tests require Docker for disposable infrastructure (PostgreSQL, RabbitMQ, and Keycloak Testcontainers).

## Get started

Generate local-only secrets and distinct self-signed TLS certificates:

```bash
./infra/scripts/generate-local-secrets.sh
```

The script is idempotent and writes only to `.local/secrets`, which is ignored by Git. It generates database credentials, Keycloak admin/service-client secrets (`collection-team-client-secret`, `economy-service-client-secret`, `player-profile-client-secret`, `encounter-service-client-secret`), RabbitMQ credentials, and per-service TLS keystores/truststores. Do not replace database or service-client secrets while retaining the database volume. Deployment environments should provide their own certificates, trust roots, and secrets.

Build and start the backend first, then the frontend:

```bash
docker compose -f compose.yaml up --build --detach --wait
docker compose -f compose.frontend.yaml up --build --detach --wait
docker compose -f compose.yaml ps
docker compose -f compose.frontend.yaml ps
```

`compose.yaml` contains the backend, infrastructure, and Traefik gateway and runs independently of the frontend. `compose.frontend.yaml` contains only Nginx and attaches it to the separate `monster-tamer-frontend` network; it cannot reach the backend network directly. Traefik joins both networks and is the only path between the browser, frontend, and backend.

Traefik serves the frontend, Keycloak game realm, and API on `https://localhost:8443`; HTTP port 80 redirects to HTTPS. Backend, database, broker, Mailpit, frontend, and Keycloak admin ports are not published directly to the host. The local certificate is self-signed, so clients must trust `.local/secrets/traefik-tls-cert.pem` explicitly.

Run the complete HTTPS/OIDC smoke test:

```bash
./infra/scripts/smoke-test.sh
```

The smoke accounts are provisioned through Keycloak administration; TOTP enrollment/challenge is verified automatically in `KeycloakOidcIntegrationIT`, while live social providers require separate verification. The smoke test exercises hosted onboarding without `firstName`/`lastName`, duplicate/invalid registration and wrong-credential login rejection, password-recovery SMTP delivery to Mailpit, username/email login, S256 PKCE token exchange, JWT-authenticated Player Profile, Catalog, Collection, Encounter, Economy, Encounter History, and BFF access (including `405 METHOD_NOT_ALLOWED`), Keycloak `client_credentials` token issuance and per-scope audience isolation across all four confidential service clients, real end-to-end game initialization (`player-profile` -> `collection-team` + `economy-progression`), local projected-username discovery, uninitialized-sender `422 PLAYER_NOT_INITIALIZED` and cross-player `403 OWNERSHIP_VIOLATION` / US-33/US-34 friend lifecycle checks, static avatar PNG and species asset checks, battle/settlement/history/purchase workflows, refresh scope narrowing and replay rejection, JWKS/discovery checks, and absence of bearer-token or OAuth-query leakage in application/gateway logs.

Test upgrading an existing pre-Profile/pre-Collection/pre-Encounter/pre-Economy/pre-History PostgreSQL volume in place (startup role/schema provisioning across all seven roles/schemas, idempotent rerun, and password rotation):

```bash
./infra/scripts/test-postgres-upgrade.sh
```

Stop the frontend and backend while preserving accounts:

```bash
docker compose -f compose.frontend.yaml down
docker compose -f compose.yaml down
```

The named `postgres-data` volume is preserved. Do not use `down -v` unless intentionally deleting local data.

## Authentication flow

1. The SPA generates fresh OAuth `state`, OIDC `nonce`, and an S256 PKCE verifier.
2. It redirects to `/realms/monster-tamer/protocol/openid-connect/auth` for the public `monster-tamer-web` client.
3. Keycloak hosts registration and login. Registration requires unique username and email fields plus a password; login accepts username or email. TOTP setup is a required action, and no email confirmation is required.
4. The SPA callback validates `state`, exchanges the single-use code at `/realms/monster-tamer/protocol/openid-connect/token`, and validates the ID-token nonce and subject.
5. Access, refresh, and ID tokens remain in memory. Refresh is single-flight and rotates tokens. Reload uses `prompt=none` with the Keycloak SSO session; logout uses the realm's RP-Initiated Logout endpoint (`/realms/monster-tamer/protocol/openid-connect/logout`).
6. All six domain services and Game BFF share `service-auth` to verify the Keycloak RS256 signature through OIDC/JWKS, validate the public issuer and `monster-tamer-api` audience, enforce `game:read`/`game:write` via `@RequireGameAccess`, and derive player identity (`sub`, `preferred_username`, `scopes`) via `JwtClaims` / `AuthenticatedPlayerResolver`.

### Obtaining tokens and testing in Bruno

`monster-tamer-web` has Direct Access Grants (`grant_type=password`) disabled by design; interactive registration, login, and TOTP enrollment happen through Keycloak's hosted OIDC endpoints routed via Traefik (`https://localhost:8443`):

- **OIDC Discovery**: `GET https://localhost:8443/realms/monster-tamer/.well-known/openid-configuration`
- **Authorization / Login / Hosted Registration**: `GET https://localhost:8443/realms/monster-tamer/protocol/openid-connect/auth`
  - Registration is started from the **Register** link on the hosted login form (or directly via `https://localhost:8443/realms/monster-tamer/protocol/openid-connect/registrations` / `prompt=create` with the same OAuth PKCE parameters).
- **Token Exchange & Refresh**: `POST https://localhost:8443/realms/monster-tamer/protocol/openid-connect/token` (`grant_type=authorization_code` with PKCE `code_verifier`, or `grant_type=refresh_token`)
- **Logout**: `GET https://localhost:8443/realms/monster-tamer/protocol/openid-connect/logout`
- **JWKS Public Keys**: `GET https://localhost:8443/realms/monster-tamer/protocol/openid-connect/certs`

To configure **OAuth 2.0 (Authorization Code + PKCE)** in Bruno (`docs/deliverables/bruno/`):

1. Trust `.local/secrets/traefik-tls-cert.pem` in Bruno Preferences (or disable strict CA validation for local self-signed dev only).
2. Configure OAuth 2.0 with:
   - **Grant Type**: `Authorization Code` with **PKCE (`S256`)**
   - **Authorization URL**: `https://localhost:8443/realms/monster-tamer/protocol/openid-connect/auth`
   - **Access Token URL**: `https://localhost:8443/realms/monster-tamer/protocol/openid-connect/token`
   - **Client ID**: `monster-tamer-web` (leave Client Secret empty; public client)
   - **Callback / Redirect URI**: `http://localhost:3000/auth/callback` or `https://localhost:8443/auth/callback`
   - **Scope**: `openid game:read game:write`
3. Complete hosted registration (or login) and TOTP setup in the opened browser window, then store the returned access token in the collection/environment `accessToken` variable (`Authorization: Bearer {{accessToken}}`).
4. For isolated component tests targeting `/internal/v1/*` endpoints directly on a service (`https://<service>:8443`), obtain a service-to-service token from `POST https://localhost:8443/realms/monster-tamer/protocol/openid-connect/token` using `grant_type=client_credentials`, HTTP Basic auth with one of the confidential service clients below, and the required target scope (`catalog:read`, `collection:read`, `collection:write`, or `economy:write`).

## Service clients and social providers

Keycloak declares one confidential client per calling backend service, each using `client_credentials` (`client_secret_basic`) and optional client scopes with per-target `oidc-audience-mapper`s:

- `collection-team` (`.local/secrets/collection-team-client-secret`): optional scope `catalog:read` -> audience `monster-catalog-internal`.
- `economy-progression` (`.local/secrets/economy-service-client-secret`): optional scopes `collection:read`, `collection:write` -> audience `collection-team-internal`.
- `encounter` (`.local/secrets/encounter-service-client-secret`): optional scope `collection:read` -> audience `collection-team-internal`.
- `player-profile` (`.local/secrets/player-profile-client-secret`): optional scopes `collection:write` -> audience `collection-team-internal`, and `economy:write` -> audience `economy-progression-internal` (using default and named Quarkus `@OidcClientFilter` configurations with strict per-token audience isolation).

Receiving internal endpoints enforce `@RequireServiceClient` (`service-auth`) over `aud`, `scope`, and `client_id`, and remain absent from Traefik's public routes.

Google and Facebook remain disabled until their client IDs and secret files are configured. See `docs/deployment.md` and `docs/architecture/authentication/authentication.md` for environment settings, SMTP, and operational requirements.

## Build and test

Run all unit, architecture, REST/OIDC, live Keycloak Testcontainers, disposable-PostgreSQL, and RabbitMQ messaging tests:

```bash
./mvnw clean verify
```

Run one module:

```bash
./mvnw -pl backend/libs/monster-stats verify
./mvnw -pl backend/libs/service-auth verify
./mvnw -pl backend/services/player-profile -am verify
./mvnw -pl backend/services/monster-catalog -am verify
./mvnw -pl backend/services/collection-team -am verify
./mvnw -pl backend/services/encounter -am verify
./mvnw -pl backend/services/economy-progression -am verify
./mvnw -pl backend/services/encounter-history -am verify
./mvnw -pl backend/game-bff -am test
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

Run gateway-only Locust performance tests after installing `performance/requirements.txt` and providing a test-account token:

```bash
performance/.venv/bin/locust -f performance/locustfile.py \
    --host https://localhost:8443 --headless \
    --users 3 --spawn-rate 1 --run-time 2m
```

See [the performance-test guide](performance/README.md) for setup, refresh-token authentication, HTML/CSV reports, and the complete stateful encounter journey.

Each backend application exposes health, metrics, and generated OpenAPI on its internal HTTPS listener; Keycloak health is exposed on its private HTTPS management port. Examples from inside the Compose network:

```bash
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
├── libs/monster-stats/             # Pure Kotlin deterministic level stat-scaling library
├── libs/service-auth/              # Centralized Keycloak OIDC config, auth filters, claims & test-jar
├── services/player-profile/        # Profiles, projected usernames, avatars, init, US-33/US-34 friends
├── services/monster-catalog/       # Species, abilities, type effectiveness, migrations, tests
├── services/collection-team/       # Owned monsters, teams, knockdown/healing, internal workflows, migrations
├── services/encounter/             # Opponent preview, battle state machine, action log, outbox
├── services/economy-progression/   # Wallet, daily claims, purchases, and US-24 settlement workflows
├── services/encounter-history/     # Immutable settled-encounter projections, RabbitMQ consumer, REST queries
└── game-bff/                       # Stateless edge security and bootstrap/preparation aggregation
infra/
├── keycloak/                       # Realm, optimized image, custom theme, and runtime configuration
├── postgres/                       # Idempotent startup role/schema provisioning
├── rabbitmq/                       # AMQPS TLS broker configuration
├── scripts/                        # Local secrets, HTTPS smoke test, upgrade test, CD helper
└── traefik/                        # Static and dynamic gateway configuration
compose.yaml                        # Backend, infrastructure, and Traefik stack
compose.frontend.yaml               # Separately deployable frontend stack and network attachment
frontend/                           # React application and unprivileged Nginx image
```

Architecture and API ownership rules are in `docs/architecture`. The [authentication guide](docs/architecture/authentication/authentication.md) explains the current Keycloak/OIDC design. The [deployment guide](docs/deployment.md) documents CI checks, GHCR publishing, deployment, secrets and server setup.
