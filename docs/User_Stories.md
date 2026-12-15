# Monster Tamers — Backlog di progetto

Questo documento costituisce l'unico backlog normativo del progetto **Monster Tamers**, coerente con i requisiti funzionali e di sicurezza in `docs/artifacts/Requirements.pdf`.

> [!note] Nota sulle priorità e sulle storie promosse a Giallo
> Il backlog adotta lo schema a tre priorità del corso: **Rosso** (funzionalità essenziali / prima consegna), **Giallo** (seconda iterazione / consegna finale) e **Verde** (funzionalità facoltative).
>
> Poiché il team ha progettato un modello di combattimento a turni con progressione persistente e starter selezionabile, le storie originariamente facoltative **`US-09`** (*Scegliere il primo mostro*), **`US-15`** (*Sviluppare i mostri*), **`US-26`** (*Abbandonare un incontro*) e **`US-27`** (*Scegliere le azioni durante un incontro*) fanno parte integrante del *core game engine* e sono state promosse a **Giallo** (obbligatorie per la nostra consegna finale). Restano **Verdi** esclusivamente le funzionalità accessorie (personalizzazione profilo/preferenze, accesso tramite provider esterni opzionali, filtri di catalogo e cronologia, gestione amici).

> [!danger] Rosso — Funzionalità essenziali / prima consegna

> [!warning] Giallo — Seconda iterazione / consegna finale

> [!success] Verde — Funzionalità facoltative

## Account e progressi

> [!danger] US-01 — Creare un account
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** creare un account, **in modo che** i miei progressi di gioco possano essere associati a me.
>
> ### Criteri di accettazione
>
> **Caso 1:** Registrazione di un nuovo account.
>
> **Dato che** un utente non autenticato si trova nella schermata di registrazione, **quando** inserisce uno username e un indirizzo email non ancora utilizzati insieme a una password valida e conferma la richiesta, **allora** il sistema crea il nuovo account, conferma la registrazione e avvia la configurazione del secondo fattore di autenticazione.
>
> **Caso 2:** Configurazione del secondo fattore di autenticazione.
>
> **Dato che** un utente ha completato la registrazione iniziale, **quando** completa la configurazione del secondo fattore di autenticazione, **allora** l'account diventa attivo e abilitato all'accesso al gioco.
>
> **Caso 3:** Tentativo di registrazione con username o email già in uso.
>
> **Dato che** un utente si trova nella schermata di registrazione, **quando** inserisce uno username o un indirizzo email già associati a un altro account, **allora** il sistema rifiuta la registrazione e segnala che lo username o l'email non sono disponibili.
>
> **Caso 4:** Dati mancanti o formato non valido.
>
> **Dato che** un utente si trova nella schermata di registrazione, **quando** invia la richiesta con uno o più campi obbligatori vuoti (username, email o password), con un indirizzo email in formato non valido oppure con una password non conforme ai requisiti di lunghezza e sicurezza (lunghezza compresa tra 12 e 72 caratteri e diversa da username ed email), **allora** il sistema rifiuta la registrazione senza creare l'account e indica quali dati inseriti non sono validi.
>
> **Vincoli tecnici / Regole di dominio:** Registrazione ospitata da Keycloak nel realm `monster-tamer` su canale cifrato HTTPS; unicità di username ed email; policy password (`12–72` caratteri, esclusione di username/email, divieto di riuso delle ultime 5 password); memorizzazione sicura delle credenziali con hashing; configurazione TOTP come azione richiesta predefinita (nessuna conferma email obbligatoria alla registrazione).
>
> **Dipendenze:** Nessuna

> [!danger] US-02 — Accedere al gioco
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** effettuare l'accesso e chiudere la mia sessione, **in modo da** poter entrare nella mia partita in sicurezza e terminare l'accesso quando desidero.
>
> ### Criteri di accettazione
>
> **Caso 1:** Accesso con credenziali valide.
>
> **Dato che** il giocatore possiede un account registrato con secondo fattore configurato, **quando** inserisce il proprio username o indirizzo email, la password corretta e il codice del secondo fattore nella schermata di accesso, **allora** il sistema autentica il giocatore e gli consente l'accesso alle funzionalità di gioco.
>
> **Caso 2:** Accesso fallito per credenziali errate.
>
> **Dato che** un utente si trova nella schermata di accesso, **quando** inserisce uno username o un indirizzo email inesistente, una password errata oppure un codice del secondo fattore non valido, **allora** il sistema nega l'accesso e mostra un avviso di autenticazione fallita.
>
> **Caso 3:** Chiusura della sessione (logout).
>
> **Dato che** il giocatore ha una sessione attiva nel gioco, **quando** richiede di uscire dall'account, **allora** il sistema termina la sessione, riporta il giocatore allo stato non autenticato e richiede una nuova autenticazione per accedere nuovamente alle schermate riservate.
>
> **Caso 4:** Accesso negato per configurazione secondo fattore incompleta o account temporaneamente bloccato.
>
> **Dato che** un account registrato non ha ancora completato la configurazione del secondo fattore di autenticazione, oppure ha subito un blocco temporaneo dopo ripetuti tentativi di accesso falliti, **quando** l'utente tenta di accedere al gioco, **allora** il sistema impedisce l'ingresso alle funzionalità di gioco, richiedendo il completamento dell'azione obbligatoria pendente oppure segnalando il blocco temporaneo fino al termine del periodo di attesa.
>
> **Vincoli tecnici / Regole di dominio:** Autenticazione conforme a OAuth 2.0 / OIDC tramite Keycloak con Authorization Code Flow e PKCE (`S256`) sul client pubblico `monster-tamer-web`, rilascio di token JWT firmati (`RS256`) conservati esclusivamente in memoria nel browser (mai in `localStorage` o URL), rotazione dei refresh token con rigetto del riuso e chiusura sessione tramite RP-Initiated Logout. Protezione brute-force attiva sul realm (`10` tentativi falliti, blocco temporaneo non permanente con attesa progressiva da `60 s` fino a `900 s`); configurazione TOTP obbligatoria prima di completare l'accesso (nessuna conferma email obbligatoria alla registrazione; l'email è usata per identificazione e recupero password). Il solo accesso non inizializza la partita né riscatta il bonus giornaliero.
>
> **Dipendenze:** US-01

> [!danger] US-03 — Riprendere i progressi salvati
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** ritrovare i miei progressi quando torno a giocare, **in modo da** poter riprendere da dove avevo interrotto.
>
> ### Criteri di accettazione
>
> **Caso 1:** Caricamento dello stato di gioco al rientro.
>
> **Dato che** il giocatore ha accumulato progressi in sessioni precedenti (collezione di mostri con livelli e punti vita residui, squadra salvata, saldo monete e cronologia incontri), **quando** effettua l'accesso al proprio account, **allora** il sistema recupera e mostra esattamente tutti i progressi salvati.
>
> **Caso 2:** Persistenza delle modifiche tra sessioni.
>
> **Dato che** il giocatore ha modificato il proprio stato di gioco (ad esempio squadra, collezione, saldo monete o cronologia) e ha terminato la sessione, **quando** effettua un nuovo accesso in seguito, **allora** ritrova tutte le modifiche salvate prima dell'uscita.
>
> **Vincoli tecnici / Regole di dominio:** Stato persistito in modo autoritativo su PostgreSQL con schemi separati per dominio; caricamento della schermata iniziale aggregabile tramite Game BFF in sola lettura (`GET /api/v1/game/bootstrap`) senza mutazioni nascoste.
>
> **Dipendenze:** US-02

> [!success] US-04 — Personalizzare il profilo del giocatore
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere o aggiornare il mio nome giocatore, il mio avatar e la mia preferenza di fuso orario, **in modo da** poter personalizzare la mia identità e le mie impostazioni di gioco.
>
> ### Criteri di accettazione
>
> **Caso 1:** Aggiornamento di nome giocatore, avatar e fuso orario.
>
> **Dato che** il giocatore è autenticato, **quando** inserisce un nome giocatore conforme ai limiti di lunghezza e formato (da 3 a 32 caratteri, iniziato e terminato da lettera o cifra, senza spazi consecutivi), seleziona un avatar attivo tra quelli disponibili nel catalogo (oppure rimuove quello attuale) e/o imposta un fuso orario riconosciuto confermando il salvataggio, **allora** il sistema aggiorna il profilo e mostra le nuove preferenze (incluso il nuovo avatar o la sua rimozione) nell'interfaccia.
>
> **Caso 2:** Dati del profilo non validi.
>
> **Dato che** il giocatore sta modificando il proprio profilo, **quando** tenta di salvare un nome vuoto, fuori dai limiti di lunghezza (inferiore a 3 o superiore a 32 caratteri), con spazi consecutivi o con caratteri non ammessi, un avatar inesistente o non disponibile nel catalogo attivo, oppure un fuso orario non riconosciuto, **allora** il sistema rifiuta la modifica, mantiene invariati nome, avatar e fuso orario precedenti e segnala l'errore.
>
> **Vincoli tecnici / Regole di dominio:** `displayName` normalizzato (trim) di `3..32` caratteri con inizio e fine alfanumerici, supporto a lettere (inclusi i caratteri alfabetici accentati Unicode), cifre, spazio singolo e separatori `._'-`, divieto di spazi consecutivi e di caratteri HTML o di controllo; `avatarId` verificato rispetto agli avatar attivi del catalogo profilo (con supporto alla rimozione esplicita tramite `null` e rifiuto di avatar inesistenti o disattivati); `timezone` validato secondo lo standard IANA (default `UTC`, memorizzato come preferenza del profilo); aggiornamento parziale `PATCH /api/v1/players/me` con controllo di concorrenza ottimistico (`expectedVersion`).
>
> **Dipendenze:** US-02

