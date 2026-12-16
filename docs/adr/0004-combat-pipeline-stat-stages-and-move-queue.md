# ADR-0004: Unified Combat Pipeline, 7-Stat Stages, Gen IX Weather & PendingAction Move Queue

## Status
accepted

## Date
2026-12-16

## Context
Through Fase 5, the battle engine proved its zero-branching `com.pokemon.api` DSL across 1,025 Pokémon and 325 playable moves, but several core combat rules remained simplified or incomplete:
- Only flat `AttackStatChange` mutations existed (`swords-dance +20`, `intimidate -15`), blocking multi-stat moves and canonical `[-6, +6]` stage scaling.
- Critical hits, flinching, Burn's `0.5x` physical penalty, finite weather duration, and multi-turn moves (`Charge`, `Recharge`, `Semi-Invulnerable`) were absent.
- Self-inflicted `CrashDamage` wrote into `battle.getLastDamageDealt()`, status type-immunities lived only on status-move wrappers (allowing secondary hits and contact abilities to bypass immunities), and `moves.json` stored hyphenated move categories (`damage-ailment`, `damage-lower`, `damage-raise`, `damage-heal`) while `MoveCompiler` switched on PokéAPI's `+` notation (`damage+ailment`, etc.), leaving 175 catalog moves unreachable.

Locking these cross-cutting combat invariants up front prevents cascading rework across every Fase 6 implementation slice while keeping `com.pokemon.api` interfaces untouched and `BattleEngine` free of move-name switches or `instanceof` checks.

## Decision

### 1. Unified 7-Stat Stage Model (`Battler` & `StatStageChange`)
- `Battler` stores integer stages clamped to `[-6, +6]` for all seven battle stats: `ATTACK`, `DEFENSE`, `SP_ATTACK`, `SP_DEFENSE`, `SPEED`, `ACCURACY`, and `EVASION`.
- All stages (along with transient Toxic escalation counters and flinch state) reset to `0` whenever a battler leaves the field (voluntary switch, `ForceSwitch`, or faint replacement).
- **Combat stat scaling:** For stage $s \in [-6, +6]$, multiplier is $(2 + s) / 2$ if $s \ge 0$ else $2 / (2 - s)$, floored with minimum `1`: `Math.max(1, (int) Math.floor(baseStat * mult))`.
- **Accuracy/Evasion scaling (Gen III+ canonical):** Compute net clamped stage $n = \text{clamp}(\text{accStage}_{\text{atk}} - \text{evaStage}_{\text{def}}, -6, +6)$. Multiplier is $(3 + n) / 3$ if $n \ge 0$ else $3 / (3 - n)$. Moves with `accuracy == null`, OHKO moves, weather-guaranteed moves, and `No Guard` bypass stage-modified accuracy checks.
- **DSL migration:** Introduce `StatStageChange(ITarget, Stat, INumber stages)` in `com.pokemon.effects` and retire flat `AttackStatChange` across `MoveRegistry` (`swords-dance` `+2`, `intimidate` `-1`), `MoveCompiler` (`howl`/`power-up-punch` `+1`), and tests.

### 2. Critical Hits, Stage Bypass & Canonical Single-`Battle.Random` Draw Order
- **Gen VII–IX critical hit rules:** Critical hits deal **`1.5x`** damage (**`2.25x`** with `Sniper`, an extra `1.5x` multiplier) using crit stage probabilities: `0 -> 1/24`, `1 -> 1/8`, `2 -> 1/2`, `3+ -> 1/1`.
- **Stage bypass on crit:** Ignore negative attacker offensive stages (`< 0`) and positive defender defensive stages (`> 0`), while preserving positive attacker boosts, negative defender drops, and Burn's `0.5x` penalty (unless attacker has `Guts`).
- **Canonical RNG draw order per half-turn** (all sourced exclusively from `Battle.Random` for `--seed` determinism):
  1. Turn-order exact Speed tie-break (`nextBoolean()`).
  2. Pre-action status gates (Sleep roll on infliction; Freeze `20%` thaw; Full Paralysis `25%`).
  3. Accuracy roll (`nextDouble()`, skipped when bypassed).
  4. Multi-hit count roll (`Weighted` / `Between` for `Combo`; skipped by `Skill Link`).
  5. Per hit: Crit roll (`nextDouble()`, skipped if crit-immune or guaranteed) followed by damage random factor (`0.85..1.00`).
  6. Per hit secondary effect rolls in fixed order: ailment chance -> stat-change chance -> flinch chance.
  7. Defender on-hit / contact-reaction ability rolls (`Static`, `Flame Body`, `Poison Point`, `Effect Spore`, etc.).

