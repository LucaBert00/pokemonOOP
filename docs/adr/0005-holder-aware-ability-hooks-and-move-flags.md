# ADR-0005: Holder-Aware Declarative Ability Hook Architecture & Static MoveFlags Registry

## Status
accepted (extends ADR-0001)

## Date
2026-12-16

## Context
ADR-0001 established declarative hook-bundle abilities (`Ability` + `AbilityRegistry`) to avoid per-ability subclasses and engine branching, while explicitly noting a limitation: `onEntry` (`IEffect`) and `blocksOhko`/`survivesLethalHit` (`ICondition<Battle>`) did not receive the ability's holder.

Scaling from 3 starter abilities to the full Fase 6 catalog surfaces three concrete problems:
1. **Mirrored-ability collisions & asymmetric hooks:** When both battlers share an ability (or when an ability inspects attacker vs. defender roles such as `Water Absorb`, `Thick Fat`, `Intimidate`, `Static`, or `Clear Body`), `Battle`-only hooks cannot tell which `Battler` owns the ability.
2. **Missing move-property metadata in PokéAPI v2:** PokéAPI's `/api/v2/move/{id}` payload does not expose contact, punch, bite, slicing, pulse, sound, wind, bullet/bomb, or explosion flags, while `moves.json` is locked at `schemaVersion: 1` (ADR-0002).
3. **Clear Fase 6 vs. Fase 7+ boundary:** Of the 315 abilities in `abilities.json`, 100 depend on out-of-scope Fase 7+ systems (held items, terrains, volatiles/locks, form changes, Doubles/allies, hazards/screens, overworld effects, primal weather, or missing gender/weight catalog fields).

## Decision

### 1. Immutable Holder-Aware `Ability` & `Ability.Builder`
Keep ADR-0001's core principle (zero per-ability subclasses, zero name-based switches or `instanceof` checks in `BattleEngine`, `com.pokemon.api` untouched), and evolve `Ability` into an immutable typed hook bundle built via `Ability.Builder` with Null-Object defaults (`Ability.NONE` and `Ability.passive(slug, displayName, shortEffect)` remain zero-boilerplate).

Every hook receives explicit role context (`Battle`, `Battler holder`, `Battler opponent`, plus typed `MoveContext` / `DamageContext` / `StatChangeContext` where applicable) across 10 hook families:
1. **Entry:** `onEntry`
2. **Switch-Out & End-of-Turn:** `onSwitchOut`, `onEndOfTurn`, `ppCostModifier`
3. **Priority & Action Gate:** `modifyPriority`, `blocksIncomingPriority`, `canActThisTurn`, `actsLastInBracket`, `actsFirstInBracket`
4. **Type / Move Immunity & Absorb:** `onIncomingMoveIntercept` (returns blocked/absorbed outcome and executes heal, boost, or latch effects)
5. **Accuracy & Type Rewrite:** `modifyMoveElement`, `modifyAccuracy`, `bypassesAccuracy`, `ignoresEvasion`
6. **Stat & Damage Modifiers:** `modifyEffectiveStat`, `modifyOutgoingPower`, `modifyOutgoingDamage`, `modifyIncomingDamage`, `modifyStab`, `modifyCritStage`, `modifyCritMultiplier`, `blocksCrit`, `ignoresTargetStatStages`, `ignoresAttackerStatStages`
7. **Survival & Indirect Damage:** `blocksOhko`, `survivesLethalHit`, `blocksIndirectDamage`, `blocksRecoil`, `invertsDrain`
8. **Secondary / Status / Flinch / Stat-Drop Guards & Reactions:** `modifySecondaryChance`, `blocksSecondaryEffects`, `blocksStatus`, `blocksFlinch`, `blocksStatDrop`, `onStatDrop`, `onOpponentStatBoost`, `onStatusInflicted`, `onFlinch`
9. **On-Hit / On-Contact / On-KO Reactions:** `onContactTaken`, `onContactDealt`, `onHitTaken`, `onHitDealt`, `onKoDealt`, `onFaintFromHit`
10. **Field & Bypass Flags:** `negatesWeather`, `bypassesDefenderAbility`, `ignorableByMoldBreaker`, `overridesContactFalse`, `forcesMaxMultiHits`, `extraHitMultiplier`