> [!warning] US-05 — Proteggere i dati dell'account
> **Fase:** Seconda iterazione / consegna finale.
>
> **Come** giocatore, **voglio** che i dati del mio account siano protetti, **in modo che** nessun altro possa accedervi o modificarli senza autorizzazione.
>
> ### Criteri di accettazione
>
> **Caso 1:** Blocco di accessi non autenticati o con sessione non valida.
>
> **Dato che** un utente non è autenticato oppure la sua sessione è scaduta o non valida, **quando** tenta di accedere a dati o funzionalità riservate del gioco, **allora** il sistema rifiuta l'operazione e impedisce l'accesso fino a una nuova autenticazione valida.
>
> **Caso 2:** Isolamento dei dati tra giocatori diversi.
>
> **Dato che** un giocatore è autenticato con il proprio account, **quando** tenta di consultare o modificare dati del profilo o di gioco appartenenti a un altro giocatore, **allora** il sistema blocca l'operazione, non espone né modifica i dati altrui e segnala che l'accesso è negato.
>
> **Caso 3:** Protezione delle credenziali e sanitizzazione degli input.
>
> **Dato che** il giocatore invia credenziali o dati personali al sistema, **quando** questi vengono trasmessi, validati e salvati, **allora** eventuali input malformati o potenzialmente pericolosi vengono respinti o neutralizzati e le credenziali e i dati sensibili non vengono mai esposti in chiaro.
>
> **Vincoli tecnici / Regole di dominio:** Conformità a `docs/artifacts/Requirements.pdf` (Sez. 6): tutte le comunicazioni di rete (inclusi frontend/API Gateway, microservizi, Keycloak, PostgreSQL e RabbitMQ) avvengono su HTTPS/TLS con certificati dedicati; le credenziali sono protette tramite hashing sicuro gestito da Keycloak; validazione locale RS256 dei JWT Keycloak (firma, `iss`, `aud`, scadenza, scope `game:read`/`game:write`) e derivazione esclusiva dell'identità dal claim verificato `sub`; risposte `401 Unauthorized` per token assenti/scaduti/manomessi e `403 Forbidden` (`OWNERSHIP_VIOLATION`) uniforme su tutti i 5 servizi player-owned per tentativi di accesso o modifica a risorse altrui esistenti (`404 Not Found` esclusivamente per risorse inesistenti); validazione e sanitizzazione degli input con rifiuto dei campi sconosciuti (`400 MALFORMED_REQUEST`), intestazione `Cache-Control: no-store` sulle risposte API protette e container eseguiti in modalità non-root.
>
> **Dipendenze:** US-02

> [!danger] US-06 — Ricevere il bonus giornaliero di monete
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** richiedere il bonus giornaliero dal calendario di gioco, **in modo da** ottenere risorse per curare o potenziare i miei mostri e avere un incentivo a mantenere la serie di accessi.
>
> ### Criteri di accettazione
>
> **Caso 1:** Consultazione del calendario bonus in sola lettura.
>
> **Dato che** il giocatore è autenticato, **quando** consulta il calendario del bonus giornaliero, **allora** il sistema mostra se il bonus odierno è già stato riscattato, le date già riscattate nel mese corrente, il saldo attuale e l'anteprima della ricompensa prevista per oggi e per il giorno successivo, senza modificare saldo né serie.
>
> **Caso 2:** Riscatto del bonus giornaliero.
>
> **Dato che** il giocatore è autenticato e non ha ancora riscattato il bonus nella giornata corrente, **quando** richiede il bonus dal calendario di gioco, **allora** il sistema accredita sul suo saldo la quantità di monete corrispondente al giorno corrente della serie (al primo giorno di serie la ricompensa base iniziale), aggiorna la serie consecutiva e registra il riscatto odierno.
>
> **Caso 3:** Incremento della ricompensa su giorni consecutivi.
>
> **Dato che** il giocatore ha già riscattato il bonus nella giornata immediatamente precedente, **quando** riscatta il bonus nella giornata corrente, **allora** la serie consecutiva aumenta di 1 e la ricompensa accreditata cresce dell'incremento configurato rispetto al giorno precedente (ad esempio da 100 a 125, poi 150 monete).
>
> **Caso 4:** Prevenzione del doppio riscatto nella stessa giornata.
>
> **Dato che** il giocatore ha già riscattato il bonus giornaliero nella giornata corrente, **quando** tenta di riscattarlo nuovamente nello stesso giorno, **allora** il sistema non accredita ulteriori monete e mantiene invariati saldo e serie.
>
> **Caso 5:** Azzeramento della serie dopo un giorno senza riscatto.
>
> **Dato che** il giocatore ha lasciato trascorrere almeno una giornata senza riscattare il bonus, **quando** effettua il riscatto successivo, **allora** la serie riparte dal primo giorno e viene accreditata la ricompensa base iniziale.
>
> **Vincoli tecnici / Regole di dominio:** Il portafoglio iniziale ha saldo di `0` monete. Gli importi base e di incremento sono configurabili (regola vigente: il primo giorno di una serie consecutiva accredita `100` monete; ogni giorno consecutivo successivo aumenta il premio di `25` monete; un giorno saltato azzera la serie). La consultazione dello stato calendario avviene in sola lettura; il riscatto è un comando esplicito e idempotente (mai attivato da una lettura o dal solo login). La data di gioco è determinata dal fuso orario globale configurato sul server (attualmente `UTC`).
>
> **Dipendenze:** US-02

> [!success] US-07 — Accedere tramite provider esterni (Google o Facebook)
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** poter accedere tramite un mio account Google o Facebook quando l'opzione è attiva, **in modo da** autenticarmi più rapidamente senza gestire nuove credenziali locali.
>
> ### Criteri di accettazione
>
> **Caso 1:** Accesso o registrazione tramite provider esterno configurato.
>
> **Dato che** almeno un provider esterno (Google o Facebook) è abilitato nell'ambiente e l'utente si trova nella schermata di accesso, **quando** sceglie quel provider e completa l'autenticazione esterna, **allora** il sistema autentica il giocatore (creando un nuovo account di gioco al primo utilizzo) e consente l'accesso al gioco.
>
> **Caso 2:** Collegamento controllato a un account esistente.
>
> **Dato che** l'identità restituita dal provider esterno usa un indirizzo email già associato a un account esistente, **quando** l'utente completa il primo accesso esterno, **allora** il sistema non fonde automaticamente i due account ma richiede una conferma autenticata del proprietario prima di collegarli.
>
> **Caso 3:** Provider esterni non configurati.
>
> **Dato che** le credenziali dei provider esterni non sono configurate nell'ambiente, **quando** l'utente apre la schermata di accesso, **allora** le opzioni Google/Facebook non sono attive e il giocatore utilizza l'accesso standard (`US-02`).
>
> **Vincoli tecnici / Regole di dominio:** Identity brokering gestito da Keycloak; i provider Google e Facebook sono dichiarati nel realm ma restano disabilitati finché non vengono forniti client ID e secret tramite configurazione protetta. I token rilasciati dai provider esterni non vengono esposti al browser né copiati nei JWT applicativi; il collegamento di account esistenti usa il flusso autenticato `first-broker-login`.
>
> **Dipendenze:** US-02

## Collezione di mostri

> [!danger] US-08 — Ricevere una collezione iniziale
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** ricevere il mio primo mostro iniziale e attivare il mio portafoglio quando comincio a giocare, **in modo da** inaugurare la mia collezione e poter formare la mia prima squadra.
>
> ### Criteri di accettazione
>
> **Caso 1:** Assegnazione del mostro iniziale e attivazione del portafoglio al primo avvio.
>
> **Dato che** un nuovo giocatore autenticato accede per la prima volta al gioco con la collezione vuota, **quando** completa l'inizializzazione della partita scegliendo il proprio mostro iniziale (`US-09`), **allora** il sistema assegna alla sua collezione personale esattamente 1 mostro iniziale (della specie scelta) a livello 1 con punti vita al massimo (100%) e attiva il suo portafoglio iniziale con saldo pari a 0 monete.
>
> **Caso 2:** Prevenzione di una doppia assegnazione iniziale.
>
> **Dato che** il giocatore ha già completato l'inizializzazione della partita in precedenza, **quando** accede nuovamente al gioco oppure invia una nuova richiesta di inizializzazione, **allora** il sistema non assegna alcun altro mostro iniziale e preserva integralmente la collezione e il portafoglio esistenti.
>
> **Vincoli tecnici / Regole di dominio:** La cardinalità iniziale è configurabile (`profile.initialization.max-starter-count`) ma impostata a `1` starter scelto obbligatoriamente dal giocatore (`US-09`), senza alcun bundle predefinito assegnato automaticamente senza scelta. Inizializzazione durevole e idempotente (`Idempotency-Key`) orchestrata una sola volta per giocatore tra Player Profile, Collection & Team (1 starter a livello 1 e 100% HP) ed Economy & Progression (portafoglio a `0` monete), con recupero in avanti in caso di errori transitori.
>
> **Dipendenze:** US-02

> [!warning] US-09 — Scegliere il primo mostro
> **Fase:** Seconda iterazione / consegna finale *(promossa da facoltativa a obbligatoria per il core game engine scelto)*.
>
> **Come** giocatore, **voglio** scegliere il mio primo mostro tra quelli disponibili nel catalogo, **in modo da** poter personalizzare la mia strategia iniziale.
>
> ### Criteri di accettazione
>
> **Caso 1:** Selezione del mostro iniziale dal catalogo.
>
> **Dato che** il giocatore sta completando il primo avvio e non possiede ancora alcun mostro nella collezione, **quando** seleziona una specie disponibile nel catalogo e conferma la scelta, **allora** il mostro scelto viene aggiunto alla sua collezione a livello 1 con punti vita al massimo.
>
> **Caso 2:** Impossibilità di ripetere la scelta iniziale e sicurezza sui retry di rete.
>
> **Dato che** il giocatore ha già scelto e ricevuto il proprio primo mostro, **quando** invia una nuova richiesta per eseguire nuovamente la selezione iniziale, **allora** il sistema rifiuta l'operazione con un errore segnalando che l'inizializzazione è già stata completata; se invece viene ritrasmessa per un problema di rete la stessa identica richiesta originale, il sistema restituisce in modo idempotente l'esito già completato senza duplicare il mostro iniziale né generare un errore spurio.
>
> **Caso 3:** Selezione di una specie non valida.
>
> **Dato che** il giocatore sta effettuando la selezione iniziale, **quando** indica una specie inesistente nel catalogo, **allora** il sistema rifiuta la scelta senza inizializzare la collezione e consente di riprovare con una specie valida.
>
> **Vincoli tecnici / Regole di dominio:** Validazione della specie rispetto al catalogo globale (cardinalità configurabile, impostata a `1` starter scelto obbligatoriamente); in caso di specie non valida la partita resta non inizializzata e nessun profilo o portafoglio viene finalizzato in modo inconsistente. La ripetizione tecnica della stessa richiesta con medesima `Idempotency-Key` e identico payload restituisce l'esito già completato senza duplicazioni, mentre una nuova richiesta dopo il completamento viene rifiutata con `409 Conflict` (`GAME_ALREADY_INITIALIZED`) e il riuso della stessa chiave con payload diverso con `409 Conflict` (`IDEMPOTENCY_KEY_REUSED`).
>
> **Dipendenze:** US-08, US-11

