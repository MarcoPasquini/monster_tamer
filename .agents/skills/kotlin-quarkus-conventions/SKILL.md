---
name: kotlin-quarkus-conventions
description: Apply Monster Tamers Kotlin, Quarkus, Maven, naming, package, REST/JSON, Problem Details, PostgreSQL/Flyway, event, configuration, and backend testing conventions when writing or reviewing backend code.
---

# Kotlin and Quarkus conventions

Use this skill with `backend-architecture`. Architecture decides where behavior belongs; this skill defines how the implementation should look.

The canonical details are in `docs/architecture/backend/conventions.md` and `docs/architecture/backend/clean-architecture.md`. Match the nearest existing module when a style is not specified here.

## Toolchain and dependencies

- Use the Maven wrapper (`./mvnw`), the parent-managed dependency versions and the JDK/Kotlin/Quarkus versions declared in the POMs. Do not upgrade them as a side effect of a feature.
- Maven `groupId` is `it.uni.monstertamer`; replace generated `org.acme` code and greeting examples.
- Use Kotlin with blocking Quarkus REST, Jackson and blocking Hibernate ORM with Panache where persistence is needed.
- Add only dependencies used by the module. The legacy Keycloak provider must not acquire gameplay/RabbitMQ dependencies.
- Do not introduce Kotlin Serialization beside Jackson, blocking plus reactive Panache, another REST framework, Redis or RabbitMQ without an approved need.
- `backend/libs/monster-stats` remains pure Kotlin with no Quarkus, Jakarta, Hibernate, Jackson or JDBC dependencies.

## Canonical modules and packages

| Module | `artifactId` | Base package | Schema |
| --- | --- | --- | --- |
| `backend/libs/legacy-iam-user-storage` | `legacy-iam-user-storage` | `it.uni.monstertamer.legacyiam` | Reads legacy `iam` during migration |
| `backend/services/player-profile` | `player-profile-service` | `it.uni.monstertamer.profile` | `player_profile` |
| `backend/services/monster-catalog` | `monster-catalog-service` | `it.uni.monstertamer.catalog` | `monster_catalog` |
| `backend/services/collection-team` | `collection-team-service` | `it.uni.monstertamer.collection` | `collection_team` |
| `backend/services/encounter` | `encounter-service` | `it.uni.monstertamer.encounter` | `encounter` |
| `backend/services/economy-progression` | `economy-progression-service` | `it.uni.monstertamer.economy` | `economy_progression` |
| `backend/services/encounter-history` | `encounter-history-service` | `it.uni.monstertamer.history` | `encounter_history` |
| `backend/game-bff` | `game-bff` | `it.uni.monstertamer.bff` | None |
| `backend/libs/monster-stats` | `monster-stats` | `it.uni.monstertamer.stats` | None |
| `backend/libs/service-auth` | `service-auth` | `it.uni.monstertamer.serviceauth` | None |

Directories, artifacts and container names use lowercase hyphenated names with no spaces or ampersands. Images use `monster-tamer/<artifactId>`. Packages are lowercase without underscores.

Standard source layout:

```text
src/main/kotlin/<base-package>/
  domain/{model,policy,event,exception}
  application/{usecase,command,query,result,exception,port/outbound}
  adapter/inbound/rest/{dto,mapper,error}
  adapter/inbound/messaging
  adapter/outbound/persistence/{entity,repository,mapper}
  adapter/outbound/{client,messaging}
  config
src/main/resources/
  application.properties
  db/migration
src/test/kotlin/<base-package>
```

Create only packages that contain real code. Large layers may group by business concept. Never add global `util`, `misc`, `common` or `helpers` packages for unrelated behavior.

## Kotlin and file style

