# Player Profile Service

## Overview

The **Player Profile** service (`backend/services/player-profile`, Maven artifact `player-profile-service`, Kotlin package `it.uni.monstertamer.profile`, PostgreSQL schema `player_profile`) is the authoritative owner of:

1. **Player profile identity and preferences (`PlayerProfile`)**: player-facing `displayName`, locally projected Keycloak `username` (synced from verified JWT `preferred_username` claims on player write activity), selected `avatar`, validated IANA `timezone` preference (default `UTC`), optimistic `version`, and `initialized` state (`US-04`, `US-05`, `US-32`).
2. **Configurable avatar catalog & static assets (`AvatarOption`)**: Flyway-seeded active avatars served via `GET /api/v1/players/avatars` with public resolved `imageUrl`s pointing to service-owned PNG assets (`GET /api/v1/players/assets/avatars/{fileName}`).
3. **Durable first-time game initialization (`GameInitialization`)**: forward-recoverable, `Idempotency-Key`-protected orchestration coordinating starter grants in `collection-team-service` and persisted wallet initialization in `economy-progression-service`, backed by fencing-token leases, deferred atomic profile updates, and a scheduled background recovery runner (`US-08`, `US-09`).
4. **Friend management (`Friendship`)**: initialized-player discovery by locally projected Keycloak `username` with exact `totalCount` (intentionally omitting uninitialized accounts so zero Keycloak coupling is needed), friend request sending, idempotent recipient acceptance, decline/cancellation, friend-list overview, friend removal, and strict participant/role authorization (`US-33`, `US-34`).

`player-profile-service` never stores credentials, owned monsters, teams, coin balances, or battle state, and never calls the Keycloak Admin API. Cross-service calls use typed Quarkus REST clients strictly behind application outbound ports with a single confidential Keycloak service client (`client_id=player-profile`) requesting target-specific optional scopes for strict per-token audience isolation:

- `CollectionStarterGateway`: default `@OidcClientFilter` (`client_id=player-profile`, `scope=collection:write` -> `audience=collection-team-internal`) -> `POST /internal/v1/collection/starters`.
- `EconomyWalletGateway`: `@OidcClientFilter("economy-progression")` (`client_id=player-profile`, `scope=economy:write` -> `audience=economy-progression-internal`) -> `POST /internal/v1/economy/wallets/initialize`.

## Package Structure (Clean Architecture)

