DELETE FROM species_abilities;
DELETE FROM monster_species;
DELETE FROM abilities;

ALTER TABLE monster_species
    DROP CONSTRAINT chk_monster_species_ascii_art_key,
    DROP COLUMN ascii_art_key;

INSERT INTO abilities (id, code, name, element_type, power, accuracy, description) VALUES
    -- Base attacks per elemental type
    ('a1111111-1111-4111-8111-000000000001', 'tornado-di-fuoco', 'Tornado di fuoco', 'FIRE', 20, 100, 'Scaglia un vortice rovente contro il bersaglio.'),
    ('a1111111-1111-4111-8111-000000000002', 'spiscccc', 'Spiscccc', 'WATER', 20, 100, 'Colpisce l''avversario con uno spruzzo d''acqua ad alta pressione.'),
    ('a1111111-1111-4111-8111-000000000003', 'radici-perforanti', 'Radici perforanti', 'GRASS', 20, 100, 'Fa emergere radici affilate dal terreno sotto il nemico.'),
    ('a1111111-1111-4111-8111-000000000004', 'scarica', 'Scarica', 'ELECTRIC', 20, 100, 'Rilascia una rapida scossa elettrica verso il bersaglio.'),
    ('a1111111-1111-4111-8111-000000000005', 'terremoto', 'Terremoto', 'EARTH', 20, 100, 'Scuote il terreno sotto i piedi dell''avversario.'),
    ('a1111111-1111-4111-8111-000000000006', 'congelamento', 'Congelamento', 'ICE', 20, 100, 'Avvolge il bersaglio in una gelida raffica glaciale.'),
    ('a1111111-1111-4111-8111-000000000007', 'tari', 'TARI', 'NORMAL', 30, 100, 'Un colpo burocratico implacabile e impossibile da evitare.'),

    -- Monster-specific abilities
    ('a1111111-1111-4111-8111-000000000008', 'fango', 'Fango', 'EARTH', 45, 90, 'Lancia una zolla di fango pesante che rallenta e colpisce il nemico.'),
    ('a1111111-1111-4111-8111-000000000009', 'gracchio', 'Gracchio', 'EARTH', 30, 98, 'Emette un verso rimbombante che destabilizza l''avversario.'),
    ('a1111111-1111-4111-8111-000000000010', 'proiettile', 'Proiettile', 'GRASS', 50, 100, 'Spara una raffica precisa di spore luminose ad alta velocita.'),
    ('a1111111-1111-4111-8111-000000000011', 'lode-al-sole', 'Lode al sole', 'GRASS', 65, 90, 'Incanala l''energia solare in un bagliore accecante.'),
    ('a1111111-1111-4111-8111-000000000012', 'morso', 'Morso', 'FIRE', 45, 100, 'Azzanna il bersaglio con zanne ardenti.'),
    ('a1111111-1111-4111-8111-000000000013', 'laser', 'Laser', 'FIRE', 70, 90, 'Concentra un raggio incandescente ad altissima precisione.'),
    ('a1111111-1111-4111-8111-000000000014', 'nuvola-bianca', 'Nuvola bianca', 'NORMAL', 40, 100, 'Avvolge il campo in una soffice ma insidiosa nube compatta.'),
    ('a1111111-1111-4111-8111-000000000015', 'tossicologico', 'Tossicologico', 'NORMAL', 65, 90, 'Sferra un controllo spietato che mette in crisi il bersaglio.'),
    ('a1111111-1111-4111-8111-000000000016', 'puntura', 'Puntura', 'EARTH', 55, 95, 'Colpisce in rapidita con aculei cristallini affilatissimi.'),
    ('a1111111-1111-4111-8111-000000000017', 'carineria', 'Carineria', 'EARTH', 35, 100, 'Sfrutta un''aria innocente per cogliere di sorpresa l''avversario.'),
    ('a1111111-1111-4111-8111-000000000018', 'bruciore-stomaco', 'Bruciore stomaco', 'FIRE', 55, 95, 'Scatena un''ondata di acidita bollente che fiacca il nemico.'),
    ('a1111111-1111-4111-8111-000000000019', 'braciata', 'Braciata', 'FIRE', 45, 100, 'Investe il bersaglio con una pioggia di braci incandescenti.'),
    ('a1111111-1111-4111-8111-000000000020', 'mangia-zanzare', 'Mangia zanzare', 'ICE', 40, 100, 'Sfreccia a mezz''aria colpendo con un morso gelido fulmineo.'),
    ('a1111111-1111-4111-8111-000000000021', 'dracublu', 'Dracublu', 'ICE', 70, 90, 'Si abbatte dall''alto avvolto da una scia glaciale blu.'),
    ('a1111111-1111-4111-8111-000000000022', 'pianto', 'Pianto', 'EARTH', 35, 100, 'Un lamento assordante che scuote la concentrazione nemica.'),
    ('a1111111-1111-4111-8111-000000000023', 'testata', 'Testata', 'EARTH', 60, 90, 'Carica a testa bassa con corna robuste e inarrestabili.'),
    ('a1111111-1111-4111-8111-000000000024', 'ala-affilata', 'Ala affilata', 'NORMAL', 50, 100, 'Fende l''aria in picchiata con un colpo d''ala tagliente.'),
    ('a1111111-1111-4111-8111-000000000025', 'canto-sfrenato', 'Canto sfrenato', 'NORMAL', 65, 85, 'Intona una melodia travolgente che travolge l''arena.'),
    ('a1111111-1111-4111-8111-000000000026', 'luce-riflessa', 'Luce riflessa', 'EARTH', 45, 100, 'Riflette un fascio intenso attraverso il cristallo sul carapace.'),
    ('a1111111-1111-4111-8111-000000000027', 'logoramento', 'Logoramento', 'EARTH', 55, 90, 'Sfinisce lentamente l''avversario con una pressione costante.'),
    ('a1111111-1111-4111-8111-000000000028', 'rompe-il-pc', 'Rompe il PC', 'ELECTRIC', 60, 90, 'Manda in corto circuito ogni sistema a portata di cacciavite.'),
    ('a1111111-1111-4111-8111-000000000029', 'finisce-i-token', 'Finisce i token', 'ELECTRIC', 45, 100, 'Prosciuga istantaneamente tutte le risorse dell''avversario.'),
    ('a1111111-1111-4111-8111-000000000030', 'kimi-k3-pro', 'Kimi K3 Pro', 'ICE', 45, 95, 'Scatta in sella con una manovra glaciale ad alta velocita.'),
    ('a1111111-1111-4111-8111-000000000031', 'bomboletta-negli-occhi', 'Bomboletta negli occhi', 'ICE', 65, 80, 'Spruzza una nuvola gelata direttamente sul volto del bersaglio.'),
    ('a1111111-1111-4111-8111-000000000032', '200kg-massa-magra', '200kg massa magra', 'WATER', 70, 85, 'Sfoggia tutta la sua potenza muscolare in una schiacciata titanica.'),
    ('a1111111-1111-4111-8111-000000000033', 'homelabbing', 'Homelabbing', 'WATER', 45, 100, 'Sovraccarica il rack raffreddato a liquido contro il nemico.'),
    ('a1111111-1111-4111-8111-000000000034', 'hydrogen', 'Hydrogen', 'ELECTRIC', 40, 100, 'Rilascia una scarica leggera e rapidissima di plasma elettrico.'),
    ('a1111111-1111-4111-8111-000000000035', 'neon-xhigh', 'Neon XHigh', 'ELECTRIC', 50, 95, 'Spinge il ragionamento al massimo generando un arco voltaico brillante.'),
    ('a1111111-1111-4111-8111-000000000036', 'slopmaxing', 'Slopmaxing', 'NORMAL', 55, 90, 'Sommerge l''avversario con un flusso inarrestabile di output.'),
    ('a1111111-1111-4111-8111-000000000037', 'codex', 'Codex', 'NORMAL', 65, 85, 'Compila ed esegue una sequenza offensiva ad alto impatto.'),
    ('a1111111-1111-4111-8111-000000000038', 'fusa', 'Fusa', 'GRASS', 45, 100, 'Vibra con fusa ipnotiche che disarmano e colpiscono il nemico.'),
    ('a1111111-1111-4111-8111-000000000039', 'appiattimento', 'Appiattimento', 'GRASS', 65, 90, 'Si lascia cadere con tutta la sua morbida maestosita sul bersaglio.'),
    ('a1111111-1111-4111-8111-000000000040', 'strcpy', 'strcpy', 'NORMAL', 60, 95, 'Copia senza alcun controllo di lunghezza travolgendo le difese.'),
    ('a1111111-1111-4111-8111-000000000041', 'slash-zero', 'Slash zero', 'NORMAL', 75, 85, 'Tronca bruscamente l''azione del bersaglio con un terminatore letale.'),
    ('a1111111-1111-4111-8111-000000000042', 'tsmc', 'TSMC', 'ELECTRIC', 50, 100, 'Colpisce con una scarica incisa al silicio di altissima precisione.'),
    ('a1111111-1111-4111-8111-000000000043', 'nvidia', 'NVIDIA', 'ELECTRIC', 60, 90, 'Scatena un''ondata di calcolo parallelo ad altissimo voltaggio.'),
    ('a1111111-1111-4111-8111-000000000044', 'nasdaq-ipo', 'Nasdaq IPO', 'WATER', 40, 100, 'Travolge il campo con un''onda di liquidita travolgente.'),
    ('a1111111-1111-4111-8111-000000000045', 'mythos', 'Mythos', 'WATER', 60, 85, 'Evoca una marea leggendaria dalla potenza travolgente.'),
    ('a1111111-1111-4111-8111-000000000046', 'raffica', 'Raffica', 'FIRE', 50, 95, 'Bombarda il bersaglio con una serie incessante di pacchetti roventi.'),
    ('a1111111-1111-4111-8111-000000000047', 'asfissia', 'Asfissia', 'FIRE', 65, 90, 'Satura ogni risorsa del nemico fino all''errore 503.'),
    ('a1111111-1111-4111-8111-000000000048', 'teams-call', 'Teams call', 'FIRE', 40, 100, 'Interrompe il nemico con una chiamata improvvisa e bollente.'),
    ('a1111111-1111-4111-8111-000000000049', 'git-push-force', 'git push --force', 'FIRE', 65, 85, 'Sovrascrive senza pieta tutta la cronologia difensiva avversaria.'),
    ('a1111111-1111-4111-8111-000000000050', 'avvelenamento', 'Avvelenamento', 'NORMAL', 45, 100, 'Inietta codice malevolo che corrode le difese del bersaglio.'),
    ('a1111111-1111-4111-8111-000000000051', 'furto-dati', 'Furto dati', 'NORMAL', 55, 90, 'Esfiltra punti vitali sfruttando una query non sanitizzata.'),
    ('a1111111-1111-4111-8111-000000000052', 'film-piratati', 'Film piratati', 'ICE', 45, 100, 'Lancia un flusso istantaneo di file gelidi ad alta velocita.'),
    ('a1111111-1111-4111-8111-000000000053', 'sconti-incredibili', 'Sconti incredibili', 'ICE', 55, 90, 'Tempesta il bersaglio con notifiche glaciali a raffica.'),
    ('a1111111-1111-4111-8111-000000000054', 'grok', 'Grok', 'WATER', 50, 95, 'Risponde con un getto tagliente e imprevedibile.'),
    ('a1111111-1111-4111-8111-000000000055', 'marte', 'Marte', 'WATER', 65, 85, 'Lancia il bersaglio in orbita con una spinta oceanica propulsiva.'),
    ('a1111111-1111-4111-8111-000000000056', 'spam', 'Spam', 'EARTH', 40, 100, 'Inonda l''avversario con una valanga continua di messaggi.'),
    ('a1111111-1111-4111-8111-000000000057', 'slinguazza', 'Slinguazza', 'EARTH', 55, 90, 'Colpisce a sorpresa con una frustata fulminea e viscida.'),
    ('a1111111-1111-4111-8111-000000000058', 'imax', 'IMAX', 'FIRE', 55, 95, 'Avvolge il campo in un''esplosione spettacolare in grande formato.'),
    ('a1111111-1111-4111-8111-000000000059', 'bomba', 'Bomba', 'FIRE', 75, 85, 'Fa detonare l''intero carico nascosto in un boato infuocato.'),
    ('a1111111-1111-4111-8111-000000000060', 'reso', 'Reso', 'NORMAL', 65, 100, 'Rispedisce al mittente ogni attacco con puntualita implacabile.'),
    ('a1111111-1111-4111-8111-000000000061', 'ritiro', 'Ritiro', 'NORMAL', 40, 90, 'Consegna un pacco pesante con rapidita fulminea.'),
    ('a1111111-1111-4111-8111-000000000062', 'sassata', 'Sassata', 'ELECTRIC', 55, 95, 'Scaglia un macigno carico di elettricita statica.'),
    ('a1111111-1111-4111-8111-000000000063', 'rock-hard', 'Rock hard', 'ELECTRIC', 70, 85, 'Si scaglia come un meteorite elettrificato ad altissimo impatto.'),
    ('a1111111-1111-4111-8111-000000000064', 'non-fulmine', 'Non fulmine', 'NORMAL', 50, 100, 'Una scarica del tutto originale e legalmente distinta da qualsiasi fulmine.'),
    ('a1111111-1111-4111-8111-000000000065', 'no-copyright', 'No copyright', 'NORMAL', 60, 90, 'Un attacco completamente libero da diritti d''autore ma pieno di grinta.');