> [!danger] US-10 — Visualizzare la propria collezione
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare i mostri che possiedo, **in modo da** sapere quali mostri posso utilizzare, curare o schierare in squadra.
>
> ### Criteri di accettazione
>
> **Caso 1:** Visualizzazione dell'elenco dei mostri posseduti.
>
> **Dato che** il giocatore è autenticato e possiede almeno un mostro, **quando** apre la propria collezione, **allora** il sistema mostra esclusivamente i mostri appartenenti al giocatore, indicando per ciascuno immagine, nome, tipo elementale, livello, punti vita attuali e massimi e distinguendo chiaramente lo stato vitale (disponibile oppure esausto in knockdown) dallo stato di schieramento (in squadra con la rispettiva posizione di slot oppure non in squadra), così che un mostro possa risultare contemporaneamente in squadra ed esausto in knockdown dopo uno scontro fino a quando non viene curato o rimosso.
>
> **Caso 2:** Collezione vuota prima dell'inizializzazione.
>
> **Dato che** il giocatore è autenticato ma non ha ancora completato l'inizializzazione iniziale della partita (`US-08`) e non possiede alcun mostro, **quando** apre la propria collezione, **allora** la schermata indica chiaramente l'assenza di mostri posseduti.
>
> **Vincoli tecnici / Regole di dominio:** Proprietà derivata dal claim verificato `sub`; stato vitale (`AVAILABLE` / `KNOCKED_DOWN`) e stato di schieramento (`inTeam`, `teamSlotPosition` in `1..3`) sono modellati in modo ortogonale.
>
> **Dipendenze:** US-08

> [!danger] US-11 — Consultare il catalogo completo dei mostri
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** consultare tutti i mostri esistenti nel gioco, **in modo da** capire quali specie potrei incontrare o ottenere.
>
> ### Criteri di accettazione
>
> **Caso 1:** Consultazione di tutte le specie del gioco.
>
> **Dato che** il giocatore è autenticato, **quando** apre il catalogo completo, **allora** il sistema mostra l'elenco di tutte le specie di mostri del gioco (sia già possedute sia non ancora ottenute) con immagine, nome e tipo elementale.
>
> **Dipendenze:** US-02

> [!danger] US-12 — Visualizzare i dettagli di un mostro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare l'immagine, le caratteristiche e le relazioni elementali di un mostro, **in modo da** poter valutare quanto possa essere utile negli incontri.
>
> ### Criteri di accettazione
>
> **Caso 1:** Dettagli di una specie nel catalogo.
>
> **Dato che** il giocatore sta consultando il catalogo completo, **quando** seleziona una specie specifica, **allora** il sistema mostra la scheda dettagliata contenente immagine, tipo elementale (con le relative relazioni di efficacia rispetto agli altri tipi), statistiche base (vita, attacco, velocità) e abilità disponibili con tipo, potenza e precisione.
>
> **Caso 2:** Dettagli di un mostro posseduto nella collezione.
>
> **Dato che** il giocatore sta consultando la propria collezione personale, **quando** seleziona uno dei mostri che possiede, **allora** il sistema mostra immagine, tipo elementale, livello attuale, punti vita residui rispetto ai massimi, valori di attacco e velocità al livello attuale, abilità ed eventuale stato esausto/knockdown (0 punti vita).
>
> **Caso 3:** Mostro non trovato o non accessibile.
>
> **Dato che** il giocatore richiede i dettagli di una specie inesistente nel catalogo oppure di un mostro posseduto inesistente o appartenente a un altro giocatore, **quando** il sistema verifica la richiesta, **allora** rifiuta l'operazione senza esporre alcun dato e segnala che il mostro non è disponibile o non è accessibile.
>
> **Vincoli tecnici / Regole di dominio:** 7 tipi elementali (`FIRE`, `WATER`, `GRASS`, `ELECTRIC`, `EARTH`, `ICE`, `NORMAL`) con matrice 7×7 di efficacia (`0.50`, `1.00`, `2.00`); ogni specie dispone di immagine servita dal catalogo e di almeno due caratteristiche che influenzano gli incontri (`docs/artifacts/Requirements.pdf`, Sez. 4); le statistiche al livello `L ∈ [1..100]` sono derivate deterministicamente dalle statistiche base mediante aritmetica intera esatta (`monster-stats`). Risposte `404 Not Found` per specie o esemplari inesistenti e `403 Forbidden` per tentativi di accesso a mostri posseduti da altri giocatori (in coerenza con `US-05`).
>
> **Dipendenze:** US-10, US-11

> [!danger] US-13 — Ricevere un mostro ottenuto durante un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** che un mostro sconfitto non ancora presente nella mia collezione venga aggiunto ai miei mostri posseduti, **in modo da** ampliare le mie possibilità di scelta future.
>
> ### Criteri di accettazione
>
> **Caso 1:** Aggiunta persistente di una nuova specie alla collezione.
>
> **Dato che** il giocatore ha vinto un incontro contro un avversario di una specie non ancora presente nella propria collezione, **quando** lo scontro si conclude con la vittoria, **allora** il sistema aggiunge permanentemente quel mostro alla collezione del giocatore al livello dell'avversario sconfitto e con il 25% dei suoi punti vita massimi.
>
> **Caso 2:** Visibilità e utilizzabilità del nuovo mostro in collezione.
>
> **Dato che** un nuovo mostro è stato acquisito al termine di un incontro vinto, **quando** il giocatore apre la propria collezione, **allora** il nuovo mostro compare nell'elenco dei mostri posseduti ed è disponibile per essere curato, potenziato o inserito in squadra.
>
> **Vincoli tecnici / Regole di dominio:** Un giocatore può possedere al massimo un esemplare per specie (`UNIQUE (player_id, species_id)`); i punti vita iniziali del mostro acquisito sono `max(1, floor(maxHp × 25 / 100))`. Per i casi in cui la specie sia già posseduta dal giocatore si applicano le regole di potenziamento o bonus duplicato definite in `US-24`.
>
> **Dipendenze:** US-10, US-22

> [!danger] US-14 — Curare un mostro della collezione tramite pozioni
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** spendere monete direttamente dalla mia collezione per curare un mostro tramite pozioni di tre diversi livelli, **in modo da** ripristinarne una quantità fissa di punti vita (anche quando è esausto in knockdown) prima di affrontare un incontro.
>
> ### Criteri di accettazione
>
> **Caso 1:** Cura immediata di un mostro ferito.
>
> **Dato che** un mostro nella collezione ha punti vita inferiori al massimo e il giocatore possiede monete sufficienti per il livello di pozione scelto, **quando** acquista la pozione sulla scheda del mostro, **allora** il sistema scala l'intero prezzo della pozione dal saldo monete e incrementa istantaneamente i punti vita del mostro della quantità fissa prevista, senza superare il valore massimo (anche in caso di cura parziale).
>
> **Caso 2:** Recupero di un mostro esausto in knockdown.
>
> **Dato che** un mostro nella collezione si trova in stato esausto/knockdown a 0 punti vita (`US-25`) e il giocatore possiede monete sufficienti per il livello di pozione scelto, **quando** acquista la pozione per quel mostro, **allora** il sistema scala il prezzo dal saldo monete, ripristina i punti vita della quantità prevista (fino al massimo) e riporta il mostro allo stato disponibile, rendendolo nuovamente selezionabile in squadra.
>
> **Caso 3:** Monete insufficienti per la cura.
>
> **Dato che** il giocatore non possiede abbastanza monete per il livello di pozione selezionato, **quando** tenta di curare il mostro, **allora** il sistema blocca l'acquisto, mantiene invariati punti vita e saldo monete e mostra un avviso di fondi insufficienti.
>
> **Caso 4:** Mostro già al massimo dei punti vita.
>
> **Dato che** il mostro selezionato ha già i punti vita al massimo, **quando** il giocatore tenta di acquistare una pozione per quel mostro, **allora** il sistema impedisce l'operazione lasciando invariato il saldo monete per evitare sprechi.
>
> **Vincoli tecnici / Regole di dominio:** Nessun inventario né negozio separato: l'acquisto si applica immediatamente dal contesto del mostro posseduto mediante workflow durevole e idempotente (`Idempotency-Key`). Regole iniziali configurabili (non costanti nel codice): pozione base `100` monete / `+25 HP`; pozione pro `200` monete / `+50 HP`; pozione ultra `375` monete / `+100 HP`. Un mostro `KNOCKED_DOWN` passa allo stato `AVAILABLE` dopo la cura.
>
> **Dipendenze:** US-06, US-10, US-24, US-25

