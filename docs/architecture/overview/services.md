# Monster Tamers — Service Architecture

## Scope and decisions

This architecture covers the complete normative backlog in `docs/User_Stories.md` (`US-01` through `US-35`).

The backend is divided into **six application domain services**, exposed through an API gateway and consumed by a browser application. Keycloak is the external identity/authorization server. These are business-capability and bounded-context boundaries, not one-service-per-table boundaries. Strategic DDD applies throughout, while tactical DDD is concentrated in the most complex contexts as specified in `../backend/domain-model.md`.

The internal package rules are defined in `../backend/clean-architecture.md`, canonical names in `../backend/conventions.md`, edge behavior in `../edge/edge.md`, and reliable cross-service execution in `../workflows/workflows.md`.

1. Player Profile
2. Monster Catalog
3. Collection & Team
4. Encounter
5. Economy & Progression
6. Encounter History

Collection and Team are deliberately merged so team validation and roster changes share one consistency boundary. Economy & Progression owns both coin balances and login-streak-based daily bonuses. Player Profile owns friend management; a separate social service is not needed.

## System overview

```text
Browser UI
    |
API Gateway / Game BFF
    |
    +-- Keycloak (accounts, OIDC)
    +-- Player Profile (profile, avatars, friends)
    +-- Monster Catalog
    +-- Collection & Team
    +-- Encounter
    +-- Economy & Progression (wallet, purchases, rewards, streaks)
    +-- Encounter History
    |
PostgreSQL + domain events + optional Redis cache
```

The Game Backend-for-Frontend (BFF) composes data for screens such as the initial game load and preparation phase. It does not own business state, duplicate service rules, perform hidden mutations through safe `GET` requests or orchestrate domain commands. Traefik owns transport/routing, NGINX owns static frontend delivery and the BFF owns only screen-oriented query composition; the complete separation is defined in `../edge/edge.md`.

## Domain services

### Keycloak identity boundary

Keycloak owns accounts, unique usernames/emails, credentials, SSO sessions, TOTP, social identity brokering, OAuth/OIDC clients and signing keys. It issues user tokens and audience/scope-restricted service-client tokens.

**Stories:** US-01, US-02, US-05 and US-07.

The complete Keycloak/OIDC flows and external-provider configuration are in `../authentication/authentication.md`.

### 1. Player Profile

**Responsibilities**

- Store and update player name, avatar and IANA timezone.
- Project the player's verified Keycloak `preferred_username` locally on player write activity so initialized players (`initialized = true`) are discoverable in US-33 friend search without calling the Keycloak Admin API.
- Track whether first-time game initialization has completed.
- Coordinate initial profile, collection and wallet setup.
- Manage the player's friends and friend list.

**Stories:** US-04, US-33 and US-34; supports US-08 and US-09.

US-33 and US-34 cover searching initialized players (`initialized = true`) by their locally projected Keycloak username, sending friend requests to initialized targets, idempotent recipient acceptance, decline/cancel, active-friend removal, separated friends/pending overviews, and strict participant/role authorization. Uninitialized accounts are intentionally not found in search—first-time profile/game initialization is the player's first required action, avoiding any coupling between Player Profile and Keycloak/auth; detailed service contracts live in `../backend/player-profile.md`.

### 2. Monster Catalog

**Responsibilities**

- Provide every monster species, including those not owned by the player.
- Expose images, names, types, base statistics and abilities.
- Supply reference data for starter selection, collection views and encounter generation.

**Stories:** US-11, catalog portion of US-12, US-16; supports US-09 and US-20.

The catalog contains global game definitions, not player-owned monster instances.

### 3. Collection & Team

**Responsibilities**

- Grant starter monsters exactly once.
- Store and query player-owned monsters, levels, HP and status.
- Apply monster acquisition, level increases, healing (including reviving knocked-down monsters), deletion and knockdown (for `0 HP` defeats and flight penalties when the player has 3 or fewer monsters).
- Create and edit the current team.
- Validate team ownership, size, uniqueness and monster health.
- Validate the active team when an encounter starts.

**Stories:** US-08, US-09, US-10, collection portion of US-12, US-13, US-14, US-15, US-17, US-18, US-19 and US-25.

Merging Collection and Team allows operations such as replacing a monster or validating a team to use one transaction and one ownership boundary. Clients do not need to coordinate separate collection and team calls.

### 4. Encounter

**Responsibilities**

- Generate exactly one random opponent for a valid team.
- Calculate opponent levels from the team's harmonic-mean level plus the configured threshold.
- Start encounters and snapshot the selected opponent and team.
- Process attacks, monster switches and flight according to turn rules.
- Determine victory, defeat or flight and produce the immediate result.
- Persist every accepted action so interrupted encounters can resume safely.
- Initiate exactly one settlement workflow when an encounter ends.

