# Monster Tamers — Architecture Verification Strategy

## Purpose

Architecture is verified through executable rules and behavior, not only through diagrams. This document defines the test layers required to protect service ownership, Clean Architecture, gameplay invariants and cross-service consistency.

The implementation should use the existing Quarkus/JUnit test conventions and add tools such as ArchUnit and Testcontainers only through the relevant module's declared dependencies. The strategy describes required behavior rather than mandating unnecessary test volume.

## Verification levels

| Level | Primary question | Typical scope |
|---|---|---|
| Domain unit tests | Are business rules correct? | Pure Kotlin domain models and policies |
| Application tests | Does a use case coordinate ports and errors correctly? | Use cases with fake/stub outbound ports |
| Architecture tests | Do code dependencies follow the agreed rules? | Compiled packages and module relationships |
| Persistence integration tests | Do mappings, constraints, locks and transactions really work? | Quarkus with disposable PostgreSQL |
| Messaging integration tests | Do outbox and consumers survive duplicates/failures? | Quarkus with RabbitMQ and PostgreSQL |
| REST contract tests | Are public/internal API contracts honored? | Resources, OpenAPI and typed clients |
| BFF/gateway tests | Do routing, aggregation and edge security work? | Traefik, NGINX, BFF and service stubs/containers |
| End-to-end tests | Does the player journey preserve exactly one intended effect? | Browser through the complete deployed stack |

Fast pure tests should cover most rule variations. Container and browser tests focus on integration behavior that cannot be established by mocks.

## Domain unit tests

Domain tests run without Quarkus, a database, RabbitMQ or a web server. They use deterministic clocks and random sources where needed.

### Keycloak

Exercise the real realm's hosted registration with required unique username/email, login with either identifier, password policy and TOTP enrollment/challenge. Confirm registration does not require email verification. Exercise Authorization Code + PKCE, exact redirect/state/nonce handling, single-use codes, standard OAuth errors, JWT/JWKS claims, refresh rotation/replay, SSO reload and RP-Initiated Logout. Verify optional social-provider activation without exposing provider secrets.

### Player Profile

Test valid display-name/avatar changes, deferred initialization profile updates, fencing-token/lease transitions, scheduled recovery backoff, and US-33/US-34 friendship lifecycle rules (initialized-only local projected Keycloak username search with literal LIKE wildcard escaping, exact `totalCount`, and omission/rejection of uninitialized accounts including read-only, patched-only, and failed-initialization profiles; idempotent recipient acceptance, decline/cancel/remove, and participant ownership rejections).

### Monster Catalog

Test reference-data validation and species–ability associations if business rules go beyond CRUD constraints.

### Collection & Team

Cover at least:

- Team sizes below one and above three are rejected.
- Duplicate monsters and duplicate slot positions are rejected.
- Another player's monster cannot enter a team.
- Knocked-down/ineligible monsters cannot enter a team.
- Replacement preserves all invariants.
- Healing restores injured and knocked-down monsters up to allowed max HP, transitioning `KNOCKED_DOWN` back to `AVAILABLE`.
- Level changes obey game limits and reject knocked-down monsters until healed.
- Knockdown has no automatic timeout; both `0 HP` defeat and flight penalties apply `KNOCKDOWN` instead of permanent removal when collection size is 3 or fewer.
- Duplicate species constraints are honored when required by game rules.

### Encounter

Cover at least:

- Exactly one locked opponent option is generated per pending preview, preventing free species/threshold rerolls while recomputing level if team levels change.
- Harmonic-mean opponent-level calculation and threshold boundaries.
- Deterministic damage and turn-order rules.
- Legal and illegal attack/switch/flight transitions.
- Actions against a terminal encounter are rejected.
- Victory, defeat and flight produce the correct terminal state.
- HP and combatant invariants cannot be violated.
- Repeating domain behavior with fixed inputs is deterministic.

### Economy & Progression

Cover at least:

