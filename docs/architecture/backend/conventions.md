# Monster Tamers — Backend Conventions

## Purpose

These conventions make names and contracts consistent across services, databases, events and tests. They apply to new backend code and to revisions of the architecture documents. Existing user-story terminology remains authoritative for business meaning.

When a convention needs an exception, document the reason in the affected service rather than silently introducing a competing style.

## Project namespace and modules

The selected example namespace is `it.uni.monstertamer`. Replace `org.acme`; do not retain generated greeting classes as service architecture examples.

Maven `groupId`:

```text
it.uni.monstertamer
```

Use the following canonical module names:

| Deployable | Module directory | Maven `artifactId` | Kotlin base package | PostgreSQL schema |
|---|---|---|---|---|
| Player Profile | `backend/services/player-profile` | `player-profile-service` | `it.uni.monstertamer.profile` | `player_profile` |
| Monster Catalog | `backend/services/monster-catalog` | `monster-catalog-service` | `it.uni.monstertamer.catalog` | `monster_catalog` |
| Collection & Team | `backend/services/collection-team` | `collection-team-service` | `it.uni.monstertamer.collection` | `collection_team` |
| Encounter | `backend/services/encounter` | `encounter-service` | `it.uni.monstertamer.encounter` | `encounter` |
| Economy & Progression | `backend/services/economy-progression` | `economy-progression-service` | `it.uni.monstertamer.economy` | `economy_progression` |
| Encounter History | `backend/services/encounter-history` | `encounter-history-service` | `it.uni.monstertamer.history` | `encounter_history` |
| Game BFF | `backend/game-bff` | `game-bff` | `it.uni.monstertamer.bff` | None |
| Monster Stats (shared policy library) | `backend/libs/monster-stats` | `monster-stats` | `it.uni.monstertamer.stats` | None |
| Service Auth (shared security library) | `backend/libs/service-auth` | `service-auth` | `it.uni.monstertamer.serviceauth` | None |

Container image names use `monster-tamer/<artifactId>`. Directory and artifact names contain no ampersands, spaces or uppercase letters.

The schema names are logical ownership names. Local development may host them in one PostgreSQL instance, but each service retains its own migrations and credentials.

## Kotlin naming

- Classes, interfaces and objects: `PascalCase`.
- Functions, properties and parameters: `camelCase`.
- Packages: lowercase with no underscores.
- Constants: `UPPER_SNAKE_CASE` when they are true constants.
- Type parameters: conventional short PascalCase names.
- Acronyms use normal class casing: `EncounterId`, `JwtClaims`, `JpaEncounterRepository`, not `EncounterID`, `JWTClaims` or `JPAEncounterRepository`.

Domain classes use singular business names: `OwnedMonster`, `Team`, `WalletTransaction`, `DailyBonusClaim`. Collections and query results use plural names where appropriate.

Boolean properties should read as predicates, such as `initialized`, `active` or `eligible`, without unnecessary Hungarian prefixes.

## Role-based class names

| Role | Suffix or pattern | Example |
|---|---|---|
| REST resource | `Resource` | `EncounterResource` |
| HTTP request | `Request` | `ExecuteActionRequest` |
| HTTP response | `Response` | `EncounterResponse` |
| Application use case | `UseCase` | `StartEncounterUseCase` |
| Application command | `Command` | `StartEncounterCommand` |
| Application query | `Query` | `GetEncounterHistoryQuery` |
| Application result | `Result` or business-specific response model | `ClaimDailyBonusResult` |
| Local repository port | `Repository` | `EncounterRepository` |
| Remote service port | `Gateway` | `TeamGateway` |
| JPA repository adapter | `Jpa...Repository` | `JpaEncounterRepository` |
| Persistence entity | `JpaEntity` | `EncounterJpaEntity` |
| REST-client implementation | `Rest...Gateway` | `RestTeamGateway` |
| Domain policy | Business-specific `Policy` or `Calculator` | `TurnOrderPolicy`, `DamageCalculator` |
| Domain event | Past-tense business fact | `EncounterCompleted` |
| Integration event | Past tense plus schema major | `EncounterCompletedV1` |
| Messaging consumer | `Consumer` | `EncounterCompletedConsumer` |
| DTO/entity mapper | `Mapper` | `EncounterPersistenceMapper` |

`Service` is reserved for a clearly defined domain or application service that does not fit a use-case name. Avoid `Manager`, `Helper`, `Data`, `Info`, `Stuff`, `Common` and catch-all `Util` names.

Do not name a class `Impl` merely because an interface exists. Its name should identify the implementation technology or behavior, such as `RestTeamGateway`.

## API paths and HTTP methods

Public APIs use `/api/v1` and resource-oriented paths. Existing representative routes are:

