# Encounter History Service

## Overview

The **Encounter History** service (`backend/services/encounter-history`, Maven artifact `encounter-history-service`, Kotlin package `it.uni.monstertamer.history`, PostgreSQL schema `encounter_history`) is the read-optimized, immutable projection owner of settled encounters (`US-28`, `US-29`, `US-30`, and the authentication/ownership/integrity requirements of `US-05` and `US-32`).

It is responsible for:

1. **Consuming `EncounterSettlementCompletedV1` (`encounter.settlement.completed.v1`)** from RabbitMQ over AMQPS/TLS (`5671`), after Economy & Progression has confirmed Collection & Team consequences and committed final wallet rewards.
2. **Persisting exactly one immutable history entry per `encounterId`**, atomically alongside its `processed_events` deduplication record before acknowledging the broker delivery (effectively-once business effects over at-least-once RabbitMQ delivery).
3. **Serving reverse-chronological, player-isolated history queries** (`GET /api/v1/history/encounters` and `GET /api/v1/history/encounters/{encounterId}`), enforcing RS256 Keycloak JWT verification via `service-auth`, `monster-tamer-api` audience, `game:read` scope (`@RequireGameAccess`), and `sub`-based ownership checks.

`encounter-history-service` is strictly a read-optimized projection of fully settled encounters. It owns no active encounter state, performs no mutations through REST (`POST`/`PUT`/`PATCH`/`DELETE` return `405 METHOD_NOT_ALLOWED`), and makes zero synchronous calls to other domain services.

## Package Structure (Clean Architecture)

```text
it.uni.monstertamer.history/
├── domain/
│   ├── exception/DomainExceptions.kt
│   └── model/
│       ├── EncounterHistoryEntry.kt       # Immutable aggregate/projection with outcome & team invariants
│       ├── HistoryEnums.kt                # EncounterOutcome, ElementType, AcquisitionOutcome, MonsterStatus
│       └── HistorySnapshots.kt            # Ability, Opponent, TeamMember, Reward, Settled/LostMonster, Consequence snapshots
├── application/
│   ├── command/RecordEncounterHistoryCommand.kt
│   ├── exception/ApplicationExceptions.kt # HistoryEntryNotFoundException, OwnershipViolationException, InvalidIntegrationEventException
│   ├── port/outbound/OutboundPorts.kt     # EncounterHistoryRepository, ProcessedEventRepository, EncounterLockPort, ClockPort
│   ├── query/HistoryQueries.kt            # ListEncounterHistoryQuery, GetEncounterHistoryEntryQuery
│   ├── result/HistoryResults.kt           # RecordEncounterHistoryResult, EncounterHistoryPageResult
│   └── usecase/
│       ├── GetEncounterHistoryEntryUseCase.kt
│       ├── ListEncounterHistoryUseCase.kt
│       └── RecordEncounterHistoryUseCase.kt
├── adapter/
│   ├── inbound/
│   │   ├── messaging/
│   │   │   ├── EncounterSettlementCompletedV1Contract.kt  # Forward-compatible v1 JSON contract + validator
│   │   │   ├── EncounterSettlementConsumer.kt             # Transactional consumption + Micrometer counters + MDC
│   │   │   └── RabbitMqSettlementListener.kt              # Manual-ack AMQPS listener, bounded retries, DLQ, Readiness check
│   │   └── rest/
│   │       ├── EncounterHistoryOpenApiApplication.kt      # OpenAPI 3.1 metadata, bearerAuth scheme, ProblemDetails schema
│   │       ├── EncounterHistoryResource.kt                # GET /api/v1/history/encounters[/{encounterId}]
│   │       ├── dto/EncounterHistoryDtos.kt
│   │       ├── error/
│   │       │   ├── ApplicationExceptionMappers.kt         # Centralized RFC 9457 application/problem+json mappers
│   │       │   ├── CorrelationIdFilter.kt                 # @PreMatching X-Correlation-ID propagation + Cache-Control: no-store
│   │       │   └── ProblemResponses.kt
│   │       └── mapper/EncounterHistoryRestMapper.kt
│   └── outbound/
│       ├── persistence/
│       │   ├── entity/
│       │   │   ├── EncounterHistoryEntryJpaEntity.kt      # @Immutable, updatable = false, JSONB snapshots
│       │   │   └── ProcessedEventJpaEntity.kt             # @Immutable deduplication audit record
│       │   ├── mapper/
│       │   │   ├── HistoryPersistenceMapper.kt
│       │   │   └── PersistenceJsonDtos.kt
│       │   └── repository/
│       │       ├── JpaEncounterHistoryRepository.kt       # Insert-and-read-only Panache/JPA adapter
│       │       ├── JpaProcessedEventRepository.kt
│       │       └── PostgresEncounterLockAdapter.kt        # Deadlock-free pg_advisory_xact_lock per (eventId, encounterId)
│       └── time/SystemClockAdapter.kt
└── config/HistoryConfiguration.kt
```

