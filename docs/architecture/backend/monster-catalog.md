# Monster Catalog Service & Shared Stat-Scaling Module

## Overview

The **Monster Catalog** service (`backend/services/monster-catalog`, Maven artifact `monster-catalog-service`) is the authoritative source of global, immutable game definitions for:

1. **Monster species**: stable identifiers, codes, names, elemental types, descriptions, logical asset keys resolved to public `imageUrl` links at the REST boundary, base statistics (`baseHp`, `baseAttack`, `baseSpeed`), and assigned abilities.
2. **Abilities**: the full set of monster abilities, each carrying its own elemental type (`ElementType`), base `power`, `accuracy`, and description.
3. **Type effectiveness matrix**: the complete matrix of `(attackingType, defendingType) -> multiplier` matchups used during encounters.

Following the domain vocabulary, **species** denote global catalog templates served via `/api/v1/catalog/species`, whereas **monsters** denote player-owned or battle-active instances managed by `collection-team-service` and `encounter-service`.

## Static asset ownership & URL resolution design

Images and ASCII manifests are **not** stored as PostgreSQL BLOBs, embedded data URIs, or coupled to the React `frontend/` bundle.
Instead they are owned directly by `monster-catalog-service` under `src/main/resources/catalog-assets/species/` and served read-only via `GET /api/v1/catalog/assets/species/{fileName}` with `Cache-Control: public, max-age=31536000, immutable` behind Traefik.

PostgreSQL (`monster_catalog.monster_species.image_key`) and the domain/application layers store only the environment-independent logical asset key (such as `species/pyrokit.svg`), guarded by both a domain invariant and a PostgreSQL `CHECK` constraint (`^species/[a-z0-9-]+\.(svg|png|webp)$`). At the inbound REST adapter boundary, `CatalogRestMapper` combines `catalog.assets.base-url` (`CATALOG_ASSETS_BASE_URL`, defaulting in Compose to `${KEYCLOAK_PUBLIC_URL}/api/v1/catalog/assets`) with `imageKey` to emit a complete `imageUrl` link (e.g. `https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg`). Changing the public domain or migrating sprites to an external CDN / object store requires only updating `CATALOG_ASSETS_BASE_URL`.

### Versioned ASCII art manifests

Each species also has an `ascii_art_key` such as `species/pyrokit.ascii.v1.json`, exposed as `asciiArtUrl`. One manifest contains still `front` and `back` views plus a named `idle` animation. Every idle frame contains both orientations, so the same asset can render the player's monster from the back and an opponent from the front without deriving paths or duplicating artwork in the SPA.

```json
{
  "schemaVersion": 1,
  "views": { "front": ["..."], "back": ["..."] },
  "animations": {
    "idle": {
      "frameDurationMs": 650,
      "frames": [
        { "front": ["..."], "back": ["..."] },
        { "front": ["..."], "back": ["..."] }
      ]
    }
  }
}
```

ASCII is rendered as text in a `<pre>` element, not embedded in SVG or HTML. The frontend validates the untrusted manifest with Zod, caches it through TanStack Query, falls back to `imageUrl` while unavailable, and disables frame playback for reduced-motion users. In the Vite development environment, the catalog HTTP adapter rewrites only `/api/v1/catalog/assets/*` links to same-origin paths so asset requests use the existing dev proxy and do not bypass it for the self-signed HTTPS backend. Production and external CDN URLs remain unchanged. `frontend/src/components/monster/ascii-monster.tsx` is a presentation-only renderer reusable by future encounter screens.

The version in the filename is required because asset responses are immutable: changing artwork requires a new key such as `ascii.v2.json` and a roll-forward migration; an existing cached URL must never change its bytes. Manifest `schemaVersion` versions the JSON shape independently. The catalog list response carries URLs rather than inline art to avoid downloading every animation before it is needed.

Encounter snapshots currently expose only `imageUrl`; they do **not** yet propagate `asciiArtUrl`. When the encounter UI is connected, carry the catalog-provided URL in the participant snapshot (or explicitly refetch the catalog species) rather than reconstructing filenames in the browser.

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
- `V2__seed_catalog_data.sql` seeds:
  - **7 elemental types**: `FIRE`, `WATER`, `GRASS`, `ELECTRIC`, `EARTH`, `ICE`, `NORMAL`.
  - **21 abilities** (3 per type) with power (`40..85`) and accuracy (`85..100`).
  - **12 species** (`pyrokit`, `ignisaur`, `aquafin`, `abysshell`, `sproutling`, `bramblehorn`, `voltclaw`, `sparkwing`, `terragolem`, `pebblor`, `frostlynx`, `puffpaw`), each linked to 4 ordered abilities (primary-type moves + cross-type coverage).
  - **49 type-effectiveness entries** (`7 x 7`) with multipliers `0.50` (not very effective), `1.00` (neutral), and `2.00` (super effective).