> [!warning] US-15 — Sviluppare i mostri
> **Fase:** Seconda iterazione / consegna finale *(promossa da facoltativa a obbligatoria per il core game engine scelto)*.
>
> **Come** giocatore, **voglio** potenziare di livello i miei mostri spendendo monete, **in modo da** aumentarne le statistiche e sviluppare strategie più efficaci nel tempo.
>
> ### Criteri di accettazione
>
> **Caso 1:** Acquisto di un potenziamento di livello con successo.
>
> **Dato che** il giocatore seleziona un mostro attivo (con almeno 1 punto vita e sotto il livello massimo) nella propria collezione e dispone di monete pari o superiori al costo richiesto per quel mostro, **quando** acquista il potenziamento, **allora** il sistema scala le monete dal saldo, aumenta di 1 il livello del mostro, incrementa le sue statistiche (vita massima, attacco, velocità), adatta proporzionalmente i punti vita attuali alla nuova vita massima garantendo sempre almeno 1 punto vita e aggiorna il costo per il potenziamento successivo.
>
> **Caso 2:** Monete insufficienti per il potenziamento.
>
> **Dato che** il giocatore dispone di un saldo monete inferiore al costo richiesto per potenziare il mostro selezionato, **quando** tenta di acquistare il potenziamento, **allora** il sistema rifiuta l'operazione, mantiene invariati livello, statistiche e saldo monete e mostra un avviso di fondi insufficienti.
>
> **Caso 3:** Potenziamento non consentito su mostro esausto in knockdown.
>
> **Dato che** il mostro selezionato si trova in stato esausto/knockdown a 0 punti vita (`US-25`), **quando** il giocatore tenta di acquistarne il potenziamento di livello, **allora** il sistema rifiuta l'operazione, mantiene invariati saldo monete, livello e stato del mostro e segnala che il mostro deve prima essere curato con una pozione (`US-14`).
>
> **Caso 4:** Potenziamento non consentito su mostro già al livello massimo.
>
> **Dato che** il mostro selezionato ha già raggiunto il livello massimo (100), **quando** il giocatore tenta di acquistarne un ulteriore potenziamento di livello, **allora** il sistema rifiuta l'operazione, mantiene invariati saldo monete, livello e statistiche del mostro e segnala che il mostro non è ulteriormente potenziabile.
>
> **Vincoli tecnici / Regole di dominio:** Regola iniziale configurabile (non costante nel codice): il primo potenziamento acquistato per uno specifico mostro costa `500` monete; ogni potenziamento acquistato con successo in precedenza per quel medesimo mostro incrementa il prezzo successivo di `150` monete (`500`, `650`, `800`, ...). Gli aumenti di livello ottenuti tramite vittoria in incontro (`US-24`) non incrementano questo contatore. Livello massimo `100`; scalatura proporzionale della vita residua `clamp(((currentHp × newMaxHp) + (oldMaxHp / 2)) / oldMaxHp, 1, newMaxHp)`; workflow durevole e idempotente con verifica del preventivo (`expectedSuccessfulUpgrades` / `expectedCurrentLevel`).
>
> **Dipendenze:** US-06, US-10, US-14, US-24, US-25

> [!success] US-16 — Filtrare il catalogo dei mostri
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** filtrare il catalogo per tipo elementale o per nome, **in modo da** individuare rapidamente le specie, le abilità e le relazioni elementali che mi interessano.
>
> ### Criteri di accettazione
>
> **Caso 1:** Filtro valido del catalogo per tipo o nome.
>
> **Dato che** il giocatore sta consultando il catalogo, **quando** applica un filtro per tipo elementale e/o una ricerca parziale sul nome (oppure consulta le abilità per tipo o le relazioni di efficacia tra tipi), **allora** il sistema mostra esclusivamente gli elementi che corrispondono ai criteri selezionati.
>
> **Caso 2:** Criterio di filtro non valido.
>
> **Dato che** il giocatore inserisce un tipo elementale non riconosciuto o un criterio di ricerca non valido, **quando** invia la richiesta di filtro, **allora** il sistema rifiuta il criterio e mostra un avviso di errore senza restituire risultati incoerenti.
>
> **Vincoli tecnici / Regole di dominio:** Parametri query opzionali su `/api/v1/catalog/species` (`type`, `name` case-insensitive con escape dei caratteri wildcard `LIKE`), `/api/v1/catalog/abilities` (`type`) e `/api/v1/catalog/type-effectiveness` (`attackingType`, `defendingType`); risposta `400` su parametri non validi.
>
> **Dipendenze:** US-11

## Squadre

> [!danger] US-17 — Creare una squadra
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** creare una squadra ordinata usando i mostri della mia collezione, **in modo da** potermi preparare per un incontro scegliendo anche quale mostro schierare per primo.
>
> ### Criteri di accettazione
>
> **Caso 1:** Creazione e salvataggio di una nuova squadra ordinata.
>
> **Dato che** il giocatore si trova nella gestione squadra e possiede almeno un mostro disponibile nella collezione, **quando** assegna da 1 a 3 mostri idonei negli slot ordinati della squadra (da 1 a 3) e conferma il salvataggio, **allora** la nuova squadra viene salvata nell'ordine scelto e impostata come squadra attiva, con il mostro nel primo slot (mostro di punta) designato a entrare per primo in combattimento all'inizio di uno scontro.
>
> **Caso 2:** Rimozione di un mostro prima del salvataggio.
>
> **Dato che** il giocatore ha inserito un mostro in uno slot durante la composizione della squadra, **quando** lo rimuove prima di confermare il salvataggio, **allora** lo slot torna libero e il mostro torna selezionabile dalla collezione.
>
> **Vincoli tecnici / Regole di dominio:** La squadra è una sequenza ordinata di `1..3` slot (`slotPosition` in `1..3`) compattati al salvataggio; lo slot `1` identifica il mostro di punta che entra per primo in campo all'avvio dello scontro.
>
> **Dipendenze:** US-08

> [!danger] US-18 — Modificare una squadra
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** sostituire, rimuovere o riordinare i mostri della mia squadra, **in modo da** poter adattare la mia strategia e il mostro di punta prima di un incontro.
>
> ### Criteri di accettazione
>
> **Caso 1:** Sostituzione di un mostro in squadra.
>
> **Dato che** il giocatore ha già una squadra salvata e apre la modifica squadra, **quando** sostituisce un mostro presente in uno slot con un altro mostro idoneo della propria collezione e conferma il salvataggio, **allora** la squadra attiva viene aggiornata con il nuovo mostro nella posizione scelta.
>
> **Caso 2:** Rimozione di un mostro da una squadra salvata.
>
> **Dato che** il giocatore sta modificando una squadra salvata composta da almeno 2 mostri, **quando** rimuove un mostro e conferma il salvataggio, **allora** lo slot viene liberato, i mostri restanti vengono mantenuti nell'ordine relativo degli slot e la squadra aggiornata viene salvata.
>
> **Caso 3:** Riordino degli slot e cambio del mostro di punta.
>
> **Dato che** il giocatore sta modificando una squadra salvata composta da almeno 2 mostri, **quando** modifica l'ordine degli slot (ad esempio spostando un altro mostro nel primo slot) e conferma il salvataggio, **allora** la squadra attiva viene salvata con il nuovo ordine degli slot e il mostro collocato nel primo slot diventa il nuovo mostro di punta che entra per primo in combattimento.
>
> **Caso 4:** Annullamento delle modifiche non salvate.
>
> **Dato che** il giocatore ha apportato modifiche (aggiunte, rimozioni, sostituzioni o riordino degli slot) a una squadra salvata, **quando** annulla l'operazione o esce dalla schermata senza salvare, **allora** le modifiche vengono scartate e resta attiva la configurazione precedentemente salvata.
>
> **Vincoli tecnici / Regole di dominio:** Aggiornamento atomico della squadra con controllo di concorrenza ottimistico (`expectedVersion`) e compattazione ordinata degli slot (`1..3`); il mostro nello slot `1` è il mostro di punta che apre il combattimento. Il riordino degli slot a parità di livelli non invalida un'anteprima incontro già generata (`US-21`).
>
> **Dipendenze:** US-17

> [!danger] US-19 — Verificare la validità di una squadra
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** sapere se la squadra selezionata rispetta le regole del gioco, **in modo da** non salvare o avviare un incontro con una squadra non valida.
>
> ### Criteri di accettazione
>
> **Caso 1:** Squadra vuota non valida.
>
> **Dato che** la squadra in creazione o modifica non contiene alcun mostro, **quando** il giocatore tenta di salvarla o di avviare un incontro, **allora** il sistema la segnala come non valida, impedisce il salvataggio o l'avvio e comunica che occorre selezionare almeno un mostro.
>
> **Caso 2:** Raggiungimento del limite massimo di mostri.
>
> **Dato che** la squadra contiene già 3 mostri, **quando** il giocatore tenta di aggiungerne un quarto dalla collezione, **allora** il sistema impedisce l'aggiunta e comunica che la squadra ha raggiunto il numero massimo di componenti.
>
> **Caso 3:** Prevenzione di mostri duplicati in squadra.
>
> **Dato che** un mostro della collezione è già inserito in uno slot della squadra, **quando** il giocatore consulta la lista dei mostri selezionabili, **allora** quel mostro risulta non selezionabile con chiara indicazione che è già presente in squadra.
>
> **Caso 4:** Prevenzione di mostri esausti in squadra.
>
> **Dato che** un mostro della collezione ha 0 punti vita (esausto), **quando** il giocatore consulta la lista dei mostri selezionabili, **allora** quel mostro risulta non selezionabile con chiara indicazione che è esausto.
>
> **Caso 5:** Conferma di squadra valida per l'incontro.
>
> **Dato che** la squadra attiva contiene da 1 a 3 mostri distinti della collezione del giocatore, tutti con almeno 1 punto vita, **quando** il giocatore accede alla fase di avvio incontro, **allora** la squadra viene riconosciuta come valida ed è consentito avviare uno scontro.
>
> **Caso 6:** Squadra contenente mostri esausti non valida per l'incontro.
>
> **Dato che** la squadra attiva salvata include almeno un mostro andato esausto a 0 punti vita (ad esempio al termine di uno scontro precedente), **quando** il giocatore tenta di consultare l'incontro o avviare uno scontro, **allora** il sistema segnala la squadra come non valida, impedisce l'operazione e indica che occorre curare (`US-14`) o rimuovere (`US-18`) i mostri esausti.
>
> **Vincoli tecnici / Regole di dominio:** Una squadra valida rispetta tutti i seguenti invarianti autoritativi lato server e database: dimensione `1..3`, proprietà di ogni mostro in capo al giocatore autenticato, assenza di duplicati nello stesso team e tutti i membri in stato `AVAILABLE` (`currentHp > 0`). Un mostro entrato in stato `KNOCKED_DOWN` dopo uno scontro resta nello slot della squadra salvata (rendendo la squadra temporaneamente non valida finché il mostro non viene curato con una pozione tramite `US-14` oppure rimosso/sostituito tramite `US-18`).
>
> **Dipendenze:** US-17, US-18

