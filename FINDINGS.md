# FINDINGS — Audit di fedeltà e roadmap

Audit del progetto rispetto a `TRANSCRIPT-01-rebuilding-pokemon-with-oop.md` e
`TRANSCRIPT-02-accidentally-used-design-patterns.md`, con stato del codice, scelte
architetturali, limiti noti e storico delle fasi completate (Fase 1–5 e Fase 6 in corso).

Il progetto è **fedele nell'architettura e nei contratti DSL**. Tutte le primitive della
lavagna e dei due video (`TRANSCRIPT-01` e `TRANSCRIPT-02`) sono implementate, collegate
nei registry (`MoveRegistry`, `AbilityRegistry`) e raggiungibili da almeno una specie
giocabile in `src/main/resources/data/pokemon.json` (con `struggle` come fallback automatico a PP esauriti).
Roster, type chart, status mutuamente esclusivi, abilità, meteo, PP, catalogo JSON e battle loop 1v1/2v2
sono aggiunte dichiarate del gioco attorno al DSL.

## JDK 27 & ambiente GitHub Codespaces

Il progetto gira su Java 27 con `com.google.code.gson:gson` (`2.11.0`) come unica dipendenza runtime (più `java.net.http.HttpClient` integrato nel JDK 27 per `--sync-pokeapi`), impacchettata nel JAR eseguibile tramite `maven-shade-plugin`.

- `pom.xml`: `<maven.compiler.release>27</maven.compiler.release>`, `com.google.code.gson:gson` (`2.11.0`) come unica dipendenza runtime, JUnit 5 (`5.14.2`) in scope `test`, `maven-shade-plugin` (`3.6.0`) con `Main-Class: com.pokemon.Main` e `createDependencyReducedPom=false`.
- `CONTEXT.md` e `AGENTS.md`: allineati a Java 27 e ai comandi bash per GitHub Codespaces.
- `mvn test` (26 classi JUnit 5, 227 test) e `mvn -q clean package`: passano con 0 errori e 0 fallimenti (`major version: 71`), 100% offline.
- Supporto CLI per `--seed <long>` (`--seed=<long>`) per battaglie 1v1 e 2v2 riproducibili e per `--sync-pokeapi` (con cache locale su disco `.pokeapi-cache/`) per rigenerare lo snapshot JSON.

**Nota operativa (bash / GitHub Codespaces):** se `java` sul `PATH` è una JRE precedente a 27, eseguire il JAR con il JDK usato da Maven:

```bash
"$JAVA_HOME/bin/java" -jar target/PokemonOOP-1.0-SNAPSHOT.jar
```

## Fedeltà al video 1

### Cosa è fedele (e completo in HEAD)

