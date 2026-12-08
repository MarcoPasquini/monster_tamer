# Collection & Team Service

## Overview

The **Collection & Team** service (`backend/services/collection-team`, Maven artifact `collection-team-service`, Kotlin package `it.uni.monstertamer.collection`, PostgreSQL schema `collection_team`) is the authoritative owner of:

1. **Player-owned monster instances (`OwnedMonster`)**: level, current HP, knockdown status, `knockdownUntil` rest deadline, and acquisition/update timestamps, with one instance per `(playerId, speciesId)`.
2. **Active teams (`Team` and `TeamSlot`)**: ordered selections of 1–3 distinct, living, owned monsters with optimistic team `version` tracking.
3. **Starter initialization, knockdown/rest recovery, and idempotent internal workflow commands**: starter grants, purchase prevalidation/healing/level upgrades, team validation for encounters, and atomic encounter consequences.

`collection-team-service` imports `it.uni.monstertamer:monster-stats` (`MonsterStatScalingPolicy`) for deterministic integer level-scaling of `maxHp`, `attack`, and `speed`, imports `it.uni.monstertamer:service-auth` (`@RequireServiceClient`) to authorize internal callers, and integrates with `monster-catalog-service`'s internal `/internal/v1/catalog/species` endpoints via a typed Quarkus REST client (`CatalogRestClient` / `RestCatalogGateway`) secured with `@OidcClientFilter` (OAuth 2.0 `client_credentials` against IAM).

## Package Structure (Clean Architecture)

```text
it.uni.monstertamer.collection/
├── domain/
│   ├── exception/DomainExceptions.kt
│   ├── model/
│   │   ├── CatalogEnums.kt                  # ElementType, MonsterStatus
│   │   ├── CollectionWorkflowModels.kt      # CollectionOperationType, EncounterOutcome, AcquisitionOutcome, CollectionOperationRecord
│   │   ├── OwnedMonster.kt                  # Aggregate root: starter/capture factories, heal, upgradeLevel, applyBattleRemainingHp, knockDown, recoverIfElapsed
│   │   ├── SpeciesCatalogEntry.kt           # SpeciesAbility, SpeciesCatalogEntry (using monster-stats BaseStats)
│   │   └── Team.kt                          # Aggregate root + TeamSlot (contiguous 1..3 slots, distinct monsters)
│   └── policy/
│       ├── CollectionPolicies.kt            # TeamValidationPolicy, DefeatConsequencePolicy, AcquisitionPolicy
│       └── MonsterStatCalculator.kt         # Wraps MonsterStatScalingPolicy + 25% capture HP policy
├── application/
│   ├── command/CollectionCommands.kt
│   ├── exception/ApplicationExceptions.kt
│   ├── port/outbound/OutboundPorts.kt       # OwnedMonsterRepository, TeamRepository, CollectionOperationRepository, CatalogGateway, ClockPort, CollectionPolicySettings, OperationPayloadCodec
│   ├── query/CollectionQueries.kt
│   ├── result/CollectionResults.kt
│   └── usecase/
│       ├── ApplicationSupport.kt            # TransactionRunner, MonsterViewAssembler, IdempotentOperationStore
│       ├── ApplyEncounterConsequencesUseCase.kt
│       ├── RosterAndTeamQueryUseCases.kt    # ListOwnedMonstersUseCase, GetOwnedMonsterUseCase, RecoverKnockedDownMonsterUseCase, GetCurrentTeamUseCase
│       ├── TeamCommandUseCases.kt           # SaveTeamUseCase, ValidateTeamForEncounterUseCase
│       └── WorkflowPurchaseAndStarterUseCases.kt # GrantStartersUseCase, PrevalidatePurchaseUseCase, ApplyHealPurchaseUseCase, ApplyLevelUpgradePurchaseUseCase
├── adapter/
│   ├── inbound/rest/
│   │   ├── CollectionOpenApiApplication.kt  # OpenAPI 3.1 metadata, bearerAuth scheme, and ProblemDetails schema
│   │   ├── InternalCollectionResource.kt    # /internal/v1/collection/** (never routed via Traefik)
│   │   ├── RosterResource.kt                # /api/v1/roster/**
│   │   ├── TeamResource.kt                  # /api/v1/teams/**
│   │   ├── dto/CollectionDtos.kt
│   │   ├── error/
│   │   │   ├── ApplicationExceptionMappers.kt
│   │   │   ├── CollectionScopeFilter.kt
│   │   │   ├── CorrelationIdFilter.kt
│   │   │   └── ProblemResponses.kt
│   │   └── mapper/CollectionRestMapper.kt
│   └── outbound/
│       ├── client/
│       │   ├── CatalogClientDtos.kt
│       │   ├── CatalogRestClient.kt
│       │   └── RestCatalogGateway.kt
│       ├── persistence/
│       │   ├── entity/
│       │   │   ├── CollectionOperationJpaEntity.kt
│       │   │   ├── OwnedMonsterJpaEntity.kt
│       │   │   └── TeamJpaEntity.kt       # TeamJpaEntity, TeamSlotId, TeamSlotJpaEntity
│       │   ├── mapper/
│       │   │   ├── CollectionPersistenceMapper.kt
│       │   │   └── JacksonOperationPayloadCodec.kt
│       │   └── repository/
│       │       ├── JpaCollectionOperationRepository.kt
│       │       ├── JpaOwnedMonsterRepository.kt
│       │       └── JpaTeamRepository.kt
│       └── time/SystemClockAdapter.kt
└── config/CollectionConfiguration.kt
```

