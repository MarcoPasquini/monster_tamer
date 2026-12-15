# Encounter Service

## Overview

The **Encounter** service (`backend/services/encounter`, Maven artifact `encounter-service`, Kotlin package `it.uni.monstertamer.encounter`, PostgreSQL schema `encounter`) is the authoritative owner of:

1. **Single-opponent encounter previews (`EncounterOptionSet`)**: anti-reroll generation of one wild opponent for a valid player team, scaling level from the active team's rounded (`HALF_UP`) 1-harmonic mean plus a configured difficulty `threshold` (`[0..+2]`, clamped to `1..100`).
2. **Turn-based 1v1 battles (`Encounter`, `BattleMonster`, `EncounterActionRecord`)**: immutable participant snapshots, deterministic integer damage with accuracy and Same-Type Attack Bonus (`STAB`), speed-based turn ordering, chronological `knockedOutMonsterIds` tracking across multi-KO turns (`US-25`), voluntary vs. post-KO forced switches, and probabilistic flight (`58%` living-monster penalty roll immediately setting any penalized monster to `0 HP` / `alive = false`, `US-26`).
3. **Crash/reconnection safety & settlement initiation**: atomic action persistence with optimistic `expectedVersion` + `(encounterId, commandId)` idempotency, active-encounter lookup (`GET /api/v1/encounters/active`), and transactional outbox publication of `EncounterCompletedV1` (`encounter.completed.v1`) to RabbitMQ over AMQPS/TLS (`5671`).

`encounter-service` owns battle rules and state only; it never directly mutates wallet balances, roster tables, or encounter history entries.

## Package Structure (Clean Architecture)

```text
it.uni.monstertamer.encounter/
├── domain/
│   ├── event/EncounterCompleted.kt
│   ├── exception/DomainExceptions.kt
│   ├── model/
│   │   ├── CatalogModels.kt
│   │   ├── Encounter.kt
│   │   ├── EncounterActionModels.kt
│   │   ├── EncounterEnums.kt
│   │   ├── EncounterOptionSet.kt
│   │   └── ParticipantModels.kt
│   └── policy/
│       ├── DamageCalculator.kt
│       ├── FlightPenaltyPolicy.kt
│       ├── OpponentAiPolicy.kt
│       ├── OpponentLevelPolicy.kt
│       ├── OpponentSelectionPolicy.kt
│       └── TurnOrderPolicy.kt
├── application/
│   ├── command/EncounterCommands.kt
│   ├── exception/ApplicationExceptions.kt
│   ├── port/outbound/OutboundPorts.kt
│   ├── query/EncounterQueries.kt
│   ├── result/EncounterResults.kt
│   └── usecase/
│       ├── ApplicationSupport.kt
│       ├── ExecuteEncounterActionUseCase.kt
│       ├── GenerateEncounterOptionsUseCase.kt
│       ├── GetEncounterQueryUseCases.kt
│       ├── RelayOutboxEventsUseCase.kt
│       └── StartEncounterUseCase.kt
├── adapter/
│   ├── inbound/
│   │   ├── messaging/OutboxRelayScheduler.kt
│   │   └── rest/
│   │       ├── EncounterResource.kt
│   │       ├── dto/EncounterDtos.kt
│   │       ├── error/
│   │       │   ├── ApplicationExceptionMappers.kt
│   │       │   ├── CorrelationIdFilter.kt
│   │       │   └── ProblemResponses.kt
│   │       └── mapper/EncounterRestMapper.kt
│   └── outbound/
│       ├── client/
│       │   ├── CatalogClientDtos.kt
│       │   ├── CatalogRestClient.kt
│       │   ├── RestCatalogGateway.kt
│       │   ├── RestTeamGateway.kt
│       │   ├── TeamClientDtos.kt
│       │   └── TeamRestClient.kt
│       ├── messaging/
│       │   ├── EncounterCompletedV1Contract.kt
│       │   └── RabbitMqEventPublisher.kt
│       ├── persistence/
│       │   ├── entity/
│       │   │   ├── EncounterActionJpaEntity.kt
│       │   │   ├── EncounterJpaEntity.kt
│       │   │   ├── EncounterOptionSetJpaEntity.kt
│       │   │   └── OutboxEventJpaEntity.kt
│       │   ├── mapper/
│       │   │   ├── EncounterPersistenceMapper.kt
│       │   │   └── PersistenceJsonDtos.kt
│       │   └── repository/
│       │       ├── JpaEncounterActionRepository.kt
│       │       ├── JpaEncounterOptionRepository.kt
│       │       ├── JpaEncounterRepository.kt
│       │       └── JpaOutboxRepository.kt
│       ├── random/SecureRandomAdapter.kt
│       └── time/SystemClockAdapter.kt
└── config/EncounterConfiguration.kt
```

