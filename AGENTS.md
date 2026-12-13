# Monster Tamers agent guide

These instructions apply to the whole repository. Check for a more specific `AGENTS.md` before editing a subdirectory. Keep this file and the skills under `.agents/skills` current when the conventions they describe change.

## Start with the right context

Load the relevant project skill before implementing or reviewing:

| Skill | Use it for |
| --- | --- |
| `project-context` | Product scope, story IDs, implemented versus planned behavior, documentation ownership |
| `backend-architecture` | Service boundaries, DDD, BFF/gateway behavior, persistence, security, workflows, events |
| `kotlin-quarkus-conventions` | Backend files, packages, Kotlin style, REST contracts, migrations, backend tests |
| `frontend-react-ui` | React/TypeScript structure, state, routing, API access, visual design, accessibility, Three.js |
| `pr-review` | Reviewing a diff, preparing a PR, reporting findings, deciding whether a change is ready |

Read the referenced architecture document before a non-trivial change. Do not treat a summary in a skill as permission to ignore the detailed contract.

## Know what exists

Currently implemented deployables/libraries are:

- `backend/services/iam`: local accounts, IAM sessions, OAuth 2.0 Authorization Code + PKCE and Client Credentials, JWT/JWKS, refresh rotation and logout, plus read-only internal service-to-service account search/lookup (`/internal/v1/accounts/**`, `iam:read`).
- `backend/services/player-profile`: player profiles (`displayName`, seeded `avatars`, one-time seeded `factions`, IANA `timezone`), durable forward-recoverable game initialization with deferred atomic profile updates, fencing-token leases, and scheduled background recovery orchestrating Collection & Team (`@OidcClientFilter`) and Economy & Progression (`@OidcClientFilter("economy-progression")`), and US-28 friend management (IAM username search with exact `totalCount` via `@OidcClientFilter("iam-internal")`, brand-new account invites, idempotent recipient accept, requests/friends lifecycle) backed by `player_profile` schema with JWT/scope/`sub` ownership enforcement.
- `backend/services/monster-catalog`: species, abilities, type effectiveness, PostgreSQL migrations and catalog-owned static assets.
- `backend/services/collection-team`: player-owned monster instances, active teams, starter initialization, knockdown and potion-based healing, and idempotent internal purchase/encounter-consequence workflows.
- `backend/services/encounter`: locked opponent previews, authoritative 1v1 battle state/actions, and a transactional outbox publishing completion events through RabbitMQ.
- `backend/services/economy-progression`: zero-initialized wallet with idempotent internal service-to-service initialization (`POST /internal/v1/economy/wallets/initialize`), immutable coin ledger, explicit daily bonus claims/streaks and calendar status API, configurable potion-healing purchases, configurable paid level-up pricing/purchase orchestration with durable recovery, and US-21 encounter settlement with configurable victory/duplicate rewards, Collection consequences, RabbitMQ consumption and a transactional final-event outbox. The first claim in a streak grants 100 coins; each additional consecutive claim increases that day's reward by 25 coins. UTC is the temporary global game timezone.
- `backend/services/encounter-history`: immutable settled-encounter projections consumed from `encounter.settlement.completed.v1` over RabbitMQ AMQPS/TLS (`processed_events` + unique `encounterId` idempotency and DLQ) with JWT/scope/`sub`-owned reverse-chronological REST queries.
- `backend/libs/monster-stats`: pure-Kotlin deterministic stat scaling.
- `backend/libs/service-auth`: internal service JWT authorization policy; outbound token management uses standard Quarkus OIDC client extensions.
- `backend/game-bff`: stateless JWT/API baseline; game aggregation is not implemented yet.
- `frontend`: React SPA with the authentication flow.
- `infra`, `compose.yaml`: PostgreSQL, RabbitMQ, Traefik, NGINX/frontend and the current backend stack.

All seven target domain services are now implemented: IAM, Player Profile (profiles, avatars, factions, durable game initialization, and US-28 friends), Monster Catalog, Collection & Team (roster/team management, starter initialization, potion healing, level upgrades, and encounter consequences), Encounter (options, battle actions/reconnect, and completion outbox publication), Economy & Progression (wallets, coin ledger, daily bonuses, durable heal/level-up purchase orchestration, and encounter settlement with a final outbox), and Encounter History (consuming `encounter.settlement.completed.v1` and serving immutable player-owned history queries). Redis, social sign-on and BFF game aggregation remain planned, not current behavior. Update this section when implementation status changes.

Do not scaffold the entire roadmap, add a service, or expose a planned endpoint merely because it appears in the architecture docs. Implement the requested slice and make unimplemented behavior explicit.

## Non-negotiable boundaries

- The backend is authoritative for identity, ownership, HP, levels, coins, teams, encounter actions, outcomes and rewards. Frontend validation and animation only improve feedback.
- Each domain service owns its model, schema, migrations and business rules. Never query or write another service's tables, share JPA entities, or create cross-schema foreign keys.
- Dependencies point inward: `adapter`/`config` -> `application` -> `domain`. Domain code is framework-free. Application code may use CDI and `@Transactional`, but not concrete adapters, REST DTOs or JPA entities.
- The Game BFF composes screen queries only. It owns no business state, publishes no domain events, and never hides mutations behind `GET`.
- Traefik is the only public entry point. NGINX serves static assets and SPA fallback. Neither contains game rules.
- Every resource server validates JWT signature, issuer, audience, time claims and required scope, then enforces ownership using verified claims. Route guards and network location are not authorization.
- Access and refresh tokens stay in browser memory. Never put bearer credentials in `localStorage`, URLs, logs, analytics or committed configuration.
- PostgreSQL is authoritative. Redis, if introduced, is disposable and reconstructible. RabbitMQ delivery is at least once; use outboxes and idempotent consumers rather than claiming exactly-once delivery.
- Retried mutations require an idempotency key, command ID or natural operation key. A timeout has an unknown outcome; never compensate as though it proved a remote failure.
- Keep secrets, private keys, generated certificates, local data and build output out of Git. Never print secret values while debugging or testing.

