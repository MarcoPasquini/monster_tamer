# Monster Tamers — Backlog

## Backlog di progetto

> [!danger] Rosso — Funzionalità essenziali / prima consegna

> [!warning] Giallo — Seconda iterazione / consegna finale

> [!success] Verde — Funzionalità facoltative

## Account e progressi

> [!danger] US-01 — Creare un account
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** creare un account, **in modo che** i miei progressi di gioco possano essere associati a me.
>
> ### Criteri di accettazione:
> **Caso 1**: Registrazione con successo.
>
> **Dato che** un utente non autenticato si trova nella schermata di registrazione Keycloak, **quando** inserisce uno username e una email non ancora utilizzati, una password valida e conferma, **allora** il sistema crea il nuovo account, memorizza le credenziali in modo sicuro, avvia verifica email e configurazione TOTP e conferma l'avvenuta registrazione.
>
> **Caso 2**: Tentativo di registrazione con username già esistente.
>
> **Dato che** un utente si trova nella schermata di registrazione, **quando** tenta di registrarsi con uno username già associato a un altro account, **allora** il sistema rifiuta la registrazione e mostra un messaggio di errore indicando che lo username non è disponibile.
>
> **Caso 3**: Credenziali mancanti o formato non valido.
>
> **Dato che** un utente si trova nella schermata di registrazione, **quando** invia username, email o password vuoti o che non rispettano i requisiti di validità richiesti, **allora** il sistema rifiuta la richiesta e segnala che i dati inseriti non sono validi.
>
> **Dipendenze**: Nessuna

> [!danger] US-02 — Accedere al gioco
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** effettuare l'accesso, **in modo da** poter accedere alla mia partita e continuare a giocare.
>
> ### Criteri di accettazione:
> **Caso 1**: Accesso con credenziali valide.
>
> **Dato che** il giocatore possiede un account registrato e verificato, **quando** inserisce il proprio username o email, la password corretta e il secondo fattore nella schermata di login Keycloak, **allora** il sistema autentica il giocatore e completa il flusso OAuth2/OIDC con PKCE che rilascia un token JWT valido e consente l'accesso alle funzionalità di gioco.
>
> **Caso 2**: Accesso fallito per credenziali errate.
>
> **Dato che** un utente si trova nella schermata di login, **quando** inserisce uno username o una email inesistente, una password errata o un secondo fattore non valido, **allora** il sistema nega l'accesso e mostra un messaggio di errore di autenticazione.
>
> **Dipendenze**: US-01

> [!danger] US-03 — Riprendere i progressi salvati
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** ritrovare i miei progressi quando torno a giocare, **in modo da** poter riprendere da dove avevo interrotto.
>
> ### Criteri di accettazione:
> **Caso 1**: Caricamento dello stato di gioco al login.
>
> **Dato che** il giocatore ha accumulato progressi in sessioni precedenti (collezione di mostri con livelli e punti vita residui, squadra salvata, saldo monete e cronologia incontri), **quando** effettua l'accesso al proprio account, **allora** il backend recupera e mostra esattamente tutti i progressi salvati.
>
> **Caso 2**: Persistenza dei progressi tra sessioni.
>
> **Dato che** il giocatore ha modificato il proprio stato di gioco (es. squadra, collezione o saldo monete) e ha terminato la sessione, **quando** effettua un nuovo accesso in seguito, **allora** ritrova tutte le modifiche salvate prima dell'uscita.
>
> **Dipendenze**: US-01, US-02

> [!success] US-04 — Personalizzare il profilo del giocatore
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere o aggiornare il mio nome giocatore e il mio avatar, **in modo da** poter personalizzare la mia identità.
>
> ### Criteri di accettazione:
> **Caso 1**: Scelta o aggiornamento di nome giocatore e avatar.
>
> **Dato che** il giocatore è autenticato, **quando** inserisce un nome giocatore valido e/o seleziona un avatar disponibile e conferma il salvataggio, **allora** il sistema aggiorna il profilo del giocatore e mostra le nuove informazioni nell'interfaccia.
>
> **Caso 2**: Nome giocatore non valido.
>
> **Dato che** il giocatore sta modificando il proprio profilo, **quando** tenta di salvare un nome vuoto o contenente caratteri non ammessi, **allora** il sistema rifiuta la modifica, mantiene i dati precedenti e mostra un messaggio di errore.
>
> **Dipendenze**: US-02

> [!warning] US-05 — Proteggere i dati dell'account
> **Fase:** Seconda iterazione / consegna finale.
>
> **Come** giocatore, **voglio** che i dati del mio account siano protetti, **in modo che** nessun altro possa accedervi o modificarli senza autorizzazione.
>
> ### Criteri di accettazione:
> **Caso 1**: Blocco di richieste non autenticate o con token non valido.
>
> **Dato che** una richiesta verso gli endpoint protetti non include un token JWT oppure include un token scaduto o manomesso, **quando** il backend riceve la richiesta, **allora** rifiuta l'operazione restituendo un errore di mancata autenticazione (`401 Unauthorized`).
>
> **Caso 2**: Isolamento dei dati tra giocatori diversi (controllo ownership).
>
> **Dato che** un giocatore è autenticato con il proprio account, **quando** tenta di visualizzare o modificare i dati dell'account o di gioco appartenenti a un altro giocatore, **allora** il sistema blocca l'operazione restituendo un errore di accesso negato (`403 Forbidden`).
>
> **Caso 3**: Protezione delle credenziali e sanitizzazione degli input.
>
> **Dato che** il giocatore invia credenziali o dati dell'account ai microservizi, **quando** il sistema li elabora e li memorizza, **allora** gli input vengono sanitizzati, la trasmissione avviene su canale cifrato (HTTPS) e le password e i dati sensibili vengono salvati in modo cifrato o tramite hashing sicuro nel database.
>
> **Dipendenze**: US-01, US-02