Dependencies strictly point inward:

- `domain` imports only Kotlin/Java standard library types and `it.uni.monstertamer.stats` (zero Quarkus, Jakarta, Hibernate, Jackson, or MicroProfile imports).
- `application` depends only on `domain`, outbound ports, CDI `@ApplicationScoped`, and JTA `@Transactional`.
- `adapter/inbound/rest` invokes use cases, enforces public user audience/scopes (`CollectionScopeFilter`) and internal service-client policy (`@RequireServiceClient`), and maps errors to RFC 9457 `application/problem+json`.
- `adapter/outbound/persistence` implements repository ports against PostgreSQL schema `collection_team`.
- `adapter/outbound/client` implements `CatalogGateway` via Quarkus REST Client (`quarkus-rest-client-jackson`) and `quarkus-rest-client-oidc-filter` (`@OidcClientFilter`) for automatic OAuth 2.0 `client_credentials` token acquisition, caching, and renewal.

## Database Schema & Constraints

Flyway owns schema creation in `src/main/resources/db/migration/V1__create_collection_team_tables.sql`:

- **`owned_monsters`**:
  - `uq_owned_monsters_player_species (player_id, species_id)` enforces at most one owned monster per species per player.
  - `uq_owned_monsters_id_player (id, player_id)` supports the composite ownership foreign key from `team_slots`.
  - `chk_owned_monsters_level (level BETWEEN 1 AND 100)` aligns with `MonsterStatScalingPolicy`.
  - `chk_owned_monsters_knockdown_consistency` enforces `(status = 'KNOCKED_DOWN' AND current_hp = 0 AND knockdown_until IS NOT NULL) OR (status = 'AVAILABLE' AND current_hp > 0 AND knockdown_until IS NULL)`.
- **`teams`** and **`team_slots`**:
  - `uq_teams_player_id (player_id)` and `uq_teams_id_player (id, player_id)` ensure one current team per player.
  - `chk_team_slots_position (slot_position BETWEEN 1 AND 3)` and `uq_team_slots_team_monster (team_id, owned_monster_id)` prevent teams above 3 slots or with duplicate monsters.
  - Composite foreign keys `fk_team_slots_teams (team_id, player_id)` and `fk_team_slots_owned_monsters (owned_monster_id, player_id)` enforce cross-player team isolation at the PostgreSQL level.
- **`collection_operations`**:
  - `uq_collection_operations_type_key (operation_type, operation_key)` stores SHA-256 request fingerprints and `JSONB` response payloads for idempotent replay and conflict detection (`409 IDEMPOTENCY_KEY_REUSED`).
  - Partial unique index `uq_collection_operations_player_starter` enforces at most one `STARTER_INITIALIZATION` per player.
  - Partial unique index `uq_collection_operations_player_type_idempotency` prevents reusing the same `Idempotency-Key` across different encounters or purchase payloads.

## Design Choices & Game Rules