```text
GET   /realms/monster-tamer/.well-known/openid-configuration
GET   /realms/monster-tamer/protocol/openid-connect/auth
POST  /realms/monster-tamer/protocol/openid-connect/token
GET   /realms/monster-tamer/protocol/openid-connect/certs
GET   /realms/monster-tamer/protocol/openid-connect/logout
GET   /api/v1/players/me
PATCH /api/v1/players/me
POST  /api/v1/players/me/initialization
GET   /api/v1/friends
GET   /api/v1/catalog/species
GET   /api/v1/catalog/species/{speciesId}
GET   /api/v1/catalog/abilities
GET   /api/v1/catalog/abilities/{abilityId}
GET   /api/v1/catalog/type-effectiveness
GET   /api/v1/roster/monsters
PUT   /api/v1/teams/current
POST  /api/v1/encounters/options
POST  /api/v1/encounters
GET   /api/v1/encounters/{encounterId}
POST  /api/v1/encounters/{encounterId}/actions
GET   /api/v1/economy/wallet
GET   /api/v1/economy/daily-bonus
POST  /api/v1/economy/daily-bonus/claim
GET   /api/v1/economy/potions
POST  /api/v1/economy/purchases/heal
GET   /api/v1/economy/upgrades/quote?ownedMonsterId={ownedMonsterId}
POST  /api/v1/economy/purchases/upgrade
GET   /api/v1/economy/settlements/{encounterId}
GET   /api/v1/history/encounters
GET   /api/v1/history/encounters/{encounterId}
GET   /api/v1/game/bootstrap
GET   /api/v1/game/preparation
```

Conventions:

- Path segments are lowercase `kebab-case`.
- Resource collections are normally plural.
- Path parameters use `camelCase` inside documentation placeholders, for example `{encounterId}`.
- Use nouns for resources. Action endpoints such as `claim` and `actions` are acceptable where they represent a well-defined command rather than arbitrary RPC.
- `POST` creates resources or executes non-idempotent-by-HTTP commands.
- `PUT` replaces a complete current representation, such as the current team.
- `PATCH` performs the defined partial profile update.
- `GET` and `HEAD` are safe: they do not claim bonuses, start encounters, settle rewards or change gameplay state.
- Public API versioning begins at `/api/v1`. Breaking changes require an explicit versioning decision rather than silently changing existing semantics.
- Economy's daily-bonus status `GET` is a read-only calendar query; the claim `POST` requires `Idempotency-Key`.
- Economy's potion catalog `GET` is read-only and reports configured prices/healing. A heal-purchase `POST` accepts the tier and owned-monster ID, derives player identity from the user JWT, and requires `Idempotency-Key`; the client never supplies the amount or price.
- Economy's upgrade quote `GET` is read-only and reports Collection's current level plus the configured next price. The upgrade `POST` requires `Idempotency-Key` and the quote's `expectedSuccessfulUpgradeCount`; that count is only a stale-quote precondition. Economy derives the price from server-owned state/configuration, while Collection owns monster validation and mutation.
- Economy's settlement status `GET /api/v1/economy/settlements/{encounterId}` is read-only (`game:read`) and reports the asynchronous settlement lifecycle (`PENDING`, `COLLECTION_APPLIED`, `COMPLETED`, `FAILED`), `outcome`, timestamps (`completedAt`, nullable `settledAt`), nullable `rewards` and nullable actual Collection `consequences` for the authenticated owner (`400 VALIDATION_FAILED` for invalid UUIDs, `403 OWNERSHIP_VIOLATION` for another player's settlement, `404 SETTLEMENT_NOT_FOUND` when absent or still queued in Encounter's outbox).
- All five player-owned services (`player-profile`, `collection-team`, `encounter`, `economy-progression`, `encounter-history`) enforce cross-player ownership uniformly with `403 OWNERSHIP_VIOLATION` on existing resources belonging to another player and `404` only for nonexistent resources, reject unknown JSON properties with `400 MALFORMED_REQUEST`, and emit `Cache-Control: no-store` on protected API responses.

Services receive the full `/api/v1/...` path. Traefik does not strip this prefix under the baseline configuration. Keycloak OIDC endpoints use `/realms/monster-tamer/protocol/openid-connect/*`; discovery uses `/realms/monster-tamer/.well-known/openid-configuration`. Paths are forwarded unchanged.

## JSON conventions

