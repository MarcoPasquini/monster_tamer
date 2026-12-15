---
title: "Monster Tamers"
subtitle: "Final Project Report — Advanced Software Engineering (Lab) 2026/2027"
date: "December 2026"
lang: en
geometry: margin=1.8cm
font-size: 10pt
header-includes:
  - |
    ```{=typst}
    #set text(font: "Libertinus Serif", size: 9.5pt)
    #set par(justify: true, leading: 0.62em)
    #set heading(numbering: "1.")
    #show heading.where(level: 1): it => { v(0.4em); text(size: 15pt, fill: rgb("183b56"), it); v(0.2em) }
    #set table(stroke: 0.4pt + rgb("b8c4cc"), inset: 4pt)
    #show figure: set block(breakable: true)
    #show table: set text(size: 8.5pt)
    #show raw.where(block: false): it => text(font: "DejaVu Sans Mono", size: 0.88em, it.text)
    ```
---

# Group and members

**Group:** Monster Tamers
**Course:** Advanced Software Engineering (Lab), University of Pisa
**Academic year:** 2026/2027
**Repository:** GitHub project repository accompanying this report

| Member              | Student ID |
| ------------------- | ---------- |
| Francesco Calicchio | 722263     |
| Marco Pasquini      | 655994     |
| Emanuele Chilin     | 655296     |
| Davide Usai         | 656629     |

## Project summary

Monster Tamers is a persistent, server-authoritative monster-collection game. A player chooses a starter, builds an ordered team of one to three owned monsters, prepares through healing and paid level upgrades, fights a generated wild opponent, and receives persistent consequences and an immutable history entry.

The delivered system comprises a React single-page application, an independently deployable backend, six domain microservices, a read-only Game Backend-for-Frontend (BFF), Keycloak, Traefik, PostgreSQL and RabbitMQ. The implementation covers the complete project backlog, US-01–US-35. US-09, US-15, US-26 and US-27 were promoted from optional to mandatory because the selected starter and turn-based progression model depend on them. Google and Facebook login (US-07) is configured but becomes usable only when deployment-specific provider credentials are supplied.

The main design priorities are strict data ownership, independently enforced authorization, recoverable workflows and protection against client-side manipulation. All outcomes, rewards and progress changes are calculated and persisted by backend services.

# Monsters overview

The catalog contains **29 species**, **65 abilities**, seven elemental types and a complete 49-entry effectiveness matrix. Every species has a service-owned PNG sprite, a description, base HP, attack and speed, and three ordered abilities: one elemental base move and two species-specific moves. Species include Rospo, Falena, Polve, Bianca, Aguzz, Gaviscon, Pipi, Cornut, Uciel, Tartar, Fixatore, Fresella, Margosta, Chemini, Lunatico, Pallino, Baffo, Qumcostaram, Claudio-Amodello, Dossier, Ucunflitt, Gluglu, Grammo, Uxxellaxo, Greentheory, Odisseo, Davide, Rocco and Picacciu.

| Characteristic         | Gameplay effect                                                      |
| ---------------------- | -------------------------------------------------------------------- |
| Current and maximum HP | Survival, knockdown and persistence after battle                     |
| Attack                 | Damage inflicted by abilities                                        |
| Speed                  | Turn order; the player wins a speed tie                              |
| Elemental type         | Effectiveness multiplier and same-type attack bonus                  |
| Level                  | Deterministically scales maximum HP, attack and speed, from 1 to 100 |
| Abilities              | Power, accuracy and type determine each attack                       |

The types are Fire, Water, Grass, Electric, Earth, Ice and Normal. Effectiveness is 0.5×, 1× or 2×. Using an ability of the monster's own type adds a 1.25× same-type attack bonus (STAB).

Monster Catalog owns species templates and assets; Collection & Team owns individual monsters and their persistent level, HP and state. This separation prevents a player-owned record from modifying global game definitions. Catalog images are served as immutable versioned assets rather than database blobs, keeping reference data portable and cacheable.

# Architecture

