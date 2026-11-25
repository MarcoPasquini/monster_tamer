# Monster Tamers — Technical Architecture

This document translates the boundaries in `services.md` and the storage decisions in `persistence.md` into a concrete client, server and communication design.

## Technology choices

### Client

- **React + TypeScript**, built with **Vite**.
- **TanStack Router** for type-safe SPA routing, route guards, search parameters and data-loading integration.
- **TanStack Query** for remote server state, caching, retries, invalidation and request status. It is recommended as an additional dependency because React, Router and Form do not solve server-state synchronization.
- **TanStack Form** for registration, login, profile, team and gameplay forms.
- **Zustand only for ephemeral client state** that does not belong in the URL or a server cache.
- **shadcn/ui** for accessible application components, with the generated component source owned by the frontend project.
- **Three.js** for encounter scenes and other 3D presentation.

TanStack Router is preferred over React Router for this project because typed routes, search parameters and route context are useful for encounter IDs, history filters and authenticated loaders. React Router would also satisfy the requirements, but maintaining two routing approaches is unnecessary.

### Server

- **Kotlin + Quarkus** for the seven domain services and the Game BFF.
- **REST/JSON** for synchronous commands and queries.
- **PostgreSQL** for authoritative state, using blocking Hibernate ORM with Panache initially.
- **RabbitMQ** for durable asynchronous domain events, paired with transactional outboxes. Kafka is unnecessary at the expected scale.
- **Redis only as an optional cache**, not as authoritative storage or the default event transport.
- **SmallRye JWT** for access-token issuance and verification, with JWKS-based key distribution.
- **Traefik** as the public reverse proxy and API gateway.

### Deployment

- Build the React application into static assets and serve them through **NGINX**.
- Package each backend service as a container.
- Use **Docker Compose** for local development and initial single-host deployment.
- Run one PostgreSQL instance with separate service-owned schemas initially, plus RabbitMQ and optional Redis.

## Runtime topology

```text
Browser
  | HTTPS
  v
Traefik
  |-- /                         -> NGINX -> React static assets and SPA fallback
  |-- /api/v1/auth/*            -> Identity & Access
  |-- /api/v1/players/*         -> Player Profile
  |-- /api/v1/friends/*         -> Player Profile
  |-- /api/v1/catalog/*         -> Monster Catalog
  |-- /api/v1/roster/*          -> Collection & Team
  |-- /api/v1/teams/*           -> Collection & Team
  |-- /api/v1/encounters/*      -> Encounter
  |-- /api/v1/economy/*         -> Economy & Progression
  |-- /api/v1/history/*         -> Encounter History
  |-- /api/v1/game/*            -> Game BFF
  |
  +-----------------------------> internal service-to-service REST
                                -> RabbitMQ domain events
                                -> PostgreSQL authoritative state
                                -> optional Redis cache
```

Traefik owns edge routing and transport concerns. It does not contain game rules, compose screen data or become the only place where authentication is enforced.

The **Game BFF is a separate Quarkus edge service** because Traefik cannot aggregate profile, roster, wallet, active encounter and history responses. It exposes screen-oriented read models such as game bootstrap and preparation state. Domain services remain authoritative.

## Client architecture

### Suggested module layout

```text
src/
  app/
    router/
    providers/
    config/
  routes/
    login
    register
    game/
      prepare
      encounter/$encounterId
      result/$encounterId
      history
      collection
      catalog
      profile
      friends
  features/
    auth/
    profile/
    friends/
    catalog/
    roster/
    team/
    economy/
    encounter/
    history/
  components/
    ui/                 # shadcn/ui generated primitives
    layout/
    feedback/
  three/
    scenes/
    loaders/
    animation/
  lib/
    api/
    errors/
    auth/
  stores/               # small, ephemeral Zustand stores only
```

Feature modules own their API functions, query keys, forms and feature components. Shared UI components must not import feature-specific gameplay logic.

### Routing

Use TanStack Router with a generated file-based route tree and a typed router context containing authentication and query-client access.

