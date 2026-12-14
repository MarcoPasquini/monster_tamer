---
name: backend-architecture
description: Apply Monster Tamers service ownership, Clean Architecture, DDD, BFF/gateway, security, persistence, event, and workflow rules when designing, implementing, or reviewing backend and edge changes.
---

# Backend architecture

Read the detailed documents before changing a boundary. This skill is a checklist, not a replacement for `docs/architecture`.

Normative starting points:

- `overview/services.md`: service and story ownership.
- `backend/domain-model.md`: bounded contexts, vocabulary and tactical DDD depth.
- `backend/clean-architecture.md`: packages, dependencies, ports and transactions.
- `workflows/workflows.md`: durable operation ordering and recovery.
- `backend/persistence.md`: authoritative storage and constraints.
- `edge/edge.md` and `authentication/authentication.md`: public/API identity boundaries.
- `verification/verification.md`: executable proof.

Paths above are relative to `docs/architecture`.

## Choose the owner before the implementation

| Owner | Owns | Must not absorb |
| --- | --- | --- |
| Keycloak | Account, credentials, SSO sessions, OAuth/OIDC tokens | Profile, roster, wallet, gameplay progress |
| Player Profile | Profile, avatars, friendship, `GameInitialization` | Credentials, owned monsters, wallet ledger |
| Monster Catalog | Species, abilities, type effectiveness, logical asset keys | Owned monster progress, battle HP |
| Collection & Team | `OwnedMonster`, `Team`, `TeamSlot`, roster operation records | Species definitions, battle turns, wallet |
| Encounter | Options, snapshots, battle state/actions/policies, completion outbox | Direct roster/wallet/history mutation |
| Economy & Progression | Wallet/ledger, streak/claims, purchases, settlement | Encounter rules, Collection internals, History queries |
| Encounter History | Immutable, idempotent settled-encounter projections | Active encounter or pending-settlement truth |
| Game BFF | Screen-oriented response models and query gateways | Business rules, persistent domain state, commands/events |

A service boundary is also a model boundary. Use identifiers and snapshots across contexts; never a shared `Player`, `Monster` or `Encounter` JPA entity. Collection and Team intentionally share one service but remain separate aggregates. Do not split Team, Social, Reward, Inventory, Shop or Rest into extra services under the baseline.

Use strategic DDD everywhere but tactical DDD selectively. Rich behavior belongs primarily in Encounter, Collection & Team, and Economy & Progression. Keep Catalog, History and especially the BFF as simple as their actual rules allow.

## Enforce dependency direction

```text
inbound adapter -> application use case -> domain
outbound adapter -> application-owned outbound port
config -> wiring only
```

Standard module packages are `domain`, `application`, `adapter/inbound`, `adapter/outbound` and `config`. Use `inbound`/`outbound`, not `in`/`out`.

- Domain contains local models, invariants, policies and local business facts. It has no Quarkus, CDI, REST, JPA, serialization, messaging or configuration imports.
- Application coordinates use cases, idempotency and transaction boundaries. CDI and `@Transactional` are allowed; concrete adapters, web DTOs, JPA entities and generated transport models are not.
- REST resources validate syntax, map DTOs, invoke use cases and map results/errors. They do not call repositories or implement game rules.
- Outbound ports express application needs. Repository ports return domain/application models; remote ports are `Gateway`s and do not expose generated client DTOs.
- Persistence and client adapters translate technology types inward. Never serialize a JPA entity as a REST response.
- Do not create an inbound interface plus `Impl` for every use case. Concrete use-case classes are the default.

One Maven module per deployable is the baseline. Enforce these rules with ArchUnit rather than creating separate Maven modules for every layer or relying on review alone.

## Preserve transaction and workflow semantics

A local use-case transaction commits all local state, ledger/action records, operation/idempotency state and outbox records that belong together. Do not place transaction boundaries in REST resources or arbitrary repository methods.

Cross-service operations use durable state and local steps, never distributed database transactions:

- Player Profile orchestrates initialization and favors forward recovery.
- Economy orchestrates healing/upgrades and encounter settlement.
- Encounter commits terminal state, accepted action and `EncounterCompletedV1` outbox atomically.
- Settlement confirms actual Collection consequences before Economy commits the single final wallet credit and `EncounterSettlementCompletedV1` outbox.
- History consumes the final settlement event and records one immutable entry per encounter.