```text
                         PUBLIC HTTPS ORIGIN
 Browser ───────────────────────► Traefik :8443
    │                                  │
    │ hosted OIDC                      ├──► Keycloak ───────► PostgreSQL/keycloak
    │                                  ├──► Game BFF ─────────► read-only fan-out
    │                                  │
    └── static SPA ◄── NGINX ◄─────────┤
                                       ├──► Player Profile ──► player_profile
                                       ├──► Monster Catalog ─► monster_catalog
                                       ├──► Collection & Team ► collection_team
                                       ├──► Encounter ────────► encounter
                                       ├──► Economy & Progress► economy_progression
                                       └──► Encounter History ► encounter_history

 Internal REST: Profile → Collection/Economy; Encounter → Collection/Catalog;
                Economy → Collection; BFF → all player-facing query services.
 Events: Encounter ─outbox→ RabbitMQ AMQPS ─→ Economy ─outbox→ RabbitMQ ─→ History
```

_Figure 1. Runtime architecture. PostgreSQL schemas are service-owned. Every protected application validates JWTs independently; repeated authorization arrows are omitted. Only Traefik is publicly routed._

| Component             | Responsibility and technology                                            | Owned data            | Main public endpoints                  |
| --------------------- | ------------------------------------------------------------------------ | --------------------- | -------------------------------------- |
| Player Profile        | Kotlin/Quarkus; profiles, avatars, initialization orchestration, friends | `player_profile`      | `/players/**`, `/friends/**`           |
| Monster Catalog       | Kotlin/Quarkus; global species, abilities, types, sprites                | `monster_catalog`     | `/catalog/**`                          |
| Collection & Team     | Kotlin/Quarkus; roster, active ordered team, monster consequences        | `collection_team`     | `/roster/**`, `/teams/current`         |
| Encounter             | Kotlin/Quarkus; locked previews, battle state machine and actions        | `encounter`           | `/encounters/**`                       |
| Economy & Progression | Kotlin/Quarkus; wallet, ledger, daily claims, purchases, settlement      | `economy_progression` | `/economy/**`                          |
| Encounter History     | Kotlin/Quarkus; immutable settled-encounter read projections             | `encounter_history`   | `/history/encounters/**`               |
| Game BFF              | Kotlin/Quarkus + Mutiny; parallel, read-only screen aggregation          | None                  | `/game/bootstrap`, `/game/preparation` |
| Keycloak              | Identity, credentials, TOTP, OIDC tokens and signing keys                | `keycloak`            | Game-realm OIDC endpoints              |
| Traefik / NGINX       | HTTPS routing and edge controls / static SPA delivery                    | None                  | Single HTTPS origin                    |

## Design rationale

Services follow business capabilities and bounded contexts. Collection and Team deliberately share one consistency boundary because ownership, eligibility and team updates must be atomic. Player Profile owns initialization and friends; Economy owns all monetary effects and settlement; History is a read-optimized projection. No service accesses another service's schema or shares JPA entities.

Each deployable uses pragmatic Clean Architecture: framework-free domain code, application use cases with outbound ports, and REST, persistence and messaging adapters. Architecture tests enforce dependency direction. Shared code is limited to the pure-Kotlin stat-scaling policy and the technical `service-auth` library.

Synchronous internal REST is used where an immediate answer is required. RabbitMQ carries completion events because settlement and history need durable asynchronous processing. Transactional outboxes, natural operation keys and idempotent consumers provide effectively-once business effects under at-least-once delivery, without distributed database transactions. Durable workflow records, leases and forward recovery handle crashes; an uncertain timeout is retried idempotently and is never treated as proof of remote failure.

The design avoids shared databases, a god service, cyclic business dependencies and client-coordinated domain workflows. The BFF contains no rules or state. The permitted endpoint-based interaction is limited to explicit internal contracts between the services shown above.

# User Stories

All mandatory stories and all listed optional stories are represented in the implementation. “Conditional” for US-07 means that live provider authentication requires external credentials; the Keycloak integration itself is implemented.