### 2. `Mold Breaker` / `Teravolt` / `Turboblaze` Bypass Contract
- Each `Ability` declares `ignorableByMoldBreaker` (boolean).
- During an attacker's move execution, if `attacker.getAbility().bypassesDefenderAbility()` is `true`, the engine evaluates defender hooks as `Ability.NONE` whenever `defender.getAbility().isIgnorableByMoldBreaker()` is `true` (e.g., `Sturdy`, `Levitate`, `Water Absorb`, `Thick Fat`, `Multiscale`, `Battle Armor`, `Unaware`, `Wonder Guard`, `Filter`/`Solid Rock`, `Soundproof`, `Bulletproof`, `Damp`, status/stat-drop immunities).
- Non-ignorable defender abilities (`Shadow Shield`, `Prism Armor`, `Full Metal Body`) and attacker-side abilities remain active.

### 3. Static `com.pokemon.data.MoveFlags` Registry (`schemaVersion: 1`)
- Introduce an immutable static Java registry `com.pokemon.data.MoveFlags` mapping canonical move slugs to `EnumSet<MoveFlag>` (`CONTACT`, `PUNCH`, `BITE`, `SLICING`, `AURA_PULSE`, `SOUND`, `WIND`, `RECOIL`, `BULLET_BALL_BOMB`, `EXPLOSION`, plus semi-invulnerable hit flags `HITS_AIRBORNE`, `HITS_UNDERGROUND`, `HITS_UNDERWATER`).
- `moves.json` stays on `schemaVersion: 1` and `--sync-pokeapi` remains strictly official PokéAPI REST v2.
- `Long Reach` overrides `CONTACT` to `false` declaratively via `overridesContactFalse`.
- A JUnit 5 integrity test verifies that every slug referenced in `MoveFlags` exists in `moves.json` (920 moves) and matches mainline PokéAPI/Bulbapedia classifications.

### 4. Locked Fase 6 Active vs. Fase 7+ Passive Ability Boundary
- **215 Fase 6 Active Abilities:** Every catalog ability buildable on Fase 6 mechanics—the 212 abilities audited in `docs/research/fase-6-mechanics-and-ability-audit.md` plus `soundproof`, `bulletproof`, and `damp` unlocked directly by `MoveFlags` (`SOUND`, `BULLET_BALL_BOMB`, `EXPLOSION`). Parameterized factory helpers in `AbilityRegistry` compose shared patterns (`pinchBoost`, `typeAbsorbHeal`, `contactStatus`, `statusImmunity`, `weatherSpeed`, etc.) with zero duplication.
- **100 Fase 7+ Passive Abilities:** Abilities requiring held items, terrains, volatiles/locks/trapping, form changes, Doubles/allies, hazards/screens, overworld effects, primal weather, or missing gender/weight fields remain `Ability.passive(...)` with authentic catalog names and `shortEffect` descriptions (including Gengar's `cursed-body`).

### 5. CLI Ability Surfacing
- Display each Pokémon's ability in `RosterSelector` (`Charizard [Blaze]`) and the active battle HUD.
- Log canonical trigger lines (`"<Name>'s <Ability> ..."`) whenever an active ability hook fires (entry, immunity/absorb, survival, contact reaction, EOT).

## Considered Options
- **Generic `Map<AbilityEvent, Object>` event bus:** Rejected (same rationale as ADR-0001); sacrifices compile-time type safety across multipliers, boolean guards, and void reactions.
- **`MoveCategory.PHYSICAL` heuristic for contact moves:** Rejected; misclassifies non-contact physical moves (`Earthquake`, `Rock Slide`, `Stone Edge`) and contact special moves (`Grass Knot`, `Draining Kiss`, `Petal Dance`).
- **Bump `moves.json` to `schemaVersion: 2` with third-party scrape data:** Rejected; breaks PokéAPI-only `--sync-pokeapi` purity and forces unnecessary schema/normalizer churn. Isolating flags in `MoveFlags` allows a single-class migration if PokéAPI ever adds move flags.
- **Keep `soundproof`, `bulletproof`, `damp` Passive (212/103):** Rejected; once `MoveFlags` exists for contact/punch/bite/slicing/wind/pulse, activating those three flag-based immunities is trivial and raises Fase 6 coverage to 215/315.

## Consequences
- Eliminates all mirrored-ability collisions (`Sturdy` vs. `Sturdy`, `Intimidate` vs. `Intimidate`) and enables full attacker/defender role-aware mechanics across 215 Active Abilities.
- Preserves full backward compatibility with `Ability.NONE`, `Ability.passive(...)`, and `AbilityRegistry.isActive(slug)` (used by `--sync-pokeapi` starter/loadout tooling).
- `MoveFlags` becomes a single, audited source of truth shared by both the Ability hook system (`Tough Claws`, `Iron Fist`, `Strong Jaw`, `Sharpness`, `Mega Launcher`, `Soundproof`, `Bulletproof`, `Damp`, `Wind Rider`) and the `PendingAction` semi-invulnerable hit checks (`ADR-0004`).
