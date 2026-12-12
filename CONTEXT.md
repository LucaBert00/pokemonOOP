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
| Build | Maven (`pom.xml`), self-contained shaded executable JAR (`maven-shade-plugin`) |
| Entry point | `com.pokemon.Main` |
| Data | `src/main/resources/data/{pokemon,moves,abilities}.json` (1,025 Pokémon Forms, 920 moves, 315 abilities) |
| Registries | `MoveRegistry` (42 curated overrides + compiled/inert moves across 920 catalog entries), `AbilityRegistry` (315 cataloged kebab-case abilities from `abilities.json`: 3 active hook bundles + 312 Passive Catalog Abilities) |
| Dependencies | `com.google.code.gson:gson` (`2.11.0`) as the sole runtime dependency; JUnit 5 (`5.14.2`) is `test`-scoped |
| Tests | 23 JUnit 5 classes, 158 passing tests (`mvn test`) |

## Build and run

```bash
mvn -q clean package
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --seed 42
```

The JAR is Java 27 bytecode (`maven.compiler.release=27`); run it with Java 27 or newer. If `java` on `PATH` is an older JRE, use the JDK that Maven used (`"$JAVA_HOME/bin/java"` in bash, or `& "$env:JAVA_HOME\bin\java"` in PowerShell). `mvn -q compile` is enough to check that a change compiles. The program is interactive: choose `[1]` 1v1 or `[2]` 2v2, pick 1 or 2 Pokémon via `RosterSelector` (16-starter quick-list `[1-16]`, `#<dex>` / Dex ID lookup, exact/substring `<name/slug>` search with disambiguation, `page <n>` 20-entry pagination, or `random`), then pick a move `(current/max)` PP or switch each round. Pass `--seed <long>` (or `--seed=<long>`) for reproducible runs, or `--sync-pokeapi` to refresh `src/main/resources/data/*.json` via `.pokeapi-cache/`.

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

There is no `switch` on move names or ability names anywhere. `MoveRegistry` and `AbilityRegistry` map lowercase kebab-case slugs to object graphs built from the same handful of types, and `src/main/resources/data/pokemon.json` refers to moves and abilities by slug.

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
| **Decorator** | `WithPrecondition`, `WithApplicability` | Correct: same `IMove` interface, exactly one wrapped component, `WithApplicability` outer and `WithPrecondition` inner on `ThunderWave` and `WillOWisp`, delegating `priority()`. |
| **Command** | `IMove` is the command, `Battle` the receiver, `Battler` holds the commands, `BattleEngine` calls `execute` | Correct, with the video's own nuance: the holder and the caller are split across `Battler` and `BattleEngine`. |
| **Null Object** | `NoEffect` as default `onMiss` / `after` / `onFail` / `Ability.NONE.onEntry`, plus `Ability.NONE`, `MajorStatus.NONE`, `Weather.NONE` | Correct. Slots are never `null` and callers never special-case "nothing". |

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

### Fase 1 remediation contract

The Fase 1 fidelity and output corrections are implemented and verified both in the CLI (`#14`) and in deterministic JUnit 5 tests (`Fase1EdgeCaseTest`):

- Decorated move identity is read through the known `IMove` decorator chain, so the menu shows the inner `Move` name. `BattleEngine` prints the used line before execution, including when a decorator rejects the move.
- Applicability is the outer decorator and precondition is the inner decorator for `ThunderWave` and `WillOWisp`. Applicability therefore has failure precedence when both checks fail.
- `JumpKick` uses the distinct `CrashDamage` effect. On a miss it prints the crash line and applies half of the attacker's maximum HP as self-damage.
- `BodySlam` uses 100% accuracy, 85 power, and a separate 30% conditional paralysis effect.
- `Combo` performs one accuracy check, prints its animation before each applied hit, and reports the number of applied hits. `lastAttemptHit` remains the single accuracy-roll result.
- `Leq` and `Geq` support comparing two `INumber` expressions (`Leq(left, right)`, `Geq(left, right)`) as well as scalar thresholds (`Leq(number, threshold)`, `Geq(number, threshold)`).

### Fase 2 engine contracts (`#16`–`#24`)