- Wallet cannot become negative.
- Credit/debit/reversal amounts and signs are correct.
- Streak increments only from the preceding game date.
- Streak resets after a gap and starts at one initially.
- Same-day repeat does not change streak or balance.
- Bonus tiers and purchase prices use configured rules.
- Final encounter reward includes actual duplicate-acquisition outcomes correctly.

## Application use-case tests

Use fake repositories/gateways to verify coordination without starting infrastructure. These tests are not a substitute for database integration tests.

Verify that each use case:

- Loads state through the intended outbound port.
- Invokes domain behavior rather than duplicating rules in the use case.
- Returns the correct application result.
- Maps domain violations to stable application errors.
- Does not call a remote gateway after a local validation failure that should stop the workflow.
- Uses the correct operation ID/idempotency reference.
- Stores/resumes the correct workflow state after each step.
- Does not compensate after an unknown timeout outcome.

For purchase workflows, simulate each crash point described in `../workflows/workflows.md` by using controllable fake gateways and operation repositories. For settlement, simulate a lost Collection response and verify that retry requests the same operation and preserves the returned consequence summary.

## Architecture tests

Use architecture tests, such as ArchUnit against compiled Kotlin classes, to enforce the package rules in `../backend/clean-architecture.md`.

### Required rules

1. No `domain` package depends on `application`, `adapter` or `config`.
2. No `domain` class imports Quarkus, CDI, Jakarta REST, JPA, Hibernate, Panache, Jackson, Kotlin Serialization or RabbitMQ APIs.
3. No `application` package depends on concrete `adapter` implementations.
4. Application code does not reference JPA entities, REST request/response DTOs or generated transport-client models directly.
5. REST resources do not access JPA repositories/entities directly.
6. Persistence entities are not returned from REST resources.
7. One service module does not import another service module's domain, application internals or persistence adapter.
8. The BFF module contains no gameplay domain model or persistence entities.

The accepted application use of CDI and `@Transactional` must be represented explicitly in the rules so tests do not contradict the documented pragmatic exception.

### Why not rely only on review

Package visibility and naming alone do not prevent an inward layer from importing an outer implementation. Executable architecture rules make violations visible at build time and provide evidence of the course's architectural discipline.

## PostgreSQL integration tests

Use disposable PostgreSQL containers and real service migrations. Test behavior, not only repository CRUD.

### Required database cases

- Keycloak username and email uniqueness under concurrent registration attempts.
- One wallet per player.
- Balance and ledger commit or roll back together.
- Wallet optimistic/locking behavior under concurrent debits.
- One daily claim per `(playerId, gameDate)` under concurrency.
- Team slot and duplicate-monster constraints.
- Cross-player ownership predicates on all relevant queries.
- Encounter command uniqueness and sequence/version constraints.
- Encounter action + terminal outbox atomicity.
- Purchase debit/reversal uniqueness.
- One settlement per encounter and unique reward references.
- History unique encounter ID and reverse-chronological index/query behavior.
- Processed-event and business effect atomicity.

Tests must prove rollback behavior where a constraint or domain/application failure occurs partway through a local transaction.

### Migration verification

Each persistent service starts from an empty database using its own migrations. Tests should verify that application expectations match the migrated schema and that no service requires another service's tables or foreign keys.

## RabbitMQ and outbox tests

Use real RabbitMQ integration tests for at least one publisher/consumer path per critical contract, especially Encounter → Economy → History.

Verify:

- Business commit and outbox record occur together.
- A publisher crash/delay before broker delivery leaves a publishable outbox record.
- Broker redelivery does not repeat wallet or roster effects.
- Two event IDs representing the same encounter cannot bypass natural `encounterId` idempotency.
- Consumer acknowledgment happens only after durable local intake/effects commit.
- Two workers attempting to advance the same settlement are serialized by its version/lock/lease, and scheduled recovery resumes an abandoned operation.
- Retry limits and dead-letter behavior handle poison messages.
- Unknown optional fields/backward-compatible `v1` changes do not break consumers where supported.
- `EncounterSettlementCompletedV1` contains the final stored reward and consequence summary.