```text
it.uni.monstertamer.profile/
├── domain/
│   ├── exception/DomainExceptions.kt                # DomainValidationException, DomainRuleException, DomainConflictException, DomainOwnershipException
│   └── model/
│       ├── Friendship.kt                            # CanonicalPlayerPair (unsigned UUID order), Friendship aggregate & idempotent recipient accept
│       ├── GameInitialization.kt                    # InitializationStatus state machine, RequestedProfilePatch, GrantedStarterSnapshot, fencing-token leases
│       ├── PatchValue.kt                            # Absent vs Present<T> for explicit PATCH null semantics
│       ├── PlayerProfile.kt                         # PlayerProfile aggregate root and initialization invariants
│       └── ProfileReferenceModels.kt                # AvatarOption, DisplayName, PlayerTimezone
├── application/
│   ├── command/ProfileCommands.kt                   # UpdateMyProfileCommand, InitializeGameCommand, friend lifecycle commands
│   ├── exception/ApplicationExceptions.kt           # OwnershipViolationException, IdempotencyKeyReusedException, ProfileVersionConflictException, upstream errors
│   ├── port/outbound/OutboundPorts.kt               # Repositories, PlayerLockPort, CollectionStarterGateway, EconomyWalletGateway, ClockPort, ProfilePolicySettings
│   ├── query/ProfileQueries.kt                      # Profile, initialization status, search, and friendship queries
│   ├── result/ProfileResults.kt                     # PlayerProfileResult, PublicPlayerSummary, InitializeGameResult, FriendsOverviewResult
│   └── usecase/
│       ├── ApplicationSupport.kt                    # TransactionRunner (REQUIRES_NEW) & ProfileViewAssembler
│       ├── FriendshipUseCases.kt                    # List, Get, Send, Accept (idempotent), Decline, Cancel, Remove friend use cases
│       ├── InitializeGameUseCase.kt                 # Durable PENDING -> STARTER_GRANTED -> WALLET_INITIALIZED -> COMPLETED orchestrator with fencing tokens
│       ├── ProfileQueryUseCases.kt                  # ListAvatars, GetMyProfile, GetInitializationStatus, SearchPlayers (projected Keycloak username + exact totalCount)
│       ├── RecoverGameInitializationsUseCase.kt     # Scheduled forward-recovery runner for abandoned initializations
│       └── UpdateMyProfileUseCase.kt                # Partial profile update with optimistic version & reference checks
├── adapter/
│   ├── inbound/
│   │   ├── rest/
│   │   │   ├── FriendsResource.kt                   # /api/v1/friends/** (@RequireGameAccess)
│   │   │   ├── PlayerProfileOpenApiApplication.kt   # OpenAPI 3.1 metadata, bearerAuth scheme, ProblemDetails schema
│   │   │   ├── PlayerProfileResource.kt             # /api/v1/players/** (@RequireGameAccess)
│   │   │   ├── ProfileAssetResource.kt              # /api/v1/players/assets/avatars/{fileName} (@PermitAll + immutable cache)
│   │   │   ├── dto/ProfileDtos.kt                   # Request/response DTOs with @JsonIgnore/@Schema(hidden=true) PATCH presence tracking
│   │   │   ├── error/
│   │   │   │   ├── ApplicationExceptionMappers.kt   # Centralized RFC 9457 application/problem+json mappers (incl. Jackson unrecognized/mismatched input)
│   │   │   │   ├── CorrelationIdFilter.kt           # @PreMatching X-Correlation-ID propagation + Cache-Control: no-store (preserves static asset Cache-Control)
│   │   │   │   └── ProblemResponses.kt
│   │   │   └── mapper/ProfileRestMapper.kt
│   │   └── scheduling/
│   │       └── GameInitializationRecoveryScheduler.kt # @Scheduled(SKIP) poller resuming due initializations without a user JWT
│   └── outbound/
│       ├── client/
│       │   ├── CollectionStarterRestClient.kt       # @OidcClientFilter -> POST /internal/v1/collection/starters
│       │   ├── EconomyWalletRestClient.kt           # @OidcClientFilter("economy-progression") -> POST /internal/v1/economy/wallets/initialize
│       │   ├── RestCollectionStarterGateway.kt      # Bounded retry on 5xx/transport, fail-fast on 422/409/OIDC errors
│       │   └── RestEconomyWalletGateway.kt          # Bounded retry on 5xx/transport, fail-fast on 409/422
│       ├── persistence/
│       │   ├── entity/ProfileJpaEntities.kt         # Avatar, PlayerProfile, GameInitialization, Friendship JPA entities
│       │   ├── mapper/ProfilePersistenceMapper.kt   # Domain <-> JPA + JSONB starter & requested-profile serialization
│       │   └── repository/
│       │       ├── JpaProfileRepositories.kt        # EntityManager repositories + FOR UPDATE SKIP LOCKED recovery claiming
│       │       └── PostgresPlayerLockAdapter.kt     # Two-namespace pg_advisory_xact_lock (player / canonical pair)
│       └── time/SystemClockAdapter.kt               # Microsecond-truncated UTC clock matching PostgreSQL TIMESTAMPTZ precision
└── config/
    ├── ProfileAssetsConfiguration.kt              # profile.assets.base-url config mapping
    └── ProfileConfiguration.kt                      # Validated policy settings and UTC Clock producer
```

Dependencies strictly point inward and are verified at build time by `PlayerProfileArchitectureTest` (ArchUnit):

- `domain` depends exclusively on the Kotlin/Java standard library (zero Quarkus, Jakarta, Hibernate, Jackson, or MicroProfile imports).
- `application` depends only on `domain`, outbound ports, CDI `@ApplicationScoped`, and JTA `@Transactional`.
- `adapter/inbound/rest` never depends on `adapter/outbound`.
- `adapter/outbound` never depends on `adapter/inbound`.
- No package imports any other domain service or BFF module.