> [!danger] US-05b — Ricevere il bonus giornaliero di monete
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** richiedere il bonus giornaliero dal calendario di gioco, **in modo da** avere risorse per curare o potenziare i miei mostri e un incentivo a mantenere la serie di accessi.
>
> ### Criteri di accettazione:
> **Caso 1**: Accredito del bonus giornaliero richiesto dal giocatore.
>
> **Dato che** il giocatore non ha ancora ricevuto il bonus nella giornata corrente, **quando** richiede il bonus tramite il calendario, **allora** il sistema accredita la quantità prevista di monete sul suo saldo e registra la data di riscatto.
>
> **Caso 2**: Prevenzione del doppio riscatto nella stessa giornata.
>
> **Dato che** il giocatore ha già ricevuto il bonus giornaliero nella data odierna, **quando** tenta di riscattarlo nuovamente nello stesso giorno, **allora** il sistema non accredita ulteriori monete e mantiene il saldo invariato.
>
> **Regola economica concordata:** il portafoglio iniziale ha saldo di 0 monete. Il primo giorno di una serie consecutiva accredita 100 monete; ogni giorno consecutivo successivo aumenta il premio di 25 monete. Un giorno senza riscatto azzera la serie. La data di gioco usa temporaneamente UTC; in futuro sarà ricavata dalla preferenza timezone autorevole del profilo.
>
> **Dipendenze**: US-02, US-03

## Collezione di mostri

> [!danger] US-06 — Ricevere una collezione iniziale
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** ricevere un insieme iniziale di mostri quando comincio a giocare, **in modo da** poter formare la mia prima squadra.
>
> ### Criteri di accettazione:
> **Caso 1**: Assegnazione dei mostri iniziali al primo avvio.
>
> **Dato che** un nuovo giocatore ha creato un account e accede per la prima volta al gioco (avendo la collezione vuota), **quando** completa l'inizializzazione della partita, **allora** il sistema assegna alla sua collezione personale la dotazione iniziale di mostri a livello 1 e con punti vita al massimo (100%).
>
> **Caso 2**: Prevenzione di una doppia assegnazione iniziale.
>
> **Dato che** il giocatore ha già ricevuto la propria collezione iniziale in precedenza, **quando** effettua successivi accessi al gioco, **allora** il sistema non assegna nuovamente mostri iniziali.
>
> **Dipendenze**: US-01, US-02

> [!success] US-07 — Scegliere il primo mostro
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere il mio primo mostro, **in modo da** poter personalizzare la mia strategia iniziale.
>
> ### Criteri di accettazione:
> **Caso 1**: Selezione del mostro iniziale dal catalogo.
>
> **Dato che** il giocatore effettua il primo avvio e non possiede ancora alcun mostro nella collezione, **quando** seleziona un mostro tra quelli disponibili nel catalogo e conferma la scelta, **allora** il mostro scelto viene aggiunto alla sua collezione a livello 1 con punti vita al massimo.
>
> **Caso 2**: Impossibilità di ripetere la scelta iniziale.
>
> **Dato che** il giocatore ha già scelto e ricevuto il proprio primo mostro, **quando** tenta di eseguire nuovamente la selezione iniziale, **allora** il sistema blocca l'operazione e restituisce un errore.
>
> **Dipendenze**: US-06, US-10

> [!success] US-08 — Scegliere una fazione
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere una fazione o un'appartenenza iniziale equivalente, **in modo che** la mia scelta iniziale possa influenzare la mia esperienza di gioco.
>
> ### Criteri di accettazione:
> **Caso 1**: Adesione a una fazione o clan.
>
> **Dato che** il giocatore è autenticato e non appartiene ancora a nessuna fazione/clan, **quando** seleziona una delle fazioni disponibili e conferma la scelta, **allora** il sistema associa il giocatore al gruppo Keycloak del clan scelto, include appartenenza e ruolo nei token e applica gli eventuali effetti o affinità previsti.
>
> **Caso 2**: Selezione di una fazione non valida.
>
> **Dato che** il giocatore si trova nella schermata di scelta fazione/clan, **quando** invia una richiesta con una fazione inesistente o non selezionabile, **allora** il sistema rifiuta l'operazione e segnala l'errore.
>
> **Dipendenze**: US-01, US-02

> [!danger] US-09 — Visualizzare la propria collezione
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare i mostri che possiedo, **in modo da** sapere quali mostri posso utilizzare.
>
> ### Criteri di accettazione:
> **Caso 1**: Visualizzazione dell'elenco dei mostri posseduti.
>
> **Dato che** il giocatore è autenticato e possiede almeno un mostro, **quando** accede alla schermata della propria collezione, **allora** il sistema mostra esclusivamente i mostri appartenenti al giocatore, indicando per ciascuno immagine, nome, tipo, livello, punti vita attuali/massimi e stato (disponibile, già in squadra o esausto/in knockdown).
>
> **Dipendenze**: US-02, US-06

> [!danger] US-10 — Consultare il catalogo completo dei mostri
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** consultare tutti i mostri disponibili nel gioco, **in modo da** capire quali potrei incontrare o ottenere.
>
> ### Criteri di accettazione:
> **Caso 1**: Consultazione di tutte le specie di mostri del gioco.
>
> **Dato che** il giocatore è autenticato, **quando** accede alla sezione del catalogo completo, **allora** il sistema mostra l'elenco di tutti i mostri esistenti nel gioco (sia quelli già posseduti sia quelli non ancora ottenuti) con relativa immagine, nome e tipo.
>
> **Dipendenze**: US-02

> [!danger] US-11 — Visualizzare i dettagli di un mostro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare l'immagine e le caratteristiche di un mostro, **in modo da** poter valutare quanto possa essere utile negli incontri.
>
> ### Criteri di accettazione:
> **Caso 1**: Visualizzazione dettagli di un mostro dal catalogo.
>
> **Dato che** il giocatore sta consultando il catalogo completo dei mostri, **quando** seleziona un mostro specifico, **allora** il sistema mostra la sua scheda dettagliata contenente immagine, tipo, statistiche base (vita, attacco, velocità) e abilità disponibili.
>
> **Caso 2**: Visualizzazione dettagli di un mostro posseduto nella collezione.
>
> **Dato che** il giocatore sta consultando la propria collezione personale, **quando** seleziona uno dei mostri che possiede, **allora** il sistema mostra immagine, tipo, livello attuale, punti vita residui rispetto ai massimi, valori di attacco e velocità al livello attuale, abilità ed eventuale stato di knockdown (`0 HP`).
>
> **Dipendenze**: US-09, US-10

