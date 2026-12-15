---
name: project-context
description: Establish Monster Tamers product scope, implemented versus planned capabilities, user-story meaning, and documentation ownership before changing or reviewing the repository. Use for feature scoping, roadmap questions, new services, or ambiguous requirements.
---

# Project context

Use this skill before turning a product request into code. The architecture is intentionally broader than the current implementation.

## Sources and conflict handling

Use each source for its own purpose:

1. The user's current request defines the task and its scope.
2. `docs/User_Stories.md` defines the single normative backlog, story acceptance criteria and dependencies (`US-01` through `US-35`).
3. `docs/loop.md` explains core game-loop intent and vocabulary.
4. `docs/architecture` defines target ownership, contracts, consistency and verification.
5. `README.md`, Compose configuration and source code describe what is runnable now.

Do not silently choose between contradictory documents. Show the conflict, use the source responsible for that kind of decision, and update stale text when it is within the change's scope. Pair story IDs with titles in plans, commits and PRs.

## Product scope

The core loop is:

```text
prepare -> encounter -> result -> progress
```

Preparation includes collection/team management, immediate healing and level-upgrade purchases, and viewing the single randomly generated wild opponent preview (locked by species and threshold until an encounter starts). Encounter is server-authoritative, turn-based one-versus-one combat with team substitutions. Result and progress include persistent HP, monster acquisition/loss/knockdown, coins, levels and immutable history.

The normative backlog divides work into essential/first-delivery, second-iteration/final, and optional features. Priority labels do not authorize implementing unrelated stories in the same change.

- The architecture covers the full normative backlog (`US-01` through `US-35`).
- US-33/US-34 friend management is implemented in Player Profile (initialized-only local projected Keycloak `preferred_username` discovery with exact `totalCount`, idempotent recipient acceptance, decline/cancel/remove, and participant ownership enforcement; uninitialized accounts are intentionally omitted from search and friend requests because first-time profile/game initialization is a player's first required action, avoiding any coupling with Keycloak or auth).
- Google/Facebook identity providers (`US-07`) are declared in Keycloak and become available when their client IDs/secrets are configured. Account linking uses Keycloak's authenticated broker flow.
- No inventory/shop experience is required: purchases apply immediately from the owned-monster context.

Do not invent missing prices, reward tiers, REST deadlines, friendship rules or other game constants. Locate the accepted rule or ask for a decision. Keep configurable values out of transport contracts unless the contract requires them.

## Current versus target implementation

| Area | Current baseline | Target/not yet implied by baseline |
| --- | --- | --- |
| Identity | Keycloak hosted registration/login with username or email, OAuth/OIDC + PKCE, confidential service-account Client Credentials with per-target optional scopes/audiences, TOTP, password policies and optional Google/Facebook providers | Provider credentials are required to enable social login |
| Catalog | Monster Catalog with seeded species/abilities/types and service-owned SVG sprites and versioned ASCII art manifests | Additional catalog behavior only as requested |
| Shared policy | Pure-Kotlin `monster-stats`; technical `service-auth` centralized Keycloak OIDC verification/client defaults, `@RequireGameAccess`, `@RequireServiceClient`, `JwtClaims`, and `test-jar` helpers | No general gameplay `common` library |
| Game BFF | JWT verification, `GET /api/v1/game/bootstrap` and `GET /api/v1/game/preparation` parallel aggregation, and RFC 9457 Problem Details | Additional screen endpoints only as requested |
| Gameplay services | Player Profile (profiles, local projected-username discovery, avatars, durable initialization, US-33/US-34 friends), Collection & Team, Encounter, Economy & Progression (wallets, purchases, US-24 settlement), and Encounter History (consuming `encounter.settlement.completed.v1`) | Additional domain behavior only as requested |
| Frontend | React SPA with authentication, shared game shell, interactive catalog, first-time display-name/one-starter initialization with recovery, read-only Base Camp profile/roster/team/wallet state, deep-linked collection/owned-monster details, versioned ordered team editing with conflict recovery, the UTC daily-bonus calendar/explicit idempotent claims, immediate idempotent potion healing and quoted level upgrades from owned-monster details, the encounter/result flow with locked preview, idempotent battle actions, forced switches, reconnect recovery, persisted turn logs, and settled rewards/consequences, plus filterable/paginated history details and editable player profiles with US-33/US-34 friend management | Additional frontend behavior only as requested |
| Async/cache | RabbitMQ AMQPS/TLS encounter/settlement outbox workflows and durable Economy/History consumers with DLQs | Optional Redis only with a measured need |

When adding one of these capabilities, update this table, the root `AGENTS.md`, `README.md` and relevant architecture status. Never describe a planned route as working or return fabricated game state to make a UI appear complete.

## Service ownership in one paragraph

There are six target application domain services plus Keycloak and one Game BFF. Keycloak owns accounts and identity, not progress. Player Profile owns profile, avatars, friends and initialization orchestration. Monster Catalog owns global species and abilities, not owned monsters. Collection & Team owns roster and active team in one consistency boundary. Encounter owns battle state, not wallet or history writes. Economy & Progression owns wallet/ledger, daily claims, purchases and encounter settlement. Encounter History owns immutable settled-encounter projections. The BFF owns screen response models only.

Use `docs/architecture/overview/services.md` and `docs/architecture/backend/domain-model.md` for exact model ownership before choosing a file or endpoint.

## Documentation map

| Document | Consult/update when |
| --- | --- |
| `docs/architecture/overview/services.md` | A capability, service owner or story allocation changes |
| `docs/architecture/backend/domain-model.md` | Business vocabulary, aggregates or local model ownership changes |
| `docs/architecture/backend/clean-architecture.md` | Package or dependency direction changes |
| `docs/architecture/backend/conventions.md` | Names, API/JSON/errors, events, DB or test conventions change |
| `docs/architecture/workflows/workflows.md` | Operation ordering, retries, idempotency or compensation changes |
| `docs/architecture/backend/persistence.md` | Authoritative state, constraints, schemas or cache policy changes |
| `docs/architecture/edge/edge.md` | Public routes, BFF aggregation or browser authentication changes |
| `docs/architecture/authentication/authentication.md` | Keycloak/OIDC/provider behavior changes |
| `docs/architecture/verification/verification.md` | A rule needs executable verification or a test strategy changes |
| `docs/openapi`, `docs/bruno` | An implemented HTTP contract changes |
| `docs/todo.md` | Course deliverables or completion status changes; architecture completion is not implementation completion |

## Scope gate for implementation or review

Before proceeding, be able to answer:

- Which exact story title and acceptance cases does this change satisfy?
- Is the capability implemented, planned, optional or explicitly out of scope?
- Which service or frontend feature owns each state change?
- Which public contracts, migrations, workflows and docs are affected?
- What is deliberately not included?
- Which test demonstrates the behavior, including invalid input and ownership where applicable?

If any answer changes the agreed architecture, surface that decision instead of hiding it in implementation details.
