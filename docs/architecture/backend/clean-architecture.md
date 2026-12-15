# Monster Tamers — Backend Clean Architecture

## Purpose

This document defines the internal architecture of every Quarkus deployable. Microservice boundaries define deployment and data ownership; Clean Architecture defines dependency direction inside one deployable.

The objective is not to maximize the number of interfaces or Maven modules. The objective is to keep business rules testable, isolate technology choices and make service ownership difficult to violate accidentally.

## Core dependency rule

**Dependencies point inward. Domain code depends on no outer layer. Application code depends on domain and its own abstractions. Adapters depend inward to implement ports or invoke use cases.**

```text
REST request / message / scheduled trigger
                  |
                  v
          inbound adapter
                  |
                  v
          application use case  --------> domain model and policies
                  |
                  v
          outbound port interface
                  ^
                  |
          outbound adapter
                  |
                  v
 PostgreSQL / RabbitMQ / another service / clock / random source
```

An outbound port is declared by the application layer because the application defines what it needs. The infrastructure implementation depends on that port; the application does not depend on the implementation.

## Repository and Maven structure

The repository contains one parent Maven build and one module per backend deployable.

```text
monster_tamer/
├── pom.xml                         # Maven aggregator/common version management
├── frontend/
├── backend/
│   ├── pom.xml                     # Backend parent and shared build configuration
│   ├── libs/
│   │   ├── monster-stats/          # Pure Kotlin deterministic stat-scaling policy
│   │   └── service-auth/           # Centralized Keycloak OIDC config, @RequireGameAccess, @RequireServiceClient, JwtClaims, test-jar
│   ├── game-bff/
│   └── services/
│       ├── player-profile/
│       ├── monster-catalog/
│       ├── collection-team/
│       ├── encounter/
│       ├── economy-progression/
│       └── encounter-history/
└── docs/
```

The root and backend parent POMs use `pom` packaging. Each service and the BFF is an independently packaged Quarkus application with its own container image, configuration, health checks and migrations.

### Module granularity

Start with one Maven module per deployable, not separate Maven modules for domain, application and every adapter. Separate modules for every layer would create excessive build and navigation overhead across seven Quarkus deployables (six domain services plus Game BFF, alongside Keycloak).

Dependency direction is enforced through package design and architecture tests described in `../verification/verification.md`. A layer may be extracted into its own Maven module later only when compiler-enforced isolation provides a concrete benefit.

### Dependencies

The parent manages versions; each child declares only what it uses. Keycloak must not receive RabbitMQ, gameplay or catalog dependencies merely because another service needs them.

Backend-wide initial choices are:

- Kotlin and blocking Quarkus REST.
- Blocking Hibernate ORM with Panache where relational persistence is required.
- Jackson for REST/JSON, with one consistent serialization approach.
- Quarkus OIDC (`quarkus-oidc` / `quarkus-oidc-client`) centralized through `backend/libs/service-auth` for local Keycloak JWT verification, declarative player/service authorization, and service-to-service client credentials.
- RabbitMQ only in services that publish or consume integration events.
- No Redis dependency until a measured caching requirement justifies it.

Do not include blocking and reactive Panache in the same service, and do not include both Jackson and Kotlin Serialization as competing REST serializers.

## Standard package layout

The project namespace and artifact naming are defined in `conventions.md`. The following example uses Encounter:

```text
it.uni.monstertamer.encounter/
├── domain/
│   ├── model/
│   ├── policy/
│   ├── event/
│   └── exception/
├── application/
│   ├── usecase/
│   ├── command/
│   ├── query/
│   ├── result/
│   └── port/
│       └── outbound/
├── adapter/
│   ├── inbound/
│   │   ├── rest/
│   │   │   ├── dto/
│   │   │   ├── mapper/
│   │   │   └── error/
│   │   └── messaging/
│   └── outbound/
│       ├── persistence/
│       │   ├── entity/
│       │   ├── repository/
│       │   └── mapper/
│       ├── client/
│       └── messaging/
└── config/
```

Use `inbound` and `outbound`, not `in` and `out`: `in` is a Kotlin keyword. Empty packages should not be created preemptively. For example, Monster Catalog may need no inbound messaging package.

