# Context

This repository is a terminal Pokémon battle built to answer one question: what does a
battle system look like when every source of variation is an object instead of a branch?

It follows Christopher Okhravi's two videos:

1. [Rebuilding Pokémon with Object Oriented Programming](https://www.youtube.com/watch?v=CyRtTwKeulE)
   builds the DSL: moves, attempts, effects, conditions, numbers, targets.
2. [Accidentally Used Design Patterns When Rebuilding Pokémon](https://www.youtube.com/watch?v=f_0TFCNvCC4)
   names the patterns that design turned out to use.

The companion book is *The Object Oriented Way*. Transcripts of both videos, with the
whiteboard diagrams reconstructed, are in
[TRANSCRIPT-01-rebuilding-pokemon-with-oop.md](TRANSCRIPT-01-rebuilding-pokemon-with-oop.md)
and
[TRANSCRIPT-02-accidentally-used-design-patterns.md](TRANSCRIPT-02-accidentally-used-design-patterns.md).

The project is an implementation, not a reproduction: the DSL is faithful, while the
roster, type chart, status rules, party switching, PP, abilities, and battle loop are
additions needed to make it playable.

## At a glance

| | |
|---|---|
| Language | Java 27 |
| Build | Maven (`pom.xml`), self-contained shaded executable JAR (`maven-shade-plugin` `3.6.0`) |
| Entry point | `com.pokemon.Main` (with `RosterSelector` and `BattleEngine`) |
| Data | `src/main/resources/data/{pokemon,moves,abilities}.json` (1,025 Pokémon Forms, 920 moves — 576 playable, 315 abilities); sync-time-only `data/curated-overrides.json` |
| Registries | `MoveRegistry` (920 cataloged kebab-case moves via `MoveCompiler`: 57 `CURATED` overrides + 519 `COMPILED` moves = 576 playable, plus inert `UNSUPPORTED` fallbacks), `AbilityRegistry` (315 cataloged kebab-case abilities from `abilities.json`: 215 Fase 6 Active Abilities + 100 Fase 7+ Passive Catalog Abilities) |
| Dependencies | `com.google.code.gson:gson` (`2.11.0`) as the sole runtime dependency; JUnit 5 (`5.14.2`) is `test`-scoped |
| Tests | 30 JUnit 5 classes, 291 passing tests (`mvn test`) |

## Build and run (GitHub Codespaces / bash)

```bash
mvn -q compile                                                               # fast check
mvn test                                                                     # 30 classes, 291 tests (100% offline)
mvn -q clean package                                                         # shaded uber-JAR
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar                                 # interactive offline play
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --seed 42                       # deterministic battle
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --sync-pokeapi                  # refresh JSON snapshot via .pokeapi-cache/
```

The JAR is Java 27 bytecode (`maven.compiler.release=27`); run it with Java 27 or newer. If `java` on `PATH` is an older JRE, use `"$JAVA_HOME/bin/java" -jar target/PokemonOOP-1.0-SNAPSHOT.jar`. The program is interactive and 100% offline during normal play: choose `[1]` 1v1 or `[2]` 2v2, pick 1 or 2 Pokémon via `RosterSelector` (16-starter quick-list `[1-16]`, `#<dex>` / Dex ID lookup, exact/substring `<name/slug>` search with disambiguation, `page <n>` 20-entry pagination, or `random`), then pick a move `(current/max)` PP or switch each round. Pass `--seed <long>` (or `--seed=<long>`) for reproducible runs, or `--sync-pokeapi [--cache-dir <dir>] [--output-dir <dir>] [--max-species <n>] [--no-overrides]` to refresh `src/main/resources/data/*.json` through the gitignored `.pokeapi-cache/` disk cache.

## Core DSL interfaces (`com.pokemon.api`)

| Interface | Method | Role |
|---|---|---|
| `IMove` | `execute(Battle)`, `default int priority()` | Command executed on a `Battle` (leaf `Move` or decorators `WithPrecondition` / `WithApplicability`). |
| `IAttempt` | `perform(Battle)` | Hit/miss and multi-hit execution (`Attempt`, `Cascade`, `Combo`). |
| `IEffect` | `apply(Battle)` | State mutation on the battle or battlers (damage, healing, status, weather, switching, `Sequence`, `ConditionalEffect`, `NoEffect`). |
| `ICondition<T>` | `evaluate(T)` | Predicate over `Battle` or `Battler` (`For` lifts `ICondition<Battler>` to `ICondition<Battle>`). |
| `INumber` | `getValue(Battle)` | Lazy numeric expression (constants, ranges, weighted rolls, arithmetic, `Max`, `ConditionalNumber`, battle readouts). |
| `ITarget` | `resolve(Battle)` | Selects `Attacker` or `Defender` (`Party` lookups via `Battle.getParty(ITarget)`). |

## Composition instead of configuration

There is no `switch` on move names or ability names anywhere. `MoveRegistry` (backed by `MoveCompiler`) and `AbilityRegistry` map lowercase kebab-case slugs to object graphs built from the same handful of types, and `src/main/resources/data/pokemon.json` refers to moves and abilities by slug.

A leaf move is three objects:

```text
Move("Tackle", NORMAL)
└── Attempt(95%, FormulaDamage(Exactly(40)))
```

Fury Attack is the video's showcase: one accuracy roll, a weighted hit count, and one effect repeated per hit.

```mermaid
flowchart LR
    move["Move<br/>Fury Attack / NORMAL"]
    combo["Combo<br/>accuracy 0.85"]
    hits["Weighted<br/>2: .375 · 3: .375 · 4: .125 · 5: .125"]
    dmg["FormulaDamage<br/>Exactly(15)"]
    move --> combo
    combo --> hits
    combo --> dmg
```

| Move | Shape | Idea |
|---|---|---|
| Tackle | `Move` → `Attempt` | The leaf case. |
| Triple Kick | `Move` → `Cascade(3, step -> Attempt(...))` | Each hit rolls at 90%; base power escalates `10 → 20 → 30`; a miss or defender faint stops the chain. |
| Body Slam | `Move` → `Attempt` → `Sequence(damage, ConditionalEffect(30%, Paralysis))` | Effects compose into a tree (default 100% accuracy overload). |
| Fury Attack | `Move` → `Combo(accuracy, Weighted, damage)` | The hit count is an `INumber`, resolved lazily. |
| Thunder Wave | `WithApplicability(WithPrecondition(Move, customMsg))` | Outer type applicability check, inner battle precondition check with custom failure message. |

## Design-pattern audit

This is the answer to "did I implement the second video correctly?". Yes — every pattern from the companion video is present in the exact shape and semantics described.

| Pattern | Where it lives | Verdict |
|---|---|---|
| **Strategy** | `INumber` (`FormulaDamage` does not know which number it gets), `IEffect` (`Attempt` does not know which effect), `ICondition` (`Probability` as accuracy, `HasElement` as applicability) | Correct. Families of interchangeable algorithms behind one method. |
| **Composite** | `Sum` / `Product` / `Quotient` / `Max` / `ConditionalNumber`, `Sequence` / `ConditionalEffect`, `And` / `Or` / `Not`, `Cascade` / `Combo` | Correct. A composite implements the same interface it contains, so leaves and trees are used uniformly. |
| **Decorator** | `WithPrecondition`, `WithApplicability` | Correct: same `IMove` interface, exactly one wrapped component, `WithApplicability` outer and `WithPrecondition` inner on `ThunderWave` and `WillOWisp` (and compiled status moves), delegating `priority()`. |
| **Command** | `IMove` is the command, `Battle` the receiver, `Battler` holds the commands, `BattleEngine` calls `execute` | Correct, with the video's own nuance: the holder and the caller are split across `Battler` and `BattleEngine`. |
| **Null Object** | `NoEffect` (`NoEffect.INSTANCE`) as default `onMiss` / `after` / `onFail` / passive & `Ability.NONE` `onEntry` / inert `UNSUPPORTED` moves, plus `AlwaysHit.INSTANCE` as the guaranteed-hit accuracy condition, `Ability.NONE`, `Ability.NEVER`, `MajorStatus.NONE`, `Weather.NONE` | Correct. Slots are never `null` and callers never special-case "nothing". |

### Strategy and Composite in one sentence each

`FormulaDamage` takes an `INumber` power; whether that is `Exactly(90)`, `MaxHP(target)`, `Sum(a, b)`, `Max(a, b)`, or `ConditionalNumber(...)` is invisible to it. `Sum` takes two `INumber`s and is itself an `INumber`, so arithmetic nests without limit. The same pattern appears in effects (`Sequence`, `ConditionalEffect`) and conditions (`And`, `Or`, `Not`).

### Decorator versus Composite

The distinction the video stresses: a decorator holds **one** component and adds a responsibility before or after delegating; a composite holds **many** and treats them as a group:

- **`WithPrecondition`** wraps a single `IMove` with an `ICondition<Battle>` guard and delegates `priority()` to the wrapped move. It exposes two constructors:
  - `WithPrecondition(ICondition<Battle> condition, IMove wrapped)` — prints `"  But it failed!"` on failure.
  - `WithPrecondition(ICondition<Battle> condition, IMove wrapped, String failureMessage)` — prints a custom failure line (used by status moves to report `"  But it failed! Target is already affected by a major status."`).
- **`WithApplicability`** wraps a single `IMove` with an `ICondition<Battler>` check on `battle.getDefender()`, printing `"  It doesn't affect <name>!"` on failure and delegating `priority()`.
- **`Cascade`** groups attempts and implements `IAttempt`. Alongside `Cascade(IAttempt...)` and `Cascade(List<IAttempt>)` for fixed attempts, it provides `Cascade(int maxHits, IntFunction<IAttempt> stepFactory)` for zero-based, step-generated attempts. It checks for a fainted defender before each step and stops immediately after the first miss.

## Fidelity notes

### Fase 1 remediation contract (`#10`–`#14`)

The Fase 1 fidelity and output corrections are implemented and verified both in the CLI (`#14`) and in deterministic JUnit 5 tests (`Fase1EdgeCaseTest`):

- Decorated move identity is read through the known `IMove` decorator chain, so the menu shows the inner `Move` name. `BattleEngine` prints the used line before execution, including when a decorator rejects the move.
- Applicability is the outer decorator and precondition is the inner decorator for `ThunderWave` and `WillOWisp` (and compiled `ailment` moves). Applicability therefore has failure precedence when both checks fail.
- `JumpKick` uses the distinct `CrashDamage` effect. On a miss it prints the crash line and applies half of the attacker's maximum HP as self-damage.
- `BodySlam` uses 100% accuracy, 85 power, and a separate 30% conditional paralysis effect.
- `Combo` performs one accuracy check, prints its animation before each applied hit, and reports the number of applied hits. `lastAttemptHit` remains the single accuracy-roll result.
- `Leq` and `Geq` support comparing two `INumber` expressions (`Leq(left, right)`, `Geq(left, right)`) as well as scalar thresholds (`Leq(number, threshold)`, `Geq(number, threshold)`).

### Fase 2 engine contracts (`#16`–`#24`)

- `Battle` owns a single seedable `java.util.Random` (wired via `--seed <long>` in `Main`), with zero `Math.random()` calls.
- `PokemonLoader` scales base stats to Level 50; `FormulaDamage` uses `MoveCategory.PHYSICAL` / `MoveCategory.SPECIAL` (rejecting `MoveCategory.STATUS` with `IllegalArgumentException`).
- `MajorStatus` enforces mutually exclusive major statuses (`NONE`, `PARALYSIS`, `BURN`, `FREEZE`, `POISON`, `BADLY_POISONED`, `SLEEP`); sleep lasts 1–3 turns with wake-up; residual burn/poison/toxic ticks run once per round end with escalating toxic counter (`1/16`, `2/16`, `3/16`...).
- `Drain` and `RestoreHP` guard healing on fainted or full-HP targets; `MoveRegistry.get` throws `IllegalArgumentException` on unknown keys.

### Fase 4 DSL & engine extensions (completed, `#25`–`#38`)

1. **Roster Reachability & Registry Keys (`#26`):** All 37 non-`struggle` Fase 4 moves remain assigned to starter species in `src/main/resources/data/pokemon.json` (verified by `PokemonLoaderTest`), including `jump-kick`/`cross-chop` (`Machop`), `pain-split` (`Gengar`), `self-destruct` (`Weezing`), `counter` (`Onix`), `psywave` (`Alakazam`), and `endeavor` (`Pidgeot`). `MoveRegistry.curatedKeys()` now exposes the 52 curated slugs (47 at `#26`, plus 5 multi-turn moves in `#57`) and `MoveRegistry.keys()` exposes all 920 cataloged slugs.
2. **Default-Accuracy `Attempt` Overloads & `WithPrecondition` Overloads (`#27`):**
   - `Attempt` provides four constructors:
     - `Attempt(String animationName, ICondition<Battle> accuracy, IEffect onHit, IEffect onMiss, IEffect after)`
     - `Attempt(String animationName, ICondition<Battle> accuracy, IEffect onHit)` (`onMiss`/`after` default to `NoEffect`)
     - `Attempt(String animationName, IEffect onHit)` (accuracy defaults to `new Probability<>(1.0)`, `onMiss`/`after` default to `NoEffect`)
     - `Attempt(String animationName, IEffect onHit, IEffect onMiss, IEffect after)` (accuracy defaults to `new Probability<>(1.0)`)
   - `WithPrecondition` provides both its 2-arg default-message constructor and its 3-arg custom-message overload.
3. **`Max` & `ConditionalNumber` Composites (`#28`):** `Max(INumber left, INumber right)` and `ConditionalNumber(ICondition<Battle> condition, INumber whenTrue, INumber whenFalse)` implement `INumber`; wired into `psywave` (minimum 1 damage floor), `brine` (`65 -> 130` special power when `CurrentHP(DEF) <= 0.5 * MaxHP(DEF)`, on `Dewgong`), `venoshock` (`65 -> 130` when defender is poisoned or badly poisoned, on `Muk`), and `solar-beam` (`120` in `Weather.SUN`, `60` otherwise, on `Ninetales`; reworked into a two-turn Charge move in `#57`).
4. **Dynamic `Probability(INumber)` & `Guillotine` Level Rules (`#29`):** `Probability(INumber)` (and `Probability(INumber, Random)`) clamps evaluated probability to `[0.0, 1.0]` and requires a `Battle` input (`IllegalArgumentException` otherwise). `guillotine` checks `WithPrecondition(Geq(Level(ATK), Level(DEF)))` and scales accuracy via `(Level(ATK) - Level(DEF) + 30) / 100`.
5. **`Or` & Granular `Is*` Conditions (`#30`):** `StatusConditionsTest` tests all six `Is*` leaves (`IsParalyzed`, `IsBurned`, `IsAsleep`, `IsFrozen`, `IsPoisoned`, `IsBadlyPoisoned`) and `Or` short-circuiting. `venoshock` doubles special base power (`65 -> 130`) via `ConditionalNumber(For(DEF, Or(IsPoisoned, IsBadlyPoisoned)), ...)` on `Muk`.
6. **Weather State, `HasWeather`, `SetWeather` (`#31`, extended in `#56`):** `Weather` (`NONE`, `SUN`, `RAIN`, `SANDSTORM`, `SNOW` — `HAIL` retired in `#56`), `Battle.getWeather()` / `setWeather()`, `HasWeather(Weather)` (`ICondition<Battle>`), and `SetWeather(Weather)` (`IEffect`) model battle-wide weather. `BattleEngine` persists weather across rounds and prints `Weather: <NAME>` when active (`!= NONE`). `sunny-day` and `solar-beam` are assigned to `Ninetales`, `drizzle` sets `Weather.RAIN` on `Lapras`, and Fase 5 (`#46`) added curated `rain-dance`, `sandstorm`, `hail`, and `snowscape` setters; `#56` adds 5-turn duration/expiry, effective-weather suppression, and `blizzard`/`hurricane`/`morning-sun`/`synthesis`/`moonlight`.
7. **1v1 & 2v2 Parties & Switching (`#32`):** `Party` holds one active `Battler` plus its bench (`getHealthyBench()`, `hasHealthyBench()`, `switchTo`, `replaceFaintedActive`, `isDefeated`). `Battle` keeps one `Party` per side (legacy 2-`Battler` constructors wrap single-member parties) and clears volatile round slots on switch. `BattleEngine` resolves a voluntary switch before the opponent's move, prompts the player to replace a fainted active while a healthy bench remains (auto-replacing for the CPU), and ends only when a whole party has fainted. `Main` prompts for 1v1 or 2v2 and delegates team picking to `RosterSelector`.
8. **Bench Condition, Forced Switch & `Roar` (`#33`):** `HasBenchPokemon(ITarget)` (`ICondition<Battle>`) checks `battle.getParty(target).hasHealthyBench()`, and `ForceSwitch(ITarget)` (`IEffect`) switches the target's active Pokémon to a conscious bench teammate (selecting via `Battle` RNG when multiple exist) and prints `"  <name> was dragged out!"` (or `"  But it failed!"`). `Battle` exposes `getParty(ITarget)` and `switchTarget(ITarget, int)`, while `BattleEngine` fires `onEntry` on mid-turn defender changes, syncs active references after each half-turn, and cancels the second half-turn if the defender was forced out. `roar` (Normal, priority `-6`, guarded by `WithPrecondition(new HasBenchPokemon(DEF), ...)`) is assigned to `Onix`.
9. **Per-Slot PP, `HasPP` & `Struggle` (`#34`):** `Battler` tracks `maxPp`/`currentPp` parallel to moves (legacy constructors default every slot to `Battler.DEFAULT_MAX_PP = 2`; catalog-loaded battlers receive authentic `pp` from `moves.json`). `HasPP(ITarget, int slot)` (`ICondition<Battle>`) reads `battle.getParty(target).getActive().hasPp(slot)`. `BattleEngine` prints `[n] Name (current/max)`, spends 1 PP per executed move (`spendPp` is a no-op for `struggle`), re-prompts on a 0-PP pick (`"  <move> has no PP left!"`), filters CPU choices to slots with PP, and falls back to `struggle` (Normal, Physical, 50 power, 1/4 max-HP recoil via `RecoilDamage(ATK, Quotient(MaxHP(ATK), Exactly(4)))`) when no PP remains (CPU always; player when no healthy bench exists).
10. **Declarative Hook-Bundle `Ability` System (`#35`–`#36`, expanded in `#45`):** `com.pokemon.abilities.Ability` is an immutable hook bundle (`slug`, `name`, `shortEffect`, `onEntry` `IEffect`, `blocksOhko` `ICondition<Battle>`, `survivesLethalHit` `ICondition<Battle>`, `isActive`/`isPassive`, `Ability.NEVER`, `Ability.active(...)`, `Ability.passive(...)`, `Ability.NONE` using `NoEffect.INSTANCE`; see `docs/adr/0001-declarative-hook-bundle-abilities.md` and `docs/wayfinder/WAYFINDER-MAP-4.md`). `AbilityRegistry` wires 3 Active Abilities (`sturdy` on `Onix`, `intimidate` on `Pidgeot`, `drizzle` on `Lapras`) and resolves all other cataloged abilities in `abilities.json` as Passive Catalog Abilities. `OHKO` checks `blocksOhko`; `FormulaDamage` and `DirectDamage` clamp lethal hits from full HP to `maxHp - 1`, record the clamped damage via `recordAttackDamage` (`DirectDamage` attributes only when the target is not the attacker), and print `"  <name> endured the hit!"`. `BattleEngine` fires `onEntry` at battle start, voluntary switch, forced switch, and faint replacement (faster-first by `getEffectiveSpeed()` with seeded `nextBoolean()` tie-break).
11. **Escalating `Cascade` & Authentic `TripleKick` (`#37`–`#38`):** `Cascade` adds `Cascade(int maxHits, IntFunction<IAttempt> stepFactory)` alongside `Cascade(IAttempt...)` and `Cascade(List<IAttempt>)`, stopping immediately on a miss or defender faint. `triple-kick` uses 3 physical steps at 90% accuracy with escalating base power `10 -> 20 -> 30` (on `Machop`). Completed Fase 4 at 16 JUnit 5 test classes (107 tests); expanded to 23 classes (158 tests) in Fase 5.

### Fase 5 — JSON Catalog & PokéAPI Integration (completed, `#39`–`#49`)

- **PokéAPI v2 Audit (`#40`):** Primary-source payload and snapshot audit recorded in [`docs/research/pokeapi-v2-payload-audit.md`](docs/research/pokeapi-v2-payload-audit.md) established three-tier `pokemon-species` -> default `pokemon` resolution, ASCII slug identity, and offline snapshot sizing.
- **Gson Runtime & Uber-JAR Packaging (`#41`):** `com.google.code.gson:gson` (`2.11.0`) is the sole runtime dependency in `pom.xml`, and `maven-shade-plugin` (`3.6.0`, `Main-Class: com.pokemon.Main`, `createDependencyReducedPom=false`) packages `target/PokemonOOP-1.0-SNAPSHOT.jar` as a self-contained runnable uber-JAR.
- **Normalized JSON Catalog, ADR-0002 & `pokemon.csv` Retirement (`#42`, `#44`):** Locked the normalized schemas under `src/main/resources/data/{pokemon,moves,abilities}.json` in [`docs/adr/0002-normalized-json-catalog-and-identity.md`](docs/adr/0002-normalized-json-catalog-and-identity.md) and root [`GLOSSARY.md`](GLOSSARY.md). Added `MoveCategory.STATUS` (guarded in `FormulaDamage`), immutable catalog records (`Catalog`, `PokemonEntry`, `MoveEntry`, `AbilityEntry`, `MoveMeta`, `StatChange`, `BaseStats`), strict Gson loading/validation (`Catalog.loadFromClasspath()`), lowercase kebab-case registry slugs, authentic catalog `pp`, and permanently deleted `src/main/resources/pokemon.csv`.
- **Full JSON Ability Catalog & Passive Catalog Abilities (`#45`):** Added `NoEffect.INSTANCE`, `Ability` catalog metadata (`slug`, `shortEffect`, `isActive`/`isPassive`, `Ability.NEVER`, `Ability.active(...)`, `Ability.passive(...)`), `Catalog.loadAbilitiesFromClasspath()` / `loadAbilities(Reader)`, and full `abilities.json` binding in `AbilityRegistry` (`keys()`, `activeKeys()`, `loadCatalog(...)`, resolving 3 Active Abilities and 312 Passive Catalog Abilities cleanly with zero nulls).
- **Hybrid DSL Move Compiler & ADR-0003 (`#43`, `#46`):** Locked the strict 3-tier contract in [`docs/adr/0003-hybrid-dsl-move-compiler.md`](docs/adr/0003-hybrid-dsl-move-compiler.md) and implemented `CompilationStatus` (`CURATED`, `COMPILED`, `UNSUPPORTED`), `CompiledMove`, and `MoveCompiler` in `com.pokemon.data`. `MoveRegistry` resolves the 57 curated overrides first (38 Fase 4 moves + `rain-dance`, `sandstorm`, `hail`, `snowscape`, `blizzard`, `hurricane`, `morning-sun`, `synthesis`, `moonlight`, plus `hyper-beam`, `giga-impact`, `fly`, `dig`, `dive`, plus `#60` unique variable/fixed-damage moves `seismic-toss`, `night-shade`, `mirror-coat`, `facade`, `hex`), strictly compiles 100%-expressible catalog entries into pure `com.pokemon.api` object graphs (single-hit and multi-hit `Combo` damage with `critRate` and `flinchChance`, dual `+`/`-` category normalization, `RecoilDamage`, 5 major-status `ailment` with inferred `WithApplicability` outside `WithPrecondition`, `heal`, `damage+ailment`, `damage+heal`, `ohko`, status/damaging `force-switch`, 7-stat `StatStageChange`, and multi-turn `Charge`/`Recharge`/`SEMI_INVULNERABLE` moves via `PendingAction`), and falls back to an inert guaranteed `Move(..., Attempt(NoEffect.INSTANCE), priority)` for `UNSUPPORTED` moves (`MoveRegistry.getCompiled(...)`, `curatedKeys()`, `curatedOverrides()`, `loadCatalog(...)`, `Catalog.loadMovesFromClasspath()`, `Catalog.loadMoves(Reader)`).
- **PokéAPI HTTP Client, Disk Cache & `--sync-pokeapi` (`#47`):** Implemented `PokeApiTransport` (injectable offline test seam), `PokeApiDiskCache` (gitignored `.pokeapi-cache/`), `PokeApiClient` (JDK 27 `java.net.http.HttpClient` + Gson, zero new runtime dependencies), `PokeApiNormalizer`, and `PokeApiSyncService` (`Main --sync-pokeapi [--cache-dir <dir>] [--output-dir <dir>] [--max-species <n>] [--no-overrides]`). Preserves the 16 Fase 4 starter kits at sync time via `src/main/resources/data/curated-overrides.json` (never read at battle runtime).
- **Full Normalized Snapshot & Scalable CLI Roster Selection (`#48`):** Bundled the full PokéAPI v2 snapshot in `src/main/resources/data/{pokemon,moves,abilities}.json` (**1,025 Pokémon Forms**, **920 moves** / 327 playable, **315 abilities**), verified offline load performance and smoke execution across all 1,025 battlers in `FullCatalogIntegrityTest`, added `PokemonLoader.toBattler(PokemonEntry, Catalog)`, and introduced `RosterSelector` in `com.pokemon` (16-starter quick-list `[1-16]`, `#<dex>` lookup, exact/substring name/slug search with disambiguation, 20-entry `page <n>` browsing, and deterministic `random` picks across 1v1 & 2v2 `--seed` battles; `RosterSelectorTest`).
- **Final Fase 5 Documentation Sync (`#49`):** Synchronized `AGENTS.md`, `CONTEXT.md`, and `FINDINGS.md` against `HEAD` (23 JUnit 5 classes, 158 passing tests).

### Known edge cases & scope limits

- All species in `src/main/resources/data/pokemon.json` are Level 50, so `guillotine`'s `< Lv` failure and `> 30%` scaling branches are verified in JUnit rather than from catalog matchups.
- Weather uses a fixed 5-turn duration for every weather condition (no held-item extensions such as Damp Rock or Utility Umbrella); held items are out of scope.
- The CPU does not switch voluntarily, and party sizes above 2 are out of scope.
- Alternate mechanical Forms (`id >= 10001`), volatile ailments, terrains/Trick Room, side hazards/screens, and uncurated unique moves are deferred to a follow-up post-Fase-5 Wayfinder map (per ADR-0002 and ADR-0003); 7-stat stages are implemented in `#54`, critical hits/flinch in `#55`, and canonical weather rules in `#56`; five curated `unique` variable/fixed-damage moves (`seismic-toss`, `night-shade`, `mirror-coat`, `facade`, `hex`) are wired in `#60`. `UNSUPPORTED` moves compile to inert `Attempt(NoEffect)` moves and are excluded by `--sync-pokeapi` unless a species has zero playable moves.

### `LastDamageDealt` is targetless — as the video concludes

`LastDamageDealt` (`numbers/LastDamageDealt.java`) returns `battle.getLastDamageDealt()` without asking *whose* damage. At 49:43 he says it "probably shouldn't take a target. It should just be last damage dealt within the battle. You know, you decide." The leaf matches that reading, and is actively used in `counter`.

### Additions that are not deviations

`TypeChart`, the full status set, `Ability` / `AbilityRegistry`, `Weather`, `Party`, per-slot PP, `Catalog` (`src/main/resources/data/*.json`), `MoveCompiler`, `PokeApiSyncService`, `PokemonLoader`, `RosterSelector`, `BattleEngine`, end-of-round residual damage, and the terminal UI are not in the videos. They are the game around the DSL. Keep them out of the DSL's type map: a new *rule* may belong in the engine or the type chart, while a new *move or ability mechanic* belongs in an `IMove` or `Ability` composition.

The DSL itself should not change. If the API needs a new mechanic, add an implementation of an existing interface; if it only needs new data, add or refresh a catalog loader. That boundary is the point of the design.

## Adding a move

1. Standard cataloged moves in `src/main/resources/data/moves.json` compile automatically at load time via `MoveCompiler` (`COMPILED` when 100% expressible by existing DSL primitives; `UNSUPPORTED` inert fallback otherwise).
2. For bespoke mechanics that require hand composition (variable power, custom preconditions, multi-hit escalation, weather), add a lowercase kebab-case slug entry in `MoveRegistry`'s curated overrides (`CURATED` always takes precedence while reading authentic `pp` from `moves.json`).
3. Reach for a new class only when the behaviour genuinely does not exist. A new `IEffect`, `ICondition`, or `INumber` belongs in its package and gets one method.
4. Avoid `null`: use `NoEffect.INSTANCE` for an empty slot and the one-argument `ConditionalEffect` constructor for an empty else-branch.
5. Decorated moves: keep `WithApplicability` outside and `WithPrecondition` inside when combining type immunity with battle preconditions.

## Adding a Pokémon

Add a `PokemonEntry` object to `src/main/resources/data/pokemon.json` (or regenerate the full snapshot via `--sync-pokeapi`) and ensure any referenced move or ability slugs exist in `src/main/resources/data/moves.json` and `src/main/resources/data/abilities.json`:

```json
{
  "speciesId": 133,
  "speciesSlug": "eevee",
  "formSlug": "eevee",
  "isDefaultForm": true,
  "displayName": "Eevee",
  "types": ["NORMAL"],
  "baseStats": { "hp": 55, "attack": 55, "defense": 50, "spAttack": 45, "spDefense": 65, "speed": 55 },
  "abilitySlug": "run-away",
  "moves": ["tackle", "quick-attack", "body-slam", "recover"]
}
```

`Catalog.loadFromClasspath()` validates schema version (`1`), uniqueness, `Element` enum values, move references, and ability references at load time. Move slugs resolve through `MoveRegistry` (`CURATED` -> `COMPILED` -> `UNSUPPORTED` inert fallback; unknown slugs throw `IllegalArgumentException`). Ability slugs with active hooks in `AbilityRegistry` load their Active Ability hook bundle, while all other cataloged slugs load as Passive Catalog Abilities (`Ability.passive(slug, displayName, shortEffect)` using `NoEffect.INSTANCE` and `Ability.NEVER`, or `Ability.NONE` when `abilitySlug` is `null`).

## Architecture Decision Records & Glossary

- **ADR-0001:** [docs/adr/0001-declarative-hook-bundle-abilities.md](docs/adr/0001-declarative-hook-bundle-abilities.md) — Declarative immutable hook-bundle `Ability` model (`onEntry`, `blocksOhko`, `survivesLethalHit`) with `Ability.NONE` and zero name/type branching.
- **ADR-0002:** [docs/adr/0002-normalized-json-catalog-and-identity.md](docs/adr/0002-normalized-json-catalog-and-identity.md) — Normalized JSON catalog schemas (`src/main/resources/data/{pokemon,moves,abilities}.json`), `camelCase` JSON fields, lowercase ASCII kebab-case slugs, `UPPER_SNAKE_CASE` closed Java enums (`Element`, `MoveCategory`), one default mechanical Form per Species (`1..1025`, keyed by `formSlug`), raw `baseStats` with Level-50 load-time scaling, authentic catalog `pp`, Passive Catalog Ability fallback, offline Snapshot vs. `--sync-pokeapi` disk Cache (`.pokeapi-cache/`), sync-time `curated-overrides.json`, and retirement/deletion of `pokemon.csv` in `#44`.
- **ADR-0003:** [docs/adr/0003-hybrid-dsl-move-compiler.md](docs/adr/0003-hybrid-dsl-move-compiler.md) — Strict 3-tier Hybrid DSL Move Compiler (`CURATED`, `COMPILED`, `UNSUPPORTED`; no partial/degraded compilation): 57 curated overrides (since `#60`: 38 Fase 4 moves + 4 weather setters + 5 weather-modified moves + 5 multi-turn moves + 5 unique variable/fixed-damage moves), exact compilation of expressible catalog moves, and inert `Attempt(NoEffect.INSTANCE)` fallback for `UNSUPPORTED` moves (filtered out by `--sync-pokeapi` unless a species has 0 playable moves).
- **Domain vocabulary:** [GLOSSARY.md](GLOSSARY.md) — Canonical living domain language (`Species`, `Form`, `Cosmetic Form`, `Catalog`, `Snapshot`, `Cache`, `Active Ability`, `Passive Ability`, `Curated Move`, `Compiled Move`, `Unsupported Move`).
- **Fase 6 audit (`#51`):** [docs/research/fase-6-mechanics-and-ability-audit.md](docs/research/fase-6-mechanics-and-ability-audit.md) — Primary-source audit of all 920 moves and 315 abilities (**212 Fase 6 Active / 103 Fase 7+ Passive**), `MoveFlags` Option B recommendation for ADR-0005, and 17 impacted JUnit 5 test classes for `F6-03`–`F6-10`. Also records the live `moves.json` hyphenated-category (`damage-ailment`, `damage-lower`, `damage-raise`, `damage-heal`) vs. `MoveCompiler` plus-label mismatch (175 catalog rows currently unreachable).

## Fase 6 Combat Pipeline & Ability Hook Contracts (ADR-0004 & ADR-0005)

- **ADR-0004 (`docs/adr/0004-combat-pipeline-stat-stages-and-move-queue.md`):** Locks the 7-stat `[-6, +6]` stage model (retiring flat `AttackStatChange` in favor of `StatStageChange`), Gen VII–IX crits (`1.5x`, `Sniper 2.25x`, `1/24..1/1`) and canonical 7-step `Battle.Random` draw order, Burn `0.5x` physical penalty in `FormulaDamage`, status type-immunities inside status `IEffect`s, opponent-only `LastDamageDealt` (+ `lastDamageCategory`), faint-safe EOT order, unified Gen IX `Weather.SNOW` (retiring `Weather.HAIL`, 5-turn duration, `Cloud Nine`/`Air Lock` suppression), `PendingAction` Move Queue (`CHARGE`/`RECHARGE`/`SEMI_INVULNERABLE`), and dual-accept `+`/`-` category normalization in `MoveCompiler`.
- **ADR-0005 (`docs/adr/0005-holder-aware-ability-hooks-and-move-flags.md`):** Extends ADR-0001 with immutable holder-aware `Ability` + `Ability.Builder` across 10 typed hook families, `Mold Breaker`/`Teravolt`/`Turboblaze` bypass (`ignorableByMoldBreaker`), static `com.pokemon.data.MoveFlags` registry under `schemaVersion: 1`, locked **215 Fase 6 Active / 100 Fase 7+ Passive** ability split (activating `soundproof`, `bulletproof`, and `damp`), and CLI ability display in `RosterSelector`, battle HUD, and hook logs.
- **Domain Glossary (`GLOSSARY.md`):** Added `Ability Hook`, `Move Flag`, `Stat Stage`, `Effective Stat`, `Critical Hit`, `Flinch`, `Pending Action`, and `Weather Duration`.

### Fase 6 Engine Hardening (`#53`)

- **Damage attribution:** `Battle` tracks `lastDamageCategory` (default `MoveCategory.STATUS`) alongside `lastDamageDealt`, with `recordAttackDamage(double, MoveCategory)` and `clearLastDamage()`. `FormulaDamage`, opposing `DirectDamage`, and opposing `OHKO` KOs record offensive damage/category; immunities, blocked OHKOs, `RecoilDamage`, and `CrashDamage` clear or never write attribution.
- **Recoil & Counter:** `RecoilDamage` applies self-inflicted recoil (Double-Edge, Struggle, negative-drain recoil) without touching `lastDamageDealt`. `HasLastDamageCategory` (`ICondition<Battle>`) plus `LastDamageDealt >= 1.0` gates `counter` to `MoveCategory.PHYSICAL`; `psywave` uses `MoveCategory.SPECIAL`.
- **Status type-immunities & Burn penalty:** Burn refuses Fire-types, Freeze refuses Ice-types, Poison/BadlyPoison refuse Poison- and Steel-types, Paralysis refuses Electric-types, and all status effects ignore fainted targets. `thunder-wave` applicability blocks Ground and Electric; `toxic` applicability blocks Poison and Steel. `FormulaDamage` applies the `0.5x` Burn penalty to physical damage only.
- **Switch-out & faint-safe EOT:** `Battler.resetTransientStateOnSwitchOut()` resets the Toxic escalation counter (badly poisoned returns to 1) on voluntary switch and faint replacement; `Battle.resetVolatileState()` also clears `lastDamageCategory`. `BattleEngine.applyEndOfRoundDamage()` ticks only non-fainted active battlers in speed order and stops before/after each tick once either party is defeated, preventing false draws.
- **Tests:** `EngineHardeningTest` covers all 9 hardening cases; full suite is 24 JUnit 5 classes / 167 passing tests.

### Fase 6 7-Stat Stage System (`#54`)

- **Canonical 7-stat stages:** `Stat` (`ATTACK`, `DEFENSE`, `SP_ATTACK`, `SP_DEFENSE`, `SPEED`, `ACCURACY`, `EVASION`) and `Battler` store transient stages in `[-6, +6]` (`getStatStage`, `modifyStatStage` returning the applied delta, `resetStatStages`; cleared on switch-out). Combat stages use `(2 + s) / 2` / `2 / (2 - s)` and net accuracy uses `(3 + net) / 3` / `3 / (3 - net)` with `net = ACC - EVA` clamped to `[-6, +6]`; effective ATK/DEF/SPA/SPD/SPE floor at 1 (Speed applies the stage then halves under paralysis). `getEffectiveAttack`/`Defense`/`SpAttack`/`SpDefense`/`Speed` are the combat readouts; `MoveCategory` feeds them to `FormulaDamage`.
- **`StatStageChange` replaces `AttackStatChange`:** `StatStageChange(ITarget, Stat, INumber|int)` clamps to `[-6, +6]` and prints canonical rise/fall (`rose!`, `rose sharply!`, `rose drastically!`; `fell!`, `fell harshly!`, `fell severely!`) or boundary (`won't go any higher!/lower!`) messages. `MoveRegistry` (`swords-dance` +2 guaranteed, plus `recover`, `pain-split`, `sunny-day`, `struggle`, `roar`, `rain-dance`, `sandstorm`, `hail`, `snowscape` as guaranteed attempts) and `AbilityRegistry` (`intimidate` -1 Attack stage) use it; `MoveCompiler` compiles Attack stat moves with `StatStageChange(..., Stat.ATTACK, stages)`.
- **Accuracy/evasion & guaranteed-hit moves:** `Probability` adds `isFixedChance()`, `getBaseChance()`, and `checkScaled(Battle, double)`; `Attempt` and `Combo` scale fixed `Probability` accuracy by `Battler.getAccuracyMultiplierAgainst(defender)`, while dynamic `Probability(INumber)` (e.g. `guillotine`) and `AlwaysHit.INSTANCE` bypass ACC/EVA stages. `Attempt.guaranteed(...)` builds guaranteed-hit attempts, and `MoveCompiler.buildAccuracy` maps `accuracy == null` to `AlwaysHit.INSTANCE`, `>= 100` to `Probability(1.0)`, `0` to `Probability(0.0)`, and other values to `accuracy / 100.0`.
- **Tests:** `StatStageTest` adds 30 tests covering all 7 stats, clamping, effective stat multipliers, turn-order Speed stages, accuracy/evasion scaling and guaranteed hits; full suite is 25 JUnit 5 classes / 197 passing tests.

### Fase 6 Critical Hit & Flinch Mechanics (`#55`)

- **Critical hit stages & RNG order:** `FormulaDamage` accepts an optional `critRate` (default `0`, negative rejected), exposing `getCritRate()` and `critChanceForStage(int)` with Gen VI+ rates (`0 -> 1/24`, `1 -> 1/8`, `2 -> 1/2`, `3+ -> 1/1`). Following ADR-0004, the crit roll (`battle.nextDouble()`) runs per hit before the `0.85..1.00` variance draw; `critRate >= 3` guarantees a crit without consuming a crit draw, and type-immune hits return before any RNG draw and clear the critical flag. A critical hit applies `CRITICAL_HIT_MULTIPLIER = 1.5`, logs `  A critical hit!`, and sets `Battle.isLastHitWasCritical()` (cleared by `clearLastDamage()`, `Battle.resetVolatileState()`, and immune hits).
- **Crit-aware stat stages:** `Battler` exposes `getEffectiveAttack`/`Defense`/`SpAttack`/`SpDefense(boolean criticalHit)`. On a crit, negative offensive stages (`ATK`/`SPA < 0`) and positive defensive stages (`DEF`/`SPD > 0`) are ignored, while positive offensive boosts, negative defensive drops, and Burn's `0.5x` physical penalty are preserved. `MoveCategory` forwards crit-aware `attackStat`/`defenseStat` (plus `offensiveStat`/`defensiveStat` aliases) to those getters.
- **Curated high-crit moves:** `karate-chop` and `cross-chop` use `critRate = 1` (`1/8` crit chance).
- **Flinch:** `Battler` stores transient `flinched` state (`isFlinched`, `setFlinched`, `clearFlinch`), cleared on switch-out (`resetTransientStateOnSwitchOut`) and at the end of every round (`BattleEngine.clearTurnFlinches`). The declarative `Flinch(ITarget)` `IEffect` sets flinch only on a surviving target that took positive damage (`getLastDamageDealt() > 0`), skipping fainted or immune/zero-damage hits. `BattleEngine.executeHalfTurn` checks flinch after Freeze and before Paralysis: a flinched battler clears the flag, prints `"<name> flinched and couldn't move!"`, and returns without spending PP or rolling paralysis; flinch inflicted by a slower second-half battler never leaks into the next turn.
- **Tests:** `CritAndFlinchTest` adds 11 seeded tests covering stage rates, ADR-0004 RNG order, `1.5x` damage and log line, stage bypass/Burn, curated high-crit rate, immunity RNG skip, `Flinch` guards and switch reset, turn cancellation/PP preservation, and slower-flinch clearing; updated deterministic seeds/damage expectations in `Fase1EdgeCaseTest`, `WeatherTest`, `FormulaDamageCategoryTest`, and `VideoDslMovesTest`. Full suite is 26 JUnit 5 classes / 208 passing tests.

### Fase 6 Canonical Weather Rules (`#56`)

- **Gen IX `Weather.SNOW` & 5-turn duration:** `Weather` now has `NONE`, `SUN`, `RAIN`, `SANDSTORM`, `SNOW` (`HAIL` retired; legacy `hail` slug maps to `Weather.SNOW`). Each active weather lasts `Weather.DEFAULT_DURATION = 5` rounds with canonical `expiryMessage()`, `damageMultiplier(Element)`, `defenseMultiplier(Battler, MoveCategory)`, `dealsChipDamage(Battler)`, and `chipMessage(Battler, int)`. `Battle` adds `weatherTurnsRemaining`, `getEffectiveWeather()`, `getWeatherTurnsRemaining()`, `setWeather(Weather, int)`, and `tickWeather()` (returns the expired `Weather` or `NONE`).
- **Redundant weather guard & raw vs. effective checks:** `SetWeather` prints `  But it failed!` and leaves the remaining duration untouched when the raw weather already matches; `MoveRegistry.weatherSetterMove(...)` wraps setters in `WithPrecondition(Not(HasWeather.raw(weather)), ...)`. `HasWeather(Weather)` checks `Battle.getEffectiveWeather()` by default; `HasWeather.raw(Weather)` checks raw battlefield weather (used by weather setters and `AbilityRegistry.drizzle`).
- **Cloud Nine / Air Lock suppression:** `Ability` adds `negatesWeather` (`Ability.weatherSuppressing(slug, name, shortEffect)`); `Battle.getEffectiveWeather()` returns `Weather.NONE` while either active battler negates weather. Suppressed weather still counts down and expires normally.
- **Damage, defense, healing & accuracy moves:** `FormulaDamage` applies weather `damageMultiplier` after STAB/type effectiveness and weather `defenseMultiplier` to the defender stat (crits do not bypass weather defense). `SANDSTORM` deals 1/16 max-HP EOT chip to non-Rock/Ground/Steel battlers and gives Rock 1.5x Sp. Def (special only); `SNOW` deals no chip and gives Ice 1.5x Def (physical only). New generic `ConditionalCondition<T>` resolves nested branches; `Attempt.rollAccuracy` resolves it so 100%-accuracy branches (`AlwaysHit`) bypass ACC/EVA and consume no RNG. Curated `blizzard` (AlwaysHit in Snow bypassing ACC/EVA, else 70%), `hurricane` and `thunder` (AlwaysHit in Rain, 50% in Sun, 70% otherwise), and `morning-sun`/`synthesis`/`moonlight` (2/3 max HP in Sun, 1/2 in clear weather, 1/4 in other weather). `solar-beam` is a `ConditionalAttempt` (since `#57`): it fires immediately at 120 power in `SUN`, otherwise charges on Turn 1 and releases on Turn 2 (120 in `SUN`/`NONE` effective weather, 60 otherwise); `sun`/`rain` scale Fire/Water damage by 1.5x and the opposing element by 0.5x.
- **Engine integration:** `BattleEngine` tracks `weatherTurnsRemaining` across round battles via `applyWeatherTo(Battle)`/`syncWeatherFrom(Battle)`. End-of-round order is: (1a) effective-weather chip in speed order, (1b) `tickWeather()` expiry message, (2) Burn/Poison/Toxic residual. Status display prints `Weather: <NAME> (<n> turn(s) left)`.
- **Tests:** `WeatherTest` expanded from 6 to 25 tests covering duration/expiry for all four weathers, redundant guard, Sandstorm chip/immunities/Rock Sp. Def, Snow no-chip/Ice Def/Blizzard, cloud-nine suppression, Sun/Rain damage scaling, Thunder/Hurricane accuracy, Solar Beam halving, healing moves, and determinism-safe shared-RNG accuracy sampling. Full suite is 26 JUnit 5 classes / 227 passing tests.

### Fase 6 Multi-Turn Move Queue (`#57`)

- **`MoveFlags` registry (`com.pokemon.data`):** Immutable static flag registry under `schemaVersion: 1` (ADR-0005 §3) with `MoveFlag` enum (`CONTACT`, `PUNCH`, `BITE`, `SLICING`, `AURA_PULSE`, `SOUND`, `WIND`, `RECOIL`, `BULLET_BALL_BOMB`, `EXPLOSION`, `HITS_AIRBORNE`, `HITS_UNDERGROUND`, `HITS_UNDERWATER`) and `forSlug`, `forMoveName`, `toSlug`, `allSlugs`. Canonical counters: `HITS_AIRBORNE` (`thunder`, `hurricane`, `gust`, `twister`, `sky-uppercut`, `smack-down`, `thousand-arrows`), `HITS_UNDERGROUND` (`earthquake`, `magnitude`, `fissure`), `HITS_UNDERWATER` (`surf`, `whirlpool`).
- **Semi-invulnerable states:** `InvulnerabilityState` enum (`NONE` Null Object, `AIRBORNE`, `UNDERGROUND`, `UNDERWATER`, `VANISHED`) with `isInvulnerable()`, `isBypassedBy(Set<MoveFlag>)`, and `dodgeMessage(Battler)` (`"  <name> flew up high / burrowed underground / hid underwater / vanished instantly and avoided the attack!"`).
- **`PendingAction` slot (`com.pokemon.battle`):** Immutable per-battler Move Queue entry (`Phase`: `NONE`, `CHARGE`, `RECHARGE`, `SEMI_INVULNERABLE`; `PendingAction.NONE` sentinel; factories `charge(IMove)`, `recharge(IMove)`, `semiInvulnerable(InvulnerabilityState, IMove)` rejecting `NONE`; `isPresent()`, `getPhase()`, `getMove()`, `getInvulnerabilityState()`). `Battler` exposes `getPendingAction()`, `hasPendingAction()`, `setPendingAction(...)`, `clearPendingAction()`, `getInvulnerabilityState()`, and `canBeTargetedBy(Set<MoveFlag>)`; fainting (in `takeDamage` or `setCurrentHp`) and `resetTransientStateOnSwitchOut()` clear the pending action. `Battle.currentMoveSlug` is set by `Move.execute` via `MoveFlags.toSlug(name)` and cleared in `resetVolatileState()`.
- **Semi-invulnerability & self-targeting (`Attempt`, `Combo`):** Opponent-targeted attempts check `defender.canBeTargetedBy(MoveFlags.forSlug(battle.getCurrentMoveSlug()))` before the accuracy roll; uncountered attacks set `lastAttemptHit = false`, call `clearLastDamage()`, and print the defender's dodge message before accuracy. `Attempt.selfTargeted(...)` factories create guaranteed-hit attempts (`targetsDefender = false`, no RNG, ignore opponent invulnerability). Curated self/field-targeted pulls use `selfTargeted`: `swords-dance`, `recover`, weather setters (`rain-dance`, `sandstorm`, `hail`, `snowscape`), weather heals (`morning-sun`, `synthesis`, `moonlight`), the Solar Beam charge branch, the semi-invulnerable lift-off moves, and the internal `Recharge` action.
- **Queue DSL primitives:** `ConditionalAttempt(ICondition<Battle>, whenTrue, whenFalse)` (`IAttempt` branch resolved from `Battle` state); `QueuePendingAction(ITarget|default Attacker, PendingAction, announcementSuffix)` (`IEffect`) sets the target's pending action and optionally prints `"  <name> <suffix>"` (skips fainted targets); `Recharge.INSTANCE` (`IEffect`) prints `"  <name> must recharge!"`.
- **Engine lifecycle (`BattleEngine`):** If the player/CPU has a `PendingAction`, the round auto-commits `pendingAction.getMove()` via `RoundAction.ofPending(...)` without prompting, switching, or spending PP. `executeHalfTurn(battle, move, fromPending)` clears the pending action on sleep, freeze, flinch, or full-paralysis interruptions, clears it before executing the queued move (so `getInvulnerabilityState()` returns to `NONE`), suppresses the `"used"` line and PP deduction for `Phase.RECHARGE`, and fires `onEntry` if the defender changed mid-turn. `RoundAction` gains a `fromPending` flag.
- **Curated multi-turn moves (`MoveRegistry`):** `solar-beam` (`ConditionalAttempt`: immediate 120-power special hit in `SUN`, otherwise self-targeted charge queuing Turn-2 release with `"took in sunlight!"`; release is 120 in `SUN`/`NONE` effective weather, 60 otherwise); `hyper-beam` and `giga-impact` (150 power, 90%, queue `PendingAction.recharge(...)` only when damage landed via `LastDamageDealt >= 1.0`); `fly` (90 power, 95%, `AIRBORNE`, `"flew up high!"`), `dig` (80 power, 100%, `UNDERGROUND`, `"burrowed its way under the ground!"`), and `dive` (80 power, 100%, `UNDERWATER`, `"hid underwater!"`). Curated count 47 -> 52 (compiled 280 -> 275, playable stays 327).
- **Tests:** `MultiTurnMoveTest` adds 19 tests (4 nested classes) covering pending-action lifecycle, switch/faint/force-switch clearing, semi-invulnerable dodge checks and canonical counters, `MoveFlags` catalog integrity, Solar Beam charge/release, recharge queuing and connection gating, engine auto-execution without prompts/extra PP, and sleep/freeze/full-paralysis/flinch interruption. `WeatherTest` Solar Beam expectations updated for the new charge/weather semantics and `MoveRegistryTest` curation count updated to 52. Full suite is **27 JUnit 5 classes / 246 passing tests** (`mvn test`); `mvn -q clean package` and offline 1v1 `--seed 42` JAR smoke run (Ninetales vs Mareanie, win on Turn 4) succeed.

### Fase 6 Holder-Aware Ability Hook Architecture (`#58`)

- `AbilityContext` identifies the holder and opponent explicitly. `MoveContext` carries move metadata and flags, while `StatChangeContext` carries the source, stat and stage delta. `Ability.Builder` composes typed hooks with neutral defaults. `AbilityHooks` shares status, stat, healing and entry primitives.
- Combat attempts, damage, stat changes, entry, switching and end-of-round processing invoke the hooks. `Battle.canBypassDefenderAbility` provides the Mold Breaker bypass seam for abilities marked `ignorableByMoldBreaker`. Mold Breaker itself remains a passive catalog entry.
- `MoveFlags` records `CONTACT` for the supplied move table. `RosterSelector` and the battle HUD display ability names. The registry binds 52 active abilities and 263 passive catalog abilities. Of the 16 quick-pick starters, 14 have active abilities. Cursed Body and Hyper Cutter remain passive in the supplied registry.
- `HolderAwareAbilityTest` covers mirrored holders, hook families, contact, and CLI display. The complete suite passes 254 tests across 28 test classes. The shaded JAR and seeded offline smoke battle also passed.

### Fase 6 Complete Ability Catalog Coverage (`#59`)

- **215 Active / 100 Passive partition (ADR-0005):** `AbilityRegistry` activates **215 Fase 6 Active Abilities** across all 10 ADR-0005 hook families (15 of 16 quick-pick starters active; only Gengar's `cursed-body` stays Fase 7+ Passive), and leaves **100 Fase 7+ Passive Abilities** as neutral `Ability.passive(...)` entries. `own-tempo` remains active (blocking Intimidate per `#58` `HolderAwareAbilityTest`) while Doubles-only redirection `propeller-tail` stays passive to preserve the exact 215/100 split; `soundproof`, `bulletproof`, and `damp` are promoted via `MoveFlags`.
- **Extended `Ability.Builder` & engine seams:** Added holder-aware priority/action-gate (`modifyPriority`, `blocksIncomingPriority`, `canActThisTurn`, `actsLastInBracket`), element-rewrite (`modifyMoveElement`), crit-stage/crit-block (`modifyCritStage`, `blocksCrit`), accuracy/evasion bypass (`bypassesAccuracy`, `ignoresEvasion`, `ignoresTypeImmunity`, `ignoresStatusTypeImmunity`), Unaware stage-ignore (`ignoresTargetStatStages`, `ignoresAttackerStatStages`), indirect/recoil/drain/explosion guards, secondary-chance/suppression (`secondaryChanceMultiplier`, `blocksSecondaryEffects`, `suppressesSecondaryEffects`), stat-stage transform/reaction (`modifyStatStageDelta`, `onStatDrop`, `onFlinch`), and on-hit/on-KO/on-faint hooks with zero per-ability subclasses and zero `com.pokemon.api` changes. `Battle` adds a `mirrorArmorActive` reentrancy guard (matching `synchronizeActive`); `Battler` adds transient `turnsOnField`, `actedThisTurn`, `oncePerBattleAbilityUsed`, `getEffectiveStatIgnoringStages`, and `spendPp(IMove, int)`. `Ability.weatherSuppressing(...)` is preserved for compatibility.
- **Complete `MoveFlags` (`schemaVersion: 1`):** Populated all canonical flag categories (`CONTACT`, `PUNCH`, `BITE`, `SLICING`, `AURA_PULSE`, `SOUND`, `WIND`, `RECOIL`, `BULLET_BALL_BOMB`, `EXPLOSION`, `POWDER_SPORE`, `HEALING`, plus semi-invulnerable counters) and status/secondary slug sets derived from `moves.json`.
- **Tests:** Updated `AbilityRegistryTest` (215 active keys; passive fixture moved from `wonder-guard` to `cursed-body`) and added `CatalogAbilityCoverageTest`. Full suite is **29 JUnit 5 classes / 273 passing tests** (`mvn test`); `mvn -q clean package` and offline `--seed 42` smoke battle succeed.

### Fase 6 Expanded Move Compiler Coverage (`#60`)

- **`MoveCompiler` expansion (`com.pokemon.data`):** All 7 stat stages map to `StatStageChange` across `ATTACK`/`DEFENSE`/`SP_ATTACK`/`SP_DEFENSE`/`SPEED`/`ACCURACY`/`EVASION`; catalog categories normalize both `+` and `-` spellings (`damage-ailment` → `damage+ailment`, `damage-lower`, `damage-raise`, `damage-heal`); `critRate` feeds `FormulaDamage`; `flinchChance` queues chance-gated `Flinch`; `RecoilDamage` preserves `LastDamageDealt` attribution; and multi-turn Charge/Recharge/semi-invulnerable rows compile onto `PendingAction` (`solar-blade`, `bounce`, `phantom-force`, `shadow-force`). Exotic lock moves such as `sky-drop` remain `UNSUPPORTED`.
- **Curated `unique` moves (`MoveRegistry`):** Added `seismic-toss` (level fixed physical Fight damage; `Not(HasElement(GHOST))`), `night-shade` (level fixed special Ghost damage; `Not(HasElement(NORMAL))`), `mirror-coat` (2x last `SPECIAL` damage; `Not(HasElement(DARK))`), `facade` (70 → 140 physical power when attacker is burned/poisoned/badly poisoned/paralyzed), and `hex` (65 → 130 special power when defender has a major status). Curated count 52 → 57; compiled 275 → 519; playable 327 → **576 / 920 (62.6%)**; `UNSUPPORTED` **344**.
- **Tests & verification:** `MoveCompilerTest` expanded to 14 tests; `MoveRegistryTest` (5 tests) covers 57 curated moves and the 5 new behaviors; `FullCatalogIntegrityTest` (5 tests) adds the 920-move coverage report (`[MoveCompiler Coverage] total=920 | CURATED=57 | COMPILED=519 | PLAYABLE=576 (62.6%) | UNSUPPORTED=344`) and 1,025-species assigned-move smoke execution; `PokemonLoaderTest` excludes curated-only unique moves from starter reachability. Full suite **29 JUnit 5 classes / 282 passing tests** (`mvn test`); `mvn -q clean package` and offline 1v1 JAR `--seed 42` smoke battle succeed.

##### Fase 6 Closure & Cross-Feature Integration (#61)

* **Complete Fase 6 milestone (#50, `#51`–`#61`):** Closed `docs/wayfinder/WAYFINDER-MAP-6.md` with zero `com.pokemon.api` changes.
* **Catalog coverage:** **57 CURATED / 519 COMPILED / 576 playable (62.6%) / 344 UNSUPPORTED** across 920 catalog moves; **215 Fase 6 Active / 100 Fase 7+ Passive** across 315 catalog abilities (15/16 quick-pick starters active).
* **Verification:** `Fase6IntegrationTest` (9 cross-feature integration tests across 6 nested suites) brings the full suite to **30 JUnit 5 test classes / 291 passing tests** (`mvn test`), with `mvn -q clean package` and offline seeded 1v1 & 2v2 shaded JAR smoke battles succeeding.
* **Curated `flamethrower` secondary (#61):** The curated `flamethrower` override in `MoveRegistry` restored its 10% `Burn` secondary (`ConditionalEffect(Probability(0.10), Burn(DEF))`); Fire-type immunity is enforced by `AbilityHooks.applyMajorStatus` (verified by `Fase6IntegrationTest`).

## Reading order

1. This file.
2. Video 1 transcript, chapters `00:04`–`00:36` for the types and `01:00`–`01:06` for the two object graphs.
3. Video 2 transcript, chapters `00:40`–`36:16` for the pattern names.
4. `MoveRegistry`, `MoveCompiler`, and `AbilityRegistry`, with the transcripts open beside them.