- **6 interfacce core (`com.pokemon.api`):** `IMove` (con `default int priority()`), `IAttempt`, `IEffect`, `ICondition<T>`, `INumber`, `ITarget`.
- **Mosse e decoratori (`com.pokemon.moves`):** `Move(name, element, attempt[, priority])`, `WithApplicability(ICondition<Battler>, IMove)`, e `WithPrecondition(ICondition<Battle>, IMove)` con overload a 3 argomenti `WithPrecondition(ICondition<Battle>, IMove, String failureMessage)`.
- **Tentativi (`com.pokemon.attempts`):** `Attempt` con costruttori a 5 argomenti, 3 argomenti (`onMiss`/`after` -> `NoEffect`) e overload ad accuratezza di default `Probability(1.0)` a 2 e 4 argomenti, più `Attempt.guaranteed(...)` per mosse ad accuratezza `null` (`AlwaysHit.INSTANCE`, nessun tiro RNG). Le accuratezze fisse `Probability(double)` sono scalate dalle fasi ACC/EVA in `Attempt` e `Combo`, mentre `Probability(INumber)` (es. `guillotine`) e `AlwaysHit` ignorano le fasi. `Cascade` con costruttori varargs/lista e factory indicizzata `Cascade(int maxHits, IntFunction<IAttempt>)` (si ferma su miss o faint del difensore); `Combo` (un solo tiro di accuratezza scalato, conteggio da `INumber`, effetto e animazione ripetuti per ogni hit applicato).
- **Effetti (`com.pokemon.effects`):** `Sequence`, `ConditionalEffect`, `NoEffect` (`NoEffect.INSTANCE`), `FormulaDamage` (con `MoveCategory.PHYSICAL`/`SPECIAL`, `critRate` Gen VI+, guardia contro `MoveCategory.STATUS` e lettura delle statistiche effettive crit-aware), `DirectDamage`, `CrashDamage`, `RecoilDamage`, `Drain`, `RestoreHP`, `Faint`, `OHKO`, `SetHP`, `StatStageChange` (7 statistiche, stage `[-6, +6]`), `Paralysis`, `Burn`, `Freeze`, `Poison`, `BadlyPoison`, `Sleep`, `SetWeather`, `Flinch`, `ForceSwitch`.
- **Condizioni (`com.pokemon.conditions`):** `For`, `And`, `Or`, `Not`, `ConditionalCondition` (risolve rami annidati via `resolve`), `AlwaysHit` (`AlwaysHit.INSTANCE` per mosse ad accuratezza `null`), `Probability` (costante con `isFixedChance()`/`getBaseChance()`/`checkScaled(Battle, double)` e dinamica `Probability(INumber)` clamped in `[0.0, 1.0]`), `HasElement`, `HasMajorStatus`, `IsParalyzed`, `IsBurned`, `IsAsleep`, `IsFrozen`, `IsPoisoned`, `IsBadlyPoisoned`, `Leq`, `Geq`, `HasWeather` (default su meteo effettivo, `HasWeather.raw(Weather)` per meteo grezzo), `HasBenchPokemon`, `HasPP`, `HasLastDamageCategory`.
- **Numeri (`com.pokemon.numbers`):** `Exactly`, `Between` (intervallo chiuso `[min, max]`), `Weighted`, `Sum`, `Product`, `Quotient`, `Max`, `ConditionalNumber`, `CurrentHP`, `MaxHP`, `Level`, `LastDamageDealt`.
- **Target (`com.pokemon.targets`):** `Attacker`, `Defender`.
- **Abilità (`com.pokemon.abilities`):** `Ability` hook bundle immutabile (`slug`, `shortEffect`, `onEntry`, `blocksOhko`, `survivesLethalHit`, `isActive`/`isPassive`, `Ability.NEVER`, `Ability.active(...)`, `Ability.passive(...)`, `Ability.NONE` con `NoEffect.INSTANCE`) collegato in `AbilityRegistry`, `BattleEngine`, `OHKO`, `FormulaDamage` e `DirectDamage`.
- **Mosse dei video e catalogo completo (`MoveRegistry` + `MoveCompiler`, 920 mosse catalogate):** tutte le **47 override curate** (le 38 mosse di Fase 4 in slug kebab-case — `tackle`, `triple-kick`, `fury-attack`, `thunder-wave`, `body-slam`, `jump-kick`, `pain-split`, `self-destruct`, `counter`, `psywave`, `endeavor`, `guillotine`, `brine`, `venoshock`, `sunny-day`, `solar-beam`, `roar`, `struggle`, ecc. — più `rain-dance`, `sandstorm`, `hail`, `snowscape` e le 5 mosse meteo di `#56`: `blizzard`, `hurricane`, `morning-sun`, `synthesis`, `moonlight`), compilazione DSL esatta per le restanti mosse `COMPILED` (**327 mosse giocabili totali**), e fallback inerte `Attempt(NoEffect.INSTANCE)` per le mosse `UNSUPPORTED`.

### Scostamenti e stato della remediation Fase 1

| # | Scostamento | Tipo | Dettaglio |
|---|---|---|---|
| 1 | Ordine dei decoratori invertito in Thunder Wave e Will-O-Wisp | Corretto in Fase 1 (`#10`) | `WithApplicability` è ora **fuori** e `WithPrecondition` dentro; l'applicabilità prevale quando entrambe falliscono. |
| 2 | Nomi delle mosse decorate nel menu | Corretto in Fase 1 (`#10`) | Il menu percorre la catena nota dei decoratori e mostra il nome della `Move` interna. |
| 3 | Manca `"X used Y!"` quando fallisce precondizione/applicabilità | Corretto in Fase 1 (`#10`) | `BattleEngine` stampa la riga prima di ogni esecuzione, anche per un rifiuto del decoratore. |
| 4 | Jump Kick non usa `CrashDamage` | Corretto in Fase 1 (`#10`) | Jump Kick usa l'effetto distinto e il messaggio di crash, con autodanno pari a metà degli HP massimi. |
| 5 | Body Slam ha accuratezza 85% | Corretto in Fase 1 (`#10`) | Body Slam usa accuratezza 100%, potenza 85 e un controllo separato di paralisi al 30%. |
| 6 | `Combo`: animazione una volta e conteggio sbagliato | Corretto in Fase 1 (`#10`) | L'animazione precede ogni hit applicato e il conteggio finale riferisce gli hit applicati. |
| 7 | `Leq`/`Geq` non erano collegati a mosse registrate | Risolto in Fase 2/4 (`#23`, `#28`, `#29`) | `Leq` e `Geq` accettano due `INumber` o una soglia scalare e sono usati da `counter`, `guillotine`, `brine` ed `endeavor`. |
| 8 | `Random` non era nel contesto di battaglia | Risolto in Fase 2 (`#16`) | `Battle` possiede un unico `java.util.Random` seedabile (`--seed <long>` in `Main`); nessuna chiamata a `Math.random()`. |

Nota su Body Slam: il transcript a un certo punto dice "80%" per la paralisi, ma è un lapsus; il valore coerente con il resto della spiegazione è 30%, ed è quello che il codice usa.

## Fedeltà al video 2

