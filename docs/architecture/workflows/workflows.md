# Monster Tamers — Business Workflows and Consistency

## Purpose

This document specifies the backend's critical commands, local transactions and cross-service workflows. Service ownership comes from `../overview/services.md`; internal code boundaries come from `../backend/clean-architecture.md`; persistence details come from `../backend/persistence.md`.

The goal is not distributed ACID transactions. The goal is deterministic, retryable behavior with one authoritative owner for every state change.

## Consistency vocabulary

### Local transaction

A PostgreSQL transaction within one service-owned schema. Balance and ledger changes, encounter state and action changes, and team changes are examples of local atomic operations.

### Durable workflow

A workflow whose operation ID, state, current step and result are persisted. It can continue after an application restart. Player Profile owns initialization; Economy & Progression owns purchases and encounter settlement.

### Idempotent operation

Repeating the same logical operation does not apply its effects twice and returns the original result where one exists. Implementations use a unique operation reference, request fingerprint and stored result.

### At-least-once delivery

RabbitMQ may deliver the same event more than once. Consumers must tolerate duplicates. At-least-once delivery plus idempotent state changes gives effectively-once business effects, not exactly-once transport delivery.

### Compensation

A new local operation that reverses a previously committed effect, such as a wallet reversal ledger entry. It is not a database rollback of an already committed remote transaction.

## General workflow rules

1. Every state has exactly one owning service.
2. No service writes another service's tables.
3. A local transaction commits business state and its outbox/operation records together.
4. A remote call is one workflow step, never part of a pretend distributed database commit.
5. Every mutating external workflow has an idempotency key or operation ID.
6. Every integration-event consumer records duplicate-detection state in the same transaction as its effects.
7. A timeout has an unknown outcome. The caller retries the idempotent operation or queries its status; it does not immediately assume failure and compensate.
8. A synchronous client call uses bounded retries. A durable workflow uses persisted retry metadata and scheduled continuation.
9. Poison messages and permanently invalid operations stop retrying according to policy and produce actionable diagnostics/dead-letter handling.
10. Workflow logs include correlation ID and operation/encounter ID, but never credentials or tokens.
11. Idempotency does not replace concurrency control. Atomic state transitions, versions, row locks or a short workflow lease ensure that duplicate requests/deliveries cannot advance the same operation concurrently.
12. A messaging consumer acknowledges after its durable local intake/effects commit. Long-running remote steps are advanced by a recoverable workflow runner rather than keeping a broker delivery open for the entire orchestration.

## Workflow ownership summary

| Workflow | Owner/orchestrator | Important idempotency scope |
|---|---|---|
| Register/login | Keycloak | Username and email uniqueness for registration |
| Game initialization | Player Profile | Player initialization and initialization operation ID |
| Daily bonus | Economy & Progression | `(playerId, gameDate)` plus request key |
| Team edit | Collection & Team | Team version/request key where retries are supported |
| Encounter options/start | Encounter | Option-generation ID and start-operation key |
| Encounter action | Encounter | `(encounterId, commandId)` plus expected version |
| Purchase healing/upgrade | Economy & Progression | Player, operation type and `Idempotency-Key` |
| Encounter settlement | Economy & Progression | Unique `encounterId` and operation-specific step keys |
| Encounter history recording | Encounter History | Unique `encounterId` and processed event ID |

## Registration, login and daily-bonus claim

### Registration

1. Keycloak's hosted registration form validates the required username, email and password policy.
2. Keycloak securely hashes the password with the configured realm algorithm.
3. Unique username/email rules resolve concurrent registration attempts.
4. TOTP configuration is a required action. Registration creates no gameplay resources.

Registration and first-time game initialization are separate operations. This keeps credential creation independent from starter and wallet availability.

### Login and OAuth 2.0 authorization

See `../authentication/authentication.md` for the complete current sequence and external-provider configuration.