## Incontri

> [!danger] US-20 — Consultare l'incontro disponibile
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare l'incontro disponibile e le caratteristiche dell'avversario, **in modo da** poter valutare la sfida e preparare al meglio la mia squadra.
>
> ### Criteri di accettazione
>
> **Caso 1:** Generazione e blocco dell'avversario proposto.
>
> **Dato che** il giocatore si trova nella fase di preparazione con una squadra valida e senza alcun incontro già attivo, **quando** consulta l'incontro disponibile, **allora** il sistema propone esattamente 1 mostro avversario generato casualmente e lo mantiene bloccato (per specie e fascia di difficoltà) fino all'avvio dello scontro, impedendo rigenerazioni gratuite dell'avversario.
>
> **Caso 2:** Visualizzazione delle caratteristiche dell'avversario.
>
> **Dato che** il mostro avversario è stato generato, **quando** il giocatore ne consulta l'anteprima, **allora** visualizza specie, immagine, tipo elementale, abilità, statistiche scalate, livello e fascia di difficoltà.
>
> **Caso 3:** Generazione iniziale e ricalcolo automatico del livello avversario al cambio dei livelli della squadra.
>
> **Dato che** la squadra attiva del giocatore ha determinati livelli, **quando** l'avversario viene generato inizialmente oppure consultato nuovamente dopo che i livelli della squadra sono cambiati durante la preparazione (ad esempio per un potenziamento di livello o una modifica dei componenti), **allora** il sistema imposta o ricalcola automaticamente il livello e le statistiche dell'avversario in proporzione ai livelli attuali della squadra e alla fascia di difficoltà estratta, mantenendo sempre bloccate la specie e la fascia di difficoltà originali.
>
> **Caso 4:** Consultazione impedita con squadra non valida o vuota.
>
> **Dato che** il giocatore non ha ancora formato una squadra oppure la squadra attiva non è valida (perché vuota o contenente almeno un mostro esausto a 0 punti vita), **quando** tenta di consultare l'incontro disponibile, **allora** il sistema rifiuta la generazione dell'anteprima e segnala il problema presente sulla squadra.
>
> **Caso 5:** Consultazione impedita con incontro già attivo.
>
> **Dato che** il giocatore ha già un incontro attivo non ancora concluso, **quando** tenta di consultare o generare una nuova anteprima di incontro, **allora** il sistema impedisce di generare una nuova anteprima finché lo scontro in corso non è concluso.
>
> **Vincoli tecnici / Regole di dominio:** Il livello avversario è calcolato in aritmetica intera esatta come media 1-armonica arrotondata (`HALF_UP`) dei livelli dei mostri della squadra attiva sommata a una soglia intera `threshold` estratta uniformemente nel range configurato `[0..+2]`, con risultato limitato a `1..100`; le statistiche sono scalate tramite `monster-stats`. Se esiste già un'anteprima `PENDING` e i livelli della squadra cambiano, la consultazione ricalcola automaticamente livello e statistiche preservando `lockedSpeciesId` e `lockedThreshold`; l'anteprima `PENDING` è intenzionalmente priva di `TTL` per impedire exploit di *slow-reroll*.
>
> **Dipendenze:** US-11, US-19

> [!danger] US-21 — Avviare un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** avviare un incontro con la squadra selezionata, **in modo da** poter affrontare l'avversario proposto.
>
> ### Criteri di accettazione
>
> **Caso 1:** Avvio dell'incontro con successo.
>
> **Dato che** il giocatore possiede una squadra valida, non ha un incontro già attivo e dispone di un'anteprima valida dell'avversario proposto, **quando** conferma l'avvio dell'incontro, **allora** si apre lo scontro 1 contro 1 contro il mostro avversario generato, utilizzando lo stato attuale e l'ordine degli slot della squadra del giocatore (a partire dal mostro di punta nel primo slot).
>
> **Caso 2:** Blocco dell'avvio con squadra non valida o modificata.
>
> **Dato che** la squadra attiva non rispetta più le regole di validità (oppure i livelli della squadra sono cambiati rispetto all'anteprima consultata), **quando** il giocatore tenta di avviare l'incontro, **allora** il sistema impedisce l'avvio e comunica il motivo del blocco (richiedendo di sistemare la squadra o aggiornare l'anteprima).
>
> **Caso 3:** Blocco dell'avvio con incontro già attivo.
>
> **Dato che** il giocatore ha già un incontro attivo non ancora concluso, **quando** tenta di avviare un nuovo incontro, **allora** il sistema impedisce la creazione di un secondo scontro parallelo e rimanda a riprendere quello in corso (`US-31`).
>
> **Caso 4:** Blocco dell'avvio senza un'anteprima valida disponibile.
>
> **Dato che** non esiste alcuna anteprima di incontro disponibile per il giocatore oppure l'anteprima indicata è già stata consumata in uno scontro precedente, **quando** il giocatore tenta di avviare un incontro, **allora** il sistema rifiuta l'avvio e mostra un avviso chiaro che invita a consultare prima un'anteprima valida (`US-20`).
>
> **Vincoli tecnici / Regole di dominio:** Comando protetto da `Idempotency-Key` con rivalidazione autoritativa della squadra, verifica della coerenza dei livelli rispetto all'anteprima (`teamLevelsFingerprint`, multiset ordinato dei livelli indipendente dall'ordine degli slot), congelamento di snapshot immutabili di squadra, avversario e matrice 7×7 di efficacia elementale, e vincolo di al più un incontro attivo per giocatore. Le cure con pozioni (`US-14`) e il riordino degli slot (`US-18`) a parità di livelli della squadra non invalidano l'anteprima e vengono recepiti nello snapshot iniziale dello scontro.
>
> **Dipendenze:** US-20

> [!danger] US-22 — Risolvere un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** che un incontro venga risolto a turni secondo le regole del gioco, **in modo da** sapere se ho vinto o perso e con quali conseguenze sulla squadra.
>
> ### Criteri di accettazione
>
> **Caso 1:** Ordine di turno basato sulla velocità.
>
> **Dato che** è in corso un turno di combattimento in cui entrambi i mostri eseguono un attacco, **quando** il turno viene risolto, **allora** il mostro con velocità più alta attacca per primo (a parità di velocità il mostro del giocatore attacca per primo) e, se il primo colpo porta a 0 i punti vita del bersaglio, il mostro sconfitto non esegue alcun contrattacco.
>
> **Caso 2:** Efficacia elementale, affinità elementale (STAB) e precisione negli attacchi.
>
> **Dato che** un mostro esegue un'abilità contro l'avversario, **quando** l'attacco viene risolto, **allora** il danno inflitto dipende dalle statistiche dell'attaccante, da potenza e precisione dell'abilità, dall'efficacia del tipo elementale dell'abilità contro il tipo del difensore (risultando ridotto, normale o amplificato, oppure nullo se il colpo manca il bersaglio) e include un bonus di affinità elementale (STAB) quando l'abilità usata è dello stesso tipo elementale del mostro attaccante.
>
> **Caso 3:** Condizione di vittoria.
>
> **Dato che** è in corso uno scontro, **quando** i punti vita del mostro avversario raggiungono 0, **allora** lo scontro termina immediatamente con esito di vittoria.
>
> **Caso 4:** Cambio obbligato al KO di un mostro del giocatore.
>
> **Dato che** il mostro attivo del giocatore raggiunge 0 punti vita e restano altri mostri vivi in squadra, **quando** il turno si conclude, **allora** il giocatore deve scegliere quale compagno vivo far entrare in campo per proseguire al turno successivo, senza subire un attacco gratuito durante la sostituzione forzata.
>
> **Caso 5:** Condizione di sconfitta.
>
> **Dato che** l'ultimo mostro vivo della squadra del giocatore raggiunge 0 punti vita, **quando** non restano altri compagni disponibili in squadra, **allora** lo scontro termina immediatamente con esito di sconfitta.
>
> **Caso 6:** Persistenza dei danni a fine scontro.
>
> **Dato che** lo scontro è terminato con vittoria o sconfitta, **quando** il giocatore torna alla fase di preparazione, **allora** i mostri sopravvissuti della squadra mantengono esattamente i punti vita residui dello scontro senza rigenerarli automaticamente.
>
> **Vincoli tecnici / Regole di dominio:** Verifica di precisione (`1..100 <= accuracy`, mancato = `0` danno); danno intero deterministico `max(1, floor((attack × power × effectivenessBp × stabBp) / (50 × 100 × 100)))` con `effectivenessBp ∈ {50, 100, 200}` (`0.5×`, `1.0×`, `2.0×`) dalla matrice 7×7 del catalogo e bonus `STAB` `1.25×` (`125` bp) se il tipo dell'abilità coincide con il tipo dell'attaccante; parità di velocità risolta deterministicamente a favore del giocatore; fase dedicata `AWAITING_FORCED_SWITCH` al KO con panchina viva.
>
> **Dipendenze:** US-21

