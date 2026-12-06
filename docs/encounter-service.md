# Monster Tamers — Implementazione del Servizio Encounter

## Perimetro e architettura interna

Il microservizio **Encounter** (`backend/services/encounter`, artefatto Maven `encounter-service`, schema PostgreSQL `encounter`) governa l'intero ciclo di vita degli scontri 1 contro 1 a turni, coprendo le storie `US-17`, `US-18`, `US-19`, `US-20`, `US-23`, `US-24` e la ripresa sicura degli incontri interrotti prevista da `US-27`. Il servizio è l'unica fonte autoritativa per la generazione dell'avversario selvaggio, le regole di combattimento e la progressione dei turni, ma non modifica direttamente saldi monete, mostri posseduti o tabelle di cronologia: al termine dello scontro registra atomicamente un evento di integrazione nel proprio outbox transazionale per avviare un singolo workflow di settlement verso **Economy & Progression**, **Collection & Team** ed **Encounter History**.

L'organizzazione interna segue la Clean Architecture pragmatica adottata negli altri moduli Quarkus del progetto. Il package `domain` dipende esclusivamente dalla libreria standard Kotlin e dal modulo condiviso `it.uni.monstertamer:monster-stats`, rimanendo privo di riferimenti a Quarkus, JPA, Jackson o RabbitMQ (vincolo verificato a tempo di build tramite ArchUnit). Il layer `application` coordina transazioni, lock, idempotenza e gateway esterni attraverso porte outbound esplicite, mentre `adapter` racchiude le risorse REST con errori RFC 9457 (`application/problem+json`), la persistenza Hibernate/Panache, i client REST tipizzati e il publisher AMQPS.

## Generazione dell'avversario, livello armonico e protezione anti-reroll

La preparazione allo scontro è articolata in due passaggi distinti: `POST /api/v1/encounters/options` genera e mostra l'unico avversario selvaggio disponibile (`US-17`), mentre `POST /api/v1/encounters` avvia la battaglia vera e propria (`US-18`). Prima di generare o confermare lo scontro, `RestTeamGateway` interroga `GET /api/v1/teams/current` su `collection-team` propagando il Bearer JWT verificato del giocatore e `X-Correlation-ID`, traducendo eventuali squadre vuote o con mostri esausti in errori di dominio `422` (`TEAM_EMPTY`, `TEAM_MONSTER_INELIGIBLE`).

Il livello dell'avversario è determinato da `OpponentLevelPolicy` a partire dai livelli $L_1, \dots, L_k$ ($1 \le k \le 3$) della squadra attiva, sommando alla media 1-armonica arrotondata (`HALF_UP`) una soglia intera `threshold` estratta uniformemente nell'intervallo configurato `[0..+2]` e limitando il risultato in `1..100`:

$$H = \left\lfloor \frac{2 k \prod_{i=1}^{k} L_i + \sum_{i=1}^{k} \prod_{j \ne i} L_j}{2 \sum_{i=1}^{k} \prod_{j \ne i} L_j} \right\rfloor, \qquad L_{\text{opp}} = \min\bigl(100,\; \max(1,\; H + \text{threshold})\bigr)$$

L'uso di sola aritmetica intera a 64 bit elimina qualsiasi deriva floating-point; le statistiche effettive dell'avversario (`maxHp`, `attack`, `speed`) vengono poi derivate dalle statistiche base di **Monster Catalog** tramite `MonsterStatScalingPolicy`, garantendo simmetria matematica tra mostri del giocatore e avversari selvaggi.

