# Economy & Progression Service

## Overview

The **Economy & Progression** service (`backend/services/economy-progression`, Maven artifact `economy-progression-service`, Kotlin package `it.uni.monstertamer.economy`, PostgreSQL schema `economy_progression`) is the authoritative owner of:

1. **Zero-initialized player wallets and immutable signed coin ledger (`Wallets`, `WalletTransaction`)**: authoritative coin balances initialized on demand through internal service workflow `POST /internal/v1/economy/wallets/initialize` (`US-08`, `US-09`), with signed ledger transactions covering daily bonuses, heal/upgrade debits, compensating reversals, and encounter rewards.
2. **Streak-based daily coin bonus (`PlayerStreak`, `DailyBonusClaim`)**: explicit daily claim workflow (`US-06` — *Ricevere il bonus giornaliero di monete*) and read-only monthly calendar status query, configurable base/consecutive increments, same-day idempotency (`alreadyClaimed`), and cross-day `Idempotency-Key` protection.
3. **Configurable potion healing & incremental paid level-up orchestration (`PurchaseOperation`, `UpgradePurchaseOperation`, `MonsterUpgradePricing`)**: durable `Idempotency-Key`-protected wallet debits paired with internal `collection-team-service` calls over Keycloak `client_credentials` (`US-14` — *Curare un mostro della collezione tramite pozioni*, `US-15` — *Sviluppare i mostri*), backed by lease-based background recovery and compensating reversals only on definitive post-debit rejection.
4. **Durable encounter settlement (`EncounterSettlement`, `EconomyOutboxEvent`)**: RabbitMQ AMQPS consumption of `EncounterCompletedV1`, idempotent coordination of Collection consequences (`knockedOutOrder`, `flightPenaltyMonsterId`, victory acquisition/upgrade), configurable `US-24` (*Ricevere ricompense dalla vittoria di un incontro*) reward/duplicate calculation, read-only two-phase `US-23` (*Visualizzare i dettagli del risultato di un incontro*) settlement status endpoint (`GET /api/v1/economy/settlements/{encounterId}`), and transactional outbox publication of `EncounterSettlementCompletedV1` (`encounter.settlement.completed.v1`).

Economy & Progression never modifies `collection_team` or `encounter_history` tables directly, and never guesses unknown remote outcomes after timeouts.

## Package Structure (Clean Architecture)

