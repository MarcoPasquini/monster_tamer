# Monster Tamers — Gateway, Game BFF and Edge Architecture

## Purpose

This document defines the responsibilities of Traefik, NGINX and the Game Backend-for-Frontend (BFF), and explains how authentication and request context move through the system. It complements `../overview/services.md`, which assigns business ownership, and `../workflows/workflows.md`, which specifies domain workflows.

The central distinction is:

- **Traefik is the public gateway and reverse proxy.** It handles transport, routing and edge protection.
- **NGINX serves the React application.** It handles static assets and SPA fallback.
- **The Game BFF is a screen-oriented query-composition service.** It combines data owned by domain services.
- **Domain services own all business rules and authoritative state.**

## Runtime topology

```text
Browser
   |
   | HTTPS, one public origin
   v
Traefik
   |-- /realms/monster-tamer/* -> Keycloak (game-realm OIDC and hosted login)
   |-- /resources/*            -> Keycloak (hosted-login static assets)
   |-- /api/v1/players/*    -> Player Profile
   |-- /api/v1/friends/*    -> Player Profile
   |-- /api/v1/catalog/*    -> Monster Catalog
   |-- /api/v1/roster/*     -> Collection & Team
   |-- /api/v1/teams/*      -> Collection & Team
   |-- /api/v1/encounters/* -> Encounter
   |-- /api/v1/economy/*    -> Economy & Progression
   |-- /api/v1/history/*    -> Encounter History
   |-- /api/v1/game/*       -> Game BFF
   |                         Game BFF -> domain-service query APIs
   |
   `-- /*                   -> NGINX -> React static assets / SPA fallback

Domain services
   |-- PostgreSQL service-owned schemas
   |-- RabbitMQ versioned integration events
   `-- Internal REST only where a workflow needs an immediate result
```

Only Traefik is publicly exposed. Domain-service, BFF, Keycloak, PostgreSQL, RabbitMQ, Mailpit and NGINX ports are internal to their respective deployment networks except for explicitly documented local-development ports. The backend and frontend use separate Compose files and networks. Traefik joins both networks; NGINX joins only the frontend network, while browser API calls enter the backend exclusively through Traefik HTTPS routes. The backend Compose stack has no dependency on the frontend container.

## Traefik responsibilities

### Routing

Traefik matches API prefixes before the frontend catch-all route. API requests are forwarded to the owning service; all other frontend routes go to NGINX.

The baseline routing convention is:

- Services expose their full `/api/v1/...` paths.
- Traefik forwards those paths unchanged.
- Traefik does not strip `/api/v1`.
- `/api/*` never falls back to `index.html`.
- Unknown API routes return an API-compatible error, not an HTML page.

Keeping the prefix unchanged removes ambiguity between public routes and service-local routes. Any future prefix stripping must be documented per router and verified by gateway tests.

### TLS and transport

Traefik owns:

- HTTPS termination.
- HTTP-to-HTTPS redirection.
- Certificate configuration.
- Backend health-aware load balancing.
- Forwarding the original authorization and correlation headers.
- Correct forwarded-header handling so services can understand the external scheme/host without blindly trusting arbitrary clients.

Backend service-to-service traffic remains within the controlled deployment network. This does not replace JWT verification and authorization at each service.

### Edge protection

Traefik applies common middleware for:

- Stricter rate limits on login, registration and token refresh.
- Appropriate general API rate limits.
- Request-body size limits.
- Common security headers where applicable to API responses.
- Sanitized access logging.

Rate limits are not a substitute for application-level credential protection, idempotency or ownership checks. Access logs must not record passwords, authorization tokens or sensitive request bodies.

### Correlation

Traefik forwards `X-Correlation-ID`. If no valid value is present, the edge or first application hop generates one. Every service includes it in structured logs and propagates it to internal calls and events.

A correlation ID connects diagnostics for one request/workflow. It is not a security credential or an idempotency key.

### What Traefik must not do

Traefik must not:

- Aggregate profile, wallet, roster or encounter data.
- Validate team rules.
- Calculate rewards or battle outcomes.
- Write to service databases.
- Become the only component verifying authentication.
- Contain game initialization or settlement workflow state.

These are application responsibilities, not reverse-proxy responsibilities.

## NGINX responsibilities

NGINX serves the Vite production build and owns frontend delivery behavior:

- Static hashed assets receive long cache lifetimes.
- `index.html` receives a short or revalidated cache lifetime.
- Unknown non-API frontend paths return `index.html` for SPA routing.
- Existing static files are served directly.
- `/api/*` requests are never handled through SPA fallback.
- Compression and static-content headers may be configured without changing API semantics.

NGINX does not call domain services or compose game data.

## Why a Game BFF exists

A browser screen often needs data from several services. Without a BFF, the browser would have to know every internal ownership boundary, coordinate all calls and interpret partial failures for each screen.

The Game BFF is a separate Quarkus edge service because Traefik cannot perform this aggregation. It exposes a small number of frontend-oriented endpoints such as:

```text
GET /api/v1/game/bootstrap
GET /api/v1/game/preparation
```

The BFF is not a new domain service and is not counted among the six application domain services. Its exported OpenAPI 3.1 contract snapshot (`GET /api/v1/game/bootstrap`, `GET /api/v1/game/preparation`, `/api/v1/game/*` `404`/`405` Problem Details, and `/api/*` fallback) is stored in [game-bff-openapi.yaml](../../openapi/game-bff-openapi.yaml). Regenerate it directly from Quarkus SmallRye OpenAPI with:

```bash
./mvnw -B -ntp -pl backend/game-bff package -DskipTests \
  -Dquarkus.smallrye-openapi.store-schema-directory=target/openapi
cp backend/game-bff/target/openapi/openapi.yaml docs/openapi/game-bff-openapi.yaml
```

### BFF responsibilities

The BFF may:

1. Verify the caller's JWT and derive the player ID from verified claims.
2. Validate request syntax and screen parameters.
3. Call the required domain-service query APIs using typed clients.
4. Execute independent calls in parallel while remaining on the chosen blocking/reactive model consistently.
5. Map upstream DTOs into a stable screen response.
6. Include only the data needed by the screen.
7. Distinguish required and optional sections during failures.
8. Propagate correlation and authorization context.
9. Apply a total time budget and upstream timeouts.
10. Return an appropriate aggregated response or Problem Details error.

The BFF has no gameplay database and owns no profile, roster, wallet, encounter or history record.

### What the BFF must not do

The BFF must not:

- Decide whether a team is valid.
- Grant starters or initialize a wallet.
- Claim a daily bonus from a `GET` endpoint.
- Calculate prices, damage, levels, rewards or duplicate bonuses.
- Update HP, coins, levels or teams.
- Orchestrate purchases, initialization or encounter settlement.
- Maintain a second authoritative game-state store.
- Publish domain integration events.
- Hide an upstream mutation inside a query for convenience.
- Trust a browser-supplied player ID instead of the verified token subject.

**The BFF composes queries. Domain services own rules. Explicit domain-service process managers coordinate cross-service commands.**

## Game bootstrap composition

For US-03, `GET /api/v1/game/bootstrap` (optional query parameter `pendingEncounterId`) retrieves the state required to construct the initial game screen using Mutiny (`Uni.combine().all()`) with per-call timeouts (`bff.upstream.call-timeout`, default `PT2.5S`), an overall screen budget (`bff.upstream.overall-budget`, default `PT5S`), and strict Jackson unknown-property rejection (`quarkus.jackson.fail-on-unknown-properties=true`). All protected responses emit `Cache-Control: no-store`.

| Section | Authoritative service | Typical content | Baseline availability |
|---|---|---|---|
| Profile | Player Profile | Display name, username, avatar, timezone, initialization state | Required |
| Friends | Player Profile | Friend counts and pending received request preview | Optional / degradable |
| Onboarding | Monster Catalog | Starter species catalog when `initialized = false` | Required for starter selection (`UNAVAILABLE` degrades with warning) |
| Roster | Collection & Team | Owned monsters (`inTeam`, HP, level, `KNOCKED_DOWN`) + next upgrade quotes | Required after initialization (`upgradeQuotes` may degrade to `PARTIAL`/`UNAVAILABLE`) |
| Current team | Collection & Team | Active team slots (1..3) and validity | Required after initialization |
| Economy | Economy & Progression | Balance (`coins`), daily-bonus status/calendar, potion tiers (`BASE`/`PRO`/`ULTRA`) | Wallet required after initialization; daily bonus & potions optional/degradable |
| Active encounter | Encounter | Resumable encounter, if any | Required after initialization so an active battle is not lost from the UI |
| Pending settlement | Economy & Progression | Authoritative settlement status when `pendingEncounterId` is supplied | Optional / degradable (`SETTLEMENT_PENDING` on `PENDING`/`404`/unavailable) |
| Recent history | Encounter History | Recent completed encounters and `latestCompletedEncounter` | Optional / degradable (`historyStatus = UNAVAILABLE` + `degradedServices` + `warnings`) |

The BFF starts independent upstream queries in parallel (Phase 1) and fans out bounded-concurrency `GET /api/v1/economy/upgrades/quote` calls (Phase 2) for `AVAILABLE` monsters (skipping `KNOCKED_DOWN` monsters with `ineligibilityReason = "MONSTER_KNOCKED_DOWN"`). It never calls services sequentially when no data dependency exists.

A response is a view model, not a new source of truth. Each section retains its upstream identifiers and versions needed by subsequent commands.

### Uninitialized player

If Profile reports `initialized = false`, the BFF tolerates downstream `404` responses (mapping absent friends/roster/team/wallet/dailyBonus/encounter/history to `SectionStatus.NOT_INITIALIZED` with no spurious warnings) and fetches Monster Catalog's species list so the frontend can enter starter selection (`US-09`, `bootstrapState = ONBOARDING_REQUIRED` / `INITIALIZATION_IN_PROGRESS` / `INITIALIZATION_FAILED`).

The actual initialization command is sent to Player Profile, not implemented by the BFF.

### Daily bonus

Bootstrap reports whether a daily claim exists (`claimedToday`) and the current monthly calendar status. It must never claim the bonus because `GET` is safe and retryable. Login alone does not auto-claim the bonus (`US-06` *Ricevere il bonus giornaliero di monete*): the player explicitly invokes `POST /api/v1/economy/daily-bonus/claim` with an `Idempotency-Key` (protected by both per-day key fingerprinting and `(playerId, gameDate)` uniqueness, returning `alreadyClaimed = true` on subsequent new keys the same day).

### Active encounter and pending settlement

If Encounter returns a resumable active encounter (`active = true`), the UI can route to that encounter (`bootstrapState = ACTIVE_ENCOUNTER`). When `pendingEncounterId` is supplied and no active encounter exists, the BFF checks `GET /api/v1/economy/settlements/{encounterId}` alongside recent history to distinguish `SETTLEMENT_PENDING` (async RabbitMQ settlement or history projection still catching up) from `READY` or `SETTLEMENT_FAILED`.

## Preparation composition

`GET /api/v1/game/preparation` combines in parallel the screen's required roster, current team (with `valid` and `validationErrors`), wallet (`coins`), potion catalog, active encounter check, and `POST /api/v1/encounters/options` locked opponent preview (noting that Encounter's preview endpoint requires `game:write` on the propagated user JWT alongside `game:read`), followed by parallel bounded-concurrency upgrade quotes. For each owned monster, the BFF surfaces `healEligible` (`currentHp < maxHp`) and `applicablePotions` annotated with `affordable` (`coins >= priceCoins`), without performing any purchase or price calculation itself.

If `POST /api/v1/encounters/options` returns `422` (invalid team) or `409` (active encounter or conflict), the BFF maps that domain rejection cleanly into `encounterPreview.status` (`BLOCKED_INVALID_TEAM`, `BLOCKED_ACTIVE_ENCOUNTER`, `BLOCKED_CONFLICT`) with `blockedCode` and `blockedDetail`, rather than treating it as a `500` or degraded service.

Starting an encounter remains a command sent to Encounter. Encounter performs final team validation and snapshotting even if preparation already displayed a valid team.

## Partial failure policy

The BFF must never silently convert an unavailable required section into an empty list, zero balance or `null` that looks authoritative.

### Required section failure

If a required upstream section is unavailable, times out or returns an invalid response:

- Return `503 Service Unavailable` (`UPSTREAM_UNAVAILABLE`) when the required capability is temporarily unavailable.
- Return `504 Gateway Timeout` (`UPSTREAM_TIMEOUT`) when a required upstream call or the overall screen budget times out.
- Return `502 Bad Gateway` (`UPSTREAM_BAD_GATEWAY`) for an invalid/malformed/5xx upstream response.
- Include the BFF correlation ID and a stable error code.
- Do not return fabricated default gameplay data.

### Optional section failure

If an optional section such as recent history, friends, daily bonus, potions, upgrade quotes, or preparation preview fails (`503`/timeout/`502`), the response succeeds (`200 OK`) with explicit degradation metadata: the section's `status` is set to `UNAVAILABLE` (or `PARTIAL` for upgrade quotes), and `warnings` plus `degradedServices` identify the affected service, section, and error code. The response schema distinguishes `UNAVAILABLE` from a successful empty list or `NOT_INITIALIZED`.

The frontend may display a retry control for that section. It must not treat an optional failure as proof that no records exist.

### Authentication, domain, and method errors

The BFF immediately propagates upstream `401` and `403` responses (even from optional sections) without swallowing them into `degradedServices`, and maps `NotAllowedException` to `405 METHOD_NOT_ALLOWED` Problem Details (preserving the `Allow` header). All internal downstream TLS certificates (`keycloak`, `player-profile`, `monster-catalog`, `collection-team`, `economy-progression`, `encounter`, `encounter-history`) are trusted via `bff-truststore.p12`.

## Timeouts, retries and load behavior

Every BFF upstream client defines:

- Connection timeout.
- Read timeout.
- Overall screen time budget.
- Maximum concurrency appropriate to the service.
- Bounded retry behavior.

Safe `GET` requests may receive a small bounded retry when the failure is transient and the time budget permits. Retries use backoff and jitter. The default should favor few or no automatic retries to avoid multiplying load during an outage.

Non-idempotent commands are not retried automatically unless their idempotency key/command ID protects them. The BFF does not issue such commands in the baseline design.

## Authentication and authorization

The detailed token model, sequence flows, design rationale and credential-activated Google/Facebook integration are in `../authentication/authentication.md`.

### Keycloak responsibilities

Keycloak:

- Hosts registration with required unique username/email, login with either identifier, password recovery and TOTP.
- Brokers Google/Facebook authentication when provider credentials are configured.
- Implements OIDC Authorization Code + PKCE with exact redirect URIs and single-use codes.
- Issues signed JWT access tokens through its realm token endpoint for authorization-code, refresh-token and service-client client-credentials grants.
- Publishes OIDC metadata and rotating public verification keys.
- Rotates refresh tokens and rejects replay.

The verified token subject (`sub`) is the stable Keycloak user/player ID used by other services. Tokens include the public realm issuer, `monster-tamer-api` or internal audience, scopes, expiration and key-selection metadata required for validation.

### Validation at every application

Traefik may apply authentication middleware as defense in depth, but the BFF and every protected domain service still verify:

- Signature against trusted JWKS keys.
- Issuer.
- Audience.
- Expiration and not-before constraints.
- Required scopes/claims where applicable.

Network location alone is not authentication. A container being reachable only on an internal network does not grant it arbitrary authority.

### Ownership

Each domain service derives the player ID from verified claims and applies it to queries and commands. Collection, Encounter, Economy, History and Player Profile enforce ownership even if the BFF already filtered data.

The BFF and internal clients do not ask a service to operate on an arbitrary player ID merely because a request body contains one.

### Internal service calls

Internal calls either:

- Propagate the authenticated user JWT unchanged with Quarkus `@AccessToken` where the operation is performed for that user, or
- Use a Keycloak client-credentials token through Quarkus `@OidcClientFilter` for a defined workflow operation. Keycloak registers each confidential service client with explicit audience, workflow-scope and `client_id` mappers.

The receiving internal endpoint uses `@Authenticated` and `service-auth` `@RequireServiceClient` to enforce its exact audience, scope and allowed caller. Service tokens have no refresh token and use the Keycloak service-account UUID as `sub`; authorization uses the mapped `client_id`. User tokens retain the Keycloak user UUID subject. Keycloak signs both token types.

Workflow commands such as applying encounter consequences still carry the player ID as data to be authorized against the encounter settlement context. They are not generic public progress-update endpoints. Internal APIs are not routed publicly through Traefik.

## Browser token handling

- Access, refresh and ID tokens remain in memory rather than `localStorage` or refresh cookies. Keycloak's SSO cookie is separate and supports `prompt=none` Authorization Code + PKCE after reload.
- The SPA validates the OAuth `state` at its callback and uses the standard form-encoded `/realms/monster-tamer/protocol/openid-connect/token` grant; it never sends a client secret.
- API requests use same-origin `/api` routes and `Authorization: Bearer ...` headers.
- After a confirmed token-expiration `401`, the frontend may use the in-memory refresh token once and retry the original request once if it is safe or idempotency-protected. Every refresh response replaces the refresh token.

One public origin minimizes CORS exposure. Development origins are explicitly allow-listed only when separate origins are unavoidable.

## Caching and state ownership

The BFF does not introduce an authoritative cache. The frontend uses TanStack Query for remote-state caching and invalidation. Optional Redis caching in Catalog or Encounter remains local to those services and follows `../backend/persistence.md`.

A BFF response may be cached only if a future explicit caching policy preserves player isolation, freshness and authorization. No such cache is required initially.

## Browser command flow

The frontend normally sends commands directly to the owning public service:

```text
Save team              -> PUT  /api/v1/teams/current
Start encounter        -> POST /api/v1/encounters
Execute battle action  -> POST /api/v1/encounters/{encounterId}/actions
Claim daily bonus      -> POST /api/v1/economy/daily-bonus/claim
Read potion options    -> GET  /api/v1/economy/potions
Purchase healing       -> POST /api/v1/economy/purchases/heal
Read level-up quote    -> GET  /api/v1/economy/upgrades/quote
Purchase level-up      -> POST /api/v1/economy/purchases/upgrade
```

The BFF supplies initial/query data for these screens. After a mutation, TanStack Query invalidates or updates affected screen/query keys. This does not make the BFF authoritative.

## Local and deployed routing

In production-like Docker Compose:

1. Start `compose.yaml` to create the backend and frontend networks and run the backend and Traefik.
2. Start `compose.frontend.yaml` to attach NGINX to the frontend network only.
3. Browser requests Traefik over HTTPS.
4. Traefik routes frontend traffic to NGINX and API traffic to backend containers.
5. The BFF calls internal domain-service URLs.
6. Domain services use their own PostgreSQL schemas and RabbitMQ credentials.

During frontend development, Vite may run separately and proxy `/api` to Traefik. Integration and end-to-end tests must use production-like Traefik routing so path and header assumptions are tested.

## Edge verification requirements

Tests must verify:

- Every API prefix reaches the correct service.
- `/api/v1` remains unchanged under the baseline configuration.
- API paths never return the SPA HTML fallback.
- Frontend SPA fallback works for non-API routes.
- Authorization and correlation headers are forwarded.
- Protected services reject invalid tokens even when called directly in the integration environment.
- Rate and request-size limits behave as configured.
- BFF parallel aggregation returns correct data and does not mutate state.
- Required and optional upstream failures follow the documented policy.
- No upstream timeout causes unbounded waiting or unbounded retries.

See `../verification/verification.md` for the complete test strategy.
