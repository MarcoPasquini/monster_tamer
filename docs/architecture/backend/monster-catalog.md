# Monster Catalog Service & Shared Stat-Scaling Module

## Overview

The **Monster Catalog** service (`backend/services/monster-catalog`, Maven artifact `monster-catalog-service`) is the authoritative source of global, immutable game definitions for:

1. **Monster species**: stable identifiers, codes, names, elemental types, descriptions, logical asset keys resolved to public `imageUrl` links at the REST boundary, base statistics (`baseHp`, `baseAttack`, `baseSpeed`), and assigned abilities.
2. **Abilities**: the full set of monster abilities, each carrying its own elemental type (`ElementType`), base `power`, `accuracy`, and description.
3. **Type effectiveness matrix**: the complete matrix of `(attackingType, defendingType) -> multiplier` matchups used during encounters.

Following the domain vocabulary, **species** denote global catalog templates served via `/api/v1/catalog/species`, whereas **monsters** denote player-owned or battle-active instances managed by `collection-team-service` and `encounter-service`.

## Static asset ownership & URL resolution design

Species sprite PNGs are **not** stored as PostgreSQL BLOBs, embedded data URIs, or coupled to the React `frontend/` bundle.
Instead they are owned directly by `monster-catalog-service` under `src/main/resources/catalog-assets/species/` and served read-only via `GET /api/v1/catalog/assets/species/{fileName}` with `Cache-Control: public, max-age=31536000, immutable` behind Traefik.

PostgreSQL (`monster_catalog.monster_species.image_key`) and the domain/application layers store only the environment-independent logical asset key (such as `species/rospo.png`), guarded by both a domain invariant and a PostgreSQL `CHECK` constraint (`^species/[a-z0-9-]+\.(svg|png|webp)$`). At the inbound REST adapter boundary, `CatalogRestMapper` combines `catalog.assets.base-url` (`CATALOG_ASSETS_BASE_URL`, defaulting in Compose to `${KEYCLOAK_PUBLIC_URL}/api/v1/catalog/assets`) with `imageKey` to emit a complete `imageUrl` link (e.g. `https://localhost:8443/api/v1/catalog/assets/species/rospo.png`). Changing the public domain or migrating sprites to an external CDN / object store requires only updating `CATALOG_ASSETS_BASE_URL`.

In the Vite development environment, the catalog HTTP adapter rewrites only `/api/v1/catalog/assets/*` links to same-origin paths so asset requests use the existing dev proxy and do not bypass it for the self-signed HTTPS backend. Production and external CDN URLs remain unchanged.

## Package structure (Clean Architecture)

```text
it.uni.monstertamer.catalog/
├── domain/
│   ├── exception/DomainValidationException.kt
│   ├── model/
│   │   ├── Ability.kt
│   │   ├── ElementType.kt
│   │   ├── MonsterSpecies.kt
│   │   ├── SpeciesStats.kt
│   │   └── TypeEffectiveness.kt
│   └── policy/
│       └── TypeEffectivenessMatrix.kt
├── application/
│   ├── exception/ApplicationExceptions.kt
│   ├── port/outbound/
│   │   ├── AbilityRepository.kt
│   │   ├── SpeciesRepository.kt
│   │   └── TypeEffectivenessRepository.kt
│   ├── query/CatalogQueries.kt
│   ├── result/CatalogResults.kt
│   └── usecase/
│       ├── GetAbilityByIdUseCase.kt
│       ├── GetSpeciesByIdUseCase.kt
│       ├── GetTypeEffectivenessUseCase.kt
│       ├── ListAbilitiesUseCase.kt
│       └── ListSpeciesUseCase.kt
└── adapter/
    ├── inbound/rest/
    │   ├── CatalogAssetResource.kt
    │   ├── CatalogResource.kt
    │   ├── InternalCatalogResource.kt
    │   ├── dto/CatalogDtos.kt
    │   ├── error/
    │   │   ├── ApplicationExceptionMappers.kt
    │   │   ├── CorrelationIdFilter.kt
    │   │   └── ProblemResponses.kt
    │   └── mapper/CatalogRestMapper.kt
    ├── outbound/persistence/
    │   ├── entity/
    │   │   ├── AbilityJpaEntity.kt
    │   │   ├── MonsterSpeciesJpaEntity.kt
    │   │   ├── SpeciesAbilityJpaEntity.kt
    │   │   └── TypeEffectivenessJpaEntity.kt
    │   ├── mapper/CatalogPersistenceMapper.kt
    │   └── repository/
    │       ├── JpaAbilityRepository.kt
    │       ├── JpaSpeciesRepository.kt
    │       └── JpaTypeEffectivenessRepository.kt
    └── (wired with config/CatalogAssetsConfiguration.kt)
```