- Use 4-space indentation, constructor injection, trailing commas in multiline declarations/calls and no wildcard imports, matching current source.
- Name a file after its primary type, such as `ListSpeciesUseCase.kt`. Existing cohesive groups such as `CatalogDtos.kt`, `CatalogResults.kt` and `SecurityPorts.kt` are acceptable; do not split or group files just to impose a personal preference.
- Classes/interfaces/objects use `PascalCase`; functions/properties/parameters use `camelCase`; true constants use `UPPER_SNAKE_CASE`; enum entries use `UPPER_SNAKE_CASE`.
- Acronyms use ordinary casing: `EncounterId`, `JwtService`, `JpaEncounterRepository`, not `EncounterID`, `JWTService` or `JPAEncounterRepository`.
- Use singular business names for domain types and plural names for collections/results where appropriate. Boolean properties read as predicates such as `active`, `initialized` or `eligible`.
- Prefer `val`, immutable collections and explicit nullable types. Use domain behavior for protected mutation instead of unrestricted setters or `var` everywhere.
- Use `data class` for value/transport models where value semantics fit, enum/sealed types for closed states, and strongly typed IDs/amounts where they prevent meaningful mixing. Do not wrap every string mechanically.
- Avoid `!!`, mutable global state, `printStackTrace`, swallowed exceptions and broad `catch`/`runCatching` that erase stable error semantics.
- Keep functions focused and expose an `execute` method on concrete use cases. Do not create one-use inbound interfaces or uninformative `ServiceImpl` classes.
- Use `Instant` for timestamps, `LocalDate` plus the configured game timezone for game dates, and integer types for coins. Never use `Float`/`Double` for money. Use exact decimal arithmetic for persisted effectiveness multipliers where required.
- Keep randomness and time injectable/deterministic in domain and application tests. Browser values are never authoritative.

## Role-based names

| Role | Pattern | Example |
| --- | --- | --- |
| REST resource | `*Resource` | `EncounterResource` |
| HTTP request/response | `*Request`, `*Response` | `ExecuteActionRequest` |
| Use case | `*UseCase` | `StartEncounterUseCase` |
| Application command/query | `*Command`, `*Query` | `StartEncounterCommand` |
| Application result | `*Result` or precise business result | `ClaimDailyBonusResult` |
| Local persistence port | `*Repository` | `EncounterRepository` |
| Remote service port | `*Gateway` | `TeamGateway` |
| JPA adapter | `Jpa*Repository` | `JpaEncounterRepository` |
| Persistence entity | `*JpaEntity` | `EncounterJpaEntity` |
| REST client adapter | `Rest*Gateway` | `RestTeamGateway` |
| Domain rule | Business-specific `Policy`/`Calculator` | `TurnOrderPolicy` |
| Domain event | Past-tense fact | `EncounterCompleted` |
| Integration contract | Past tense plus major | `EncounterCompletedV1` |
| Consumer | `*Consumer` | `EncounterCompletedConsumer` |
| Mapper | `*Mapper` | `EncounterPersistenceMapper` |

Reserve `Service` for a genuine domain/application service that is not a use case. Avoid `Manager`, `Helper`, `Data`, `Info`, `Stuff`, `Common`, catch-all `Util` and technology-free `Impl` names.

## REST, JSON and errors

- Public paths start with `/api/v1`, use plural resource nouns and lowercase `kebab-case` segments. Document path placeholders as `camelCase` (`{encounterId}`).
- Services receive the full path; Traefik does not strip `/api/v1`. Keycloak OIDC and discovery retain `/realms/monster-tamer/*`.
- `POST` creates/executes commands, `PUT` replaces a complete representation and `PATCH` performs a defined partial update. `GET`/`HEAD` never mutate game state.
- JSON properties are `camelCase`, IDs are canonical UUID strings unless documented otherwise, instants are ISO-8601 with offset, and game dates are `YYYY-MM-DD`.
- Define PATCH absence versus explicit null in OpenAPI. Never expose password hashes, secrets or persistence-only fields.
- OAuth protocol fields intentionally remain snake_case. Token responses include `Cache-Control: no-store`; do not force them into the normal JSON naming rule.

Use RFC 9457 `application/problem+json` with standard fields plus stable `code`, `correlationId` and optional `fieldErrors`. Centralize error mapping and keep stack traces/internal details out of responses.