INSERT INTO monster_species (id, code, name, element_type, description, image_key, base_hp, base_attack, base_speed) VALUES
    ('51111111-1111-4111-8111-000000000001', 'rospo', 'Rospo', 'EARTH', 'Un anfibio paffuto dal germoglio vivace, sempre pronto a saltare nel fango.', 'species/rospo.png', 90, 22, 12),
    ('51111111-1111-4111-8111-000000000002', 'falena', 'Falena', 'GRASS', 'Una falena dorata e velocissima che danza verso la luce del sole.', 'species/falena.png', 85, 20, 30),
    ('51111111-1111-4111-8111-000000000003', 'polve', 'Polve', 'FIRE', 'Una volpe fulminea dallo sguardo vispo e dagli attacchi brucianti.', 'species/polve.png', 90, 20, 29),
    ('51111111-1111-4111-8111-000000000004', 'bianca', 'Bianca', 'NORMAL', 'Un soffice roditore candido tanto agile quanto imprevedibile in lotta.', 'species/bianca.png', 100, 20, 29),
    ('51111111-1111-4111-8111-000000000005', 'aguzz', 'Aguzz', 'EARTH', 'Un piccolo riccio dalla cresta di cristallo, tenero ma pungente.', 'species/aguzz.png', 80, 22, 25),
    ('51111111-1111-4111-8111-000000000006', 'gaviscon', 'Gaviscon', 'FIRE', 'Un colosso fiammeggiante dalla pancia rovente e dalla resistenza fuori scala.', 'species/gaviscon.png', 130, 27, 15),
    ('51111111-1111-4111-8111-000000000007', 'pipi', 'Pipi', 'ICE', 'Un pipistrello glaciale rapidissimo che pattuglia i cieli notturni.', 'species/pipi.png', 80, 20, 29),
    ('51111111-1111-4111-8111-000000000008', 'cornut', 'Cornut', 'EARTH', 'Una creatura muschiosa dotata di corna robuste e una carica poderosa.', 'species/cornut.png', 110, 28, 15),
    ('51111111-1111-4111-8111-000000000009', 'uciel', 'Uciel', 'NORMAL', 'Un uccellino azzurro instancabile dal canto potente e dalle ali veloci.', 'species/uciel.png', 85, 20, 30),
    ('51111111-1111-4111-8111-000000000010', 'tartar', 'Tartar', 'EARTH', 'Una tartaruga corazzata sormontata da un cristallo indistruttibile.', 'species/tartar.png', 140, 20, 12),
    ('51111111-1111-4111-8111-000000000011', 'fixatore', 'Fixatore', 'ELECTRIC', 'Un tecnico iperattivo armato di cacciavite, pronto a smontare qualsiasi cosa.', 'species/fixatore.png', 95, 25, 27),
    ('51111111-1111-4111-8111-000000000012', 'fresella', 'Fresella', 'ICE', 'Un ciclista fulmineo che sfreccia sull''arena lasciando una scia gelida.', 'species/fresella.png', 95, 25, 30),
    ('51111111-1111-4111-8111-000000000013', 'margosta', 'Margosta', 'WATER', 'Un crostaceo muscoloso appassionato di server rack e potenza pura.', 'species/margosta.png', 120, 30, 15),
    ('51111111-1111-4111-8111-000000000014', 'chemini', 'Chemini', 'ELECTRIC', 'Una stella brillante in camice da laboratorio sempre al lavoro su nuove formule.', 'species/chemini.png', 110, 29, 15),
    ('51111111-1111-4111-8111-000000000015', 'lunatico', 'Lunatico', 'NORMAL', 'Uno scrutatore stellare che genera sequenze senza fine dal suo telescopio.', 'species/lunatico.png', 93, 23, 18),
    ('51111111-1111-4111-8111-000000000016', 'pallino', 'Pallino', 'GRASS', 'Un maestoso gatto rosso con bandana e tracolla, tanto soffice quanto invincibile.', 'species/pallino.png', 140, 30, 30),
    ('51111111-1111-4111-8111-000000000017', 'baffo', 'Baffo', 'NORMAL', 'Un buffer ribelle che trabocca oltre ogni confine di memoria.', 'species/baffo.png', 100, 24, 12),
    ('51111111-1111-4111-8111-000000000018', 'qumcostaram', 'Qumcostaram', 'ELECTRIC', 'Una creatura vorace dalla fame insaziabile di banchi di memoria.', 'species/qumcostaram.png', 135, 28, 15),
    ('51111111-1111-4111-8111-000000000019', 'claudio-amodello', 'Claudio Amodello', 'WATER', 'Una stella arancione con occhiali e ambizioni da quotazione in borsa.', 'species/claudio-amodello.png', 139, 30, 24),
    ('51111111-1111-4111-8111-000000000020', 'dossier', 'Dossier', 'FIRE', 'Un server surriscaldato perennemente sull''orlo dell''errore 503.', 'species/dossier.png', 105, 23, 15),
    ('51111111-1111-4111-8111-000000000021', 'ucunflitt', 'Ucunflitt', 'FIRE', 'Due rami litigiosi fusi insieme che risolvono ogni disputa con la forza.', 'species/ucunflitt.png', 99, 29, 20),
    ('51111111-1111-4111-8111-000000000022', 'gluglu', 'Gluglu', 'NORMAL', 'Una tabella manipolata che inietta veleno in qualsiasi query.', 'species/gluglu.png', 135, 30, 17),
    ('51111111-1111-4111-8111-000000000023', 'grammo', 'Grammo', 'ICE', 'Un messaggero in volo su un aeroplanino velocissimo carico di offerte.', 'species/grammo.png', 100, 25, 28),
    ('51111111-1111-4111-8111-000000000024', 'uxxellaxo', 'Uxxellaxo', 'WATER', 'Un volatile fulmineo diretto verso lo spazio a colpi di post.', 'species/uxxellaxo.png', 80, 23, 30),
    ('51111111-1111-4111-8111-000000000025', 'greentheory', 'Greentheory', 'EARTH', 'Un''icona verde irrequieta accompagnata dal suo fedele camaleonte.', 'species/greentheory.png', 97, 23, 30),
    ('51111111-1111-4111-8111-000000000026', 'odisseo', 'Odisseo', 'FIRE', 'Un cavallo dorato dal carico esplosivo pronto a sorprendere tutti.', 'species/odisseo.png', 100, 26, 19),
    ('51111111-1111-4111-8111-000000000027', 'davide', 'Davide', 'NORMAL', 'Un corriere imperturbabile specializzato in ritiri e resi lampo.', 'species/davide.png', 87, 20, 30),
    ('51111111-1111-4111-8111-000000000028', 'rocco', 'Rocco', 'ELECTRIC', 'Un golem di roccia carica d''energia, solido come una montagna.', 'species/rocco.png', 125, 27, 12),
    ('51111111-1111-4111-8111-000000000029', 'picacciu', 'Picacciu', 'NORMAL', 'Un roditore giallo con bandana, completamente originale e libero da copyright.', 'species/picacciu.png', 90, 24, 25);

