# Monster Tamers — Service Architecture

## Scope and decisions

This architecture covers all user stories with acceptance criteria in `docs/User_Stories.md` (US-01 through US-27, including US-05b and US-13b, plus US-30). US-28, friend management, is also included by request even though its acceptance criteria are not yet defined. US-29, challenging a friend, remains outside the current scope.

The backend is divided into **seven domain services**, exposed through an API gateway and consumed by a browser application:

1. Identity & Access
2. Player Profile
3. Monster Catalog
4. Collection & Team
5. Encounter
6. Economy & Progression
7. Encounter History

Collection and Team are deliberately merged so team validation and roster changes share one consistency boundary. Economy & Progression owns both coin balances and login-streak-based daily bonuses. Player Profile owns friend management; a separate social service is not needed.

## System overview

```text
Browser UI
    |
API Gateway / Game BFF
    |
    +-- Identity & Access
    +-- Player Profile (profile, faction, friends)
    +-- Monster Catalog
    +-- Collection & Team
    +-- Encounter
    +-- Economy & Progression (wallet, purchases, rewards, streaks)
    +-- Encounter History
    |
PostgreSQL + domain events + optional Redis cache
```

The Game Backend-for-Frontend (BFF) composes data for screens such as the initial game load and preparation phase. It does not own business state or duplicate service rules.

## Domain services

### 1. Identity & Access

**Responsibilities**

- Register accounts and enforce username uniqueness.
- Validate credentials and securely hash passwords.
- Authenticate players and issue JWT bearer access tokens.
- Support authentication and input-protection requirements.

**Stories:** US-01, US-02, US-05.

**Owns:** accounts, usernames and password hashes. It does not own gameplay progress.

### 2. Player Profile

**Responsibilities**

- Store and update player name and avatar.
- Associate a valid faction with the player.
- Track whether first-time game initialization has completed.
- Coordinate initial profile, collection and wallet setup.
- Manage the player's friends and friend list.

**Stories:** US-04, US-08, US-28; supports US-06 and US-07.

US-28 currently has no acceptance criteria, so friend-request, acceptance, removal and blocking rules must be defined before those workflows are implemented. The service boundary and data ownership can nevertheless be established now.

### 3. Monster Catalog

**Responsibilities**

- Provide every monster species, including those not owned by the player.
- Expose images, names, types, base statistics and abilities.
- Supply reference data for starter selection, collection views and encounter generation.

**Stories:** US-10, catalog portion of US-11; supports US-07 and US-17.

The catalog contains global game definitions, not player-owned monster instances.

### 4. Collection & Team

**Responsibilities**

- Grant starter monsters exactly once.
- Store and query player-owned monsters, levels, HP and status.
- Apply monster acquisition, level increases, healing, deletion and knockdown.
- Recover knocked-down monsters after their rest period.
- Create and edit the current team.
- Validate team ownership, size, uniqueness and monster health.
- Validate the active team when an encounter starts.

**Stories:** US-06, US-07, US-09, collection portion of US-11, US-12, US-13, US-13b, US-14, US-15, US-16 and US-22.

Merging Collection and Team allows operations such as replacing a monster or validating a team to use one transaction and one ownership boundary. Clients do not need to coordinate separate collection and team calls.

### 5. Encounter

**Responsibilities**

- Generate exactly three random opponents for a valid team.
- Calculate opponent levels from the team's harmonic-mean level plus the configured threshold.
- Start encounters and snapshot the selected opponent and team.
- Process attacks, monster switches and flight according to turn rules.
- Determine victory, defeat or flight and produce the immediate result.
- Persist every accepted action so interrupted encounters can resume safely.
- Initiate exactly one settlement workflow when an encounter ends.

**Stories:** US-17, US-18, US-19, US-20, US-23, US-24 and the interrupted-encounter portion of US-27.

Encounter owns battle rules and state. It does not directly edit wallet balances or history tables.

### 6. Economy & Progression

**Responsibilities**

