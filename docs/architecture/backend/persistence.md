# Monster Tamers — Persistence Architecture

## Core decisions

- **PostgreSQL is the authoritative store for all player progress and game outcomes.**
- **Redis is optional and disposable.** It may cache active encounter state or catalog reads, but it must never be the only copy of progress.
- Start with **traditional blocking Hibernate ORM with Panache** for transactional simplicity. Hibernate Reactive Panache is a valid alternative when a service is reactive end-to-end and the team is comfortable with Mutiny.
- Do not mix blocking and reactive persistence in the same service without a specific reason.
- Each domain service owns its data. Other services access that data through APIs or domain events, never by modifying its tables.

Hibernate Reactive Panache and Redis solve different problems: Reactive Panache is an asynchronous relational-database access model, while Redis is a separate in-memory data store. Choosing one does not replace choosing the other.

## Storage allocation

| Data | Authoritative storage | Optional Redis use |
|---|---|---|
| Accounts and credentials | PostgreSQL | None |
| Profiles, avatars and factions | PostgreSQL | None |
| Friend relationships | PostgreSQL | Optional friend-list cache only if needed |
| Monster species and abilities | PostgreSQL | Catalog read cache |
| Owned monsters and HP | PostgreSQL | None |
| Teams and slots | PostgreSQL | None |
| Wallets, ledger and purchases | PostgreSQL | None |
| Daily claims and login streaks | PostgreSQL | None |
| Active encounter state and actions | PostgreSQL | Versioned hot-state cache |
| Completed encounter history | PostgreSQL | Optional read cache |
| Knockdown status | PostgreSQL | None |

Redis eviction, restart or failure must never change a player's coins, monsters, team, streak, encounter outcome or history.

## Database organization

Each service has its own logical database or schema and database credentials. During development, these schemas can share one PostgreSQL instance; this reduces operational cost without giving up ownership boundaries.

Do not create foreign keys across service-owned schemas. Cross-service references, such as a monster species ID in an owned monster or a player ID in a wallet, are identifiers enforced through service logic.

Each service should use versioned schema migrations. PostgreSQL backups must cover every schema containing authoritative state.

## Service-owned models

The following are logical models rather than mandatory physical table layouts. JSONB is appropriate for immutable snapshots and compact encounter state; frequently queried identifiers and constraints should remain relational columns.

### IAM

**Account**

- Account ID
- Normalized username, with a unique constraint
- Password hash
- Account status and timestamps

Store only a secure password hash, never the plaintext or reversibly encrypted password. Username normalization and uniqueness must be enforced by the database as well as application validation.

**Authentication session**

- Session ID, account ID and hashed opaque session token.
- Creation, expiration and optional revocation timestamps.
- Secure `HttpOnly`, `SameSite=Lax` browser-cookie transport; only the hash is authoritative in PostgreSQL.

**Authorization code**

- Code ID, account ID, client ID, exact redirect URI, scopes and S256 PKCE challenge.
- Hashed authorization code, short expiration and single-use consumption timestamp.
- Associated refresh-token family ID for replay-driven family revocation.

**Refresh token**

- Token ID, account ID, client ID and session-family ID.
- Hashed opaque token, scopes, creation and expiration timestamps.
- Rotation and revocation timestamps, with a unique token-hash constraint and family index.

Authorization codes and refresh tokens are stored only as SHA-256 hashes. Code consumption and refresh rotation use local transactions and row locks. A reused rotated refresh token revokes every active token in its family; a reused authorization code revokes its associated family. Access tokens are stateless JWTs and are not persisted.

### Player Profile

**Player profile**

- Player ID, matching the account identity
- Display name
- Avatar identifier
- Faction identifier
- Game-initialization status
- Timestamps

**Friend relationship**

- Relationship ID
- Canonical pair (`player_low_id`, `player_high_id`) plus directional `requester_id` and `addressee_id`
- Relationship status (`PENDING` or `ACCEPTED`)
- Creation, update, and acceptance timestamps