| Pattern | Dove | Verdetto |
|---|---|---|
| **Strategy** | `INumber` in `FormulaDamage`, `IEffect` in `Attempt`, `ICondition` per accuratezza/applicabilità | Corretto. Famiglie di algoritmi intercambiabili. |
| **Composite** | `Sum`/`Product`/`Quotient`/`Max`/`ConditionalNumber`, `Sequence`/`ConditionalEffect`, `And`/`Or`/`Not`, `Cascade`/`Combo` | Corretto. Il composto implementa la stessa interfaccia della foglia. |
| **Decorator** | `WithPrecondition`, `WithApplicability` | Corretto: stessa interfaccia, un solo componente avvolto, ordine corretto (`WithApplicability` fuori, `WithPrecondition` dentro). |
| **Command** | `IMove` comando, `Battle` receiver, `Battler` tiene le mosse, `BattleEngine` chiama `execute` | Corretto, con una sfumatura: il video identifica l'invoker nel `Battler`; qui il ruolo è diviso tra `Battler` (tiene) e `BattleEngine` (invoca). |
| **Null Object** | `NoEffect` (`NoEffect.INSTANCE`) come default di `onMiss`/`after`/`onFail`/abilità passive/`UNSUPPORTED`, `AlwaysHit.INSTANCE` come condizione di accuratezza garantita, più `Ability.NONE`, `Ability.NEVER`, `MajorStatus.NONE`, `Weather.NONE` | Corretto. Gli slot non sono mai `null`. |

## Stato del progetto

### Funziona (verificato)

- Caricamento offline in millisecondi di **1.025 Pokémon Form** da `src/main/resources/data/pokemon.json`, **920 mosse** (327 giocabili tra cui le 47 override curate e mosse compilate, più fallback inerti `UNSUPPORTED`) da `moves.json` / `MoveRegistry` / `MoveCompiler` e **315 abilità** da `abilities.json` (slug kebab-case): tutte le **37 mosse Fase 4 non-`struggle`** restano assegnate ad almeno una specie nel catalogo (`PokemonLoaderTest`, `FullCatalogIntegrityTest`, `CatalogTest`, `MoveCompilerTest`, `MoveRegistryTest`).
- Caricamento completo di `abilities.json` in `AbilityRegistry`: tutte le **315 abilità** catalogate sono risolvibili via `AbilityRegistry.get(...)` (**3 Active Ability** con hook dichiarativi `sturdy`/`intimidate`/`drizzle` + **312 Passive Catalog Ability** con `NoEffect.INSTANCE`, `Ability.NEVER` e `shortEffect` autentico; `AbilityTest`, `AbilityRegistryTest`, `CatalogTest`).
- Workflow `--sync-pokeapi` con `PokeApiClient`, `PokeApiDiskCache` (`.pokeapi-cache/` in `.gitignore`), `PokeApiNormalizer`, `PokeApiSyncService`, `PokeApiTransport` (seam offline per test) e `curated-overrides.json` sync-time (`PokeApiClientTest`, `PokeApiSyncTest`).
- Selezione CLI scalabile su 1.000+ specie tramite `RosterSelector` (`Main`): quick-list dei 16 starter `[1-16]`, lookup `#<dex>`, ricerca esatta/sottostringa con disambiguazione, paginazione `page <n>` (20 voci per pagina) e scelta `random` deterministica in battaglie 1v1 e 2v2 (`RosterSelectorTest`).
- Suite JUnit 5 attiva: **26 classi di test, 227 test verdi** (`mvn test`, 100% offline).
- PP autentici da catalogo su `Battler` (max/current; legacy `DEFAULT_MAX_PP = 2`), display `(corrente/max)` nel menu, spesa di 1 PP per mossa eseguita, rifiuto delle mosse a 0 PP e `struggle` automatico (50 potenza fisica, recoil 1/4 degli HP max) quando tutte le slot sono esaurite (`PowerPointsTest`).
- Modalità 1v1 e 2v2, scelta di 1–2 Pokémon per lato, switch volontario risolto prima delle mosse, `ForceSwitch` / `roar`, sostituzione forzata al faint (prompt per il giocatore, automatica per la CPU) e vittoria solo a party esaurita (`PartySwitchTest`).
- `Weather` persistente multi-round con **regole canoniche Gen IX (`#56`)**: `Weather` (`NONE`, `SUN`, `RAIN`, `SANDSTORM`, `SNOW`; `HAIL` ritirato), durata di 5 turni con scadenza e messaggio canonico, guardia ridondante `But it failed!` senza reset del contatore, `Cloud Nine`/`Air Lock` via `Battle.getEffectiveWeather()` (timer comunque decrementato), chip sabbia 1/16 e Rock Sp. Def 1.5x, Snow senza chip e Ice Def 1.5x, scaling Sun/Rain 1.5x/0.5x, `Blizzard` 100% in Snow, `Thunder`/`Hurricane` 100% in Rain / 50% in Sun, `Morning Sun`/`Synthesis`/`Moonlight` 2/3–1/2–1/4, `Solar Beam` 120 in Sun / 60 altrove (`WeatherTest` 25 test, `AbilityTest`, `MoveCompilerTest`).
- Ordine per priorità mossa + Speed effettiva (stage `SPEED` e dimezzamento da paralisi) con tie-break deterministico seedato, scaling statistiche al Livello 50, split Fisico/Speciale con statistiche effettive (ATK/DEF/SPA/SPD), 7 stat stage `[-6, +6]` (ATK/DEF/SPA/SPD/SPE/ACC/EVA) con moltiplicatori canonici e reset allo switch, accuratezza scalata da ACC/EVA e mosse garantite `AlwaysHit`, status mutuamente esclusivi e danno residuo a fine round (`TurnOrderTest`, `MajorStatusTest`, `ResidualDamageTest`, `FormulaDamageCategoryTest`, `StatStageTest`, `Fase2SimulationTest`).