## Design Choices & Invariants

### 1. Safe Read-Only Queries & Explicit PATCH Semantics (`US-04`)

- `GET /api/v1/players/me`, `GET /api/v1/players/me/initialization`, `GET /api/v1/players/search`, and `GET /api/v1/friends` never insert or mutate database rows. For a newly registered Keycloak account that has not yet edited their profile or initialized gameplay, `GET /api/v1/players/me` returns a deterministic uninitialized projection (`username` synced from verified `preferred_username`, `displayName = null`, `avatar = null`, `timezone = "UTC"`, `initialized = false`, `initializationStatus = "NOT_STARTED"`, `version = 0`).
- Every `AvatarOptionResponse` (in `/api/v1/players/avatars`, `/api/v1/players/me`, `/api/v1/players/search`, and `/api/v1/friends`) resolves `imageUrl` from `imageKey` against `profile.assets.base-url` (default `${KEYCLOAK_PUBLIC_URL:https://localhost:8443}/api/v1/players/assets`, overridable via `PROFILE_ASSETS_BASE_URL`). `ProfileAssetResource` (`@PermitAll`) serves real PNG files (`profile-assets/avatars/*.png`) with strict filename validation (`^[a-z0-9-]+\\.(?:png|svg|webp)$` blocking path traversal), `Cache-Control: public, max-age=31536000, immutable`, and a matching `CorrelationIdFilter` exemption so `no-store` never overrides immutable asset caching.
- `PATCH /api/v1/players/me` distinguishes **field absence** from **explicit `null`** via `PatchValue<T>` (`Absent` vs `Present`), tracking field presence internally (`@JsonIgnore` + `@Schema(hidden = true)`) so the published OpenAPI schema exposes only `displayName`, `avatarId`, `timezone`, and `expectedVersion`:
  - `displayName`: trimmed, `3..32` characters, starts/ends with Unicode letter or digit (`\p{L}\p{N}`), allows Unicode letters/digits plus ` ._'-` without consecutive spaces (supporting accented names such as `Nicolò`, `Élodie`, `José`, while blocking HTML/script/control characters). Explicit `null` or invalid values return `400 VALIDATION_FAILED`, leaving prior state unchanged (`US-04` Case 2).
  - `avatarId`: omitted leaves the current avatar unchanged; explicit `null` clears the avatar; a valid UUID must match an active seeded row in `player_profile.avatars` (`422 INVALID_AVATAR` otherwise).
  - `timezone`: validated against `java.time.ZoneId.of(...)` (defaults to `UTC`), preparing per-player timezone support for future Economy integration.
  - `expectedVersion`: optional optimistic concurrency check (`409 PROFILE_VERSION_CONFLICT` on stale updates).
- `quarkus.jackson.fail-on-unknown-properties=true` plus dedicated `@Priority(Priorities.USER - 100)` `UnrecognizedPropertyExceptionMapper` and `MismatchedInputExceptionMapper` reject spoofed or internal fields (e.g., `initialized: true`, `playerId`, or `displayNamePresent`) with RFC 9457 `400 MALFORMED_REQUEST`.

### 2. Durable, Forward-Recoverable Game Initialization (`US-08`, `US-09`)

`POST /api/v1/players/me/initialization` requires `Idempotency-Key` and drives an explicit durable state machine in `player_profile.game_initializations`:

```text
PENDING -> STARTER_GRANTED -> WALLET_INITIALIZED -> COMPLETED
PENDING -> FAILED (permanent rejection only, e.g., 422 UNKNOWN_SPECIES)
```