Constraints (`chk_friendships_no_self`, `chk_friendships_participants`, `chk_friendships_accepted_at`, and `uq_friendships_canonical_pair`) prevent self-friendship and duplicate relationships across opposite request directions, supporting the US-28 request/acceptance/decline/cancel/remove lifecycle.

**Game initialization operation**

- Operation ID and player ID, with one active or completed initialization per player (partial unique index excluding `FAILED`).
- Request idempotency key and request fingerprint.
- Selected starter/initial-set data and deferred optional profile updates (`requested_profile_json`), applied atomically only on final completion.
- Status and current step: pending, starter granted, wallet initialized, completed or failed.
- Stored starter and Economy operation IDs/results needed for retry/response reconstruction.
- Lease fencing token (`lease_token`), lease expiration (`lease_until`), scheduled recovery timestamp (`next_attempt_at`), attempt count, failure metadata, and timestamps.

Profile owns this durable orchestration record. It does not copy roster or wallet tables. The unique player initialization state and step-specific remote operation IDs make retries safe.

### Monster Catalog

**Monster species**

- Stable species ID
- Name, type and image reference
- Base HP, attack and speed

**Ability and species ability**

- Stable ability ID and ability definition
- Association between a species and its available abilities

Store image references or object-storage keys rather than large image binaries in PostgreSQL. Catalog definitions are global and are not copied into every player's persistent roster, although encounters and history retain snapshots when historical accuracy requires them.

### Collection & Team

**Owned monster**

- Owned-monster ID and player ID
- Species ID
- Level and current HP
- Availability/knockdown status (`AVAILABLE` vs `KNOCKED_DOWN`)
- Acquisition and update timestamps

If game rules permit only one owned monster of each species, enforce this with a unique constraint on `(playerId, speciesId)`. This directly supports the duplicate-monster reward rules in US-21.

Maximum HP, attack and speed may be derived from the species definition and level. Current HP is mutable progress and must always be persisted.

**Team**

- Team ID and player ID
- Active/current marker
- Creation and update timestamps

**Team slot**

- Team ID and slot position
- Owned-monster ID
- Unique constraint on `(teamId, slotPosition)`
- Unique constraint on `(teamId, ownedMonsterId)` to prevent duplicates

Application rules enforce one to three living, owned monsters. Keeping roster and team in the same service permits ownership, HP and team-slot checks in local transactions.

Knockdown has no automatic timeout or rest timer; a knocked-down monster (`status = KNOCKED_DOWN`, `current_hp = 0`) remains persisted in PostgreSQL until revived by a potion-healing command (`POST /internal/v1/collection/purchases/heal`). Redis is not involved in knockdown or healing correctness.

**Collection operation**

- Operation ID supplied by initialization, purchase or encounter settlement.
- Operation type, player ID and request fingerprint.
- Applied monster/team consequences and stored result summary.
- Creation/completion timestamps and uniqueness on the operation reference.

The operation record and all associated monster changes commit in one Collection transaction. Repeating a purchase or settlement command returns the stored result without applying HP, level, acquisition, deletion or knockdown changes again. These are narrowly scoped internal workflow records, not generic public progress-assignment operations.

### Economy & Progression

**Wallet**

- Player ID, with one wallet per player
- Coin balance, initialized to zero
- Version for optimistic concurrency
- Update timestamp

**Wallet transaction**

- Transaction ID and player ID
- Type: daily bonus, potion, upgrade, encounter reward, duplicate bonus or reversal
- Signed amount
- Related encounter or purchase operation ID
- Idempotency key, with a unique constraint
- Timestamp

The wallet balance and its ledger entry must be updated in the same transaction. Clients cannot set the balance directly.

**Player streak**

- Player ID
- Current streak
- Last streak game date
- Update timestamp

**Daily bonus claim**

- Claim ID and player ID
- Game date
- Streak value used
- Coin amount granted
- Wallet transaction ID
- Unique constraint on `(playerId, gameDate)`

