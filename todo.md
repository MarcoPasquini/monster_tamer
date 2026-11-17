core loop: prepare -> encounter -> result -> progress

- [ ] Scegliere collezione di mostri
- [ ] Scegliere regole di uno scontro
- [ ] Completare le user stories
  - [ ] aggiungere evoluzione dei mostri
  - [ ] Definire criteria di accettazione verificabili
  - [ ] Identificare le dipendenze tra tutte le user stories (che si vogliono implementare), per esempio tramite ID, o specificare "Nessuna". Dipendenze espresse nel formato `Given / When / Then`.
  - [ ] Metterlo nella documentazione.
red and yellow user stories 
- [ ] Creare l'architettura
  - [ ] Architettura back-end a microservizi
  - [ ] Tutta l'architettura back-end deve buildare e runnare con docker compose up
- [ ] Scrivere il README.md con una sezione "Get Started" con comandi per installare, buildare, eseguire il backend ed eseguire i test
- [ ] requirements.txt con versioni pinnate
- [ ] Frontend deve essere minimale, esterno dal docker compose del back-end, in una rete differente e interagire col backend solo tramite HTTPS (chiamate API) verso il gateway, quindi docker separato.
  - [ ] No business logic significativa
  - [ ] Backend non deve dipendere per essere up da front end
  - [ ] README.md fatto bene in cui spieghi come usare front-end (stessa roba di backend)
  - [ ] Se usi della logica nel frontend mettilo nel report giustificato
- [ ] Documentazione
  - [ ] Report finale in PDF (seguendo suo formato)
  - [ ] OpenAPI specification files (REST API) per ogni microservizio e gateway... (tutto backend)
  - [ ] Collezione di test in JSON (compatibili con Bruno/Postman) per almeno tre microservizi interni (escluso API gateway o DB manager). (Sottocartella)
  - [ ] Test di performance con file Locust
  - [ ] Copia dei file YAML con le GitHub Actions (workflow).
  - [ ] Backlog delle user stories completato da noi (che include solo le user stories che facciamo).
  - [ ] No architectural smells, a meno di "Endpoint-based Interaction".
- [ ] Funzionalità
  - [ ] Registration, login and saved progress, per ogni giocatore.
  - [ ] Monster catalogue and personal collection, visibile a ogni giocatore.
  - [ ] Ogni mostro deve avere un immagine e almeno due caratteristiche che influenzano gli scontri.
  - [ ] Un nuovo giocatore riceve una collezione iniziale, mostri aggiuntivi sono ottenuti durante il gioco.
  - [ ] Team preparation: un giocatore può organizzare un team usando mostri dalla sua collezione.
  - [ ] Un team ha una dimensione limitata e deve soddisfare le regole del gioco definite (e documentate) da noi.
  - [ ] Un giocatore può selezionare un team per uno scontro con un mostro selvaggio.
  - [ ] Scontri diversi possono avere caratteristiche diverse, il risultato dipende dal team scelto, le caratteristiche del mostro, può essere sia successo che fallimento.
  - [ ] Non necessariamente una battaglia a turni, ma regole da definire e documentare (lifecycle, outcomes, termination conditions and handling of
contingencies (collisioni se non a turni?, casi limite, cose simultanee, crash, disconnessioni, lag...)).
  - [ ] Uno scontro produce un risultato, un nuovo mostro sbloccato o progressi in generale che il backend deve salvare permanentemente.
  - [ ] Ogni giocatore deve poter vedere la cronologia degli scontri e guardarne i dettagli.
- [ ] no fiducia nel client che può manipolare i risultati (tipo esito scontri)
- [ ] Cercare di mitigare azioni illegali che portano vantaggi a un player
- [ ] Logs sono opzionali
- [ ] Testing (per almeno tre microservizi)
  - [ ] Per ogni endpoint almeno un input valido (codice 200 atteso) e un input invalido (errore atteso).
  - [ ] Sia unit test che integration tests
  - [ ] Test scritti in un file JSON compatibile con Bruno/Postman
  - [ ] Test riusabili contro gateway come integration test
  - [ ] Performance testing con Locust (solo) sul gateway che copra le funzionalità core.
  - [ ] Test deevono verificare anche acceptance criteria dei backlog (including game-rule validation, ownership checks, encounter outcomes and persistence of progress).
- [ ] Security
  - [ ] Container in user mode
  - [ ] Comunicazioni in HTTPS (or TLS), ogni microservizio ha il proprio certificato self-signed.
  - [ ] Input ricevuto da ogni microservizio sanitizzato e dati sensibili cifrati nel database.
  - [ ] Autenticazione e autorizzazione comply a OAuth2, con token JWT.
  - [ ] Credenziali sono username e password, trasmessii, memorizzati e validati in modo sicuro.
  - [ ] Test di sicurezza statici e analisi delle dipendenze automatiche nella codebase con tool gratis disponibile nel linguaggio scelto.
  - [ ] Immagini docker senza bulnerabilità con severity high
Criteri di valutazione:
- Correctness & operability: we must be able to install and execute the architecture and perform the core functionalities by following the documentation.
- Documentation quality: compliance with specifications, clarity, usefulness, and appropriate length (not too much, not too little), including the completed backlog.
- Design choices: there is a high degree of freedom; explain your decisions to show they are reasonable and welljustified.
- Testing: tests should sufficiently cover the main expected behaviours of the backend.
- Security: all specified security requirements must be implemented. We will attempt attacks to verify the
implementation.
- Additional features (optional): reasonable, well-implemented, and well-documented features can earn up to 3
extra points