> [!danger] US-12 — Ricevere un mostro ottenuto durante un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** che un mostro ottenuto o catturato durante un incontro venga aggiunto alla mia collezione, **in modo da** ampliare le mie possibilità di scelta future.
>
> ### Criteri di accettazione:
> **Caso 1**: Aggiunta persistente del nuovo mostro sconfitto alla collezione.
>
> **Dato che** il giocatore ha vinto un incontro contro un mostro non ancora presente nella propria collezione, **quando** lo scontro termina con esito di vittoria, **allora** il backend aggiunge in modo permanente il mostro alla collezione del giocatore al livello dell'avversario sconfitto e con il 25% della sua vita massima.
>
> **Caso 2**: Visibilità del nuovo mostro nella collezione.
>
> **Dato che** un nuovo mostro è stato ottenuto al termine di un incontro vinto, **quando** il giocatore accede alla schermata della propria collezione, **allora** il nuovo mostro compare nell'elenco dei mostri posseduti ed è disponibile per essere curato, potenziato o inserito in squadra.
>
> **Dipendenze**: US-09, US-19

> [!success] US-13 — Sviluppare i mostri
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** migliorare o personalizzare i miei mostri, **in modo da** poter sviluppare strategie diverse nel tempo.
>
> ### Criteri di accettazione:
> **Caso 1**: Acquisto di un potenziamento di livello con successo.
>
> **Dato che** il giocatore visualizza un mostro non esausto (`HP > 0`) nella propria collezione e possiede un saldo monete pari o superiore al costo di potenziamento previsto per il livello attuale del mostro, **quando** acquista il potenziamento, **allora** il sistema scala le monete dal saldo, aumenta di 1 il livello del mostro, incrementa le sue statistiche (vita massima, attacco, velocità), scala proporzionalmente la salute attuale mantenendo la percentuale di vita precedente rispetto alla nuova vita massima (garantendo sempre almeno `1 HP`, mai `0 HP`) e aggiorna il prezzo incrementale per il livello successivo.
>
> **Caso 2**: Monete insufficienti per il potenziamento.
>
> **Dato che** il giocatore ha un saldo monete inferiore al costo richiesto per potenziare il mostro selezionato, **quando** tenta di acquistare il potenziamento, **allora** il sistema rifiuta l'operazione, mantiene invariati livello e saldo monete e mostra un messaggio di errore.
>
> **Caso 3**: Potenziamento non consentito su mostro esausto (`0 HP`).
>
> **Dato che** il mostro selezionato è in stato esausto (`KNOCKED_DOWN`, `0 HP`), **quando** il giocatore tenta di acquistarne il potenziamento di livello, **allora** il sistema rifiuta l'operazione, mantiene invariati saldo monete, livello e stato di knockdown del mostro (che deve prima essere curato con una pozione) e mostra un messaggio di errore.
>
> **Regola iniziale configurabile**: il primo potenziamento acquistato per ogni mostro costa 500 monete; ogni potenziamento acquistato con successo in precedenza per quello stesso mostro aumenta il prezzo successivo di 150 monete. Quindi i prezzi iniziali sono 500, 650, 800 e così via. Prezzo base e incremento sono configurazione, non costanti nel codice.
>
> **Dipendenze**: US-09, US-11, US-21

> [!danger] US-13b — Curare un mostro della collezione tramite pozioni
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** spendere monete direttamente dalla mia collezione per curare un mostro tramite pozioni di tre diversi livelli, **in modo da** ripristinarne una quantità fissa di punti vita (anche quando è in knockdown a `0 HP`) prima di affrontare un incontro.
>
> ### Criteri di accettazione:
> **Caso 1**: Acquisto e applicazione immediata della pozione (anche su mostri in knockdown).
>
> **Dato che** un mostro nella collezione ha punti vita inferiori al massimo (compreso un mostro in stato `KNOCKED_DOWN` con `0 HP`) e il giocatore possiede monete sufficienti per il livello di pozione scelto (Livello 1, 2 o 3), **quando** acquista la pozione sulla scheda del mostro, **allora** il sistema scala il prezzo configurato dal saldo monete, incrementa istantaneamente i punti vita del mostro del valore fisso configurato (senza superare la vita massima) e, se era in knockdown, lo riporta allo stato `AVAILABLE` rendendolo nuovamente selezionabile in squadra. Il prezzo è sempre quello configurato per la pozione anche quando la cura effettiva è parziale.
>
> **Regole iniziali configurabili:** pozione base: 100 monete e 25 HP; pozione pro: 200 monete e 50 HP; pozione ultra: 375 monete e 100 HP. Sono valori iniziali modificabili tramite configurazione, non costanti del codice.
>
> **Caso 2**: Monete insufficienti per la cura.
>
> **Dato che** il giocatore non possiede abbastanza monete per il livello di pozione selezionato, **quando** tenta di curare il mostro, **allora** il sistema blocca l'acquisto, lascia invariati i punti vita e il saldo monete e mostra un avviso di monete insufficienti.
>
> **Caso 3**: Mostro già con punti vita al massimo.
>
> **Dato che** il mostro selezionato ha già i punti vita pari al valore massimo, **quando** il giocatore tenta di acquistare una pozione per quel mostro, **allora** il sistema impedisce l'operazione per evitare lo spreco di monete.
>
> **Caso 4**: Unico metodo di recupero per i mostri in knockdown.
>
> **Dato che** un mostro si trova in stato `KNOCKED_DOWN` (`0 HP`), **quando** il tempo trascorre senza alcun acquisto di pozione, **allora** il mostro non rigenera automaticamente i punti vita; l'acquisto di una pozione è l'unico modo per ripristinarne gli HP e farlo tornare disponibile.
>
> **Dipendenze**: US-09, US-11, US-21

## Squadre

> [!danger] US-14 — Creare una squadra
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** creare una squadra usando i mostri della mia collezione, **in modo da** potermi preparare per un incontro.
>
> ### Criteri di accettazione:
> **Caso 1**: Creazione e salvataggio con successo.
> 
> **Dato che** il giocatore si trova nella schermata di gestione squadra e possiede almeno un mostro nella collezione, **quando** seleziona dei mostri disponibili e clicca su "Salva squadra", **allora** la nuova squadra viene salvata e impostata come squadra attuale.
>
> **Caso 2**: Rimozione di un mostro prima del salvataggio. 
>
> **Dato che** il giocatore ha inserito un mostro in uno slot durante la creazione, **quando** clicca per rimuoverlo prima di salvare, **allora** lo slot torna libero e il mostro torna disponibile nella lista.
> 
> **Dipendenze**: US-06

