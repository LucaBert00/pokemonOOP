---
status: accepted
---

# Hybrid DSL Move Compiler Contract

We compile cataloged moves from `moves.json` through a strict three-tier pipeline (`CURATED`, `COMPILED`, `UNSUPPORTED`) backed by existing `com.pokemon.api` primitives, keeping every playable move mechanically exact with zero `BattleEngine` branching and zero changes to `Battler` during Fase 5.

## Decision

1. **Curated precedence (`CURATED`):** All 38 Fase 4 moves (migrated to lowercase ASCII kebab-case slugs per ADR-0002) plus the remaining weather setters (`rain-dance`, `sandstorm`, `hail`, `snowscape`) stay hand-composed in `MoveRegistry` and always override generic compilation while reading authentic `pp` and catalog metadata from `moves.json`.
2. **Strict exact compilation (`COMPILED`):** A non-curated move in `moves.json` compiles if and only if 100% of its PokéAPI mechanics map cleanly to existing DSL primitives (`flinchChance == 0`, `critRate == 0`, non-null `meta`):
   - `damage` (fixed `power > 0`, single-hit, `minHits`/`maxHits` `Combo`, or `drain < 0` recoil)
   - `ailment` (5 major statuses only: `paralysis`, `burn`, `freeze`, `poison`, `sleep`), wrapped with inferred `WithApplicability` type immunities outside `WithPrecondition(Not(For(DEF, HasMajorStatus)), ...)` (Fire vs. `burn`; Poison/Steel vs. `poison`; Electric—and Ground for Electric moves—vs. `paralysis`; Ice vs. `freeze`; none inferred for `sleep`)
   - `heal` (`meta.healing > 0` via `RestoreHP`)
   - `damage+ailment` (fixed `power > 0` + one of the 5 major statuses; `ailmentChance == 0` treated as 100%)
   - `damage+heal` (fixed `power > 0` + `drain > 0` via `Drain`)
   - `ohko` (`Geq(Level(ATK), Level(DEF))` + `OHKO`)
   - `force-switch` (status and fixed-power damaging via `HasBenchPokemon` + `ForceSwitch`)
   - Attack-only `net-good-stats`, `damage+lower`, and `damage+raise` (every `statChanges` entry targets `"attack"`), mapped linearly via `AttackStatChange` (`change * 10`, matching `+20` on `swords-dance`) until the follow-up Wayfinder map ports unified `-6..+6` stat stages across all combat stats.
3. **Inert DSL fallback (`UNSUPPORTED`):** Any move requiring unmodeled mechanics (`meta == null`, variable-power `power == null`, `flinchChance > 0`, `critRate > 0`, volatile ailments, non-Attack `statChanges`, `swagger`, non-weather `whole-field-effect`, `field-effect`, uncurated `unique`) compiles to `new Move(displayName, element, new Attempt(new NoEffect()), priority)` — consuming 1 PP, printing `"<User> used <Move>!"`, and executing `NoEffect`.
4. **Unified registry API & loadout filtering:** `MoveRegistry` exposes both `IMove get(String slug)` (throwing `IllegalArgumentException` only on unknown slugs) and `CompiledMove getCompiled(String slug)` returning `(slug, displayName, IMove move, int pp, CompilationStatus status)`. `--sync-pokeapi` excludes `UNSUPPORTED` moves when building 1–4 move loadouts, retaining a species' real `UNSUPPORTED` slug only when it has zero `CURATED`/`COMPILED` moves.

## Considered Options

- **Temporary `DEGRADED` tier for damaging moves with unmodeled secondary effects:** Rejected so no move enters battle half-implemented; unmodeled secondary effects belong in a dedicated post-Fase 5 mechanics expansion map.
- **Porting 1:1 `-6..+6` stat stages inside Fase 5:** Deferred to the post-Fase 5 follow-up Wayfinder map to avoid altering `Battler`, `FormulaDamage`, `TurnOrder`, and existing Fase 1–4 tests while shipping the catalog and compiler.
- **Throwing on `UNSUPPORTED` moves or assigning `struggle` to 0-move species:** Rejected to uphold the Null Object pattern and allow species like `ditto` and `unown` to keep their authentic catalog slugs until their mechanics land.

## Consequences

- ~48%–54% of main-series moves are immediately playable at exact fidelity with zero new DSL classes and zero `BattleEngine` changes.
- `Battler` retains flat Attack deltas for Fase 5; migrating to authentic 1:1 `-6..+6` stages across all five combat stats and adding flinch, crit stages, volatile ailments, terrains, hazards, screens, and uncurated unique moves becomes a dedicated follow-up Wayfinder map.