Per impedire che un giocatore rigeneri gratuitamente l'incontro finché non ottiene una specie rara o una `threshold` favorevole — aggirando di fatto il costo e il rischio della Fuga (`US-23`) — ogni preview `PENDING` è deliberatamente priva di scadenza temporale (`TTL`) per evitare exploit di *slow-reroll* e blocca `lockedSpeciesId` e `lockedThreshold` per quel giocatore fino all'avvio di uno scontro. Benché **Monster Catalog** sia un riferimento globale immutabile (*append-only*), sia la rigenerazione della preview sia `StartEncounterUseCase` verificano difensivamente l'esistenza della specie nel catalogo (`409 PREVIEW_SPECIES_UNAVAILABLE` se assente), impedendo che parta uno scontro non liquidabile a valle. Se durante la preparazione il giocatore modifica i livelli della propria squadra (ad esempio sostituendo un membro o acquistando un upgrade), una nuova chiamata a `options` aggiorna esclusivamente livello e statistiche dell'avversario sulla stessa coppia `(specie, threshold)` già estratta. In fase di `start`, un fingerprint indipendente dall'ordine degli slot (`teamLevelsFingerprint`) distingue le modifiche strutturali ai livelli — rifiutate con `409 TEAM_CHANGED_SINCE_PREVIEW` — dalle semplici cure con pozioni o dal riordino del mostro di punta, che vengono invece recepiti nello snapshot iniziale della battaglia.

## Motore di combattimento e macchina a stati del turno

All'avvio dell'incontro (`Encounter.start`), il servizio congela in snapshot immutabili la squadra del giocatore, l'avversario e l'intera matrice `7x7` di efficacia elementale letta da Monster Catalog. In questo modo l'esecuzione dei turni (`POST /api/v1/encounters/{encounterId}/actions`) è interamente locale a PostgreSQL, immune da latenze o indisponibilità temporanee dei servizi a monte e isolata da successive modifiche al catalogo o al roster.

Quando un attacco viene eseguito, `DamageCalculator` effettua prima il controllo di precisione (`1..100 <= accuracy`; in caso di mancato bersaglio il danno è `0`) e, in caso di colpo a segno, calcola il danno intero deterministico applicando sia il moltiplicatore elementale (`0.5x`, `1.0x`, `2.0x` espressi in basis points `50`, `100`, `200`) sia il bonus `STAB` (`1.25x`, ovvero `125` bp) quando il tipo dell'abilità coincide con il tipo del mostro attaccante:

$$\text{damage} = \max\left(1, \left\lfloor \frac{\text{attack} \cdot \text{power} \cdot \text{effectivenessBp} \cdot \text{stabBp}}{50 \cdot 100 \cdot 100} \right\rfloor\right)$$

L'AI selvaggia (`OpponentAiPolicy`) seleziona uniformemente una delle abilità presenti nello snapshot avversario. `TurnOrderPolicy` assegna la priorità d'attacco al combattente con `speed` maggiore, risolvendo i pareggi deterministicamente a favore del giocatore; se il primo attacco porta a `0 HP` il bersaglio, il secondo combattente non esegue la propria mossa.

```mermaid
stateDiagram-v2
    [*] --> AWAITING_ACTION : StartEncounter
    AWAITING_ACTION --> AWAITING_ACTION : ATTACK / SWITCH (entrambi vivi)
    AWAITING_ACTION --> AWAITING_FORCED_SWITCH : Mostro attivo KO (panchina viva)
    AWAITING_FORCED_SWITCH --> AWAITING_ACTION : SWITCH obbligatorio (gratuito)
    AWAITING_ACTION --> COMPLETED : Avversario KO (VICTORY)
    AWAITING_ACTION --> COMPLETED : Ultimo mostro KO (DEFEAT)
    AWAITING_ACTION --> COMPLETED : FLIGHT (penalita 58% su mostri vivi)
    COMPLETED --> [*]
```

La distinzione esplicita della fase interna (`EncounterPhase`) consente di modellare senza ambiguità i due tipi di sostituzione richiesti dalle storie utente. Nella fase `AWAITING_ACTION` un `SWITCH` volontario (`US-24`) ha priorità assoluta rispetto alla velocità ma consuma il turno del giocatore, perciò il sostituto appena entrato subisce l'attacco nemico. Quando invece il mostro attivo scende a `0 HP` ma restano compagni vivi in squadra (`US-19`), l'aggregato entra in `AWAITING_FORCED_SWITCH`: in questa fase `ATTACK` e `FLIGHT` vengono rifiutati con `422 INVALID_ENCOUNTER_ACTION` ed è consentito il solo `SWITCH` verso un mostro vivo, che entra in campo gratuitamente aprendo il turno successivo. L'azione `FLIGHT` (`US-23`), disponibile in `AWAITING_ACTION`, termina immediatamente lo scontro con stato `FLIGHT` valutando tramite `FlightPenaltyPolicy` la probabilità del `58%` di estrarre un `flightPenaltyMonsterId` tra i mostri ancora vivi della squadra; sarà poi `collection-team` in fase di settlement a rimuovere il mostro solo se la collezione complessiva del giocatore conta più di 3 esemplari.

