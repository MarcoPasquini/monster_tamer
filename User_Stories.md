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

> [!danger] US-02 — Accedere al gioco
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** effettuare l'accesso, **in modo da** poter accedere alla mia partita e continuare a giocare.

> [!danger] US-03 — Riprendere i progressi salvati
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** ritrovare i miei progressi quando torno a giocare, **in modo da** poter riprendere da dove avevo interrotto.

> [!success] US-04 — Personalizzare il profilo del giocatore
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere o aggiornare il mio nome giocatore e il mio avatar, **in modo da** poter personalizzare la mia identità.

> [!warning] US-05 — Proteggere i dati dell'account
> **Fase:** Seconda iterazione / consegna finale.
>
> **Come** giocatore, **voglio** che i dati del mio account siano protetti, **in modo che** nessun altro possa accedervi o modificarli senza autorizzazione.

## Collezione di mostri

> [!danger] US-06 — Ricevere una collezione iniziale
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** ricevere un insieme iniziale di mostri quando comincio a giocare, **in modo da** poter formare la mia prima squadra.

> [!success] US-07 — Scegliere il primo mostro
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere il mio primo mostro, **in modo da** poter personalizzare la mia strategia iniziale.

> [!success] US-08 — Scegliere una fazione
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere una fazione o un'appartenenza iniziale equivalente, **in modo che** la mia scelta iniziale possa influenzare la mia esperienza di gioco.

> [!danger] US-09 — Visualizzare la propria collezione
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare i mostri che possiedo, **in modo da** sapere quali mostri posso utilizzare.

> [!danger] US-10 — Consultare il catalogo completo dei mostri
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** consultare tutti i mostri disponibili nel gioco, **in modo da** capire quali potrei incontrare o ottenere.

> [!danger] US-11 — Visualizzare i dettagli di un mostro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare l'immagine e le caratteristiche di un mostro, **in modo da** poter valutare quanto possa essere utile negli incontri.

> [!danger] US-12 — Ricevere un mostro ottenuto durante un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** che un mostro ottenuto o catturato durante un incontro venga aggiunto alla mia collezione, **in modo da** ampliare le mie possibilità di scelta future.

> [!success] US-13 — Sviluppare i mostri
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** migliorare o personalizzare i miei mostri, **in modo da** poter sviluppare strategie diverse nel tempo.


da aggiungere almeno: cure, potenziamenti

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
> ### Dipendenze:
> US-06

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
> ### Dipendenze:
> US-14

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
> ### Dipendenze:
> US-14, US-15

## Incontri

> [!danger] US-17 — Consultare gli incontri
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare gli incontri disponibili e le loro caratteristiche, **in modo da** poter scegliere una sfida adatta.

> [!danger] US-18 — Avviare un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** avviare un incontro con la squadra selezionata, **in modo da** poter affrontare una sfida.

> [!danger] US-19 — Risolvere un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** che un incontro venga risolto secondo le regole del gioco, **in modo da** sapere se ho avuto successo o ho fallito.

> [!danger] US-20 — Visualizzare i dettagli del risultato di un incontro
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** vedere i dettagli del risultato di un incontro, **in modo da** comprenderne l'esito e conoscere la squadra coinvolta.

> [!success] US-21 — Abbandonare un incontro
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** abbandonare un incontro o fuggire quando le regole del gioco lo consentono, **in modo da** poter interrompere una sfida che non desidero più proseguire.

> [!success] US-22 — Scegliere le azioni durante un incontro
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** scegliere azioni come attaccare o tentare di catturare un mostro durante un incontro, **in modo che** le mie decisioni possano influenzarne l'esito.

## Cronologia e integrità dei dati

> [!danger] US-23 — Visualizzare la cronologia degli incontri
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare i miei incontri precedenti, **in modo da** poter rivedere i miei progressi e i risultati ottenuti.

> [!danger] US-24 — Visualizzare i dettagli di un incontro passato
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** visualizzare i dettagli di un incontro precedente, **in modo da** poter imparare dalla scelta della squadra e dal risultato.

> [!warning] US-25 — Proteggere i progressi salvati
> **Fase:** Seconda iterazione / consegna finale.
>
> **Come** giocatore, **voglio** che la mia collezione, la cronologia e i progressi siano protetti da manomissioni o perdite, **in modo da** potermi fidare dei miei salvataggi.

## Funzionalità sociali e coinvolgimento

> [!success] US-26 — Gestire gli amici
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** aggiungere e gestire gli amici, **in modo da** poter tenere traccia delle persone che conosco nel gioco.

> [!success] US-27 — Sfidare un amico
> **Fase:** Funzionalità facoltative.
>
> **Come** giocatore, **voglio** sfidare un amico, **in modo da** poter giocare insieme ad altre persone in una modalità di gioco aggiuntiva.

## Interfaccia del giocatore

> [!danger] US-28 — Utilizzare un'interfaccia semplice
> **Fase:** Funzionalità essenziali / prima consegna.
>
> **Come** giocatore, **voglio** eseguire le principali azioni di gioco attraverso un'interfaccia semplice, **in modo da** poter giocare senza usare strumenti tecnici.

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