1. The SPA redirects to Keycloak's hosted authorization endpoint. Local login accepts username or email and requires password plus configured TOTP; social login uses the same resulting Keycloak session.
2. Authorization Code + PKCE uses the public `monster-tamer-web` client, exact redirect URI, `state`, `nonce`, allowed scopes and S256 challenge. The code is short-lived and single-use.
3. `/realms/monster-tamer/protocol/openid-connect/token` consumes form-encoded authorization-code and refresh-token grants. The callback validates `state`, the ID-token nonce and token-subject consistency.
4. Access, refresh and ID tokens remain in browser memory. Token responses use OAuth fields and no-cache semantics.
5. Refresh-token use rotates the token and replay is rejected. Reload uses `prompt=none`; logout uses RP-Initiated Logout.
6. Keycloak publishes OIDC discovery and JWKS under the game realm. It does not initialize gameplay or update wallet tables.

Separately from this browser flow, confidential backend clients use `client_credentials` with `client_secret_basic`. Keycloak authenticates the client and issues a short-lived service JWT with mapped internal audience, workflow scope and `client_id`; `service-auth` enforces the receiving operation policy.

### Daily-bonus calendar

After login, the frontend can read `GET /api/v1/economy/daily-bonus` and show claim status and reward previews in the calendar. The player explicitly claims today's reward through `POST /api/v1/economy/daily-bonus/claim`; login alone does not grant coins.

`GET /api/v1/game/bootstrap` only reads claim status. Neither Keycloak authentication nor BFF aggregation hides a daily-balance mutation inside a safe request.

## First-time game initialization

### Owner and public operation

Player Profile owns `GameInitialization`. The representative public command is:

```text
POST /api/v1/players/me/initialization
Idempotency-Key: <initialization-request-key>
```

The request contains the selected starter or initial-set selection required by game rules. The authenticated player ID comes from the JWT.

The operation is unique per player. Repeating the same initialization request continues or returns the existing result. A key reused with different selection data returns `409`.

### Durable state

Profile stores an initialization operation with:

- Operation ID and player ID.
- Request key and fingerprint.
- Selected starter data.
- Current step and status.
- Stored Collection and Economy results where needed.
- Retry/failure metadata and timestamps.

A useful state sequence is:

```text
PENDING
  -> STARTER_GRANTED
  -> WALLET_INITIALIZED
  -> COMPLETED
```

Transient failures leave the operation at its last committed step with retry metadata. A permanent validation failure is marked `FAILED`; Profile does not mark initialization complete.

### Steps

1. **Create or load the operation.** Profile verifies that the player is not already initialized and stores the request fingerprint. If an equivalent operation exists, resume it.
2. **Grant starter content.** Profile calls Collection & Team with the initialization operation ID. Collection validates the selection against Catalog/reference data through its own application logic, creates the required owned monsters at level 1 and full HP, and stores an idempotent operation result.
3. **Record starter completion.** Profile commits `STARTER_GRANTED` and the returned starter summary.
4. **Initialize Economy state.** Profile calls Economy with the same initialization operation ID. Economy creates the wallet and initial streak state if absent and returns an idempotent result. Initial wallet creation does not imply an extra daily claim unless that is an explicit game rule.
5. **Record Economy completion.** Profile commits `WALLET_INITIALIZED`.
6. **Complete initialization.** Profile marks the player initialization state and operation `COMPLETED` in one local transaction and stores the response.

### Retry behavior

| Failure point | Required behavior |
|---|---|
| Before starter command | Resume from `PENDING` |
| Starter command timeout | Retry using the same initialization operation ID; Collection returns its stored result if it committed |
| After starter commit, before Profile step update | Retry the idempotent starter command, then record `STARTER_GRANTED` |
| Before wallet initialization | Resume from `STARTER_GRANTED` |
| Wallet command timeout | Retry with the same operation ID; Economy must not create a second wallet |
| After all steps, before final response | Return the stored completed result for the same request |

Initialization favors forward recovery rather than compensating/deleting starters or wallets. Every step is safe to repeat and the player cannot use partially initialized state as fully initialized until Profile commits `COMPLETED`.

