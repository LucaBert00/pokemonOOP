# FINDINGS — Audit di fedeltà e roadmap

Audit del progetto rispetto a `TRANSCRIPT-01-rebuilding-pokemon-with-oop.md` e
`TRANSCRIPT-02-accidentally-used-design-patterns.md`, con stato del codice, scelte
architetturali, limiti noti e storico delle fasi completate (Fase 1–4) e in corso (Fase 5).

Il progetto è **fedele nell'architettura e nei contratti DSL**. Tutte le primitive della
lavagna e dei due video (`TRANSCRIPT-01` e `TRANSCRIPT-02`) sono implementate, collegate
nei registry (`MoveRegistry`, `AbilityRegistry`) e raggiungibili da almeno una specie
giocabile in `src/main/resources/data/pokemon.json` (con `struggle` come fallback automatico a PP esauriti).
Roster, type chart, status mutuamente esclusivi, abilità, meteo, PP e battle loop 1v1/2v2
sono aggiunte dichiarate del gioco attorno al DSL.
- **#42:** Locked normalized JSON catalog schemas (`pokemon.json`, `moves.json`, `abilities.json`), Species-vs-Form identity (`formSlug`), lowercase kebab-case slugs with `camelCase` JSON fields, offline Snapshot vs. `--sync-pokeapi` Cache, sync-time `curated-overrides.json` (with purely algorithmic Option B deferred for future evolution), and permanent `pokemon.csv` retirement in `docs/adr/0002-normalized-json-catalog-and-identity.md` plus living root `GLOSSARY.md` (unblocks #43 and #44).

## JDK 27

Il progetto gira su Java 27 con `com.google.code.gson:gson` (`2.11.0`) come unica dipendenza runtime, impacchettata nel JAR eseguibile tramite `maven-shade-plugin`.

- `pom.xml`: `<maven.compiler.release>27</maven.compiler.release>`, `com.google.code.gson:gson` (`2.11.0`) come unica dipendenza runtime, JUnit 5 (`5.14.2`) in scope `test`, `maven-shade-plugin` (`3.6.0`) con `Main-Class: com.pokemon.Main`.
- `CONTEXT.md` e `AGENTS.md`: allineati a Java 27 e ai comandi di build/test/run.
- `mvn test` e `mvn -q clean package`: passano con 0 errori e 0 fallimenti (`major version: 71`).
- Supporto CLI per `--seed <long>` (`--seed=<long>`) per battaglie 1v1 e 2v2 completamente riproducibili.

**Nota operativa:** se `java` sul `PATH` è una JRE precedente a 27, eseguire il JAR con il JDK usato da Maven:

```bash
"$JAVA_HOME/bin/java" -jar target/PokemonOOP-1.0-SNAPSHOT.jar
```

(Su Windows PowerShell: `& "$env:JAVA_HOME\bin\java" -jar target/PokemonOOP-1.0-SNAPSHOT.jar`.)

## Fedeltà al video 1

### Cosa è fedele (e completo in HEAD)