| ID — short title              | Priority           | Main endpoints and owning service                              |
| ----------------------------- | ------------------ | -------------------------------------------------------------- |
| US-01 Create account          | Red                | Keycloak hosted registration                                   |
| US-02 Log in/out              | Red                | Keycloak OIDC Authorization Code + PKCE                        |
| US-03 Resume progress         | Red                | `GET /game/bootstrap` — BFF + all domains                      |
| US-04 Customize profile       | Green              | `GET/PATCH /players/me`, `/players/avatars` — Profile          |
| US-05 Protect account data    | Yellow             | Cross-cutting JWT, scope and ownership controls                |
| US-06 Daily coins             | Red                | `/economy/daily-bonus[/claim]` — Economy                       |
| US-07 External providers      | Green, conditional | Keycloak Google/Facebook brokering                             |
| US-08 Initial collection      | Red                | `POST /players/me/initialization` — Profile/Collection/Economy |
| US-09 Choose starter          | Yellow, promoted   | Same initialization endpoint                                   |
| US-10 View collection         | Red                | `GET /roster/monsters` — Collection                            |
| US-11 View catalog            | Red                | `GET /catalog/species` — Catalog                               |
| US-12 Monster details         | Red                | `/catalog/species/{id}`, `/roster/monsters/{id}`               |
| US-13 Receive monster         | Red                | Internal encounter consequences — Collection                   |
| US-14 Potion healing          | Red                | `/economy/potions`, `/economy/purchases/heal`                  |
| US-15 Develop monsters        | Yellow, promoted   | `/economy/upgrades/quote`, `/purchases/upgrade`                |
| US-16 Filter catalog          | Green              | `GET /catalog/species`, `/abilities` filters                   |
| US-17 Create team             | Red                | `PUT /teams/current` — Collection                              |
| US-18 Edit team               | Red                | `PUT /teams/current` with expected version                     |
| US-19 Validate team           | Red                | `GET /teams/current`; internal `/teams/validate`               |
| US-20 View encounter          | Red                | `POST /encounters/options`; `GET /game/preparation`            |
| US-21 Start encounter         | Red                | `POST /encounters` — Encounter                                 |
| US-22 Resolve encounter       | Red                | `POST /encounters/{id}/actions` — Encounter                    |
| US-23 Result details          | Red                | Encounter state, Economy settlement, History detail            |
| US-24 Victory rewards         | Red                | Encounter event → Economy → Collection/History                 |
| US-25 Loss/knockdown          | Red                | Encounter `knockedOutOrder` → Collection                       |
| US-26 Abandon encounter       | Yellow, promoted   | `FLIGHT` action — Encounter/Economy/Collection                 |
| US-27 Choose actions          | Yellow, promoted   | `ATTACK`, `SWITCH`, `FLIGHT` — Encounter                       |
| US-28 Encounter history       | Red                | `GET /history/encounters` — History                            |
| US-29 Past details            | Red                | `GET /history/encounters/{id}` — History                       |
| US-30 Filter/paginate history | Green              | Query parameters on history list                               |
| US-31 Resume encounter        | Yellow             | `/encounters/active`, state and action log                     |
| US-32 Progress integrity      | Yellow             | Idempotency, optimistic versions, server authority             |
| US-33 Friend requests         | Green              | `/players/search`, `/friends/requests/**` — Profile            |
| US-34 Friends list            | Green              | `/friends`, `/friends/{playerId}` — Profile                    |
| US-35 Simple interface        | Red                | React SPA through Traefik only                                 |

The normative backlog in `docs/User_Stories.md` contains observable Given/When/Then criteria and prerequisite IDs. Bruno collections under `docs/bruno` and their deliverable copies provide endpoint-level traces; the HTTPS smoke test covers the complete cross-service journey, ownership and persistence.

# Game rules

The objective is to strengthen a persistent collection while surviving increasingly tailored wild encounters. On first initialization, the player chooses one catalog species at level 1 and full HP; a wallet is created with zero coins. A valid team contains one to three distinct, owned, living monsters in ordered slots. Slot 1 enters first. Knocked-down monsters cannot be added until healed.