**Stories:** US-20, US-21, US-22, US-23 (*Visualizzare i dettagli del risultato di un incontro* — immediate battle outcome), US-25 (*Gestire la perdita o il knockdown dei mostri sconfitti* — chronological KO ordering), US-26 (*Abbandonare un incontro* — flight penalty zeroing penalized HP), US-27 and US-31.

Encounter owns battle rules and state (validating active teams via `collection-team`'s `POST /internal/v1/collection/teams/validate` with its `encounter` Keycloak `client_credentials` token), returning the immediate battle outcome (`VICTORY`, `DEFEAT` or `FLIGHT`, turns, threshold, end-of-battle HP and `settlementQueued: true`). It does not directly edit wallet balances or history tables; consolidated rewards (including `walletTransactionId`) and Collection consequences (including `upgradedMonster.previousLevel`) for `US-23` are exposed asynchronously through Economy & Progression (`GET /api/v1/economy/settlements/{encounterId}`) and Encounter History (`GET /api/v1/history/encounters/{encounterId}`).

### 5. Economy & Progression

**Responsibilities**

- Own coin balances and the transaction ledger.
- Grant daily login bonuses and prevent same-day double redemption.
- Maintain login streaks and calculate streak-based bonus amounts.
- Configure potion price/healing rules and orchestrate healing purchases.
- Configure per-owned-monster paid level-up prices and orchestrate purchases.
- Calculate victory rewards and duplicate-monster bonus coins.
- Orchestrate encounter reward settlement with Collection & Team and expose read-only settlement status (`GET /api/v1/economy/settlements/{encounterId}`) so clients can observe pending versus consolidated rewards and consequences.

**Stories:** US-06, US-14, US-15, US-23 (asynchronous settlement status, rewards and Collection consequences) and US-24.

#### Daily bonus and streak rules

- An explicit bonus claim creates one claim record and credits the wallet; login alone does not claim.
- If the previous eligible claim was on the preceding game day, the streak increases by one.
- If the previous eligible claim was earlier, the streak resets to one.
- A repeated claim on the same day with a new `Idempotency-Key` returns the existing result with `alreadyClaimed = true` without changing the balance or streak (reusing an `Idempotency-Key` across different `gameDate`s returns `409 IDEMPOTENCY_KEY_REUSED`).
- Reward amounts are configurable (`economy.daily-bonus.base-reward-coins`, default `100`; `economy.daily-bonus.consecutive-day-increment-coins`, default `25`). Day one grants the base reward; each additional consecutive day adds the increment to that day's reward.
- Economy currently uses one global game timezone (`ECONOMY_GAME_TIMEZONE`, default `UTC`); Player Profile already persists each player's validated IANA `timezone` preference for future per-player timezone integration.

Claim recording, streak updating, ledger insertion and balance updating must be atomic and idempotent.

#### Encounter rewards

- The implemented US-24 base reward is `ceil(opponentMaxHp × coinsPerOpponentMaxHp × (100 + thresholdIncrementPercent × threshold) / 100)`.
- Defaults are `coinsPerOpponentMaxHp = 1` and `thresholdIncrementPercent = 25`; the duplicate bonus defaults to `ceil(baseReward × 50 / 100)` and applies only when Collection reports `DUPLICATE_BONUS_ELIGIBLE`.
- Economy snapshots the configured rule and version in each settlement. Defeat and flight grant no coins.
- Durable workers recover interrupted purchases and settlements with leases and bounded exponential backoff; an uncertain remote result is retried idempotently, never compensated as a proven failure.

### 6. Encounter History

**Responsibilities**

- Consume `EncounterSettlementCompletedV1` after rewards and Collection consequences are complete.
- Record each fully settled encounter with exactly one immutable history entry per `encounterId`.
- Store immutable snapshots of the opponent, team, result, final rewards and actual monster consequences.
- Return a player's history in reverse chronological order.
- Return details only for encounters owned by the requesting player.

**Stories:** US-23 (immutable consolidated final result projection), US-28, US-29 and US-30.

History is a read-optimized projection of fully settled encounters, not the source of truth for an encounter still in progress or a settlement still pending. It does not require rich tactical DDD; its primary concerns are idempotency, immutability and ownership-aware queries.

## Cross-cutting concerns

### Authentication and ownership

The gateway and domain services validate JWTs. Services derive the player identity from the verified token rather than trusting a client-supplied player ID. Collection & Team, Encounter, Economy & Progression, History and Player Profile must enforce ownership on every protected operation.

US-05 and US-32 are therefore cross-cutting requirements, not reasons to create a separate security or progress service.

### Game-state loading

For US-03, the Game BFF retrieves and combines:

- Player Profile: profile and initialization state.
- Collection & Team: monsters and active team.
- Economy & Progression: balance and streak status.
- Encounter: any resumable active encounter.
- Encounter History: recent completed encounters when required by the screen.

Each item remains owned by its domain service; there is no central progress database containing duplicate copies.

### Commands and events

Synchronous APIs are appropriate for queries and player commands that need an immediate result. Versioned integration events are appropriate for encounter settlement and history recording; internal domain events do not automatically become public contracts.

Every mutating workflow needs an idempotency key, natural operation key or equivalent command ID. In particular, `encounterId` must prevent duplicate settlement, rewards, monster losses and history entries, while `commandId` prevents duplicate encounter actions. Repeating the same request returns its stored result; reusing a key with a different request fingerprint is a conflict.

## Critical workflows

The complete state, crash, retry and compensation behavior for these workflows is specified in `../workflows/workflows.md`.

### First-time initialization

1. Keycloak creates the account during hosted registration; gameplay initialization remains a separate operation.
2. On first game initialization, Player Profile creates or resumes a durable initialization operation and checks its initialization state.
3. Collection & Team grants the selected starter or initial set at level 1 and full HP through an idempotent initialization command.
4. Player Profile records starter completion.
5. Economy & Progression initializes the wallet and streak state through an idempotent initialization command.
6. Player Profile records Economy completion and then marks initialization complete.

The workflow uses forward recovery without granting starters or wallets twice. A timeout has an unknown outcome and is resolved by retrying the same operation ID rather than assuming failure.

### Healing and level upgrades

Healing purchases follow the healing-specific flow below. Paid level upgrades use the same purchase principles but charge a configured price based on Economy's count of successful paid upgrades for that owned-monster ID: 500 coins initially and +150 coins per prior successful paid upgrade, with both values configurable. Encounter-earned level increases do not change this count. A read-only Economy quote combines Collection's current authoritative level/eligibility with Economy's next configured price. The purchase request includes the quote's successful-upgrade count as a stale-quote precondition; Economy computes the price itself.

1. Economy & Progression creates or loads a persistent purchase operation from the authenticated player, idempotency key, monster ID and potion tier. It snapshots the configured price, fixed heal amount and rule version.
2. Economy calls Collection's prevalidation endpoint with a Keycloak client-credentials token for audience `collection-team-internal` and scope `collection:read`. Collection verifies ownership and current eligibility; this check is advisory.
3. Economy locks the wallet, rechecks funds, debits the full configured price, records the signed ledger entry and marks the operation `DEBITED` in one local transaction.
4. Economy calls Collection's heal-apply endpoint using scope `collection:write` and the durable purchase operation ID as Collection's idempotency key. Collection rechecks ownership/eligibility and applies the capped fixed heal atomically with its operation record.
5. Economy stores Collection's result and marks the operation complete, returning the actual HP restored and the post-debit wallet balance.

For level upgrades, Economy snapshots the per-monster price/count and Collection's current level in a durable operation, debits the wallet and ledger atomically, then calls Collection's narrowly authorized upgrade command using the durable operation ID and expected current level. Collection alone validates eligibility (including knocked-down/max-level state), increments the level and updates stats/HP. Economy advances that monster's successful paid-upgrade count only when Collection confirms the idempotent operation result. A single upgrade per owned monster may be in flight at a time; retries use the original operation and price.

A definitive post-debit rejection triggers a compensating wallet reversal. A timeout is not definitive: the same Collection operation must be retried until its actual outcome is known. Compensation after a timeout could otherwise reverse coins for a monster change that did commit.

### Encounter completion and settlement

1. Encounter commits the final state, accepted action and `EncounterCompletedV1` outbox record in one local transaction.
2. Economy & Progression creates or resumes the unique `EncounterSettlement` for the encounter.
3. Economy invokes Collection & Team with an operation reference derived from `encounterId`.
4. Collection & Team atomically applies acquisition, level upgrades, HP persistence, deletion or knockdown and stores the idempotent operation plus its actual consequence summary.
5. Economy stores that summary, calculates the final reward including any duplicate-monster bonus, credits the wallet and writes the final settlement outbox record in one local transaction.
6. Economy publishes `EncounterSettlementCompletedV1` containing final rewards and actual consequences.
7. Encounter History consumes the final settlement event and stores exactly one immutable result per encounter.

Collection consequences are confirmed before the single final wallet credit so duplicate-monster rewards are based on the actual acquisition result rather than a racy roster preview. Settlement consumers use both event IDs and natural operation keys such as `encounterId`; reconnects, redelivery or publisher retries must not apply consequences twice.

## Services intentionally not introduced

- No separate Team service: it is merged with Collection.
- No separate Social service: US-33 and US-34 belong to Player Profile.
- No separate Reward service: Economy & Progression owns reward calculation and settlement.
- No Inventory or Shop service: potions and upgrades apply immediately.
- No Rest service: knockdown has no automatic timeout, and Collection & Team owns knockdown status and potion-based HP restoration.
