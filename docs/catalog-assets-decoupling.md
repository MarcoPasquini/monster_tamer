# Monster Tamers — Disaccoppiamento degli Asset del Catalogo

## Contesto e problema

Nella prima versione di Monster Catalog, gli sprite SVG delle specie risiedevano dentro `frontend/public/species/` e venivano impacchettati da Vite nell'immagine NGINX del frontend. Questa scelta creava un accoppiamento diretto di build e di deploy tra due servizi distinti: aggiungere o aggiornare una specie nel catalogo richiedeva la ricompilazione e il rilascio del frontend, e la test suite backend (`CatalogApiTest`) doveva risalire il filesystem locale fino a `frontend/public` per verificare la presenza dei file.

In parallelo, il database PostgreSQL, il dominio e le risposte REST esponevano il campo `imagePath` con un percorso relativo alla root (`/species/pyrokit.svg`). Un path relativo presuppone che gli asset siano sempre ospitati sulla stessa origine della SPA oppure costringe il client a conoscere regole infrastrutturali per concatenare una base URL. D'altra parte, salvare un URL assoluto direttamente nelle tabelle PostgreSQL legherebbe le migrazioni e i dati di seed a un unico dominio, rendendo rigido il passaggio tra ambiente di test, sviluppo locale, produzione ed eventuali CDN esterne.

## Ownership degli asset e modello dei link

Per eliminare l'accoppiamento, la proprietà fisica degli sprite e dei manifest ASCII è stata riportata interamente dentro il bounded context di `monster-catalog`, sotto `src/main/resources/catalog-assets/species/`. Il servizio espone gli asset in sola lettura sull'endpoint `GET /api/v1/catalog/assets/species/{fileName}`, sfruttando il routing `/api/v1/catalog/*` già configurato su Traefik e sul proxy di sviluppo di Vite senza introdurre container aggiuntivi.

La rappresentazione del riferimento grafico è ora divisa tra chiave interna di storage e contratto esterno HTTP:

- **Persistenza e dominio (`imageKey`)** conservano esclusivamente una chiave logica priva di dominio e di slash iniziale, come `species/pyrokit.svg`, validata sia nel modello `MonsterSpecies` sia su PostgreSQL (`^species/[a-z0-9-]+\.(svg|png|webp)$`). Il prefisso di categoria segue la convenzione delle object key S3 e consente di affiancare in futuro altre famiglie di asset sotto la stessa base URL senza collisioni.
- **Contratto REST (`imageUrl`)** espone invece al client un URL assoluto completo, costruito da `CatalogRestMapper` combinando `imageKey` con la proprietà `catalog.assets.base-url` (`CATALOG_ASSETS_BASE_URL`). Il frontend consuma il link così com'è (`<img src={species.imageUrl} />`), rimanendo agnostico rispetto all'origine che ospita i file. Solo nello sviluppo Vite, l'adapter HTTP del catalogo converte i link `/api/v1/catalog/assets/*` in path same-origin per usare il proxy esistente ed evitare richieste dirette al certificato self-signed del backend; in produzione e con CDN esterni gli URL restano invariati.

L'interfaccia `CatalogAssetsConfiguration` non contiene alcun indirizzo di fallback cablato nel codice Kotlin. I valori predefiniti verso `localhost` esistono solo nei profili `%dev` e `%test` di `application.properties`, mentre nel profilo `%prod` la variabile `CATALOG_ASSETS_BASE_URL` è obbligatoria (*fail-fast* all'avvio). Usare una base URL configurata esplicitamente evita inoltre che eventuali chiamate interne service-to-service (ad esempio dal `game-bff` verso `https://monster-catalog:8443`) producano link con hostname interni alla rete Docker non raggiungibili dal browser.

### Sicurezza, caching e migrazione dello schema

Nel browser il caricamento nativo tramite tag `<img>` o regole CSS non allega header `Authorization: Bearer`, poiché i token OAuth della SPA risiedono solo in memoria JavaScript. Trattandosi di risorse grafiche statiche globali prive di dati utente, la sola sotto-rotta `/api/v1/catalog/assets/species/{fileName}` è esposta pubblicamente in lettura (`@PermitAll` su `CatalogAssetResource`), protetta da validazione stretta sul nome file contro *path traversal* e servita con `Cache-Control: public, max-age=31536000, immutable`. Tutte le altre rotte di `/api/v1/catalog/*` mantengono la verifica JWT RS256 e l'obbligo dello scope `game:read` tramite `@RequireGameAccess` di `service-auth`.