Before battle, the player may edit the team, buy immediate healing or buy a +1 level upgrade. Potions restore fixed HP and can revive a knocked-down monster. Paid upgrades are limited to living monsters below level 100. Their default price is 500 coins plus 150 for each previous paid upgrade of that monster; encounter-earned levels do not change this count. A daily claim grants 100 coins on the first day of a streak and 25 more on each consecutive day. A missed day resets the streak; repeated same-day claims have no additional effect.

Encounter generation draws one species and a difficulty threshold of 0–2. Both remain locked until battle to prevent free rerolls. Opponent level is the rounded harmonic mean of team levels plus the threshold, clamped to 1–100. Battle is turn-based, one active monster against one opponent. The player can attack with an available ability, switch voluntarily, or flee. The faster combatant attacks first; misses deal zero damage, while a successful hit deals at least one. A voluntary switch receives the opponent's attack. A post-knockout forced switch is free. If the opponent reaches 0 HP the player wins; if no team monster remains alive the player loses.

A victory captures a new species at 25% HP (minimum 1), raises an owned lower-level duplicate to the opponent's level, or grants bonus coins for an equal/higher-level duplicate. Base coins scale with opponent maximum HP and threshold. Defeat and flight grant no rewards. HP never regenerates automatically. Combat knockouts and flight penalties remove a monster only when the collection contains more than three; otherwise it remains knocked down at 0 HP. Multiple knockouts are evaluated chronologically before victory acquisition or upgrade.

# Game flow

The following sequence is reproducible through `https://localhost:8443` after authentication.

| Step      | Request and key data                                        | Authoritative effect                                                                                                 |
| --------- | ----------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------- |
| Prepare   | `GET /api/v1/game/preparation`                              | BFF returns roster, team validity, wallet, potions, quotes and locked preview; no mutation except preview generation |
| Team      | `PUT /api/v1/teams/current`                                 | Collection validates slots, ownership, uniqueness, health and `expectedVersion`                                      |
| Bonus     | `POST /api/v1/economy/daily-bonus/claim` + key              | Economy atomically records claim, streak, ledger and balance                                                         |
| Preview   | `POST /api/v1/encounters/options`                           | Encounter locks species/threshold and returns scaled opponent                                                        |
| Start     | `POST /api/v1/encounters` + option ID and key               | Encounter revalidates the team and snapshots participants                                                            |
| Act       | `POST /api/v1/encounters/{id}/actions` + command ID/version | Encounter persists action, state and next version atomically                                                         |
| Reconnect | `GET /encounters/active`, state and `/actions`              | Same authoritative battle and ordered log are restored                                                               |
| Result    | `GET /encounters/{id}`                                      | Immediate victory, defeat or flight; settlement is queued                                                            |
| Progress  | `GET /economy/settlements/{id}` until complete              | Economy confirms Collection consequences, credits reward once                                                        |
| History   | `GET /history/encounters/{id}`                              | Immutable final result, rewards and consequences                                                                     |

At terminal action commit, Encounter writes its final state and `EncounterCompletedV1` outbox row together. Economy consumes the event, invokes idempotent Collection consequences, then writes the final wallet/ledger effect and `EncounterSettlementCompletedV1` together. History consumes only this final event. The browser cannot submit an arbitrary outcome or reward.

For an invalid team, preview/start returns `422` and no battle is created. A stale team version or encounter version returns `409`; an idempotent retry returns its original result without duplicating effects. During asynchronous settlement, the UI polls the explicit pending status rather than assuming success or resubmitting progress.

# Testing

| Layer              | Evidence and important checks                                                                                                   |
| ------------------ | ------------------------------------------------------------------------------------------------------------------------------- |
| Domain/application | Battle formulas, speed order, forced switches, team constraints, wallet/streak rules, recovery and error mapping                |
| Architecture       | ArchUnit dependency direction, framework-free domains, no cross-service persistence/domain imports                              |
| Database           | Real migrations and PostgreSQL constraints, ownership predicates, atomicity, optimistic concurrency and unique idempotency keys |
| Messaging          | Real RabbitMQ outbox/consumption, duplicate delivery, natural encounter idempotency and final-event contents                    |
| REST/security      | Valid and invalid requests, malformed input, missing/invalid/expired tokens, audience/scope/caller checks and ownership         |
| End to end         | Compose smoke test: registration, PKCE, initialization, friends, team, encounter, settlement, history and purchases             |
| Frontend           | Biome, TypeScript, Bun unit tests and production build                                                                          |