- **Deferred atomic profile persistence**: optional `displayName`, `avatarId`, and `timezone` supplied in `POST /api/v1/players/me/initialization` are validated upfront (including active avatar catalog membership), stored durably in `game_initializations.requested_profile_json`, and applied to `player_profiles` **only inside the final completion transaction**. If Collection permanently rejects the request (for example `422 UNKNOWN_SPECIES`), `player_profiles` remains untouched, so the player can retry with a valid species and updated profile options.
- **Zero DB locks held during remote calls**: narrow local transactions (`TransactionRunner` with `@Transactional(REQUIRES_NEW)`) acquire `pg_advisory_xact_lock` on `player:<playerId>`, commit each step or lease update, and release JDBC connections before invoking remote HTTP clients.
- **Fencing-token lease safety**: starting or reclaiming an operation mints a fresh `lease_token` UUID alongside `lease_until`. Every state transition and failure update checks `lease_token` under the player lock:
  - If a stale attempt wakes up after lease expiry and another attempt has already reached `COMPLETED`, it returns the completed replay cleanly instead of failing with a conflict.
  - If a newer attempt actively holds a different `lease_token`, the stale attempt cannot clear the newer lease, increment its attempt counter, or corrupt its state (`409 INITIALIZATION_IN_PROGRESS` on write attempts; no DB mutation on stale failure).
- **Step 1 (`PENDING` -> `STARTER_GRANTED`)**: calls `collection-team-service` `POST /internal/v1/collection/starters` using `@OidcClientFilter` (`client_id=player-profile`, `audience=collection-team-internal`, `scope=collection:write`) and passes the durable initialization `operationId` as Collection's `Idempotency-Key`. On timeout/5xx/OIDC failure, the operation stays `PENDING`, increments `attemptCount`, schedules `next_attempt_at` with bounded exponential backoff, clears its lease, and returns `503 COLLECTION_UNAVAILABLE`—never compensating or deleting starters.
- **Step 2 (`STARTER_GRANTED` -> `WALLET_INITIALIZED`)**: calls `economy-progression-service` `POST /internal/v1/economy/wallets/initialize` using `@OidcClientFilter("economy-progression")` (`client_id=player-profile`, `scope=economy:write` -> `audience=economy-progression-internal`) with the initialization `operationId` as `Idempotency-Key`. Economy authoritatively persists the `economy_progression.wallets` row (zero balance if new, preserving any existing balance) and records the idempotent operation in `economy_progression.wallet_initialization_operations`. If Economy is temporarily unavailable, the operation stays at `STARTER_GRANTED` and returns `503 ECONOMY_UNAVAILABLE`; retrying skips Collection completely and resumes directly at Economy.
- **Step 3 (`WALLET_INITIALIZED` -> `COMPLETED`)**: atomically applies `requested_profile_json` (when present), sets `player_profiles.initialized = true` (`initialized_at = now`), and marks `game_initializations.status = COMPLETED` in one PostgreSQL transaction.
- **Scheduled background recovery (`GameInitializationRecoveryScheduler`)**: because both downstream commands authenticate with OAuth 2.0 `client_credentials` rather than a user JWT, a periodic `@Scheduled(concurrentExecution = SKIP)` worker claims due expired/backed-off operations using `FOR UPDATE SKIP LOCKED`, mints a fresh fencing token, and drives them forward to `COMPLETED` up to `profile.initialization.recovery-max-attempts` (default `20`), stopping automatic retries without falsely assuming remote failure once exhausted.
- **Idempotency & conflict guarantees**:
  - Repeating the exact same `Idempotency-Key` and payload after `COMPLETED` returns `201 Created` (`replayed = true`) with zero upstream calls.
  - Reusing an `Idempotency-Key` with a different payload returns `409 IDEMPOTENCY_KEY_REUSED`.
  - Submitting a new `Idempotency-Key` after completion returns `409 GAME_ALREADY_INITIALIZED`.
  - Submitting a concurrent request while an active lease is held returns `409 INITIALIZATION_IN_PROGRESS`.
  - A permanent Collection rejection (`422 UNKNOWN_SPECIES`) transitions the row to `FAILED`, freeing partial unique index `uq_game_initializations_player_active` without modifying `player_profiles`, so the player can retry with a new `Idempotency-Key`.

### 3. US-33/US-34 Friend Management & Local Projected-Username Discovery