> [!danger] US-15 — Modificare una squadra
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** sostituire o rimuovere mostri dalla mia squadra, **in modo da** poter adattare la mia strategia prima di un incontro.
>
> ### Criteri di accettazione:
> **Caso 1**: Sostituzione di un mostro.
> **Dato che** il giocatore ha già una squadra salvata e apre la schermata di modifica, **quando** sostituisce un mostro presente in uno slot con un altro della collezione e clicca su "Salva modifiche", **allora** la squadra viene aggiornata con il nuovo mostro.
>
> **Caso 2**: Rimozione di un mostro da una squadra salvata.
> 
> **Dato che** il giocatore sta modificando una squadra salvata con almeno 2 mostri, **quando** rimuove un mostro e clicca su "Salva modifiche", **allora** lo slot viene svuotato e la squadra aggiornata viene salvata.
>
> **Caso 3**: Annullamento delle modifiche.
> **Dato che** il giocatore ha apportato modifiche (aggiunte, rimozioni o sostituzioni) a una squadra salvata, quando esce dalla schermata senza cliccare su "Salva modifiche" (o clicca su "Annulla"), **allora** le modifiche vengono scartate e resta attiva la configurazione precedente.
>
> **Dipendenze**: US-14

> [!danger] US-16 — Verificare la validità di una squadra
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** sapere se la squadra selezionata rispetta le regole del gioco, **in modo da** non iniziare con una squadra non valida.
>
> ### Criteri di accettazione:
>
> **Caso 1**: Squadra vuota non valida.
> **Dato che** la squadra in creazione o modifica non contiene alcun mostro, **quando** il giocatore tenta di salvarla o avviare un incontro, **allora** il sistema la segnala come non valida, disabilita il salvataggio/avvio e mostra il messaggio "Seleziona almeno un mostro".
>
> **Caso 2**: Raggiungimento del limite massimo di mostri.
> **Dato che** la squadra contiene già 3 mostri, **quando** il giocatore tenta di aggiungerne un quarto dalla collezione, **allora** il sistema impedisce l'aggiunta e notifica che la squadra è al completo.
>
> **Caso 3**: Prevenzione dei duplicati.
> **Dato che** un mostro specifico è già presente in uno slot della squadra, **quando** il giocatore visualizza la collezione, **allora** quel mostro appare disabilitato con l'indicazione "Già in squadra" e non può essere selezionato una seconda volta.
> 
> **Caso 4**: Prevenzione mostri esausti.
> **Dato che** un mostro specifico è esausto nella collezione (vita pari a 0), **quando** il giocatore visualizza la collezione, **allora** quel mostro appare disabilitato con l'indicazione "Mostro esausto" e non può essere selezionato.
>
> **Caso 5**: Conferma di squadra valida per l'incontro.
> **Dato che** la squadra attuale contiene da 1 a 3 mostri distinti della collezione, **quando** il giocatore accede alla schermata di avvio incontro, **allora** la squadra viene riconosciuta come valida e il pulsante per iniziare l'incontro è attivo.
>
> **Caso 6**: Squadra con mostri esausti non valida per l'incontro.
>
> **Dato che** la squadra attuale contiene almeno un mostro con vita pari a 0, **quando** il giocatore tenta di avviare un incontro, **allora** il sistema segnala la squadra come non valida, disabilita l'avvio dell'incontro e mostra l'avviso "Rimuovi o cura i mostri esausti".
> 
> **Dipendenze**: US-14, US-15

## Incontri

> [!danger] US-17 — Consultare gli incontri
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare gli incontri disponibili e le loro caratteristiche, **in modo da** poter scegliere una sfida adatta.
>
> ### Criteri di accettazione:
>  **Caso 1**: Generazione dell'opzione di incontro.
> 
> **Dato che** il giocatore si trova nella fase di preparazione con una squadra valida, **quando** accede alla selezione dell'incontro, **allora** il sistema mostra esattamente 1 mostro avversario generato casualmente (vincolato fino all'avvio dello scontro per impedire reroll gratuiti della specie o della difficoltà).
> 
> **Caso 2**: Visualizzazione delle caratteristiche avversarie.
> 
> **Dato** che il mostro avversario è stato generato, **quando** il giocatore lo consulta, **allora** sono visibili specie, immagine, tipo, abilità, statistiche scalate, livello e soglia di difficoltà (`threshold`).
>
> **Caso 3**: Calcolo del livello avversario.
> 
> **Dato che** la squadra del giocatore ha dei livelli specifici, **quando** viene generato l'avversario, **allora** il suo livello è coerente con la media 1-armonica arrotondata (`HALF_UP`) dei livelli della squadra più una soglia (`threshold`) nel range configurato (`[0..+2]`, con livello limitato a `1..100`).
>
> **Dipendenze**: US-16

> [!danger] US-18 — Avviare un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** avviare un incontro con la squadra selezionata, **in modo da** poter affrontare una sfida.
> 
> ### Criteri di accettazione:
> 
> **Caso 1**: Avvio con successo.
> 
> **Dato che** il giocatore ha una squadra valida e ha consultato l'avversario proposto, **quando** clicca su "Avvia incontro", **allora** si apre la schermata di scontro 1 contro 1 contro il mostro generato.
> 
> **Caso 2**: Blocco avvio con squadra non valida.
> 
> **Dato che** la squadra attuale non rispetta le regole di validità, **quando** il giocatore tenta di avviare un incontro, **allora** il sistema impedisce l'avvio e mostra un avviso.
>
> **Dipendenze**: US-17