The component Bruno collections cover at least Player Profile, Monster Catalog and Encounter, with additional Collection/Economy/History coverage. They include successful operations and rejection cases rather than treating every 2xx response as sufficient. Integration through the gateway checks cross-player isolation, replay/conflict behavior and durable cross-service effects.

Locust targets only the public gateway. The read workload exercises bootstrap, preparation, history, daily-bonus state and unauthenticated rejection. A stateful journey performs preview, idempotent start, flight, action-log retrieval, settlement polling and history projection. These endpoints were selected because they combine the most important read aggregation and state-changing gameplay path. Rate-limit `429` responses remain visible as backpressure.

A local three-user run on 15 December 2026 lasted 20 seconds and recorded 23 requests at 1.16 requests/s. Eighteen requests passed and five failed (21.74%). Aggregated median and 95th-percentile response times were 16 ms and 80 ms, with a 667 ms maximum from one bootstrap request; bootstrap had a 48 ms median. Preparation took 64 ms in its single observation. No `429` responses occurred. Failures comprised two daily-bonus payload assertions (`alreadyClaimed` missing), two settlement polls rejected with `404 SETTLEMENT_NOT_FOUND`, and one preview rejected with `422 TEAM_MONSTER_INELIGIBLE`.

The separate single-user encounter journey made one 49 ms preview request, received the same team-eligibility rejection, and stopped. It therefore did not verify settlement or history completion. These small, unsuccessful samples document observed behavior and test-setup/harness issues; they are not passing performance or capacity benchmarks.

Reproduction commands and environment setup are in `README.md` and `performance/README.md`; API contracts, Bruno assets, Locust files and CI workflow copies are included under `docs/`.

# Security — Data

All public and internal service traffic uses HTTPS; RabbitMQ uses AMQPS with certificate verification. Containers run as non-root users, internal service ports are not publicly routed, and Traefik applies request-size limits, rate limits and security headers. PostgreSQL is authoritative and each service has a dedicated role/schema.

A representative validated input is `displayName` received by Player Profile through `PATCH /api/v1/players/me`. It is trimmed and restricted to 3–32 characters, must start/end alphanumeric, permits only defined Unicode letters, digits, single spaces and separators, and rejects control/HTML characters and repeated spaces. Avatar identifiers must reference active seeded assets, timezones must be valid IANA identifiers, and `expectedVersion` protects concurrent edits. Similar boundary validation applies to UUIDs, enum values, pagination, abilities and action targets; strict JSON handling rejects unknown fields. Parameterized ORM queries and server-side authorization predicates avoid injection and client-selected ownership.

Keycloak stores password credentials using its secure credential hashing rather than plaintext. Gameplay state, tokens, service secrets and private keys are not stored as plaintext application data: browser tokens remain in memory, RabbitMQ messages contain no access tokens, and Docker secrets provide database, broker, client and TLS material. Local generated secrets and certificates are excluded from Git. Logs suppress token-bearing OAuth query values and verification errors that could include compact JWTs.

The remaining deployment limitation is storage-level encryption: the application does not add field-level encryption to ordinary gameplay records or Keycloak's database. Production deployments should use encrypted volumes/backups and restricted host access. Password hashes and operational secret handling are present, but host/volume compromise remains an operational trust boundary.

# Security — Authentication and Authorization

```text
SPA ── state + nonce + S256 challenge ──► Keycloak hosted login
SPA ◄──────── single-use auth code ──────┘
SPA ── code + verifier ─► token endpoint ─► RS256 access/refresh/ID tokens
SPA ── Bearer access token ─► Traefik ─► resource server
                                      ├─ JWKS signature, iss, aud, time
                                      ├─ game scope / internal client policy
                                      └─ verified sub ownership predicate
```