| Status | Meaning |
| --- | --- |
| `400` | Malformed syntax or structurally invalid parameters |
| `401` | Missing, invalid or expired authentication |
| `403` | Authenticated but insufficient scope/permission/ownership |
| `404` | Missing resource or resource hidden by disclosure policy |
| `409` | Stale version, operation conflict or key reuse with a different fingerprint |
| `422` | Syntactically valid request violates a domain rule |
| `429` | Rate limit |
| `500` | Unexpected sanitized server failure |
| `502`/`503` | Invalid/failed upstream or temporarily unavailable required capability |

A valid repeated idempotent request returns its original result; it is not automatically a conflict. OAuth protocol errors retain standard `error`/`error_description` semantics, and errors are never redirected to an unvalidated URI.

Use `Idempotency-Key` or the specified `commandId`/natural key for retryable mutations. Propagate `X-Correlation-ID` separately. Configure explicit client connect/read timeouts and bounded retries; never automatically retry a non-idempotent command without protection.

## Persistence, migrations and events

- Tables/columns use `snake_case`; tables are normally plural. Primary keys are `id`; references use the singular concept plus `_id`.
- Constraints/indexes use `uq_<table>_<columns>`, `idx_<table>_<columns_or_purpose>`, `chk_<table>_<rule>` and `fk_<table>_<referenced_table>`.
- Instants use PostgreSQL `TIMESTAMP WITH TIME ZONE` with UTC application handling. Game dates use SQL `DATE`.
- Each service owns `src/main/resources/db/migration/V<n>__snake_case.sql`. Never reuse a version or edit a migration after promotion; roll forward with a new migration.
- Do not rely on unrestricted Hibernate auto-update for production schema creation. Test migrations from an empty real PostgreSQL database.
- Parameterize queries and escape user-controlled `LIKE` wildcards where literal substring matching is intended.
- Foreign keys stay within one service-owned schema. Cross-service references are stable identifiers validated through behavior/contracts.

Integration event types are lowercase dot-separated past-tense names ending in the major version (`encounter.completed.v1`). Kotlin types use `EncounterCompletedV1`. Envelopes include event identity/version, occurrence time, aggregate ID, correlation/causation and minimal payload. Preserve compatibility within a major; create a new major for breaking type/meaning changes.

The baseline exchange is durable topic `monster-tamer.events`; queue names identify consumer and purpose, with `.dlq` for dead letters. Acknowledge only after local commit. Do not add an event without a real consumer or diagnostic need.

## Configuration and observability

- Environment variables use `UPPER_SNAKE_CASE`; prefer Quarkus-standard property names and environment mappings.
- Non-secret defaults belong in `application.properties`/documented Compose configuration. Credentials, JWT keys and broker secrets come from the deployment secret mechanism.
- Browser/Vite values are public only. Keep the game timezone as one explicit backend setting.
- Use structured logs with service/correlation and operation/encounter IDs where useful. Never log credentials, tokens or sensitive request bodies.
- Preserve health, readiness, metrics and OpenAPI behavior when changing a service.

## Tests and commands

Use existing JUnit 5 assertions, RestAssured, ArchUnit and Quarkus/Testcontainers patterns. Do not replace them with a new test stack without a separate decision.

- Unit tests: `<ClassUnderTest>Test`, with descriptive backtick function names.
- Packaged/integration tests: `<Feature>IT` using the established Failsafe convention.
- Architecture tests: `<Boundary>ArchitectureTest`.
- Contract tests: `<ProviderOrConsumer>ContractTest`.
- Mirror the package under test where practical. Use fakes for application coordination and real disposable infrastructure for constraints, transactions, migrations and messaging.

```bash
./mvnw -B -ntp clean verify
./mvnw -B -ntp -pl backend/libs/legacy-iam-user-storage verify
./mvnw -B -ntp -pl backend/services/monster-catalog verify
./mvnw -B -ntp -pl backend/libs/monster-stats verify
./mvnw -B -ntp -pl backend/libs/service-auth verify
./mvnw -B -ntp -pl backend/game-bff test
```

A backend change is not complete after compilation. Prove affected domain rules, application coordination, architecture boundaries, REST ownership/error contracts and real persistence/message behavior. Keep tracked OpenAPI snapshots and Bruno requests synchronized with implemented routes.