> [!danger] US-23 — Visualizzare i dettagli del risultato di un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** vedere i dettagli del risultato al termine di un incontro, **in modo da** comprenderne l'esito, le ricompense e le conseguenze sulla mia squadra.
>
> ### Criteri di accettazione
>
> **Caso 1:** Riepilogo di vittoria.
>
> **Dato che** uno scontro si è concluso con esito di vittoria, **quando** il giocatore visualizza la schermata di risultato, **allora** vede l'esito positivo, le monete ottenute, l'eventuale mostro acquisito o potenziato (oppure il bonus monete per duplicato) e lo stato di salute aggiornato della propria squadra.
>
> **Caso 2:** Riepilogo di sconfitta.
>
> **Dato che** uno scontro si è concluso con esito di sconfitta, **quando** il giocatore visualizza la schermata di risultato, **allora** vede l'esito negativo, l'assenza di ricompense e lo stato aggiornato della squadra, inclusi gli eventuali mostri rimossi definitivamente o messi in knockdown.
>
> **Caso 3:** Riepilogo di fuga *(estensione iterazione 2 di `US-26`)*.
>
> **Dato che** uno scontro si è concluso per fuga del giocatore (`US-26`), **quando** il giocatore visualizza la schermata di risultato, **allora** vede l'esito di fuga, l'assenza di ricompense, lo stato aggiornato della squadra e l'eventuale mostro rimosso definitivamente o messo in knockdown per effetto della penalità di fuga.
>
> **Vincoli tecnici / Regole di dominio:** Modello a due fasi: al termine dello scontro `Encounter` restituisce immediatamente l'esito della battaglia (`VICTORY`, `DEFEAT` o `FLIGHT`), il numero di turni, la soglia di difficoltà, i punti vita residui di fine battaglia e la conferma di accodamento del settlement (`settlementQueued: true`); monete accreditate, esito effettivo sulla collezione (acquisizione, potenziamento o bonus duplicato) e distinzione definitiva tra rimozione permanente e knockdown diventano disponibili al completamento del settlement asincrono tramite `GET /api/v1/economy/settlements/{encounterId}` e la proiezione immutabile in `Encounter History` (`GET /api/v1/history/encounters/{encounterId}`). Esito, ricompense e conseguenze mostrati riflettono esclusivamente i dati autoritativi prodotti dal backend.
>
> **Dipendenze:** US-13, US-24, US-25 *(estensione iterazione 2: US-26)*

> [!danger] US-24 — Gestire le ricompense alla vittoria
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** ricevere monete e beneficiare del potenziamento o del bonus duplicato sul mostro sconfitto dopo una vittoria, **in modo da** progredire costantemente nel gioco.
>
> ### Criteri di accettazione
>
> **Caso 1:** Calcolo della ricompensa base in monete.
>
> **Dato che** il giocatore ha vinto uno scontro, **quando** vengono applicate le ricompense della vittoria, **allora** il giocatore riceve un ammontare di monete proporzionale alla forza e alla fascia di difficoltà dell'avversario sconfitto. Per l'acquisizione di una specie non ancora posseduta si applica `US-13`.
>
> **Caso 2:** Potenziamento automatico di un mostro già posseduto di livello inferiore.
>
> **Dato che** il giocatore ha sconfitto un avversario di una specie già presente nella propria collezione a un livello inferiore, **quando** lo scontro termina con vittoria, **allora** il mostro posseduto sale automaticamente al livello dell'avversario sconfitto, aggiornando le statistiche massime e adattando proporzionalmente la vita attuale (garantendo almeno 1 punto vita se il mostro era attivo; se invece era esausto a 0 punti vita in knockdown, aumenta di livello ma resta esausto a 0 punti vita finché non viene curato tramite `US-14`).
>
> **Caso 3:** Bonus monete per mostro già posseduto di livello uguale o superiore.
>
> **Dato che** il giocatore ha sconfitto un avversario di una specie già presente nella propria collezione a un livello uguale o superiore, **quando** lo scontro termina con vittoria, **allora** il giocatore riceve una ricompensa aggiuntiva in monete al posto di un esemplare duplicato.
>
> **Caso 4:** Nessuna ricompensa in caso di sconfitta o fuga.
>
> **Dato che** uno scontro si è concluso con sconfitta (`US-22`) oppure per fuga del giocatore (`US-26`), **quando** lo scontro viene finalizzato, **allora** il sistema non accredita alcuna moneta e non assegna, potenzia né duplica alcun mostro avversario, lasciando invariato il saldo monete (in coerenza con `US-23` e `US-26`).
>
> **Vincoli tecnici / Regole di dominio:** Regola iniziale configurabile (non costante nel codice): `baseReward = ceil(opponentMaxHp × coinsPerOpponentMaxHp × (100 + thresholdIncrementPercent × threshold) / 100)` con valori iniziali `coinsPerOpponentMaxHp = 1` e `thresholdIncrementPercent = 25`. Quando l'esito effettivo sulla collezione è duplicato idoneo (`DUPLICATE_BONUS_ELIGIBLE`), `duplicateBonus = ceil(baseReward × duplicateBonusPercent / 100)` con default `duplicateBonusPercent = 50`. La regola e la sua versione sono salvate nel settlement così che eventuali ripetizioni non alterino la ricompensa dopo una modifica di configurazione. Sconfitta e fuga non assegnano monete né mostri.
>
> **Dipendenze:** US-06, US-22

> [!danger] US-25 — Gestire la perdita o il knockdown dei mostri sconfitti
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** che i mostri sconfitti in combattimento vengano rimossi o messi in knockdown secondo regole chiare, **in modo da** affrontare conseguenze reali senza rischiare di restare bloccato senza alcun mostro.
>
> ### Criteri di accettazione
>
> **Caso 1:** Rimozione definitiva con più di 3 mostri in collezione.
>
> **Dato che** il giocatore possiede più di 3 mostri nella propria collezione, **quando** un suo mostro raggiunge 0 punti vita durante uno scontro, **allora** il mostro viene rimosso definitivamente dalla collezione.
>
> **Caso 2:** Stato di knockdown per gli ultimi 3 mostri.
>
> **Dato che** il giocatore possiede 3 o meno mostri nella propria collezione, **quando** un suo mostro raggiunge 0 punti vita durante uno scontro, **allora** il mostro non viene eliminato ma entra in stato esausto/knockdown a 0 punti vita, risultando inutilizzabile in squadra e negli incontri.
>
> **Caso 3:** Assenza di recupero automatico a tempo.
>
> **Dato che** un mostro si trova in stato esausto/knockdown a 0 punti vita, **quando** trascorre del tempo senza alcun intervento di cura, **allora** il mostro non recupera automaticamente alcun punto vita e resta inutilizzabile finché il giocatore non lo cura tramite una pozione come definito in `US-14`.
>
> **Caso 4:** Più mostri sconfitti nello stesso incontro attorno alla soglia di protezione.
>
> **Dato che** il giocatore possiede una collezione appena sopra la soglia protettiva di 3 mostri (ad esempio 4 mostri) e più di uno dei suoi mostri raggiunge 0 punti vita nel corso dello stesso scontro (ad esempio 2 mostri), **quando** vengono applicate le conseguenze al termine dell'incontro, **allora** i mostri sconfitti vengono valutati in sequenza: il primo valutato viene rimosso definitivamente portando la collezione a 3 mostri, mentre il secondo entra in stato esausto/knockdown a 0 punti vita, garantendo che la collezione non scenda mai sotto i 3 mostri.
>
> **Vincoli tecnici / Regole di dominio:** Le conseguenze vengono valutate sequenzialmente rispetto al numero residuo di mostri nella collezione (`> 3` rimozione definitiva `PERMANENT_LOSS` con rimozione dalla squadra e compattazione degli slot; `<= 3` transizione allo stato `KNOCKED_DOWN` con `currentHp = 0`, mantenendo il mostro nello slot squadra finché non viene curato o rimosso). In caso di più mostri mandati KO nello stesso incontro, la valutazione segue l'ordine cronologico di KO avvenuto nello scontro; inoltre tutte le perdite e i knockdown dei mostri della squadra (inclusa l'eventuale penalità di fuga di `US-26`) vengono valutati **prima** dell'eventuale acquisizione o potenziamento del mostro avversario in caso di vittoria (`US-13`/`US-24`). Non esiste alcun timeout di recupero automatico né alcun endpoint di guarigione gratuita.
>
> **Dipendenze:** US-22

> [!warning] US-26 — Abbandonare un incontro
> **Fase:** Seconda iterazione / consegna finale *(promossa da facoltativa a obbligatoria per il core game engine scelto)*.
>
> **Come** giocatore, **voglio** poter fuggire da un incontro durante il mio turno, **in modo da** interrompere una sfida sfavorevole accettando il rischio previsto dalle regole.
>
> ### Criteri di accettazione
>
> **Caso 1:** Fuga senza penalità.
>
> **Dato che** è il turno del giocatore in uno scontro attivo, **quando** sceglie di fuggire e l'estrazione casuale non attiva la penalità (42% dei casi), **allora** lo scontro termina immediatamente senza ricompense e nessun mostro viene rimosso o messo in knockdown.
>
> **Caso 2:** Fuga con perdita definitiva di un mostro (oltre 3 mostri in collezione).
>
> **Dato che** il giocatore possiede più di 3 mostri nella collezione ed è il proprio turno, **quando** sceglie di fuggire e si attiva la penalità (58% dei casi), **allora** lo scontro termina senza ricompense, uno dei mostri vivi della squadra viene rimosso definitivamente dalla collezione e il giocatore riceve notifica della perdita.
>
> **Caso 3:** Fuga con knockdown di un mostro (3 o meno mostri in collezione).
>
> **Dato che** il giocatore possiede 3 o meno mostri nella collezione ed è il proprio turno, **quando** sceglie di fuggire e si attiva la penalità (58% dei casi), **allora** lo scontro termina senza ricompense, uno dei mostri vivi della squadra non viene rimosso ma entra in stato esausto/knockdown a 0 punti vita (recuperabile solo tramite `US-14`) e il giocatore riceve notifica.
>
> **Caso 4:** Registrazione della fuga nella cronologia degli incontri *(estensione iterazione 2 di `US-28` e `US-29`)*.
>
> **Dato che** il giocatore ha concluso uno scontro fuggendo, **quando** consulta la cronologia degli incontri e i relativi dettagli, **allora** l'incontro è presente con esito di fuga, nessuna ricompensa, squadra utilizzata e l'eventuale mostro perso o messo in knockdown.
>
> **Caso 5:** Fuga non consentita durante il cambio obbligato al KO.
>
> **Dato che** il mostro attivo del giocatore è a 0 punti vita e occorre scegliere obbligatoriamente un compagno vivo della squadra per proseguire lo scontro (`US-22`), **quando** il giocatore tenta di fuggire invece di scegliere un sostituto, **allora** il sistema rifiuta il tentativo di fuga, mantiene lo scontro in attesa del cambio obbligato e segnala che occorre prima schierare un mostro vivo.
>
> **Vincoli tecnici / Regole di dominio:** L'azione `FLIGHT` è consentita esclusivamente in fase `AWAITING_ACTION` (rifiutata in fase di cambio obbligato post-KO); la penalità ha probabilità del `58%` e seleziona uniformemente un mostro vivo della squadra (`flightPenaltyMonsterId`), applicando rimozione definitiva (`> 3` mostri) o knockdown (`<= 3` mostri) in fase di regolamento.
>
> **Dipendenze:** US-22, US-25, US-28