_Figure 2. Centralized issuance, distributed local verification._

Keycloak is the sole identity provider and signing-key owner. The public `monster-tamer-web` client supports only Authorization Code Flow with S256 PKCE. Registration requires unique username/email and a 12–72-character password; TOTP setup is mandatory. Refresh tokens rotate and replay is rejected. Access tokens expire after 15 minutes by default. Resource servers obtain public verification keys through OIDC/JWKS; private signing keys never leave Keycloak.

A representative access-token payload is:

```json
{
	"iss": "https://localhost:8443/realms/monster-tamer",
	"sub": "verified-keycloak-user-uuid",
	"aud": ["monster-tamer-api"],
	"scope": "openid game:read game:write",
	"client_id": "monster-tamer-web",
	"preferred_username": "player-name",
	"iat": 1767225600,
	"nbf": 1767225600,
	"exp": 1767226500,
	"jti": "unique-token-id"
}
```

The actual UUIDs, timestamps and token ID are generated per issuance. Missing, invalid or expired tokens receive `401`; insufficient scope, audience, caller or ownership receives the contract's `403`/`404`. Every player-owned query/command derives identity from `sub`, ignoring browser-supplied player IDs.

Internal workflows use confidential Client Credentials tokens. Receivers enforce an exact internal audience, workflow scope and allowed `client_id` through shared `service-auth` filters. Internal routes are absent from public Traefik routing. BFF calls propagate the user token, preserving the same ownership context.

# Security — Analyses

GitHub Actions runs the following reproducible gates on pushes to `master` and pull requests:

| Target                 | Tools and policy                                                                 |
| ---------------------- | -------------------------------------------------------------------------------- |
| Backend code           | Detekt, SpotBugs + FindSecurityBugs, complete Maven verification                 |
| Frontend code          | Biome checks, TypeScript type checking, Bun tests and build                      |
| Security patterns      | Semgrep `p/ci`, SARIF uploaded to GitHub code scanning                           |
| Maven/Bun dependencies | Trivy filesystem scans; HIGH/CRITICAL, fixed vulnerabilities fail CI             |
| Nine developed images  | Build then Trivy image scan; fixable HIGH/CRITICAL findings fail CI              |
| Infrastructure         | Compose validation, ShellCheck, Hadolint, PostgreSQL upgrade and full smoke test |

The pipeline pins GitHub Actions by commit and relevant scanner/tool images by version or digest. Results appear in the repository's Actions and Security/Code Scanning views. CD publishes and deploys only after successful CI on `master`.

The enforced acceptance policy is that any fixable high or critical finding fails the build until remediated or explicitly reviewed through the Trivy ignore configuration.

The container scans were executed on **15 December 2026** with **Trivy v0.70.0**, against images built from commit `a46abe2` in CI run `49644288662`. The scan covered OS and library packages, selected HIGH and CRITICAL severities, ignored findings without a published fix, and applied `config/trivy/image.ignore`. All nine jobs passed with the following results:

| Image                         | Base OS      | Fixable HIGH/CRITICAL findings | Job result |
| ----------------------------- | ------------ | -----------------------------: | ---------- |
| Player Profile                | Red Hat 9.9  |                              0 | Passed     |
| Monster Catalog               | Red Hat 9.9  |                              0 | Passed     |
| Collection & Team             | Red Hat 9.9  |                              0 | Passed     |
| Encounter                     | Red Hat 9.9  |                              0 | Passed     |
| Economy & Progression         | Red Hat 9.9  |                              0 | Passed     |
| Encounter History             | Red Hat 9.9  |                              0 | Passed     |
| Game BFF                      | Red Hat 9.9  |                              0 | Passed     |
| Keycloak                      | Red Hat 9.9  |                0 after 1 review | Passed     |
| Frontend                      | Alpine 3.24.2 |                              0 | Passed     |