- **Design choice — uninitialized players are intentionally excluded from search and friend requests**: Because completing first-time profile/game initialization (`POST /api/v1/players/me/initialization`) is the first action a player must take upon entering Monster Tamers, uninitialized accounts (`initialized = false` or no `player_profiles` row yet) are intentionally omitted from `GET /api/v1/players/search` and rejected with `404 PLAYER_NOT_FOUND` as `POST /api/v1/friends/requests` targets. This applies equally to newly registered Keycloak users who have never contacted `player-profile`, users who only issued read-only `GET /api/v1/players/me`, users who only updated preferences via `PATCH /api/v1/players/me`, and users whose initialization has not yet reached `COMPLETED` (including failed/in-progress attempts). Making search depend strictly on `player_profile`'s own initialized profiles avoids any coupling between `player-profile-service` and the Keycloak Admin API or authentication internals while keeping discovery semantics consistent with the onboarding lifecycle.
- **Local projection of Keycloak `preferred_username`**: Player Profile never calls the Keycloak Admin API. Instead, every authenticated write operation (`PATCH /api/v1/players/me`, `POST /api/v1/players/me/initialization`, `POST /api/v1/friends/requests`, and `POST /api/v1/friends/requests/{friendshipId}/accept`) projects the caller's verified `preferred_username` claim onto `player_profiles.username` and `normalized_username` (without bumping optimistic `version` when only the projected username changes). All `GET` endpoints remain strictly read-only.
- **Search initialized players by projected username (`GET /api/v1/players/search?query=...&limit=...`)**: queries `player_profile.player_profiles` directly (`searchInitializedByUsername`) filtering on `initialized = true` and `normalized_username IS NOT NULL` using parameterized JPQL `LIKE ... ESCAPE '!'` (escaping `!`, `%`, and `_`), excludes the caller, returns exact -> prefix -> substring ordered matches up to `limit`, and computes the exact `totalCount` across all matching initialized rows (`COUNT(*)`). Player Profile enriches each match with configured `displayName`, `avatar`, and `relationshipStatus` (`NONE`, `PENDING_SENT`, `PENDING_RECEIVED`, `FRIENDS`). Players become discoverable as soon as first-time initialization completes (`initialized = true`), even if they have not set a custom `displayName`.
- **Sending friend requests (`POST /api/v1/friends/requests`)**: validates first that the caller (`requesterId`) already has an initialized `player_profiles` row (`initialized == true`; otherwise returns `422 PLAYER_NOT_INITIALIZED` **without** inserting any uninitialized profile row), then validates inside the pair-locked transaction that `targetPlayerId` has an initialized `player_profiles` row (`initialized = true`; `404 PLAYER_NOT_FOUND` otherwise, matching search visibility), updates the caller's local username projection when changed, and inserts the `PENDING` friendship row.
- **Canonical pair ordering**: `CanonicalPlayerPair` orders two player UUIDs lexicographically on their canonical lowercase 36-char string (`a.toString() < b.toString()`), matching PostgreSQL's unsigned 128-bit `uuid < uuid` comparison. Combined with `pg_advisory_xact_lock` on namespace `2` (`pair:<low>:<high>`), `chk_friendships_no_self`, and `uq_friendships_canonical_pair`, opposite-direction concurrent requests (`A -> B` and `B -> A`) cannot create duplicate relationships.
- **Idempotent recipient acceptance (`POST /api/v1/friends/requests/{friendshipId}/accept`)**: `friendshipId` acts as a natural operation key. Only the `addresseeId` may accept (`403 OWNERSHIP_VIOLATION` for the requester or any unrelated player, whether `PENDING` or `ACCEPTED`). If the recipient retries acceptance after a lost response when the friendship is already `ACCEPTED`, the endpoint returns `200 OK` with the existing accepted friendship and original `acceptedAt` timestamp (with microsecond-aligned UTC timestamps).
- Declining (recipient only) or cancelling (sender only) a pending request deletes the row (`204 No Content`), allowing future friend requests (`US-33` Case 5). Removing an active friend (`DELETE /api/v1/friends/{friendPlayerId}`) deletes the `ACCEPTED` friendship for both players (`US-34` Case 2).