Dependencies strictly point inward:
- `domain` imports only Kotlin/Java standard library types and `it.uni.monstertamer.stats` (zero Quarkus, Jakarta, Hibernate, Jackson, or RabbitMQ imports).
- `application` depends only on `domain`, outbound port interfaces, CDI `@ApplicationScoped`, and JTA `@Transactional`.
- `adapter` implements REST, Panache/PostgreSQL persistence, Quarkus REST gateways (`CatalogRestClient` propagating the user's verified `@AccessToken` with `game:read` to Monster Catalog, and `TeamRestClient` authenticating via `@OidcClientFilter` `client_id=encounter` + `scope=collection:read` to `POST /internal/v1/collection/teams/validate` on Collection & Team with `playerId` derived from the verified user JWT), and RabbitMQ AMQPS outbox relay. Note `POST /api/v1/encounters/options` and `POST /api/v1/encounters` require both `game:read` and `game:write` because Monster Catalog calls still propagate the player's JWT.

## Domain Rules & Policies

### 1. Anti-Reroll Opponent Preview & Level Scaling (`US-20`, `US-21`)

- **Harmonic-mean level (`OpponentLevelPolicy`)**: Given active team levels $L_1, \dots, L_k$ ($k \in \{1, 2, 3\}$):
  $$H = \text{round\_half\_up}\left(\frac{k}{\sum_{i=1}^{k} \frac{1}{L_i}}\right), \qquad L_{\text{opponent}} = \text{clamp}(H + \text{threshold},\; 1,\; 100)$$
  computed entirely in exact 64-bit integer arithmetic (`lcm`-scaled rational math, avoiding IEEE-754 floating-point drift), with `threshold` drawn uniformly in `[minThreshold..maxThreshold]` (default `0..2`).
- **Stat scaling**: Opponent `maxHp`, `attack`, and `speed` are computed via `MonsterStatScalingPolicy.scale(baseStats, opponentLevel)` from `it.uni.monstertamer:monster-stats`.
- **Anti-cheat lock (`teamLevelsFingerprint`)**: While an unconsumed `PENDING` option set exists for `playerId`, its drawn `lockedSpeciesId` and `lockedThreshold` stay locked (with no expiry TTL to block slow-reroll exploits) until an encounter starts. Changing team monster levels during preparation updates only the computed `opponentLevel` and scaled stats for that locked species/threshold, preventing free matchup/rarity fishing that would otherwise bypass `FLIGHT` (`US-26`). During `StartEncounterUseCase`, an order-independent `teamLevelsFingerprint` distinguishes structural level changes (`409 TEAM_CHANGED_SINCE_PREVIEW`) from potion heals or lead-slot reordering, which are adopted cleanly into the battle snapshot. Also validates defensively that `lockedSpeciesId` remains present in Monster Catalog (`409 PREVIEW_SPECIES_UNAVAILABLE`).

### 2. Combat Formula & Turn State Machine (`US-22`, `US-26`, `US-27`)

- **Accuracy & Damage (`DamageCalculator`)**:
  - Accuracy roll: `randomSource.nextInt(1, 101) <= ability.accuracy` (`miss` deals `0` damage).
  - Integer damage on hit:
    $$\text{damage} = \max\left(1, \left\lfloor \frac{\text{attack} \cdot \text{power} \cdot \text{effectivenessBp} \cdot \text{stabBp}}{50 \cdot 100 \cdot 100} \right\rfloor\right)$$
    where `effectivenessBp` $\in \{50, 100, 200\}$ (`0.5x`, `1.0x`, `2.0x` from Monster Catalog's 7×7 matrix) and `stabBp = 125` (`1.25x` Same-Type Attack Bonus) when `ability.type == attacker.elementType`, else `100`.
- **Turn order (`TurnOrderPolicy`) & Opponent AI (`OpponentAiPolicy`)**:
  - Wild opponent chooses uniformly at random among its snapshot abilities.
  - Higher `speed` moves first; equal `speed` resolves deterministically in favor of the player. If the first strike reduces the defender to `0 HP`, the second combatant does not execute an attack.
- **Battle phases (`EncounterPhase`)**:

```mermaid
stateDiagram-v2
    [*] --> AWAITING_ACTION : StartEncounter
    AWAITING_ACTION --> AWAITING_ACTION : ATTACK / voluntary SWITCH (both alive)
    AWAITING_ACTION --> AWAITING_FORCED_SWITCH : Active monster KO (living bench)
    AWAITING_FORCED_SWITCH --> AWAITING_ACTION : Forced SWITCH (no free opponent hit)
    AWAITING_ACTION --> COMPLETED : Opponent KO (VICTORY)
    AWAITING_ACTION --> COMPLETED : Last team monster KO (DEFEAT)
    AWAITING_ACTION --> COMPLETED : FLIGHT (58% penalty among living monsters)
    COMPLETED --> [*]
```

  - `AWAITING_ACTION`: accepts `ATTACK(abilityId)`, voluntary `SWITCH(targetOwnedMonsterId)` (executes with priority before the opponent's attack for that turn), and `FLIGHT` (`58%` penalty roll via `FlightPenaltyPolicy`, selecting `flightPenaltyMonsterId` uniformly among **living** team monsters and immediately setting that monster's `currentHp = 0` / `alive = false` in `Encounter` state, responses, and `teamSnapshot` while leaving `knockedOutOrder` for combat KOs only; `collection-team` subsequently deletes the monster only when collection size exceeds 3, applying `KNOCKDOWN` at `0 HP` when `<= 3` per `US-25` and `US-26`).
  - `AWAITING_FORCED_SWITCH`: entered when the player's active monster reaches `0 HP` and at least one bench monster remains alive (`currentHp > 0`). Accepts **only** `SWITCH(targetOwnedMonsterId)` into a living bench monster with **no** free opponent strike, advancing to the next turn in `AWAITING_ACTION`.
  - `COMPLETED`: terminal phase when `status` reaches `VICTORY`, `DEFEAT`, or `FLIGHT`. Chronological player KO IDs (`knockedOutMonsterIds`, deduplicated in exact knockout order and persisted in `state_payload` / `state_after_payload` JSONB) are emitted as `knockedOutOrder` in `EncounterCompletedV1` so Collection evaluates multi-KO consequences in battle order (`US-25` *Gestire la perdita o il knockdown dei mostri sconfitti*).

## Database Schema & Constraints

Flyway owns schema creation under `src/main/resources/db/migration/V1__create_encounter_tables.sql`:

- **`encounter_option_sets`**:
  - Partial unique index `uq_encounter_option_sets_pending_player (player_id) WHERE status = 'PENDING'` guarantees at most one unconsumed preview per player.
  - Partial unique index `uq_encounter_option_sets_player_idem (player_id, idempotency_key) WHERE idempotency_key IS NOT NULL` enforces idempotent replay and conflict detection (`409 IDEMPOTENCY_KEY_REUSED`).
- **`encounters`**:
  - Partial unique index `uq_encounters_active_player (player_id) WHERE status = 'ACTIVE'` guarantees at most one active battle per player.
  - Unique constraint `uq_encounters_option_set (option_set_id)` guarantees one preview option set can start at most one encounter.
  - Unique constraint `uq_encounters_player_start_key (player_id, start_idempotency_key)` guarantees idempotent `StartEncounterUseCase` retries.
- **`encounter_actions`**:
  - `uq_encounter_actions_seq (encounter_id, sequence_number)` and `uq_encounter_actions_cmd (encounter_id, command_id)` guarantee strict action ordering and safe reconnect replay (`US-31` — storing both `TurnSummary` and `state_after_payload` snapshot so retries with the same `commandId` replay cleanly even after subsequent turns or completion; reusing a `commandId` with a different payload returns `409 COMMAND_ID_REUSED`).
- **`outbox_events`**:
  - `uq_outbox_events_aggregate_type (aggregate_id, event_type)` guarantees at most one `encounter.completed.v1` event per `encounterId`.

## REST & Outbox Integration Contracts

| Method & Path | Scope | Purpose | Key Error Codes (`application/problem+json`) |
|---|---|---|---|
| `POST /api/v1/encounters/options` | `game:read` + `game:write` | Generate or refresh the locked single-opponent preview for the player's active team | `401`, `403`, `409 ACTIVE_ENCOUNTER_EXISTS` / `PREVIEW_SPECIES_UNAVAILABLE` / `IDEMPOTENCY_KEY_REUSED`, `422 TEAM_*`, `503` |
| `POST /api/v1/encounters` | `game:read` + `game:write` | Revalidate team, snapshot participants, and start the 1v1 encounter (`Idempotency-Key` required) | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404 OPTION_SET_NOT_FOUND`, `409 ACTIVE_ENCOUNTER_EXISTS` / `TEAM_CHANGED_SINCE_PREVIEW` / `PREVIEW_SPECIES_UNAVAILABLE` / `OPTION_SET_ALREADY_USED` / `IDEMPOTENCY_KEY_REUSED`, `422 TEAM_*` |
| `GET /api/v1/encounters/active` | `game:read` | Retrieve the player's resumable active encounter, if any | `401`, `403 INSUFFICIENT_SCOPE` |
| `GET /api/v1/encounters/{encounterId}` | `game:read` | Retrieve authoritative active or completed encounter state and immediate result | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404 ENCOUNTER_NOT_FOUND` |
| `POST /api/v1/encounters/{encounterId}/actions` | `game:write` | Execute `ATTACK`, `SWITCH`, or `FLIGHT` (`commandId` + `expectedVersion`) | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404 ENCOUNTER_NOT_FOUND`, `409 ENCOUNTER_VERSION_CONFLICT` / `ENCOUNTER_NOT_ACTIVE` / `COMMAND_ID_REUSED` / `IDEMPOTENCY_KEY_REUSED`, `422 INVALID_ENCOUNTER_ACTION` |
| `GET /api/v1/encounters/{encounterId}/actions` | `game:read` | List persisted turn actions in sequence order | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404 ENCOUNTER_NOT_FOUND` |

The generated OpenAPI 3.1 contract snapshot is stored in [encounter-openapi.yaml](../../openapi/encounter-openapi.yaml), and a Bruno end-to-end collection lives under [docs/bruno/monster-tamer-encounter](../../bruno/monster-tamer-encounter/collection.bru).

When an encounter ends, `ExecuteEncounterActionUseCase` writes `EncounterCompletedV1` (`encounter.completed.v1`) to `encounter.outbox_events` in the same local transaction. `OutboxRelayScheduler` claims pending rows with `SELECT ... FOR UPDATE SKIP LOCKED` and publishes them over AMQPS (`5671`, TLS 1.2/1.3 verified) to durable topic exchange `monster-tamer.events` (provisioned declaratively alongside `economy.encounter-settlement.v1` via `infra/rabbitmq/rabbitmq-entrypoint.sh`) with `mandatory = true`, return handling, and publisher confirms (so unroutable messages stay `PENDING` instead of being marked `PUBLISHED`), backing off exponentially on transient broker errors and transitioning records to `FAILED` (tracked via structured `ERROR` logs and the `encounter.outbox.failed.events` Prometheus gauge) once `encounter.outbox.max-attempts` is reached.

## Running the Tests

Run unit, ArchUnit architecture, PostgreSQL persistence, RabbitMQ outbox messaging, REST/JWT integration, packaged JAR integration (`EncounterPackagedIT`), and Detekt checks for `encounter-service`:

```bash
./mvnw -B -ntp -pl backend/services/encounter -am verify
```

Run the entire multi-module backend verification suite:

```bash
./mvnw -B -ntp clean verify
```