> [!danger] US-19 — Risolvere un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** che un incontro venga risolto secondo le regole del gioco, **in modo da** sapere se ho avuto successo o ho fallito.
> 
> ### Criteri di accettazione:
> 
> **Caso 1**: Ordine di turno basato sulla velocità. 
> 
> **Dato che** è iniziato un turno di combattimento, **quando** entrambi i mostri eseguono un attacco, **allora** il mostro con la statistica di velocità più alta attacca per primo.
> 
> **Caso 2**: Condizione di vittoria.
> 
> **Dato che** è in corso uno scontro, **quando** i punti vita del mostro avversario raggiungono 0, **allora** lo scontro termina immediatamente con esito "Vittoria".
> 
> **Caso 3**: Cambio obbligato al KO di un mostro del giocatore.
> 
> **Dato che** il mostro attivo del giocatore raggiunge 0 punti vita e ci sono altri mostri vivi in squadra, **quando** il turno si conclude, **allora** il giocatore deve scegliere quale mostro disponibile far entrare in campo per proseguire.
> 
> **Caso 4**: Condizione di sconfitta.
> 
> **Dato che** l'ultimo mostro disponibile della squadra del giocatore raggiunge 0 punti vita, **quando** non restano altri mostri vivi in squadra, **allora** lo scontro termina immediatamente con esito "Sconfitta".
> 
> **Caso 5**: Persistenza dei danni a fine scontro.
> 
> **Dato che** lo scontro è terminato (con vittoria o sconfitta), **quando** il giocatore torna alla fase di preparazione, **allora** i mostri della squadra mantengono esattamente i punti vita residui senza rigenerarli.
> 
> **Dipendenze**: US-18

> [!danger] US-20 — Visualizzare i dettagli del risultato di un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** vedere i dettagli del risultato di un incontro, **in modo da** comprenderne l'esito e conoscere la squadra coinvolta.
>
> ### Criteri di accettazione:
>
> **Caso 1**: Riepilogo di vittoria.
> 
> **Dato che** lo scontro è terminato con esito "Vittoria", **quando** si apre la schermata di risultato, **allora** il giocatore visualizza l'esito positivo, le monete ottenute, l'eventuale mostro acquisito/potenziato (o bonus monete) e lo stato di salute aggiornato della propria squadra.
>
> **Caso 2**: Riepilogo di sconfitta.
> 
> **Dato che** lo scontro è terminato con esito "Sconfitta", **quando** si apre la schermata di risultato, **allora** il giocatore visualizza l'esito negativo, nessuna ricompensa ottenuta e lo stato della squadra (indicando eventuali mostri rimossi o in knockdown).
> 
> **Dipendenze**: US-19


> [!danger] US-21 — Gestire le ricompense e l'acquisizione di mostri alla vittoria
> **Fase**: Funzionalità essenziali / prima consegna.
> 
> **Come** giocatore, **voglio** ricevere monete e aggiungere o potenziare il mostro sconfitto nella mia collezione, **in modo da** progredire dopo una vittoria.
> 
> ### Criteri di accettazione:
> 
> **Caso 1**: Calcolo ricompensa in monete.
> 
> **Dato che** il giocatore ha vinto uno scontro, **quando** viene calcolata la ricompensa, **allora** riceve un ammontare di monete proporzionale alla difficoltà (threshold) del nemico sconfitto.
>
> **Caso 2**: Nuovo mostro aggiunto alla collezione.
> 
> **Dato che** il giocatore ha sconfitto un mostro non ancora presente nella sua collezione, **quando** lo scontro termina con vittoria, **allora** il mostro viene aggiunto alla collezione con il 25% della sua vita massima.
>
> **Caso 3**: Mostro già posseduto di livello inferiore.
> 
> **Dato che** il giocatore possiede già quel mostro ma a un livello inferiore rispetto all'avversario sconfitto, **quando** vince lo scontro, **allora** il mostro in collezione sale automaticamente al livello dell'avversario sconfitto, aggiornando le statistiche massime e scalando proporzionalmente la sua vita attuale in percentuale rispetto alla nuova vita massima (garantendo sempre almeno `1 HP` per i mostri attivi; se era esausto/`0 HP` in knockdown, aggiorna il livello ma resta in stato `KNOCKED_DOWN` a `0 HP` finché non viene curato con una pozione).
>
> **Caso 4**: Mostro già posseduto di livello uguale o superiore.
> 
> **Dato che** il giocatore possiede già quel mostro a un livello maggiore o uguale all'avversario sconfitto, **quando** vince lo scontro, **allora** riceve una ricompensa bonus in monete al posto del duplicato.
>
> **Regola iniziale configurabile**: `baseReward = ceil(opponentMaxHp × coinsPerOpponentMaxHp × (100 + thresholdIncrementPercent × threshold) / 100)`, con `coinsPerOpponentMaxHp = 1` e `thresholdIncrementPercent = 25`. Se Collection segnala un duplicato idoneo al bonus, `duplicateBonus = ceil(baseReward × duplicateBonusPercent / 100)`, con `duplicateBonusPercent = 50`. La regola e la sua versione sono salvate nel settlement, così i retry non cambiano la ricompensa dopo una modifica della configurazione.
> 
> **Dipendenze**: US-19

> [!danger] US-22 — Gestire la perdita o il knockdown dei mostri sconfitti
>
> **Fase**: Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** che i mostri sconfitti vengano rimossi o messi in knockdown secondo le regole del gioco, **in modo da** avere conseguenze chiare in combattimento senza rischiare di restare bloccato senza mostri.
>
> ### Criteri di accettazione:
>
> **Caso 1**: Rimozione definitiva.
>
> **Dato che** il giocatore possiede più di 3 mostri nella collezione, **quando** un suo mostro raggiunge 0 punti vita durante uno scontro, **allora** il mostro viene rimosso definitivamente dalla collezione.
>
> **Caso 2**: Stato di knockdown per gli ultimi 3 mostri (senza timeout).
>
> **Dato che** il giocatore possiede 3 o meno mostri nella collezione, **quando** un suo mostro raggiunge 0 punti vita, **allora** il mostro non viene eliminato ma entra nello stato di "knockdown" (`0 HP`, inutilizzabile in combattimento e senza alcun timeout di recupero automatico).
>
> **Caso 3**: Ripristino della vita esclusivamente tramite cura con pozione.
>
> **Dato che** un mostro si trova in stato di knockdown (`0 HP`), **quando** il giocatore lo cura tramite una pozione (US-13b), **allora** i suoi punti vita vengono incrementati del valore della pozione (fino al massimo) e il mostro torna allo stato `AVAILABLE` e nuovamente selezionabile per gli incontri; nessun recupero automatico a tempo è previsto.
>
> **Dipendenze**: US-13b, US-19