- Property names: `camelCase`.
- Enum values: `UPPER_SNAKE_CASE`, for example `ACTIVE`, `VICTORY` or `KNOCKED_DOWN`.
- IDs: canonical UUID strings unless a specific contract documents another stable identifier.
- Instants: ISO-8601 UTC strings with offset, mapped to `Instant` in backend code.
- Game dates: ISO-8601 `YYYY-MM-DD`, mapped to `LocalDate` and interpreted in the configured game timezone.
- Durations and timestamps use explicit field meanings: timestamp fields such as `acquiredAt` and `updatedAt` are instants; a duration field must include its unit or use a documented ISO-8601 duration representation.
- Coins and other integer monetary amounts use integer types, never `Float` or `Double`.
- Versions, quantities and amounts use appropriately bounded integer types.
- Absence and explicit null must not be conflated in PATCH contracts. Define field optionality and nullability in OpenAPI.
- Responses do not expose password hashes, token secrets, internal failure details or persistence-only fields. Standard OAuth 2.0 token and error responses are the deliberate exception to camelCase: fields such as `access_token`, `expires_in`, `refresh_token` and `error_description` use the protocol-defined snake_case names, and token responses include `Cache-Control: no-store`.

Use `encounterId`, `playerId` and `ownedMonsterId`, not abbreviated or inconsistent alternatives such as `encounterID`, `player_id` or `monster_id`, in JSON.

## Problem Details and status codes

Errors use `application/problem+json` according to RFC 9457, which obsoletes RFC 7807. A response contains the standard Problem Details fields plus:

- `code`: stable machine-readable `UPPER_SNAKE_CASE` code.
- `correlationId`: request correlation ID.
- `fieldErrors`: optional field-level validation details.

Example shape:

```json
{
  "type": "https://monster-tamer.example/problems/team-invalid",
  "title": "Team cannot be saved",
  "status": 422,
  "detail": "The selected team contains a knocked-down monster.",
  "instance": "/api/v1/teams/current",
  "code": "TEAM_MONSTER_INELIGIBLE",
  "correlationId": "2ab7d08d-0e33-4f05-8c1a-6240f6c83687"
}
```

The example hostname is a documentation identifier, not a deployment requirement.

| Status | Use |
|---|---|
| `400` | Malformed JSON, invalid syntax or structurally invalid request parameters |
| `401` | Missing, expired or invalid authentication |
| `403` | Authenticated caller lacks permission or ownership |
| `404` | Resource does not exist or must not be disclosed |
| `405` | HTTP method is not supported on the matched route (`METHOD_NOT_ALLOWED`) |
| `409` | Version conflict, incompatible operation state or idempotency-key reuse with a different request |
| `422` | Syntactically valid request violates a domain rule |
| `429` | Edge or application rate limit exceeded |
| `500` | Unexpected server failure without sensitive implementation details |
| `502` | Gateway/BFF received an invalid or failed upstream response |
| `503` | Required upstream or service capability is temporarily unavailable |

A legitimate repeated idempotent request returns the stored original result; it is not automatically a `409`. Reusing the same key for a different request fingerprint is `409 IDEMPOTENCY_KEY_REUSED`.

Error codes are stable API contracts. Log correlation IDs, not passwords, authorization tokens or sensitive request bodies. OAuth token and redirectable authorization errors use the protocol-defined `error`/`error_description` fields rather than replacing them with Problem Details; unsafe or non-redirectable local API errors still use Problem Details.

## Idempotency and concurrency

### Idempotency-Key

Mutating workflows that can be retried across a network boundary accept:

```text
Idempotency-Key: <client-generated-opaque-value>
```

The server stores at least:

- Authenticated player or caller identity.
- Operation type.
- Idempotency key.
- Request fingerprint.
- Operation ID and status.
- Original result or enough durable data to reconstruct it exactly.

The uniqueness scope must include player/caller and operation type as appropriate. The same key and same request returns the original result. The same key with a different request fingerprint returns `409`.

The frontend reuses the key only for retries of the same intended operation. A genuinely new purchase, claim attempt with new semantics or initialization request uses a new key. Daily claims additionally have the natural `(playerId, gameDate)` uniqueness constraint.

### Encounter commandId

Encounter actions include a `commandId` and expected encounter version. The command ID identifies one intended action and is unique within the encounter. Repeating it returns the recorded result. A stale expected version returns `409` and requires refetching authoritative state.

### Correlation

Use `X-Correlation-ID` for request/workflow correlation. Accept and propagate a valid inbound value or generate a new one. Internal messages include correlation and causation IDs where available. Correlation IDs aid tracing but are not idempotency keys.

## Event conventions

### Names

Integration event names are lowercase, dot-separated, past tense and end in the schema major version:

```text
encounter.completed.v1
encounter.settlement.completed.v1
history.encounter.recorded.v1
```

The corresponding Kotlin contract names are:

```text
EncounterCompletedV1
EncounterSettlementCompletedV1
EncounterHistoryRecordedV1
```

The producer owns the contract. The baseline required completion events are `encounter.completed.v1` from Encounter and `encounter.settlement.completed.v1` from Economy & Progression. Other events are optional and must not be added without a consumer or diagnostic requirement.

