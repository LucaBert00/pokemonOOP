# [Wayfinder Map] Fase 6 — Complete Core Combat Mechanics, Move Queue & Declarative Ability Hooks

**Canonical Tracker Issue:** [Wayfinder Map — Fase 6 (#50)](https://github.com/LucaBert00/pokemonOOP/issues/50)

## Destination

Upgrade `pokemonOOP` into a complete, deterministic, canonical single-battle combat engine featuring full 7-stat stages (`-6..+6`), Critical Hit & Flinch mechanics, Burn physical halving, canonical status type-immunities, clean damage attribution, complete 5-turn Weather rules, Okhravi's declarative `PendingAction` Move Queue (`Charge`/`Recharge`/`Semi-Invulnerable`), a holder-aware `Ability` hook architecture activating 100% of Fase 6-compatible catalog abilities (with HUD/roster display), and expanded `MoveCompiler` coverage — without altering any of the six `com.pokemon.api` interfaces.

## Ticket Graph

| ID | Type | Ticket | Blocked By |
|---|---|---|---|
| **F6-01** | `wayfinder:research` | [Audit Fase 6 Move Coverage, 315-Ability Classification & Test Collision Map (#51)](https://github.com/LucaBert00/pokemonOOP/issues/51) | **None (Frontier)** |
| **F6-02** | `wayfinder:grilling` | [Lock Fase 6 Combat Pipeline, Move Queue & Ability Hook Contracts (ADR-0004 & ADR-0005) (#52)](https://github.com/LucaBert00/pokemonOOP/issues/52) | #51 |
| **F6-03** | `wayfinder:task` | [Harden Engine Collisions, Damage Attribution & Status Type-Immunities (#53)](https://github.com/LucaBert00/pokemonOOP/issues/53) | #52 |
| **F6-04** | `wayfinder:task` | [Implement Full 7-Stat Stage System (ATK/DEF/SPA/SPD/SPE/ACC/EVA) & StatStageChange DSL (#54)](https://github.com/LucaBert00/pokemonOOP/issues/54) | #53 |
| **F6-05** | `wayfinder:task` | [Implement Complete Critical Hit & Flinch Mechanics (#55)](https://github.com/LucaBert00/pokemonOOP/issues/55) | #54 |
| **F6-06** | `wayfinder:task` | [Complete Canonical Weather Rules (Duration, Chip, Damage, Stat, Accuracy & Heal Modifiers) (#56)](https://github.com/LucaBert00/pokemonOOP/issues/56) | #54 |
| **F6-07** | `wayfinder:task` | [Build Declarative Move Queue & Multi-Turn Moves (Charge, Recharge, Semi-Invulnerable) (#57)](https://github.com/LucaBert00/pokemonOOP/issues/57) | #55, #56 |
| **F6-08** | `wayfinder:task` | [Refactor Ability to Holder-Aware Hook Architecture, Core Families & CLI Display (#58)](https://github.com/LucaBert00/pokemonOOP/issues/58) | #55, #56 |
| **F6-09** | `wayfinder:task` | [Wire Complete Fase 6-Compatible Ability Catalog Coverage (abilities.json) (#59)](https://github.com/LucaBert00/pokemonOOP/issues/59) | #58 |
| **F6-10** | `wayfinder:task` | [Expand MoveCompiler for 7-Stat Stages, Crits, Flinch & Multi-Turn Moves (#60)](https://github.com/LucaBert00/pokemonOOP/issues/60) | #54, #55, #56, #57 |
| **F6-11** | `wayfinder:task` | [Fase 6 Cross-Feature Integration Suite & Doc/Map Closure (#61)](https://github.com/LucaBert00/pokemonOOP/issues/61) | #59, #60 |

## Decisions so far

- [Audit Fase 6 Move Coverage, 315-Ability Classification & Test Collision Map (#51)](https://github.com/LucaBert00/pokemonOOP/issues/51): Published primary-source audit in [docs/research/fase-6-mechanics-and-ability-audit.md](../research/fase-6-mechanics-and-ability-audit.md) (**212 Fase 6 Active / 103 Fase 7+ Passive** abilities; **100** `MoveCompiler` unlocks as-is and **241** with the hyphen/plus category-label fix across all **920** moves; **Option B** static `MoveFlags` recommended for ADR-0005; **17** impacted JUnit 5 test classes mapped; live category-label mismatch blocks **175** catalog rows / 4 compiler handlers).
- [Lock Fase 6 Combat Pipeline, Move Queue & Ability Hook Contracts (ADR-0004 & ADR-0005)](https://github.com/LucaBert00/pokemonOOP/issues/52): Locked ADR-0004 (7-stat stages, Gen VII–IX crits & RNG order, Burn penalty, status immunities, opponent-only `LastDamageDealt`, unified Gen IX `Weather.SNOW` 5-turn rules, `PendingAction` Move Queue, dual `+`/`-` `MoveCompiler` categories), ADR-0005 (holder-aware `Ability.Builder`, `Mold Breaker` bypass, static `MoveFlags` under `schemaVersion: 1`, 215 Active / 100 Passive abilities, CLI display), and 8 new `GLOSSARY.md` terms.
- [Wire Complete Fase 6-Compatible Ability Catalog Coverage (abilities.json) (#59)](https://github.com/LucaBert00/pokemonOOP/issues/59): Wired all **215 Fase 6 Active / 100 Fase 7+ Passive** abilities across all 10 ADR-0005 hook families in `AbilityRegistry` + full `MoveFlags` categories under `schemaVersion: 1` (zero per-ability subclasses, zero `com.pokemon.api` changes; 29 JUnit 5 classes / 273 tests green), unblocking `#61` alongside `#60`.
- [Expand MoveCompiler for 7-Stat Stages, Crits, Flinch & Multi-Turn Moves (#60)](https://github.com/LucaBert00/pokemonOOP/issues/60): Expanded `MoveCompiler` (7-stat `StatStageChange`, dual `+`/`-` category normalization, `critRate`, `flinchChance`, `RecoilDamage`, multi-turn `PendingAction` compilation) and added 5 curated `unique` moves (`seismic-toss`, `night-shade`, `mirror-coat`, `facade`, `hex`). Catalog coverage: **57 CURATED / 519 COMPILED / 576 playable (62.6%) / 344 UNSUPPORTED** across 920 moves; full suite **29 JUnit 5 classes / 282 tests green**, shaded JAR and offline `--seed 42` smoke battle succeed.

## Not yet specified

- **Resolved in #51:** Exact Fase 6-compatible vs. Fase 7+-blocked ability partition across all 315 entries in `abilities.json` — **212 Fase 6 Active / 103 Fase 7+ Passive** (see [fase-6-mechanics-and-ability-audit.md](../research/fase-6-mechanics-and-ability-audit.md)).
- **Resolved in #60:** Curated `unique` variable/fixed-damage moves (`seismic-toss`, `night-shade`, `mirror-coat`, `facade`, `hex`) paired with `MoveCompiler` unlocks (57 CURATED / 519 COMPILED / 576 playable of 920).

## Out of scope

- Abilities requiring Held Items, Terrains, Volatiles (`Cursed Body`, `Illusion`), Battle Form Changes (`Stance Change`, `Disguise`), or Doubles/Ally targeting.
- Multi-turn volatile statuses (`confusion`, `leech-seed`, trapping, `protect`, `substitute`, `encore`, `disable`).
- Field/side conditions (entry hazards, screens, terrains, `Trick Room`).
- Alternate mechanical `Form`s (`id >= 10001`, per `ADR-0002`), 3v3–6v6 parties, voluntary CPU switching AI, and retiring `curated-overrides.json`.