> [!success] US-23 — Abbandonare un incontro
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** abbandonare un incontro o fuggire quando le regole del gioco lo consentono, **in modo da** poter interrompere una sfida che non desidero più proseguire.
> ### Criteri di accettazione:
>
> **Caso 1**: Fuga senza penalità.
>
> **Dato che** il giocatore sceglie l'azione "Fuga" durante il proprio turno, **quando** l'estrazione casuale non attiva la penalità (42% dei casi), **allora** lo scontro termina senza ricompense e nessun mostro viene perso o mandato in knockdown.
>
> **Caso 2**: Fuga con perdita definitiva di un mostro (più di 3 mostri in collezione).
>
> **Dato che** il giocatore possiede più di 3 mostri nella collezione e sceglie "Fuga", **quando** si attiva la probabilità di penalità (58% dei casi), **allora** lo scontro termina, uno dei mostri della squadra attuale viene rimosso definitivamente dalla collezione e il giocatore ne riceve notifica.
>
> **Caso 3**: Fuga con knockdown di un mostro (3 o meno mostri in collezione).
>
> **Dato che** il giocatore possiede 3 o meno mostri nella collezione e sceglie "Fuga", **quando** si attiva la probabilità di penalità (58% dei casi), **allora** lo scontro termina, uno dei mostri della squadra attuale non viene rimosso dalla collezione ma entra nello stato di knockdown (`0 HP`, inutilizzabile finché non viene curato con una pozione) e il giocatore ne riceve notifica.
>
> **Dipendenze**: US-19, US-22

> [!success] US-24 — Scegliere le azioni durante un incontro
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere quale abilità usare o se cambiare mostro durante il mio turno, **in modo che** le mie decisioni possano influenzare l'esito dello scontro.
>
> ### Criteri di accettazione:
> 
> **Caso 1**: Selezione di un'abilità di attacco.
> 
> **Dato che** è il turno del giocatore, **quando** seleziona una delle abilità disponibili del mostro attivo, **allora** il mostro esegue quell'attacco secondo l'ordine di velocità.
>
> **Caso 2**: Priorità del cambio mostro.
> 
> **Dato che** è il turno del giocatore e c'è almeno un altro mostro vivo in squadra, **quando** il giocatore sceglie l'azione "Cambio" e seleziona un sostituto, **allora** il cambio viene eseguito prima dell'attacco del mostro avversario.
> 
> **Caso 3**: Selezione non valida per il cambio.
> 
> **Dato che** il giocatore apre il menu di cambio mostro, **quando** visualizza il mostro già in campo o un mostro esausto, **allora** questi risultano non selezionabili.
> 
> **Dipendenze**: US-18

## Cronologia e integrità dei dati

> [!danger] US-25 — Visualizzare la cronologia degli incontri
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare i miei incontri precedenti, **in modo da** poter rivedere i miei progressi e i risultati ottenuti.
>
> ### Criteri di accettazione:
>
> **Caso 1**: Visualizzazione degli incontri conclusi.
>
> **Dato che** il giocatore ha concluso uno o più incontri, **quando** apre la cronologia, **allora** ogni incontro concluso è mostrato una sola volta con data e ora, avversario, squadra utilizzata, esito, monete ottenute e mostri persi o mandati in knockdown.
>
> **Caso 2**: Registrazione della fuga.
>
> **Dato che** il giocatore ha concluso un incontro fuggendo, **quando** apre la cronologia, **allora** l'incontro è mostrato con esito "Fuga", senza ricompense, squadra utilizzata e l'eventuale mostro perso o mandato in knockdown indicato.
>
> **Caso 3**: Ordinamento cronologico.
>
> **Dato che** la cronologia contiene più incontri conclusi in momenti diversi, **quando** il giocatore la consulta, **allora** gli incontri sono ordinati dal più recente al meno recente.
>
> **Caso 4**: Cronologia vuota.
>
> **Dato che** il giocatore non ha ancora concluso incontri, **quando** apre la cronologia, **allora** il sistema mostra un'indicazione che non ci sono incontri precedenti.
>
> **Dipendenze**: US-02, US-03, US-19, US-20, US-21, US-22, US-23

> [!danger] US-26 — Visualizzare i dettagli di un incontro passato
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare i dettagli di un incontro precedente, **in modo da** poter imparare dalla scelta della squadra e dal risultato.
>
> ### Criteri di accettazione:
>
> **Caso 1**: Visualizzazione dei dettagli registrati.
>
> **Dato che** il giocatore seleziona un incontro nella propria cronologia, **quando** apre i dettagli, **allora** il sistema mostra data e ora, avversario e sue caratteristiche, squadra utilizzata, esito, monete ottenute e mostri acquisiti, persi o in knockdown, se presenti.
>
> **Caso 2**: Dettagli coerenti con l'esito.
>
> **Dato che** il giocatore apre i dettagli di un incontro concluso con fuga, **quando** consulta il riepilogo, **allora** questo indica che non sono state ottenute ricompense e mostra l'eventuale mostro perso o mandato in knockdown; per una vittoria o sconfitta mostra invece le ricompense e le conseguenze previste per quell'esito.
>
> **Caso 3**: Accesso ai soli incontri del giocatore.
>
> **Dato che** il giocatore richiede i dettagli di un incontro che non appartiene alla propria cronologia, **quando** il sistema verifica la richiesta, **allora** i dettagli non vengono mostrati.
>
> **Dipendenze**: US-20, US-21, US-22, US-23, US-25

> [!warning] US-27 — Proteggere i progressi salvati
> **Fase:** Seconda iterazione / consegna finale.
>
> **Come** giocatore, **voglio** che la mia collezione, la cronologia e i progressi siano protetti da manomissioni o perdite, **in modo da** potermi fidare dei miei salvataggi.
>
> ### Criteri di accettazione:
>
> **Caso 1**: Persistenza dei progressi.
>
> **Dato che** il giocatore esegue un'azione che modifica la collezione, la squadra, le monete, il livello o i punti vita di un mostro, oppure la cronologia, **quando** l'azione è completata, **allora** la modifica viene salvata e resta disponibile dopo aver lasciato il gioco ed effettuato nuovamente l'accesso.
>
> **Caso 2**: Ripresa di un incontro interrotto.
>
> **Dato che** il giocatore interrompe o perde la connessione durante un incontro, **quando** torna al gioco, **allora** può riprendere lo stesso incontro dallo stato salvato, con la squadra, i mostri attivi, i punti vita e il turno aggiornati, senza ripetere azioni già completate né applicare ricompense più di una volta.
>
> **Caso 3**: Protezione dei progressi tra giocatori.
>
> **Dato che** un giocatore autenticato richiede o tenta di modificare progressi appartenenti a un altro giocatore, **quando** il sistema verifica la richiesta, **allora** la richiesta viene rifiutata e i progressi dell'altro giocatore non vengono mostrati né modificati.
>
> **Caso 4**: Rifiuto di modifiche non valide ai progressi.
>
> **Dato che** una richiesta tenta di modificare direttamente punti vita, monete, mostri o l'esito di un incontro in modo non previsto dalle regole, **quando** il sistema valida la richiesta, **allora** la modifica viene rifiutata e i progressi salvati restano invariati.
>
> **Dipendenze**: US-01, US-02, US-03, US-05, US-06, US-09, US-12, US-13, US-14, US-15, US-16, US-19, US-21, US-22, US-23, US-25