### 3. Damage Attribution, Burn Penalty, Status Immunities & End-of-Round Order
- **Burn `0.5x` physical penalty:** Applied inside `FormulaDamage` for `MoveCategory.PHYSICAL` only (bypassed by `Guts` and `Facade`; never applied to `DirectDamage`, `CrashDamage`, `RecoilDamage`, `OHKO`, or `SPECIAL` moves).
- **Status type-immunities in status `IEffect`s:** Canonical immunities are enforced inside `Burn` (Fire), `Poison`/`BadlyPoison` (Poison/Steel unless attacker has `Corrosion`), `Paralysis` (Electric), and `Freeze` (Ice) in addition to move-level `WithApplicability`, ensuring secondary hits and contact abilities cannot bypass immunities.
- **`LastDamageDealt` attribution:** Only opponent-inflicted attack damage (`FormulaDamage`, opposing `DirectDamage`, `OHKO`) writes `lastDamageDealt` and `lastDamageCategory` (`PHYSICAL`/`SPECIAL`). Self-inflicted `CrashDamage`, `RecoilDamage`, and residual ticks never overwrite it.
- **End-of-Round (EOT) resolution order** (faster active battler first by effective Speed with seeded tie-break; faint check + forced replacement / battle-end check after each damaging step):
  1. Weather residual & weather EOT abilities (`Sandstorm` `1/16` chip; `Rain Dish`, `Ice Body`, `Dry Skin`, `Solar Power`), followed by Weather turn decrement & expiry (so turn 5 still applies its final tick before subsiding).
  2. Major Status residual (Burn `1/16`, Poison `1/16`, Toxic `k/16`, with `Poison Heal`, `Heatproof`, and `Magic Guard` hooks).
  3. Ability EOT hooks (`Speed Boost`, `Moody`, `Bad Dreams`, `Shed Skin`, `Hydration`, `Slow Start`).

### 4. Gen IX Canonical Weather (`Weather.SNOW`, 5-Turn Duration & Weather Suppression)
- **Unified `Weather.SNOW` (Gen IX mainline standard):** Retire `Weather.HAIL` and replace it with `Weather.SNOW` (`NONE`, `SUN`, `RAIN`, `SANDSTORM`, `SNOW`). `snowscape`, `snow-warning`, and legacy PokéAPI slug `hail` all set `Weather.SNOW`.
- **Five-turn duration:** All weather (move-set and entry-ability-set) lasts **5 turns**. Setting the already-active weather fails (`"But it failed!"`) without refreshing turns.
- **Canonical weather rules:**
  - `SUN`: Fire `1.5x`, Water `0.5x`, `Solar Beam`/`Solar Blade` skip charge, `Thunder` `50%` acc, `Synthesis`/`Moonlight`/`Morning Sun` heal `2/3`, `Growth` `+2/+2`.
  - `RAIN`: Water `1.5x`, Fire `0.5x`, `Thunder` `100%` acc, `Solar Beam`/`Solar Blade` half power, `Synthesis`/`Moonlight`/`Morning Sun` heal `1/4`.
  - `SANDSTORM`: `1/16` EOT chip to non-Rock/Ground/Steel, `1.5x` Sp. Defense for Rock types, `Synthesis`/`Moonlight`/`Morning Sun` heal `1/4`.
  - `SNOW`: No EOT chip, `1.5x` Defense for Ice types, `Blizzard` bypasses accuracy, `Solar Beam`/`Solar Blade` half power, `Synthesis`/`Moonlight`/`Morning Sun` heal `1/4`, activates `Ice Body`, `Snow Cloak`, and `Slush Rush`.