> [!warning] US-27 — Scegliere le azioni durante un incontro
> **Fase:** Seconda iterazione / consegna finale *(promossa da facoltativa a obbligatoria per il core game engine scelto)*.
>
> **Come** giocatore, **voglio** scegliere quale abilità usare o se cambiare mostro durante il mio turno, **in modo che** le mie scelte tattiche possano influenzare l'esito dello scontro.
>
> ### Criteri di accettazione
>
> **Caso 1:** Selezione di un'abilità di attacco.
>
> **Dato che** è il turno del giocatore in uno scontro attivo, **quando** seleziona una delle abilità disponibili del proprio mostro in campo, **allora** il mostro esegue quell'abilità nel turno secondo l'ordine di velocità e le regole di combattimento (`US-22`).
>
> **Caso 2:** Priorità del cambio mostro volontario.
>
> **Dato che** è il turno del giocatore e c'è almeno un altro mostro vivo in squadra, **quando** sceglie di cambiare mostro e indica un sostituto idoneo, **allora** la sostituzione viene eseguita prima dell'attacco dell'avversario in quel turno e l'attacco avversario colpisce il mostro sostituto appena entrato in campo; se l'attacco porta a 0 i punti vita del sostituto, si applicano le regole di cambio obbligato o sconfitta di `US-22`.
>
> **Caso 3:** Selezione non valida per il cambio.
>
> **Dato che** il giocatore consulta le opzioni di cambio mostro durante lo scontro, **quando** osserva il mostro già attivo in campo o un mostro esausto a 0 punti vita, **allora** questi risultano non selezionabili.
>
> **Vincoli tecnici / Regole di dominio:** In fase `AWAITING_ACTION`, `SWITCH` volontario ha priorità assoluta rispetto alla velocità ma consuma il turno del giocatore; in fase `AWAITING_FORCED_SWITCH` (dopo il KO del mostro attivo) è accettato esclusivamente `SWITCH` verso un compagno vivo, che entra in campo gratuitamente aprendo il turno successivo.
>
> **Dipendenze:** US-22

## Cronologia e integrità dei dati

> [!danger] US-28 — Visualizzare la cronologia degli incontri
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare l'elenco dei miei incontri precedenti, **in modo da** poter rivedere i miei progressi e i risultati ottenuti.
>
> ### Criteri di accettazione
>
> **Caso 1:** Visualizzazione degli incontri conclusi.
>
> **Dato che** il giocatore ha concluso uno o più incontri, **quando** apre la cronologia, **allora** ogni incontro concluso compare una sola volta con data e ora, avversario, squadra utilizzata, esito, monete ottenute e mostri acquisiti, potenziati, persi o in knockdown.
>
> **Caso 2:** Ordinamento cronologico inverso.
>
> **Dato che** la cronologia contiene più incontri conclusi in momenti diversi, **quando** il giocatore la consulta, **allora** gli incontri sono ordinati dal più recente al meno recente.
>
> **Caso 3:** Cronologia vuota.
>
> **Dato che** il giocatore non ha ancora concluso alcun incontro, **quando** apre la cronologia, **allora** il sistema mostra una chiara indicazione che non ci sono incontri precedenti.
>
> **Vincoli tecnici / Regole di dominio:** Proiezione di sola lettura e immutabile popolata asincronamente al completamento del settlement (`encounter.settlement.completed.v1` su RabbitMQ AMQPS/TLS), con deduplicazione atomica su `eventId` e chiave naturale univoca `encounterId`. *Estensione iterazione 2:* con l'introduzione dell'abbandono incontro (`US-26`), la cronologia registra anche gli incontri conclusi per fuga come specificato in `US-26`.
>
> **Dipendenze:** US-03, US-23

> [!danger] US-29 — Visualizzare i dettagli di un incontro passato
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare i dettagli completi di un incontro precedente, **in modo da** poter analizzare la scelta della squadra e le conseguenze ottenute.
>
> ### Criteri di accettazione
>
> **Caso 1:** Visualizzazione dei dettagli registrati.
>
> **Dato che** il giocatore seleziona un incontro nella propria cronologia, **quando** ne apre la vista dettagliata, **allora** il sistema mostra data e ora, avversario e sue caratteristiche, squadra utilizzata, esito, monete ottenute e mostri acquisiti, potenziati, persi o in knockdown, se presenti.
>
> **Caso 2:** Coerenza dei dettagli con l'esito.
>
> **Dato che** il giocatore apre i dettagli di un incontro passato, **quando** consulta il riepilogo, **allora** per una vittoria visualizza le ricompense e le conseguenze applicate mentre per una sconfitta visualizza l'assenza di ricompense e le eventuali perdite o knockdown subiti.
>
> **Caso 3:** Accesso limitato ai soli incontri del giocatore.
>
> **Dato che** un giocatore richiede i dettagli di un incontro che non appartiene alla propria cronologia, **quando** la richiesta viene verificata, **allora** l'accesso viene negato e i dettagli dell'incontro non vengono mostrati.
>
> **Vincoli tecnici / Regole di dominio:** Snapshot immutabili di avversario, squadra, ricompense e conseguenze preservati anche se catalogo o collezione cambiano successivamente; controllo di ownership sul claim `sub` con `403 Forbidden` per incontri altrui e `404 Not Found` per identificativi inesistenti (in coerenza con `US-05`). *Estensione iterazione 2:* per gli incontri conclusi per fuga si applica la visualizzazione definita in `US-26`.
>
> **Dipendenze:** US-28

> [!success] US-30 — Filtrare e paginare la cronologia degli incontri
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** filtrare la mia cronologia per esito e navigarla per pagine, **in modo da** trovare più facilmente gli incontri passati anche quando sono numerosi.
>
> ### Criteri di accettazione
>
> **Caso 1:** Filtro per esito e navigazione paginata.
>
> **Dato che** il giocatore ha concluso più incontri con esiti diversi, **quando** applica un filtro per esito (vittoria, sconfitta o fuga) e/o seleziona una specifica pagina di risultati, **allora** il sistema mostra soltanto gli incontri corrispondenti al filtro nella porzione richiesta, mantenendo l'ordine dal più recente al meno recente.
>
> **Caso 2:** Parametri di filtro o paginazione non validi.
>
> **Dato che** il giocatore invia un esito non riconosciuto oppure limiti di paginazione fuori intervallo, **quando** il sistema verifica la richiesta, **allora** rifiuta l'operazione e mostra un errore chiaro.
>
> **Vincoli tecnici / Regole di dominio:** Endpoint `GET /api/v1/history/encounters` con parametri opzionali `outcome` (`VICTORY`, `DEFEAT`, `FLIGHT`), `limit` (`1..100`, default `20`) e `offset >= 0` (default `0`); risposta `400` su parametri non validi.
>
> **Dipendenze:** US-28

> [!warning] US-31 — Riprendere un incontro interrotto
> **Fase:** Seconda iterazione / consegna finale.
>
> **Come** giocatore, **voglio** poter riprendere uno scontro interrotto da una disconnessione o chiusura improvvisa, **in modo da** completarlo dallo stato reale senza perdere il turno né applicare azioni o ricompense più di una volta.
>
> ### Criteri di accettazione
>
> **Caso 1:** Ripresa di un incontro attivo dopo disconnessione.
>
> **Dato che** il giocatore perde la connessione o chiude il gioco durante uno scontro in corso, **quando** ritorna al gioco, **allora** riprende lo stesso incontro esattamente dallo stato salvato, con squadra, mostri attivi, punti vita residui e turno aggiornati.
>
> **Caso 2:** Sicurezza sulle azioni ripetute dopo perdita di risposta.
>
> **Dato che** un'azione di combattimento inviata dal giocatore è già stata registrata prima di un'interruzione di rete, **quando** la stessa azione viene ritrasmessa al ripristino della connessione, **allora** il sistema restituisce l'esito già calcolato senza rieseguire il turno né applicare danni o conseguenze due volte.
>
> **Caso 3:** Riconnessione su un incontro già concluso.
>
> **Dato che** lo scontro si era già concluso con vittoria, sconfitta o fuga prima dell'interruzione della sessione, **quando** il giocatore rientra nel gioco, **allora** visualizza l'esito definitivo senza poter inviare ulteriori azioni né ricevere ricompense duplicate.
>
> **Vincoli tecnici / Regole di dominio:** Ogni azione accettata è persistita atomicamente con `commandId` univoco per incontro e controllo ottimistico `expectedVersion`; il recupero dell'incontro in corso avviene tramite `GET /api/v1/encounters/active`; l'applicazione di conseguenze, ricompense e cronologia usa `encounterId` come chiave naturale idempotente e transactional outbox. La persistenza ordinaria tra sessioni è coperta da `US-03`.
>
> **Dipendenze:** US-03, US-22, US-24, US-26, US-27