INSERT INTO species_abilities (species_id, ability_id, slot_order) VALUES
    -- 01 rospo (EARTH)
    ('51111111-1111-4111-8111-000000000001', 'a1111111-1111-4111-8111-000000000005', 1),
    ('51111111-1111-4111-8111-000000000001', 'a1111111-1111-4111-8111-000000000008', 2),
    ('51111111-1111-4111-8111-000000000001', 'a1111111-1111-4111-8111-000000000009', 3),
    -- 02 falena (GRASS)
    ('51111111-1111-4111-8111-000000000002', 'a1111111-1111-4111-8111-000000000003', 1),
    ('51111111-1111-4111-8111-000000000002', 'a1111111-1111-4111-8111-000000000010', 2),
    ('51111111-1111-4111-8111-000000000002', 'a1111111-1111-4111-8111-000000000011', 3),
    -- 03 polve (FIRE)
    ('51111111-1111-4111-8111-000000000003', 'a1111111-1111-4111-8111-000000000001', 1),
    ('51111111-1111-4111-8111-000000000003', 'a1111111-1111-4111-8111-000000000012', 2),
    ('51111111-1111-4111-8111-000000000003', 'a1111111-1111-4111-8111-000000000013', 3),
    -- 04 bianca (NORMAL)
    ('51111111-1111-4111-8111-000000000004', 'a1111111-1111-4111-8111-000000000007', 1),
    ('51111111-1111-4111-8111-000000000004', 'a1111111-1111-4111-8111-000000000014', 2),
    ('51111111-1111-4111-8111-000000000004', 'a1111111-1111-4111-8111-000000000015', 3),
    -- 05 aguzz (EARTH)
    ('51111111-1111-4111-8111-000000000005', 'a1111111-1111-4111-8111-000000000005', 1),
    ('51111111-1111-4111-8111-000000000005', 'a1111111-1111-4111-8111-000000000016', 2),
    ('51111111-1111-4111-8111-000000000005', 'a1111111-1111-4111-8111-000000000017', 3),
    -- 06 gaviscon (FIRE)
    ('51111111-1111-4111-8111-000000000006', 'a1111111-1111-4111-8111-000000000001', 1),
    ('51111111-1111-4111-8111-000000000006', 'a1111111-1111-4111-8111-000000000018', 2),
    ('51111111-1111-4111-8111-000000000006', 'a1111111-1111-4111-8111-000000000019', 3),
    -- 07 pipi (ICE)
    ('51111111-1111-4111-8111-000000000007', 'a1111111-1111-4111-8111-000000000006', 1),
    ('51111111-1111-4111-8111-000000000007', 'a1111111-1111-4111-8111-000000000020', 2),
    ('51111111-1111-4111-8111-000000000007', 'a1111111-1111-4111-8111-000000000021', 3),
    -- 08 cornut (EARTH)
    ('51111111-1111-4111-8111-000000000008', 'a1111111-1111-4111-8111-000000000005', 1),
    ('51111111-1111-4111-8111-000000000008', 'a1111111-1111-4111-8111-000000000022', 2),
    ('51111111-1111-4111-8111-000000000008', 'a1111111-1111-4111-8111-000000000023', 3),
    -- 09 uciel (NORMAL)
    ('51111111-1111-4111-8111-000000000009', 'a1111111-1111-4111-8111-000000000007', 1),
    ('51111111-1111-4111-8111-000000000009', 'a1111111-1111-4111-8111-000000000024', 2),
    ('51111111-1111-4111-8111-000000000009', 'a1111111-1111-4111-8111-000000000025', 3),
    -- 10 tartar (EARTH)
    ('51111111-1111-4111-8111-000000000010', 'a1111111-1111-4111-8111-000000000005', 1),
    ('51111111-1111-4111-8111-000000000010', 'a1111111-1111-4111-8111-000000000026', 2),
    ('51111111-1111-4111-8111-000000000010', 'a1111111-1111-4111-8111-000000000027', 3),
    -- 11 fixatore (ELECTRIC)
    ('51111111-1111-4111-8111-000000000011', 'a1111111-1111-4111-8111-000000000004', 1),
    ('51111111-1111-4111-8111-000000000011', 'a1111111-1111-4111-8111-000000000028', 2),
    ('51111111-1111-4111-8111-000000000011', 'a1111111-1111-4111-8111-000000000029', 3),
    -- 12 fresella (ICE)
    ('51111111-1111-4111-8111-000000000012', 'a1111111-1111-4111-8111-000000000006', 1),
    ('51111111-1111-4111-8111-000000000012', 'a1111111-1111-4111-8111-000000000030', 2),
    ('51111111-1111-4111-8111-000000000012', 'a1111111-1111-4111-8111-000000000031', 3),
    -- 13 margosta (WATER)
    ('51111111-1111-4111-8111-000000000013', 'a1111111-1111-4111-8111-000000000002', 1),
    ('51111111-1111-4111-8111-000000000013', 'a1111111-1111-4111-8111-000000000032', 2),
    ('51111111-1111-4111-8111-000000000013', 'a1111111-1111-4111-8111-000000000033', 3),
    -- 14 chemini (ELECTRIC)
    ('51111111-1111-4111-8111-000000000014', 'a1111111-1111-4111-8111-000000000004', 1),
    ('51111111-1111-4111-8111-000000000014', 'a1111111-1111-4111-8111-000000000034', 2),
    ('51111111-1111-4111-8111-000000000014', 'a1111111-1111-4111-8111-000000000035', 3),
    -- 15 lunatico (NORMAL)
    ('51111111-1111-4111-8111-000000000015', 'a1111111-1111-4111-8111-000000000007', 1),
    ('51111111-1111-4111-8111-000000000015', 'a1111111-1111-4111-8111-000000000036', 2),
    ('51111111-1111-4111-8111-000000000015', 'a1111111-1111-4111-8111-000000000037', 3),
    -- 16 pallino (GRASS)
    ('51111111-1111-4111-8111-000000000016', 'a1111111-1111-4111-8111-000000000003', 1),
    ('51111111-1111-4111-8111-000000000016', 'a1111111-1111-4111-8111-000000000038', 2),
    ('51111111-1111-4111-8111-000000000016', 'a1111111-1111-4111-8111-000000000039', 3),
    -- 17 baffo (NORMAL)
    ('51111111-1111-4111-8111-000000000017', 'a1111111-1111-4111-8111-000000000007', 1),
    ('51111111-1111-4111-8111-000000000017', 'a1111111-1111-4111-8111-000000000040', 2),
    ('51111111-1111-4111-8111-000000000017', 'a1111111-1111-4111-8111-000000000041', 3),
    -- 18 qumcostaram (ELECTRIC)
    ('51111111-1111-4111-8111-000000000018', 'a1111111-1111-4111-8111-000000000004', 1),
    ('51111111-1111-4111-8111-000000000018', 'a1111111-1111-4111-8111-000000000042', 2),
    ('51111111-1111-4111-8111-000000000018', 'a1111111-1111-4111-8111-000000000043', 3),
    -- 19 claudio-amodello (WATER)
    ('51111111-1111-4111-8111-000000000019', 'a1111111-1111-4111-8111-000000000002', 1),
    ('51111111-1111-4111-8111-000000000019', 'a1111111-1111-4111-8111-000000000044', 2),
    ('51111111-1111-4111-8111-000000000019', 'a1111111-1111-4111-8111-000000000045', 3),
    -- 20 dossier (FIRE)
    ('51111111-1111-4111-8111-000000000020', 'a1111111-1111-4111-8111-000000000001', 1),
    ('51111111-1111-4111-8111-000000000020', 'a1111111-1111-4111-8111-000000000046', 2),
    ('51111111-1111-4111-8111-000000000020', 'a1111111-1111-4111-8111-000000000047', 3),
    -- 21 ucunflitt (FIRE)
    ('51111111-1111-4111-8111-000000000021', 'a1111111-1111-4111-8111-000000000001', 1),
    ('51111111-1111-4111-8111-000000000021', 'a1111111-1111-4111-8111-000000000048', 2),
    ('51111111-1111-4111-8111-000000000021', 'a1111111-1111-4111-8111-000000000049', 3),
    -- 22 gluglu (NORMAL)
    ('51111111-1111-4111-8111-000000000022', 'a1111111-1111-4111-8111-000000000007', 1),
    ('51111111-1111-4111-8111-000000000022', 'a1111111-1111-4111-8111-000000000050', 2),
    ('51111111-1111-4111-8111-000000000022', 'a1111111-1111-4111-8111-000000000051', 3),
    -- 23 grammo (ICE)
    ('51111111-1111-4111-8111-000000000023', 'a1111111-1111-4111-8111-000000000006', 1),
    ('51111111-1111-4111-8111-000000000023', 'a1111111-1111-4111-8111-000000000052', 2),
    ('51111111-1111-4111-8111-000000000023', 'a1111111-1111-4111-8111-000000000053', 3),
    -- 24 uxxellaxo (WATER)
    ('51111111-1111-4111-8111-000000000024', 'a1111111-1111-4111-8111-000000000002', 1),
    ('51111111-1111-4111-8111-000000000024', 'a1111111-1111-4111-8111-000000000054', 2),
    ('51111111-1111-4111-8111-000000000024', 'a1111111-1111-4111-8111-000000000055', 3),
    -- 25 greentheory (EARTH)
    ('51111111-1111-4111-8111-000000000025', 'a1111111-1111-4111-8111-000000000005', 1),
    ('51111111-1111-4111-8111-000000000025', 'a1111111-1111-4111-8111-000000000056', 2),
    ('51111111-1111-4111-8111-000000000025', 'a1111111-1111-4111-8111-000000000057', 3),
    -- 26 odisseo (FIRE)
    ('51111111-1111-4111-8111-000000000026', 'a1111111-1111-4111-8111-000000000001', 1),
    ('51111111-1111-4111-8111-000000000026', 'a1111111-1111-4111-8111-000000000058', 2),
    ('51111111-1111-4111-8111-000000000026', 'a1111111-1111-4111-8111-000000000059', 3),
    -- 27 davide (NORMAL)
    ('51111111-1111-4111-8111-000000000027', 'a1111111-1111-4111-8111-000000000007', 1),
    ('51111111-1111-4111-8111-000000000027', 'a1111111-1111-4111-8111-000000000060', 2),
    ('51111111-1111-4111-8111-000000000027', 'a1111111-1111-4111-8111-000000000061', 3),
    -- 28 rocco (ELECTRIC)
    ('51111111-1111-4111-8111-000000000028', 'a1111111-1111-4111-8111-000000000004', 1),
    ('51111111-1111-4111-8111-000000000028', 'a1111111-1111-4111-8111-000000000062', 2),
    ('51111111-1111-4111-8111-000000000028', 'a1111111-1111-4111-8111-000000000063', 3),
    -- 29 picacciu (NORMAL)
    ('51111111-1111-4111-8111-000000000029', 'a1111111-1111-4111-8111-000000000007', 1),
    ('51111111-1111-4111-8111-000000000029', 'a1111111-1111-4111-8111-000000000064', 2),
    ('51111111-1111-4111-8111-000000000029', 'a1111111-1111-4111-8111-000000000065', 3);