1. **Derived stats via `monster-stats` + `CatalogGateway`**: Only mutable progress (`level`, `currentHp`, `status`, `knockdownUntil`) is persisted in `collection_team.owned_monsters`; `maxHp`, `attack`, `speed`, `imageUrl`, and species metadata are derived from Monster Catalog base stats using `MonsterStatScalingPolicy`. `RestCatalogGateway` calls `monster-catalog-service`'s internal `/internal/v1/catalog/species` endpoints using Quarkus's `@OidcClientFilter` (`client_id=collection-team`, `scope=catalog:read`, `aud=monster-catalog-internal`, acquired and renewed automatically from IAM `POST /oauth2/token` via `client_credentials` with no static fallback token or custom token cache). It supports a configurable TTL read cache (`collection.catalog.cache-ttl`, default `PT5M` in runtime and `PT0S` in `%test`), explicit connect/read timeouts (`2000ms` / `3000ms`), and one bounded retry on transient `5xx` or transport failures. Malformed catalog payloads (invalid UUIDs, unknown `ElementType`, blank fields, invalid stats/ability constraints raising `IllegalArgumentException` or `DomainValidationException`) and OIDC token acquisition failures (`OidcClientException`) fail fast as non-retryable `CatalogUnavailableException` (`503 CATALOG_UNAVAILABLE`) without blaming the caller with `400`.
2. **Safe-GET effective knockdown recovery + write-side persistence**: Knockdown recovery uses `knockdownUntil = now + collection.knockdown.rest-duration` (default `PT5M`). In accordance with the safe-GET contract in [conventions.md](./conventions.md), read-only endpoints (`GET /api/v1/roster/monsters`, `GET /api/v1/roster/monsters/{ownedMonsterId}`, `GET /api/v1/teams/current`) and read-only prechecks (`POST /internal/v1/collection/purchases/prevalidate`, `POST /internal/v1/collection/teams/validate`) project the effective `AVAILABLE` / full-`maxHp` state in memory via `MonsterViewAssembler.effectiveRecovered` **without** mutating PostgreSQL rows or bumping entity versions. Recovery is persisted strictly inside write commands: `POST /api/v1/roster/monsters/{ownedMonsterId}/recover` (which returns `409 MONSTER_STILL_RESTING` if called early) and mutating workflows (`SaveTeamUseCase`, `ApplyHealPurchaseUseCase`, `ApplyLevelUpgradePurchaseUseCase`, `ApplyEncounterConsequencesUseCase`).
3. **Healing vs. upgrades and proportional HP scaling**: Potion healing (`heal`) rejects knocked-down monsters (`422 MONSTER_KNOCKED_DOWN`) so potions cannot bypass the knockdown rest timer, computes the bounded delta `minOf(healAmount, maxHp - currentHp)` to cap healed HP at `maxHp` without signed integer overflow (including `Int.MAX_VALUE`), and rejects monsters already at full HP (`422 MONSTER_ALREADY_FULL_HP`). Shop level upgrades (`upgradeLevel`) also reject knocked-down monsters (`422 MONSTER_KNOCKED_DOWN`), optionally check `expectedCurrentLevel` (`409 MONSTER_LEVEL_CONFLICT`), advance `level` by `1` up to `100`, and scale `currentHp` proportionally to preserve the previous HP percentage via `((currentHp * newMaxHp) + (oldMaxHp / 2)) / oldMaxHp` clamped to `1..newMaxHp` so upgrading an active monster never yields `0 HP`.
4. **Sequential evaluation of defeat/flight rules**: During `ApplyEncounterConsequencesUseCase`, each `0 HP` team monster and any `flightPenaltyMonsterId` is evaluated against the remaining collection count (`> 3` -> permanent deletion + team-slot compaction and version bump; `<= 3` -> `KNOCKED_DOWN` on defeat, protected from loss on flight) so a player with 3 or fewer monsters never loses their last monsters. Victory captures new species at `max(1, (maxHp * 25) / 100)`, upgrades lower-level owned species to the defeated opponent's level while scaling `currentHp` proportionally in percentage (`>= 1 HP` for `AVAILABLE` monsters; `KNOCKED_DOWN` monsters advance in level while preserving `0 HP` and `knockdownUntil` until recovery), or signals `DUPLICATE_BONUS_ELIGIBLE` when the owned species level is `>=` the defeated opponent's level.
5. **Concurrency serialization & lock-free catalog resolution**: Remote `CatalogGateway` lookups always execute **outside** database transactions, PostgreSQL locks, and JDBC pool checkouts via `TransactionRunner` (`@Transactional(REQUIRES_NEW)`). Mutating use cases follow a split transaction boundary: validate input and perform a short unlocked pre-read (checking idempotency replays and collecting immutable `speciesId`s), release the DB connection, resolve species metadata from Monster Catalog, and only then enter a narrow locked write transaction (`pg_advisory_xact_lock` + `PESSIMISTIC_WRITE` row locks) to revalidate local state and commit. In `SaveTeamUseCase` and `ApplyEncounterConsequencesUseCase`, if a concurrent write introduces a previously unseen `speciesId` during that narrow window, the transaction rolls back immediately to release all locks, resolves the missing species unlocked, and retries the write transaction once (bounded). `ApplyEncounterConsequencesUseCase` acquires locks in strict `encounter:<encounterId>` -> `player:<playerId>` order (deadlock-free since no other use case acquires `encounter:*`) and rechecks cross-encounter `Idempotency-Key` uniqueness after acquiring `player:<playerId>` so concurrent distinct encounters reusing the same `Idempotency-Key` return `200` for the winner and `409 IDEMPOTENCY_KEY_REUSED` for the loser while preserving fast natural encounter replay.
6. **Public vs. internal security separation**:
   - The JWT verifier accepts both `monster-tamer-api` (user tokens) and `collection-team-internal` (internal service tokens), while each route enforces its exact token type:
   - Public endpoints (`/api/v1/roster/**`, `/api/v1/teams/**`) are routed through Traefik, validate RS256 IAM JWTs, enforce the `monster-tamer-api` user audience (`403 FORBIDDEN` for internal service tokens) and `game:read` (`GET`) or `game:write` (`PUT`/`POST`) scopes (`403 INSUFFICIENT_SCOPE`) in `CollectionScopeFilter`, derive `playerId` strictly from the verified JWT `sub` claim, and return `403 OWNERSHIP_VIOLATION` on cross-player access or `404 MONSTER_NOT_FOUND` when absent.
   - Internal workflow endpoints (`/internal/v1/collection/**`) are **not** routed publicly by Traefik and are protected by `@RequireServiceClient` (`it.uni.monstertamer:service-auth`), enforcing `audience = "collection-team-internal"`, endpoint-specific scopes (`collection:read` / `collection:write`), and explicit caller allow-lists (`player-profile`, `economy-progression`, `encounter`). User JWTs, wrong audiences, wrong scopes, or unlisted callers receive `403 FORBIDDEN`.
   - Outbound calls to `monster-catalog-service` never forward the inbound caller's token; `@OidcClientFilter` transparently acquires, caches, and renews `collection-team`'s own short-lived `catalog:read` service token (`aud=monster-catalog-internal`) from IAM using the secret mounted at `/run/secrets/oidc_client_secret`.