### 4. Security, Ownership, and RFC 9457 Errors (`US-05`, `US-32`)

- All endpoints under `/api/v1/players/**` and `/api/v1/friends/**` use the centralized `it.uni.monstertamer:service-auth` module (`quarkus-oidc` validating RS256 Keycloak JWTs via realm JWKS, exact public issuer, and `quarkus.oidc.token.audience=monster-tamer-api`).
- `@RequireGameAccess` (`GameAccessAuthorizationFilter` in `service-auth`) rejects non-user-audience tokens (`403 FORBIDDEN`) and enforces `game:read` on read endpoints and `game:write` on mutating endpoints (`403 INSUFFICIENT_SCOPE` with `WWW-Authenticate: Bearer error="insufficient_scope", scope="..."`).
- Player identity is always derived exclusively from the verified JWT `sub` UUID claim via `AuthenticatedPlayerResolver` (`401 UNAUTHORIZED` if absent or non-UUID).
- Private profile reads, updates, and game initialization are scoped exclusively to `/api/v1/players/me*` using the verified JWT `sub` claim (no arbitrary `/api/v1/players/{playerId}` lookup endpoint is exposed). All friendship inspection and mutation endpoints enforce strict participant and sender/recipient role ownership (`403 OWNERSHIP_VIOLATION` for unauthorized callers).
- `CorrelationIdFilter` runs at `@PreMatching` (`Priorities.AUTHENTICATION - 100`), propagating `X-Correlation-ID` to MDC, response headers, RFC 9457 `ProblemDetails.correlationId`, and outbound calls to Collection and Economy, while applying `Cache-Control: no-store` to all protected responses.

## Database Schema & Constraints

Flyway manages schema `player_profile` under `src/main/resources/db/migration/`:

- **`V1__create_player_profile_tables.sql`**:
  - `avatars`: `uq_avatars_code`, `uq_avatars_image_key`, non-blank and sort-order checks.
  - `player_profiles`: FK to `avatars` (strictly intra-schema), `chk_player_profiles_display_name_length`, `chk_player_profiles_display_name_sync`, `chk_player_profiles_initialized_at`, `chk_player_profiles_version`, `idx_player_profiles_normalized_display_name`.
  - `game_initializations`: FK to `player_profiles`, `uq_game_initializations_player_key (player_id, idempotency_key)`, partial unique index `uq_game_initializations_player_active (player_id) WHERE status IN ('PENDING', 'STARTER_GRANTED', 'WALLET_INITIALIZED', 'COMPLETED')`, SHA-256 fingerprint regex check, starter/wallet/completed-at consistency checks, `JSONB` columns for `starter_species_ids` and `starter_result_json`.
  - `friendships`: FKs to `player_profiles`, `chk_friendships_no_self (player_low_id < player_high_id)`, `chk_friendships_participants`, `chk_friendships_status`, `chk_friendships_accepted_at`, `uq_friendships_canonical_pair (player_low_id, player_high_id)`, requester/addressee/high-player indexes.
- **`V2__seed_avatars_and_factions.sql`**: idempotently seeds 6 active avatars (`tamer-ember`..`tamer-frost`) (legacy rows in `factions` are dropped by `V5`).
- **`V3__harden_game_initialization_workflow.sql`**: adds `requested_profile_json JSONB` (deferred profile patch), `lease_token UUID` (fencing token), `next_attempt_at TIMESTAMPTZ` (scheduled backoff), `wallet_operation_id UUID` (persisted Economy initialization operation ID), and partial recovery index `idx_game_initializations_recovery`.
- **`V4__add_projected_username.sql`**: adds `username VARCHAR(128)` and `normalized_username VARCHAR(128)` to `player_profiles` with `chk_player_profiles_username_non_blank`, `chk_player_profiles_username_sync`, and index `idx_player_profiles_normalized_username` supporting local US-33 username discovery without calling Keycloak.
- **`V5__remove_factions.sql`**: roll-forward migration stripping any legacy `factionId` key from `game_initializations.requested_profile_json` and dropping `player_profiles.faction_id` and the `player_profile.factions` table.
- **`V6__update_avatar_png_asset_keys.sql`**: updates the six legacy seeded `avatars` `image_key` values to `.png`.
- **`V7__replace_avatar_catalog_assets.sql`**: replaces the active avatar catalog with the four character PNGs (`moon-traveler`, `mushroom-scout`, `cactus-ranger`, `kettle-explorer` under `profile-assets/avatars/`), deactivates the two legacy remaining avatar rows (`active = FALSE`), and clears any legacy `player_profiles.avatar_id` references to those two deactivated rows.