## Funzionalità sociali e coinvolgimento

> [!success] US-28 — Gestire gli amici
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** aggiungere e gestire gli amici, **in modo da** poter tenere traccia delle persone che conosco nel gioco.
>
> ### Criteri di accettazione:
>
> **Caso 1**: Ricerca di un giocatore.
>
> **Dato che** il giocatore è autenticato, **quando** cerca un altro giocatore tramite il suo username, **allora** il sistema mostra l'eventuale giocatore corrispondente e consente di inviargli una richiesta di amicizia.
>
> **Caso 2**: Invio di una richiesta di amicizia.
>
> **Dato che** il giocatore autenticato ha individuato un altro giocatore che non è già suo amico e con cui non ha richieste di amicizia in attesa, **quando** invia una richiesta di amicizia, **allora** il sistema registra la richiesta come in attesa e la rende visibile tra le richieste inviate dal mittente e tra quelle ricevute dal destinatario, senza creare ancora l'amicizia.
>
> **Caso 3**: Accettazione di una richiesta di amicizia.
>
> **Dato che** il giocatore autenticato ha ricevuto una richiesta di amicizia ancora in attesa, **quando** la accetta, **allora** il sistema crea l'amicizia e ciascuno dei due giocatori visualizza l'altro nella propria lista amici.
>
> **Caso 4**: Rifiuto o annullamento di una richiesta di amicizia.
>
> **Dato che** esiste una richiesta di amicizia ancora in attesa, **quando** il destinatario la rifiuta oppure il mittente la annulla, **allora** il sistema elimina la richiesta dalle richieste in attesa di entrambi senza creare l'amicizia e consente l'invio di una nuova richiesta in futuro.
>
> **Caso 5**: Visualizzazione delle richieste e della lista amici.
>
> **Dato che** il giocatore autenticato ha richieste di amicizia o amicizie attive, **quando** accede alla gestione degli amici, **allora** il sistema mostra separatamente le richieste ricevute, le richieste inviate e la lista dei propri amici, escludendo le relazioni che non lo riguardano.
>
> **Caso 6**: Rimozione di un amico.
>
> **Dato che** il giocatore autenticato ha un altro giocatore nella propria lista amici, **quando** lo rimuove, **allora** il sistema elimina l'amicizia e ciascuno dei due giocatori non visualizza più l'altro nella propria lista amici.
>
> **Caso 7**: Richiesta di amicizia non valida.
>
> **Dato che** il giocatore autenticato sta inviando una richiesta di amicizia, **quando** seleziona sé stesso, un giocatore inesistente, un giocatore già suo amico oppure un giocatore con cui esiste già una richiesta in attesa, **allora** il sistema rifiuta l'operazione, non crea una nuova richiesta e mostra un messaggio di errore.
>
> **Caso 8**: Operazioni consentite solo ai giocatori coinvolti.
>
> **Dato che** esiste una richiesta di amicizia o un'amicizia tra due giocatori, **quando** un altro giocatore tenta di visualizzarla o modificarla, oppure un giocatore diverso dal destinatario tenta di accettare o rifiutare la richiesta, **allora** il sistema blocca l'operazione e mantiene invariati i dati.
>
> **Dipendenze**: US-01, US-02, US-05

> [!success] US-29 — Sfidare un amico
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** sfidare un amico, **in modo da** poter giocare insieme ad altre persone in una modalità di gioco aggiuntiva.

## Interfaccia del giocatore

> [!danger] US-30 — Utilizzare un'interfaccia semplice
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** eseguire le principali azioni di gioco attraverso un'interfaccia semplice, **in modo da** poter giocare senza usare strumenti tecnici.
>
> ### Criteri di accettazione:
>
> **Caso 1**: Accesso alle funzionalità tramite interfaccia grafica.
>
> **Dato che** il giocatore utilizza il gioco da un browser, **quando** esegue le principali azioni di gioco, **allora** può farlo tramite l'interfaccia grafica senza usare terminale, chiamate API manuali o altri strumenti tecnici.
>
> **Caso 2**: Accesso alle fasi del ciclo di gioco.
>
> **Dato che** il giocatore ha effettuato l'accesso, **quando** naviga nel gioco, **allora** può raggiungere le fasi di preparazione, incontro, esito e progressione tramite controlli dell'interfaccia.
>
> **Caso 3**: Preparazione della squadra e dell'incontro.
>
> **Dato che** il giocatore si trova nella fase di preparazione, **quando** visualizza la collezione e l'incontro disponibile, **allora** l'interfaccia mostra le informazioni necessarie per scegliere la squadra, curare o potenziare i mostri e consultare l'avversario proposto prima di avviare lo scontro.
>
> **Caso 4**: Azioni durante lo scontro.
>
> **Dato che** è in corso uno scontro, **quando** il giocatore deve compiere un'azione, **allora** l'interfaccia mostra lo stato dei mostri coinvolti e permette di selezionare le azioni disponibili secondo le regole del gioco.
>
> **Caso 5**: Esito e progressi aggiornati.
>
> **Dato che** uno scontro è terminato, **quando** il giocatore visualizza l'esito e torna alla preparazione, **allora** l'interfaccia mostra il risultato e i progressi aggiornati, comprese le monete e le variazioni della collezione e dello stato dei mostri.
>
> **Dipendenze**: US-01, US-02, US-03, US-06, US-09, US-10, US-11, US-12, US-13, US-14, US-15, US-16, US-17, US-18, US-19, US-20, US-21, US-22, US-23, US-24, US-25, US-26

## Backlog di prodotto realistico

Le priorità riflettono il valore di prodotto per un gioco reale.