- **6 interfacce core (`com.pokemon.api`):** `IMove` (con `default int priority()`), `IAttempt`, `IEffect`, `ICondition<T>`, `INumber`, `ITarget`.
- **Mosse e decoratori (`com.pokemon.moves`):** `Move(name, element, attempt[, priority])`, `WithApplicability(ICondition<Battler>, IMove)`, e `WithPrecondition(ICondition<Battle>, IMove)` con overload a 3 argomenti `WithPrecondition(ICondition<Battle>, IMove, String failureMessage)`.
- **Tentativi (`com.pokemon.attempts`):** `Attempt` con costruttori a 5 argomenti, 3 argomenti (`onMiss`/`after` -> `NoEffect`) e overload ad accuratezza di default `1.0` a 2 e 4 argomenti; `Cascade` con costruttori varargs/lista e factory indicizzata `Cascade(int maxHits, IntFunction<IAttempt>)` (si ferma su miss o faint del difensore); `Combo` (un solo tiro di accuratezza, conteggio da `INumber`, effetto e animazione ripetuti per ogni hit applicato).
- **Effetti (`com.pokemon.effects`):** `Sequence`, `ConditionalEffect`, `NoEffect`, `FormulaDamage` (con `MoveCategory.PHYSICAL`/`SPECIAL`), `DirectDamage`, `CrashDamage`, `Drain`, `RestoreHP`, `Faint`, `OHKO`, `SetHP`, `AttackStatChange`, `Paralysis`, `Burn`, `Freeze`, `Poison`, `BadlyPoison`, `Sleep`, `SetWeather`, `ForceSwitch`.
- **Condizioni (`com.pokemon.conditions`):** `For`, `And`, `Or`, `Not`, `Probability` (costante e dinamica `Probability(INumber)` clamped in `[0.0, 1.0]`), `HasElement`, `HasMajorStatus`, `IsParalyzed`, `IsBurned`, `IsAsleep`, `IsFrozen`, `IsPoisoned`, `IsBadlyPoisoned`, `Leq`, `Geq`, `HasWeather`, `HasBenchPokemon`, `HasPP`.
- **Numeri (`com.pokemon.numbers`):** `Exactly`, `Between` (intervallo chiuso `[min, max]`), `Weighted`, `Sum`, `Product`, `Quotient`, `Max`, `ConditionalNumber`, `CurrentHP`, `MaxHP`, `Level`, `LastDamageDealt`.
- **Target (`com.pokemon.targets`):** `Attacker`, `Defender`.
- **Abilità (`com.pokemon.abilities`):** `Ability` hook bundle immutabile (`onEntry`, `blocksOhko`, `survivesLethalHit`, `Ability.NONE`) collegato in `AbilityRegistry`, `BattleEngine`, `OHKO`, `FormulaDamage` e `DirectDamage`.
- **Mosse dei video e del roster (38 in `MoveRegistry`):** `Tackle` (95%, 40), `TripleKick` (3 × 90%, potenza crescente `10/20/30`), `FuryAttack` (`Combo` 85%, 2–5 hit), `ThunderWave` (`WithApplicability` fuori, `WithPrecondition` dentro), `BodySlam` (100%, 85 + 30% paralisi), `JumpKick` (95%, 100 + `CrashDamage` 50% max HP), `PainSplit`, `SelfDestruct`, `Counter`, `Psywave`, `Endeavor`, `Guillotine`, `Brine`, `Venoshock`, `SunnyDay`, `SolarBeam`, `Roar`, `Struggle` e tutte le altre mosse offensive/di stato/di cura del roster.

### Scostamenti e stato della remediation Fase 1

| # | Scostamento | Tipo | Dettaglio |
|---|---|---|---|
| 1 | Ordine dei decoratori invertito in Thunder Wave e Will-O-Wisp | Corretto in Fase 1 (`#10`) | `WithApplicability` è ora **fuori** e `WithPrecondition` dentro; l'applicabilità prevale quando entrambe falliscono. |
| 2 | Nomi delle mosse decorate nel menu | Corretto in Fase 1 (`#10`) | Il menu percorre la catena nota dei decoratori e mostra il nome della `Move` interna. |
| 3 | Manca `"X used Y!"` quando fallisce precondizione/applicabilità | Corretto in Fase 1 (`#10`) | `BattleEngine` stampa la riga prima di ogni esecuzione, anche per un rifiuto del decoratore. |
| 4 | Jump Kick non usa `CrashDamage` | Corretto in Fase 1 (`#10`) | Jump Kick usa l'effetto distinto e il messaggio di crash, con autodanno pari a metà degli HP massimi. |
| 5 | Body Slam ha accuratezza 85% | Corretto in Fase 1 (`#10`) | Body Slam usa accuratezza 100%, potenza 85 e un controllo separato di paralisi al 30%. |
| 6 | `Combo`: animazione una volta e conteggio sbagliato | Corretto in Fase 1 (`#10`) | L'animazione precede ogni hit applicato e il conteggio finale riferisce gli hit applicati. |
| 7 | `Leq`/`Geq` non erano collegati a mosse registrate | Risolto in Fase 2/4 (`#23`, `#28`, `#29`) | `Leq` e `Geq` accettano due `INumber` o una soglia scalare e sono usati da `Counter`, `Guillotine`, `Brine` ed `Endeavor`. |
| 8 | `Random` non era nel contesto di battaglia | Risolto in Fase 2 (`#16`) | `Battle` possiede un unico `java.util.Random` seedabile (`--seed <long>` in `Main`); nessuna chiamata a `Math.random()`. |