## REST Endpoints

| Method & Path | Auth Policy | Purpose | Key Error Codes (`application/problem+json`) |
|---|---|---|---|
| `GET /api/v1/players/assets/avatars/{fileName}` | Public (`@PermitAll`) | Download service-owned avatar image (`image/png`, `svg+xml`, `webp`, immutable cache) | `400 VALIDATION_FAILED`, `404 RESOURCE_NOT_FOUND` |
| `GET /api/v1/players/avatars` | User JWT (`monster-tamer-api`, `game:read`) | List active avatars with resolved `imageUrl` | `401`, `403 INSUFFICIENT_SCOPE` / `FORBIDDEN` |
| `GET /api/v1/players/me` | User JWT (`monster-tamer-api`, `game:read`) | Read authenticated player's profile (including `username`, read-only) | `401`, `403 INSUFFICIENT_SCOPE` / `FORBIDDEN` |
| `PATCH /api/v1/players/me` | User JWT (`monster-tamer-api`, `game:write`) | Update `displayName`, `avatarId`, `timezone` with optional `expectedVersion` | `400 VALIDATION_FAILED` / `MALFORMED_REQUEST`, `401`, `403`, `409 PROFILE_VERSION_CONFLICT`, `422 INVALID_AVATAR` |
| `GET /api/v1/players/me/initialization` | User JWT (`monster-tamer-api`, `game:read`) | Inspect durable initialization state | `401`, `403` |
| `POST /api/v1/players/me/initialization` | User JWT (`monster-tamer-api`, `game:write`) | Durable, idempotent first-time game initialization (`Idempotency-Key` required; calls Collection & Economy via `client_credentials`) | `400`, `401`, `403 INSUFFICIENT_SCOPE`, `409 GAME_ALREADY_INITIALIZED` / `IDEMPOTENCY_KEY_REUSED` / `INITIALIZATION_IN_PROGRESS`, `422 UNKNOWN_SPECIES` / `INVALID_AVATAR`, `503 COLLECTION_UNAVAILABLE` / `ECONOMY_UNAVAILABLE` |
| `GET /api/v1/players/search` | User JWT (`monster-tamer-api`, `game:read`) | Search initialized players (`initialized = true`) by projected Keycloak `username` (`query`, optional `limit`) with exact `totalCount` and public profile enrichment; uninitialized accounts are intentionally omitted | `400 VALIDATION_FAILED`, `401`, `403` |
| `GET /api/v1/friends` | User JWT (`monster-tamer-api`, `game:read`) | List `friends`, `receivedRequests`, and `sentRequests` | `401`, `403` |
| `POST /api/v1/friends/requests` | User JWT (`monster-tamer-api`, `game:write`) | Send pending friend request from initialized caller to an initialized player (`initialized = true`, `targetPlayerId`) | `400`, `401`, `403`, `404 PLAYER_NOT_FOUND`, `409 ALREADY_FRIENDS` / `FRIEND_REQUEST_ALREADY_EXISTS`, `422 CANNOT_FRIEND_SELF` / `PLAYER_NOT_INITIALIZED` |
| `GET /api/v1/friends/requests/{friendshipId}` | User JWT (`monster-tamer-api`, `game:read`) | Inspect friendship/request (participants only) | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404 FRIENDSHIP_NOT_FOUND` |
| `POST /api/v1/friends/requests/{friendshipId}/accept` | User JWT (`monster-tamer-api`, `game:write`) | Idempotently accept pending request (addressee only; retry returns `200 OK`) | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404` |
| `POST /api/v1/friends/requests/{friendshipId}/decline` | User JWT (`monster-tamer-api`, `game:write`) | Decline pending request (addressee only) | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404`, `409 FRIEND_REQUEST_NOT_PENDING` |
| `DELETE /api/v1/friends/requests/{friendshipId}` | User JWT (`monster-tamer-api`, `game:write`) | Cancel pending request (requester only) | `400`, `401`, `403 OWNERSHIP_VIOLATION`, `404`, `409 FRIEND_REQUEST_NOT_PENDING` |
| `DELETE /api/v1/friends/{friendPlayerId}` | User JWT (`monster-tamer-api`, `game:write`) | Remove active friend for both players | `400`, `401`, `403`, `404 FRIENDSHIP_NOT_FOUND`, `409 FRIENDSHIP_NOT_ACTIVE`, `422 CANNOT_FRIEND_SELF` |

The generated OpenAPI 3.1 contract snapshot is stored in [player-profile-openapi.yaml](../../openapi/player-profile-openapi.yaml). Regenerate it directly from Quarkus SmallRye OpenAPI with:

```bash
./mvnw -B -ntp -pl backend/services/player-profile package -DskipTests \
  -Dquarkus.smallrye-openapi.store-schema-directory=target/openapi