## Persistenza, riconnessione e Transactional Outbox su RabbitMQ TLS

La persistenza su PostgreSQL (migrazione Flyway `V1__create_encounter_tables.sql`) combina colonne relazionali per chiavi, versioni e stati interrogabili con colonne `JSONB` per snapshot dei partecipanti, stato vivo dei mostri e riepiloghi strutturati di turno. La concorrenza sulle operazioni di creazione per singolo giocatore è serializzata tramite `pg_advisory_xact_lock(hashtextextended(...))` affiancato da lock pessimisti `FOR UPDATE` e dal controllo ottimistico `expectedVersion` sull'aggregato `Encounter`.

| Tabella (`encounter`) | Ruolo applicativo | Vincoli principali di integrità e idempotenza |
|---|---|---|
| `encounter_option_sets` | Preview dell'avversario bloccata pre-scontro | Partial unique index `WHERE status = 'PENDING'` su `player_id`; indice unico su `(player_id, idempotency_key)` |
| `encounters` | Stato autoritativo della battaglia e snapshot | Partial unique index `WHERE status = 'ACTIVE'` su `player_id`; unicità su `option_set_id` e `(player_id, start_idempotency_key)`; consistenza tra `status`, `phase` e `completed_at` |
| `encounter_actions` | Log immutabile delle azioni accettate | Unicità su `(encounter_id, sequence_number)`, `(encounter_id, command_id)` e `(encounter_id, idempotency_key)` |
| `outbox_events` | Coda transazionale degli eventi di fine scontro | Unicità su `(aggregate_id, event_type)` per impedire doppi settlement dello stesso `encounterId` |

Per soddisfare la ripresa dopo crash o perdita di rete (`US-27`), ogni azione accettata persiste in `encounter_actions` non solo il riepilogo degli eventi del turno (`TurnSummary`), ma anche lo snapshot dello stato immediatamente successivo (`state_after_payload`). Se il client ritenta lo stesso `(encounterId, commandId)` dopo un timeout — anche qualora la versione dell'incontro sia nel frattempo avanzata o lo scontro sia concluso — `ExecuteEncounterActionUseCase` intercetta il `commandId` prima del controllo di versione e restituisce esattamente la risposta originaria senza rieseguire il turno; il riuso dello stesso `commandId` con un payload differente produce invece `409 COMMAND_ID_REUSED`.

Quando un'azione conduce a un esito terminale (`VICTORY`, `DEFEAT` o `FLIGHT`), la stessa transazione locale aggiorna `encounters`, inserisce la riga in `encounter_actions` e accoda `EncounterCompletedV1` (`encounter.completed.v1`, versione `1`) in `outbox_events`. Il payload include `threshold`, snapshot completi per la cronologia e la struttura esatta richiesta dal workflow di `collection-team` (`teamMonsters` con HP residui, `flightPenaltyMonsterId` opzionale e `defeatedOpponent` in caso di vittoria). In background, `OutboxRelayScheduler` esegue `RelayOutboxEventsUseCase` reclamando i record `PENDING` con `SELECT ... FOR UPDATE SKIP LOCKED` in transazioni indipendenti, pubblica sull'exchange topic durevole `monster-tamer.events` attendendo le conferme sincrone del broker (`waitForConfirmsOrDie`) e applica backoff esponenziale in caso di errore transitorio; superata la soglia `encounter.outbox.max-attempts` (default `20`), il record viene marcato permanentemente `FAILED` per evitare retry infiniti, emettendo un log `ERROR` strutturato e incrementando la metrica Prometheus `encounter.outbox.failed.events` (mentre eventuali *poison message* semantici lato consumer vengono instradati alle rispettive code `.dlq`). In `compose.yaml` il broker `rabbitmq:4.2.9-alpine` gira in modalità non-root (`100:101`, filesystem read-only, `cap_drop: ALL`) con listener TCP in chiaro disabilitato e sola porta **AMQPS TLS `5671`** autenticata tramite certificati self-signed generati da `infra/scripts/generate-local-secrets.sh`.