Dependencies strictly point inward:

- `domain` has zero Quarkus, Jakarta, Hibernate, or Jackson imports.
- `application` depends only on `domain`, outbound port interfaces, CDI `@ApplicationScoped`, and `@Transactional(TxType.SUPPORTS)`.
- `adapter/inbound/rest` invokes use cases and maps results to REST DTOs and RFC 9457 `application/problem+json` errors.
- `adapter/outbound/persistence` implements repository ports via Panache/Hibernate ORM against schema `monster_catalog`.

## Database schema and seed data

Flyway owns schema creation and seeding under `src/main/resources/db/migration/`:

- `V1__create_catalog_tables.sql` creates `abilities`, `monster_species`, `species_abilities`, and `type_effectiveness` with explicit check constraints, unique constraints, and foreign keys within `monster_catalog`.
- `V2__seed_catalog_data.sql` seeds the initial **7 elemental types** (`FIRE`, `WATER`, `GRASS`, `ELECTRIC`, `EARTH`, `ICE`, `NORMAL`), the **49 type-effectiveness entries** (`7 x 7`) with multipliers `0.50`, `1.00`, and `2.00`, and the original baseline catalog data.
- `V3__migrate_species_image_path_to_image_key.sql` migrates `monster_species.image_path` to `image_key` (`species/<slug>.<ext>`) and enforces `chk_monster_species_image_key`.
- `V4__add_species_ascii_art_key.sql` historically added `ascii_art_key` for legacy ASCII manifests.
- `V5__replace_catalog_species_and_remove_ascii_art.sql` drops `ascii_art_key` and replaces the seeded catalog with:
  - **65 abilities**: 7 base moves (one per `ElementType`) plus 58 species-specific moves (2 per species).
  - **29 species** (`rospo`, `falena`, `polve`, `bianca`, `aguzz`, `gaviscon`, `pipi`, `cornut`, `uciel`, `tartar`, `fixatore`, `fresella`, `margosta`, `chemini`, `lunatico`, `pallino`, `baffo`, `qumcostaram`, `claudio-amodello`, `dossier`, `ucunflitt`, `gluglu`, `grammo`, `uxxellaxo`, `greentheory`, `odisseo`, `davide`, `rocco`, `picacciu`), each using a service-owned PNG sprite (`species/<slug>.png`) and linked to 3 ordered abilities (1 type base move + 2 species-specific moves).

The schema is as follow:

```
+---------------------------------------------+
| monster_species                             |
|---------------------------------------------|
| PK  id           UUID                       |
| UQ  code         VARCHAR(64)  NOT NULL      |  chk: ^[a-z0-9-]{2,64}$
| UQ  name         VARCHAR(100) NOT NULL      |
| IDX element_type VARCHAR(16)  NOT NULL      |  chk: ElementType enum
|     description  VARCHAR(500) NOT NULL      |
|     image_key    VARCHAR(255) NOT NULL      |  chk: ^species/[a-z0-9-]+\.(svg|png|webp)$
|     base_hp      INTEGER      NOT NULL      |  chk: > 0
|     base_attack  INTEGER      NOT NULL      |  chk: > 0
|     base_speed   INTEGER      NOT NULL      |  chk: > 0
+---------------------------------------------+
       | 1
       | fk_species_abilities_monster_species (ON DELETE CASCADE)
       v *
+---------------------------------------------+
| species_abilities  (tabella ponte M:N)      |
|---------------------------------------------|
| PK,FK species_id UUID         NOT NULL      |
| PK,FK ability_id UUID         NOT NULL      |
| UQ*   slot_order INTEGER      NOT NULL      |  chk: >= 1  (*UQ su (species_id, slot_order))
+---------------------------------------------+
       ^ *
       | fk_species_abilities_abilities (ON DELETE CASCADE)
       | 1
+---------------------------------------------+
| abilities                                   |
|---------------------------------------------|
| PK  id           UUID                       |
| UQ  code         VARCHAR(64)  NOT NULL      |  chk: ^[a-z0-9-]{2,64}$
| UQ  name         VARCHAR(100) NOT NULL      |
| IDX element_type VARCHAR(16)  NOT NULL      |  chk: ElementType enum
|     power        INTEGER      NOT NULL      |  chk: > 0
|     accuracy     INTEGER      NOT NULL      |  chk: BETWEEN 1 AND 100
|     description  VARCHAR(500) NOT NULL      |
+---------------------------------------------+


+---------------------------------------------+
| type_effectiveness                          |
|---------------------------------------------|
| PK  attacking_type VARCHAR(16) NOT NULL     |  chk: ElementType enum
| PK  defending_type VARCHAR(16) NOT NULL     |  chk: ElementType enum
|     multiplier     NUMERIC(4,2) NOT NULL    |  chk: IN (0.50, 1.00, 2.00)
+---------------------------------------------+
```

### Type effectiveness matrix

| Attacker \ Defender | FIRE | WATER | GRASS | ELECTRIC | EARTH | ICE | NORMAL |
|---|---:|---:|---:|---:|---:|---:|---:|
| **FIRE** | 0.5 | 0.5 | 2.0 | 1.0 | 0.5 | 2.0 | 1.0 |
| **WATER** | 2.0 | 0.5 | 0.5 | 1.0 | 2.0 | 0.5 | 1.0 |
| **GRASS** | 0.5 | 2.0 | 0.5 | 1.0 | 2.0 | 0.5 | 1.0 |
| **ELECTRIC** | 1.0 | 2.0 | 0.5 | 0.5 | 0.5 | 1.0 | 1.0 |
| **EARTH** | 2.0 | 0.5 | 0.5 | 2.0 | 1.0 | 1.0 | 1.0 |
| **ICE** | 0.5 | 0.5 | 2.0 | 1.0 | 2.0 | 0.5 | 1.0 |
| **NORMAL** | 1.0 | 1.0 | 1.0 | 1.0 | 0.5 | 1.0 | 1.0 |

Using `NUMERIC(4, 2)` in PostgreSQL mapped to `BigDecimal` in JPA and validated against `{0.5, 1.0, 2.0}` in the domain prevents floating-point drift and guarantees exact multipliers.

## REST endpoints & security