## Daily bonus and login streak

This workflow is local to Economy & Progression; it requires no saga or remote call.

### Command

```text
POST /api/v1/economy/daily-bonus/claim
Idempotency-Key: <claim-request-key>
```

### Query (view only)

```text
GET /api/v1/economy/daily-bonus
```

This read-only query returns whether today's bonus has been claimed, the current month's claimed dates, and the reward available today and expected tomorrow if the player claims today. It does not create a wallet, claim a bonus, or change the streak.

The authoritative day boundary comes from Economy's configured global game timezone (`ECONOMY_GAME_TIMEZONE`, default `UTC`); Player Profile already persists each player's validated IANA `timezone` preference for future integration. Browser dates and Redis key expiration do not affect correctness; Java's built-in `java.time` library and an injected clock are sufficient, so no time service is introduced.

The daily bonus domain rule uses validated configuration properties (`economy.daily-bonus.base-reward-coins` `> 0`, default `100`, and `economy.daily-bonus.consecutive-day-increment-coins` `>= 0`, default `25`). Each `POST /api/v1/economy/daily-bonus/claim` binds `Idempotency-Key` to the computed `gameDate` via fingerprint `daily-bonus-claim-v1:$gameDate`: reusing the same key on a later `gameDate` is rejected with `409 Conflict` (`IDEMPOTENCY_KEY_REUSED`), whereas sending a new `Idempotency-Key` on the same `gameDate` returns the existing claim with `alreadyClaimed = true` (leaving wallet balance and streak unchanged; the creating claim and its same-day same-key replays return `alreadyClaimed = false`).

### Transaction

1. Compute the current `gameDate` using the backend game clock.
2. Load or create the player's streak state using locking/atomic update sufficient to reject concurrent claims.
3. If `(playerId, gameDate)` already has a claim, return that claim (`alreadyClaimed = true` for a new `Idempotency-Key`, `false` for replay of the creating key) without changing balance or streak.
4. If the last eligible claim was the preceding game date, increment the streak. If it was earlier or absent, set the streak to one.
5. Calculate `baseRewardCoins + (streak - 1) * consecutiveDayIncrementCoins` (`100` + `25 * (streak - 1)` by default).
6. Insert the `DailyBonusClaim`.
7. Insert the signed wallet transaction.
8. Update the wallet balance and streak state.
9. Store the idempotent request result (including `alreadyClaimed`) and commit everything in one transaction.

The unique `(playerId, gameDate)` constraint is the final safeguard against races. A repeated claim on the same day returns the existing result with `alreadyClaimed = true`; it is not an error requiring another ledger entry.

## Team creation and editing

Collection & Team owns this local workflow.

1. Derive player ID from the JWT.
2. Load the requested owned monsters and current team with required locks/version checks.
3. Verify that every monster belongs to the player.
4. Verify one-to-three size, no duplicate monsters, valid slots and health/knockdown eligibility.
5. Apply the Team aggregate operation.
6. Persist Team and TeamSlot changes in one local transaction.
7. Return the authoritative saved team and version.

Database constraints enforce slot and monster uniqueness. Application/domain validation provides the business error before or alongside those constraints.

A client that saves against a stale team version receives `409` and refetches rather than silently overwriting another change.

## Healing and level-upgrade purchases

### Owner

Economy & Progression owns `PurchaseOperation`. Collection & Team owns monster eligibility and the actual healing/level change. Neither the browser nor BFF coordinates the two writes.

### Operation identity

The request includes `Idempotency-Key`. Economy creates or loads a purchase operation using the authenticated player, purchase type and key. The operation stores:

- Operation ID, player ID, type and owned-monster ID.
- Request fingerprint.
- Calculated price and game-rule/pricing version used.
- Status, current step and result.
- Debit, reversal and Collection operation references.
- Retry and failure/compensation details.

Baseline statuses are:

```text
PENDING
DEBITED
COMPLETED
COMPENSATION_REQUIRED
COMPENSATED
FAILED
```

Transient failure does not require a new status: the operation remains at its last committed state with retry metadata.

### Normal path

1. **Create/load operation.** If the same request has a stored completed result, return it. If the operation is pending after an interrupted request, continue its last committed step. A key reused with a different monster or potion tier returns `409`.
2. **Snapshot rules.** For healing, Economy resolves the configured tier and persists its price, fixed HP amount and rule version. A retry uses this snapshot even if current configuration changes.
3. **Prevalidate with Collection.** Economy calls the internal prevalidation endpoint with a client-credentials token for audience `collection-team-internal` and scope `collection:read`; the authenticated player UUID is passed as workflow data. Collection checks ownership and current eligibility. This is advisory; Collection validates again during apply.
4. **Debit in one Economy transaction.** Lock the wallet, recheck balance, insert the signed debit ledger entry, update balance and mark the operation `DEBITED`. Unique operation references prevent a second debit.
5. **Apply the monster change.** Economy calls Collection's internal apply endpoint with scope `collection:write` and the purchase operation ID as `Idempotency-Key`. Collection rechecks ownership/eligibility, applies the capped heal and stores its result atomically.
6. **Complete in Economy.** Economy stores the actual healed HP, current/max HP and post-debit balance, then marks `COMPLETED`.
7. **Return the stored result.** A retry after completion returns the original purchase result without charging or healing again.

### Failure and compensation

| Situation | Required behavior |
|---|---|
| Failure before wallet debit | Mark `FAILED` when permanent; no compensation is needed |
| Collection reports definitive ineligibility after debit | Transition to `COMPENSATION_REQUIRED`, then create a unique reversal ledger entry and restore balance in one Economy transaction; mark `COMPENSATED` |
| Collection request times out | Outcome is unknown; remain `DEBITED` and retry the same idempotent apply command |
| Economy crashes after Collection commits | Retry apply, receive Collection's stored result, then mark `COMPLETED` |
| Economy crashes after final commit but before HTTP response | Same idempotency key returns the stored completed result |
| Reversal cannot yet commit | Remain `COMPENSATION_REQUIRED`; retry locally and surface operational diagnostics if persistent |

**Never compensate immediately after a timeout.** The remote service may have committed. Compensation is allowed only after a definitive result establishes that the roster change was not applied.

Collection's apply endpoint is an internal, narrowly authorized workflow command. It is not a generic public endpoint for setting HP or levels.

### Paid level-up rules

The public read-only quote is `GET /api/v1/economy/upgrades/quote?ownedMonsterId={ownedMonsterId}`. Economy reads the monster's current level and eligibility from Collection using the service token's `collection:read` scope, then calculates the next price from its own persisted count of completed paid upgrades for that monster. The default rule starts at 500 coins and adds 150 coins per successful previous paid upgrade for the same owned-monster ID; both parameters are configured, and the rule version is snapshotted in the purchase operation. The quote returns the successful-upgrade count, which the client sends as `expectedSuccessfulUpgradeCount`; Economy checks it against its persisted count and calculates the price itself. A mismatch returns `409 UPGRADE_QUOTE_EXPIRED`. Encounter-driven level increases do not change paid-upgrade pricing.

`POST /api/v1/economy/purchases/upgrade` requires an `Idempotency-Key` and the owned-monster ID plus quoted successful-upgrade count. Economy permits one active purchase per owned monster, prevalidates through Collection, debits the wallet and inserts the ledger entry atomically, then calls Collection's internal upgrade command with the operation ID as its idempotency key and the expected current level. Collection rechecks ownership, knockdown/max-level eligibility and expected level, then alone mutates the monster and returns its resulting level. Economy advances its per-monster price count only while marking that confirmed result complete. A definitive rejection after debit is compensated; a timeout remains debited and is retried using the same Collection operation.

## Encounter option generation

Encounter owns option generation.