Nota su Body Slam: il transcript a un certo punto dice "80%" per la paralisi, ma è un lapsus; il valore coerente con il resto della spiegazione è 30%, ed è quello che il codice usa.

## Fedeltà al video 2

| Pattern | Dove | Verdetto |
|---|---|---|
| **Strategy** | `INumber` in `FormulaDamage`, `IEffect` in `Attempt`, `ICondition` per accuratezza/applicabilità | Corretto. Famiglie di algoritmi intercambiabili. |
| **Composite** | `Sum`/`Product`/`Quotient`/`Max`/`ConditionalNumber`, `Sequence`/`ConditionalEffect`, `And`/`Or`/`Not`, `Cascade`/`Combo` | Corretto. Il composto implementa la stessa interfaccia della foglia. |
| **Decorator** | `WithPrecondition`, `WithApplicability` | Corretto: stessa interfaccia, un solo componente avvolto, ordine corretto (`WithApplicability` fuori, `WithPrecondition` dentro). |
| **Command** | `IMove` comando, `Battle` receiver, `Battler` tiene le mosse, `BattleEngine` chiama `execute` | Corretto, con una sfumatura: il video identifica l'invoker nel `Battler`; qui il ruolo è diviso tra `Battler` (tiene) e `BattleEngine` (invoca). |
| **Null Object** | `NoEffect` come default di `onMiss`/`after`/`onFail`/`Ability.NONE.onEntry`, più `Ability.NONE`, `MajorStatus.NONE`, `Weather.NONE` | Corretto. Gli slot non sono mai `null`. |

## Stato del progetto

### Funziona (verificato)

- Caricamento di **1.025 Pokémon Form** da `src/main/resources/data/pokemon.json`, **920 mosse** (325 giocabili tra cui le 42 override curate e mosse compilate) da `moves.json` / `MoveRegistry` e **315 abilità** da `abilities.json` (slug kebab-case): tutte le **37 mosse Fase 4 non-`struggle`** restano assegnate ad almeno una specie nel catalogo (`PokemonLoaderTest`, `FullCatalogIntegrityTest`, `CatalogTest`).
- Caricamento completo di `abilities.json` in `AbilityRegistry`: tutte le **315 abilità** catalogate sono risolvibili via `AbilityRegistry.get(...)` (**3 Active Ability** con hook dichiarativi `sturdy`/`intimidate`/`drizzle` + **312 Passive Catalog Ability** con `NoEffect.INSTANCE`, `Ability.NEVER` e `shortEffect` autentico; `AbilityTest`, `AbilityRegistryTest`, `CatalogTest`).
- Selezione CLI scalabile su 1.000+ specie tramite `RosterSelector` (`Main`): quick-list dei 16 starter `[1-16]`, lookup `#<dex>`, ricerca esatta/sottostringa con disambiguazione, paginazione `page <n>` (20 voci per pagina) e scelta `random` deterministica in battaglie 1v1 e 2v2 (`RosterSelectorTest`).
- Suite JUnit 5 attiva: **23 classi di test, 158 test verdi** (`mvn test`).
- PP per slot su `Battler` (max/current), display `(corrente/max)` nel menu, spesa di 1 PP per mossa eseguita, rifiuto delle mosse a 0 PP e `Struggle` automatico (50 potenza fisica, recoil 1/4 degli HP max) quando tutte le slot sono esaurite (`PowerPointsTest`).
- Modalità 1v1 e 2v2, scelta di 1–2 Pokémon per lato, switch volontario risolto prima delle mosse, `ForceSwitch` / `Roar`, sostituzione forzata al faint (prompt per il giocatore, automatica per la CPU) e vittoria solo a party esaurita (`PartySwitchTest`).
- `Weather` persistente multi-round (`Weather`, `HasWeather`, `SetWeather`, `SunnyDay`, `SolarBeam`, `Drizzle`; `WeatherTest`, `AbilityTest`).
- Ordine per priorità mossa + Speed effettiva (dimezzata da paralisi) con tie-break deterministico seedato, scaling statistiche al Livello 50, split Fisico/Speciale, status mutuamente esclusivi e danno residuo a fine round (`TurnOrderTest`, `MajorStatusTest`, `ResidualDamageTest`, `FormulaDamageCategoryTest`, `Fase2SimulationTest`).