Within a large layer, subpackages may be grouped by business concept, such as `domain/model/team` and `domain/model/monster`. Do not create global packages named `util`, `misc`, `common` or `helpers` for unrelated code.

## Layer responsibilities

### Domain

The domain layer contains:

- Entities, aggregate roots and value objects.
- Business invariants and meaningful state transitions.
- Pure domain policies such as damage and turn-order calculations.
- Domain events and domain-specific rule violations.

The domain layer must not import:

- Quarkus, CDI or Jakarta REST.
- JPA, Hibernate or Panache.
- Jackson or Kotlin Serialization.
- RabbitMQ or REST-client APIs.
- Environment configuration or application-specific REST DTOs.

Domain code may use Kotlin standard-library types. Identifiers, coin amounts, versions and game dates can be strongly typed where doing so prevents invalid mixing.

Domain objects expose business behavior instead of unrestricted mutation:

```kotlin
wallet.debit(amount, operationReference)
team.replaceMonster(slot, replacement)
encounter.executeAction(action)
ownedMonster.knockDown(now)
```

These signatures are illustrative; the persisted action log and transaction coordination remain application/persistence concerns.

### Application

The application layer implements one use case per meaningful intention. Examples include:

- `UpdateMyProfileUseCase`.
- `InitializeGameUseCase`.
- `SaveTeamUseCase`.
- `StartEncounterUseCase`.
- `ExecuteEncounterActionUseCase`.
- `ClaimDailyBonusUseCase`.
- `HealOwnedMonsterUseCase`.
- `AdvanceEncounterSettlementUseCase`.

Application responsibilities are:

1. Receive a validated application command or query.
2. Load required state through outbound ports.
3. Invoke domain behavior and policies.
4. Coordinate local aggregates and external gateways.
5. Define transaction and idempotency boundaries.
6. Persist state and outbox records through ports.
7. Return an application result or raise a stable application/domain error.

Application commands and results are not HTTP DTOs. For example, `ExecuteActionRequest` belongs to REST, while `ExecuteEncounterActionCommand` belongs to the application. A mapper translates between them.

### Inbound interfaces

Do not create an interface for every use case by default. A concrete `StartEncounterUseCase` may be called directly by REST and messaging adapters. An inbound interface is introduced only when it provides actual substitutability or isolation value.

This avoids the uninformative pattern of `StartEncounterService`, `StartEncounterServiceImpl` and one caller for every operation.

### Outbound ports

Outbound interfaces express application needs. Typical names are:

- `EncounterRepository` for local state.
- `TeamGateway` for Collection & Team interactions.
- `CatalogGateway` for species reference data.
- `IntegrationEventPublisher` or an outbox-specific port for publication.
- `Clock` for current time and `GameClock` for configured game-date calculations.
- `RandomSource` for opponent generation.

Repository ports return domain/application models, never JPA entities. Gateway ports return application-facing data, never generated REST-client response classes.

### Adapter layer

Adapters contain all technology-specific translation.

**Inbound REST adapters:**

- Authenticate at the resource-service boundary and derive player identity from verified JWT claims.
- Validate request syntax and bean-validation constraints.
- Map request DTOs to application commands.
- Invoke exactly the appropriate use case.
- Map results to response DTOs and HTTP statuses.
- Map errors to Problem Details without exposing stack traces.

**Inbound messaging adapters:**

- Validate the event envelope and schema version.
- Translate the event into an application command.
- Delegate idempotent processing to the application/consumer adapter.
- Acknowledge only after the required local transaction commits.
- Route exhausted retries to the configured dead-letter mechanism.

**Persistence adapters:**

- Define JPA entities, constraints and mappings.
- Implement application repository ports.
- Map between JPA entities and domain/application models.
- Execute queries, locking and optimistic-concurrency handling.
- Never return persistence entities from REST responses.

**External client adapters:**

- Use typed Quarkus REST clients.
- Implement application gateway ports.
- Apply explicit connect/read timeouts and bounded retry policy.
- Propagate correlation and authorization context.
- Translate remote failures into application-level failures without losing their retryable/non-retryable distinction.

**Outbound messaging adapters:**

