# Loop

3 mostri massimo

pre loop: giocatore fa login / registrazione. Se primo avvio sceglie un mostro di default all'inizio (scelta dell'utente tra tutti i mostri possibili, con un livello standard, tipo 1), scegli nome.


gioco dentro una palestra o comunque spazio chiuso,
affronti n mostri avversari, eventualmente infiniti, ognuno randomico con statistiche incrementali entro certi range.

Ogni giorno hai un bonus giornaliero, ovvero un tot di monete.

core loop prepare -> encounter -> result -> progress


## Prepare (Preparazione)
Prima di uno scontro puoi:
- Fare acquisti per i mostri di pozioni di tre livelli (con quantità di vita fissa, non percentuale), quindi curarli, e di potenziamenti (ovvero far salire di un livello un mostro), con un prezzo incrementale in base al livello. No inventario, acquisti funzionano subito e non si ha interfaccia di negozio, ma effettuati su inventario mostri posseduti.
- Scegliere la squadra, ovvero 3 mostri da tutti quelli che un giocatore possiede.

Si consulta il mostro selvaggio da affrontare: viene generato casualmente 1 mostro avversario (con specie e threshold bloccate fino all'avvio dello scontro per evitare reroll gratuiti), mostrando tipo, abilità e statistiche scalate; il livello è pari alla media 1-armonica arrotondata dei livelli della tua squadra + una threshold nel range configurato (`[0..+2]`).

## Encounter (Scontro)

Scontro a turni, uno contro uno, ad ogni turno possibile effettuare una delle azioni:
- attacco (tra una delle abilità disponibili)
- cambio con un altro mostro che entra nel combattimento
- fuga, evita lo scontro e con una probabilità del 58% applica una penalità su uno dei mostri della squadra: viene perso e rimosso definitivamente dalla collezione se il giocatore possiede più di 3 mostri, oppure entra in stato di knockdown (`0 HP`) invece di essere rimosso se il giocatore possiede 3 o meno mostri nella collezione.
Il mostro con velocità maggiore esegue il primo attacco, in caso di cambio viene eseguito prima.

Nel caso in cui il mostro del giocatore finisce la vita, il giocatore sceglie il nuovo mostro tra quallei disponibili, se non ce ne sono disponibili, lo scontro termina con esito "sconfitta".

Se un mostro del giocatore muore, questo viene perso e rimosso dalla collezione, a meno che non sia uno degli ultimi 3, nel qual caso entra in stato di knockdown (`0 HP`, inutilizzabile in combattimento). Il knockdown non ha timeout né rigenerazione automatica: l'unico modo per ripristinare i punti vita e rendere il mostro nuovamente disponibile è curarlo con una pozione.
Se un mostro del giocatore muore, questo viene perso e rimosso dalla collezione, a meno che non sia uno degli ultimi 3, nel qual caso entra in stato di knockdown (`0 HP`, inutilizzabile in combattimento). Il knockdown non ha timeout né rigenerazione automatica: l'unico modo per ripristinare i punti vita e rendere il mostro nuovamente disponibile è curarlo con una pozione.

Se il mostro nemico finisce la vita lo scontro termina con esito "vittoria".


## Result (Esito)

In caso di vittoria si ha un premio in monete (in base a quanto più forte il mostro nemico, cioè la threshold) e il mostro entra a far parte della collezione del giocatore con il 25% di vita; nel caso in cui il mostro è già nella collezione a livello inferiore, aumenta al livello in cui è stato sconfitto mantenendo in percentuale la vita attuale (scalata proporzionalmente con la nuova vita massima, almeno 1 HP se attivo, oppure restando esausto a 0 HP in knockdown finché non viene curato con una pozione); se già presente a un livello >= si ha una ricompensa bonus di monete.
In caso di sconfitta non si ottengono ricompense.
In ogni caso a fine scontro i mostri non rigenerano la vita.

## Progress (Progresso)

Possibilità di acquisto di potenziamento di un livello in cambio di monete (per mostri non esausti): la vita attuale scala proporzionalmente in percentuale rispetto alla nuova vita massima, garantendo sempre almeno 1 HP.