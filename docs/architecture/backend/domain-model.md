# Monster Tamers — Domain Model and DDD Policy

## Purpose

This document defines how Domain-Driven Design (DDD) is applied to Monster Tamers. It complements:

- `../overview/services.md`, which defines service and data ownership.
- `clean-architecture.md`, which defines code dependencies inside each service.
- `../workflows/workflows.md`, which defines behavior that crosses service boundaries.

DDD is used to make business boundaries and rules explicit. It is not a requirement to apply every tactical pattern to every class.

## Architectural decision

**Strategic DDD applies to the whole backend. Tactical DDD is applied selectively according to business complexity.**

Strategic DDD gives each service a bounded context, a model owned by that context and a shared vocabulary for documentation and code. Rich aggregates, domain policies and domain events are most valuable in Encounter, Collection & Team and Economy & Progression. Monster Catalog, Encounter History and the Game BFF should remain as simple as their responsibilities allow.

A service boundary is also a model boundary. There is no single backend-wide `Player`, `Monster` or `Encounter` entity shared by every service.

## Ubiquitous language

The following terms have one intended meaning in backend documentation and code.

| Term | Meaning |
|---|---|
| Account | Keycloak authentication identity with username, email, credentials and account status. |
| Player ID | Stable Keycloak user UUID copied from the verified token `sub`. It is an identifier, not a foreign key across service databases. |
| Player profile | Player-facing display name, projected Keycloak username, avatar, timezone and initialization state. Owned by Player Profile. |
| Friendship | Relationship between two player IDs (`PENDING` or `ACCEPTED`). Owned by Player Profile per US-33 and US-34. |
| Monster species | Global definition of a kind of monster, including base statistics and available abilities. Owned by Monster Catalog. |
| Ability | Global definition of an action available to one or more species. Owned by Monster Catalog. |
| Owned monster | Progress-bearing monster instance belonging to a player. Owned by Collection & Team. |
| Team | Ordered selection of one to three owned monsters eligible for gameplay. Owned by Collection & Team. |
| Encounter option | The single locked opponent preview generated for a player and stable option-generation ID before battle start. |
| Encounter | Authoritative battle lifecycle, participant snapshots, turn state and outcome. Owned by Encounter. |
| Battle monster | Encounter-local combat state derived from an owned monster or opponent snapshot. It is not the roster entity. |
| Encounter action | One accepted player command and its resulting state or state reference. |
| Wallet | Player coin balance and its concurrency control. Owned by Economy & Progression. |
| Wallet transaction | Immutable ledger entry explaining one signed balance change. |
| Daily bonus claim | Unique claim for a player and game date, including the streak and amount used. |
| Game date | Calendar date computed in the single configured game timezone, not the browser's local date. |
| Purchase operation | Durable Economy-led workflow that debits coins and applies a roster effect. |
| Encounter settlement | Durable Economy-led workflow that applies all consequences of one completed encounter. |
| Encounter history entry | Immutable, read-optimized record of a fully settled encounter. Owned by Encounter History. |
| Snapshot | Immutable copy of data required to preserve historical or battle meaning independently of later changes. |

Use these terms instead of vague alternatives such as `GameData`, `ProgressInfo`, `MonsterManager` or `UserStuff`.

## Bounded contexts and model ownership

| Bounded context | Important local models | Models explicitly not owned |
|---|---|---|
| Player Profile | `PlayerProfile`, `Friendship`, `GameInitialization` | Credentials, monsters, wallet balance |
| Monster Catalog | `MonsterSpecies`, `Ability` | Owned monsters and battle HP |
| Collection & Team | `OwnedMonster`, `Team`, `TeamSlot`, collection operation records | Species definitions, wallet ledger, battle turns |
| Encounter | `Encounter`, `EncounterOptions`, `BattleMonster`, `EncounterAction`, battle policies | Persistent roster changes, wallet balance, history entries |
| Economy & Progression | `Wallet`, `WalletTransaction`, `PlayerStreak`, `DailyBonusClaim`, `PurchaseOperation`, `EncounterSettlement` | Owned monsters, encounter battle rules, history queries |
| Encounter History | `EncounterHistoryEntry` and query projections | Active encounter state or any mutable gameplay source of truth |
| Game BFF | Screen response models only | Domain entities, business rules, authoritative state |

Cross-context references use stable identifiers. A player ID in a wallet does not turn the wallet into a Player aggregate, and a species ID in an owned monster does not make Catalog data part of the Collection aggregate.

## Keycloak

Keycloak is identity infrastructure rather than a gameplay bounded context. It owns accounts, credentials, SSO sessions and token metadata. Game services consume stable player IDs and verified claims without importing Keycloak user models.

## Player Profile

### PlayerProfile