- Serialize versioned integration contracts.
- Relay committed outbox records.
- Mark publication only after the broker confirms it according to the chosen publisher mechanism.
- Preserve aggregate/operation identifiers and correlation metadata.

### Configuration/composition root

`config` contains the small amount of wiring that cannot be expressed through normal CDI discovery: producers for clocks, random sources, object mappers, named clients or integration-specific configuration.

Configuration may depend on outer interfaces and implementations to wire them together. Domain and application code must not depend on `config`.

## Dependency matrix

| Source | May depend on | Must not depend on |
|---|---|---|
| Domain | Kotlin standard library, domain itself | Application, adapters, config, frameworks, persistence |
| Application | Domain, application ports and models | Concrete adapters, JPA entities, REST DTOs, RabbitMQ APIs |
| Inbound adapter | Application, domain only where mapping requires it | Outbound persistence implementations, other services' internals |
| Outbound adapter | Application ports, domain/application models required for mapping | REST resources or inbound messaging adapters |
| Config | Interfaces and implementations needed for wiring | Business rules |

CDI annotations and `@Transactional` are an explicitly accepted pragmatic exception in the application layer. The domain remains framework-free.

## Transaction boundaries

Transaction boundaries belong at the application use-case boundary, not in REST resources and not in arbitrary repository methods.

For a local command:

1. The inbound adapter maps the request and calls the use case.
2. The use case starts or joins the required transaction.
3. State, idempotency/operation records and outbox records are committed together.
4. The adapter maps the committed result to HTTP or messaging acknowledgment.

Examples of one local transaction are:

- Wallet debit + ledger entry + purchase-operation state update.
- Daily claim + streak update + wallet credit + ledger entry.
- Encounter action + new state + terminal outbox event.
- Team update + ownership/eligibility validation with required locks or version checks.
- History insert + processed-event record.

A remote REST call must not be made while assuming that the local database transaction can also commit atomically in the remote service. Durable workflow state is committed before attempting the next distributed step, as detailed in `../workflows/workflows.md`.

### Pragmatic annotation policy

`@Transactional` is permitted on application use cases to avoid inventing a custom unit-of-work framework. It must not appear on domain entities. Repository implementations participate in the use-case transaction rather than silently starting unrelated transactions.

## Persistence style

Use Panache repositories or Hibernate APIs inside outbound persistence adapters. Domain classes must not extend `PanacheEntity` or carry `@Entity` annotations.

A typical persistence path is:

```text
EncounterRepository                  application port
        ^
        |
JpaEncounterRepository               adapter implementation
        |
EncounterJpaEntity                   persistence representation
        |
PostgreSQL encounter schema
```

Separate mappers handle differences between domain behavior and relational representation. JSONB encounter snapshots may be mapped through dedicated persistence DTOs; those DTOs remain in the persistence adapter.

Each service owns its schema migrations and database credentials. No adapter may query another service's schema, even when both schemas share a PostgreSQL instance.

## REST and error handling

REST resources are thin. They do not calculate prices, validate team composition through ad hoc queries, update wallets or publish settlement events directly.

Use a centralized error-mapping mechanism to produce `application/problem+json`. Stable machine-readable error codes are part of the API contract. Domain rule violations must not be exposed as generic HTTP 500 responses.

Status and idempotency conventions are specified in `conventions.md`.

## Messaging and outbox structure

A publishing service owns:

1. Its business state tables.
2. Its outbox table.
3. The application transaction that writes both.
4. An outbound relay that publishes uncommitted-to-broker records after database commit.
5. Versioned event contracts.

A consuming service owns its processed-event or idempotent operation record. It acknowledges the broker only after committing its local effects and duplicate-detection record.

The BFF does not publish domain events. Scheduled outbox relays and workflow retry jobs are infrastructure/application triggers, not domain aggregates.

## Cross-service calls

A service exposes an application gateway port when it needs an immediate response from another service. The implementation is an outbound REST client adapter.

Examples:

- Encounter uses `TeamGateway` to validate and snapshot the active team.
- Economy uses `CollectionGateway` to validate/apply purchase and settlement operations.
- Game BFF uses query gateways for profile, roster, wallet, active encounter and history.