1. Authenticate the player and obtain the active team through the Collection gateway.
2. Collection validates ownership, team size, uniqueness and monster health.
3. Encounter snapshots or versions the team data needed to calculate opponent levels.
4. `OpponentLevelPolicy` calculates the rounded (`HALF_UP`) harmonic-mean team level plus the configured threshold (`[0..+2]`, clamped to `1..100`) according to game rules.
5. Encounter obtains valid Catalog reference data and generates exactly one opponent option using injected randomness. To prevent free-reroll exploits that would bypass flight penalties, an unconsumed pending option locks the drawn species and threshold for that player until an encounter starts; if the player changes team monster levels during preparation, repeating option generation recomputes only the opponent's level and scaled stats against the new team levels.
6. Encounter persists the option under one stable option-generation ID, player ID and associated team-level fingerprint.
7. Encounter returns the generation ID and the single opponent option.

Random values from Three.js or browser code are never accepted as authoritative opponent levels or outcomes.

## Starting an encounter

1. The client sends the option-generation ID (and optional selected opponent species ID), plus an idempotency key.
2. Encounter verifies ownership of the option set, that no active encounter already exists for the player, and that the option set has not been consumed by a different start request.
3. Encounter revalidates the current active team with Collection. If team monster levels changed after option generation, return `409` (`TEAM_CHANGED_SINCE_PREVIEW`) and require refreshing the preview option; healing HP or reordering slots with unchanged levels snapshots the latest HP and slot order.
4. Encounter creates immutable team and opponent snapshots and initial battle state.
5. Encounter persists the active encounter and start-operation result in one local transaction.
6. Repeating the start request returns the same encounter rather than creating another one.

The snapshots isolate battle rules from later roster or Catalog edits. Starting an encounter does not directly grant rewards or create history.

## Executing an encounter action

The representative command is:

```text
POST /api/v1/encounters/{encounterId}/actions
Idempotency-Key: <request-key>
```

The body contains `commandId`, expected encounter version and the action type/data.

### Atomic action sequence

1. Authenticate the caller and load the encounter for the verified player.
2. If `(encounterId, commandId)` already exists, return its recorded result.
3. Validate expected version. A stale version returns `409`.
4. Validate that the encounter is active and the action is legal for current state.
5. Execute domain policies for order, damage, switching or flight.
6. Determine the new authoritative state and whether the encounter has ended.
7. Append the action record and update encounter state/version.
8. If terminal, insert `EncounterCompletedV1` into the outbox in the same transaction.
9. Commit and return the new state/result.

Row locking or optimistic concurrency prevents two concurrent actions from both succeeding against the same version. PostgreSQL, not Redis or Three.js, is authoritative.

## Reconnecting during an encounter

1. The frontend queries the active encounter directly or receives it through game bootstrap.
2. Encounter returns the latest committed state and version.
3. If the client is unsure whether an action was accepted, it repeats the same `commandId` and idempotency identity.
4. Encounter returns the recorded result if the action committed; otherwise it processes the command against current state according to normal version checks.

No browser-side action replay is allowed to reconstruct authoritative HP or outcomes independently.

## Encounter completion event contract

`EncounterCompletedV1` is published through Encounter's transactional outbox. Its payload contains the minimum immutable data required for settlement, including:

- Encounter ID, player ID and completion timestamp.
- Outcome.
- Opponent and team snapshots required by History (including `remainingHp = 0` for any monster struck by a `FLIGHT` penalty).
- Final battle state (`teamMonsters`, chronological `knockedOutOrder` for combat KOs per `US-25` *Gestire la perdita o il knockdown dei mostri sconfitti*, and optional `flightPenaltyMonsterId` per `US-26` *Abbandonare un incontro*) and monster consequences/instructions required by Collection.
- Species, level and acquisition information required to determine duplicate handling.
- Reward inputs and rule/snapshot version required by Economy.

It does not contain the entire private action log unless a consumer explicitly requires it. Integration fields follow `../backend/conventions.md`.