### Bug storici risolti vs limiti noti

1. **Bug del gioco aggiunto (1–9 delle prime versioni): TUTTI RISOLTI in Fase 2 (`#16`–`#23`):**
   - Sonno finito a 1–3 turni con risveglio (`#19`), danno residuo una volta per round anche su turno saltato (`#21`), status mutuamente esclusivi (`#19`), Toxic con contatore crescente `1/16 -> 2/16 -> 3/16...` (`#21`), `spAttack`/`spDefense` attivi via `MoveCategory` (`#18`), guardie di cura su `Drain` e `RestoreHP` (`#22`), `Between` inclusivo e seedato (`#16`), `MoveRegistry.get` con `IllegalArgumentException` su chiave sconosciuta (`#22`), e zero codice morto (`#10`, `#20`, `#23`).
2. **Limiti noti intenzionali post-Fase 5 (`#26`–`#49`):**
   - La CPU non effettua switch volontari e le taglie oltre 2v2 restano fuori scope (`#32`).
   - Tutti i Pokémon in `src/main/resources/data/pokemon.json` sono a Livello 50: i rami `< Lv` e scaling `> 30%` di `guillotine` (`#29`) sono coperti in JUnit ma non raggiungibili dal roster del catalogo.
   - `Weather` (`#31`, completato in `#56`) usa una durata fissa di 5 turni per ogni condizione (nessun oggetto tenuto che la estenda); tutti e quattro gli stati meteo hanno attivatori (`sunny-day`, `rain-dance`/`drizzle`, `sandstorm`, `hail`/`snowscape`) e il meteo viene sospeso da `Cloud Nine`/`Air Lock`.
   - Forme meccaniche alternative (`id >= 10001`), status volatili, terreni/Trick Room, hazard/schermi e mosse `unique` non curate sono rimandati a una mappa Wayfinder dedicata post-Fase 5 (ADR-0002 / ADR-0003); i 7 stat stage `[-6, +6]` sono implementati in `#54`, critical hit/flinch in `#55` e le regole meteo canoniche in `#56`. Le mosse `UNSUPPORTED` compilano a `Attempt(NoEffect.INSTANCE)` e vengono filtrate fuori dai loadout da `--sync-pokeapi` salvo specie con 0 mosse giocabili.

## Struttura del progetto

La struttura dei package è pulita e priva di `switch` o `instanceof` sul nome di mosse o abilità: `api` espone le sei interfacce; `abilities`, `moves`, `attempts`, `effects`, `conditions`, `numbers`, `targets` contengono le implementazioni per ruolo; `battle` gestisce lo stato (`Battle`, `Party`, `Battler`, `Stat`, `TurnOrder`, `Element`, `MajorStatus`, `Weather`); `data` gestisce il catalogo JSON (`Catalog`, `PokemonEntry`, `MoveEntry`, `AbilityEntry`, `MoveMeta`, `StatChange`, `BaseStats`, `PokemonLoader`, `TypeChart`), il compilatore ibrido e i registry (`CompilationStatus`, `CompiledMove`, `MoveCompiler`, `MoveRegistry`, `AbilityRegistry`), e la sincronizzazione PokéAPI (`PokeApiTransport`, `PokeApiDiskCache`, `PokeApiClient`, `PokeApiNormalizer`, `PokeApiSyncService`); `Main`, `RosterSelector` e `BattleEngine` governano l'applicazione terminale.

Note architetturali per eventuali estensioni future:

- **`Battle` come contesto mutabile di turno** (`lastAttemptHit`, `lastDamageDealt`, `currentMoveElement`, `weather`): mantiene i combinatori disaccoppiati; va preservato evitando accoppiamenti diretti alla UI.
- **Catalogo JSON offline & `--sync-pokeapi` (`#40`–`#48`):** `src/main/resources/data/{pokemon,moves,abilities}.json` è l'unico Snapshot offline (`pokemon.csv` ritirato definitivamente in `#44`), con 1.025 Pokémon Form, 920 mosse (327 giocabili via Hybrid DSL Move Compiler), 315 abilità (3 Active + 312 Passive Catalog Ability), slug kebab-case e PP autentici. Lo snapshot è rigenerabile tramite `--sync-pokeapi` con cache su disco `.pokeapi-cache/` e `curated-overrides.json` sync-time.