The current rule grants 100 coins on the first consecutive claim date and adds 25 coins for each consecutive day. On the first eligible claim, lock or atomically update the player's streak state, insert the claim and ledger entry, and update the wallet in one transaction. The unique claim constraint is the final safeguard against concurrent same-day claims.

The configured game timezone defines `gameDate`; the current global default is UTC until Player Profile owns user timezone preferences. If the last streak date is the preceding game day, increment the streak; if it is earlier, reset it to one; if it is the same day, return the existing claim without further changes. The calendar status query is read-only and reports this month's claimed dates and reward previews.

**Purchase operation**

- Operation ID and player ID
- Type, owned-monster ID and selected potion tier
- Snapshotted price, fixed healing amount and pricing-rule version
- Status, Collection operation ID and final HP result
- Idempotency key
- Timestamps and failure/compensation details

Because Economy & Progression and Collection & Team have separate stores, healing and upgrades require a durable orchestrated operation. A definitive failed monster update after debit must trigger a compensating wallet reversal or a safely retryable continuation. A timeout has an unknown outcome and must be resolved through idempotent retry/status lookup before any compensation.

A purchase debit and its ledger entry are atomic; a reversal uses a distinct transaction type and the same operation reference, with a unique `(player_id, transaction_type, operation_reference)` constraint. New and abandoned operations also persist `next_attempt_at`, `lease_until`, `recovery_attempts` and `last_error`; scheduled recovery claims due work with `FOR UPDATE SKIP LOCKED` and clears the schedule only after a completed or definitive result.

Economy stores paid level-up pricing state by `(player_id, owned_monster_id)`, with a non-negative count of successfully completed paid upgrades. Each upgrade operation snapshots the count, configured price and rule version, expected Collection level, idempotency key, status and resulting level. The first price defaults to 500 coins and increases by 150 coins for each prior successful paid upgrade on that same owned monster; both values are configurable. The counter increments in the same Economy transaction that marks the Collection-confirmed operation complete. A partial unique index permits at most one in-flight upgrade operation per player/owned-monster pair; failed or compensated operations do not advance the counter.

**Encounter settlement**

- Settlement ID and unique encounter ID.
- Player ID, processed completion event ID and request/contract fingerprint.
- Status and current step: pending, Collection applied, completed or permanently failed.
- Actual Collection consequence summary and stored operation reference.
- Final calculated rewards, pricing/reward-rule version and wallet transaction references.
- Retry, worker-claim/lease, failure metadata and timestamps.
- Stored result needed for duplicate completion handling.

**Economy outbox event**

- Event ID, type/version and aggregate/settlement ID.
- `EncounterSettlementCompletedV1` payload and publication state.
- Attempt count, next retry timestamp, creation and publication timestamps.
- Unique aggregate/event-type pair and a pending-publication index.

Collection consequences are confirmed and stored before Economy commits the single final wallet credit. Economy then updates wallet/ledger, marks settlement complete and inserts its final outbox event in one local transaction. This ordering allows duplicate-monster rewards to use Collection's actual idempotent acquisition result and avoids a wallet compensation if Collection permanently rejects the consequences.

### Encounter

**Encounter**

- Encounter ID and player ID
- Status: active, victory, defeat or flight
- Opponent snapshot and threshold
- Team snapshot and active-monster identifiers
- Current turn and state version
- Start, update and completion timestamps

**Encounter state**

- Encounter ID
- Mutable monster HP and active combatant state, in relational columns or JSONB
- State version

**Encounter action**

- Encounter ID and sequence number
- Player command ID
- Action type and payload
- Resulting state or state reference
- Timestamp
- Unique constraints on the encounter/sequence and encounter/command IDs

**Outbox event**

- Event ID and type
- Aggregate/encounter ID
- Payload and publication status
- Creation and publication timestamps

