# AGENTS.md

Repository rules for agents. The global `AGENTS.md` still applies (skills, smallest
complete change, real-user verification); this file adds the project specifics.

## Project

A Java 27 terminal Pokémon battle that implements the object-oriented DSL from Christopher
Okhravi's *Rebuilding Pokémon with Object Oriented Programming*. The companion video names
the design patterns the DSL accidentally uses. Read [CONTEXT.md](CONTEXT.md) before
changing the model, and the two transcript files when a behaviour needs its source.

## Workflow

- One issue per session: issue/ticket : session = 1:1. A session resolves exactly one
  GitHub issue, start to finish, and does not start another.

## Commands (GitHub Codespaces / bash)

```bash
mvn -q compile                                                               # fast check
mvn test                                                                     # run JUnit 5 test suite (30 classes, 291 tests)
mvn -q clean package                                                         # build self-contained shaded uber-JAR
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar                                 # play offline (Java 27+)
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --seed 42                       # deterministic offline battle
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --sync-pokeapi                  # refresh JSON snapshot via .pokeapi-cache/
```

Optional `--sync-pokeapi` flags: `--cache-dir <dir>` (default `.pokeapi-cache`), `--output-dir <dir>` (default `src/main/resources/data`), `--max-species <n>`, and `--no-overrides`. `--seed` and `--sync-pokeapi` cannot be combined.

If `java` on `PATH` is older than 27, use the JDK Maven used:

```bash
"$JAVA_HOME/bin/java" -jar target/PokemonOOP-1.0-SNAPSHOT.jar
```

## Non-negotiables

- **Java 27, minimal runtime dependency (`Gson`).** Production code (`src/main/java/`) uses only `com.google.code.gson:gson` (`2.11.0`) at runtime (plus JDK 27 built-in `java.net.http.HttpClient` for opt-in `--sync-pokeapi`), shaded into the self-contained executable JAR via `maven-shade-plugin` (`3.6.0`, zero external classpath flags); test-scoped JUnit 5 (`org.junit.jupiter:junit-jupiter`, `5.14.2`) in `pom.xml` is standard for automated verification.
- **Offline gameplay & tests.** Normal CLI execution and `mvn test` are 100% offline with zero network calls, reading exclusively from `src/main/resources/data/{pokemon,moves,abilities}.json` (`pokemon.csv` was permanently retired in `#44`).
- **The DSL is the design.** `com.pokemon.api` defines six interfaces; variation is a new implementation or a new composition, never a branch on a move name, type, ability, or string.
- **`Move` stays data.** It holds name, element, attempt, and priority, and delegates execution. Mechanics belong in `IAttempt` / `IEffect` / `ICondition` / `INumber` (`BattleEngine` prints the used line).
- **No `null` for absence.** Use `NoEffect` (`NoEffect.INSTANCE`), `MajorStatus.NONE`, `Weather.NONE`, and `Ability.NONE` for empty slots.
- **Do not restructure working code** to make a small change fit. Add the smallest implementation that solves the case.

## Package layout & where changes go

`com.pokemon` houses `Main` (CLI flag parsing for `--seed` / `--sync-pokeapi`, 1v1/2v2 mode setup), `RosterSelector` (scalable CLI roster picker for 1,025 Pokémon: 16-starter quick-list `[1-16]`, `#<dex>` lookup, exact/substring name/slug search with disambiguation, `page <n>` pagination, and seeded `random`), and `BattleEngine` (round loop, status gates, PP tracking, voluntary/forced switching, faint replacement, and entry triggers). Domain packages under `com.pokemon`:

- `api` — the six core DSL interfaces (`IMove`, `IAttempt`, `IEffect`, `ICondition<T>`, `INumber`, `ITarget`)
- `abilities` — `Ability` immutable declarative hook bundle (`slug`, `shortEffect`, `onEntry`, `blocksOhko`, `survivesLethalHit`, `isActive`/`isPassive`, `Ability.NEVER`, `Ability.active(...)`, `Ability.passive(...)`, `Ability.NONE` using `NoEffect.INSTANCE`)
- `battle` — `Battle`, `Party`, `Battler`, `TurnOrder`, `Element`, `MajorStatus`, `Weather`
- `moves` — `Move` leaf and `IMove` decorators (`WithPrecondition`, `WithApplicability`)
- `attempts` — `Attempt` leaf, `Cascade` (fixed or step-indexed), `Combo`
- `effects` — damage (`FormulaDamage`, `DirectDamage`, `CrashDamage`, `OHKO`, `MoveCategory` `PHYSICAL`/`SPECIAL`/`STATUS`), status, healing, `ForceSwitch`, `SetWeather`, `SetHP`, `Sequence`, `ConditionalEffect`, `NoEffect` (`NoEffect.INSTANCE`)
- `conditions` — logical, probabilistic, numeric, battler predicates, `HasWeather`, `HasBenchPokemon`, `HasPP`, `For`
- `numbers` — constants, ranges, weighted dice, arithmetic, `Max`, `ConditionalNumber`, battle readouts
- `targets` — `Attacker`, `Defender`
- `data` — normalized catalog & loader (`Catalog`, `PokemonEntry`, `MoveEntry`, `AbilityEntry`, `MoveMeta`, `StatChange`, `BaseStats`, `PokemonLoader`, `TypeChart`), hybrid move compiler & registries (`CompilationStatus`, `CompiledMove`, `MoveCompiler`, `MoveRegistry`, `AbilityRegistry`), and PokéAPI sync (`PokeApiTransport`, `PokeApiDiskCache`, `PokeApiClient`, `PokeApiNormalizer`, `PokeApiSyncService`).