```text
it.uni.monstertamer.economy/
├── domain/
│   ├── model/
│   │   ├── DailyBonusClaim.kt
│   │   ├── EncounterRewardRule.kt
│   │   ├── LevelUpgradePricing.kt
│   │   ├── PlayerStreak.kt
│   │   └── PotionTier.kt
│   └── policy/
│       ├── DailyBonusPolicy.kt
│       └── EncounterRewardPolicy.kt
├── application/
│   ├── exception/
│   │   ├── EconomyExceptions.kt
│   │   ├── HealPurchaseExceptions.kt
│   │   ├── InvalidPlayerSubjectException.kt
│   │   ├── SettlementExceptions.kt
│   │   └── UpgradePurchaseExceptions.kt
│   ├── port/outbound/
│   │   ├── EconomyRepository.kt
│   │   ├── GameTimeProvider.kt
│   │   ├── HealPurchasePorts.kt
│   │   ├── PurchaseRecoveryPorts.kt
│   │   ├── SettlementPorts.kt
│   │   ├── UpgradePurchasePorts.kt
│   │   └── WalletInitializationRepository.kt
│   ├── result/
│   │   ├── EconomyResults.kt
│   │   ├── HealPurchaseResults.kt
│   │   ├── SettlementResults.kt
│   │   └── UpgradePurchaseResults.kt
│   └── usecase/
│       ├── ClaimDailyBonusUseCase.kt
│       ├── EncounterSettlementUseCases.kt
│       ├── GetDailyBonusStatusUseCase.kt
│       ├── GetEncounterSettlementStatusUseCase.kt
│       ├── GetLevelUpgradeQuoteUseCase.kt
│       ├── GetPotionOptionsUseCase.kt
│       ├── GetWalletUseCase.kt
│       ├── HealOwnedMonsterUseCase.kt
│       ├── HealPurchaseTransactions.kt
│       ├── InitializeWalletUseCase.kt
│       ├── PurchaseLevelUpgradeUseCase.kt
│       ├── PurchaseRequestSupport.kt
│       ├── RecoverPurchasesUseCase.kt
│       ├── RelaySettlementOutboxUseCase.kt
│       └── UpgradePurchaseTransactions.kt
├── adapter/
│   ├── inbound/
│   │   ├── messaging/
│   │   │   └── SettlementSchedulers.kt
│   │   ├── rest/
│   │   │   ├── EconomyOpenApiApplication.kt
│   │   │   ├── EconomyResource.kt
│   │   │   ├── InternalEconomyResource.kt
│   │   │   ├── dto/EconomyDtos.kt
│   │   │   ├── error/
│   │   │   │   ├── CorrelationIdFilter.kt
│   │   │   │   ├── EconomyExceptionMappers.kt
│   │   │   │   ├── ProblemResponses.kt
│   │   │   │   └── UnexpectedExceptionMapper.kt
│   │   │   └── mapper/EconomyRestMapper.kt
│   │   └── scheduling/
│   │       └── PurchaseRecoveryScheduler.kt
│   └── outbound/
│       ├── client/
│       │   ├── CollectionSettlementClient.kt
│       │   ├── CollectionTeamClient.kt
│       │   ├── RestCollectionPurchaseGateway.kt
│       │   └── RestCollectionSettlementGateway.kt
│       ├── messaging/
│       │   ├── EncounterSettlementContracts.kt
│       │   └── RabbitMqSettlementAdapter.kt
│       └── persistence/
│           ├── entity/
│           │   ├── DailyBonusJpaEntities.kt
│           │   ├── PurchaseOperationJpaEntities.kt
│           │   ├── SettlementJpaEntities.kt
│           │   └── WalletJpaEntity.kt
│           ├── mapper/EconomyPersistenceMapper.kt
│           └── repository/
│               ├── JpaEconomyRepository.kt
│               ├── JpaEncounterSettlementRepository.kt
│               ├── JpaHealPurchaseRepository.kt
│               ├── JpaPurchaseRecoveryRepository.kt
│               ├── JpaUpgradePurchaseRepository.kt
│               ├── JpaWalletInitializationRepository.kt
│               └── WalletPersistenceSupport.kt
└── config/
    ├── DailyBonusConfiguration.kt
    ├── EconomyMetricsConfiguration.kt
    ├── EconomyTimeConfiguration.kt
    ├── EncounterRewardConfiguration.kt
    ├── LevelUpgradePricingConfiguration.kt
    └── PotionConfiguration.kt
```

Dependencies strictly point inward and are verified at build time by `EconomyArchitectureTest` (ArchUnit):

- `domain` imports only Kotlin/Java standard-library types (zero Quarkus, Jakarta, Hibernate, Jackson, or RabbitMQ imports).
- `application` depends only on `domain`, outbound ports, CDI `@ApplicationScoped`, and JTA `@Transactional`.
- Adapters (`rest`, `messaging`, `scheduling`, `client`, `persistence`) remain decoupled from one another.

## Design Choices & Game Rules

### 1. Wallet Initialization & Immutable Ledger (`US-08`, `US-09`)

- Every player wallet starts at `0` coins (`chk_wallets_balance_non_negative` enforces `balance_coins >= 0`).
- `POST /internal/v1/economy/wallets/initialize` (`@RequireServiceClient` enforcing `audience = "economy-progression-internal"`, `scope = "economy:write"`, allowed caller `player-profile`) creates the wallet idempotently if absent or preserves an existing balance, recording `wallet_initialization_operations` under unique `idempotency_key` (`409 IDEMPOTENCY_KEY_REUSED` if reused with a different `playerId`).
- Wallet queries (`GET /api/v1/economy/wallet`) are strictly read-only and never mutate database rows.

### 2. Explicit Daily Bonus & Streak Rules (`US-06`)

- **No auto-claim on login**: neither authentication nor `GET /api/v1/economy/daily-bonus` (calendar query returning `claimedToday`, `claimedDatesThisMonth`, `todayRewardCoins`, and `nextDayRewardCoins`) claims coins or creates a wallet.
- **Configurable rewards (`DailyBonusPolicy`)**:
  - `economy.daily-bonus.base-reward-coins` (env `ECONOMY_DAILY_BONUS_BASE_REWARD_COINS`, default `100`, validated `> 0` at startup).
  - `economy.daily-bonus.consecutive-day-increment-coins` (env `ECONOMY_DAILY_BONUS_CONSECUTIVE_DAY_INCREMENT_COINS`, default `25`, validated `>= 0` at startup).
  - Reward for streak day $s \ge 1$ is $\text{base} + (s - 1) \cdot \text{increment}$. Claiming on the preceding `gameDate` increments the streak; any gap resets the streak to `1`.