Encounter's transaction is complete before broker publication. If the publisher crashes, the committed outbox record remains available for relay.

## Encounter settlement

### Why Economy orchestrates

Encounter knows that a battle ended. Economy knows coin rewards. Collection knows how to change owned monsters. History knows how to store final immutable records.

Economy owns the durable `EncounterSettlement` because it coordinates rewards and consequences; it does not gain ownership of Collection or Encounter rules.

### Ordering decision

**Collection consequences are confirmed before Economy commits the single final wallet credit.** This is a deliberate refinement of the high-level sequence:

- Duplicate-monster bonus coins depend on whether Collection actually acquired a new monster or processed a duplicate.
- Collection's idempotent apply command returns the actual consequence summary.
- Economy can therefore calculate the final reward without a distributed preview, a roster query race or multiple partially known reward credits.
- If Collection permanently rejects the consequences, no reward has yet been credited and no compensation is needed.

### Durable state

Economy creates one settlement per `encounterId`. Baseline states are:

```text
PENDING
  -> COLLECTION_APPLIED
  -> COMPLETED

PENDING/COLLECTION_APPLIED -> FAILED
```

`FAILED` is reserved for a permanent failure requiring defined intervention. Transient failures retain the last committed state and retry metadata.

The settlement record stores the actual consequence summary and calculated final reward before wallet credit, so retries cannot produce a different result because of later configuration changes.

The implemented victory formula is `ceil(opponentMaxHp × coinsPerOpponentMaxHp × (100 + thresholdIncrementPercent × threshold) / 100)`, with defaults `1` and `25`. Collection's `DUPLICATE_BONUS_ELIGIBLE` outcome adds `ceil(baseReward × duplicateBonusPercent / 100)`, defaulting to 50 percent. The rule and version are persisted at intake; defeat and flight grant no coins.

### Normal path

1. **Consume completion.** `EncounterCompletedConsumer` validates `EncounterCompletedV1`.
2. **Create/load settlement.** In one Economy transaction, insert the processed-event/settlement record using unique event/encounter identifiers, or load the existing settlement. Commit this durable intake before making a remote call, then acknowledge the broker delivery. If acknowledgment fails after commit, redelivery simply finds the existing settlement.
3. **Claim workflow execution.** A durable workflow runner atomically claims the next settlement step using a version, row lock or short lease. Only one runner may advance a settlement. Scheduled recovery resumes operations whose worker crashed or lease expired.
4. **Apply Collection consequences.** The runner invokes Collection (`POST /internal/v1/collection/encounters/consequences`) using operation reference `encounter-settlement:{encounterId}:consequences`, forwarding `knockedOutOrder` so multi-KO battles are evaluated in exact chronological battle order before any flight penalty or victory acquisition/upgrade (with deterministic `teamMonsters` fallback if omitted by legacy v1 events).
5. **Collection commits atomically.** Collection applies all required acquisition, level (including `upgradedMonster.previousLevel`), HP, deletion and knockdown changes (never penalizing a monster already at `0 HP` twice when `flightPenaltyMonsterId` matches) and stores the idempotent operation plus a detailed result. Actual results identify acquired versus duplicate monsters and all upgraded/lost/knocked-down monsters.
6. **Record consequences.** Economy stores Collection's exact summary, computes and stores the final reward (including any duplicate bonus), and marks `COLLECTION_APPLIED`.
7. **Credit and publish final fact.** In one Economy transaction, lock/load settlement and wallet, insert any required reward ledger entries (persisting `walletTransactionId`), update balance, mark settlement `COMPLETED`, store the result and insert `EncounterSettlementCompletedV1` into Economy's outbox. Unique encounter/reward references prevent duplicate ledger entries. If no coins are due (`totalCoins == 0`), `walletTransactionId` remains `null` while completion and outbox insertion still occur.
8. **Recover independently.** The workflow runner exits after the committed final step. Economy's outbox relay publishes the final event independently; a worker crash or broker-publication failure does not undo completed settlement state.