### Bug storici risolti vs limiti noti

1. **Bug del gioco aggiunto (1–9 delle prime versioni): TUTTI RISOLTI in Fase 2 (`#16`–`#23`):**
   - Sonno finito a 1–3 turni con risveglio (`#19`), danno residuo una volta per round anche su turno saltato (`#21`), status mutuamente esclusivi (`#19`), Toxic con contatore crescente `1/16 -> 2/16 -> 3/16...` (`#21`), `spAttack`/`spDefense` attivi via `MoveCategory` (`#18`), guardie di cura su `Drain` e `RestoreHP` (`#22`), `Between` inclusivo e seedato (`#16`), `MoveRegistry.get` con `IllegalArgumentException` su chiave sconosciuta (`#22`), e zero codice morto (`#10`, `#20`, `#23`).
2. **Limiti noti intenzionali post-Fase 4 (`#26`–`#38`):**
   - La CPU non effettua switch volontari e le taglie oltre 2v2 restano fuori scope (`#32`).
   - `CrashDamage` scrive su `battle.setLastDamageDealt(dmg)`: se chi attacca per primo manca `JumpKick` e sopravvive al crash nello stesso round di `Counter`, `Counter` legge il danno da crash come `LastDamageDealt`.
   - Tutti i Pokémon in `src/main/resources/data/pokemon.json` sono a Livello 50: i rami `< Lv` e scaling `> 30%` di `Guillotine` (`#29`) sono coperti in JUnit ma non raggiungibili dal roster del catalogo.
   - `Weather` (`#31`) persiste finché non viene sovrascritto (nessun contatore di durata turni); `SUN` (`SunnyDay`, `SolarBeam`) e `RAIN` (`Drizzle`) hanno attivatori collegati, mentre `SANDSTORM` e `HAIL` hanno enum, `HasWeather` e `SetWeather` pronti senza mosse dedicate.

## Struttura del progetto

La struttura dei package è pulita e priva di `switch` o `instanceof` sul nome di mosse o abilità: `api` espone le sei interfacce; `abilities`, `moves`, `attempts`, `effects`, `conditions`, `numbers`, `targets` contengono le implementazioni per ruolo; `battle` gestisce lo stato (`Battle`, `Party`, `Battler`, `TurnOrder`, `Element`, `MajorStatus`, `Weather`); `data` gestisce `Catalog` (e i record `PokemonEntry`, `MoveEntry`, `AbilityEntry`, `MoveMeta`, `StatChange`, `BaseStats`), `MoveRegistry`, `AbilityRegistry`, `PokemonLoader` e `TypeChart`; `Main` e `BattleEngine` governano l'applicazione terminale.

Note architetturali per eventuali estensioni future:

- **`Battle` come contesto mutabile di turno** (`lastAttemptHit`, `lastDamageDealt`, `currentMoveElement`, `weather`): mantiene i combinatori disaccoppiati; va preservato evitando accoppiamenti diretti alla UI.
- **Catalogo JSON / PokéAPI (`#42`–`#44`):** `src/main/resources/data/{pokemon,moves,abilities}.json` è l'unico Snapshot offline (`pokemon.csv` ritirato in `#44`), con slug kebab-case, PP autentici e Passive Ability fallback. L'audit primario di Fase 5 (`#40`, `docs/research/pokeapi-v2-payload-audit.md`) conferma che uno snapshot JSON normalizzato generato offline da `PokeAPI/api-data` pesa **~0.72–1.10 MB** su disco (**~195–325 KB** nel JAR) e consente di compilare ~48%–54% delle mosse main-series a piena fedeltà sulle primitive DSL attuali.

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