The tests and documentation must describe effectively-once state effects rather than claiming exactly-once broker delivery.

## REST and ownership tests

For every protected resource, test:

- Missing token returns `401`.
- Missing, invalid, expired, wrong-issuer, or unrecognized-audience token returns `401`.
- Validly verified tokens with a disallowed audience (e.g., an internal service token on a public player route or mismatched internal audience), missing required scope (`403 INSUFFICIENT_SCOPE`), or unauthorized caller `client_id` return `403`.
- Authenticated access to another player's resource is rejected according to the `403`/`404` disclosure policy.
- Browser-supplied player IDs cannot override verified token identity.
- Malformed requests return `400` Problem Details.
- Domain violations return `422` with stable error codes.
- Stale versions and key/request-fingerprint conflicts return `409`.
- No response leaks password hashes, secrets or persistence internals.

### Idempotency tests

For initialization, purchases, encounter start/actions and daily claims:

1. Execute a valid command and save its result.
2. Repeat the same command with the same key/command ID.
3. Verify the same logical result and no additional state effect.
4. Reuse the key with a different payload.
5. Verify `409 IDEMPOTENCY_KEY_REUSED` where the general key contract applies.

Simulate a lost response by invoking the retry separately from the original result handling.

## Contract tests

### OpenAPI/REST

Each service exposes its OpenAPI contract. Verify:

- Public route, method and authentication requirements.
- Request/response field names, types, optionality and enum values.
- Problem Details and stable errors.
- Typed Quarkus clients against provider stubs or provider tests.
- Generated frontend TypeScript types against the selected service/OpenAPI versions.

Consumer contract tests should detect a provider change before deployment. Generated transport types remain separate from domain models.

### Integration events

Versioned event schemas define required fields and compatibility. Test producer serialization and consumer deserialization against the same contract, plus consumer handling of duplicate delivery and unsupported versions.

Contract sharing does not permit importing another service's domain or JPA classes.

## Game BFF tests

Use upstream stubs or container-backed services to verify:

- Bootstrap calls independent sections and combines the correct player-owned data.
- No `GET` bootstrap/preparation call causes a mutation upstream.
- An uninitialized profile produces the documented initialization-ready response.
- Required upstream failure returns explicit `502`/`503` behavior, not fake empty gameplay data.
- Optional history degradation is distinguishable from an empty history.
- Upstream `401`, `403`, `404`, `409` and `422` semantics are preserved where required.
- Authorization and correlation context are propagated.
- Client timeouts and overall time budgets prevent unbounded waiting.
- Retry counts remain bounded.
- The BFF has no database writes, domain-event publication or game-rule calculations.

## Traefik and NGINX tests

Run production-like route configuration in integration/end-to-end environments.

Verify:

- Every public API prefix reaches its correct service.
- Services receive the full `/api/v1/...` path.
- Authorization and `X-Correlation-ID` headers survive routing.
- `/api/*` unknown paths never return `index.html`.
- Non-API SPA routes return `index.html` through NGINX.
- Static asset and `index.html` cache policies differ as intended.
- HTTP redirects to HTTPS where certificates are part of the test environment.
- Keycloak realm/token/refresh rate limits and request-size limits work; master/admin endpoints are not publicly routed.
- Security middleware does not strip required content or correlation headers.
- Backend containers are not unintentionally exposed as public entry points.

## Critical end-to-end scenario

The essential browser/API journey is:

1. Register through Keycloak with username, email and password.
2. Configure TOTP, log in with username or email and receive a JWT through Authorization Code + PKCE.
3. Initialize the game with starter content.
4. Claim the daily bonus.
5. Save a valid team.
6. Generate the single locked encounter option preview.
7. Start an encounter.
8. Execute an action.
9. Simulate reconnect and recover the same authoritative encounter.
10. Finish the encounter.
11. Wait for settlement and History recording.
12. Verify profile, wallet, ledger, roster, active encounter and History.