## REST & Internal Workflow Endpoints

| Route | Auth Policy (Audience / Caller / Scope) | Purpose | Key Errors (`application/problem+json`) |
|---|---|---|---|
| `GET /api/v1/roster/monsters` | User JWT (`monster-tamer-api`, `game:read`) | List authenticated player's roster (with optional `status`, `inTeam` filters) | `400 VALIDATION_FAILED`, `401`, `403 INSUFFICIENT_SCOPE` / `FORBIDDEN`, `503 CATALOG_UNAVAILABLE` |
| `GET /api/v1/roster/monsters/{ownedMonsterId}` | User JWT (`monster-tamer-api`, `game:read`) | Inspect single owned monster with scaled stats and abilities | `400`, `401`, `403 OWNERSHIP_VIOLATION` / `FORBIDDEN`, `404 MONSTER_NOT_FOUND` |
| `POST /api/v1/roster/monsters/{ownedMonsterId}/recover` | User JWT (`monster-tamer-api`, `game:write`) | Explicitly trigger recovery once rest period has elapsed | `401`, `403 OWNERSHIP_VIOLATION` / `FORBIDDEN`, `404 MONSTER_NOT_FOUND`, `409 MONSTER_STILL_RESTING` |
| `GET /api/v1/teams/current` | User JWT (`monster-tamer-api`, `game:read`) | Read current team, slot order, version, and encounter validity | `401`, `403 INSUFFICIENT_SCOPE` / `FORBIDDEN` |
| `PUT /api/v1/teams/current` | User JWT (`monster-tamer-api`, `game:write`) | Replace active team (1–3 distinct living owned monsters, optimistic `expectedVersion`) | `400`, `401`, `403 OWNERSHIP_VIOLATION` / `FORBIDDEN`, `409 TEAM_VERSION_CONFLICT`, `422 TEAM_*` |
| `POST /internal/v1/collection/starters` | Service JWT (`collection-team-internal`, `player-profile`, `collection:write`) | Idempotent starter initialization (`Idempotency-Key` required) | `400`, `401`, `403 FORBIDDEN`, `409 IDEMPOTENCY_KEY_REUSED` / `STARTER_ALREADY_GRANTED`, `422 UNKNOWN_SPECIES` |
| `POST /internal/v1/collection/purchases/prevalidate` | Service JWT (`collection-team-internal`, `economy-progression`, `collection:read`) | Advisory check of ownership and heal/upgrade eligibility | `400`, `401`, `403 FORBIDDEN` / `OWNERSHIP_VIOLATION`, `404 MONSTER_NOT_FOUND`, `409 MONSTER_LEVEL_CONFLICT`, `422 MONSTER_KNOCKED_DOWN` / `MONSTER_ALREADY_FULL_HP` / `MAX_LEVEL_REACHED` |
| `POST /internal/v1/collection/purchases/heal` | Service JWT (`collection-team-internal`, `economy-progression`, `collection:write`) | Idempotent potion heal (`Idempotency-Key` required) | `400`, `401`, `403 FORBIDDEN` / `OWNERSHIP_VIOLATION`, `404`, `409 IDEMPOTENCY_KEY_REUSED`, `422 MONSTER_KNOCKED_DOWN` / `MONSTER_ALREADY_FULL_HP` |
| `POST /internal/v1/collection/purchases/upgrade` | Service JWT (`collection-team-internal`, `economy-progression`, `collection:write`) | Idempotent +1 level upgrade with proportional HP scaling (`Idempotency-Key` required) | `400`, `401`, `403 FORBIDDEN` / `OWNERSHIP_VIOLATION`, `404`, `409 IDEMPOTENCY_KEY_REUSED` / `MONSTER_LEVEL_CONFLICT`, `422 MONSTER_KNOCKED_DOWN` / `MAX_LEVEL_REACHED` |
| `POST /internal/v1/collection/encounters/consequences` | Service JWT (`collection-team-internal`, `economy-progression`, `collection:write`) | Natural `encounterId`-idempotent atomic battle outcome & capture/upgrade/loss/knockdown application | `400`, `401`, `403 FORBIDDEN` / `OWNERSHIP_VIOLATION`, `409 IDEMPOTENCY_KEY_REUSED`, `422` |
| `POST /internal/v1/collection/teams/validate` | Service JWT (`collection-team-internal`, `encounter`, `collection:read`) | Authoritative active team validation & stat snapshot for Encounter | `400`, `401`, `403 FORBIDDEN`, `409 TEAM_VERSION_CONFLICT`, `422 TEAM_*` |

