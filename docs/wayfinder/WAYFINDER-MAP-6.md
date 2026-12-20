# [Wayfinder Map] Fase 6 — Complete Core Combat Mechanics, Move Queue & Declarative Ability Hooks

**Canonical Tracker Issue:** [Wayfinder Map — Fase 6 (#50)](https://github.com/LucaBert00/pokemonOOP/issues/50)
**Status:** **Completed** — all 11 tickets (`F6-01`–`F6-11`, `#51`–`#61`) closed; no open frontier.
**Related Documents:** [ADR-0004](../adr/0004-combat-pipeline-stat-stages-and-move-queue.md) · [ADR-0005](../adr/0005-holder-aware-ability-hooks-and-move-flags.md) · [Fase 6 Audit](../research/fase-6-mechanics-and-ability-audit.md)

## Destination

Upgrade `pokemonOOP` into a complete, deterministic, canonical single-battle combat engine featuring full 7-stat stages (`-6..+6`), Critical Hit & Flinch mechanics, Burn physical halving, canonical status type-immunities, clean damage attribution, complete 5-turn Weather rules, Okhravi's declarative `PendingAction` Move Queue (Charge/Recharge/Semi-Invulnerable), a holder-aware `Ability` hook architecture activating 100% of Fase 6-compatible catalog abilities (with HUD/roster display), and expanded `MoveCompiler` coverage — without altering any of the six `com.pokemon.api` interfaces.

## Ticket Graph

| ID | Type | Ticket | Blocked By | Status |
| --- | --- | --- | --- | --- |
| **F6-01** | `wayfinder:research` | [Audit Fase 6 Move Coverage, 315-Ability Classification & Test Collision Map (#51)](https://github.com/LucaBert00/pokemonOOP/issues/51) | None | Completed |
| **F6-02** | `wayfinder:grilling` | [Lock Fase 6 Combat Pipeline, Move Queue & Ability Hook Contracts (ADR-0004 & ADR-0005) (#52)](https://github.com/LucaBert00/pokemonOOP/issues/52) | #51 | Completed |
| **F6-03** | `wayfinder:task` | [Harden Engine Collisions, Damage Attribution & Status Type-Immunities (#53)](https://github.com/LucaBert00/pokemonOOP/issues/53) | #52 | Completed |
| **F6-04** | `wayfinder:task` | [Implement Full 7-Stat Stage System (ATK/DEF/SPA/SPD/SPE/ACC/EVA) & StatStageChange DSL (#54)](https://github.com/LucaBert00/pokemonOOP/issues/54) | #53 | Completed |
| **F6-05** | `wayfinder:task` | [Implement Complete Critical Hit & Flinch Mechanics (#55)](https://github.com/LucaBert00/pokemonOOP/issues/55) | #54 | Completed |
| **F6-06** | `wayfinder:task` | [Complete Canonical Weather Rules (Duration, Chip, Damage, Stat, Accuracy & Heal Modifiers) (#56)](https://github.com/LucaBert00/pokemonOOP/issues/56) | #54 | Completed |
| **F6-07** | `wayfinder:task` | [Build Declarative Move Queue & Multi-Turn Moves (Charge, Recharge, Semi-Invulnerable) (#57)](https://github.com/LucaBert00/pokemonOOP/issues/57) | #55, #56 | Completed |
| **F6-08** | `wayfinder:task` | [Refactor Ability to Holder-Aware Hook Architecture, Core Families & CLI Display (#58)](https://github.com/LucaBert00/pokemonOOP/issues/58) | #55, #56 | Completed |
| **F6-09** | `wayfinder:task` | [Wire Complete Fase 6-Compatible Ability Catalog Coverage (abilities.json) (#59)](https://github.com/LucaBert00/pokemonOOP/issues/59) | #58 | Completed |
| **F6-10** | `wayfinder:task` | [Expand MoveCompiler for 7-Stat Stages, Crits, Flinch & Multi-Turn Moves (#60)](https://github.com/LucaBert00/pokemonOOP/issues/60) | #54, #55, #56, #57 | Completed |
| **F6-11** | `wayfinder:task` | [Fase 6 Cross-Feature Integration Suite & Doc/Map Closure (#61)](https://github.com/LucaBert00/pokemonOOP/issues/61) | #59, #60 | Completed |

## Decisions Delivered

* **#51 (`F6-01`):** Published primary-source audit in [docs/research/fase-6-mechanics-and-ability-audit.md](../research/fase-6-mechanics-and-ability-audit.md) classifying all 315 abilities, 920 moves (identifying the 175-row hyphen/plus category-label mismatch), `MoveFlags` static Option B design, and exact JUnit 5 test collision map.
* **#52 (`F6-02`):** Locked [ADR-0004](../adr/0004-combat-pipeline-stat-stages-and-move-queue.md) (7-stat stages, Gen VII–IX crits & canonical RNG draw order, Burn 0.5× physical penalty, status type-immunities, opponent-only `LastDamageDealt`, Gen IX `Weather.SNOW` 5-turn rules, `PendingAction` Move Queue, dual `+/-` category normalization) and [ADR-0005](../adr/0005-holder-aware-ability-hooks-and-move-flags.md) (holder-aware `Ability.Builder`, Mold Breaker bypass seam, static `MoveFlags` under `schemaVersion: 1`, 215 Active / 100 Passive split, CLI ability display), plus 8 new terms in `GLOSSARY.md`.
* **#53 (`F6-03`):** Hardened engine collisions: `RecoilDamage` preserves `LastDamageDealt`, `Battle.lastDamageCategory` + `HasLastDamageCategory` restrict `Counter` to `PHYSICAL`, Burn 0.5× physical modifier in `FormulaDamage`, canonical status type-immunities, Toxic counter reset on switch-out, and speed-ordered faint-safe EOT.
* **#54 (`F6-04`):** Implemented full 7-stat `[-6, +6]` stage system (`Stat`, `StatStageChange`, accuracy/evasion scaling in `Attempt`/`Combo`, switch-out reset), retiring flat `AttackStatChange`.
* **#55 (`F6-05`):** Implemented Gen VII–IX critical hits (`1/24`..`1/1`, 1.5× multiplier, crit stage ignoring negative offensive / positive defensive stages, canonical RNG draw order) and single-turn `Flinch`.
* **#56 (`F6-06`):** Completed canonical 5-turn weather (`SUN`, `RAIN`, `SANDSTORM`, unified Gen IX `SNOW`), chip/defense/damage/accuracy/heal modifiers, `ConditionalCondition`, redundant-weather guard, and `Cloud Nine`/`Air Lock` suppression.
* **#57 (`F6-07`):** Implemented Okhravi's declarative `PendingAction` Move Queue (`CHARGE`, `RECHARGE`, `SEMI_INVULNERABLE`), `InvulnerabilityState`, `MoveFlags` semi-invulnerable counters, `ConditionalAttempt`, `QueuePendingAction`, `Recharge`, single-turn PP commitment, and curated 2-turn moves (`solar-beam`, `hyper-beam`, `giga-impact`, `fly`, `dig`, `dive`).
* **#58 (`F6-08`):** Refactored `Ability` to holder-aware `Ability.Builder` + `AbilityContext`/`MoveContext`/`StatChangeContext`, `AbilityHooks`, Mold Breaker bypass seam, and CLI ability display in `RosterSelector` and battle HUD.
* **#59 (`F6-09`):** Wired all **215 Fase 6 Active / 100 Fase 7+ Passive** catalog abilities across all 10 ADR-0005 hook families in `AbilityRegistry` + full `MoveFlags` categories under `schemaVersion: 1` (15/16 quick-pick starters active; zero per-ability subclasses).
* **#60 (`F6-10`):** Expanded `MoveCompiler` (7-stat `StatStageChange`, dual `+/-` category normalization, `critRate`, `flinchChance`, `RecoilDamage`, 2-turn `PendingAction` compilation) and added 5 curated unique moves (`seismic-toss`, `night-shade`, `mirror-coat`, `facade`, `hex`), reaching **57 CURATED / 519 COMPILED / 576 playable (62.6%) / 344 UNSUPPORTED** across 920 moves.
* **#61 (`F6-11`):** Added `Fase6IntegrationTest` (cross-feature E2E regression suite covering weather + Chlorophyll + Solar Beam 5-turn expiry, Intimidate vs. Clear Body & Burned Guts vs. Standard Burn, semi-invulnerable Fly + Thunder counter + Turn-2 Flinch interruption + single PP deduction, Double-Edge recoil + Counter + Flamethrower Fire immunity, MoveFlags contact boundary, and deterministic seeded 2v2 catalog battles), synchronized `CONTEXT.md`, `FINDINGS.md`, `GLOSSARY.md`, and closed Fase 6 with zero `com.pokemon.api` changes.

## Final Verified Metrics

* **`com.pokemon.api` interfaces:** 6 interfaces, zero changes.
* **Catalog Moves (`moves.json`, 920 total):** **57 CURATED / 519 COMPILED / 576 playable (62.6%) / 344 UNSUPPORTED**.
* **Catalog Abilities (`abilities.json`, 315 total):** **215 Fase 6 Active / 100 Fase 7+ Passive** (15/16 quick-pick starters active; `cursed-body` deferred to Fase 7+).
* **Catalog Pokémon (`pokemon.json`):** 1,025 default-form species (`schemaVersion: 1`).
* **JUnit 5 Test Suite:** **30 test classes / 291 tests** (`mvn test`, 0 failures, 0 errors).

## Out of Scope (Deferred to Fase 7+)

* 100 Passive Catalog Abilities requiring Held Items, Terrains, Volatiles (`cursed-body`, `illusion`), Battle Form Changes (`stance-change`, `disguise`), Doubles/Ally targeting, Primal Weather, or missing catalog fields (gender/weight).
* 344 `UNSUPPORTED` moves requiring multi-turn volatile statuses (`confusion`, `leech-seed`, trapping, `protect`, `substitute`, `encore`, `disable`), field/side conditions (entry hazards, screens, terrains, Trick Room), or uncurated exotic unique logic.
* Alternate mechanical Forms (`id >= 10001`, per ADR-0002), 3v3–6v6 parties, voluntary CPU switching AI, and retiring `curated-overrides.json`.
