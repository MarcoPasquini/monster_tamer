# Monster Tamers — Architecture Documentation

## Scope

This directory defines the backend and edge architecture for Monster Tamers. It covers the six application domain services, Keycloak, the Game BFF, Traefik, NGINX, PostgreSQL, RabbitMQ, optional Redis and the contracts connecting them.

The requirements source is `../User_Stories.md`. The complete normative backlog (`US-01` through `US-35`) is covered as described in `overview/services.md`.

## Folder structure

```text
architecture/
├── README.md
├── overview/                 # System-wide boundaries and technology view
│   ├── services.md
│   └── technical.md
├── backend/                  # Domain, internal design, storage and conventions
│   ├── domain-model.md
│   ├── clean-architecture.md
│   ├── conventions.md
│   ├── persistence.md
│   ├── player-profile.md
│   ├── monster-catalog.md
│   ├── collection-team.md
│   ├── encounter.md
│   ├── economy-progression.md
│   └── encounter-history.md
├── edge/                     # Public gateway, frontend delivery and BFF
│   └── edge.md
├── authentication/           # Keycloak, OAuth/OIDC, MFA and social sign-on
│   └── authentication.md
├── workflows/                # Cross-service behavior and consistency
│   └── workflows.md
└── verification/             # Executable architecture and test strategy
    └── verification.md
```

## Reading order

1. **[Service Architecture](overview/services.md)**
   Business capabilities, service ownership, deliberately merged boundaries and cross-cutting responsibilities.

2. **[Domain Model and DDD Policy](backend/domain-model.md)**
   Bounded contexts, ubiquitous language, aggregate choices, domain policies and the distinction between domain and integration events.

3. **[Backend Clean Architecture](backend/clean-architecture.md)**
   Maven modules, package layout, dependency direction, application use cases, ports/adapters, transactions and shared-code restrictions.

4. **[Backend Conventions](backend/conventions.md)**
   Canonical service/package/schema names, Kotlin and class naming, REST/JSON, errors, idempotency, events, databases, configuration and tests.

5. **[Gateway, Game BFF and Edge Architecture](edge/edge.md)**
   Traefik versus BFF versus NGINX, routing, authentication, aggregation, timeout and partial-failure behavior.

6. **[Authentication, OAuth 2.0 and Social Sign-On](authentication/authentication.md)**
   Keycloak's identity/token model, hosted local and social authentication, TOTP and service clients.

7. **[Business Workflows and Consistency](workflows/workflows.md)**
   Initialization, daily claims, team edits, purchases, encounter lifecycle, settlement, History, outboxes, idempotency and recovery.

8. **[Persistence Architecture](backend/persistence.md)**
   Authoritative storage, service-owned schemas, logical models, database constraints, transactions and optional caching.

9. **[Technical Architecture](overview/technical.md)**
   Technology choices and the combined client/server/deployment view, including frontend state, Three.js and observability.

10. **[Architecture Verification Strategy](verification/verification.md)**
   Domain, application, architecture, database, messaging, contract, gateway, BFF and end-to-end tests.

11. **[Player Profile Service](backend/player-profile.md)**
    Player Profile schema (`player_profile`), locally projected Keycloak usernames, seeded avatars, Clean Architecture layout, JWT `sub`/scope ownership enforcement, durable forward-recoverable game initialization across Collection & Team and Economy & Progression, US-33/US-34 friend management, RFC 9457 errors, and test guide.

12. **[Monster Catalog & Shared Stat Scaling](backend/monster-catalog.md)**
    Monster Catalog schema, endpoints, logical `imageKey`/`asciiArtKey` to public asset URL strategy, versioned front/back ASCII animation manifests, 7×7 type effectiveness matrix, and the shared pure-Kotlin `monster-stats` scaling policy.

13. **[Collection & Team Service](backend/collection-team.md)**
    Collection & Team schema (`collection_team`), Clean Architecture layout, REST/internal endpoints, JWT/scope/ownership enforcement, knockdown/healing rules, Monster Catalog integration, and test guide.