- Own coin balances and the transaction ledger.
- Grant daily login bonuses and prevent same-day double redemption.
- Maintain login streaks and calculate streak-based bonus amounts.
- Price and orchestrate potion purchases and level upgrades.
- Calculate victory rewards and duplicate-monster bonus coins.
- Orchestrate encounter reward settlement with Collection & Team.

**Stories:** US-05b, US-13, US-13b and US-21.

#### Daily bonus and streak rules

- The first eligible login or explicit bonus claim of a game day creates one claim record and credits the wallet.
- If the previous eligible claim was on the preceding game day, the streak increases by one.
- If the previous eligible claim was earlier, the streak resets to one.
- A repeated login or claim on the same day returns the existing result without changing the balance or streak.
- The streak determines the bonus according to configurable game rules; exact amounts and tiers are not hard-coded into the service contract.
- A single configured game timezone determines day boundaries.

Claim recording, streak updating, ledger insertion and balance updating must be atomic and idempotent.

### 7. Encounter History

**Responsibilities**

- Record each completed encounter exactly once.
- Store immutable snapshots of the opponent, team, result, rewards and monster consequences.
- Return a player's history in reverse chronological order.
- Return details only for encounters owned by the requesting player.

**Stories:** US-25 and US-26.

History is a read-optimized record of completed encounters, not the source of truth for an encounter still in progress.

## Cross-cutting concerns

### Authentication and ownership

The gateway and domain services validate JWTs. Services derive the player identity from the verified token rather than trusting a client-supplied player ID. Collection & Team, Encounter, Economy & Progression, History and Player Profile must enforce ownership on every protected operation.

US-05 and US-27 are therefore cross-cutting requirements, not reasons to create a separate security or progress service.

### Game-state loading

For US-03, the Game BFF retrieves and combines:

- Player Profile: profile and initialization state.
- Collection & Team: monsters and active team.
- Economy & Progression: balance and streak status.
- Encounter: any resumable active encounter.
- Encounter History: recent completed encounters when required by the screen.

Each item remains owned by its domain service; there is no central progress database containing duplicate copies.

### Commands and events

Synchronous APIs are appropriate for queries and player commands that need an immediate result. Domain events are appropriate for encounter settlement and history recording.

Every mutating workflow needs an idempotency key. In particular, `encounterId` must prevent duplicate encounter completion, rewards, monster losses and history entries.

## Critical workflows

### First-time initialization

1. Identity & Access creates the account.
2. On first game initialization, Player Profile checks its initialization state.
3. Collection & Team grants the selected starter or initial set at level 1 and full HP.
4. Economy & Progression initializes the wallet and streak state.
5. Player Profile marks initialization complete.

The workflow must be retryable without granting starters or wallets twice.

### Healing and level upgrades

1. Economy & Progression validates the operation, price and balance.
2. Collection & Team validates ownership and monster eligibility.
3. Economy & Progression debits coins and records the transaction.
4. Collection & Team applies healing or the level increase.
5. The operation returns the updated balance and monster.

A persistent operation record, idempotency and compensation are required because coins and monsters have different service owners. A failure must not silently leave a completed purchase partially applied.

### Encounter completion

1. Encounter commits the final state and emits one completion event through its outbox.
2. Economy & Progression calculates and grants any coin reward.
3. Collection & Team applies acquisition, level upgrades, HP persistence, deletion or knockdown.
4. Encounter History stores the immutable result once.

Settlement consumers use `encounterId` and operation-specific idempotency keys. A reconnect or redelivery must not apply consequences twice.

## Services intentionally not introduced

- No separate Team service: it is merged with Collection.
- No separate Social service: US-28 belongs to Player Profile.
- No separate Reward service: Economy & Progression owns reward calculation and settlement.
- No Inventory or Shop service: potions and upgrades apply immediately.
- No Rest service: Collection & Team owns knockdown timestamps and recovery.
- No friend-challenge or matchmaking service: US-29 is outside the current scope.