## Contratti REST, integrazione di piattaforma e verifica

Tutte le rotte pubbliche sono esposte sotto `/api/v1/encounters` dietro Traefik senza alterazione del prefisso, protette da validazione JWT RS256 tramite JWKS di IAM, filtro di autorizzazione `EncounterScopeFilter` (`game:read` per letture, `game:write` per comandi) e verifica rigorosa dell'ownership sul claim `sub` (`403 OWNERSHIP_VIOLATION` su tentativi di accesso incrociato tra giocatori).

| Endpoint | Scope | Scopo operativo | Codici di errore principali |
|---|---|---|---|
| `POST /api/v1/encounters/options` | `game:read` + `game:write` | Genera o aggiorna la preview bloccata di 1 avversario | `401`, `403`, `409 ACTIVE_ENCOUNTER_EXISTS` / `IDEMPOTENCY_KEY_REUSED`, `422 TEAM_*`, `503` |
| `POST /api/v1/encounters` | `game:read` + `game:write` | Rivalida il team, congela gli snapshot e avvia lo scontro (`Idempotency-Key` obbligatoria) | `400 MISSING_IDEMPOTENCY_KEY` / `MALFORMED_REQUEST`, `403`, `404 OPTION_SET_NOT_FOUND`, `409 TEAM_CHANGED_SINCE_PREVIEW` / `OPTION_SET_ALREADY_USED`, `422` |
| `GET /api/v1/encounters/active` | `game:read` | Restituisce l'eventuale incontro attivo riprendibile dal giocatore o dal Game BFF | `401`, `403 INSUFFICIENT_SCOPE` |
| `GET /api/v1/encounters/{encounterId}` | `game:read` | Restituisce stato corrente o risultato immediato di uno scontro | `400 VALIDATION_FAILED`, `403 OWNERSHIP_VIOLATION`, `404 ENCOUNTER_NOT_FOUND` |
| `POST /api/v1/encounters/{encounterId}/actions` | `game:write` | Esegue `ATTACK`, `SWITCH` o `FLIGHT` con `commandId` ed `expectedVersion` | `400`, `403`, `404`, `409 ENCOUNTER_VERSION_CONFLICT` / `ENCOUNTER_NOT_ACTIVE` / `COMMAND_ID_REUSED`, `422 INVALID_ENCOUNTER_ACTION` |
| `GET /api/v1/encounters/{encounterId}/actions` | `game:read` | Elenca in ordine sequenziale le azioni persistite dello scontro | `400`, `403 OWNERSHIP_VIOLATION`, `404 ENCOUNTER_NOT_FOUND` |

L'integrazione nell'ecosistema comprende l'inizializzazione del ruolo/schema PostgreSQL (`infra/postgres/05-create-encounter.sh`), l'aggiornamento dei Dockerfile multi-modulo, dei workflow GitHub Actions (`ci.yml`, `cd.yml`) e dello script di deploy (`infra/scripts/deploy-command.sh`), l'esportazione dello schema OpenAPI 3.1 in `docs/openapi/encounter-openapi.yaml`, la collezione Bruno di test end-to-end in `docs/bruno/monster-tamer-encounter/` e il riallineamento della documentazione di progetto (`User_Stories.md`, `loop.md`, `services.md`, `workflows.md`, `domain-model.md`, `verification.md`). La correttezza complessiva è coperta da test unitari sul dominio e sugli use case, regole ArchUnit, test transazionali su PostgreSQL 18 e RabbitMQ 4.2.9 reali via Testcontainers, test REST/JWT con simulazione di guasti e retry verso i servizi upstream, `EncounterPackagedIT` sul JAR di produzione, analisi statica Detekt (`0` code smell), validazione `shellcheck`/`hadolint` ed esecuzione completa di `smoke-test.sh` sullo stack Docker Compose in HTTPS.