- Public routes: registration and login.
- Protected game routes: preparation, encounter, result, collection, catalog, history, profile and friends.
- Route `beforeLoad` guards check authentication before entering protected branches.
- Route loaders prefetch query data where useful, but TanStack Query remains responsible for cache lifetime and invalidation.
- Encounter and result IDs are typed path parameters.
- History pagination and catalog filters are typed search parameters, making views bookmarkable and restorable.

The server still authorizes every request. A frontend route guard is navigation behavior, not a security boundary.

### State ownership

| State | Owner |
|---|---|
| Roster, team, wallet, streak, catalog and history | Domain services, cached by TanStack Query |
| Active encounter and turn state | Encounter service, cached by TanStack Query |
| Current authenticated identity | Auth module and in-memory access-token state |
| Selected tab, open dialog and draft team selection | Local React state or a small Zustand store |
| Route parameters, selected encounter and history filters | TanStack Router URL state |
| Three.js camera, animations and loaded scene objects | Three.js scene controller |
| Form values and validation state | TanStack Form |

Do not copy TanStack Query data into Zustand. Zustand is unnecessary for most screens and should not become a second server-state cache or the source of truth for HP, coins, teams or battle outcomes.

After a successful mutation, invalidate or update the affected query keys. For example, healing invalidates the roster and wallet; ending an encounter invalidates the active encounter, roster, wallet and history.

### Forms and validation

TanStack Form handles field state and user-facing validation for:

- Registration and login.
- Display-name, avatar and faction changes.
- Friend-management inputs.
- Team drafts and substitutions.
- Healing, upgrade and encounter-action confirmation where applicable.

Client validation improves feedback but never replaces backend validation. API validation errors are mapped back to form fields or a form-level error. Requests rejected because of stale game state trigger query refetching rather than silent client-side correction.

### API client and types

Use a single typed HTTP wrapper around `fetch` that provides:

- Base URL and JSON handling.
- Authorization-token attachment.
- Request/correlation IDs.
- Idempotency-key support for mutations.
- Consistent RFC 7807 `application/problem+json` error parsing.
- Access-token refresh and one retry of the original request after a confirmed `401` caused by token expiration.
- No automatic retry of non-idempotent commands unless an idempotency key is present.

Expose OpenAPI documents from Quarkus services and generate TypeScript transport types from them. Handwritten frontend types should not drift from backend contracts. DTOs remain separate from Three.js scene models and UI view models.

### Three.js integration

Three.js is a presentation layer, not a gameplay engine for authoritative rules.

- Mount a scene inside a React component using a canvas ref and effect lifecycle.
- Keep the render loop outside React state updates; do not trigger a React render for every animation frame.
- Convert encounter DTOs into scene/view models before passing them to the renderer.
- Use glTF/GLB assets for monsters and animations where available.
- Load assets asynchronously and show a 2D loading/fallback state.
- Dispose geometries, materials, textures, animation mixers and the renderer when leaving the route.
- Pause rendering when the page is hidden when appropriate.
- Respect reduced-motion preferences and provide accessible HTML controls for all battle actions.

The server decides attack order, damage, HP, victory, flight, rewards and losses. The client sends an action command, receives the new authoritative state and animates the transition. Random values generated by Three.js or browser code are visual only.

## Server architecture

### Service implementation

Each domain service is an independent Quarkus application with layers similar to:

```text
resource/       REST resources and request/response DTOs
service/        application use cases and transaction boundaries
domain/         entities, value objects, rules and domain events
repository/     Panache repositories and persistence adapters
client/         typed clients for synchronous service calls
messaging/      outbox publishers and idempotent event consumers
config/         security, serialization and infrastructure configuration
```

Keep web DTOs separate from persistence entities. Domain services validate business invariants even when the BFF or frontend already performed the same check.

The services are:

1. **Identity & Access:** registration, login, token issuance, refresh and JWKS publication.
2. **Player Profile:** profile, faction, initialization and US-28 friend management.
3. **Monster Catalog:** species and ability reference data.
4. **Collection & Team:** owned monsters, roster rules and active team.
5. **Encounter:** opponent generation, battle state machine and persisted actions.
6. **Economy & Progression:** wallet, purchases, rewards, daily bonuses and streaks.
7. **Encounter History:** immutable completed-encounter read models.
8. **Game BFF:** screen aggregation only; not an additional domain service.

### Synchronous calls