- **Weather suppression (`Cloud Nine` / `Air Lock`):** `battle.getEffectiveWeather()` returns `Weather.NONE` whenever either active battler negates weather, while preserving the underlying weather and continuing its 5-turn countdown.

### 5. Declarative `PendingAction` Move Queue (Multi-Turn Moves)
- Each `Battler` holds a non-null `PendingAction` slot (Null Object `PendingAction.NONE`) supporting phase kinds `CHARGE`, `RECHARGE`, and `SEMI_INVULNERABLE` (with `InvulnerabilityState`: `NONE`, `AIRBORNE`, `UNDERGROUND`, `UNDERWATER`, `VANISHED`) plus the queued release action.
- While `pendingAction != PendingAction.NONE`, `BattleEngine` auto-commits it on the next round (skipping player move selection and disallowing voluntary switch).
- **PP consumption:** Deducted once on Turn 1 (commitment), never on Turn 2 release or recharge.
- **Recharge trigger (Gen II+ canonical):** Queued whenever a recharge move executes and hits (including on KO); not queued if the move misses or fails applicability/precondition.
- **Interruption:** Forced switch (`Roar`) or faint clears `PendingAction` and resets `InvulnerabilityState` to `NONE`. Being stopped on Turn 2 by Sleep, Freeze, Full Paralysis, or Flinch cancels `CHARGE`/`SEMI_INVULNERABLE` (clearing `InvulnerabilityState`) and consumes/clears `RECHARGE`.
- **Semi-invulnerable counters:** Moves miss a semi-invulnerable defender unless `No Guard` is active or the move carries a matching canonical counter flag in `MoveFlags` (`Earthquake`/`Magnitude` vs. `UNDERGROUND`, `Surf`/`Whirlpool` vs. `UNDERWATER`, `Thunder`/`Hurricane`/`Sky Uppercut` vs. `AIRBORNE`).

### 6. PokéAPI Move-Category Alignment (`MoveCompiler`)
- `MoveCompiler` normalizes both PokéAPI's native `+` category labels (`damage+ailment`, `damage+lower`, `damage+raise`, `damage+heal`) and ADR-0002's kebab-case snapshot labels (`damage-ailment`, `damage-lower`, `damage-raise`, `damage-heal`) identically in a single helper (executed during the Fase 6 `MoveCompiler` expansion slice).

## Considered Options
- **Gen II–V `2.0x` Crits (`Sniper` `3.0x`) vs. Gen VII–IX `1.5x` Crits (`Sniper` `2.25x`):** Rejected Gen II–V; modern mainline games standardize on `1.5x` and `1/24` base crit rate, avoiding excessive RNG swings in 1v1 play.
- **Split `HAIL` + `SNOW` vs. Unified Gen IX `SNOW`:** Rejected keeping both enum values; Gen IX replaced Hail with Snow across mainline games, and mapping legacy `hail` to `Weather.SNOW` keeps all PokéAPI slugs functional with zero legacy enum bloat.
- **Keep `AttackStatChange` as a deprecated wrapper vs. direct replacement:** Rejected keeping two competing stat-mutation effects; replacing it cleanly with `StatStageChange` avoids dual mental models.
- **Apply `MoveCompiler` category normalization early in collision hardening vs. inside the compiler expansion slice:** Deferred to the Fase 6 `MoveCompiler` slice so collision hardening stays strictly scoped to combat safety without shifting compiler counts prematurely.

## Consequences
- Existing deterministic tests asserting flat `AttackStatChange` deltas (`AbilityTest`, `AbilityRegistryTest`, `MoveCompilerTest`), status infliction against immune types (`Fase1EdgeCaseTest`, `ResidualDamageTest`), or `Weather.HAIL` (`WeatherTest`) will be updated cleanly in their respective Fase 6 slices.
- `com.pokemon.api` (`IEffect`, `IMove`, `IAttempt`, `ICondition`, `INumber`, `ITarget`) remains unchanged.
- Deterministic `--seed` replays remain reproducible across all new mechanics via the fixed RNG draw order.
