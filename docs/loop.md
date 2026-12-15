# Loop

Squadra attiva: da 1 a 3 mostri distinti e non esausti.

## Pre-loop
Il giocatore effettua registrazione o login tramite Keycloak. Al primo avvio sceglie 1 mostro iniziale tra tutte le specie del catalogo (livello 1, 100% HP) contestualmente all'attivazione del portafoglio iniziale a `0` monete; può inoltre personalizzare il proprio nome giocatore, avatar e fuso orario.

Gioco ambientato in una palestra o spazio chiuso in cui si affrontano mostri avversari generati uno alla volta, potenzialmente all'infinito, ognuno con statistiche scalate secondo il livello della squadra e una soglia di difficoltà configurata.

Ogni giorno il giocatore può riscattare esplicitamente un bonus giornaliero in monete (senza accredito automatico al solo login), con ricompensa crescente sui giorni consecutivi (configurabile, default `100` monete il primo giorno + `25` per ciascun giorno consecutivo successivo).

Core loop: `prepare -> encounter -> result -> progress`

## Prepare (Preparazione)
Prima di uno scontro puoi:
- Acquistare pozioni di tre livelli (con quantità di punti vita fissa, non percentuale) per curare o rianimare dallo stato di knockdown i mostri posseduti, oppure acquistare potenziamenti (+1 livello fino al livello massimo `100` per mostri non esausti) a un prezzo incrementale configurabile basato sul numero di upgrade acquistati in precedenza per quel singolo mostro (default `500` monete iniziali, `+150` per ogni upgrade già acquistato; gli aumenti di livello ottenuti vincendo gli incontri non alterano il prezzo). Non esiste inventario separato: gli acquisti si applicano subito al mostro selezionato.
- Organizzare la squadra attiva scegliendo da `1` a `3` mostri distinti e disponibili (`AVAILABLE`) dalla collezione, ordinati negli slot (lo slot `1` entra per primo in campo).

Si consulta l'avversario selvaggio da affrontare: viene generato casualmente `1` mostro avversario (con specie e `threshold` bloccate fino all'avvio dello scontro per impedire reroll gratuiti), mostrando tipo, abilità e statistiche scalate; il livello è pari alla media 1-armonica arrotondata (`HALF_UP`) dei livelli della squadra più una `threshold` nel range configurato (`[0..+2]`, limitato in `1..100`).

## Encounter (Scontro)

Scontro a turni, uno contro uno; ad ogni turno è possibile effettuare una delle azioni:
- Attacco (scegliendo una delle abilità del mostro attivo).
- Cambio volontario con un altro mostro vivo della squadra (entra subito in campo e subisce l'attacco avversario del turno).
- Fuga (non consentita durante il cambio obbligato post-KO): chiude lo scontro senza ricompense e, con probabilità del `58%`, applica una penalità su uno dei mostri vivi della squadra: il mostro viene perso e rimosso definitivamente dalla collezione se il giocatore possiede più di `3` mostri, oppure entra in stato di knockdown (`0 HP`) invece di essere rimosso se il giocatore possiede `3` o meno mostri nella collezione.

Il mostro con velocità maggiore esegue il primo attacco (a parità di velocità attacca per primo il mostro del giocatore); se il primo attacco porta a `0 HP` il difensore, il secondo combattente non attacca.

Se il mostro attivo del giocatore esaurisce i punti vita ma restano compagni vivi in squadra, il giocatore effettua un cambio obbligato gratuito verso un mostro vivo; se non restano mostri disponibili, lo scontro termina con esito `DEFEAT`.

Quando un mostro del giocatore scende a `0 HP`, subisce la rimozione definitiva solo se la collezione supera i `3` esemplari; in caso contrario (`<= 3`), entra in stato di knockdown (`0 HP`, inutilizzabile in combattimento ma conservato nel proprio slot squadra finché non viene curato o rimosso). In caso di più KO nello stesso incontro, le conseguenze vengono valutate sequenzialmente nell'ordine cronologico esatto dei KO in battaglia e prima dell'eventuale acquisizione/potenziamento di vittoria, garantendo che la collezione non scenda mai sotto i `3` mostri. Il knockdown non ha timeout né rigenerazione automatica: l'unico modo per ripristinare i punti vita è curarlo con una pozione (`US-14`).

Se il mostro nemico scende a `0 HP`, lo scontro termina con esito `VICTORY`.

## Result (Esito)

In caso di vittoria il giocatore riceve un premio in monete (calcolato su punti vita massimi dell'avversario e `threshold`, più eventuale bonus duplicato) e:
- se la specie è nuova nella collezione, il mostro avversario viene catturato al `25%` dei suoi HP massimi (minimo `1 HP`);
- se la specie è già presente a livello inferiore, sale al livello dell'avversario sconfitto aggiornando le statistiche e scalando proporzionalmente gli HP attuali rispetto ai nuovi HP massimi (almeno `1 HP` se attivo; se era in knockdown a `0 HP`, sale di livello restando a `0 HP` in knockdown finché non viene curato con una pozione);
- se la specie è già presente a un livello maggiore o uguale, viene accreditata una ricompensa bonus in monete.

In caso di sconfitta o fuga non si ottengono ricompense né catture. In ogni caso al termine dello scontro i mostri non rigenerano automaticamente i punti vita.

## Progress (Progresso)

Possibilità di acquistare potenziamenti di `+1` livello in cambio di monete per mostri disponibili sotto il livello `100` (costo incrementale per singolo mostro: `500` monete iniziali, `+150` per ogni potenziamento già acquistato con successo): gli HP attuali scalano proporzionalmente in percentuale rispetto ai nuovi HP massimi, garantendo sempre almeno `1 HP`.