- `Battle` owns a single seedable `java.util.Random` (wired via `--seed <long>` in `Main`), with zero `Math.random()` calls.
- `PokemonLoader` scales base stats to Level 50; `FormulaDamage` uses `MoveCategory.PHYSICAL` / `MoveCategory.SPECIAL`.
- `MajorStatus` enforces mutually exclusive major statuses (`NONE`, `PARALYSIS`, `BURN`, `FREEZE`, `POISON`, `BADLY_POISONED`, `SLEEP`); sleep lasts 1–3 turns with wake-up; residual burn/poison/toxic ticks run once per round end with escalating toxic counter (`1/16`, `2/16`, `3/16`...).
- `Drain` and `RestoreHP` guard healing on fainted or full-HP targets; `MoveRegistry.get` throws `IllegalArgumentException` on unknown keys.

### Fase 4 DSL & engine extensions (completed, `#25`–`#38`)

1. **Roster Reachability & `MoveRegistry.keys()` (`#26`):** `MoveRegistry.keys()` exposes all 38 registered keys; `PokemonLoaderTest` enforces that every slug except `struggle` is assigned to at least one species in `data/pokemon.json`. `Machop` keeps `jump-kick` and restores `cross-chop`; `pain-split` (`Gengar`), `self-destruct` (`Weezing`), `counter` (`Onix`), `psywave` (`Alakazam`), and `endeavor` (`Pidgeot`) are all playable in the CLI.
2. **Default-Accuracy `Attempt` Overloads & `WithPrecondition` Overloads (`#27`):**
   - `Attempt` provides four constructors:
     - `Attempt(String animationName, ICondition<Battle> accuracy, IEffect onHit, IEffect onMiss, IEffect after)`
     - `Attempt(String animationName, ICondition<Battle> accuracy, IEffect onHit)` (`onMiss`/`after` default to `NoEffect`)
     - `Attempt(String animationName, IEffect onHit)` (accuracy defaults to `new Probability<>(1.0)`, `onMiss`/`after` default to `NoEffect`)
     - `Attempt(String animationName, IEffect onHit, IEffect onMiss, IEffect after)` (accuracy defaults to `new Probability<>(1.0)`)
   - `WithPrecondition` provides both its 2-arg default-message constructor and its 3-arg custom-message overload.