### Final settlement event

`EncounterSettlementCompletedV1` contains:

- Settlement ID, encounter ID, player ID and completion timestamp.
- Encounter outcome and immutable opponent/team snapshots.
- Final coin rewards (64-bit `Long`, including `walletTransactionId` when `totalCoins > 0` or `null` when `0`) and duplicate bonus where applicable.
- Actual Collection consequence summary returned by the idempotent operation (including `upgradedMonster.previousLevel` when `UPGRADED`).
- Correlation/causation metadata and contract version.

History consumes this event rather than the initial completion event. It therefore never has to guess whether rewards/consequences are finished or update an allegedly immutable entry later.

### Settlement failure behavior

| Failure point | Required behavior |
|---|---|
| Duplicate `EncounterCompletedV1` delivery | Load existing settlement and continue/return without duplicate state changes |
| Economy crashes before Collection call | Resume `PENDING` |
| Collection call times out | Retry with the same operation reference; never assume non-application |
| Collection commits but response is lost | Retry; Collection returns stored consequence summary without applying changes again |
| Economy crashes before storing `COLLECTION_APPLIED` | Retry Collection idempotently, then store summary and calculated reward |
| Economy wallet/final-outbox transaction fails | Roll back that local transaction and retry from `COLLECTION_APPLIED` |
| Economy commits final transaction but the workflow worker crashes | Scheduled recovery finds `COMPLETED` and performs no further effects; outbox relay still publishes the committed final event |
| Final event broker publication fails | Economy outbox record remains and is retried |
| Permanent invalid consequence command | Mark settlement `FAILED`, emit operational diagnostics; no wallet credit or final History event occurs |
| History consumer fails temporarily | Nack/retry according to policy; final event remains durable |

### Preventing overlapping encounters before settlement completes

To prevent a new encounter from reading pre-settlement HP or failing on a monster that is about to enter `KNOCKED_DOWN`, `Encounter` passes the player's `lastCompletedEncounterId` (when any completed encounter exists) to `Collection & Team`'s `POST /internal/v1/collection/teams/validate` during both option generation and encounter start. `Collection & Team` verifies that `ENCOUNTER_CONSEQUENCES` for that `encounterId` has been recorded for the same player; if not, it returns `409 Conflict` (`ENCOUNTER_SETTLEMENT_PENDING`), which `Encounter` surfaces as `409 ENCOUNTER_SETTLEMENT_PENDING` until settlement catches up.

`Economy & Progression` also exposes a MicroProfile `@Readiness` check (`rabbitmq-settlement-consumer`) verifying that RabbitMQ AMQPS/TLS connectivity and topology declaration succeed when `economy.settlement.consumer-enabled=true`, and logs permanent consequence rejections (`CollectionSettlementRejectedException`) at `ERROR` level before marking a settlement `FAILED`.

The encounter itself remains terminal even if settlement is pending. APIs/UI must not reinterpret a pending settlement as a new battle outcome. Operational monitoring exposes old non-completed settlements and outbox backlog.

### Two-phase US-23 result visibility and settlement status query

`US-23` (*Visualizzare i dettagli del risultato di un incontro*) spans two phases so clients never rely on blind `404` polling against Encounter History while asynchronous settlement is in flight:

1. **Immediate battle outcome (`Encounter`):** the terminal action response and `GET /api/v1/encounters/{encounterId}` immediately return the authoritative battle outcome (`VICTORY`, `DEFEAT` or `FLIGHT`), total turns, opponent threshold, final battle HP and `settlementQueued: true`.
2. **Asynchronous settlement status (`Economy & Progression`):** clients query `GET /api/v1/economy/settlements/{encounterId}` (`@RequireGameAccess("game:read")`) to observe `status` (`PENDING`, `COLLECTION_APPLIED`, `COMPLETED`, `FAILED`), `outcome`, `completedAt`, `settledAt` (null until `COMPLETED`), `rewards` (`baseCoins`, `duplicateBonusCoins`, `totalCoins`, `walletTransactionId`, null until computed/credited) and actual Collection `consequences` (`acquisitionOutcome`, acquired/upgraded monster with `previousLevel`, `duplicateSpeciesId`, `lostMonsterIds`/details, `knockedDownMonsters`, null while `PENDING`). Invalid UUIDs return `400 VALIDATION_FAILED`, missing/in-transit settlements return `404 SETTLEMENT_NOT_FOUND`, and another player's settlement returns `403 OWNERSHIP_VIOLATION`.
3. **Immutable consolidated result (`Encounter History`):** once `EncounterSettlementCompletedV1` is consumed, `GET /api/v1/history/encounters/{encounterId}` exposes the permanent, immutable encounter summary and full snapshots.

## Encounter History recording

1. History receives `EncounterSettlementCompletedV1` and validates the contract.
2. In one local transaction, it checks the processed event ID and/or unique encounter ID.
3. For a new encounter, it inserts the immutable history entry with player ID, completion time, outcome, participant snapshots, rewards and actual monster consequences.
4. It records the processed event and commits.
5. It acknowledges the message only after commit.

A redelivery returns/acknowledges without inserting another entry. A unique `encounterId` constraint is the final safeguard.

History queries always derive ownership from the verified JWT:

- List entries for the authenticated player in reverse chronological order.
- Return details only when `playerId` matches.
- Return `403` for an authenticated caller who attempts to access another player's existing history entry, consistent with the ownership requirement in US-05; return `404` when the requested entry does not exist.

History is not the source of truth for an active encounter or an incomplete settlement.

## Transactional outbox pattern

Every publishing service follows the same pattern:

1. The application use case changes authoritative state and inserts an outbox record in one local transaction.
2. The record contains event ID, type/version, aggregate/operation ID, payload, creation time and publication state.
3. An outbound relay reads unpublished records and publishes them to RabbitMQ.
4. Broker confirmation and publication marking follow the chosen reliable publisher mechanism.
5. A crash between database commit and broker publication leaves the outbox record available for retry.
6. Duplicate broker publication remains possible and is handled by consumers.

RabbitMQ does not replace outbox records. A Redis cache or pub/sub message is not a durable substitute.

## Consumer idempotency pattern

Every consumer follows this pattern:

1. Validate event envelope, schema version and required payload fields.
2. Start a local transaction.
3. Check processed event ID and the natural operation key (`encounterId`, purchase operation ID, etc.).
4. Apply local business effects only if the operation has not already completed.
5. Store the processed/operation record and result.
6. Commit, then acknowledge.
7. Use bounded retry and dead-letter handling for poison messages.

Natural idempotency is required in addition to event ID because two distinct event IDs must not be able to apply the same encounter consequences twice.

## Retry and recovery policy

- HTTP clients have explicit connection and read timeouts.
- Synchronous retries are few, bounded and use backoff with jitter.
- Non-idempotent HTTP requests are not automatically retried without an idempotency key/command ID.
- Durable workflows persist their last known step and may continue through scheduled recovery.
- Unknown remote outcomes are resolved through idempotent retry/status lookup, not optimistic compensation.
- Dead-letter handling preserves diagnostic context and enables controlled redrive after the underlying problem is fixed.
- Alerts/metrics cover old pending operations, compensation-required purchases, failed settlements, consumer retries and outbox backlog.

## Required end-to-end invariant

The essential scenario is:

```text
Register
-> initialize
-> claim daily bonus
-> save team
-> generate options and start encounter
-> execute an action
-> reconnect
-> finish encounter
-> settle consequences and rewards
-> record History
```

After retries, reconnects and duplicate message delivery, the final state must show:

- Exactly one initialization effect.
- At most one daily claim for the game date.
- Exactly one saved active-team version used by the encounter.
- Exactly one accepted result per encounter `commandId`.
- Exactly one settlement per encounter.
- Exactly one effect per reward/consequence operation.
- Exactly one immutable History entry per encounter.