## Storico delle fasi completate

### Fase 1 — Fedeltà al video 1 (completata, `#10`–`#14`)

- Invertiti i decoratori in `ThunderWave` e `WillOWisp` (`WithApplicability` esterno, `WithPrecondition` interno).
- Srotolamento dei decoratori nel menu (`BattleEngine.moveName`) e stampa di `"<attacker> used <move>!"` prima di ogni esecuzione.
- Introdotto `CrashDamage` per `JumpKick` (autodanno 50% max HP su miss).
- `BodySlam` aggiornato a accuratezza 100%, potenza 85 e paralisi al 30%.
- `Combo` aggiornato con animazione per ogni hit applicato e conteggio degli hit effettivi (anche su KO anticipato, verificato in `Fase1EdgeCaseTest`).

### Fase 2 — Regole di gioco e completezza video DSL (completata, `#16`–`#24`)

- Randomizer seedabile in `Battle` e flag CLI `--seed <long>` (`BattleRandomDeterminismTest`).
- Scaling delle statistiche al Livello 50 (`PokemonLoaderTest`) e split Fisico/Speciale via `MoveCategory` (`FormulaDamageCategoryTest`).
- Status maggiori mutuamente esclusivi (`MajorStatus`), sonno 1–3 turni con risveglio (`MajorStatusTest`), danno residuo a fine round e rampa Toxic `1/16, 2/16, 3/16...` (`ResidualDamageTest`).
- Guardie di cura su `Drain` e `RestoreHP` (`HealingEdgeCaseTest`) e validazione esplicita `IllegalArgumentException` in `MoveRegistry.get` (`MoveRegistryTest`).
- Collegamento di tutte le primitive video residue (`SetHP`, `PainSplit`, `SelfDestruct`, `Counter`, `Psywave`, `Endeavor`, `Leq`, `Geq`, `Between`, `Faint`, `LastDamageDealt`) e simulazione multi-turno (`VideoDslMovesTest`, `Fase2SimulationTest`).

### Fase 3 — Documentazione e verifica post-Fase 2 (completata, `#14`, `#24`)

- Allineamento di `CONTEXT.md` e `FINDINGS.md` ai contratti di Fase 1 e Fase 2.

### Fase 4 — Complete Video DSL & Expanded Battle Mechanics (completata, map `#25`, `#26`–`#38`)

- **`#26`:** `MoveRegistry.keys()` e copertura completa di tutte le 37 mosse non-`struggle` nel roster dei 16 starter (38 totali con `struggle`), inclusi `pain-split`, `self-destruct`, `counter`, `psywave`, `endeavor` e `cross-chop`.
- **`#27`:** Overload di `Attempt` con accuratezza di default `1.0` a 2 e 4 argomenti e semplificazione di `MoveRegistry`.
- **`#28`:** `Max` e `ConditionalNumber` collegati a `psywave` e `brine` (`Dewgong`).
- **`#29`:** `Probability(INumber)` con clamp `[0.0, 1.0]` e `guillotine` con precondizione `Geq(Level(ATK), Level(DEF))` e accuratezza scalata `(AtkLv - DefLv + 30) / 100`.
- **`#30`:** Copertura completa di `Or` (incluso short-circuit) e dei 6 predicati `Is*` (`IsParalyzed`, `IsBurned`, `IsAsleep`, `IsFrozen`, `IsPoisoned`, `IsBadlyPoisoned`) in `StatusConditionsTest`; `venoshock` (`65 -> 130` su avvelenati) su `Muk`.
- **`#31`:** `Weather` (`NONE`, `SUN`, `RAIN`, `SANDSTORM`, `HAIL`; `HAIL` ritirato in `#56` a favore di `SNOW`), `HasWeather`, `SetWeather`, persistenza multi-round in `BattleEngine`, `sunny-day` e `solar-beam` su `Ninetales` (`WeatherTest`).
- **`#32`:** `Party` (attivo + panchina), `Battle` con una `Party` per lato, switch volontario prima delle mosse, sostituzione forzata al faint, fine battaglia solo a party esaurita e selezione 1v1/2v2 in `Main` (`PartySwitchTest`).
- **`#33`:** `HasBenchPokemon(ITarget)`, `ForceSwitch(ITarget)`, `Battle.getParty(ITarget)` / `switchTarget(ITarget, int)`, annullamento della seconda azione se il difensore è forzato fuori, e `roar` (priorità `-6`) su `Onix` (`PartySwitchTest`).
- **`#34`:** PP per slot su `Battler` (`DEFAULT_MAX_PP = 2`), `HasPP(ITarget, slot)`, display `(corrente/max)`, rifiuto a 0 PP e fallback automatico a `struggle` (`PowerPointsTest`).
- **`#35` & `#36`:** Contratto (`docs/adr/0001-declarative-hook-bundle-abilities.md` / `docs/wayfinder/WAYFINDER-MAP-4.md`) e implementazione di `Ability` (`onEntry`, `blocksOhko`, `survivesLethalHit`, `Ability.NONE`), `AbilityRegistry` (`sturdy` su `Onix`, `intimidate` su `Pidgeot`, `drizzle` su `Lapras`) e 4 trigger `onEntry` in `BattleEngine` ordinati per Speed (`AbilityTest`).
- **`#37`:** `Cascade(int maxHits, IntFunction<IAttempt>)` con arresto su miss o faint del difensore e `triple-kick` autentico a potenza crescente `10/20/30` su `Machop` (`VideoDslMovesTest`).
- **`#38`:** Sincronizzazione finale di `AGENTS.md`, `CONTEXT.md` e `FINDINGS.md` con `HEAD` (16 classi di test JUnit 5, 107 test verdi).