- **`#26`:** `MoveRegistry.keys()` e copertura completa di tutte le 37 mosse non-`Struggle` in `pokemon.csv` (38 totali con `Struggle`), inclusi `PainSplit`, `SelfDestruct`, `Counter`, `Psywave`, `Endeavor` e `CrossChop`.
- **`#27`:** Overload di `Attempt` con accuratezza di default `1.0` a 2 e 4 argomenti e semplificazione di `MoveRegistry`.
- **`#28`:** `Max` e `ConditionalNumber` collegati a `Psywave` e `Brine` (`Dewgong`).
- **`#29`:** `Probability(INumber)` con clamp `[0.0, 1.0]` e `Guillotine` con precondizione `Geq(Level(ATK), Level(DEF))` e accuratezza scalata `(AtkLv - DefLv + 30) / 100`.
- **`#30`:** Copertura completa di `Or` (incluso short-circuit) e dei 6 predicati `Is*` (`IsParalyzed`, `IsBurned`, `IsAsleep`, `IsFrozen`, `IsPoisoned`, `IsBadlyPoisoned`) in `StatusConditionsTest`; `Venoshock` (`65 -> 130` su avvelenati) su `Muk`.
- **`#31`:** `Weather` (`NONE`, `SUN`, `RAIN`, `SANDSTORM`, `HAIL`), `HasWeather`, `SetWeather`, persistenza multi-round in `BattleEngine`, `SunnyDay` e `SolarBeam` su `Ninetales` (`WeatherTest`).
- **`#32`:** `Party` (attivo + panchina), `Battle` con una `Party` per lato, switch volontario prima delle mosse, sostituzione forzata al faint, fine battaglia solo a party esaurita e selezione 1v1/2v2 in `Main` (`PartySwitchTest`).
- **`#33`:** `HasBenchPokemon(ITarget)`, `ForceSwitch(ITarget)`, `Battle.getParty(ITarget)` / `switchTarget(ITarget, int)`, annullamento della seconda azione se il difensore è forzato fuori, e `Roar` (priorità `-6`) su `Onix` (`PartySwitchTest`).
- **`#34`:** PP per slot su `Battler` (`DEFAULT_MAX_PP = 2`), `HasPP(ITarget, slot)`, display `(corrente/max)`, rifiuto a 0 PP e fallback automatico a `Struggle` (`PowerPointsTest`).
- **`#35` & `#36`:** Contratto (`docs/adr/0001-declarative-hook-bundle-abilities.md` / `WAYFINDER-MAP-4.md`) e implementazione di `Ability` (`onEntry`, `blocksOhko`, `survivesLethalHit`, `Ability.NONE`), `AbilityRegistry` (`Sturdy` su `Onix`, `Intimidate` su `Pidgeot`, `Drizzle` su `Lapras`), 4 trigger `onEntry` in `BattleEngine` ordinati per Speed e CSV a 15 colonne retrocompatibile (`AbilityTest`).
- **`#37`:** `Cascade(int maxHits, IntFunction<IAttempt>)` con arresto su miss o faint del difensore e `TripleKick` autentico a potenza crescente `10/20/30` su `Machop` (`VideoDslMovesTest`).
- **`#38`:** Sincronizzazione finale di `AGENTS.md`, `CONTEXT.md` e `FINDINGS.md` con `HEAD` (16 classi di test JUnit 5, 107 test verdi).

### Fase 5 — JSON Catalog & PokéAPI Integration (in corso, map `#39`)