`PlayerProfile` owns player-facing state and valid transitions for display name (supports Unicode letters/digits with punctuation delimiters), projected Keycloak `username` (exposed on `/api/v1/players/me`), avatar, IANA timezone, and initialization completion. The player ID matches the Keycloak user UUID (`sub`) and is stored locally alongside a locally projected Keycloak `username` (captured from verified `preferred_username` JWT claims). By explicit architectural choice, US-33 friend search (`GET /api/v1/players/search`) and friend-request endpoints (`POST /api/v1/friends/requests`) enforce initialization: uninitialized targets return `404 PLAYER_NOT_FOUND`, and uninitialized callers fail fast with `422 PLAYER_NOT_INITIALIZED` without creating an uninitialized profile row so Player Profile requires zero coupling with Keycloak's Admin API or auth state.

The profile must not contain a roster, wallet or history collection. Initialization status is a workflow marker, not ownership of the initialized resources.

### Friendship

`Friendship` is a separate model from `PlayerProfile`, even though both live in Player Profile. It references two player IDs (`requesterId` and `addresseeId`) ordered into a `CanonicalPlayerPair` (`player_low_id < player_high_id` using unsigned UUID ordering) and enforces the US-33/US-34 lifecycle: `PENDING` requests, idempotent recipient acceptance (`ACCEPTED`), recipient decline / sender cancel (deleting the pending row so future requests remain possible), mutual active-friend removal, and strict participant/role ownership checks.

Database constraints (`chk_friendships_no_self`, `chk_friendships_participants`, `uq_friendships_canonical_pair`) prevent self-friendship and duplicate relationships regardless of request direction.

### GameInitialization

`GameInitialization` is a durable process record, not a giant aggregate containing profile, monsters and wallet. It records the initialization steps already completed so retries can continue safely. The workflow is specified in `../workflows/workflows.md`.

## Monster Catalog

### Model

- `MonsterSpecies` contains stable identity, name, type, image reference and base statistics.
- `Ability` contains stable identity and ability definition.
- Species–ability associations define which abilities a species can use.

Catalog definitions are global reference data. Collection stores species IDs; Encounter and History store snapshots when later catalog changes must not alter an existing battle or historical record.

### DDD level

Catalog may use straightforward entities and application validation. A rich aggregate is unnecessary unless future rules make species–ability consistency substantially more complex. Cache entries are never part of the domain model.

## Collection & Team

### OwnedMonster aggregate

`OwnedMonster` is an aggregate root representing mutable player progress. Relevant state includes:

- Owned-monster ID and player ID.
- Species ID.
- Level and current HP.
- Availability/knockdown status (`AVAILABLE` vs `KNOCKED_DOWN`, with no timeout; healing is the only way to restore HP).
- Acquisition and update timestamps.

Meaningful behavior includes operations such as heal (including reviving knocked-down monsters), increase level, apply battle HP and knock down. These operations enforce their local invariants rather than exposing unrestricted setters.

Maximum HP and derived combat statistics may be calculated from the species definition and level. Current HP is authoritative mutable progress and must be persisted.

If only one owned monster per species is allowed, `(playerId, speciesId)` uniqueness is a database safeguard in addition to application validation.

### Team aggregate

`Team` is a separate aggregate root. `TeamSlot` belongs to the Team aggregate and contains slot position and owned-monster ID. Team behavior enforces:

- Slot positions are valid and unique.
- A monster occurs at most once in a team.
- A replacement is a deliberate domain operation, not arbitrary list mutation.

Rules involving multiple OwnedMonster aggregates and one Team aggregate are coordinated by an application use case in one local database transaction:

- Every referenced monster exists.
- Every monster belongs to the requesting player.
- Every monster is eligible according to health and knockdown rules.
- Team size is between one and three.
- The final team satisfies all uniqueness constraints.

The use case must protect against concurrent roster/team changes through appropriate locking or version checks. Putting these models in one service makes the transaction local; it does not require merging them into one aggregate.

### Collection operation records

Collection stores idempotent operation records for purchases and encounter consequences. A record contains the external operation ID, request fingerprint, applied changes and stored result. Repeating the same operation returns the same result without changing monsters again.

These records are implementation-supported consistency state, not a public API that can assign arbitrary levels, HP or monsters.

### DDD level

Use rich domain behavior for monster progress and team rules. Keep persistence annotations and database constraints outside the domain model; constraints complement rather than replace domain validation.

## Encounter

### Encounter aggregate

`Encounter` is the primary aggregate root and authoritative battle state machine. It owns or references:

- Encounter ID and player ID.
- Status and optimistic state version.
- Opponent and team snapshots.
- Active combatant identifiers and mutable battle HP.
- Current turn and action sequence.
- Start, update and completion timestamps.