### Fase 5 — JSON Catalog & PokéAPI Integration (completata, map `#39`, `#40`–`#49`)

- **`#40`:** Audit primario dei payload PokéAPI v2 (`pokemon`, `pokemon-species`, `move`, `ability`) e confronto REST live vs. `PokeAPI/api-data` registrato in `docs/research/pokeapi-v2-payload-audit.md`.
- **`#41`:** Aggiunta `com.google.code.gson:gson` (`2.11.0`) come unica dipendenza runtime in `pom.xml` e configurato `maven-shade-plugin` (`3.6.0`, `Main-Class: com.pokemon.Main`, `createDependencyReducedPom=false`) per costruire un uber-JAR eseguibile autonomo.
- **`#42`:** Definiti gli schemi JSON normalizzati (`pokemon.json`, `moves.json`, `abilities.json`), l'identità Species-vs-Form (`formSlug`), gli slug kebab-case con campi JSON `camelCase`, il confine Snapshot offline vs. Cache `--sync-pokeapi`, `curated-overrides.json` sync-time e il ritiro permanente di `pokemon.csv` in `docs/adr/0002-normalized-json-catalog-and-identity.md` e nel `GLOSSARY.md` di root.
- **`#43`:** Chiuso il contratto del Hybrid DSL Move Compiler in `docs/adr/0003-hybrid-dsl-move-compiler.md` e aggiornato `GLOSSARY.md`: classificazione rigorosa a 3 stati (`CURATED`, `COMPILED`, `UNSUPPORTED`, senza compilazione degradata) con 42 override curate (38 mosse Fase 4 + `rain-dance`, `sandstorm`, `hail`, `snowscape`) e fallback inerte `Attempt(NoEffect.INSTANCE)`.
- **`#44`:** Implementato `Catalog` (Gson loader, validazione schema/referenze/duplicati, lookup per `formSlug`/`speciesSlug`/`speciesId`/`displayName`), `MoveCategory.STATUS` (con guardia in `FormulaDamage`), migrati i 16 starter, 38 mosse e 15 abilità in `src/main/resources/data/*.json`, chiavi `MoveRegistry`/`AbilityRegistry` in kebab-case, PP autentici e Passive Ability fallback, ed eliminato definitivamente `src/main/resources/pokemon.csv` (17 classi JUnit 5, 115 test verdi).
- **`#45`:** Estesi `NoEffect` (`NoEffect.INSTANCE`), `Ability` (metadati `slug`/`shortEffect`, `Ability.NEVER`, `Ability.active(...)`/`passive(...)`, `isActive`/`isPassive`), `Catalog` (`loadAbilitiesFromClasspath`/`loadAbilities`) e `AbilityRegistry` (caricamento completo di `abilities.json`, binding degli hook dichiarativi di `sturdy`/`intimidate`/`drizzle`, fallback Passive Catalog Ability per tutte le altre chiavi valide, `activeKeys()` e `loadCatalog(...)`), coperti da `AbilityRegistryTest` (18 classi JUnit 5, 135 test verdi).
- **`#46`:** Implementato il compilatore ibrido load-time (`CompilationStatus`, `CompiledMove`, `MoveCompiler`) e collegato in `MoveRegistry` (`getCompiled`, `curatedKeys`, `curatedOverrides`, `loadCatalog`), `Catalog` (`loadMovesFromClasspath`, `loadMoves`) e `PokemonLoader` con copertura JUnit 5 in `MoveCompilerTest` e `MoveRegistryTest` (19 classi JUnit 5, 144 test verdi).
- **`#47`:** Implementati `PokeApiTransport` (seam iniettabile per test 100% offline), `PokeApiDiskCache` (cache su disco `.pokeapi-cache/` in `.gitignore`), `PokeApiClient` (`java.net.http.HttpClient` Java 27 + Gson, zero nuove dipendenze runtime), `PokeApiNormalizer`, `PokeApiSyncService` e il workflow CLI `Main --sync-pokeapi` (con `curated-overrides.json` sync-time), verificati da `PokeApiClientTest` e `PokeApiSyncTest` (21 classi JUnit 5, 148 test verdi).
- **`#48`:** Generato e integrato lo snapshot JSON normalizzato completo in `src/main/resources/data/{pokemon,moves,abilities}.json` (**1.025 Pokémon Form**, **920 mosse** / 325 giocabili, **315 abilità**), aggiunti `FullCatalogIntegrityTest` e `PokemonLoader.toBattler(PokemonEntry, Catalog)`, e implementato `RosterSelector` in `Main` (quick-pick 16 starter, `#<dex>`, ricerca per nome/slug con disambiguazione, paginazione a 20 voci e `random` deterministico per 1v1/2v2 `--seed`, coperto da `RosterSelectorTest`; 23 classi JUnit 5, 158 test verdi).
- **`#49`:** Sincronizzazione finale di `AGENTS.md`, `CONTEXT.md` e `FINDINGS.md` con l'architettura completata di Fase 5 (Gson + `maven-shade-plugin`, ritiro di `pokemon.csv`, catalogo JSON normalizzato, Hybrid DSL Move Compiler, Passive Catalog Abilities, workflow `--sync-pokeapi` + `.pokeapi-cache/`, comandi bash GitHub Codespaces, 23 classi JUnit 5 e 158 test verdi).