Per preservare la compatibilità con i volumi PostgreSQL già inizializzati in cui le migrazioni `V1` e `V2` erano già state registrate da Flyway, l'aggiornamento dello schema è applicato in modo incrementale tramite `V3__migrate_species_image_path_to_image_key.sql`, che rimuove il precedente vincolo sul path, rinomina `image_path` in `image_key`, normalizza i record esistenti rimuovendo lo `/` iniziale e attiva il nuovo vincolo `CHECK`.

## Flusso a runtime e cambio dominio

```text
PostgreSQL / Domain
   imageKey = "species/pyrokit.svg"
        |
        v
CatalogRestMapper + CATALOG_ASSETS_BASE_URL
   imageUrl = "https://monsters.example.com/api/v1/catalog/assets/species/pyrokit.svg"
        |
        v
Browser (<img src={species.imageUrl} />)
        |
        | HTTPS GET (public, immutable cache 1y)
        v
Traefik --> monster-catalog (CatalogAssetResource)
```

In `compose.yaml`, `CATALOG_ASSETS_BASE_URL` eredita automaticamente l'origine pubblica definita da `KEYCLOAK_PUBLIC_URL` (`${KEYCLOAK_PUBLIC_URL}/api/v1/catalog/assets`). Cambiare dominio tra locale e produzione richiede quindi soltanto l'aggiornamento di `KEYCLOAK_PUBLIC_URL` nel file `.env`, senza toccare né il codice né il database.

Qualora in futuro si volessero spostare gli sprite su un object storage o una CDN dedicata mantenendo le stesse chiavi `species/<slug>.svg`, è sufficiente sovrascrivere la variabile nell'ambiente di deploy:

```dotenv
CATALOG_ASSETS_BASE_URL=https://cdn.monsters.example.com
```

## Riepilogo delle modifiche

La tabella seguente riassume gli interventi effettuati sui singoli livelli del sistema.

| Livello | Intervento applicato |
|---|---|
| Frontend | Rimossa `frontend/public/species/` dal progetto React e dall'immagine NGINX. |
| Database e persistenza | Aggiunta la migrazione Flyway `V3` (`image_path` → `image_key`) e allineati `MonsterSpeciesJpaEntity` e `CatalogPersistenceMapper`. |
| Dominio e applicazione | Sostituito `imagePath` con `imageKey` in `MonsterSpecies` e `SpeciesResult`, aggiornando l'invariante di validazione. |
| REST e configurazione | Introdotti `CatalogAssetResource` e `CatalogAssetsConfiguration` (*fail-fast* in `%prod`); aggiornati `CatalogDtos` (`imageUrl`), `CatalogRestMapper`, `CatalogResource` (`@RequireGameAccess` da `service-auth`) e `application.properties`. |
| Infrastruttura e verifica | Configurata `CATALOG_ASSETS_BASE_URL` in `compose.yaml`; rimossa `locateFrontendPublic()` dai test backend a favore di verifiche HTTP dirette sugli `imageUrl` (anche in `CatalogPackagedIT`), e allineati OpenAPI, `smoke-test.sh` e collezione Bruno. |

## Estensione per ASCII art fronte/retro e animazioni

Ogni specie possiede ora anche `asciiArtKey` (`ascii_art_key` in PostgreSQL), esposto come URL assoluto `asciiArtUrl`. Un singolo file `<slug>.ascii.v1.json` contiene le viste statiche `front` e `back` e l'animazione `idle`: ogni frame include entrambe le orientazioni e `frameDurationMs` definisce la cadenza. In questo modo il catalogo non deve aprire endpoint separati per ogni disegno e il client scarica un solo manifest per specie.

Il numero nel nome del file è obbligatorio perché la risposta usa cache immutabile annuale: una modifica grafica richiede un nuovo file (`ascii.v2.json`) e una migrazione roll-forward che aggiorni la chiave. `schemaVersion` dentro il JSON versiona invece la struttura del contratto. La migrazione `V4__add_species_ascii_art_key.sql` aggiunge e valorizza la colonna per le 12 specie seed, con validazione sia nel dominio sia tramite `CHECK` PostgreSQL.

Il frontend valida il manifest con Zod, lo carica tramite TanStack Query e conserva `imageUrl` come fallback durante caricamento o errore. Il renderer condiviso `frontend/src/components/monster/ascii-monster.tsx` usa testo in `<pre>`, non HTML iniettato; il pannello del catalogo offre fronte/retro e pausa dell'animazione, mentre `prefers-reduced-motion` forza la vista statica. Le card mostrano il primo fotogramma senza avviare timer.

Gli snapshot attuali di Encounter espongono ancora soltanto `imageUrl`, non `asciiArtUrl`. Quando si collegherà la UI dell'incontro, il client dovrà ricevere l'URL dal relativo snapshot oppure ricaricare esplicitamente la specie dal catalogo; non deve ricostruire nomi di file o percorsi privati.