- `V3__migrate_species_image_path_to_image_key.sql` migrates `monster_species.image_path` (`/species/<slug>.svg`) to `image_key` (`species/<slug>.svg`) and enforces `chk_monster_species_image_key`.
- `V4__add_species_ascii_art_key.sql` adds and backfills versioned `ascii_art_key` references and enforces `chk_monster_species_ascii_art_key`.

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
|     ascii_art_key VARCHAR(255) NOT NULL     |  chk: versioned species/<slug>.ascii.vN.json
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

All public routes are mounted under `/api/v1/catalog` and forwarded unchanged by Traefik. Catalog data endpoints require RS256 JWT validation (via Keycloak's realm JWKS endpoint and the centralized `service-auth` library) plus `@RequireGameAccess(scope = AuthConstants.SCOPE_GAME_READ)`, while static species sprites and ASCII manifests under `/api/v1/catalog/assets/species/{fileName}` are publicly readable (`GET`) so browser image/text loads and external caches can fetch immutable assets without bearer headers. Internal species lookup (`GET /internal/v1/catalog/species/{speciesId}`) is not routed through Traefik and requires `@RequireServiceClient(audience = "monster-catalog-internal", scope = "catalog:read", clients = ["collection-team"])`:

| Method & Path | Query / Path Parameters | Auth | Success Response | Error Cases (`application/problem+json`) |
|---|---|---|---|---|
| `GET /api/v1/catalog/species` | `type` (optional `ElementType`), `name` (optional substring) | Bearer JWT (`game:read`) | `200` `SpeciesCatalogResponse` | `400 VALIDATION_FAILED`, `401`, `403 INSUFFICIENT_SCOPE` |
| `GET /api/v1/catalog/species/{speciesId}` | `speciesId` (UUID) | Bearer JWT (`game:read`) | `200` `SpeciesResponse` | `400 VALIDATION_FAILED`, `401`, `403`, `404 SPECIES_NOT_FOUND` |
| `GET /api/v1/catalog/assets/species/{fileName}` | `fileName` (`<slug>.(svg\|png\|webp)` or `<slug>.ascii.vN.json`) | Public (`GET`) | `200` immutable sprite or ASCII JSON manifest | `400 VALIDATION_FAILED`, `404 RESOURCE_NOT_FOUND` |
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
  - `CatalogDomainModelsTest` & `TypeEffectivenessMatrixTest`: fast framework-free unit tests validating domain invariants (logical `imageKey` and versioned `asciiArtKey` restrictions, non-empty distinct abilities, positive stats, accuracy bounds, complete 7×7 matrix).
  - `CatalogUseCasesTest`: verifies filtering, normalization, not-found exceptions, and validation errors against in-memory fake repositories.
- **Clean Architecture enforcement** (`CatalogArchitectureTest`):
  - ArchUnit checks verifying domain purity, application isolation from adapters/JPA/REST/Jackson, and no cross-calls between REST and persistence packages.
- **PostgreSQL & Flyway integration tests** (`CatalogPersistenceTest`, `@QuarkusTest`):
  - Boots a real disposable PostgreSQL 18 container via Testcontainers, applies `V1` through `V4` Flyway migrations, verifies Hibernate schema validation, verifies all 12 species / 21 abilities / 49 effectiveness entries, checks cross-module `MonsterStatScalingPolicy` compatibility across all seeded species, and asserts PostgreSQL `CHECK`/`UNIQUE` constraint rejections.
- **REST, JWT Security, OpenAPI & Static Asset integration tests** (`CatalogApiTest`, `@QuarkusTest`):
  - Exercises every REST endpoint with RestAssured for valid queries, filters, `LIKE` wildcard escaping, `400 VALIDATION_FAILED`, `404 SPECIES_NOT_FOUND` / `ABILITY_NOT_FOUND` / `RESOURCE_NOT_FOUND`, `401` (missing, malformed, expired, wrong-issuer, wrong-audience, tampered RS256 JWTs), `403 INSUFFICIENT_SCOPE` (`game:read` required), OpenAPI/health/metrics exposure, and fetches every species `imageUrl` and `asciiArtUrl` over HTTP to verify self-contained SVG/JSON delivery, front/back idle frames, and immutable caching headers.
- **Packaged artifact integration test** (`CatalogPackagedIT`, `@QuarkusIntegrationTest`):
  - Runs via Maven Failsafe against the built `quarkus-run.jar` and disposable PostgreSQL container, including HTTP retrieval of the packaged species `imageUrl` and `asciiArtUrl`.
- **Full-stack Gateway + NGINX + PostgreSQL + Keycloak smoke & Bruno tests**:
  - `infra/scripts/smoke-test.sh` and `docs/bruno/monster-tamer-catalog/` verify OAuth PKCE token retrieval, Traefik HTTPS routing (`/api/v1/catalog/*`), Problem Details error payloads, and species sprite/ASCII manifest delivery via the `imageUrl` and `asciiArtUrl` links returned by Monster Catalog.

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