All public routes are mounted under `/api/v1/catalog` and forwarded unchanged by Traefik. Catalog data endpoints require RS256 JWT validation (via Keycloak's realm JWKS endpoint and the centralized `service-auth` library) plus `@RequireGameAccess(scope = AuthConstants.SCOPE_GAME_READ)`, while static species sprites under `/api/v1/catalog/assets/species/{fileName}` are publicly readable (`GET`) so browser image loads and external caches can fetch immutable assets without bearer headers. Internal species lookup (`GET /internal/v1/catalog/species/{speciesId}`) is not routed through Traefik and requires `@RequireServiceClient(audience = "monster-catalog-internal", scope = "catalog:read", clients = ["collection-team"])`:

| Method & Path | Query / Path Parameters | Auth | Success Response | Error Cases (`application/problem+json`) |
|---|---|---|---|---|
| `GET /api/v1/catalog/species` | `type` (optional `ElementType`), `name` (optional substring) | Bearer JWT (`game:read`) | `200` `SpeciesCatalogResponse` | `400 VALIDATION_FAILED`, `401`, `403 INSUFFICIENT_SCOPE` |
| `GET /api/v1/catalog/species/{speciesId}` | `speciesId` (UUID) | Bearer JWT (`game:read`) | `200` `SpeciesResponse` | `400 VALIDATION_FAILED`, `401`, `403`, `404 SPECIES_NOT_FOUND` |
| `GET /api/v1/catalog/assets/species/{fileName}` | `fileName` (`<slug>.(png\|webp\|svg)`) | Public (`GET`) | `200` immutable species sprite image | `400 VALIDATION_FAILED`, `404 RESOURCE_NOT_FOUND` |
| `GET /api/v1/catalog/abilities` | `type` (optional `ElementType`) | Bearer JWT (`game:read`) | `200` `AbilityCatalogResponse` | `400 VALIDATION_FAILED`, `401`, `403` |
| `GET /api/v1/catalog/abilities/{abilityId}` | `abilityId` (UUID) | Bearer JWT (`game:read`) | `200` `AbilityResponse` | `400 VALIDATION_FAILED`, `401`, `403`, `404 ABILITY_NOT_FOUND` |
| `GET /api/v1/catalog/type-effectiveness` | `attackingType`, `defendingType` (both optional) | Bearer JWT (`game:read`) | `200` `TypeEffectivenessResponse` | `400 VALIDATION_FAILED`, `401`, `403` |

Observability & contract endpoints exposed internally on HTTPS port `8443`:

- `/q/openapi` (SmallRye OpenAPI 3.1 schema, exported snapshot in [monster-catalog-openapi.yaml](../../openapi/monster-catalog-openapi.yaml))
- `/q/health/ready` and `/q/health/live` (SmallRye Health)
- `/q/metrics` (Micrometer Prometheus metrics)

`JpaSpeciesRepository` escapes `\`, `%`, and `_` in `LIKE` name queries to prevent wildcard injection. `CorrelationIdFilter` validates or generates `X-Correlation-ID` across requests and Problem Details payloads.

## Shared Kotlin stat-scaling module (`backend/libs/monster-stats`)

`it.uni.monstertamer:monster-stats` is a small pure-Kotlin library (`kotlin-stdlib` only, zero Quarkus, JPA, Hibernate, Jakarta, or Jackson dependencies) meant to be imported by both `collection-team-service` and `encounter-service`.

### Scaling policy (`MonsterStatScalingPolicy`)

For `level` in `1..100` and positive `BaseStats(hp, attack, speed)`:

$$\text{maxHp}(\text{base}, L) = \text{baseHp} + \left\lfloor \frac{\text{baseHp} \cdot 15 \cdot (L - 1)}{100} \right\rfloor + 4(L - 1)$$

$$\text{attack}(\text{base}, L) = \text{baseAttack} + \left\lfloor \frac{\text{baseAttack} \cdot 10 \cdot (L - 1)}{100} \right\rfloor + 2(L - 1)$$

$$\text{speed}(\text{base}, L) = \text{baseSpeed} + \left\lfloor \frac{\text{baseSpeed} \cdot 10 \cdot (L - 1)}{100} \right\rfloor + 2(L - 1)$$

The maxHp grows faster than attack to avoid encounters of high level to end up in one attack.

Design properties:

1. **Level-1 identity**: `scale(base, 1)` returns the exact `baseHp`, `baseAttack`, and `baseSpeed` defined in the catalog.
2. **Pure 64-bit integer arithmetic**: uses `Long` intermediates and integer division, avoiding IEEE-754 floating-point variance across runtimes.
3. **Strict monotonicity**: every level-up strictly increases `maxHp` (at least `+4`), `attack` (at least `+2`), and `speed` (at least `+2`), even for small base stats.
4. **Archetype preservation**: tanks gain more HP per level than speedsters, preserving tactical role differentiation at higher levels.

## Verification and how to run tests

### Test suite overview

- **Shared module unit & isolation tests** (`backend/libs/monster-stats`):
  - `MonsterStatScalingPolicyTest`: verifies level-1 identity, deterministic reference scaling across levels 1–100, strict monotonicity across archetypes, repeatability, and invalid-bound rejection.
  - `MonsterStatsArchitectureTest`: ArchUnit rule proving zero Quarkus, Jakarta, Hibernate, Jackson, or JDBC dependencies.
- **Catalog domain & application unit tests** (`backend/services/monster-catalog`):
  - `CatalogDomainModelsTest` & `TypeEffectivenessMatrixTest`: fast framework-free unit tests validating domain invariants (logical `imageKey` restrictions, non-empty distinct abilities, positive stats, accuracy bounds, complete 7×7 matrix).
  - `CatalogUseCasesTest`: verifies filtering, normalization, not-found exceptions, and validation errors against in-memory fake repositories.
- **Clean Architecture enforcement** (`CatalogArchitectureTest`):
  - ArchUnit checks verifying domain purity, application isolation from adapters/JPA/REST/Jackson, and no cross-calls between REST and persistence packages.
- **PostgreSQL & Flyway integration tests** (`CatalogPersistenceTest`, `@QuarkusTest`):
  - Boots a real disposable PostgreSQL 18 container via Testcontainers, applies `V1` through `V5` Flyway migrations, verifies Hibernate schema validation, verifies all 29 species / 65 abilities / 49 effectiveness entries, checks cross-module `MonsterStatScalingPolicy` compatibility across all seeded species, and asserts PostgreSQL `CHECK`/`UNIQUE` constraint rejections.
- **REST, JWT Security, OpenAPI & Static Asset integration tests** (`CatalogApiTest`, `@QuarkusTest`):
  - Exercises every REST endpoint with RestAssured for valid queries, filters, `LIKE` wildcard escaping, `400 VALIDATION_FAILED`, `404 SPECIES_NOT_FOUND` / `ABILITY_NOT_FOUND` / `RESOURCE_NOT_FOUND`, `401` (missing, malformed, expired, wrong-issuer, wrong-audience, tampered RS256 JWTs), `403 INSUFFICIENT_SCOPE` (`game:read` required), OpenAPI/health/metrics exposure, and fetches every species `imageUrl` over HTTP to verify PNG delivery and immutable caching headers.
- **Packaged artifact integration test** (`CatalogPackagedIT`, `@QuarkusIntegrationTest`):
  - Runs via Maven Failsafe against the built `quarkus-run.jar` and disposable PostgreSQL container, including HTTP retrieval of the packaged species `imageUrl`.
- **Full-stack Gateway + NGINX + PostgreSQL + Keycloak smoke & Bruno tests**:
  - `infra/scripts/smoke-test.sh` and `docs/bruno/monster-tamer-catalog/` verify OAuth PKCE token retrieval, Traefik HTTPS routing (`/api/v1/catalog/*`), Problem Details error payloads, and species sprite delivery via the `imageUrl` links returned by Monster Catalog.

### Running the tests

Run the unit, architecture, PostgreSQL persistence, REST/JWT integration, packaged JAR IT, and Detekt checks for `monster-stats` and `monster-catalog-service`:

```bash
./mvnw -B -ntp -pl backend/libs/monster-stats,backend/services/monster-catalog verify
```

Run the entire backend multi-module suite (`monster-stats`, `service-auth`, `player-profile-service`, `monster-catalog-service`, `collection-team-service`, `encounter-service`, `economy-progression-service`, `encounter-history-service`, `game-bff`):

```bash
./mvnw -B -ntp clean verify
```

Verify the full Docker Compose stack (Traefik + Keycloak + all 6 domain services + Game BFF + PostgreSQL + RabbitMQ + NGINX):

```bash
./infra/scripts/generate-local-secrets.sh
docker compose up --build --detach --wait
./infra/scripts/smoke-test.sh
```

> **PostgreSQL provisioning on existing volumes**: `compose.yaml` starts PostgreSQL via `infra/postgres/postgres-entrypoint.sh`, which runs `infra/postgres/provision-roles.sh` before reporting healthy (`keycloak`, `player-profile`, `monster-catalog`, `collection-team`, `encounter`, `economy-progression`, and `encounter-history` wait on `postgres: service_healthy`), automatically creating missing roles/schemas and converging passwords, schema ownership, and `search_path` on already-initialized `postgres-data` volumes.