Dependencies strictly point inward and are enforced at build time by `EncounterHistoryArchitectureTest` (ArchUnit):

- `domain` depends only on the Kotlin/Java standard library (zero Quarkus, Jakarta, Hibernate, Jackson, RabbitMQ, or MicroProfile imports).
- `application` depends only on `domain`, outbound port interfaces, CDI `@ApplicationScoped`, and JTA `@Transactional`.
- `adapter/inbound/rest` never accesses `adapter/outbound/persistence` or `adapter/inbound/messaging`.
- `adapter/outbound/persistence` never depends on inbound adapters.
- No package imports any other domain service or BFF module.

## Design Choices & Invariants

### 1. Immutable Snapshots & Outcome Consistency (`US-28`, `US-29`)

Because catalog definitions, owned monsters, teams, and wallets evolve after an encounter completes (and permanently lost monsters are deleted from `collection_team`), `EncounterHistoryEntry` stores self-contained immutable snapshots of the opponent, the team used (1–3 slots sorted by `slotPosition`), final 64-bit (`Long` / `int64`) coin rewards (including `walletTransactionId` when `totalCoins > 0`, `null` when `0`), and actual monster consequences (acquired, upgraded with `previousLevel`, duplicate species bonus, permanently lost, and knocked-down monsters).

Both the domain model (`EncounterHistoryEntry`) and PostgreSQL `CHECK` constraints enforce outcome consistency:

- `DEFEAT` and `FLIGHT` entries must have `totalCoins = 0`, `baseCoins = 0`, `duplicateBonusCoins = 0`, and `acquisitionOutcome = NONE`.
- `VICTORY` entries enforce `totalCoins = baseCoins + duplicateBonusCoins`, disallow `duplicateBonusCoins > 0` unless `acquisitionOutcome = DUPLICATE_BONUS_ELIGIBLE`, and require matching monster/species fields for `ACQUIRED`, `UPGRADED`, and `DUPLICATE_BONUS_ELIGIBLE`.
- Lost and knocked-down monsters must reference distinct `ownedMonsterId`s belonging to the encounter's team, and knocked-down monsters must have `status = KNOCKED_DOWN` and `currentHp = 0`.

### 2. Effectively-Once Recording Over At-Least-Once RabbitMQ Delivery

`RecordEncounterHistoryUseCase` runs in a single local JTA `@Transactional` boundary combining three layers of protection:

1. **Deadlock-free per-event and per-encounter serialization**: `PostgresEncounterLockAdapter` acquires PostgreSQL transaction-scoped advisory locks in a strict two-namespace order: `pg_advisory_xact_lock(1, hashtext('encounter-history:event:<eventId>'))` followed by `pg_advisory_xact_lock(2, hashtext('encounter-history:encounter:<encounterId>'))`, serializing both concurrent duplicate/conflicting `eventId` deliveries across different encounters and concurrent multi-event deliveries for the same encounter without deadlocks.
2. **Event-ID equivalence & conflict detection + natural-key idempotency**:
   - Repeating the same `eventId` loads the stored `ProcessedEvent` row and verifies `encounterId`, `settlementId`, `eventType`, `eventVersion`, and the canonical SHA-256 `payloadHash` (`payload_hash`).
   - Only an equivalent repetition returns `DUPLICATE_EVENT` without writing again; reusing an `eventId` with a different `encounterId`, `settlementId`, metadata, or payload content throws `InvalidIntegrationEventException` and dead-letters to the DLQ without modifying existing history.
   - Delivering a distinct `eventId` for an already-recorded `encounterId` records `DUPLICATE_ENCOUNTER` (with its `payload_hash`) in `processed_events` and returns the existing immutable entry untouched (preventing a second event ID from bypassing `encounterId` uniqueness).