Use typed Quarkus REST clients for calls that require an immediate answer, such as:

- BFF aggregation of game screens.
- Encounter validation of the active team.
- Economy & Progression orchestration of roster healing or upgrades.

Use explicit connect/read timeouts and bounded retries. Retry only idempotent operations unless an idempotency key protects the command. Propagate correlation IDs and security context.

Avoid long chains of synchronous calls. Encounter completion consequences are handled asynchronously through the settlement workflow rather than having the browser call each service independently.

### Asynchronous events

RabbitMQ carries durable domain events such as:

- `game.initialization.requested.v1`
- `encounter.completed.v1`
- `economy.purchase.requested.v1` when an asynchronous purchase flow is selected
- `history.encounter.recorded.v1` when useful for UI refresh or diagnostics

Each publishing service writes its state change and outbox record in one PostgreSQL transaction. A publisher relays unpublished outbox records to RabbitMQ. Consumers acknowledge messages only after committing their own state and processed-event record.

RabbitMQ delivery is at least once, so consumers must be idempotent. `encounterId` identifies encounter settlement; purchases and initialization use their own operation IDs. Dead-letter queues and retry limits prevent poison messages from being retried forever.

Events carry identifiers and the minimum immutable data needed by consumers. They are versioned and are not a mechanism for exposing private database tables.

## Communication contracts

### REST conventions

Use `/api/v1` and resource-oriented endpoints. Representative routes are:

```text
POST /api/v1/auth/register
POST /api/v1/auth/login
POST /api/v1/auth/refresh
GET  /api/v1/players/me
PATCH /api/v1/players/me
GET  /api/v1/friends
GET  /api/v1/catalog/species
GET  /api/v1/roster/monsters
PUT  /api/v1/teams/current
POST /api/v1/encounters/options
POST /api/v1/encounters
GET  /api/v1/encounters/{encounterId}
POST /api/v1/encounters/{encounterId}/actions
GET  /api/v1/economy/wallet
POST /api/v1/economy/daily-bonus/claim
POST /api/v1/economy/purchases/heal
POST /api/v1/economy/purchases/upgrade
GET  /api/v1/history/encounters
GET  /api/v1/history/encounters/{encounterId}
GET  /api/v1/game/bootstrap
GET  /api/v1/game/preparation
```

The exact endpoint list can evolve without changing service ownership. Encounter options should have a stable selection/generation ID so starting an encounter refers to the options actually shown to the player.

Use:

- `400` for malformed requests.
- `401` for missing, expired or invalid authentication.
- `403` for ownership or authorization failures.
- `404` when a resource does not exist or must not be disclosed.
- `409` for state conflicts, duplicate claims or stale versions.
- `422` for valid JSON that violates domain rules.

Return RFC 7807 problem details with a stable machine-readable error code, human-readable detail, correlation ID and optional field errors.

### Encounter command protocol

An action command contains:

- `commandId`, generated once for each intended action.
- Expected encounter version.
- Action type and action-specific data, such as ability ID or replacement monster ID.

Encounter validates the command, version, ownership and state, then persists the action and new state atomically. Repeating a `commandId` returns the already recorded result rather than executing the action again. A stale version returns `409` and causes the client to refetch.

WebSockets are not required for the initial single-player, turn-based game. REST commands and queries are sufficient for battle actions and reconnection. A push channel can be introduced later if friend challenges or other real-time features are added.

### Idempotency

Mutations such as daily-bonus claims, purchases, initialization and encounter completion accept an `Idempotency-Key` header or an equivalent command ID. The backend stores the key and its result. The frontend retains the same key across network retries but creates a new key for a genuinely new operation.

## Authentication and transport security

- Traefik terminates HTTPS and redirects HTTP to HTTPS.
- Identity & Access issues short-lived signed JWT access tokens and publishes public keys through JWKS.
- The browser keeps the access token in memory rather than `localStorage`.
- If persistent login is required, use a rotated refresh token in a `Secure`, `HttpOnly`, appropriately `SameSite` cookie. Protect refresh endpoints against CSRF.
- The frontend sends access tokens as `Authorization: Bearer ...` headers to same-origin `/api` routes.
- Traefik may apply authentication middleware as defense in depth, but every resource server still verifies the JWT signature, issuer, audience and expiration.
- Domain services derive player identity from verified token claims and enforce ownership themselves.
- Internal service calls propagate the user context or use a narrowly scoped service identity; network location alone is not authorization.
- Serve the SPA and APIs through one public origin to minimize CORS exposure. If cross-origin development is necessary, allow only explicit development origins.