### Fase 6 — Complete Core Combat Mechanics, Move Queue & Declarative Ability Hooks (in corso, map `#50`)

- **`#51`:** Audit primario pubblicato in [`docs/research/fase-6-mechanics-and-ability-audit.md`](docs/research/fase-6-mechanics-and-ability-audit.md) e collegato in [`docs/wayfinder/WAYFINDER-MAP-6.md`](docs/wayfinder/WAYFINDER-MAP-6.md). Classificate tutte le **315 abilità**: **212 Fase 6 Active** (10 famiglie di hook, inclusi 15/16 starter; solo `cursed-body` di Gengar resta Fase 7) e **103 Fase 7+ Passive** (9 sottosistemi mancanti). Copertura `MoveCompiler` su **920 mosse**: baseline live `42 CURATED / 283 COMPILED / 325 playable / 595 UNSUPPORTED`; scenari as-is `+100` giocabili con 7-stat + crit + flinch (`425/920`); con la correzione del mismatch category-label `hyphen` vs `plus` si sale a `388` (solo label fix), `513` con 7-stat e `566/920` combinato (`+241` dalla baseline live). **Finding critico:** `moves.json` usa `damage-ailment`, `damage-lower`, `damage-raise`, `damage-heal` mentre `MoveCompiler` fa switch su `damage+ailment`/`+lower`/`+raise`/`+heal`: **175 righe catalogate** e 4 handler sono irraggiungibili (es. `nuzzle`, `giga-drain`, `howl`, `power-up-punch` risultano `UNSUPPORTED` live). Per ADR-0005 raccomandato **Option B** (registry statico Java `MoveFlags` sotto `schemaVersion: 1`). Mappate **17/23** classi JUnit 5 impattate da `F6-03`–`F6-10` con linee e allineamenti esatti; 6 classi non impattate.
- **#52:** Locked Fase 6 architecture contracts in `docs/adr/0004-combat-pipeline-stat-stages-and-move-queue.md` (7-stat stages, Gen VII–IX crits & canonical RNG draw order, Burn penalty, status-effect type immunities, opponent-only `LastDamageDealt`, unified Gen IX `Weather.SNOW` 5-turn rules, `PendingAction` Move Queue, and dual `+`/`-` `MoveCompiler` category normalization) and `docs/adr/0005-holder-aware-ability-hooks-and-move-flags.md` (holder-aware 10-family `Ability.Builder`, `Mold Breaker` bypass, `com.pokemon.data.MoveFlags` under `schemaVersion: 1`, 215 Active / 100 Passive split, and CLI ability display), and updated `GLOSSARY.md` inline (unblocks `#53`).
- **#53:** Hardening del motore: `RecoilDamage` applica recoil (Double-Edge, Struggle, recoil da drain negativo) senza toccare `lastDamageDealt`; `CrashDamage`, immunità e OHKO bloccati non scrivono attribuzione; `Battle.lastDamageCategory` + `recordAttackDamage`/`clearLastDamage` e `HasLastDamageCategory` vincolano `counter` al solo danno `PHYSICAL` (`psywave` `SPECIAL`); Burn `0.5x` sul fisico in `FormulaDamage`; immunità di tipo canoniche negli effetti di stato (Fire/Burn, Ice/Freeze, Poison+Steel/Poison+BadlyPoison, Electric/Paralysis) e `WithApplicability` per `thunder-wave` e `toxic`; `Battler.resetTransientStateOnSwitchOut()` resetta il contatore Toxic su switch/sostituzione; EOT ordinato per speed e faint-safe in `BattleEngine`; `EngineHardeningTest` (9 test) porta la suite a **24 classi JUnit 5, 167 test verdi** (`mvn test`), con `mvn -q clean package` e smoke JAR offline riusciti.
- **#54:** Implementato il sistema completo di **7 stat stage `[-6, +6]`** (`Stat`: `ATTACK`, `DEFENSE`, `SP_ATTACK`, `SP_DEFENSE`, `SPEED`, `ACCURACY`, `EVASION`): `Battler` memorizza le fasi con `getStatStage`/`modifyStatStage` (delta applicato)/`resetStatStages`, moltiplicatori canonici `(2+s)/2` e `2/(2-s)` (floor a 1), accuratezza `(3+net)/3` e `3/(3-net)` con `net = ACC - EVA`, statistiche effettive `getEffectiveAttack`/`Defense`/`SpAttack`/`SpDefense`/`Speed` usate da `MoveCategory`/`FormulaDamage` e turn order (Speed stage + paralisi), reset allo switch-out. Sostituito `AttackStatChange` con `StatStageChange` (clamp `[-6, +6]`, messaggi canonici di aumento/calo/limite) in `MoveRegistry` (`swords-dance` +2 garantito, mosse a `accuracy: null` come `recover`/`pain-split`/`roar`/`struggle`/meteo guarantee hit), `AbilityRegistry` (`intimidate` -1 ATTACK), `MoveCompiler` (stat move Attack-only e fallback inerte garantito). `Probability` aggiunge `isFixedChance`/`getBaseChance`/`checkScaled`; `Attempt`/`Combo` scalano le accuratezze fisse per ACC/EVA, `AlwaysHit.INSTANCE` e `Attempt.guaranteed(...)` gestiscono le mosse garantite, e `MoveCompiler.buildAccuracy` mappa `null` -> `AlwaysHit`, `>=100` -> `Probability(1.0)`, `0` -> `Probability(0.0)`, altrimenti `accuracy/100.0`. `StatStageTest` (30 test) porta la suite a **25 classi JUnit 5, 197 test verdi** (`mvn test`), con `mvn -q clean package` e smoke JAR offline 2v2 seed 42 riusciti (`Swords Dance`, Intimidate `Attack fell!`, battle fino a vittoria).
- **#55:** Implementati **critical hit Gen VI+** e **flincha transitorio**: `FormulaDamage` supporta `critRate` (default `0`, negativo rifiutato), `getCritRate()`, `critChanceForStage` (`1/24`, `1/8`, `1/2`, `1/1`), tiro crit in ordine ADR-0004 prima del fattore di danno `0.85..1.00` (stage `>= 3` garantito senza consumo RNG), moltiplicatore `1.5x` (`CRITICAL_HIT_MULTIPLIER`), log `A critical hit!` e flag `Battle.isLastHitWasCritical` (azzerato da `clearLastDamage()`, reset e immunità); i crit ignorano fasi offensive negative (`ATK`/`SPA < 0`) e difensive positive (`DEF`/`SPD > 0`) preservando boost positivi, cali difensivi e penalità Burn `0.5x` tramite `Battler.getEffective*(boolean)` e `MoveCategory`. Aggiunto `Flinch(ITarget)` (`com.pokemon.effects`) con guardie su target fainted o danno zero/immunità, stato `Battler.flinched` azzerato allo switch-out e a fine round (`BattleEngine.clearTurnFlinches`), e gate di flinch in `BattleEngine.executeHalfTurn` dopo Freeze e prima di Paralisi (nessuna spesa PP, nessun tiro paralisi) così che lo flinch di un attaccante più lento non persista al turno successivo. `karate-chop` e `cross-chop` usano `critRate = 1`. Aggiornati i seed/valori deterministici in `Fase1EdgeCaseTest`, `WeatherTest`, `FormulaDamageCategoryTest` e `VideoDslMovesTest`; `CritAndFlinchTest` (11 test) porta la suite a **26 classi JUnit 5, 208 test verdi** (`mvn test`), con `mvn -q clean package` e smoke JAR offline 1v1 seed 42 fino a vittoria della CPU riusciti.
- **#56:** Implementate le regole meteo canoniche Gen IX: `Weather.SNOW` sostituisce `HAIL` (mappatura legacy `hail` -> `SNOW`), durata di 5 turni (`DEFAULT_DURATION`, `Battle.getWeatherTurnsRemaining`/`setWeather(Weather, int)`/`tickWeather`), scadenza con messaggi canonici, guardia ridondante in `SetWeather`/`weatherSetterMove` con `HasWeather.raw`, `Cloud Nine`/`Air Lock` tramite `Ability.weatherSuppressing(...)`/`negatesWeather()` e `Battle.getEffectiveWeather()`, chip sabbia 1/16 con immunità Rock/Ground/Steel, boost Rock Sp. Def e Ice Def 1.5x, scaling di danno Sun/Rain, `ConditionalCondition` risolta in `Attempt.rollAccuracy`, currata `blizzard`/`hurricane`/`morning-sun`/`synthesis`/`moonlight` (47 override totali, 327 mosse giocabili) e nuovo ordine EOT in `BattleEngine` (chip meteo -> tick/scadenza -> status residui) con `Weather: <NAME> (<n> turn(s) left)`. `WeatherTest` passa da 6 a 25 test; suite completa **26 classi JUnit 5, 227 test verdi** (`mvn test`), `mvn -q clean package` e smoke JAR offline 1v1 seed 42 riusciti.