- **`#40`:** Audit primario dei payload PokéAPI v2 (`pokemon`, `pokemon-species`, `move`, `ability`) e confronto REST live vs. `PokeAPI/api-data` registrato in `docs/research/pokeapi-v2-payload-audit.md` (sblocca `#42` e `#43`).
- **`#41`:** Aggiunta `com.google.code.gson:gson` (`2.11.0`) come unica dipendenza runtime in `pom.xml` e configurato `maven-shade-plugin` (`3.6.0`, `Main-Class: com.pokemon.Main`, `createDependencyReducedPom=false`) per costruire un JAR eseguibile autonomo (`java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --seed 42` senza flag di classpath; sblocca `#44`).
- **`#44`:** Implementato `Catalog` (Gson loader, validazione schema/referenze/duplicati, lookup per `formSlug`/`speciesSlug`/`speciesId`/`displayName`), `MoveCategory.STATUS` (con guardia in `FormulaDamage`), migrati i 16 starter, 38 mosse e 15 abilità in `src/main/resources/data/*.json`, chiavi `MoveRegistry`/`AbilityRegistry` in kebab-case, PP autentici e Passive Ability fallback, ed eliminato `src/main/resources/pokemon.csv` (17 classi JUnit 5, 115 test verdi).
- **`#45`:** Estesi `NoEffect` (`NoEffect.INSTANCE`), `Ability` (metadati `slug`/`shortEffect`, `Ability.NEVER`, `Ability.active(...)`/`passive(...)`, `isActive`/`isPassive`), `Catalog` (`loadAbilitiesFromClasspath`/`loadAbilities`) e `AbilityRegistry` (caricamento completo di `abilities.json`, binding degli hook dichiarativi di `sturdy`/`intimidate`/`drizzle`, fallback Passive Catalog Ability per tutte le altre chiavi valide, `activeKeys()` e `loadCatalog(...)`), coperti da `AbilityRegistryTest` (18 classi JUnit 5, 135 test verdi).
- **`#46`:** Implementato il compilatore ibrido load-time (`CompilationStatus`, `CompiledMove`, `MoveCompiler`) e collegato in `MoveRegistry` (`getCompiled`, `curatedKeys`, `curatedOverrides`, `loadCatalog`), `Catalog` (`loadMovesFromClasspath`, `loadMoves`) e `PokemonLoader` con copertura JUnit 5 in `MoveCompilerTest` e `MoveRegistryTest` (19 classi JUnit 5, 144 test verdi).

- **`#47`:** Implementati `PokeApiTransport` (seam iniettabile per test 100% offline), `PokeApiDiskCache` (cache su disco `.pokeapi-cache/` in `.gitignore`), `PokeApiClient` (`java.net.http.HttpClient` Java 27 + Gson, zero nuove dipendenze runtime), `PokeApiNormalizer`, `PokeApiSyncService` e il workflow CLI `Main --sync-pokeapi` (con `curated-overrides.json` sync-time), verificati da `PokeApiClientTest` e `PokeApiSyncTest` (21 classi JUnit 5, 148 test verdi).
- **`#48`:** Generato e integrato lo snapshot JSON normalizzato completo in `src/main/resources/data/{pokemon,moves,abilities}.json` (**1.025 Pokémon Form**, **920 mosse** / 325 giocabili, **315 abilità**), aggiunti `FullCatalogIntegrityTest` e `PokemonLoader.toBattler(PokemonEntry, Catalog)`, e implementato `RosterSelector` in `Main` (quick-pick 16 starter, `#<dex>`, ricerca per nome/slug con disambiguazione, paginazione a 20 voci e `random` deterministico per 1v1/2v2 `--seed`, coperto da `RosterSelectorTest`; 23 classi JUnit 5, 158 test verdi).

#### Fase 5 — Contratto Hybrid DSL Move Compiler (#43, ADR-0003)
- Contratto chiuso in `docs/adr/0003-hybrid-dsl-move-compiler.md` e `GLOSSARY.md`.
- Classificazione rigorosa a 3 stati (`CURATED`, `COMPILED`, `UNSUPPORTED`), senza compilazione degradata: tutte le 38 mosse curate di Fase 4 + i weather setter (`rain-dance`, `sandstorm`, `hail`, `snowscape`) hanno precedenza sul catalogo; le mosse non ancora modellabili al 100% compilano a `Move(..., Attempt(NoEffect), priority)` e vengono escluse dai loadout di `--sync-pokeapi` salvo specie con 0 mosse giocabili.
- Il porting 1:1 degli stat stage `-6..+6` su tutte le statistiche di combattimento e le meccaniche secondarie/volatili mancanti sono rimandati a una mappa Wayfinder dedicata post-Fase 5.