| Change | Location |
|---|---|
| A curated move override | `data/MoveRegistry` curated overrides (57 total); standard catalog moves compile via `data/MoveCompiler` |
| Move compilation rules | `data/MoveCompiler` (`CURATED`, `COMPILED`, `UNSUPPORTED` per ADR-0003) |
| An active ability | `abilities/Ability` hook bundle in `data/AbilityRegistry` (other cataloged abilities load as Passive Catalog Abilities from `abilities.json`) |
| A Pokémon / catalog snapshot | `src/main/resources/data/{pokemon,moves,abilities}.json` (refreshed via `--sync-pokeapi`; starter overrides in `data/curated-overrides.json`) |
| PokéAPI sync & disk caching | `data/PokeApiClient`, `data/PokeApiDiskCache`, `data/PokeApiNormalizer`, `data/PokeApiSyncService`, `data/PokeApiTransport` |
| New damage/status/heal/field behaviour | `effects/`, implement `IEffect` |
| New predicate | `conditions/`, implement `ICondition` |
| New computed value | `numbers/`, implement `INumber` |
| New hit/miss pattern | `attempts/`, implement `IAttempt` |
| New check wrapping a move | `moves/`, implement `IMove` |
| Party/bench state, weather, status, or turn state | `battle/` (`Battle`, `Party`, `Battler`, `Weather`, `TurnOrder`) |
| Turn loop, PP enforcement, switching, entry triggers | `BattleEngine` |
| 1v1 / 2v2 CLI flags & scalable roster selection | `Main`, `RosterSelector` |
| Type effectiveness | `data/TypeChart` |

Before adding a class, check whether an existing composite already expresses the idea (`Sequence`, `ConditionalEffect`, `And`, `Or`, `Not`, `Sum`, `Product`, `Quotient`, `Max`, `ConditionalNumber`, `Cascade`, `Combo`, `For`). Most "new mechanics" are compositions.

## Verification

1. `mvn test` (30 JUnit 5 test classes, 291 tests) and `mvn -q clean package` must pass with 0 failures and 0 errors.
2. Run the JAR offline (optionally with `--seed <long>`). Drive a full battle: select battle mode (`[1]` 1v1 or `[2]` 2v2), pick 1 or 2 Pokémon via `RosterSelector` (`[1-16]` starters, `#<dex>`, `<name/slug>`, `page <n>`, or `random`), choose moves `(current/max)` authentic catalog PP or `[n] Switch Pokémon` (and replacement on faint in 2v2), and verify menu names, ability entry effects, and failure messages.
3. If a change touches damage, status, abilities, switching, PP, or turn order, play until a party faints.
4. Report anything you could not verify. Do not claim a behaviour works because the code looks right.

Fases 1–5 (`#1`–`#49`) are complete: `#40`–`#49` delivered the Gson + `maven-shade-plugin` uber-JAR build, permanent retirement of `pokemon.csv`, normalized JSON catalog (`src/main/resources/data/{pokemon,moves,abilities}.json` with 1,025 Pokémon Forms, 920 moves, and 315 abilities), lowercase kebab-case registry slugs, authentic catalog PP, full `abilities.json` loading with Passive Catalog Ability fallback, the 3-tier Hybrid DSL Move Compiler (`CURATED`/`COMPILED`/`UNSUPPORTED`), the `--sync-pokeapi` caching workflow (`.pokeapi-cache/`), and scalable CLI roster selection (`RosterSelector`).

This repository has no web UI, so Playwright is not part of normal verification. If it is used (for example to research the videos), its output lives in `.playwright-mcp/`, which is ignored and must never be committed or pushed.

## Documentation

- `TRANSCRIPT-01-*.md` and `TRANSCRIPT-02-*.md` are immutable evidence. Never modify, rewrite, or delete them.
- **`CONTEXT.md` and `FINDINGS.md` must be kept up to date on every issue whenever anything changes.** Record only truly important information useful for resolving future issues (new DSL types/overloads, engine contracts, architectural decisions, open bugs/limits, and updated counts); avoid trivial noise.
- `CONTEXT.md` is the architecture source of truth. Update it when the type map, package layout, contracts, or known deviations change.
- The known deviations and scope limits in `CONTEXT.md` are intentional unless a task explicitly asks to change them.
- Delete obsolete or duplicate `.md` files instead of leaving stale documentation in the repo.

## Git

- One issue per session: resolve exactly one GitHub issue, then stop.
- When the issue's implementation and verification are complete, close the GitHub issue before finishing the session.
- **Mandatory separate doc commit and push per issue:** When resolving an issue and modifying the codebase, make 1–2 focused commits for the code/tests and push them to `origin/main`, and **always include an additional, separate commit — with its own separate push — to update `CONTEXT.md` and `FINDINGS.md`** whenever anything changes.
- Keep `origin/main` green after every push: if you commit a failing Red test, push it together with the fix that makes it pass.
- Keep `target/`, `out/`, IDE files, `.pokeapi-cache/`, and `.playwright-mcp/` out of version control.