- **Same-day & cross-day idempotency (`ClaimDailyBonusUseCase`)**:
  - Each `POST /api/v1/economy/daily-bonus/claim` binds `Idempotency-Key` to `requestFingerprint = "daily-bonus-claim-v1:$gameDate"`. Reusing the same `Idempotency-Key` on a different `gameDate` is rejected with `409 IDEMPOTENCY_KEY_REUSED`.
  - A fresh claim and an idempotent retry with the same `Idempotency-Key` return `alreadyClaimed = false`. Sending a **new** `Idempotency-Key` later on the same `gameDate` returns `200 OK` with `alreadyClaimed = true` and the existing claim details without crediting coins or altering the streak (`(player_id, game_date)` unique constraint guarantees single-day finality).
- **Authoritative game timezone**: `economy.game-timezone` (`ECONOMY_GAME_TIMEZONE`, default `UTC`). Player Profile already persists each player's validated IANA `timezone` preference; Economy keeps the explicit global game timezone configuration until per-player timezone propagation is introduced.

### 3. Durable Potion Healing & Paid Level-Up Orchestration (`US-14`, `US-15`)

- **Configurable potion catalog (`PotionConfiguration`)**:
  - `BASE` (`100` coins, `+25` HP), `PRO` (`200` coins, `+50` HP), `ULTRA` (`375` coins, `+100` HP), configurable per tier alongside `economy.healing.rules-version`. Both injured `AVAILABLE` monsters and `KNOCKED_DOWN` (`0 HP`) monsters are eligible for potion healing (`US-14`), whereas monsters already at max HP are rejected with `422 MONSTER_ALREADY_FULL_HP`.
- **Configurable level-up pricing (`LevelUpgradePricingConfiguration`)**:
  - `GET /api/v1/economy/upgrades/quote?ownedMonsterId=...` prevalidates ownership/eligibility with `collection-team` (`POST /internal/v1/collection/purchases/prevalidate`) and computes `priceCoins = basePriceCoins + (successfulUpgradeCount * priceIncrementCoins)` (defaults `500` + `150` per previously purchased upgrade on that monster; level gains from combat victories never alter paid upgrade pricing).
  - Knocked-down monsters are rejected with `422 MONSTER_KNOCKED_DOWN` (`US-15` requires healing via `US-14` first); level 100 monsters are rejected with `422 MAX_LEVEL_REACHED`.
- **Durable purchase state & lease recovery**:
  - Economy prevalidates with `collection-team` (`collection:read`) outside local locks, commits a `DEBITED` purchase row + `wallet_transactions` debit in one transaction, calls Collection's idempotent internal command (`POST /internal/v1/collection/purchases/heal` or `/upgrade`, `collection:write`), and marks `COMPLETED` (advancing `monster_upgrade_pricing.successful_upgrade_count` atomically for upgrades).
  - Cross-player attempts fail uniformly with `403 OWNERSHIP_VIOLATION` (or `404 MONSTER_NOT_FOUND` for unknown IDs).
  - Timeouts or `5xx` responses keep the operation retryable (`503 PURCHASE_OUTCOME_PENDING` / `UPGRADE_PURCHASE_OUTCOME_PENDING`) and hand forward recovery to `PurchaseRecoveryScheduler`—**never** reversing coins on an unknown remote outcome. Only a definitive `4xx` rejection from Collection triggers an atomic compensating `REVERSAL` ledger credit (`FAILED_REVERSED`).

### 4. Durable Encounter Settlement & Outbox (`US-23`, `US-24`)

- **RabbitMQ AMQPS consumer (`RabbitMqSettlementAdapter`)**: consumes `encounter.completed.v1` from durable queue `economy.encounter-settlement.v1` (exchange `monster-tamer.events`, routing key `encounter.completed.v1`, manual ACK only after durable local intake commit, `.dlq` dead-lettering after bounded retries for poison events). `EncounterCompletedPayloadV1` treats `knockedOutOrder` as backward-compatible nullable/optional (`emptyList()` when omitted by legacy v1 events).
- **State machine**:
  ```text
  PENDING -> COLLECTION_APPLIED -> COMPLETED
  PENDING / COLLECTION_APPLIED -> FAILED
  ```
