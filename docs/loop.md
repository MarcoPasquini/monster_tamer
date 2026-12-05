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

Si sceglie un mostro da affrontare. Il mostro può essere scelto tra 3 possibili (generati casualmente), sulla base del tipo/statistiche del mostro avversario, ma livello rimane uguale e livello è 1-armonica dei livelli della tua squadra + un threshold in un range.

## Encounter (Scontro)

Scontro a turni, uno contro uno, ad ogni turno possibile effettuare una delle azioni:
- attacco (tra una delle abilità disponibili)
- cambio con un altro mostro che entra nel combattimento
- fuga, evita lo scontro e con una probabilità del 58% perdi uno dei 3 mostri dalla collezione (cioè lo dimentichi per strada), a meno che non sia uno degli ultimi 3 nella collezione.
Il mostro con velocità maggiore esegue il primo attacco, in caso di cambio viene eseguito prima.

Nel caso in cui il mostro del giocatore finisce la vita, il giocatore sceglie il nuovo mostro tra quallei disponibili, se non ce ne sono disponibili, lo scontro termina con esito "sconfitta".

Se un mostro del giocatore muore, questo viene perso e rimosso dalla collezione, a meno che non sia uno degli ultimi 3, altrimenti in knockdown, senza vita e devono rimanere in rest per tot tempo per rigenerare vita.

Se il mostro nemico finisce la vita lo scontro termina con esito "vittoria".


## Result (Esito)

In caso di vittoria si ha un premio in monete (in base a quanto più forte il mostro nemico, cioè la threshold) e il mostro entra a far parte della collezione del giocatore con il 25% di vita; nel caso in cui il mostro è già nella collezione a livello inferiore, aumenta al livello in cui è stato sconfitto mantenendo in percentuale la vita attuale (scalata proporzionalmente con la nuova vita massima, almeno 1 HP se attivo, oppure restando esausto a 0 HP fino al termine del riposo); se già presente a un livello >= si ha una ricompensa bonus di monete.
In caso di sconfitta non si ottengono ricompense.
In ogni caso a fine scontro i mostri non rigenerano la vita.

## Progress (Progresso)

Possibilità di acquisto di potenziamento di un livello in cambio di monete (per mostri non esausti): la vita attuale scala proporzionalmente in percentuale rispetto alla nuova vita massima, garantendo sempre almeno 1 HP.