3. **`Max` & `ConditionalNumber` Composites (`#28`):** `Max(INumber left, INumber right)` and `ConditionalNumber(ICondition<Battle> condition, INumber whenTrue, INumber whenFalse)` implement `INumber`; wired into `Psywave` (minimum 1 damage floor), `Brine` (`65 -> 130` special power when `CurrentHP(DEF) <= 0.5 * MaxHP(DEF)`, on `Dewgong`), `Venoshock` (`65 -> 130` when defender is poisoned or badly poisoned, on `Muk`), and `SolarBeam` (`120` in `Weather.SUN`, `60` otherwise, on `Ninetales`).
4. **Dynamic `Probability(INumber)` & `Guillotine` Level Rules (`#29`):** `Probability(INumber)` (and `Probability(INumber, Random)`) clamps evaluated probability to `[0.0, 1.0]` and requires a `Battle` input (`IllegalArgumentException` otherwise). `Guillotine` checks `WithPrecondition(Geq(Level(ATK), Level(DEF)))` and scales accuracy via `(Level(ATK) - Level(DEF) + 30) / 100`.
5. **`Or` & Granular `Is*` Conditions (`Venoshock`, `#30`):** `StatusConditionsTest` tests all six `Is*` leaves (`IsParalyzed`, `IsBurned`, `IsAsleep`, `IsFrozen`, `IsPoisoned`, `IsBadlyPoisoned`) and `Or` short-circuiting. `Venoshock` doubles special base power (`65 -> 130`) via `ConditionalNumber(For(DEF, Or(IsPoisoned, IsBadlyPoisoned)), ...)` on `Muk`.
6. **Weather State, `HasWeather`, `SetWeather` (`#31`):** `Weather` (`NONE`, `SUN`, `RAIN`, `SANDSTORM`, `HAIL`), `Battle.getWeather()` / `setWeather()`, `HasWeather(Weather)` (`ICondition<Battle>`), and `SetWeather(Weather)` (`IEffect`) model battle-wide weather. `BattleEngine` persists weather across rounds and prints `Weather: <NAME>` when active (`!= NONE`). `SunnyDay` and `SolarBeam` are assigned to `Ninetales`, and `Drizzle` sets `Weather.RAIN` on `Lapras`.
7. **1v1 & 2v2 Parties & Switching (`#32`):** `Party` holds one active `Battler` plus its bench (`getHealthyBench()`, `hasHealthyBench()`, `switchTo`, `replaceFaintedActive`, `isDefeated`). `Battle` keeps one `Party` per side (legacy 2-`Battler` constructors wrap single-member parties) and clears volatile round slots on switch. `BattleEngine` resolves a voluntary switch before the opponent's move, prompts the player to replace a fainted active while a healthy bench remains (auto-replacing for the CPU), and ends only when a whole party has fainted. `Main` prompts for 1v1 or 2v2 and picks 1 or 2 distinct Pokémon per side.
8. **Bench Condition, Forced Switch & `Roar` (`#33`):** `HasBenchPokemon(ITarget)` (`ICondition<Battle>`) checks `battle.getParty(target).hasHealthyBench()`, and `ForceSwitch(ITarget)` (`IEffect`) switches the target's active Pokémon to a conscious bench teammate (selecting via `Battle` RNG when multiple exist) and prints `"  <name> was dragged out!"` (or `"  But it failed!"`). `Battle` exposes `getParty(ITarget)` and `switchTarget(ITarget, int)`, while `BattleEngine` fires `onEntry` on mid-turn defender changes, syncs active references after each half-turn, and cancels the second half-turn if the defender was forced out. `Roar` (Normal, priority `-6`, guarded by `WithPrecondition(new HasBenchPokemon(DEF), ...)`) is assigned to `Onix`.
9. **Per-Slot PP, `HasPP` & `Struggle` (`#34`):** `Battler` tracks `maxPp`/`currentPp` parallel to moves (legacy constructors default every slot to `Battler.DEFAULT_MAX_PP = 2`; PP-aware constructors validate list size and non-negative values). `HasPP(ITarget, int slot)` (`ICondition<Battle>`) reads `battle.getParty(target).getActive().hasPp(slot)`. `BattleEngine` prints `[n] Name (current/max)`, spends 1 PP per executed move (`spendPp` is a no-op for `Struggle`), re-prompts on a 0-PP pick (`"  <move> has no PP left!"`), filters CPU choices to slots with PP, and falls back to `Struggle` (Normal, Physical, 50 power, 1/4 max-HP recoil via `DirectDamage(ATK, Quotient(MaxHP(ATK), Exactly(4)))`) when no PP remains (CPU always; player when no healthy bench exists).
10. **Declarative Hook-Bundle `Ability` System (`#35`–`#36`):** `com.pokemon.abilities.Ability` is an immutable hook bundle (`name`, `onEntry` `IEffect`, `blocksOhko` `ICondition<Battle>`, `survivesLethalHit` `ICondition<Battle>`) with `Ability.NONE` as the non-null default on `Battler` (see `docs/adr/0001-declarative-hook-bundle-abilities.md` and `docs/wayfinder/WAYFINDER-MAP-4.md`). `AbilityRegistry` registers `Sturdy` (`Onix`: blocks OHKO and survives lethal hits from full HP at 1 HP), `Intimidate` (`Pidgeot`: `AttackStatChange(Defender, -15)`), and `Drizzle` (`Lapras`: guarded `SetWeather(RAIN)`). `OHKO` checks `blocksOhko`; `FormulaDamage` and `DirectDamage` clamp lethal hits from full HP to `maxHp - 1`, record the clamped damage in `lastDamageDealt`, and print `"  <name> endured the hit!"`. `BattleEngine` fires `onEntry` at battle start, voluntary switch, forced switch, and faint replacement (faster-first by `getEffectiveSpeed()` with seeded `nextBoolean()` tie-break). Originally loaded via 15-column `pokemon.csv` (retired in `#44` in favor of `src/main/resources/data/*.json`).
11. **Escalating `Cascade` & Authentic `TripleKick` (`#37`) + Doc Sync (`#38`):** `Cascade` adds `Cascade(int maxHits, IntFunction<IAttempt> stepFactory)` alongside `Cascade(IAttempt...)` and `Cascade(List<IAttempt>)`, stopping immediately on a miss or defender faint. `TripleKick` uses 3 physical steps at 90% accuracy with escalating base power `10 -> 20 -> 30` (on `Machop`). All 16 JUnit 5 test classes (107 tests) pass, and `AGENTS.md`, `CONTEXT.md`, and `FINDINGS.md` are synchronized with `HEAD`.