- **Reward calculation (`EncounterRewardPolicy`)**:
  - Victory base reward: `ceil(opponentMaxHp * coinsPerOpponentMaxHp * (100 + thresholdIncrementPercent * threshold) / 100)` (defaults `1` and `25`), snapshotted with `rulesVersion` in `encounter_settlements` at intake.
  - Duplicate bonus: if Collection returns `acquisitionOutcome = DUPLICATE_BONUS_ELIGIBLE`, adds `ceil(baseReward * duplicateBonusPercent / 100)` (default `50%`). Defeat and flight grant `0` coins.
- **Propagation & two-phase `US-23` query**:
  - Economy passes `knockedOutOrder` and `flightPenaltyMonsterId` to `collection-team` (`POST /internal/v1/collection/encounters/consequences`), stores Collection's actual outcome (`upgradedMonster.previousLevel`, `acquiredMonster`, `lostMonsterIds`/`lostMonsters`, `knockedDownMonsters`), credits coins atomically (`walletTransactionId` persisted on `encounter_settlements`, `null` when `totalCoins == 0`), and inserts `EncounterSettlementCompletedV1` (`encounter.settlement.completed.v1`) into `economy_outbox_events` for relay to `encounter-history`.
  - `GET /api/v1/economy/settlements/{encounterId}` exposes the read-only settlement status, `rewards` (including `walletTransactionId`), and `consequences` (including `upgradedMonster.previousLevel`) with strict owner checks (`403 OWNERSHIP_VIOLATION` / `404 SETTLEMENT_NOT_FOUND`).

### 5. Security, Strict JSON & Cache Control

- Protected `/api/v1/economy/**` endpoints use `service-auth` (`quarkus-oidc` + `@RequireGameAccess`) enforcing RS256 JWKS verification, `monster-tamer-api` audience, `game:read`/`game:write` scopes, and JWT `sub` player identity.
- `quarkus.jackson.fail-on-unknown-properties=true` rejects unexpected request fields with `400 MALFORMED_REQUEST`.
- `CorrelationIdFilter` (`@PreMatching`) propagates `X-Correlation-ID` to MDC, response headers, RFC 9457 `ProblemDetails.correlationId`, and outbound Collection calls, and sets `Cache-Control: no-store`.

## Database Schema & Constraints

Flyway manages schema `economy_progression` under `src/main/resources/db/migration/`:

- **`V1__create_wallet_and_daily_bonus.sql`**: `wallets`, `wallet_transactions`, `player_streaks`, `daily_bonus_claims` (`uq_daily_bonus_claims_player_date`), `economy_idempotency_records`.
- **`V2__create_heal_purchase_operations.sql`**: `purchase_operations` with `(player_id, operation_type, idempotency_key)` uniqueness and price/heal checks.
- **`V3__create_level_upgrade_purchases.sql`**: `monster_upgrade_pricing` and `upgrade_purchase_operations` with partial unique index `uq_upgrade_purchase_operations_monster_active`.
- **`V4__harden_economy_constraints_and_indexes.sql`**: ledger and purchase constraint hardening.
- **`V5__add_purchase_recovery_state.sql`**: adds `recovery_attempts`, `next_attempt_at`, `lease_until`, and `last_error` columns + recovery indexes on heal and upgrade operations.
- **`V6__create_encounter_settlements_and_outbox.sql`**: `encounter_settlements` (`uq_encounter_settlements_encounter`), `settlement_processed_events`, `economy_outbox_events` (`uq_economy_outbox_events_aggregate_type`), and settlement ledger sign constraint updates.
- **`V7__create_wallet_initialization_operations.sql`**: `wallet_initialization_operations` (`uq_wallet_init_ops_key`).
- **`V8__add_daily_bonus_already_claimed.sql`**: adds `already_claimed BOOLEAN NOT NULL DEFAULT FALSE` to `economy_idempotency_records` for exact idempotent replay reconstruction.

## REST & Internal Workflow Endpoints