The Keycloak review suppresses **CVE-2026-102554**, affecting the Guava 33.6.0 library bundled by Keycloak 26.8.2, because no patched Keycloak image was available. The exception expires on **15 January 2027** and must be revisited when a fixed image is released or the expiry is reached. Thus, zero findings are reported within the configured CI policy; lower-severity, unfixed and explicitly suppressed vulnerabilities are outside this table's count.

# Security — Threat Model

**Assets:** accounts and password/TOTP secrets, signing and service-client keys, bearer tokens, player-owned monsters/teams, wallet integrity, authoritative outcomes, immutable history, database/broker availability and audit metadata.

**Trust boundaries:** browser ↔ Traefik; Traefik ↔ applications/Keycloak; application ↔ internal application; application ↔ PostgreSQL/RabbitMQ; CI/CD ↔ registry/deployment host. The browser and public network are untrusted; internal network location alone grants no authority.

| STRIDE                 | Main threat                                                      | Implemented mitigation / residual concern                                                                   |
| ---------------------- | ---------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------- |
| Spoofing               | Stolen/forged user or service identity                           | Keycloak MFA, RS256/JWKS, issuer/audience/expiry, PKCE, scoped service clients                              |
| Tampering              | Client changes outcome, price, owner, HP or replayed action      | Server-only rules, verified `sub`, internal-only commands, idempotency and optimistic versions              |
| Repudiation            | Ambiguous workflow execution                                     | Correlation IDs, durable operations, action logs, ledger, outboxes and immutable history                    |
| Information disclosure | Tokens in browser storage/logs; cross-player reads               | In-memory tokens, sanitized logs, no-store responses, ownership predicates, unexposed admin/internal routes |
| Denial of service      | Login/API floods, large bodies, poison events                    | Traefik limits, Keycloak brute-force controls, bounded BFF timeouts, messaging retry/DLQ                    |
| Elevation of privilege | Public invocation of internal workflow; over-broad service token | Non-root containers, exact audience/scope/client allow-lists, private networking                            |

Important residual risks are compromise of the Docker host or Keycloak, unavailable external social providers, and operational handling of backups/secrets. Self-signed certificates are suitable for the isolated local environment; production requires managed trust, rotation, encrypted storage and monitored recovery.

# Use of Generative AI

Generative AI assistants, including Kimi Code, were used as development support for architecture exploration, implementation suggestions, test-case identification, security review and documentation. Repository-local `AGENTS.md` and scoped skills constrained agent work with service ownership, coding, security and verification rules. Agents were used to inspect and modify focused areas while the final integration remained reproducible through the normal toolchain.

The main advantages were faster exploration of a multi-service codebase, consistency checks across contracts and assistance with repetitive test/documentation work. Limitations included plausible but unsupported assumptions, excessive abstraction and the possibility of missing runtime or security context. Important output was therefore checked against the normative backlog and source contracts, reviewed in diff form and verified through compilation, unit/integration tests, containerized smoke tests and static/security scans. AI output was not treated as evidence of correctness, and secrets or private credentials were excluded from prompts and generated artifacts.

# Additional features and limitations

Implemented optional capabilities include profile customization with Unicode display names, avatars and IANA timezone preferences; catalog and history filters/pagination; initialized-player search; friend requests, acceptance/decline/cancellation and friend removal; and conditional Google/Facebook identity brokering. The UI also adds resilient reconnect/result polling, explicit partial-degradation states and conflict recovery.

Operational additions include durable initialization, purchase and settlement recovery; a transactional two-stage event pipeline; a read-only parallel BFF; automated PostgreSQL upgrade testing; and CI/CD image publication/deployment. These features support usability and reliability without moving business authority into the client.

Known limitations are the external credentials required for live social login, the global UTC game-day policy (profile timezones are stored but not yet used for claims), and the need for fresh disposable accounts in repeated stateful performance journeys. The available Locust samples contain daily-bonus validation, settlement-polling and team-eligibility failures, so a clean end-to-end performance run remains outstanding. The reviewed Keycloak/Guava exception also requires reassessment before its January 2027 expiry. These limitations are explicit so that implemented behavior, environment-dependent integration and future operational evidence remain distinguishable.