### Known edge cases & scope limits

- `CrashDamage` writes self-inflicted crash damage to `battle.setLastDamageDealt(dmg)`, so if the faster attacker misses `JumpKick` and survives while the defender uses `Counter` in the same round, `Counter` reads the crash damage as `LastDamageDealt`.
- All species in `src/main/resources/data/pokemon.json` are Level 50, so `Guillotine`'s `< Lv` failure and `> 30%` scaling branches are verified in JUnit rather than from catalog matchups.
- `Weather` has no turn-duration counter (persists until overwritten); `SUN` (`SunnyDay`, `SolarBeam`) and `RAIN` (`Drizzle`) are wired, while `SANDSTORM` and `HAIL` have enum/condition/effect support without dedicated moves yet.
- The CPU does not switch voluntarily, and party sizes above 2 are out of scope.

### `LastDamageDealt` is targetless — as the video concludes

`LastDamageDealt` (`numbers/LastDamageDealt.java`) returns `battle.getLastDamageDealt()` without asking *whose* damage. At 49:43 he says it "probably shouldn't take a target. It should just be last damage dealt within the battle. You know, you decide." The leaf matches that reading, and is actively used in `Counter`.

### Additions that are not deviations

`TypeChart`, the full status set, `Ability` / `AbilityRegistry`, `Weather`, `Party`, per-slot PP, `Catalog` (`src/main/resources/data/*.json`), `PokemonLoader`, `BattleEngine`, end-of-round residual damage, and the terminal UI are not in the videos. They are the game around the DSL. Keep them out of the DSL's type map: a new *rule* may belong in the engine or the type chart, while a new *move or ability mechanic* belongs in an `IMove` or `Ability` composition.

## Adding a move

1. Compose it in the static block of `MoveRegistry` from existing parts.
2. Give it a lowercase kebab-case slug; that slug is what `src/main/resources/data/moves.json` and `pokemon.json` store.
3. Reach for a new class only when the behaviour genuinely does not exist. A new `IEffect`, `ICondition` or `INumber` belongs in its package and gets one method.
4. Avoid `null`: use `NoEffect` for an empty slot and the one-argument `ConditionalEffect` constructor for an empty else-branch.
5. Decorated moves: keep `WithApplicability` outside and `WithPrecondition` inside when combining type immunity with battle preconditions.

## Adding a Pokémon

Add a `PokemonEntry` object to `src/main/resources/data/pokemon.json` (and ensure any referenced move or ability slugs exist in `src/main/resources/data/moves.json` and `src/main/resources/data/abilities.json`):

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
Catalog.loadFromClasspath() validates schema version, uniqueness, Element enum values, move references, and ability references at load time. Move slugs must exist in MoveRegistry; ability slugs with active hooks in AbilityRegistry load their hook bundle, while any other cataloged abilitySlug loads as a named Passive Ability (new Ability(displayName, new NoEffect()), or Ability.NONE when abilitySlug is null).

## Roadmap: Fase 5 — JSON Catalog & PokéAPI Integration (`#39`)