The generated OpenAPI 3.1 contract snapshot (declaring `bearerAuth`, `201 GrantStartersResponse`, explicit `Idempotency-Key` optionality, and RFC 9457 `ProblemDetails` `application/problem+json` error responses) is stored in [collection-team-openapi.yaml](../../openapi/collection-team-openapi.yaml). Regenerate it directly from Quarkus SmallRye OpenAPI with:

```bash
./mvnw -B -ntp -pl backend/services/collection-team -am package -DskipTests \
  -Dquarkus.smallrye-openapi.store-schema-directory=target/openapi
cp backend/services/collection-team/target/openapi/openapi.yaml docs/openapi/collection-team-openapi.yaml
```

## Running the Tests

Prerequisites: JDK 25+ and Docker (for disposable PostgreSQL integration tests via Quarkus DevServices / Testcontainers).

Run unit, ArchUnit architecture, PostgreSQL persistence, REST/security/Catalog integration tests, packaged JAR integration test (`CollectionPackagedIT`), and Detekt static analysis for `monster-stats` and `collection-team-service`:

```bash
./mvnw -B -ntp -pl backend/services/collection-team -am verify
```

Run only fast unit + architecture tests (no Docker/Quarkus startup):

```bash
./mvnw -B -ntp -pl backend/services/collection-team -am test \
  -Dtest="OwnedMonsterTest,TeamAndPoliciesTest,CollectionUseCasesTest,RestCatalogGatewayTest,CollectionArchitectureTest"
```

Run the full multi-module backend build and verification suite:

```bash
./mvnw -B -ntp clean verify
```

Verify upgrading an existing pre-`collection-team` PostgreSQL volume in place (seeding with only `01-create-iam.sh` + `02-create-monster-catalog.sh`, running `postgres-init`, starting `collection-team`, checking Flyway + `/q/health/ready`, idempotent rerun, and password rotation):

```bash
./infra/scripts/test-postgres-upgrade.sh
```

> **PostgreSQL provisioning on fresh and existing volumes**: `compose.yaml` runs a one-shot `postgres-init` service (`infra/postgres/provision-databases.sh`, `restart: "no"`) after `postgres` becomes healthy and before `iam`, `monster-catalog`, and `collection-team` start (`condition: service_completed_successfully`). The script idempotently creates missing service roles (`CREATE ROLE`) or updates existing passwords (`ALTER ROLE ... WITH LOGIN PASSWORD`), ensures schema creation/ownership (`CREATE SCHEMA IF NOT EXISTS ... AUTHORIZATION ...`), and sets each role's `search_path`. Existing `postgres-data` volumes upgrade automatically in both local Compose and CD with no manual SQL steps.