14. **[Encounter Service](backend/encounter.md)**
    Encounter bounded context, anti-reroll opponent preview, harmonic-mean level scaling, deterministic integer combat & STAB formulas, turn state machine (`AWAITING_ACTION` / `AWAITING_FORCED_SWITCH`), chronological KO tracking, PostgreSQL schema, and `EncounterCompletedV1` transactional outbox over RabbitMQ AMQPS/TLS.

15. **[Economy & Progression Service](backend/economy-progression.md)**
    Economy schema (`economy_progression`), zero-initialized wallet initialization, configurable daily bonuses & streaks, durable potion-healing & paid level-up orchestration, durable `US-24` settlement orchestration (`GET /api/v1/economy/settlements/{encounterId}`), and `EncounterSettlementCompletedV1` transactional outbox.

16. **[Encounter History Service](backend/encounter-history.md)**
    Immutable settled-encounter projection (`encounter_history` schema), `EncounterSettlementCompletedV1` RabbitMQ AMQPS consumer with idempotency (`processed_events` + unique `encounterId`) and DLQ, JWT `sub`/scope ownership enforcement, RFC 9457 errors, and test guide.

## Document ownership

To avoid contradictory documentation, use each document for its stated purpose:

- Service ownership changes require updates to `overview/services.md`, `backend/domain-model.md` and any affected workflows.
- Package or dependency changes require updates to `backend/clean-architecture.md` and `backend/conventions.md`.
- Workflow order, idempotency or event-contract changes require updates to `workflows/workflows.md`, `backend/persistence.md`, `overview/technical.md` and relevant sections of `overview/services.md`.
- Public route and aggregation changes require updates to `edge/edge.md`, `overview/technical.md` and `backend/conventions.md`.
- New architectural rules require a corresponding rule in `verification/verification.md` where practical.

## Agreed architectural baseline

1. The backend contains six application domain services, Keycloak identity infrastructure and one separate Game BFF.
2. Services are business-capability/bounded-context boundaries, not table boundaries.
3. Collection and Team share one consistency boundary while remaining separate aggregates.
4. Player Profile owns initialization orchestration; Economy & Progression owns purchases and encounter settlement.
5. Strategic DDD applies throughout; tactical DDD is concentrated in Encounter, Collection & Team and Economy & Progression.
6. Each deployable uses pragmatic Clean Architecture with a framework-free domain and application-owned outbound ports.
7. CDI and `@Transactional` are allowed at application use-case boundaries; REST, JPA and messaging technologies are not allowed in domain code.
8. One Maven module per deployable is the initial granularity; architecture tests enforce internal dependency rules.
9. No shared domain entities, JPA repositories or generic `common` gameplay module are introduced. Shared libraries are limited to explicit stable policies such as `monster-stats` and technical `service-auth`.
10. Traefik is the only public entry point and handles transport/routing, not game rules or aggregation.
11. The Game BFF composes screen queries only. It owns no business state and does not coordinate domain commands.
12. PostgreSQL is authoritative. RabbitMQ uses transactional outboxes and idempotent consumers. Redis is optional and disposable.
13. Cross-service workflows use durable operation records and idempotent steps, never distributed database transactions.
14. Encounter emits `EncounterCompletedV1`; Economy applies/observes Collection consequences, credits final rewards and emits `EncounterSettlementCompletedV1`; History consumes the final settlement event.
15. At-least-once delivery plus idempotency provides effectively-once business effects, not exactly-once transport delivery.
16. Services validate JWTs and enforce ownership themselves; gateway authentication is only defense in depth.
17. REST uses `/api/v1`, Problem Details and explicit idempotency/version handling.
18. Blocking Panache and one JSON serialization approach are used initially; reactive persistence and Redis are not added without a reason.

## Related project documentation

- `../loop.md` — game-loop requirements and explanation.
- `../User_Stories.md` — normative backlog (`US-01` through `US-35`), acceptance criteria, and dependencies.
- `../catalog-assets-decoupling.md` — Monster Catalog SVG/PNG/WebP sprite and versioned ASCII animation asset design.
- `../deployment.md` — CI/CD, secrets provisioning, and production Compose deployment guide.
- `../todo.md` — project tasks; completed architecture documentation does not imply implementation completion.