> [!danger] Rosso — P1: Essenziale

> [!warning] Giallo — P2: Importante

> [!success] Verde — P3: Facoltativo

## Account e progressi

> [!danger] US-01 — Creare un account
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** creare un account, **in modo che** i miei progressi di gioco possano essere associati a me.

> [!danger] US-02 — Accedere al gioco
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** effettuare l'accesso, **in modo da** poter accedere alla mia partita e continuare a giocare.

> [!danger] US-03 — Riprendere i progressi salvati
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** ritrovare i miei progressi quando torno a giocare, **in modo da** poter riprendere da dove avevo interrotto.

> [!warning] US-04 — Personalizzare il profilo del giocatore
> **Priorità di prodotto:** P2 — Importante.
>
> **Come** giocatore, **voglio** scegliere o aggiornare il mio nome giocatore e il mio avatar, **in modo da** poter personalizzare la mia identità.

> [!danger] US-05 — Proteggere i dati dell'account
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** che i dati del mio account siano protetti, **in modo che** nessun altro possa accedervi o modificarli senza autorizzazione.

## Collezione di mostri

> [!danger] US-06 — Ricevere una collezione iniziale
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** ricevere un insieme iniziale di mostri quando comincio a giocare, **in modo da** poter formare la mia prima squadra.

> [!warning] US-07 — Scegliere il primo mostro
> **Priorità di prodotto:** P2 — Importante.
>
> **Come** giocatore, **voglio** scegliere il mio primo mostro, **in modo da** poter personalizzare la mia strategia iniziale.

> [!success] US-08 — Scegliere una fazione
> **Priorità di prodotto:** P3 — Facoltativo.
>
> **Come** giocatore, **voglio** scegliere una fazione o un'appartenenza iniziale equivalente, **in modo che** la mia scelta iniziale possa influenzare la mia esperienza di gioco.

> [!danger] US-09 — Visualizzare la propria collezione
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** visualizzare i mostri che possiedo, **in modo da** sapere quali mostri posso utilizzare.

> [!warning] US-10 — Consultare il catalogo completo dei mostri
> **Priorità di prodotto:** P2 — Importante.
>
> **Come** giocatore, **voglio** consultare tutti i mostri disponibili nel gioco, **in modo da** capire quali potrei incontrare o ottenere.

> [!danger] US-11 — Visualizzare i dettagli di un mostro
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** visualizzare l'immagine e le caratteristiche di un mostro, **in modo da** poter valutare quanto possa essere utile negli incontri.

> [!danger] US-12 — Ricevere un mostro ottenuto durante un incontro
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** che un mostro ottenuto o catturato durante un incontro venga aggiunto alla mia collezione, **in modo da** ampliare le mie possibilità di scelta future.

> [!warning] US-13 — Sviluppare i mostri
> **Priorità di prodotto:** P2 — Importante.
>
> **Come** giocatore, **voglio** migliorare o personalizzare i miei mostri, **in modo da** poter sviluppare strategie diverse nel tempo.

## Squadre

> [!danger] US-14 — Creare una squadra
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** creare una squadra usando i mostri della mia collezione, **in modo da** potermi preparare per un incontro.

> [!danger] US-15 — Modificare una squadra
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** sostituire o rimuovere mostri dalla mia squadra, **in modo da** poter adattare la mia strategia prima di un incontro.

> [!danger] US-16 — Verificare la validità di una squadra
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** sapere se la squadra selezionata rispetta le regole del gioco, **in modo da** non iniziare con una squadra non valida.

## Incontri

> [!danger] US-17 — Consultare gli incontri
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** visualizzare gli incontri disponibili e le loro caratteristiche, **in modo da** poter scegliere una sfida adatta.

> [!danger] US-18 — Avviare un incontro
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** avviare un incontro con la squadra selezionata, **in modo da** poter affrontare una sfida.

> [!danger] US-19 — Risolvere un incontro
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** che un incontro venga risolto secondo le regole del gioco, **in modo da** sapere se ho avuto successo o ho fallito.

> [!danger] US-20 — Visualizzare i dettagli del risultato di un incontro
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** vedere i dettagli del risultato di un incontro, **in modo da** comprenderne l'esito e conoscere la squadra coinvolta.

> [!warning] US-21 — Abbandonare un incontro
> **Priorità di prodotto:** P2 — Importante.
>
> **Come** giocatore, **voglio** abbandonare un incontro o fuggire quando le regole del gioco lo consentono, **in modo da** poter interrompere una sfida che non desidero più proseguire.

> [!warning] US-22 — Scegliere le azioni durante un incontro
> **Priorità di prodotto:** P2 — Importante.
>
> **Come** giocatore, **voglio** scegliere azioni come attaccare o tentare di catturare un mostro durante un incontro, **in modo che** le mie decisioni possano influenzarne l'esito.

## Cronologia e integrità dei dati

> [!danger] US-23 — Visualizzare la cronologia degli incontri
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** visualizzare i miei incontri precedenti, **in modo da** poter rivedere i miei progressi e i risultati ottenuti.

> [!danger] US-24 — Visualizzare i dettagli di un incontro passato
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** visualizzare i dettagli di un incontro precedente, **in modo da** poter imparare dalla scelta della squadra e dal risultato.

> [!danger] US-25 — Proteggere i progressi salvati
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** che la mia collezione, la cronologia e i progressi siano protetti da manomissioni o perdite, **in modo da** potermi fidare dei miei salvataggi.

## Funzionalità sociali e coinvolgimento

> [!success] US-26 — Gestire gli amici
> **Priorità di prodotto:** P3 — Facoltativo.
>
> **Come** giocatore, **voglio** aggiungere e gestire gli amici, **in modo da** poter tenere traccia delle persone che conosco nel gioco.

> [!success] US-27 — Sfidare un amico
> **Priorità di prodotto:** P3 — Facoltativo.
>
> **Come** giocatore, **voglio** sfidare un amico, **in modo da** poter giocare insieme ad altre persone in una modalità di gioco aggiuntiva.

## Interfaccia del giocatore

> [!danger] US-28 — Utilizzare un'interfaccia semplice
> **Priorità di prodotto:** P1 — Essenziale.
>
> **Come** giocatore, **voglio** eseguire le principali azioni di gioco attraverso un'interfaccia semplice, **in modo da** poter giocare senza usare strumenti tecnici.