Apply stricter Traefik rate limits to login, registration and token refresh. Add request-size limits, security headers and sanitized access logs. Never log passwords, tokens or sensitive request bodies.

## Traefik configuration responsibilities

Traefik owns:

- TLS certificates and HTTPS redirection.
- Host and path routing.
- API prefix stripping where required by service routes.
- Static-frontend routing and NGINX forwarding.
- Rate limiting, request-size limits and common security middleware.
- Backend health-aware load balancing when multiple replicas exist.
- Correlation-header forwarding.

NGINX, not Traefik, handles SPA fallback: unknown non-API frontend paths return `index.html`, while `/api/*` paths never fall back to HTML. Static hashed assets receive long cache lifetimes; `index.html` receives a short or revalidated cache lifetime.

Traefik labels or file configuration must remain explicit about path prefixes and whether they are stripped. A routing integration test should verify every service path, authorization-header forwarding and SPA fallback behavior.

## Persistence and caching interactions

Follow `persistence.md` for service-owned schemas and transactional rules. At runtime:

- PostgreSQL is always authoritative.
- Redis, when enabled, caches catalog reads and versioned active encounter state only.
- Encounter actions commit to PostgreSQL before cache update or invalidation.
- Cache misses reconstruct state from PostgreSQL.
- RabbitMQ messages do not replace outbox records or consumer idempotency records.
- Daily claims, wallet updates, team changes and history uniqueness rely on PostgreSQL transactions and constraints.

Backend instances are stateless apart from their external stores, allowing more than one replica without depending on local memory for game state.

## Local and deployed environments

A typical Docker Compose environment contains:

- Traefik.
- NGINX with the Vite production build.
- Game BFF and the seven Quarkus domain services.
- PostgreSQL with a persistent volume.
- RabbitMQ with a persistent volume.
- Optional Redis.

For frontend development, Vite can run separately while `/api` is proxied to Traefik. Backend integration environments use production-like path routing so frontend and gateway assumptions are tested together.

Use environment-specific configuration for URLs, database credentials, JWT keys and RabbitMQ credentials. Secrets come from the deployment secret mechanism rather than source control or the Vite client bundle. Browser configuration contains public values only.

## Observability and verification

- Emit structured JSON logs with service name, correlation ID and operation/encounter ID where appropriate.
- Expose Quarkus health and readiness endpoints for Traefik and container orchestration.
- Collect HTTP latency/error metrics, database pool metrics, RabbitMQ consumer lag and outbox backlog.
- Trace cross-service workflows with propagated trace/correlation context.
- Do not place sensitive gameplay or authentication payloads in logs.

Recommended verification layers:

- Frontend unit/component tests with Vitest and React Testing Library.
- End-to-end browser tests with Playwright through Traefik.
- Quarkus unit and REST tests for domain rules and ownership.
- PostgreSQL/RabbitMQ integration tests using disposable containers.
- Contract tests for generated OpenAPI TypeScript types and event schemas.
- Gateway tests for route matching, prefix stripping, SPA fallback and security headers.

The essential end-to-end scenario is: register, initialize, claim a streak bonus, save a team, start an encounter, execute an action, reconnect, finish the encounter, and verify that wallet, roster and history reflect exactly one settlement.

## Key architectural decisions

1. TanStack Router is the single SPA routing solution.
2. TanStack Query owns remote state; Zustand is optional and limited to ephemeral UI state.
3. Three.js renders authoritative server results but never determines game rules.
4. Traefik is the only public entry point and handles gateway/transport concerns.
5. A Quarkus Game BFF performs aggregation that Traefik cannot provide.
6. Domain services communicate synchronously over REST and asynchronously through RabbitMQ with outboxes.
7. PostgreSQL remains authoritative; Redis is optional and disposable.
8. No WebSocket layer is introduced until a real-time requirement justifies it.