cp backend/services/player-profile/target/openapi/openapi.yaml docs/openapi/player-profile-openapi.yaml
```

A Bruno collection exercising the Traefik-routed profile, initialization, and friends endpoints is available under [docs/bruno/monster-tamer-profile](../../bruno/monster-tamer-profile/collection.bru).

## Running the Tests

Prerequisites: JDK 25+ and Docker (for disposable PostgreSQL 18 containers via Quarkus DevServices / Testcontainers).

Run all `player-profile-service` tests—domain unit tests (`PlayerProfileDomainTest`), application use-case tests (`ProfileAndFriendshipUseCasesTest`), outbound client unit tests (`RestGatewaysTest`), ArchUnit Clean Architecture tests (`PlayerProfileArchitectureTest`), real PostgreSQL persistence/constraint/recovery/concurrency tests (`PlayerProfilePersistenceTest`), REST/JWT/scope/ownership/OpenAPI-contract/initialization/recovery/friends integration tests (`PlayerProfileApiTest`), packaged JAR integration test (`PlayerProfilePackagedIT`), and Detekt static analysis:

```bash
./mvnw -B -ntp -pl backend/services/player-profile verify
```

Run only fast pure-Kotlin unit and ArchUnit tests (no Docker/Quarkus startup):

```bash
./mvnw -B -ntp -pl backend/services/player-profile test \
  -Dtest="PlayerProfileDomainTest,ProfileAndFriendshipUseCasesTest,RestGatewaysTest,PlayerProfileArchitectureTest"
```

Run the complete multi-module backend build and verification suite:

```bash
./mvnw -B -ntp clean verify
```

Verify PostgreSQL upgrade provisioning across all seven service roles/schemas (`keycloak`, `player_profile`, `monster_catalog`, `collection_team`, `encounter`, `economy_progression`, `encounter_history`):

```bash
./infra/scripts/test-postgres-upgrade.sh
```

Run the full Docker Compose HTTPS stack and end-to-end smoke test (including Traefik `/api/v1/players` & `/api/v1/friends` routing, internal-route non-exposure checks, Keycloak OAuth `client_credentials` token issuance, real end-to-end game initialization with PostgreSQL `economy_progression.wallets` row verification, untouched profile and search-omission on rejected/uninitialized accounts, US-33/US-34 initialized-only projected-username discovery, exact `totalCount > limit` check, idempotent accept retry, and `403 OWNERSHIP_VIOLATION` checks):

```bash
./infra/scripts/generate-local-secrets.sh
docker compose up --build --detach --wait
./infra/scripts/smoke-test.sh
```