## How to make a change

1. Restate the requested behavior and identify the user story, owning service/feature and affected contracts.
2. Inspect the nearest existing implementation and tests. Follow its established patterns instead of importing a generic template.
3. Make the smallest coherent change. Preserve unrelated user edits and do not fix unrelated failures.
4. Confirm dependencies in the manifest and lockfile before using them. Do not add a library just because an architecture document recommends it or it is commonly available.
5. Keep web DTOs, application models, domain objects, persistence entities and UI/scene models separate where those layers exist.
6. Add or update tests at the level that proves the behavior: pure unit tests for rules, real infrastructure tests for constraints/transactions, and end-to-end checks for cross-service behavior.
7. Update affected documentation, OpenAPI snapshots, Bruno requests and generated files in the same change. Remove comments and instructions that describe old behavior.
8. Run the relevant checks, inspect the final diff and report any unverified behavior plainly.

Prefer a few meaningful files over preemptive empty packages, one-use interfaces, generic `common` modules, catch-all utilities or speculative configuration. An exception to an established convention needs a documented reason in the affected area.

## Repository and naming quick reference

- Maven modules live under `backend/services`, `backend/game-bff` and `backend/libs`; use the canonical artifact/package/schema names in `docs/architecture/backend/conventions.md`.
- Backend source uses `src/main/kotlin` and `src/test/kotlin`. Migrations belong to the owning service under `src/main/resources/db/migration`.
- Frontend routes live in `frontend/src/routes`; business features live in `frontend/src/features/<feature>`; reusable primitives live in `frontend/src/components/ui`.
- Frontend TypeScript/TSX filenames use `kebab-case`; React components and types use `PascalCase`; functions and variables use `camelCase`.
- Kotlin files normally match their primary class (`StartEncounterUseCase.kt`); closely related small DTO/result groups may retain the existing grouped-file pattern.
- Architecture docs and SQL migrations use the established `kebab-case` and `V<n>__snake_case.sql` conventions respectively.
- Do not hand-edit `frontend/src/routeTree.gen.ts`. After route changes, regenerate it with `cd frontend && bun run generate-routes` and include the tracked result.

## Documentation impact map

Use `docs/architecture/README.md` for the complete ownership matrix. At minimum:

- Service/model ownership: update `overview/services.md`, `backend/domain-model.md` and affected workflows.
- Packages/dependencies: update `backend/clean-architecture.md`, `backend/conventions.md` and architecture tests.
- Public routes/aggregation: update `edge/edge.md`, `overview/technical.md`, `backend/conventions.md`, OpenAPI and affected client code.
- Workflow/event/idempotency changes: update `workflows/workflows.md`, `backend/persistence.md` and relevant service/verification docs.
- Product scope or acceptance criteria: update `docs/User_Stories.md` and any architecture status that references it.
- Implemented status or startup/test commands: update `README.md` and the current-state section above.

`docs/User_Stories.md` contains a later “Backlog di prodotto realistico” section that reuses story IDs for different titles. Use the detailed first backlog for acceptance criteria and always pair a story ID with its title when ambiguity matters.

## Verification

Run from the repository root unless noted otherwise. Select the checks that cover the actual change; do not claim unrun checks passed.

```bash
# Complete backend gate
./mvnw -B -ntp clean verify

# Focused backend examples
./mvnw -B -ntp -pl backend/services/iam test
./mvnw -B -ntp -pl backend/services/player-profile verify
./mvnw -B -ntp -pl backend/services/monster-catalog verify
./mvnw -B -ntp -pl backend/services/economy-progression verify
./mvnw -B -ntp -pl backend/libs/monster-stats verify
./mvnw -B -ntp -pl backend/libs/service-auth verify
./mvnw -B -ntp -pl backend/game-bff test

# Frontend gate
cd frontend
bun install --frozen-lockfile
bun run check
bun run typecheck
bun test
bun run build

# Infrastructure and production-like smoke path
cd ..
docker compose config --quiet
./infra/scripts/smoke-test.sh
```

The smoke test requires the generated local secrets and running Compose stack; see `README.md`. Use the CI commands in `.github/workflows/ci.yml` for ShellCheck/Hadolint when shell scripts or Dockerfiles change. Changes to initialization, encounters or settlement require the critical end-to-end path in `docs/architecture/verification/verification.md`, not compilation alone.

For documentation/skill-only changes, validate Markdown links and skill frontmatter, run `git diff --check`, and inspect the rendered structure. A full application build is not evidence that documentation is correct.

## Review and delivery

- Keep branches and PRs focused. Use concise imperative commits with the repository's conventional prefixes (`feat`, `fix`, `docs`, `chore`, `refactor`, `test`, `ci`) where applicable.
- Follow `pr-review` for reviews and complete `.github/pull_request_template.md` when authoring a PR. Include story IDs/titles, architecture impact, exact verification and UI evidence where relevant.
- Do not open a PR, merge, deploy, rotate secrets or delete data unless the user asked for that action. Never use `docker compose down -v` for ordinary cleanup.
- A PR must not conceal known failures or partial implementation. State blockers and residual risk instead of calling the work complete.