Avoid long synchronous chains. A request should not travel Browser → BFF → Economy → Collection → Catalog → Encounter for one command. Workflow orchestration belongs to the designated domain service, while the BFF primarily performs query composition.

No shared service base class should hide these interactions. Each dependency must be visible in the consuming service's application ports and configuration.

## Shared code and contracts

Do not create a general `common` module at project startup. Specifically prohibited are shared:

- JPA entities or repositories.
- Domain aggregates and business policies.
- Database access helpers that cross service ownership.
- Generic controllers, managers or service base classes.
- Mutable global state and utility singletons.

Small, stable technical libraries may be introduced after repeated duplication is demonstrated. Their dependencies and release impact must then be documented.

The shared pure-Kotlin library `backend/libs/monster-stats` (`it.uni.monstertamer:monster-stats`) is an explicitly permitted deterministic policy module with zero Quarkus, persistence, or serialization dependencies. It encapsulates the canonical level-scaling formula (`MonsterStatScalingPolicy`) imported by both `collection-team-service` and `encounter-service` so monster max HP, attack, and speed remain identical across roster and battle contexts.

The technical library `backend/libs/service-auth` (`it.uni.monstertamer:service-auth`) centralizes Keycloak OIDC resource-server configuration (`META-INF/microprofile-config.properties`), conditional OIDC client configuration (`KeycloakOidcClientConfigInterceptor`), player-route authorization (`@RequireGameAccess`), internal service-token authorization (`@RequireServiceClient`), verified JWT claim extraction (`JwtClaims` / `AuthenticatedPlayerResolver`), and test-only RS256 JWT helpers (`KeycloakTestTokens` packaged exclusively in its `test-jar`). It contains no gameplay contracts, persistence, token signing keys, or service base classes. Outbound service-token acquisition/caching and user-token propagation use the standard Quarkus `@OidcClientFilter` and `@AccessToken` extensions directly in each service's outbound adapter. Keycloak remains the only token issuer.

OpenAPI documents describe REST contracts and support generated clients. Versioned integration-event schemas describe RabbitMQ payloads. Contract sharing does not imply sharing domain implementations.

## Standard service resources

A persistent service module normally contains:

```text
src/main/kotlin/                  # Packages described above
src/main/resources/
├── application.properties        # Non-secret defaults and Quarkus configuration
└── db/migration/                 # Service-owned versioned migrations, when applicable
src/test/kotlin/                  # Package-mirroring unit and Quarkus tests
```

The BFF has no domain schema or gameplay migrations. Secrets are environment/deployment configuration, never committed defaults.

## Architecture tests

Architecture tests should fail when:

- Domain imports application, adapter, JPA, REST or serialization frameworks.
- Application imports concrete adapters, JPA entities or REST DTOs.
- A REST resource directly uses a repository implementation.
- A JPA entity is used as a REST response.
- One service imports another service's domain or persistence packages.

The executable strategy and complementary test layers are defined in `../verification/verification.md`.

## Implementation checklist for a new service

1. Use the artifact, package and schema names in `conventions.md`.
2. Declare only required Quarkus dependencies.
3. Identify the service's bounded context and authoritative state.
4. Identify use cases before creating REST resources.
5. Place business invariants in appropriate domain models.
6. Declare outbound ports in application code.
7. Implement persistence, client and messaging adapters outside the domain.
8. Keep web DTOs, application commands and persistence entities separate.
9. Put local transaction and idempotency boundaries in application use cases.
10. Add migrations and database constraints for local invariants.
11. Add architecture tests and domain unit tests.
12. Add contract/integration tests for external interactions.
13. Expose health, metrics and correlation-aware logging without sensitive payloads.

## Anti-patterns

- `Resource → Repository → JPA entity → JSON response` with no application or domain rule enforcement.
- One `GameService` class coordinating all backend behavior.
- An interface plus `Impl` for every class regardless of need.
- Rich-looking domain objects whose behavior is entirely implemented in adapters.
- Sharing entities to avoid writing mappers.
- Starting reactive and blocking persistence in the same service without an explicit design.
- Making remote calls inside code that assumes a distributed database commit exists.
- Treating Clean Architecture as a substitute for correct microservice ownership.