> [!warning] US-32 — Proteggere l'integrità dei progressi
> **Fase:** Seconda iterazione / consegna finale.
>
> **Come** giocatore, **voglio** che collezione, squadra, monete, scontri e cronologia non possano essere alterati in modo arbitrario o contrario alle regole, **in modo da** potermi fidare della correttezza dei miei progressi.
>
> ### Criteri di accettazione
>
> **Caso 1:** Rifiuto di modifiche arbitrarie a collezione, squadra, livelli, punti vita o monete.
>
> **Dato che** viene inviata una richiesta che tenta di modificare direttamente saldo monete, punti vita, livello, composizione squadra o possesso di un mostro al di fuori dei flussi e delle regole di gioco, **quando** il sistema valida la richiesta, **allora** la modifica viene rifiutata e i progressi salvati restano invariati.
>
> **Caso 2:** Rifiuto di manipolazione di esiti, danni o ricompense di un incontro.
>
> **Dato che** viene inviata una richiesta che tenta di imporre arbitrariamente l'esito di uno scontro, il danno inflitto, la difficoltà dell'avversario o le ricompense ottenute, **quando** il sistema valida la richiesta, **allora** il tentativo viene respinto e vengono salvati esclusivamente gli esiti e le ricompense calcolati secondo le regole del gioco.
>
> **Caso 3:** Immutabilità della cronologia degli incontri.
>
> **Dato che** un incontro concluso è stato registrato nella cronologia, **quando** viene inviata una richiesta per creare manualmente, modificare o cancellare una voce della cronologia, **allora** l'operazione viene respinta e la cronologia resta inalterata.
>
> **Vincoli tecnici / Regole di dominio:** Conformità a `docs/artifacts/Requirements.pdf` (Sez. 4 e 6): tutta la logica di gioco e il calcolo di esiti, ricompense e conseguenze risiedono nei servizi backend; nessuna comunicazione tra microservizi dipende dal client; rigetto di proprietà sconosciute o campi manipolati (es. `outcome`, `damage`, `remainingHp`, `playerId`, `threshold`) con `400`/`422`; cronologia esposta in sola lettura (`405 Method Not Allowed` su mutazioni REST). La persistenza ordinaria tra sessioni è coperta da `US-03`; l'autenticazione e l'isolamento tra giocatori diversi sono coperti da `US-05`.
>
> **Dipendenze:** US-05, US-06, US-14, US-15, US-19, US-24, US-25, US-28

## Funzionalità sociali e coinvolgimento

> [!success] US-33 — Cercare giocatori e gestire le richieste di amicizia
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** cercare altri giocatori tramite il loro username e inviare o gestire richieste di amicizia, **in modo da** poter creare collegamenti con le persone che conosco nel gioco.
>
> ### Criteri di accettazione
>
> **Caso 1:** Ricerca di giocatori inizializzati e validazione della query.
>
> **Dato che** il giocatore è autenticato, **quando** cerca altri giocatori inserendo una porzione dello username (ricerca parziale su sottostringa e insensibile a maiuscole/minuscole), **allora** il sistema mostra i giocatori corrispondenti che hanno completato l'inizializzazione del gioco (escludendo sé stesso) con le informazioni pubbliche del profilo e lo stato della relazione, consentendo di inviare una richiesta di amicizia, mentre gli account non ancora inizializzati non compaiono intenzionalmente nei risultati; se invece la query o i parametri di ricerca non sono validi (ad esempio testo troppo corto, troppo lungo oppure limite massimo di risultati fuori intervallo), il sistema rifiuta la richiesta e mostra un avviso di errore.
>
> **Caso 2:** Invio di una richiesta di amicizia valida.
>
> **Dato che** il giocatore autenticato ha completato l'inizializzazione del profilo di gioco (`US-08`) e ha individuato un altro giocatore inizializzato che non è già suo amico e con cui non esiste alcuna richiesta in attesa, **quando** invia una richiesta di amicizia, **allora** il sistema registra la richiesta come in attesa e la rende visibile tra le richieste inviate dal mittente e tra quelle ricevute dal destinatario, senza attivare ancora l'amicizia.
>
> **Caso 3:** Rifiuto di richieste di amicizia non valide.
>
> **Dato che** il giocatore autenticato sta inviando una richiesta di amicizia, **quando** il mittente stesso non ha ancora completato l'inizializzazione del profilo di gioco (`US-08`) oppure indica sé stesso, un giocatore inesistente o non ancora inizializzato, un giocatore già amico o un giocatore con cui esiste già una richiesta in attesa in qualsiasi direzione, **allora** il sistema rifiuta l'operazione, non crea nuove richieste e mostra un avviso di errore.
>
> **Caso 4:** Accettazione di una richiesta di amicizia in attesa.
>
> **Dato che** il giocatore autenticato ha ricevuto una richiesta di amicizia ancora in attesa, **quando** la accetta (anche in caso di ripetizione della conferma dopo un errore di rete), **allora** il sistema attiva l'amicizia una sola volta e ciascuno dei due giocatori visualizza l'altro nella propria lista amici.
>
> **Caso 5:** Rifiuto o annullamento di una richiesta di amicizia in attesa.
>
> **Dato che** esiste una richiesta di amicizia ancora in attesa tra due giocatori, **quando** il destinatario la rifiuta oppure il mittente la annulla, **allora** il sistema elimina la richiesta dalle richieste in attesa di entrambi senza creare l'amicizia e consente l'invio di una nuova richiesta in futuro.
>
> **Caso 6:** Autorizzazioni di ruolo sulle richieste di amicizia.
>
> **Dato che** esiste una richiesta di amicizia tra due giocatori, **quando** un giocatore diverso dal destinatario tenta di accettarla o rifiutarla, un giocatore diverso dal mittente tenta di annullarla oppure un giocatore estraneo tenta di visualizzarla, **allora** il sistema nega l'operazione e lascia invariata la richiesta.
>
> **Vincoli tecnici / Regole di dominio:** Ricerca locale sul proprio schema (`player_profile`) sullo username proiettato dei soli profili inizializzati (`initialized = true`) tramite corrispondenza parziale case-insensitive (sottostringa con escape dei caratteri wildcard `LIKE`) e `totalCount` esatto, senza interrogare la Admin API del provider di identità; validazione della query (`2..32` caratteri dopo trim) e del parametro `limit` (`1..50`, default `20`, configurabili) con rifiuto `400` su parametri non validi. Policy *initialized-only* sia per il destinatario sia per il mittente della richiesta di amicizia; coppia canonica ordinata `(player_low_id < player_high_id)` con vincolo di unicità e lock di coppia contro richieste opposte concorrenti; accettazione idempotente su `friendshipId`; risposte `403 Forbidden` (`OWNERSHIP_VIOLATION`) per violazioni di ruolo/partecipazione e `404` per target inesistenti o non inizializzati.
>
> **Dipendenze:** US-05, US-08

> [!success] US-34 — Gestire la lista amici
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** visualizzare separatamente i miei amici e le richieste in attesa e rimuovere un amico quando lo desidero, **in modo da** mantenere ordinata la mia rete di conoscenze nel gioco.
>
> ### Criteri di accettazione
>
> **Caso 1:** Visualizzazione separata di amici e richieste.
>
> **Dato che** il giocatore autenticato possiede amicizie attive o richieste di amicizia in attesa, **quando** accede alla propria gestione amici, **allora** il sistema mostra in sezioni distinte gli amici attivi, le richieste ricevute e le richieste inviate, escludendo qualsiasi relazione che non coinvolga il giocatore.
>
> **Caso 2:** Rimozione di un amico.
>
> **Dato che** il giocatore autenticato ha un altro giocatore nella propria lista amici attiva, **quando** decide di rimuoverlo, **allora** il sistema elimina l'amicizia in modo reciproco ed entrambi i giocatori non visualizzano più l'altro nella propria lista amici.
>
> **Caso 3:** Isolamento delle relazioni altrui.
>
> **Dato che** esiste un'amicizia tra due altri giocatori, **quando** un giocatore estraneo tenta di consultarla o rimuoverla, **allora** il sistema blocca l'operazione e mantiene intatta la relazione altrui.
>
> **Vincoli tecnici / Regole di dominio:** Identità derivata dal claim verificato `sub`; rimozione atomica della relazione `ACCEPTED` per entrambi i partecipanti; `403 Forbidden` su tentativi di accesso o modifica a relazioni altrui.
>
> **Dipendenze:** US-33

## Interfaccia del giocatore

> [!danger] US-35 — Utilizzare un'interfaccia semplice
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** eseguire le principali azioni di gioco attraverso un'interfaccia semplice nel browser, **in modo da** poter giocare senza usare strumenti tecnici.
>
> ### Criteri di accettazione
>
> **Caso 1:** Svolgimento del ciclo di gioco da browser senza strumenti tecnici.
>
> **Dato che** il giocatore accede al gioco tramite un browser web, **quando** esegue le principali azioni di gioco (accesso, gestione collezione e squadra, riscatto bonus, cura con pozioni, svolgimento di incontri e consultazione della cronologia), **allora** può completarle interamente tramite controlli grafici dell'interfaccia senza ricorrere a terminale, chiamate manuali o strumenti tecnici.
>
> **Caso 2:** Navigazione completa del ciclo `prepare -> encounter -> result -> progress`.
>
> **Dato che** il giocatore ha effettuato l'accesso al gioco, **quando** naviga tra le sezioni principali, **allora** può percorrere in modo continuo le fasi di preparazione (collezione, catalogo, bonus giornaliero, cure con pozioni, squadra e anteprima avversario), combattimento, riepilogo dell'esito e consultazione di progressi e cronologia.
>
> **Caso 3:** Feedback chiaro di stato ed errori durante preparazione, combattimento ed esito.
>
> **Dato che** il giocatore sta operando nelle fasi di preparazione, combattimento o esito, **quando** consulta la propria situazione di gioco o compie un'azione valida o non consentita, **allora** l'interfaccia mostra in modo chiaro lo stato aggiornato di mostri, punti vita, squadra e monete e fornisce un riscontro comprensibile per gli esiti e per eventuali errori o regole non soddisfatte.
>
> **Vincoli tecnici / Regole di dominio:** Conformità a `docs/artifacts/Requirements.pdf` (Sez. 2): frontend minimale containerizzato ed eseguibile in modo indipendente dallo stack backend, privo di logica di business rilevante e comunicante esclusivamente via HTTPS REST verso l'API Gateway. *Estensione iterazione 2:* l'interfaccia integra progressivamente anche le funzionalità obbligatorie della seconda iterazione (`US-09`, `US-15`, `US-26`, `US-27`, `US-31`).
>
> **Dipendenze:** US-03, US-06, US-12, US-14, US-19, US-23, US-29