### Envelope

Every integration event includes:

```json
{
  "eventId": "uuid",
  "eventType": "encounter.completed.v1",
  "eventVersion": 1,
  "occurredAt": "ISO-8601 instant",
  "aggregateId": "uuid",
  "correlationId": "uuid",
  "causationId": "uuid or absent",
  "payload": {}
}
```

`eventId` identifies one event publication record. `aggregateId` identifies the emitting aggregate root: `encounterId` for `encounter.completed.v1` and `settlementId` for `encounter.settlement.completed.v1`. Consumers also enforce operation-specific natural uniqueness such as `payload.encounterId`; they must not assume broker delivery is unique.

Events contain identifiers and the minimum immutable data required by consumers. They do not expose JPA entities, private table dumps or mutable references to producer state.

### Compatibility

Within `v1`, add only backward-compatible optional fields and preserve existing field meanings. Removing or renaming required fields, changing types or changing semantics requires a new major version. Consumers ignore unknown optional fields where the chosen serializer supports it safely.

### Broker naming

Use a durable topic exchange named `monster-tamer.events` unless deployment configuration documents an alternative. Consumer queue names identify the consumer and purpose, for example:

```text
economy.encounter-settlement.v1
history.encounter-settlement.v1
```

Dead-letter queues append `.dlq`. Queue names do not contain environment secrets or instance-specific random values. RabbitMQ acknowledgments occur only after local commit.

## Database conventions

- Tables: plural `snake_case`, such as `owned_monsters`, `team_slots` and `wallet_transactions`.
- Columns: `snake_case`, such as `player_id`, `created_at` and `updated_at`.
- Primary keys: `id` unless a documented natural key is more appropriate.
- Reference columns: singular referenced concept plus `_id`, such as `owned_monster_id`.
- Unique constraints: `uq_<table>_<columns>`.
- Indexes: `idx_<table>_<columns_or_purpose>`.
- Check constraints: `chk_<table>_<rule>`.
- Foreign keys: `fk_<table>_<referenced_table>` within the same service-owned schema only.
- Timestamps representing an instant use PostgreSQL `TIMESTAMP WITH TIME ZONE` and UTC application handling.
- Game dates use SQL `DATE`, not a timestamp truncated according to a browser timezone.

No cross-schema foreign keys are allowed. Cross-service identifiers are validated through service behavior and workflow contracts.

### Migrations

Each persistent service owns versioned migrations under its own `src/main/resources/db/migration`. Migration filenames follow:

```text
V1__create_player_profile_tables.sql
V4__add_projected_username.sql
```

Migration versions are never reused or edited after promotion to a shared environment. Roll-forward changes use a new migration. Initialization and tests must not rely on production schema creation through unrestricted Hibernate auto-update.

## Configuration and secrets

- Environment variables: `UPPER_SNAKE_CASE`.
- Prefer Quarkus-standard configuration property names and their built-in environment mappings where available.
- Non-secret defaults live in `application.properties` or documented Compose configuration.
- Database credentials, Keycloak bootstrap/service/provider secrets and RabbitMQ credentials come from the deployment secret mechanism.
- Browser/Vite configuration contains public values only.
- The game timezone is one explicit backend configuration value shared by daily-bonus behavior; it is not inferred per request from the browser.

Service configuration includes explicit HTTP client connect/read timeouts, database settings, RabbitMQ retry/dead-letter settings and JWT issuer/audience expectations.

Keycloak service clients are confidential, service-account-enabled clients with explicit audience/scope/`client_id` mappers. Raw client secrets belong only in each caller's deployment secret configuration and Keycloak's runtime configuration. Service tokens do not include a refresh token. See `../authentication/authentication.md` for the client and resource-server adoption pattern.

## Test naming and placement

Test source packages mirror the class under test where practical.

- Plain unit tests: `<ClassUnderTest>Test`.
- Quarkus integration tests: `<Feature>IT` or the project's established Maven Failsafe convention.
- Architecture tests: `<Boundary>ArchitectureTest`.
- Contract tests: `<ProviderOrConsumer>ContractTest`.

Domain and application unit tests should be deterministic and should not start Quarkus. Container-backed tests use the real PostgreSQL/RabbitMQ behavior required by the test rather than replacing every infrastructure interaction with a mock.

See `../verification/verification.md` for required test layers and failure scenarios.

## Documentation conventions

Architecture documents use lowercase `kebab-case` filenames. Service names use their canonical human-readable names, while code examples use the canonical package names above.

Cross-references use relative Markdown links. Changes to ownership, workflow order, event contracts or dependency rules must update every affected document rather than leaving contradictory alternatives in place.