Each accepted action updates encounter state, appends its action record and, when the encounter ends, inserts the completion outbox event in one PostgreSQL transaction. State versions or row locks reject concurrent commands. This supports reconnection, action auditing and effectively-once settlement effects through at-least-once delivery plus idempotent consumers.

Snapshots preserve the team and opponent used in the encounter even if the player's roster or the catalog changes later.

### Encounter History

**Encounter history entry**

- History ID, encounter ID and player ID
- Completion timestamp
- Opponent and team snapshots
- Outcome
- Coins granted
- Acquired, upgraded, lost and knocked-down monster snapshots
- Unique constraint on `encounterId`
- Index on `(playerId, completedAt DESC)`

History entries are immutable and are created from `EncounterSettlementCompletedV1`, after final rewards and actual Collection consequences are known. The unique encounter constraint prevents duplicate entries from redelivered events. The processed-event record and history insert commit together before broker acknowledgment. JSONB is suitable for consequence and participant snapshots, while player ID, outcome and completion time remain queryable columns.

## Transaction and consistency rules

### Local invariants

Use PostgreSQL constraints and transactions for:

- Unique usernames and friend relationships.
- Team slot uniqueness and duplicate-monster prevention.
- Wallet balance and ledger updates.
- One daily claim per player and game day.
- Encounter action ordering and concurrent-command protection.
- One history entry and one settlement effect per operation.

### Cross-service workflows

Do not attempt distributed database transactions. Use persistent operation records, transactional outboxes, idempotent consumers and compensating actions.

`encounterId` is the encounter-settlement natural idempotency key. Purchase and initialization workflows have their own operation IDs. Consumers record processed event IDs and natural operation IDs so retries and duplicate messages are harmless; event ID alone is not sufficient when two events could represent the same business operation.

Encounter writes its terminal state and `EncounterCompletedV1` outbox record atomically. Economy then resumes/creates settlement, obtains Collection's actual idempotent consequence result, commits final wallet/ledger changes and its `EncounterSettlementCompletedV1` outbox record together, and History consumes that final event. Each step is local and durable. At-least-once transport plus these constraints produces effectively-once business effects, not exactly-once message delivery.

The complete operation states and failure/recovery rules are normative in `../workflows/workflows.md`.

### Progress integrity

Only domain commands can change progress. There must be no generic public API for assigning HP, coins, levels, monsters or encounter outcomes. All progress survives service restarts because PostgreSQL, not an in-memory cache, is authoritative.

## Redis policy

Redis is not required for the initial implementation. Add it only after measurements show a need.

Suitable uses:

- `encounter:{encounterId}`: cached active encounter state with a version.
- `catalog:*`: cached global species and ability definitions.
- Other read-only caches where stale performance data does not affect correctness.

For active encounters, use a database-first flow:

1. Validate and commit the action and new state to PostgreSQL.
2. Update or invalidate the versioned Redis copy.
3. On a cache miss or version mismatch, reload from PostgreSQL.
4. Treat Redis TTL only as an eviction policy, never as a game rule.

Do not use Redis as the sole store for encounters, wallets, purchases, daily claims, streaks, rosters, teams, friendships, knockdown status or history. Do not rely on ordinary Redis pub/sub for durable encounter-completion events.

## ORM recommendation

Traditional Panache is the default because the game's turn-based workload values simple transactions and maintainability more than very high concurrent I/O. Reactive Panache does not make individual queries faster; it improves thread utilization while waiting for I/O.

Reactive Panache can be adopted service by service when endpoints, database access and other I/O are reactive end-to-end. It is not an additional cache or storage layer. The initial implementation does not need both ORM styles in one service.

## Final architecture choice

1. PostgreSQL for every authoritative domain model.
2. Blocking Panache initially, with reactive Panache as a deliberate per-service alternative.
3. JSONB for encounter and history snapshots where appropriate.
4. Database constraints and transactions for local invariants.
5. Outbox-based, idempotent workflows for cross-service settlement.
6. No Redis initially; introduce it later only as a reconstructible cache.