3. **Database uniqueness & atomic commit**: `encounter_history_entries` and `processed_events` commit in the same PostgreSQL transaction, backed by `uq_encounter_history_entries_encounter_id`, `uq_encounter_history_entries_settlement_id`, `processed_events (event_id)` primary key, and `chk_processed_events_payload_hash`.

`RabbitMqSettlementListener` consumes from durable queue `history.encounter-settlement.v1` with `autoAck = false` and calls `basicAck` **only after** `RecordEncounterHistoryUseCase` commits. Both bounded retry republishing and manual dead-lettering use a dedicated RabbitMQ channel with publisher confirms (`confirmSelect()`, `mandatory = true` with return listener, and `waitForConfirms(history.rabbitmq.confirm-timeout-ms)`) **before** acknowledging the original delivery; on broker NACK, confirm timeout, unroutable return, or channel I/O error, the original delivery is NOT acknowledged and is nacked with `requeue = true`. Poison messages (malformed JSON, wrong `eventType`, unsupported `eventVersion`, mismatched `aggregateId`, conflicting `eventId` reuse, or domain-invalid combinations) are explicitly published with diagnostic headers (`x-dead-letter-reason`, `x-original-queue`, `x-original-routing-key`) to shared topic dead-letter exchange `monster-tamer.events.dlq` with routing key `history.encounter-settlement.v1.dlq` and then acknowledged (keeping `history.encounter-settlement.v1` queue arguments empty to match `economy-progression`'s declaration). Transient failures are retried up to `history.rabbitmq.max-delivery-attempts` (default `5`) using header `x-history-retry-count` before dead-lettering to `history.encounter-settlement.v1.dlq`.

### 3. `EncounterSettlementCompletedV1` Event Contract

The consumer binds durable queue `history.encounter-settlement.v1` to durable topic exchange `monster-tamer.events` with routing key `encounter.settlement.completed.v1` (`eventVersion = 1`). All contract DTOs use `@JsonIgnoreProperties(ignoreUnknown = true)` so forward-compatible optional `v1` fields never break history ingestion.

Following the single repository convention in [conventions.md](conventions.md) and `economy-progression`'s `EncounterSettlementCompletedV1` outbox, envelope `aggregateId` must match `payload.settlementId` (while `payload.encounterId` is the cross-service natural uniqueness key). For seamless alignment with `economy-progression` and `collection-team`'s `EncounterConsequencesResponse`, the parser uses `payload.settledAt ?: envelope.occurredAt`, accepts `payload.reward` (or `payload.rewards`), accepts both `id` and `ownedMonsterId` on settled monster snapshots, and supports either explicit `lostMonsters` snapshots or `lostMonsterIds` (automatically resolving each lost monster's immutable snapshot from `payload.teamSnapshot` by `ownedMonsterId`).

Representative envelope shape (emitted by `economy-progression`):

```json
{
  "eventId": "uuid",
  "eventType": "encounter.settlement.completed.v1",
  "eventVersion": 1,
  "occurredAt": "2026-12-10T10:00:03Z",
  "aggregateId": "<settlementId>",
  "correlationId": "corr-uuid",
  "causationId": "optional-uuid",
  "payload": {
    "settlementId": "uuid",
    "encounterId": "uuid",
    "playerId": "uuid",
    "outcome": "VICTORY | DEFEAT | FLIGHT",
    "completedAt": "2026-12-10T10:00:00Z",
    "totalTurns": 4,
    "threshold": 1,
    "opponentSnapshot": { "...": "immutable opponent snapshot with abilities" },
    "teamSnapshot": [ { "...": "immutable 1..3 team member snapshots with initialHp/remainingHp/abilities" } ],
    "reward": {
      "totalCoins": 120,
      "baseCoins": 120,
      "duplicateBonusCoins": 0,
      "walletTransactionId": "uuid-or-null",
      "ruleVersion": 1
    },
    "consequences": {
      "acquisitionOutcome": "NONE | ACQUIRED | UPGRADED | DUPLICATE_BONUS_ELIGIBLE",
      "acquiredMonster": null,
      "upgradedMonster": null,
      "duplicateSpeciesId": null,
      "lostMonsterIds": [],
      "knockedDownMonsters": []
    }
  }
}
```

### 4. Security, Ownership, and RFC 9457 Errors (`US-05`, `US-29`, `US-32`)

- Every route under `/api/v1/history/**` uses `it.uni.monstertamer:service-auth` (`quarkus-oidc` validating RS256 Keycloak JWTs via realm JWKS, exact public issuer, and `quarkus.oidc.token.audience=monster-tamer-api`).
- `@RequireGameAccess(scope = AuthConstants.SCOPE_GAME_READ)` (`GameAccessAuthorizationFilter` in `service-auth`) enforces both the `monster-tamer-api` user audience (`403 FORBIDDEN` for non-user tokens) and the `game:read` scope (`403 INSUFFICIENT_SCOPE` with `WWW-Authenticate: Bearer error="insufficient_scope", scope="game:read"`).
- `playerId` is always derived exclusively from the verified JWT `sub` UUID claim via `AuthenticatedPlayerResolver` (`401 UNAUTHORIZED` if missing or non-UUID); any client-supplied `playerId` query parameter is ignored.
- `GET /api/v1/history/encounters/{encounterId}` returns `403 OWNERSHIP_VIOLATION` when the entry exists for another player (matching `US-05` Case 2 and `workflows.md`) and `404 HISTORY_ENTRY_NOT_FOUND` when no entry exists.
- `CorrelationIdFilter` runs at `@PreMatching` (`Priorities.AUTHENTICATION - 100`) so `X-Correlation-ID` is preserved in MDC, response headers, and RFC 9457 `ProblemDetails.correlationId` even on early `403` scope rejections, and sets `Cache-Control: no-store` on all `/api/v1/history/**` responses.

## Database Schema & Constraints

Flyway manages schema `encounter_history` via `src/main/resources/db/migration/V1__create_encounter_history_tables.sql`, `V2__add_processed_events_payload_hash.sql`, and `V3__widen_history_coin_columns_to_bigint.sql` (widening `coins_earned`, `base_coins`, and `duplicate_bonus_coins` to `BIGINT` / 64-bit `Long` aligned with Economy):

- **`encounter_history_entries`**:
  - `uq_encounter_history_entries_encounter_id (encounter_id)` and `uq_encounter_history_entries_settlement_id (settlement_id)` enforce one immutable record per settled encounter.
  - `chk_encounter_history_entries_outcome`, `chk_encounter_history_entries_coins_non_negative`, `chk_encounter_history_entries_coins_sum`, `chk_encounter_history_entries_non_victory_rewards`, `chk_encounter_history_entries_acquisition_outcome`, `chk_encounter_history_entries_opponent_level`, `chk_encounter_history_entries_total_turns`, and `chk_encounter_history_entries_threshold` back up domain invariants at the PostgreSQL layer.
  - `idx_encounter_history_entries_player_completed (player_id, completed_at DESC, id DESC)` and `idx_encounter_history_entries_player_outcome_completed (player_id, outcome, completed_at DESC, id DESC)` serve paginated reverse-chronological history queries.
  - `opponent_snapshot`, `team_snapshot`, and `consequences_snapshot` use PostgreSQL `JSONB`.
- **`processed_events`**:
  - Primary key `event_id`, `payload_hash VARCHAR(64) NOT NULL` (`chk_processed_events_payload_hash`), plus index `idx_processed_events_encounter_id (encounter_id)` track processed event IDs, canonical payload fingerprints, and `RECORDED` vs. `DUPLICATE_ENCOUNTER` outcomes atomically with history writes.

## REST Endpoints

| Method & Path | Auth Policy | Purpose | Key Error Codes (`application/problem+json`) |
|---|---|---|---|
| `GET /api/v1/history/encounters` | User JWT (`monster-tamer-api`, `game:read`) | Paginated reverse-chronological settled encounter list (`limit` 1..100 default 20, `offset` >= 0 default 0, optional `outcome` filter) | `400 VALIDATION_FAILED`, `401`, `403 INSUFFICIENT_SCOPE` / `FORBIDDEN` |
| `GET /api/v1/history/encounters/{encounterId}` | User JWT (`monster-tamer-api`, `game:read`) | Full immutable details (opponent, team, rewards, consequences) for one settled encounter owned by caller | `400 VALIDATION_FAILED`, `401`, `403 OWNERSHIP_VIOLATION` / `INSUFFICIENT_SCOPE` / `FORBIDDEN`, `404 HISTORY_ENTRY_NOT_FOUND` |

The generated OpenAPI 3.1 contract snapshot is stored in [encounter-history-openapi.yaml](../../openapi/encounter-history-openapi.yaml). Regenerate it with:

```bash
./mvnw -B -ntp -pl backend/services/encounter-history -am package -DskipTests \
  -Dquarkus.smallrye-openapi.store-schema-directory=target/openapi
cp backend/services/encounter-history/target/openapi/openapi.yaml docs/openapi/encounter-history-openapi.yaml
```

A Bruno collection for exercising the Traefik-routed endpoints is available under [docs/bruno/monster-tamer-history](../../bruno/monster-tamer-history/collection.bru).

## Observability

- **Health/Readiness**: `/q/health/ready` includes both PostgreSQL datasource readiness and `rabbitmq-settlement-consumer` readiness (`UP` when connected to RabbitMQ or when consumer is intentionally disabled in unit/REST profiles).
- **Metrics (`/q/metrics`)**: Micrometer Prometheus counters `history.entries.recorded`, `history.consumer.duplicates{reason=...}`, `history.consumer.poison.messages`, `history.consumer.failures`, `history.consumer.republish.failures{path=...}`, `history.consumer.ack.failures{path=...}`, and `history.consumer.dead_lettered.messages{reason=...}`.
- **Structured logs**: JSON console logs in production including `correlationId` and `encounterId` in MDC, excluding tokens and sensitive payloads.

## Running the Tests

Prerequisites: JDK 25+ and Docker (for disposable PostgreSQL 18 and RabbitMQ 4.2.9 Testcontainers).

Run all `encounter-history-service` tests (domain unit, application use-case, contract, ArchUnit architecture, PostgreSQL persistence/constraint/concurrency, REST/JWT/ownership integration, RabbitMQ consumer/DLQ/retry integration, packaged JAR `EncounterHistoryPackagedIT`, and Detekt static analysis):

```bash
./mvnw -B -ntp -pl backend/services/encounter-history -am verify
```

Run only fast pure-Kotlin unit, contract, and ArchUnit tests (no Docker/Quarkus startup):

```bash
./mvnw -B -ntp -pl backend/services/encounter-history test \
  -Dtest="EncounterHistoryEntryTest,HistoryUseCasesTest,EncounterSettlementCompletedV1ContractTest,RabbitMqSettlementListenerConfirmTest,EncounterHistoryArchitectureTest"
```

Run the complete multi-module backend build and verification suite:

```bash
./mvnw -B -ntp clean verify
```

Verify PostgreSQL upgrade provisioning across all seven service roles/schemas (`keycloak`, `player_profile`, `monster_catalog`, `collection_team`, `encounter`, `economy_progression`, `encounter_history`):

```bash
./infra/scripts/test-postgres-upgrade.sh
```

Run the full Docker Compose HTTPS stack and end-to-end smoke test (including Traefik `/api/v1/history` routing, auth, empty history, validation, 404, read-only scope, and immutability checks):

```bash
./infra/scripts/generate-local-secrets.sh
docker compose up --build --detach --wait
./infra/scripts/smoke-test.sh
```