`src/main/resources/API.txt` points at [https://pokeapi.co/](https://pokeapi.co/). The primary-source payload and snapshot audit (`#40`) is recorded in [`docs/research/pokeapi-v2-payload-audit.md`](docs/research/pokeapi-v2-payload-audit.md) and establishes the inputs for `#42` (normalized schemas & ADR-0002) and `#43` (Hybrid DSL Move Compiler):

- **Three-tier identity:** enumerate `pokemon-species` (`1..1025`) and resolve battle stats/types/abilities/learnsets via `varieties[is_default == true].pokemon` (`1,351` total `pokemon` entries); key internally by ASCII slugs (`deoxys-normal`, `nidoran-f`, `mr-mime`) and store English `displayName` separately.
- **Offline snapshot over live runtime fetch:** build normalized JSON snapshots offline from `PokeAPI/api-data` (honoring PokéAPI's Fair Use Policy and Cloudflare WAF rules), packaged under `src/main/resources/data/` (`pokemon.csv` retired in `#44`). Estimated footprint is **~0.72–1.10 MB uncompressed** (**~195–325 KB** deflated inside the JAR).
- **Hybrid DSL compilation:** existing `com.pokemon.api` primitives compile **~48%–54%** of ~919 main-series moves at full fidelity (`damage`, major-status `ailment`/`damage+ailment`, `damage+heal`, `heal`, `ohko`, `force-switch`, Attack-only stat deltas, plus curated `MoveRegistry` overrides), with explicit fallbacks for unsupported categories and `meta == null` rows; `/ability/{id}` exposes prose only, so ability hooks remain declarative in `AbilityRegistry` (ADR-0001).
- **Packaging & JSON runtime (`#41`):** `com.google.code.gson:gson` (`2.11.0`) is configured as the sole runtime dependency in `pom.xml`, and `maven-shade-plugin` (`3.6.0`) packages `target/PokemonOOP-1.0-SNAPSHOT.jar` as a self-contained runnable uber-JAR (`Main-Class: com.pokemon.Main`), unblocking `#44`.
- **Normalized JSON Catalog & Cutover (`#44`):** `MoveCategory.STATUS` (guarded in `FormulaDamage`), immutable catalog records (`Catalog`, `PokemonEntry`, `MoveEntry`, `AbilityEntry`, `MoveMeta`, `StatChange`, `BaseStats`), Gson loader/validator (`Catalog.loadFromClasspath()`), lowercase kebab-case `MoveRegistry` & `AbilityRegistry` slugs, `PokemonLoader` cutover with authentic catalog `pp` and Passive Ability fallback, and permanent deletion of `src/main/resources/pokemon.csv` (17 JUnit 5 classes, 115 tests).
- **Full JSON Ability Catalog & Passive Fallback (`#45`):** `NoEffect.INSTANCE`, immutable `Ability` catalog metadata (`slug`, `shortEffect`, `isActive`/`isPassive`, `Ability.NEVER`, `Ability.active(...)`, `Ability.passive(...)`), `Catalog.loadAbilitiesFromClasspath()` / `loadAbilities(Reader)`, and full `abilities.json` binding in `AbilityRegistry` (`keys()` for all cataloged slugs, `activeKeys()` for active hook bundles, `loadCatalog(...)` for arbitrary JSON snapshots, and non-null Passive Catalog Ability resolution on every valid key).
- **Hybrid DSL Move Compiler (`#46`):** `CompilationStatus` (`CURATED`, `COMPILED`, `UNSUPPORTED`), `CompiledMove`, and `MoveCompiler` in `com.pokemon.data` resolve the 42 curated overrides first (all 38 Fase 4 moves + `rain-dance`, `sandstorm`, `hail`, `snowscape`), strictly compile supported `moves.json` entries into pure `com.pokemon.api` object graphs (`damage`, multi-hit `Combo`, negative-`drain` recoil, 5 major-status `ailment` with inferred `WithApplicability` outside `WithPrecondition`, `heal`, `damage+ailment`, `damage+heal`, `ohko`, status/damaging `force-switch`, and Attack-only stat changes), and fall back to an inert `Move(..., Attempt(NoEffect), priority)` for unsupported exotic moves (`MoveRegistry.getCompiled(...)`, `MoveRegistry.curatedKeys()`, `MoveRegistry.curatedOverrides()`, `MoveRegistry.loadCatalog(...)`, `Catalog.loadMovesFromClasspath()`, `Catalog.loadMoves(Reader)`, and `PokemonLoader.loadAll(Catalog)`).
- **PokéAPI HTTP Client, Disk Cache & `--sync-pokeapi` (`#47`):** `PokeApiTransport` (injectable offline test seam), `PokeApiDiskCache` (gitignored `.pokeapi-cache/`), `PokeApiClient` (Java 27 `java.net.http.HttpClient` + Gson, zero new runtime dependencies), `PokeApiNormalizer`, and `PokeApiSyncService` (`Main --sync-pokeapi [--cache-dir <dir>] [--output-dir <dir>] [--max-species <n>] [--no-overrides]`) fetch and normalize PokéAPI v2 `ability`, `move`, and `pokemon-species` -> default `pokemon` forms into validated ADR-0002 JSON snapshots while preserving starter kits via `curated-overrides.json`.
- **Full Normalized JSON Snapshot & Scalable CLI Roster Selection (`#48`):** Bundled the full PokéAPI v2 snapshot in `src/main/resources/data/{pokemon,moves,abilities}.json` (**1,025 Pokémon Forms**, **920 moves** / 325 playable, **315 abilities**), verified catalog-wide offline load performance, species/form lookups, and smoke execution across all 1,025 battlers in `FullCatalogIntegrityTest`, added `PokemonLoader.toBattler(PokemonEntry, Catalog)`, and introduced `RosterSelector` in `com.pokemon` (16-starter quick-list `[1-16]`, `#<dex>` / Dex ID lookup, exact/substring name/slug search with disambiguation, 20-entry `page <n>` browsing, and deterministic `random` picks across 1v1 & 2v2 `--seed` battles, covered by `RosterSelectorTest`; 23 JUnit 5 classes, 158 passing tests).

The DSL should not change. If the API needs a new mechanic, add an implementation of an existing interface; if it only needs new data, add a loader. That boundary is the point of the design.

## Reading order

1. This file.
2. Video 1 transcript, chapters `00:04`–`00:36` for the types and `01:00`–`01:06` for the two object graphs.
3. Video 2 transcript, chapters `00:40`–`36:16` for the pattern names.
4. `MoveRegistry` and `AbilityRegistry`, with the transcripts open beside them.

## Catalog & Domain Model Decisions (ADR-0002)

- **Architecture record:** [docs/adr/0002-normalized-json-catalog-and-identity.md](docs/adr/0002-normalized-json-catalog-and-identity.md) locks the normalized JSON catalog schemas (`src/main/resources/data/{pokemon,moves,abilities}.json`), `camelCase` JSON fields, lowercase ASCII kebab-case entity slugs, `UPPER_SNAKE_CASE` closed Java enums (`Element`, `MoveCategory`), one default mechanical Form per Species (`1..1025`, keyed by `formSlug`), raw `baseStats` with load-time Level-50 scaling, authentic catalog `pp`, Passive Ability fallback, offline Snapshot vs. `--sync-pokeapi` disk Cache, and retirement/deletion of `pokemon.csv` in `#44`.
- **Domain vocabulary:** [GLOSSARY.md](GLOSSARY.md) defines the canonical living domain language (`Species`, `Form`, `Cosmetic Form`, `Catalog`, `Snapshot`, `Cache`, `Active Ability`, `Passive Ability`, `Curated Move`).

#### ADR-0003 — Hybrid DSL Move Compiler Contract (#43)
- Three strict compilation tiers (`CURATED`, `COMPILED`, `UNSUPPORTED`; no degraded partial-effect moves).
- `CURATED`: all 38 Fase 4 moves (kebab-case slugs) plus weather setters (`rain-dance`, `sandstorm`, `hail`, `snowscape`) take precedence over generic compilation while reading authentic `pp` from `moves.json`.
- `COMPILED`: 100% exact compilation via existing `com.pokemon.api` primitives (`damage`, 5 major-status `ailment` with inferred `WithApplicability` outside `WithPrecondition`, `heal`, `damage+ailment`, `damage+heal`, `ohko`, `force-switch`, and Attack-only `statChanges` via `change * 10`).
- `UNSUPPORTED`: compiles to an inert DSL `Move` (`Attempt(NoEffect)`) so `BattleEngine` stays null-free and branch-free; `--sync-pokeapi` skips `UNSUPPORTED` moves unless a species has zero playable moves.
- Full 1:1 `-6..+6` multi-stat stages and unmodeled secondary/volatile mechanics (flinch, crit stages, volatile ailments, terrains, hazards/screens, uncurated unique moves) are deferred to a follow-up Wayfinder map.