For every retry/failure path:

1. Give the operation a durable identity and request fingerprint.
2. Return the stored result for the same logical operation; reject key reuse with a different fingerprint using `409`.
3. Persist each completed step before attempting the next remote step.
4. Treat timeout as unknown. Retry the same idempotent operation or query status; never immediately compensate.
5. Compensate only after a definitive result proves the remote effect was not applied.
6. Serialize duplicate/concurrent advancement with a version, row lock or short lease.
7. Acknowledge a broker message only after durable local intake/effects commit. Keep long remote orchestration in a recoverable runner.

Use the exact failure tables in `workflows/workflows.md`; the summary above does not authorize a different ordering.

## Keep storage and events honest

- PostgreSQL owns all authoritative progress. Each persistent service owns its schema, credentials and Flyway migrations.
- No cross-schema queries, writes or foreign keys. Database constraints back up, rather than replace, domain/application validation.
- Use blocking Hibernate ORM with Panache initially. Do not mix reactive and blocking persistence without an explicit per-service design.
- Redis is optional, disposable and measurement-driven. A cache miss or eviction cannot change game correctness.
- RabbitMQ integration events are versioned, minimal immutable contracts, not exported database rows or automatic copies of domain events.
- Business state and outbox insert commit together. Consumers combine processed-event IDs with natural operation keys such as `encounterId`.
- Describe the result as effectively-once business effects over at-least-once transport, never exactly-once broker delivery.

The only shared gameplay policy currently sanctioned is the pure-Kotlin `monster-stats` library. Do not add shared entities, repositories, controllers, database helpers or a generic `common` gameplay module. Contract sharing does not imply implementation sharing.

## Protect every boundary

- Traefik is the only public entry point and forwards `/api/v1` unchanged. NGINX handles SPA fallback; unknown API paths never return HTML.
- The BFF may parallelize independent queries with explicit timeouts and a total budget. It must distinguish unavailable optional sections from empty data and must not fabricate required state.
- `GET` is safe. Login, bootstrap and preparation do not initialize gameplay or claim bonuses.
- Every protected application validates Keycloak JWT signature, issuer, audience, time and scope through Quarkus OIDC and the centralized `service-auth` module (`@RequireGameAccess`), then derives player identity from `sub` (`AuthenticatedPlayerResolver`) and enforces ownership.
- Internal network location is not authorization. Propagate the user JWT with Quarkus `@AccessToken` for user operations. For defined internal workflows, use Keycloak client-credentials tokens through Quarkus `@OidcClientFilter` (configured via `service-auth`'s `KeycloakOidcClientConfigInterceptor`) and enforce `@RequireServiceClient` from `service-auth`.
- Browser-supplied player IDs never override verified identity. Internal consequence operations are narrowly authorized commands, not generic progress-update APIs.
- Keep tokens/passwords/sensitive bodies out of logs. Propagate `X-Correlation-ID`; do not confuse correlation with idempotency.
- Do not expose backend, database or broker ports publicly for convenience. Preserve non-root, read-only container and TLS conventions when changing deployment files.

## Change and review checklist

For a non-trivial backend change, verify:

- [ ] The owner and ubiquitous-language terms are correct.
- [ ] New dependencies point inward and architecture tests cover new rules.
- [ ] DTOs, application models, domain objects and persistence entities remain separate.
- [ ] Transaction, idempotency, concurrency and unknown-outcome behavior are explicit.
- [ ] Database constraints/migrations and real PostgreSQL tests cover local invariants.
- [ ] Protected operations test missing/invalid tokens, scope and cross-player ownership.
- [ ] External calls have timeouts and bounded, idempotency-aware retries.
- [ ] Event compatibility and duplicate delivery are tested where messaging changes.
- [ ] BFF changes remain read-only composition with explicit partial failure.
- [ ] OpenAPI, Bruno, architecture docs and current-status docs match actual behavior.
- [ ] No temporary bypass, fabricated state, credential or debugging artifact remains.

Run the focused module checks and every affected integration layer. For initialization, encounter or settlement changes, exercise the critical end-to-end scenario in `verification/verification.md`, including retries and duplicate delivery.