| Method & Path | Auth Policy | Purpose | Key Error Codes (`application/problem+json`) |
|---|---|---|---|
| `GET /api/v1/economy/wallet` | User JWT (`monster-tamer-api`, `game:read`) | Read wallet coin balance | `401`, `403 INSUFFICIENT_SCOPE` / `FORBIDDEN` |
| `GET /api/v1/economy/daily-bonus` | User JWT (`monster-tamer-api`, `game:read`) | Read today's claim status & monthly calendar | `401`, `403 INSUFFICIENT_SCOPE` / `FORBIDDEN` |
| `POST /api/v1/economy/daily-bonus/claim` | User JWT (`monster-tamer-api`, `game:write`) | Claim daily bonus (`Idempotency-Key` required) | `400 INVALID_IDEMPOTENCY_KEY`, `401`, `403`, `409 IDEMPOTENCY_KEY_REUSED` |
| `GET /api/v1/economy/potions` | User JWT (`monster-tamer-api`, `game:read`) | List configured potion tiers, prices & healing HP | `401`, `403 INSUFFICIENT_SCOPE` / `FORBIDDEN` |
| `POST /api/v1/economy/purchases/heal` | User JWT (`monster-tamer-api`, `game:write`) | Purchase potion & heal/revive monster (`Idempotency-Key` required) | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404 MONSTER_NOT_FOUND`, `409 IDEMPOTENCY_KEY_REUSED` / `PURCHASE_IN_PROGRESS`, `422 INSUFFICIENT_FUNDS` / `MONSTER_ALREADY_FULL_HP`, `503 PURCHASE_OUTCOME_PENDING` |
| `GET /api/v1/economy/upgrades/quote` | User JWT (`monster-tamer-api`, `game:read`) | Quote next incremental paid upgrade price | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404 MONSTER_NOT_FOUND`, `422 MONSTER_KNOCKED_DOWN` / `MAX_LEVEL_REACHED`, `503 UPGRADE_QUOTE_UNAVAILABLE` |
| `POST /api/v1/economy/purchases/upgrade` | User JWT (`monster-tamer-api`, `game:write`) | Purchase +1 level upgrade (`Idempotency-Key` required) | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404 MONSTER_NOT_FOUND`, `409 MONSTER_LEVEL_CONFLICT` / `UPGRADE_QUOTE_STALE` / `UPGRADE_IN_PROGRESS`, `422 INSUFFICIENT_FUNDS` / `MONSTER_KNOCKED_DOWN` / `MAX_LEVEL_REACHED`, `503 UPGRADE_PURCHASE_OUTCOME_PENDING` |
| `GET /api/v1/economy/settlements/{encounterId}` | User JWT (`monster-tamer-api`, `game:read`) | Read asynchronous settlement status, rewards & consequences (`US-23`) | `400 VALIDATION_FAILED`, `401`, `403 OWNERSHIP_VIOLATION`, `404 SETTLEMENT_NOT_FOUND` |
| `POST /internal/v1/economy/wallets/initialize` | Service JWT (`economy-progression-internal`, `player-profile`, `economy:write`) | Idempotent zero-balance wallet initialization (`Idempotency-Key` required) | `400 INVALID_IDEMPOTENCY_KEY` / `INVALID_WALLET_INITIALIZATION`, `401`, `403 FORBIDDEN`, `409 IDEMPOTENCY_KEY_REUSED` |

The generated OpenAPI 3.1 contract snapshot is stored in [economy-progression-openapi.yaml](../../openapi/economy-progression-openapi.yaml). Regenerate it directly from Quarkus SmallRye OpenAPI with:

```bash
./mvnw -B -ntp -pl backend/services/economy-progression package -DskipTests \
  -Dquarkus.smallrye-openapi.store-schema-directory=target/openapi
cp backend/services/economy-progression/target/openapi/openapi.yaml docs/openapi/economy-progression-openapi.yaml
```

A Bruno collection exercising the Traefik-routed wallet, daily-bonus, potion, and upgrade endpoints is available under [docs/bruno/monster-tamer-economy](../../bruno/monster-tamer-economy/collection.bru).

## Running the Tests

Prerequisites: JDK 25+ and Docker (for disposable PostgreSQL and RabbitMQ containers via Quarkus DevServices / Testcontainers).

Run unit, contract, ArchUnit, PostgreSQL persistence/recovery, RabbitMQ messaging/outbox, REST/ownership API tests, and Detekt static analysis:

```bash
./mvnw -B -ntp -pl backend/services/economy-progression verify
```

Run only fast non-Docker unit, contract, gateway, and ArchUnit tests:

```bash
./mvnw -B -ntp -pl backend/services/economy-progression test \
  -Dtest='!*ApiTest,!*PersistenceTest,!*MessagingTest,!EconomyPurchaseRecoveryTest,!*IT' \
  -Dsurefire.failIfNoSpecifiedTests=false
```