Valid player intentions include attack, switch and flight. The aggregate tracks chronological combat KO order (`knockedOutMonsterIds`), zeroes the HP of any monster hit by a `FLIGHT` penalty immediately, and rejects actions that are invalid for the current status, turn, active monster or expected version.

The action log may be persisted separately and paginated or loaded only when required. An implementation must not load an unbounded action collection every time it executes one action merely to satisfy an aggregate-shaped object graph.

### Value objects and entities

Useful local models include:

- `EncounterId`, `EncounterVersion` and `EncounterStatus`.
- `BattleMonster` and combatant identifiers.
- `EncounterOptions` and a stable option-generation ID.
- `EncounterAction` for the persisted command record.
- Ability, species and monster snapshots containing only data required by battle rules.

These models are encounter-specific. A `BattleMonster` must not be reused as the Collection `OwnedMonster` JPA representation.

### Domain policies

Pure domain policies encapsulate complicated rules:

- `DamageCalculator` calculates damage from authoritative snapshots and ability rules.
- `TurnOrderPolicy` determines action order.
- `OpponentLevelPolicy` applies the harmonic-mean rule and configured threshold.
- Opponent selection logic chooses one valid opponent species and locks its species and threshold until an encounter starts so players cannot free-reroll matchups.

Randomness is injected through an application/outbound port or policy parameter so domain tests can use deterministic values. Browser or Three.js randomness is never authoritative.

### Encounter completion

When an accepted action ends the encounter, one local transaction must:

1. Persist the new terminal encounter state.
2. Append the accepted action and its result.
3. Insert the `EncounterCompletedV1` outbox record.

The domain event represents a business fact. The integration event is an adapter/contract representation used outside the service. Encounter does not directly update wallets, roster tables or history tables.

### DDD level

Encounter receives the fullest tactical DDD treatment because it has the richest state transitions and rules. Domain unit tests should cover rule boundaries without starting Quarkus or using a database.

## Economy & Progression

### Wallet and ledger

`Wallet` owns balance invariants, including the prohibition on negative balances. `CoinAmount` may be a value object using an integer type; floating-point coin arithmetic is forbidden.

`WalletTransaction` is an immutable ledger record. It need not be loaded as a collection inside every Wallet operation. Wallet balance, ledger insertion and operation/idempotency state are updated in one local transaction.

The database enforces unique idempotency references such as encounter rewards and purchase debits. A repeated command returns its original result rather than adding another ledger entry.

### PlayerStreak and DailyBonusClaim

`PlayerStreak` tracks current streak and last eligible game date. `DailyBonusClaim` records the game date, streak used, amount granted and wallet transaction reference.

Every new wallet starts at zero coins. The configurable daily-bonus rule (`economy.daily-bonus.base-reward-coins`, default `100`; `economy.daily-bonus.consecutive-day-increment-coins`, default `25`) grants `baseRewardCoins` on streak day 1 and adds `consecutiveDayIncrementCoins` for each additional consecutive day; a missed game date resets the streak. One application use case computes the configured game date, binds `Idempotency-Key` to `gameDate` (`409 IDEMPOTENCY_KEY_REUSED` across different game dates), sets `alreadyClaimed` (`false` on new claim or creating-key replay; `true` on subsequent keys the same day), and performs claim insertion, streak update, ledger insertion and balance update atomically. `(playerId, gameDate)` uniqueness is the final concurrent-claim safeguard.

Economy uses one configured global IANA game timezone (`ECONOMY_GAME_TIMEZONE`, default `UTC`); Player Profile already stores each player's validated IANA `timezone` preference for future per-player timezone propagation. The status query is read-only and returns claim dates for the current month plus reward previews for today and the next game date; a calendar UI may consume it without making `GET` mutate state.

### PurchaseOperation

`PurchaseOperation` is a durable orchestration record. It is not an aggregate spanning Economy and Collection. For a heal it stores the authenticated player, owned-monster ID, potion tier, snapshotted price/heal amount/rule version, request fingerprint, idempotency key, status, Collection operation reference, resulting HP/balance and failure/compensation information. Collection alone decides ownership, eligibility and the resulting monster state.

For a paid level upgrade, Economy tracks the number of successfully completed paid upgrades per `(playerId, ownedMonsterId)`. The initial configurable price is 500 coins and each prior successful paid upgrade of that same owned monster adds a configurable 150 coins to the next price. A durable upgrade purchase snapshots that count, price, rule version, expected Collection level, idempotency key and result. Failed or compensated operations do not advance the count; encounter-earned level changes do not affect it. Collection remains authoritative for eligibility and the actual level/stat/HP mutation.

### EncounterSettlement

`EncounterSettlement` is a durable orchestration record uniquely identified by `encounterId`. It stores:

- Processing status and current step.
- The completion event ID or request fingerprint.
- Calculated rewards.
- Actual Collection consequence summary.
- Wallet transaction references.
- Final event/outbox state and failure details.

It coordinates services without taking ownership of their business rules. Economy calculates coin rewards; Collection decides how roster consequences are applied; History stores the resulting immutable record.

The implemented victory rule is `ceil(opponentMaxHp × coinsPerOpponentMaxHp × (100 + thresholdIncrementPercent × threshold) / 100)`, with defaults `1` and `25` respectively. A `DUPLICATE_BONUS_ELIGIBLE` result adds `ceil(baseReward × duplicateBonusPercent / 100)`, defaulting to 50 percent. `EncounterRewardRule` and its version are snapshotted in the settlement so later configuration changes cannot alter retries. Defeat and flight produce zero rewards.

### DDD level

Use rich rules for wallet, claims and rewards. Treat purchases and settlements as explicit state machines/process managers rather than hiding distributed behavior in a method named `updateProgress`.

## Encounter History

### EncounterHistoryEntry

A history entry is created from `EncounterSettlementCompletedV1` and contains:

- Encounter ID and player ID.
- Completion timestamp and outcome.
- Opponent and team snapshots.
- Final rewards.
- Acquired, upgraded, lost and knocked-down monster consequences.

The entry is immutable. A unique encounter ID provides idempotent consumption. Queries filter by the authenticated player ID and use reverse chronological ordering.

### DDD level

History is a projection and reporting context. It does not need rich domain services or elaborate aggregates. Validation, idempotency, immutability and ownership-aware queries are its principal concerns.

## Game BFF

The Game BFF has no business aggregate, repository or domain event. Its models are response contracts optimized for screens, such as `GameBootstrapResponse` and `PreparationResponse`.

It may translate, combine and annotate upstream data, but it must not invent authoritative gameplay facts. See `../edge/edge.md`.

## Domain events and integration events

These two concepts must remain distinct.

| Aspect | Domain event | Integration event |
|---|---|---|
| Audience | Inside one bounded context | Other services |
| Example | `EncounterCompleted` | `EncounterCompletedV1` |
| Representation | Kotlin domain object | Versioned JSON contract |
| Stability | May evolve with the local model | Backward compatibility and versioning required |
| Transport | Usually in-memory or returned by aggregate behavior | RabbitMQ through transactional outbox |
| Contents | Local business fact | Minimum stable data required by consumers |

A domain event does not automatically become a public contract. An outbound messaging adapter maps it or its persisted result to an integration event. Consumers validate the integration contract and translate it into their own application command.

At-least-once RabbitMQ delivery plus unique constraints, processed-event records and idempotent operations provides effectively-once state effects. The documentation must not claim exactly-once message delivery.

## Aggregate and transaction rules

1. Keep aggregates small and focused on local invariants.
2. Do not create a distributed Player aggregate containing account, profile, roster, wallet and history.
3. Do not use unbounded ledger or action collections as an excuse to load an entire database into memory.
4. A local database transaction may coordinate several aggregates when a local invariant requires it, as with team validation.
5. Cross-service consistency uses durable workflows, not a transaction spanning service databases.
6. Use optimistic versions or row locks where concurrent commands could violate state.
7. Database unique constraints are the final safeguard for uniqueness; friendly validation happens before the constraint is reached.
8. Other services hold identifiers and snapshots, never JPA references to foreign service entities.

## Tactical-pattern decision guide

| Pattern | Required where | Not required where |
|---|---|---|
| Aggregate root | Encounter, OwnedMonster, Team, Wallet where invariants justify it | BFF responses, simple history projections |
| Value object | IDs, versions, coin amounts, game dates and snapshots where they add safety | Every string without a meaningful rule |
| Domain policy | Damage, turn order, opponent levels and reward calculations | Straightforward CRUD mapping |
| Domain event | Meaningful local business facts such as encounter completion | Every property update |
| Application use case | Every externally meaningful command or query | Internal getters with no application behavior |
| Repository port | Aggregate/state persistence required by application logic | Cross-service API access, which uses a Gateway/Client port instead |
| Process manager | Initialization, purchases and encounter settlement | Single-transaction daily claims or team edits |

## Prohibited modelling shortcuts

- One shared JPA `Monster` entity used by Catalog, Collection, Encounter and History.
- Public setters for balance, level, encounter status or HP without invariant checks.
- Putting all business rules in REST resources or BFF aggregation code.
- Treating a database row as automatically equivalent to a domain aggregate.
- Loading remote service entities into a local aggregate as though they were local children.
- Using events to bypass another service's commands and ownership rules.
- Creating generic managers or helpers whose names hide the business concept they implement.