Repeat requests and events at each supported retry point. Final assertions include:

- One initialization result and no duplicate starters/wallet.
- One daily claim for the game date and one corresponding ledger entry.
- One current team and no duplicate team slots.
- One encounter and one result per accepted `commandId`.
- One settlement per encounter.
- One application of each roster consequence.
- Correct reward and duplicate bonus according to actual Collection results.
- One immutable History entry with matching final reward/consequences.
- No active encounter remaining after terminal settlement unless game rules explicitly retain a terminal record for result display.

## Service-specific minimum matrix

| Service | Essential verification focus |
|---|---|
| Keycloak | Username/email registration and login, password/TOTP policy, JWT/JWKS behavior, refresh protection and client credentials |
| Service Auth (shared library) | Shared OIDC config defaults & `KeycloakOidcClientConfigInterceptor` precedence, `@RequireGameAccess` / `@RequireServiceClient` policy checks, real HTTP service-token caching & user-token propagation, and live Keycloak Testcontainers IT (`KeycloakOidcIntegrationIT`) against `monster-tamer.json` |
| Player Profile | Profile ownership, initialization resume and duplicate prevention |
| Monster Catalog | Reference-data contract, Flyway migrations, PostgreSQL constraints, JWT scope checks, `imageUrl`/`asciiArtUrl` asset delivery & immutable caching, packaged JAR IT |
| Monster Stats (shared library) | Deterministic level-scaling invariants (level-1 identity, strict monotonicity, bounds) and ArchUnit zero-framework isolation |
| Collection & Team | Team invariants, ownership, monster progress, idempotent operation results |
| Encounter | Battle rules, locked single-opponent preview, action versions, reconnection, outbox atomicity |
| Economy & Progression | Wallet/ledger atomicity, streaks, purchase compensation, settlement orchestration |
| Encounter History | Final-event consumption, immutability, unique encounter ID, ownership queries |
| Game BFF | Parallel query composition, partial failure, no business state or mutations |

## Observability verification

During integration and failure tests, verify that:

- Structured logs include service name and correlation ID.
- Workflow logs include operation/encounter ID where appropriate.
- Logs exclude passwords, tokens and sensitive gameplay/authentication payloads.
- Health/readiness endpoints reflect the service's actual ability to serve traffic.
- Metrics expose HTTP latency/errors, database pools, consumer failures/lag where supported and outbox backlog.
- Old pending initializations, purchases, compensation-required operations and settlements are observable.

Observability tests need not assert every log line, but critical workflows must be diagnosable without inspecting service databases manually.

## Gateway performance tests

`performance/locustfile.py` provides Locust workloads that use only the public HTTPS gateway and real Keycloak access/refresh tokens. The read workload covers BFF bootstrap/preparation, history and daily-bonus responses, and unauthenticated rejection. A separately selectable `CoreEncounterUser` covers preview, idempotent start, flight, persisted actions, settlement polling and immutable history projection. All requests validate status and response structure; failures and `429` gateway backpressure remain visible in Locust reports.

Use initialized disposable test accounts and the pinned `performance/requirements.txt`. The stateful journey applies normal flight HP/knockdown consequences, so repeated journeys require fresh accounts. See `performance/README.md` for secure token input, TLS CA configuration, execution and CSV/HTML reports. Performance results complement functional tests and do not replace their correctness assertions.

## Build and delivery gate

A change is architecturally complete only when:

1. Relevant domain/application tests pass.
2. Architecture dependency tests pass.
3. Affected database/message/REST contract tests pass.
4. Affected BFF/gateway tests pass.
5. The critical end-to-end path passes for changes touching initialization, encounter or settlement.
6. Documentation and contracts remain consistent with actual behavior.
7. No temporary test service, exposed credential, generated secret or debugging bypass is included in the deliverable.

A successful compilation alone does not verify microservice ownership, transaction boundaries or idempotency.
