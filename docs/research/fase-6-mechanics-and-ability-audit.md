# Fase 6 Mechanics & Ability Audit — Move Coverage, 315-Ability Classification & Test Collision Map

| Field | Value |
|---|---|
| Issue | `#51 — Audit Fase 6 Move Coverage, 315-Ability Classification & Test Collision Map` |
| Parent | `#50 — [Wayfinder Map] Fase 6 — Complete Core Combat Mechanics, Move Queue & Declarative Ability Hooks` |
| Unblocks | `#52` (`ADR-0004` & `ADR-0005`), `#53`–`#60` |
| Date | 2026-12-15 |
| Primary Sources | `src/main/resources/data/{moves,abilities,pokemon,curated-overrides}.json`, `src/main/java/com/pokemon/data/{MoveCompiler,MoveRegistry,AbilityRegistry,MoveEntry,MoveMeta,StatChange,AbilityEntry,PokemonEntry}.java`, `src/main/java/com/pokemon/effects/*.java`, `src/main/java/com/pokemon/battle/*.java`, `src/test/java/com/pokemon/**/*Test.java`, `docs/adr/0001..0003`, `docs/wayfinder/WAYFINDER-MAP-6.md` |

> **Method:** every count below was produced from the live repository files by a primary-source audit script, and the baseline compiler counts were cross-checked directly against compiled Java (`MoveRegistry.keys()` / `getCompiled().status()`). Live verification at `HEAD` (`d246be9`): `pokemon=1025`, `moves=920`, `abilities=315`; `CURATED=42`, `COMPILED=283`, `UNSUPPORTED=595`, `PLAYABLE=325/920`; `activeAbilities=[drizzle, intimidate, sturdy]`.

---

## 1. Complete 315-Ability Classification

### 1.1 Summary Rollup

All **315** abilities in `abilities.json` are classified exactly once. Counts sum strictly to `212 + 103 = 315`.

| Tier | Family / Missing Subsystem | Count |
|---|---|---:|
| **Fase 6 Active** | `F6-DAMAGE-POWER-MOD` | 67 |
| **Fase 6 Active** | `F6-STAT-GUARD-REACT` | 33 |
| **Fase 6 Active** | `F6-STATUS-IMMUNITY-CURE` | 18 |
| **Fase 6 Active** | `F6-SURVIVAL-OHKO` | 18 |
| **Fase 6 Active** | `F6-WEATHER` | 17 |
| **Fase 6 Active** | `F6-TYPE-IMMUNITY-ABSORB` | 14 |
| **Fase 6 Active** | `F6-CONTACT-REACT` | 13 |
| **Fase 6 Active** | `F6-ENTRY` | 13 |
| **Fase 6 Active** | `F6-PRIORITY-ACTION` | 10 |
| **Fase 6 Active** | `F6-SWITCH-EOT` | 9 |
| **Fase 6 Active subtotal** | | **212** |
| **Fase 7+ Passive** | `F7-VOLATILES-LOCKS-TRAPPING` | 29 |
| **Fase 7+ Passive** | `F7-FORM-CHANGES` | 18 |
| **Fase 7+ Passive** | `F7-DOUBLES-ALLY` | 16 |
| **Fase 7+ Passive** | `F7-HELD-ITEMS` | 15 |
| **Fase 7+ Passive** | `F7-TERRAINS` | 11 |
| **Fase 7+ Passive** | `F7-FIELD-HAZARDS-SCREENS` | 4 |
| **Fase 7+ Passive** | `F7-OVERWORLD-OR-NONE` | 4 |
| **Fase 7+ Passive** | `F7-WEATHER-PRIMAL` | 3 |
| **Fase 7+ Passive** | `F7-CATALOG-DATA-BLOCKED` | 3 |
| **Fase 7+ Passive subtotal** | | **103** |
| **Total** | | **315** |

**Classification decisions worth recording for `ADR-0005` (`#52`):**

- **`F6-PRIORITY-ACTION`** is a dedicated Fase 6 family for move-order / action-gate abilities (`prankster`, `gale-wings`, `stall`, `triage`, `mycelium-might`, `truant`, `quick-draw`, `queenly-majesty`, `dazzling`, `armor-tail`). It is counted inside the Fase 6 Active total.
- **`truant`** is resolved explicitly as a Fase 6 turn-gate hook (alternating action skip), **not** a Fase 7 volatile and **not** a required `PendingAction` if the ability hook gates the turn; it can be promoted to a `PendingAction` if `#52`/`#57` prefer that.
- **`vessel-of-ruin`, `sword-of-ruin`, `tablets-of-ruin`, `beads-of-ruin`** were promoted from the prompt's "check feasibility" F7 bucket to **Fase 6 Active** (`F6-STAT-GUARD-REACT`): in single battles "all Pokémon except itself" affects only the opponent, so a holder-aware 0.75× stat modifier on the opponent's stat is expressible with Fase 6 mechanics.
- **`opportunist`** was promoted from the prompt's F7 Doubles list to **Fase 6 Active** (`F6-STAT-GUARD-REACT`): copying the opposing battler's stat boosts works in 1v1. **`mirror-herb`** is an item ability and stays F7 (`F7-HELD-ITEMS`).
- **`tera-shell`** was promoted from F7 Form Changes to **Fase 6 Active** (`F6-SURVIVAL-OHKO`): the "full-HP damage is resisted" effect needs no Terapagos form change.
- **`sweet-veil`** and **`pastel-veil`** are **Fase 6 Active** for the holder's own sleep/poison immunity in 1v1; their ally-protection radius is a Fase 7 Doubles extension.
- **`eelevate`** is **Fase 6 Active** for Ground immunity + KO highest-stat boost; its Spikes/Toxic Spikes/Sticky Web immunity is moot until Fase 7 hazards exist.
- **`rivalry`, `heavy-metal`, `light-metal`** are **Fase 7+ Passive** (`F7-CATALOG-DATA-BLOCKED`): `PokemonEntry` has no `gender` or `weight` field (verified: fields are only `speciesId`, `speciesSlug`, `formSlug`, `isDefaultForm`, `displayName`, `types`, `baseStats`, `abilitySlug`, `moves`), so these need a catalog schema/data addition.
- **`primordial-sea`, `desolate-land`, `delta-stream`** are `F7-WEATHER-PRIMAL`: permanent, unremovable weather plus move-failure/type-effectiveness overrides go beyond the Fase 6 five-turn weather rules.
- **`damp`, `soundproof`, `bulletproof`, `unseen-fist`, `piercing-drill`** stay F7 even though they are flag-based, because they gate Protect/Aftermath or item-like volatility; `damp` can be promoted once `#52` locks explosion/Aftermath flags if desired.
- **`anticipation`, `forewarn`** are Fase 6 `F6-ENTRY` as display-only scouting hooks (they use the existing catalog; no new subsystem).
- **`spicy-spray`** and **`cotton-down`** are `F6-CONTACT-REACT` with a note that canonical trigger is "hit by a move" rather than contact-only; `cotton-down`'s catalog `shortEffect` text is also inconsistent with its canonical effect and should be checked in `#59`.

### 1.2 16 Showcase Starter Abilities (Live `pokemon.json`)

All 16 starters in `RosterSelector.STARTER_SLUGS` exist in the live catalog. 15 of 16 starter abilities are **Fase 6 Active**; only Gengar's `cursed-body` remains Fase 7+ Passive because Disable is a volatile/move-lock subsystem.

| Starter | Types | Ability Slug | Ability Name | Tier | Family | Current Status | Fase 6 Note |
|---|---|---|---|---|---|---|---|
| `pikachu` | ELECTRIC | `static` | Static | Fase 6 Active | `F6-CONTACT-REACT` | Passive today → activate | 30% paralysis on contact; seeded RNG hook. |
| `charizard` | FIRE, FLYING | `blaze` | Blaze | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Passive today → activate | 1.5× Fire at ≤1/3 max HP. |
| `squirtle` | WATER | `torrent` | Torrent | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Passive today → activate | 1.5× Water at ≤1/3 max HP. |
| `bulbasaur` | GRASS, POISON | `overgrow` | Overgrow | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Passive today → activate | 1.5× Grass at ≤1/3 max HP. |
| `gengar` | GHOST, POISON | `cursed-body` | Cursed Body | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Passive today | Needs Disable volatile; stays passive in Fase 6. |
| `machop` | FIGHTING | `guts` | Guts | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Passive today → activate | 1.5× Attack with major status; also ignores Burn Attack penalty. |
| `pidgeot` | NORMAL, FLYING | `intimidate` | Intimidate | Fase 6 Active | `F6-ENTRY` | **Active today** | Migrate flat `-15` Attack delta to `-1` Attack stage (F6-04). |
| `onix` | ROCK, GROUND | `sturdy` | Sturdy | Fase 6 Active | `F6-SURVIVAL-OHKO` | **Active today** | Preserve OHKO block + full-HP endure; adapt to holder-aware hooks. |
| `weezing` | POISON | `levitate` | Levitate | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Passive today → activate | Ground move immunity. |
| `alakazam` | PSYCHIC | `synchronize` | Synchronize | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Passive today → activate | Reflects received burn/paralysis/poison. |
| `lapras` | WATER, ICE | `drizzle` | Drizzle | Fase 6 Active | `F6-ENTRY` | **Active today** | Keep rain setter; adopt five-turn weather duration (F6-06). |
| `dewgong` | WATER, ICE | `thick-fat` | Thick Fat | Fase 6 Active | `F6-SURVIVAL-OHKO` | Passive today → activate | Halves Fire and Ice damage taken. |
| `muk` | POISON | `stench` | Stench | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Passive today → activate | 10% flinch chance on damaging hits (F6-05 flinch). |
| `ninetales` | FIRE | `flash-fire` | Flash Fire | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Passive today → activate | Fire immunity + activation Fire 1.5× latch. |
| `pinsir` | BUG | `hyper-cutter` | Hyper Cutter | Fase 6 Active | `F6-STAT-GUARD-REACT` | Passive today → activate | Prevents Attack stage lowering. |
| `snorlax` | NORMAL | `immunity` | Immunity | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Passive today → activate | Poison immunity. |

### 1.3 Complete 315-Row Ability Table

| ID | Slug | Display Name | Tier | Hook Family / Missing Subsystem | Implementation Notes |
|---:|---|---|---|---|---|
| 1 | `stench` | Stench | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 10% flinch chance on damaging hits; offensive secondary hook (uses F6-05 flinch). |
| 2 | `drizzle` | Drizzle | Fase 6 Active | `F6-ENTRY` | Active today; keep rain setter and adopt 5-turn weather duration in F6-06. |
| 3 | `speed-boost` | Speed Boost | Fase 6 Active | `F6-SWITCH-EOT` | End-of-turn +1 Speed stage (F6-04 7-stat stages). |
| 4 | `battle-armor` | Battle Armor | Fase 6 Active | `F6-SURVIVAL-OHKO` | Blocks critical hits on holder (F6-05 crit immunity hook). |
| 5 | `sturdy` | Sturdy | Fase 6 Active | `F6-SURVIVAL-OHKO` | Active today; keep OHKO block + full-HP lethal-hit endurance, works with holder-aware hooks. |
| 6 | `damp` | Damp | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Blocks Self-Destruct/Explosion/Aftermath; needs move flags + Aftermath gate (candidate promotion in F6 if flag exists). |
| 7 | `limber` | Limber | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Immunity to paralysis (status immunity hook). |
| 8 | `sand-veil` | Sand Veil | Fase 6 Active | `F6-WEATHER` | Sand evasion boost + sandstorm chip immunity (F6-06). |
| 9 | `static` | Static | Fase 6 Active | `F6-CONTACT-REACT` | 30% paralysis to contact attacker (MoveFlags contact). |
| 10 | `volt-absorb` | Volt Absorb | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Electric immunity + heal 1/4 max HP. |
| 11 | `water-absorb` | Water Absorb | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Water immunity + heal 1/4 max HP. |
| 12 | `oblivious` | Oblivious | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Blocks infatuation/Captivate; volatile mental state missing. |
| 13 | `cloud-nine` | Cloud Nine | Fase 6 Active | `F6-WEATHER` | Negates weather effects for all battlers while active (F6-06). |
| 14 | `compound-eyes` | Compound Eyes | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.3x accuracy modifier. |
| 15 | `insomnia` | Insomnia | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Immunity to sleep. |
| 16 | `color-change` | Color Change | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Type changes to incoming move type; persistent type-override state outside F6. |
| 17 | `immunity` | Immunity | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Immunity to poison. |
| 18 | `flash-fire` | Flash Fire | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Fire immunity + Fire 1.5x after activation (needs activation latch). |
| 19 | `shield-dust` | Shield Dust | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Blocks incoming secondary effects (status/flinch/stat drop). |
| 20 | `own-tempo` | Own Tempo | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Immunity to confusion; volatile status missing. |
| 21 | `suction-cups` | Suction Cups | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Blocks forced switching (trapping/lock subsystem). |
| 22 | `intimidate` | Intimidate | Fase 6 Active | `F6-ENTRY` | Active today; migrate flat -15 Attack delta to -1 Attack stage (F6-04) + guard-dog interaction. |
| 23 | `shadow-tag` | Shadow Tag | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Trapping opponent prevents voluntary switch; trapping subsystem missing. |
| 24 | `rough-skin` | Rough Skin | Fase 6 Active | `F6-CONTACT-REACT` | Contact attacker takes 1/8 max HP chip. |
| 25 | `wonder-guard` | Wonder Guard | Fase 6 Active | `F6-SURVIVAL-OHKO` | Blocks damaging moves that are not super effective (damage-calc hook). |
| 26 | `levitate` | Levitate | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Ground move immunity. |
| 27 | `effect-spore` | Effect Spore | Fase 6 Active | `F6-CONTACT-REACT` | 30% chance of paralysis/poison/sleep on contact attacker (RNG among three statuses). |
| 28 | `synchronize` | Synchronize | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Copies burn/paralysis/poison back to inflictor. |
| 29 | `clear-body` | Clear Body | Fase 6 Active | `F6-STAT-GUARD-REACT` | Prevents stat lowering by other battlers. |
| 30 | `natural-cure` | Natural Cure | Fase 6 Active | `F6-SWITCH-EOT` | Cures major status on switch-out (switch hook + status state). |
| 31 | `lightning-rod` | Lightning Rod | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Electric immunity + SpAtk +1; draw-in redirect moot in 1v1. |
| 32 | `serene-grace` | Serene Grace | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Doubles secondary-effect chance. |
| 33 | `swift-swim` | Swift Swim | Fase 6 Active | `F6-WEATHER` | 2x Speed in rain (F6-04 Speed lookup + F6-06 weather). |
| 34 | `chlorophyll` | Chlorophyll | Fase 6 Active | `F6-WEATHER` | 2x Speed in strong sunlight. |
| 35 | `illuminate` | Illuminate | Fase 7+ Passive | `F7-OVERWORLD-OR-NONE` | Wild encounter rate; no battle effect. |
| 36 | `trace` | Trace | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Copies opponent ability on entry; dynamic ability swap not in F6. |
| 37 | `huge-power` | Huge Power | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 2x Attack in battle. |
| 38 | `poison-point` | Poison Point | Fase 6 Active | `F6-CONTACT-REACT` | 30% poison to contact attacker. |
| 39 | `inner-focus` | Inner Focus | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Immunity to flinch. |
| 40 | `magma-armor` | Magma Armor | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Immunity to freeze. |
| 41 | `water-veil` | Water Veil | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Immunity to burn. |
| 42 | `magnet-pull` | Magnet Pull | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Traps Steel opponents; trapping subsystem missing. |
| 43 | `soundproof` | Soundproof | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Immunity to sound-flagged moves; needs sound MoveFlag (could join F6 MoveFlags). |
| 44 | `rain-dish` | Rain Dish | Fase 6 Active | `F6-WEATHER` | End-of-turn 1/16 max HP heal in rain. |
| 45 | `sand-stream` | Sand Stream | Fase 6 Active | `F6-ENTRY` | Entry sandstorm setter (5-turn F6-06 weather). |
| 46 | `pressure` | Pressure | Fase 6 Active | `F6-SWITCH-EOT` | Targeted moves cost +1 PP; engine PP hook on holder. |
| 47 | `thick-fat` | Thick Fat | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves Fire and Ice damage taken. |
| 48 | `early-bird` | Early Bird | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Sleep counter drains twice as fast. |
| 49 | `flame-body` | Flame Body | Fase 6 Active | `F6-CONTACT-REACT` | 30% burn to contact attacker. |
| 50 | `run-away` | Run Away | Fase 7+ Passive | `F7-OVERWORLD-OR-NONE` | Wild escape guarantee; no battle effect in trainer battle. |
| 51 | `keen-eye` | Keen Eye | Fase 6 Active | `F6-STAT-GUARD-REACT` | Prevents accuracy lowering (F6-04 accuracy stage guard). |
| 52 | `hyper-cutter` | Hyper Cutter | Fase 6 Active | `F6-STAT-GUARD-REACT` | Prevents Attack lowering by others. |
| 53 | `pickup` | Pickup | Fase 7+ Passive | `F7-HELD-ITEMS` | Held-item pickup after battle; held-item subsystem missing. |
| 54 | `truant` | Truant | Fase 6 Active | `F6-PRIORITY-ACTION` | Decision: modeled as F6 turn-gate alternation hook (not a volatile); skips every second action. |
| 55 | `hustle` | Hustle | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x physical power, 0.8x accuracy. |
| 56 | `cute-charm` | Cute Charm | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Contact infatuation; volatile infatuation missing. |
| 57 | `plus` | Plus | Fase 7+ Passive | `F7-DOUBLES-ALLY` | 1.5x SpAtk only with allied Plus/Minus; Doubles-only. |
| 58 | `minus` | Minus | Fase 7+ Passive | `F7-DOUBLES-ALLY` | 1.5x SpAtk only with allied Plus/Minus; Doubles-only. |
| 59 | `forecast` | Forecast | Fase 7+ Passive | `F7-FORM-CHANGES` | Castform type/form change by weather; form-change subsystem missing. |
| 60 | `sticky-hold` | Sticky Hold | Fase 7+ Passive | `F7-HELD-ITEMS` | Protects held item; held-item subsystem missing. |
| 61 | `shed-skin` | Shed Skin | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | 33% end-of-turn major-status cure. |
| 62 | `guts` | Guts | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x Attack with major status (also ignores burn Attack penalty). |
| 63 | `marvel-scale` | Marvel Scale | Fase 6 Active | `F6-SURVIVAL-OHKO` | 1.5x Defense with major status. |
| 64 | `liquid-ooze` | Liquid Ooze | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Inverts Drain healing into damage to the draining attacker. |
| 65 | `overgrow` | Overgrow | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Pinch: 1.5x Grass power at <=1/3 max HP. |
| 66 | `blaze` | Blaze | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Pinch: 1.5x Fire power at <=1/3 max HP. |
| 67 | `torrent` | Torrent | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Pinch: 1.5x Water power at <=1/3 max HP. |
| 68 | `swarm` | Swarm | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Pinch: 1.5x Bug power at <=1/3 max HP. |
| 69 | `rock-head` | Rock Head | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Blocks recoil damage. |
| 70 | `drought` | Drought | Fase 6 Active | `F6-ENTRY` | Entry strong sunlight setter (5-turn F6-06 weather). |
| 71 | `arena-trap` | Arena Trap | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Traps grounded opponents; trapping subsystem missing. |
| 72 | `vital-spirit` | Vital Spirit | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Immunity to sleep. |
| 73 | `white-smoke` | White Smoke | Fase 6 Active | `F6-STAT-GUARD-REACT` | Prevents stat lowering by others. |
| 74 | `pure-power` | Pure Power | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 2x Attack in battle. |
| 75 | `shell-armor` | Shell Armor | Fase 6 Active | `F6-SURVIVAL-OHKO` | Blocks critical hits on holder. |
| 76 | `air-lock` | Air Lock | Fase 6 Active | `F6-WEATHER` | Negates weather effects while holder active. |
| 77 | `tangled-feet` | Tangled Feet | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Evasion doubles while confused; volatile confusion missing. |
| 78 | `motor-drive` | Motor Drive | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Electric immunity + Speed +1. |
| 79 | `rivalry` | Rivalry | Fase 7+ Passive | `F7-CATALOG-DATA-BLOCKED` | Needs gender data absent from PokemonEntry and both PokeAPI payloads' normalized schema. |
| 80 | `steadfast` | Steadfast | Fase 6 Active | `F6-STAT-GUARD-REACT` | Speed +1 whenever holder flinches. |
| 81 | `snow-cloak` | Snow Cloak | Fase 6 Active | `F6-WEATHER` | Hail evasion boost + hail chip immunity. |
| 82 | `gluttony` | Gluttony | Fase 7+ Passive | `F7-HELD-ITEMS` | Berry trigger threshold; held-item subsystem missing. |
| 83 | `anger-point` | Anger Point | Fase 6 Active | `F6-STAT-GUARD-REACT` | Attack to +6 stage after taking a critical hit. |
| 84 | `unburden` | Unburden | Fase 7+ Passive | `F7-HELD-ITEMS` | Speed doubles after losing held item. |
| 85 | `heatproof` | Heatproof | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves Fire damage and burn residual damage. |
| 86 | `simple` | Simple | Fase 6 Active | `F6-STAT-GUARD-REACT` | Doubles stat-stage changes (capped at +-6). |
| 87 | `dry-skin` | Dry Skin | Fase 6 Active | `F6-WEATHER` | Weather heal/chip (rain +1/8, sun -1/8), Water absorb, Fire 1.25x weakness. |
| 88 | `download` | Download | Fase 6 Active | `F6-ENTRY` | Entry: +1 Attack or SpAtk based on opponent's weaker defense. |
| 89 | `iron-fist` | Iron Fist | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.2x punch-flagged moves (needs punch MoveFlag). |
| 90 | `poison-heal` | Poison Heal | Fase 6 Active | `F6-SWITCH-EOT` | End-of-turn 1/8 heal when poisoned in place of poison damage. |
| 91 | `adaptability` | Adaptability | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | STAB multiplier 1.5x -> 2.0x. |
| 92 | `skill-link` | Skill Link | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Multi-hit moves always hit maximum count. |
| 93 | `hydration` | Hydration | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Cures major status at end of turn during rain. |
| 94 | `solar-power` | Solar Power | Fase 6 Active | `F6-WEATHER` | 1.5x SpAtk in sun, 1/8 max HP chip at end of turn. |
| 95 | `quick-feet` | Quick Feet | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | 1.5x Speed with a major status ailment. |
| 96 | `normalize` | Normalize | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | All holder moves become Normal-type. |
| 97 | `sniper` | Sniper | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Critical hits deal 3x instead of 2x. |
| 98 | `magic-guard` | Magic Guard | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Blocks indirect/residual damage (burn/weather/recoil). |
| 99 | `no-guard` | No Guard | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | All moves used by and against holder bypass accuracy. |
| 100 | `stall` | Stall | Fase 6 Active | `F6-PRIORITY-ACTION` | Holder moves last within its priority bracket. |
| 101 | `technician` | Technician | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x power for moves with base power <= 60. |
| 102 | `leaf-guard` | Leaf Guard | Fase 6 Active | `F6-WEATHER` | Blocks major status while strong sunlight is active. |
| 103 | `klutz` | Klutz | Fase 7+ Passive | `F7-HELD-ITEMS` | Disables held item effects. |
| 104 | `mold-breaker` | Mold Breaker | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Bypasses defender abilities during holder's moves. |
| 105 | `super-luck` | Super Luck | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Adds +1 critical-hit stage to holder's moves. |
| 106 | `aftermath` | Aftermath | Fase 6 Active | `F6-CONTACT-REACT` | Contact attacker loses 1/4 max HP when holder faints. |
| 107 | `anticipation` | Anticipation | Fase 6 Active | `F6-ENTRY` | Display-only entry scouting from opponent move catalog. |
| 108 | `forewarn` | Forewarn | Fase 6 Active | `F6-ENTRY` | Display-only entry reveal of opponent's strongest move. |
| 109 | `unaware` | Unaware | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Ignores opponent's stat stages in damage/accuracy (F6-04). |
| 110 | `tinted-lens` | Tinted Lens | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 2x damage on not-very-effective hits. |
| 111 | `filter` | Filter | Fase 6 Active | `F6-SURVIVAL-OHKO` | 0.75x damage from super-effective moves. |
| 112 | `slow-start` | Slow Start | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Halves Attack and Speed for first 5 turns (needs turn counter). |
| 113 | `scrappy` | Scrappy | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Normal/Fighting moves hit Ghost types. |
| 114 | `storm-drain` | Storm Drain | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Water immunity + SpAtk +1; draw-in redirect moot in 1v1. |
| 115 | `ice-body` | Ice Body | Fase 6 Active | `F6-WEATHER` | End-of-turn 1/16 heal in hail + hail chip immunity. |
| 116 | `solid-rock` | Solid Rock | Fase 6 Active | `F6-SURVIVAL-OHKO` | 0.75x damage from super-effective moves. |
| 117 | `snow-warning` | Snow Warning | Fase 6 Active | `F6-ENTRY` | Entry hail/snow setter (F6-06 weather; HAIL vs SNOW naming in ADR-0004). |
| 118 | `honey-gather` | Honey Gather | Fase 7+ Passive | `F7-OVERWORLD-OR-NONE` | After-battle Honey pickup; no battle effect. |
| 119 | `frisk` | Frisk | Fase 7+ Passive | `F7-HELD-ITEMS` | Reveals opponent held item; held-item subsystem missing. |
| 120 | `reckless` | Reckless | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.2x recoil-flagged moves. |
| 121 | `multitype` | Multitype | Fase 7+ Passive | `F7-FORM-CHANGES` | Arceus plate type/form change; held item + form change missing. |
| 122 | `flower-gift` | Flower Gift | Fase 7+ Passive | `F7-FORM-CHANGES` | Cherrim form and ally stat boost in sun; form-change subsystem missing. |
| 123 | `bad-dreams` | Bad Dreams | Fase 6 Active | `F6-SWITCH-EOT` | End-of-turn 1/8 damage to sleeping opponents. |
| 124 | `pickpocket` | Pickpocket | Fase 7+ Passive | `F7-HELD-ITEMS` | Steals attacker's held item on contact. |
| 125 | `sheer-force` | Sheer Force | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.3x power for moves with secondary effects, suppresses secondaries. |
| 126 | `contrary` | Contrary | Fase 6 Active | `F6-STAT-GUARD-REACT` | Inverts all stat-stage changes. |
| 127 | `unnerve` | Unnerve | Fase 7+ Passive | `F7-HELD-ITEMS` | Prevents opponents eating Berries. |
| 128 | `defiant` | Defiant | Fase 6 Active | `F6-STAT-GUARD-REACT` | Attack +2 when any stat is lowered. |
| 129 | `defeatist` | Defeatist | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Halves Attack and SpAtk at <=50% max HP. |
| 130 | `cursed-body` | Cursed Body | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | 30% Disable on hit; Disable volatile missing. |
| 131 | `healer` | Healer | Fase 7+ Passive | `F7-DOUBLES-ALLY` | End-of-turn ally status cure; Doubles/ally targeting missing. |
| 132 | `friend-guard` | Friend Guard | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Ally damage reduction; Doubles/ally targeting missing. |
| 133 | `weak-armor` | Weak Armor | Fase 6 Active | `F6-STAT-GUARD-REACT` | On physical hit: Speed +1, Defense -1. |
| 134 | `heavy-metal` | Heavy Metal | Fase 7+ Passive | `F7-CATALOG-DATA-BLOCKED` | Weight doubles; PokemonEntry has no weight field. |
| 135 | `light-metal` | Light Metal | Fase 7+ Passive | `F7-CATALOG-DATA-BLOCKED` | Weight halves; PokemonEntry has no weight field. |
| 136 | `multiscale` | Multiscale | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves damage taken at full HP. |
| 137 | `toxic-boost` | Toxic Boost | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x Attack when poisoned or badly poisoned. |
| 138 | `flare-boost` | Flare Boost | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x SpAtk when burned. |
| 139 | `harvest` | Harvest | Fase 7+ Passive | `F7-HELD-ITEMS` | Berry restoration after end of turn. |
| 140 | `telepathy` | Telepathy | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Protects from ally damaging moves; Doubles-only. |
| 141 | `moody` | Moody | Fase 6 Active | `F6-SWITCH-EOT` | End-of-turn random stat +2 / another -1 (RNG + 7-stat stages). |
| 142 | `overcoat` | Overcoat | Fase 6 Active | `F6-WEATHER` | Immune to weather chip damage (and powder moves if modeled). |
| 143 | `poison-touch` | Poison Touch | Fase 6 Active | `F6-CONTACT-REACT` | 30% poison on contact. |
| 144 | `regenerator` | Regenerator | Fase 6 Active | `F6-SWITCH-EOT` | Heals 1/3 max HP on switch-out. |
| 145 | `big-pecks` | Big Pecks | Fase 6 Active | `F6-STAT-GUARD-REACT` | Prevents Defense lowering. |
| 146 | `sand-rush` | Sand Rush | Fase 6 Active | `F6-WEATHER` | 2x Speed during sandstorm + sand chip immunity. |
| 147 | `wonder-skin` | Wonder Skin | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Non-damaging incoming moves become 50% accuracy. |
| 148 | `analytic` | Analytic | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.3x power when moving last (turn-order hook). |
| 149 | `illusion` | Illusion | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Illusion appearance/disguise state; volatile/form subsystem missing. |
| 150 | `imposter` | Imposter | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Transforms on entry; Transform/copy state missing. |
| 151 | `infiltrator` | Infiltrator | Fase 7+ Passive | `F7-FIELD-HAZARDS-SCREENS` | Bypasses screens/Safeguard/Substitute; screens and Substitute are Fase 7. |
| 152 | `mummy` | Mummy | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Rewrites attacker's ability on contact; dynamic ability swap missing. |
| 153 | `moxie` | Moxie | Fase 6 Active | `F6-STAT-GUARD-REACT` | Attack +1 after KOing a target. |
| 154 | `justified` | Justified | Fase 6 Active | `F6-STAT-GUARD-REACT` | Attack +1 when hit by Dark move. |
| 155 | `rattled` | Rattled | Fase 6 Active | `F6-STAT-GUARD-REACT` | Speed +1 when hit by Dark/Ghost/Bug move. |
| 156 | `magic-bounce` | Magic Bounce | Fase 7+ Passive | `F7-FIELD-HAZARDS-SCREENS` | Reflects status moves; screens/field reflection subsystem missing. |
| 157 | `sap-sipper` | Sap Sipper | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Grass immunity + Attack +1. |
| 158 | `prankster` | Prankster | Fase 6 Active | `F6-PRIORITY-ACTION` | Status moves +1 priority (F6 priority hook). |
| 159 | `sand-force` | Sand Force | Fase 6 Active | `F6-WEATHER` | 1.3x Rock/Ground/Steel power in sand + sand chip immunity. |
| 160 | `iron-barbs` | Iron Barbs | Fase 6 Active | `F6-CONTACT-REACT` | Contact attacker takes 1/8 max HP chip. |
| 161 | `zen-mode` | Zen Mode | Fase 7+ Passive | `F7-FORM-CHANGES` | Darmanitan form switch by HP; form-change subsystem missing. |
| 162 | `victory-star` | Victory Star | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.1x accuracy for holder's side (self in 1v1). |
| 163 | `turboblaze` | Turboblaze | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Bypasses defender abilities. |
| 164 | `teravolt` | Teravolt | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Bypasses defender abilities. |
| 165 | `aroma-veil` | Aroma Veil | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Protects allies from mental-state moves; volatile/ally subsystem missing. |
| 166 | `flower-veil` | Flower Veil | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Protects friendly Grass types; Doubles/ally scope missing. |
| 167 | `cheek-pouch` | Cheek Pouch | Fase 7+ Passive | `F7-HELD-ITEMS` | Restores HP on Berry consumption. |
| 168 | `protean` | Protean | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Type change to used move type; type-override state missing. |
| 169 | `fur-coat` | Fur Coat | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves physical damage taken. |
| 170 | `magician` | Magician | Fase 7+ Passive | `F7-HELD-ITEMS` | Steals target's held item on damaging move. |
| 171 | `bulletproof` | Bulletproof | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Blocks bullet/ball/bomb-flagged moves; needs bullet MoveFlag + flag subsystem. |
| 172 | `competitive` | Competitive | Fase 6 Active | `F6-STAT-GUARD-REACT` | SpAtk +2 when any stat is lowered. |
| 173 | `strong-jaw` | Strong Jaw | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x bite-flagged moves (needs bite MoveFlag). |
| 174 | `refrigerate` | Refrigerate | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Normal moves become Ice + 1.3x power. |
| 175 | `sweet-veil` | Sweet Veil | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Prevents sleep for holder in 1v1; ally protection is F7 Doubles. |
| 176 | `stance-change` | Stance Change | Fase 7+ Passive | `F7-FORM-CHANGES` | Aegislash form change before move; form-change subsystem missing. |
| 177 | `gale-wings` | Gale Wings | Fase 6 Active | `F6-PRIORITY-ACTION` | Flying moves +1 priority at full HP (F6 priority hook). |
| 178 | `mega-launcher` | Mega Launcher | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x aura/pulse-flagged moves (needs pulse MoveFlag). |
| 179 | `grass-pelt` | Grass Pelt | Fase 7+ Passive | `F7-TERRAINS` | Defense boost on Grassy Terrain; terrain subsystem missing. |
| 180 | `symbiosis` | Symbiosis | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Passes held item to ally; Doubles + held items missing. |
| 181 | `tough-claws` | Tough Claws | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.33x contact-flagged moves. |
| 182 | `pixilate` | Pixilate | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Normal moves become Fairy + 1.3x power. |
| 183 | `gooey` | Gooey | Fase 6 Active | `F6-CONTACT-REACT` | Lowers contact attacker's Speed by 1 stage. |
| 184 | `aerilate` | Aerilate | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Normal moves become Flying + 1.3x power. |
| 185 | `parental-bond` | Parental Bond | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Damaging moves hit twice, second hit 0.5x. |
| 186 | `dark-aura` | Dark Aura | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.33x Dark power for all battlers on field. |
| 187 | `fairy-aura` | Fairy Aura | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.33x Fairy power for all battlers on field. |
| 188 | `aura-break` | Aura Break | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Reverses Dark Aura / Fairy Aura to 0.75x. |
| 189 | `primordial-sea` | Primordial Sea | Fase 7+ Passive | `F7-WEATHER-PRIMAL` | Unremovable heavy rain + Fire move failure; beyond F6 5-turn weather. |
| 190 | `desolate-land` | Desolate Land | Fase 7+ Passive | `F7-WEATHER-PRIMAL` | Unremovable harsh sunlight + Water move failure; beyond F6 5-turn weather. |
| 191 | `delta-stream` | Delta Stream | Fase 7+ Passive | `F7-WEATHER-PRIMAL` | Unremovable air current weakens Flying super-effectiveness; beyond F6 weather. |
| 192 | `stamina` | Stamina | Fase 6 Active | `F6-STAT-GUARD-REACT` | Defense +1 whenever hit by a move. |
| 193 | `wimp-out` | Wimp Out | Fase 6 Active | `F6-SWITCH-EOT` | Auto-switch below 50% HP (uses F6 switch hooks). |
| 194 | `emergency-exit` | Emergency Exit | Fase 6 Active | `F6-SWITCH-EOT` | Auto-switch below 50% HP (uses F6 switch hooks). |
| 195 | `water-compaction` | Water Compaction | Fase 6 Active | `F6-STAT-GUARD-REACT` | Defense +2 when hit by a Water move. |
| 196 | `merciless` | Merciless | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Guaranteed critical hit against poisoned targets (F6-05). |
| 197 | `shields-down` | Shields Down | Fase 7+ Passive | `F7-FORM-CHANGES` | Minior form change + status immunity in Meteor Form; form subsystem missing. |
| 198 | `stakeout` | Stakeout | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 2x power against a target that switched in this turn. |
| 199 | `water-bubble` | Water Bubble | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves Fire damage, doubles Water power, burn immunity. |
| 200 | `steelworker` | Steelworker | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x Steel power. |
| 201 | `berserk` | Berserk | Fase 6 Active | `F6-STAT-GUARD-REACT` | SpAtk +1 when HP drops below half. |
| 202 | `slush-rush` | Slush Rush | Fase 6 Active | `F6-WEATHER` | 2x Speed during hail. |
| 203 | `long-reach` | Long Reach | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Holder's moves never make contact (MoveFlags override). |
| 204 | `liquid-voice` | Liquid Voice | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Sound-flagged moves become Water-type (needs sound MoveFlag). |
| 205 | `triage` | Triage | Fase 6 Active | `F6-PRIORITY-ACTION` | Healing moves +3 priority. |
| 206 | `galvanize` | Galvanize | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Normal moves become Electric + 1.2x power. |
| 207 | `surge-surfer` | Surge Surfer | Fase 7+ Passive | `F7-TERRAINS` | 2x Speed on Electric Terrain. |
| 208 | `schooling` | Schooling | Fase 7+ Passive | `F7-FORM-CHANGES` | Wishiwashi form by HP; form-change subsystem missing. |
| 209 | `disguise` | Disguise | Fase 7+ Passive | `F7-FORM-CHANGES` | Blocks first damage + form change; form-change subsystem missing. |
| 210 | `battle-bond` | Battle Bond | Fase 7+ Passive | `F7-FORM-CHANGES` | Ash-Greninja form after KO; form-change subsystem missing. |
| 211 | `power-construct` | Power Construct | Fase 7+ Passive | `F7-FORM-CHANGES` | Zygarde Complete Form below 50% HP; form-change subsystem missing. |
| 212 | `corrosion` | Corrosion | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Bypasses Poison/Steel poison immunity. |
| 213 | `comatose` | Comatose | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Treated as asleep; status-immunity/status behavior hook. |
| 214 | `queenly-majesty` | Queenly Majesty | Fase 6 Active | `F6-PRIORITY-ACTION` | Blocks opposing priority moves. |
| 215 | `innards-out` | Innards Out | Fase 6 Active | `F6-CONTACT-REACT` | Fainting from opponent's move deals remaining HP as damage. |
| 216 | `dancer` | Dancer | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Copies another battler's dance move; volatile trigger state missing. |
| 217 | `battery` | Battery | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Ally move power 1.3x; Doubles-only. |
| 218 | `fluffy` | Fluffy | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves contact damage taken, doubles Fire damage taken. |
| 219 | `dazzling` | Dazzling | Fase 6 Active | `F6-PRIORITY-ACTION` | Blocks opposing priority moves. |
| 220 | `soul-heart` | Soul-Heart | Fase 6 Active | `F6-STAT-GUARD-REACT` | SpAtk +1 whenever any Pokémon faints. |
| 221 | `tangling-hair` | Tangling Hair | Fase 6 Active | `F6-CONTACT-REACT` | Lowers contact attacker's Speed by 1 stage. |
| 222 | `receiver` | Receiver | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Gains fainted ally's ability; Doubles/ally + dynamic ability swap missing. |
| 223 | `power-of-alchemy` | Power of Alchemy | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Gains fainted ally's ability; Doubles/ally missing. |
| 224 | `beast-boost` | Beast Boost | Fase 6 Active | `F6-STAT-GUARD-REACT` | Raises highest stat by 1 stage after KOing a target. |
| 225 | `rks-system` | RKS System | Fase 7+ Passive | `F7-FORM-CHANGES` | Silvally type/form by held Memory. |
| 226 | `electric-surge` | Electric Surge | Fase 7+ Passive | `F7-TERRAINS` | Sets Electric Terrain on entry. |
| 227 | `psychic-surge` | Psychic Surge | Fase 7+ Passive | `F7-TERRAINS` | Sets Psychic Terrain on entry. |
| 228 | `misty-surge` | Misty Surge | Fase 7+ Passive | `F7-TERRAINS` | Sets Misty Terrain on entry. |
| 229 | `grassy-surge` | Grassy Surge | Fase 7+ Passive | `F7-TERRAINS` | Sets Grassy Terrain on entry. |
| 230 | `full-metal-body` | Full Metal Body | Fase 6 Active | `F6-STAT-GUARD-REACT` | Prevents stat lowering by other battlers. |
| 231 | `shadow-shield` | Shadow Shield | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves damage taken at full HP. |
| 232 | `prism-armor` | Prism Armor | Fase 6 Active | `F6-SURVIVAL-OHKO` | 0.75x damage from super-effective moves. |
| 233 | `neuroforce` | Neuroforce | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.25x super-effective damage dealt. |
| 234 | `intrepid-sword` | Intrepid Sword | Fase 6 Active | `F6-ENTRY` | Attack +1 on entry (F6 entry hook + 7-stat stage). |
| 235 | `dauntless-shield` | Dauntless Shield | Fase 6 Active | `F6-ENTRY` | Defense +1 on entry (F6 entry hook + 7-stat stage). |
| 236 | `libero` | Libero | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Type change to used move type; type-override state missing. |
| 237 | `ball-fetch` | Ball Fetch | Fase 7+ Passive | `F7-OVERWORLD-OR-NONE` | Poké Ball fetch; no battle effect. |
| 238 | `cotton-down` | Cotton Down | Fase 6 Active | `F6-CONTACT-REACT` | Lowers Speed on being hit; catalog shortEffect text differs from canonical effect (note for #59). |
| 239 | `propeller-tail` | Propeller Tail | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Ignores redirection abilities; effectively no-op in 1v1. |
| 240 | `mirror-armor` | Mirror Armor | Fase 6 Active | `F6-STAT-GUARD-REACT` | Reflects stat-lowering effects back to source. |
| 241 | `gulp-missile` | Gulp Missile | Fase 7+ Passive | `F7-FORM-CHANGES` | Cramorant form change after Surf/Dive; form-change subsystem missing. |
| 242 | `stalwart` | Stalwart | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Ignores redirection abilities; effectively no-op in 1v1. |
| 243 | `steam-engine` | Steam Engine | Fase 6 Active | `F6-STAT-GUARD-REACT` | Speed boost when hit by Fire or Water (stage magnitude to lock in ADR-0004). |
| 244 | `punk-rock` | Punk Rock | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.3x sound moves dealt, 0.5x sound damage taken (needs sound flag). |
| 245 | `sand-spit` | Sand Spit | Fase 6 Active | `F6-WEATHER` | Sets sandstorm for 5 turns when hit by an attack. |
| 246 | `ice-scales` | Ice Scales | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves special damage taken. |
| 247 | `ripen` | Ripen | Fase 7+ Passive | `F7-HELD-ITEMS` | Doubles Berry effect. |
| 248 | `ice-face` | Ice Face | Fase 7+ Passive | `F7-FORM-CHANGES` | Ice head blocks physical hit + form change. |
| 249 | `power-spot` | Power Spot | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Powers up adjacent allies' moves; Doubles-only. |
| 250 | `mimicry` | Mimicry | Fase 7+ Passive | `F7-TERRAINS` | Type changes to match terrain. |
| 251 | `screen-cleaner` | Screen Cleaner | Fase 7+ Passive | `F7-FIELD-HAZARDS-SCREENS` | Removes screens on entry; screens subsystem missing. |
| 252 | `steely-spirit` | Steely Spirit | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Powers up ally Steel moves; Doubles-only. |
| 253 | `perish-body` | Perish Body | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Perish countdown on contact; perish volatile missing. |
| 254 | `wandering-spirit` | Wandering Spirit | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Swaps abilities on contact; dynamic ability swap missing. |
| 255 | `gorilla-tactics` | Gorilla Tactics | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Choice-lock to first selected move; volatile move lock missing. |
| 256 | `neutralizing-gas` | Neutralizing Gas | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Suppresses abilities of all battlers; aura/suppression state missing. |
| 257 | `pastel-veil` | Pastel Veil | Fase 6 Active | `F6-STATUS-IMMUNITY-CURE` | Prevents poison on holder in 1v1; ally protection is F7 Doubles. |
| 258 | `hunger-switch` | Hunger Switch | Fase 7+ Passive | `F7-FORM-CHANGES` | Morpeko form alternates every turn; form-change subsystem missing. |
| 259 | `quick-draw` | Quick Draw | Fase 6 Active | `F6-PRIORITY-ACTION` | Chance to move first within priority bracket (RNG hook). |
| 260 | `unseen-fist` | Unseen Fist | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Contact moves bypass Protect/Detect; Protect volatile missing. |
| 261 | `curious-medicine` | Curious Medicine | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Resets ally stat changes on entry; Doubles/ally-only. |
| 262 | `transistor` | Transistor | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Boosts Electric-type move power (multiplier to lock in ADR-0005). |
| 263 | `dragons-maw` | Dragon’s Maw | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x Dragon power. |
| 264 | `chilling-neigh` | Chilling Neigh | Fase 6 Active | `F6-STAT-GUARD-REACT` | Attack +1 after KOing a target. |
| 265 | `grim-neigh` | Grim Neigh | Fase 6 Active | `F6-STAT-GUARD-REACT` | SpAtk +1 after KOing a target. |
| 266 | `as-one-glastrier` | As One | Fase 7+ Passive | `F7-HELD-ITEMS` | Combines Unnerve (held items) + Chilling Neigh; held-item half blocked. |
| 267 | `as-one-spectrier` | As One | Fase 7+ Passive | `F7-HELD-ITEMS` | Combines Unnerve (held items) + Grim Neigh; held-item half blocked. |
| 268 | `lingering-aroma` | Lingering Aroma | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Rewrites attacker's ability on contact; dynamic ability swap missing. |
| 269 | `seed-sower` | Seed Sower | Fase 7+ Passive | `F7-TERRAINS` | Sets Grassy Terrain when hit. |
| 270 | `thermal-exchange` | Thermal Exchange | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Attack +1 when hit by Fire; immunity to burn. |
| 271 | `anger-shell` | Anger Shell | Fase 6 Active | `F6-STAT-GUARD-REACT` | On HP < 50%: Def/SpDef -1, Atk/SpAtk/Speed +1. |
| 272 | `purifying-salt` | Purifying Salt | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Major-status immunity + halves Ghost damage taken. |
| 273 | `well-baked-body` | Well-Baked Body | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Fire immunity + Defense +2. |
| 274 | `wind-rider` | Wind Rider | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Wind-flagged move immunity + Attack +1 (needs wind MoveFlag). |
| 275 | `guard-dog` | Guard Dog | Fase 6 Active | `F6-STAT-GUARD-REACT` | Attack +1 when intimidated; prevents forced switching. |
| 276 | `rocky-payload` | Rocky Payload | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x Rock power. |
| 277 | `wind-power` | Wind Power | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Wind hit charges next Electric move to 2x power (needs latch state). |
| 278 | `zero-to-hero` | Zero to Hero | Fase 7+ Passive | `F7-FORM-CHANGES` | Palafin form change on switch-out. |
| 279 | `commander` | Commander | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Enters ally Dondozo; Doubles-only. |
| 280 | `electromorphosis` | Electromorphosis | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Being hit charges next Electric move to 2x power (latch state). |
| 281 | `protosynthesis` | Protosynthesis | Fase 7+ Passive | `F7-TERRAINS` | Sun-form highest-stat boost / Booster Energy held item; form+item subsystem. |
| 282 | `quark-drive` | Quark Drive | Fase 7+ Passive | `F7-TERRAINS` | Electric Terrain highest-stat boost / Booster Energy held item. |
| 283 | `good-as-gold` | Good as Gold | Fase 6 Active | `F6-STAT-GUARD-REACT` | Immunity to opponent status moves. |
| 284 | `vessel-of-ruin` | Vessel of Ruin | Fase 6 Active | `F6-STAT-GUARD-REACT` | Single-battle Aura: opponent SpAtk 0.75x (promoted from F7 after feasibility check). |
| 285 | `sword-of-ruin` | Sword of Ruin | Fase 6 Active | `F6-STAT-GUARD-REACT` | Single-battle Aura: opponent Defense 0.75x (promoted from F7 after feasibility check). |
| 286 | `tablets-of-ruin` | Tablets of Ruin | Fase 6 Active | `F6-STAT-GUARD-REACT` | Single-battle Aura: opponent Attack 0.75x (promoted from F7 after feasibility check). |
| 287 | `beads-of-ruin` | Beads of Ruin | Fase 6 Active | `F6-STAT-GUARD-REACT` | Single-battle Aura: opponent SpDef 0.75x (promoted from F7 after feasibility check). |
| 288 | `orichalcum-pulse` | Orichalcum Pulse | Fase 6 Active | `F6-ENTRY` | Entry sunlight setter + Attack boost while sun active. |
| 289 | `hadron-engine` | Hadron Engine | Fase 7+ Passive | `F7-TERRAINS` | Entry Electric Terrain + SpAtk boost; terrain subsystem missing. |
| 290 | `opportunist` | Opportunist | Fase 6 Active | `F6-STAT-GUARD-REACT` | Copies opponent stat boosts; feasible 1v1 (promoted from prompt's Doubles list). |
| 291 | `cud-chew` | Cud Chew | Fase 7+ Passive | `F7-HELD-ITEMS` | Reuses consumed Berry next turn. |
| 292 | `sharpness` | Sharpness | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x slicing-flagged moves (needs slicing MoveFlag). |
| 293 | `supreme-overlord` | Supreme Overlord | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Atk/SpAtk boost per fainted party ally (Party already tracks fainted). |
| 294 | `costar` | Costar | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Copies ally stat changes on entry; Doubles-only. |
| 295 | `toxic-debris` | Toxic Debris | Fase 7+ Passive | `F7-FIELD-HAZARDS-SCREENS` | Sets Toxic Spikes on physical hit; hazards subsystem missing. |
| 296 | `armor-tail` | Armor Tail | Fase 6 Active | `F6-PRIORITY-ACTION` | Blocks opposing priority moves. |
| 297 | `earth-eater` | Earth Eater | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Ground immunity + heal 1/4 max HP. |
| 298 | `mycelium-might` | Mycelium Might | Fase 6 Active | `F6-PRIORITY-ACTION` | Status moves go last and ignore opponent ability. |
| 299 | `minds-eye` | Mind’s Eye | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Ignores evasion stages, prevents accuracy drops, Normal/Fighting hit Ghost. |
| 300 | `supersweet-syrup` | Supersweet Syrup | Fase 6 Active | `F6-ENTRY` | Once-per-battle entry: adjacent opponents' evasion -1 (single opponent in 1v1). |
| 301 | `hospitality` | Hospitality | Fase 7+ Passive | `F7-DOUBLES-ALLY` | Heals ally 25% on entry; Doubles-only. |
| 302 | `toxic-chain` | Toxic Chain | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Chance to badly poison on hit (offensive secondary hook). |
| 303 | `embody-aspect` | Embody Aspect | Fase 7+ Passive | `F7-FORM-CHANGES` | Terastallized Ogerpon form stat boost. |
| 304 | `tera-shift` | Tera Shift | Fase 7+ Passive | `F7-FORM-CHANGES` | Terapagos Terastal Form on entry. |
| 305 | `tera-shell` | Tera Shell | Fase 6 Active | `F6-SURVIVAL-OHKO` | Damage at full HP is resisted (promoted: effect needs no form change). |
| 306 | `teraform-zero` | Teraform Zero | Fase 7+ Passive | `F7-FORM-CHANGES` | Stellar Form neutralizes weather/terrain. |
| 307 | `poison-puppeteer` | Poison Puppeteer | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Poison also confuses; confusion volatile missing. |
| 308 | `piercing-drill` | Piercing Drill | Fase 7+ Passive | `F7-VOLATILES-LOCKS-TRAPPING` | Contact moves bypass Protect; Protect volatile missing. |
| 309 | `dragonize` | Dragonize | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | Normal moves become Dragon + 1.2x power. |
| 310 | `mega-sol` | Mega Sol | Fase 6 Active | `F6-WEATHER` | Holder uses moves as if harsh sunlight were active (holder-local sun override). |
| 311 | `spicy-spray` | Spicy Spray | Fase 6 Active | `F6-CONTACT-REACT` | Burns an attacker that damages the holder (any damaging hit). |
| 312 | `eelevate` | Eelevate | Fase 6 Active | `F6-TYPE-IMMUNITY-ABSORB` | Ground immunity + KO highest-stat boost; hazard immunity moot until F7 hazards. |
| 313 | `fire-mane` | Fire Mane | Fase 6 Active | `F6-DAMAGE-POWER-MOD` | 1.5x Fire power. |
| 314 | `aura-guard` | Aura Guard | Fase 6 Active | `F6-SURVIVAL-OHKO` | Halves damage from contact moves. |
| 315 | `special-order` | Special Order | Fase 6 Active | `F6-ENTRY` | SpAtk +1 on entry. |
---

## 2. Quantified `MoveCompiler` Unlock Breakdown (All 920 Moves)

### 2.1 Live Baseline vs. `MoveCompiler` Scenarios

Baseline was verified directly against live Java: `CURATED=42`, `COMPILED=283`, `PLAYABLE=325/920 (35.3%)`, `UNSUPPORTED=595`.

**Critical primary-source finding — category-label mismatch (`#60` blocker):** `moves.json` stores the four combined categories with hyphens (`"damage-ailment"`, `"damage-lower"`, `"damage-raise"`, `"damage-heal"`), while `MoveCompiler.tryCompile` switches on plus-sign labels (`"damage+ailment"`, `"damage+lower"`, `"damage+raise"`, `"damage+heal"`). The compiler's four combined handlers are therefore unreachable for the bundled snapshot: all non-curated entries in those categories fall through to `UNSUPPORTED`. Live Java confirms `nuzzle`, `giga-drain`, `howl`, and `power-up-punch` are `UNSUPPORTED` despite their mechanics being expressible by the existing handlers. The 175 hyphenated-category catalog rows split as: `damage-ailment` 84, `damage-lower` 52, `damage-raise` 28, `damage-heal` 11. Only the plus-sign synthetic fixtures in `MoveCompilerTest` exercise those handlers today.

#### A. Current live compiler (as-is)

| Scenario | CURATED | COMPILED | PLAYABLE / 920 | % | UNSUPPORTED | Net new playable vs. baseline |
|---|---:|---:|---:|---:|---:|---:|
| Baseline (Fase 5) | 42 | 283 | 325 | 35.3% | 595 | — |
| + 7-stat stages only | 42 | 336 | 378 | 41.1% | 542 | +53 |
| + Critical hits only | 42 | 303 | 345 | 37.5% | 575 | +20 |
| + Flinch only | 42 | 309 | 351 | 38.2% | 569 | +26 |
| + 7-Stat + Crits + Flinch (combined) | 42 | 383 | 425 | 46.2% | 495 | +100 |

- **Incremental unlocks are disjoint in the live catalog:** `+53` 7-stat (`net-good-stats` moves whose stats are not only `attack`), `+20` crit (`damage` moves with `critRate > 0`), `+26` flinch (`damage` moves with `flinchChance > 0`), and `+1` multi-pillar overlap (`sky-attack`: crit + flinch). Total `+100`.
- The prompt's expectation that 7-stat stages also unlock `damage-lower` / `damage-raise` is **blocked by the hyphen/plus mismatch**: those 80 rows stay `UNSUPPORTED` even when 7-stat support is enabled.
- `net-good-stats` remaining `UNSUPPORTED` under 7-stat: 6 with non-standard targets and 1 guard case; `ailment` volatile 11; `field-effect` 15; `whole-field-effect` 13; `swagger` 4; `damage-heal` 10 (hyphen label); `damage(guard)` 72 (`power == null` / Multi-target / etc.); `meta == null` 92; `unique` 105.

#### B. With the category-label mismatch fixed (hyphen → plus normalization)

These figures isolate the bug: simply normalizing the four hyphenated categories to the compiler's plus labels unlocks 63 moves under Fase 5 rules alone (`COMPILED` 283 → 346; playable **388/920 = 42.2%**; `UNSUPPORTED` 532).

| Scenario (label fix applied) | CURATED | COMPILED | PLAYABLE / 920 | % | UNSUPPORTED | Net new playable vs. live baseline |
|---|---:|---:|---:|---:|---:|---:|
| Label fix only (Fase 5 rules) | 42 | 346 | 388 | 42.2% | 532 | +63 |
| + 7-stat stages only | 42 | 471 | 513 | 55.8% | 407 | +188 |
| + Critical hits only | 42 | 369 | 411 | 44.7% | 509 | +86 |
| + Flinch only | 42 | 375 | 417 | 45.3% | 503 | +92 |
| + 7-Stat + Crits + Flinch (combined) | 42 | 524 | 566 | 61.5% | 354 | +241 |

Under the label fix, combined unlocks add **178** playable moves over the label-fix baseline (388 → 566): 7-stat stages add 125 moves (`net-good-stats` plus `damage-lower` / `damage-raise`), and crit/flinch add 53 more (including damage-ailment/damage-lower/raise entries that also carry crit/flinch). The label fix + F6 pillars still leave 354 `UNSUPPORTED` (Section 2.3). Recommendation for `#52`/`#60`: normalize labels in `MoveCompiler` (accept both forms, or fix `moves.json` via sync) and lock one spelling in `ADR-0004`; the fix belongs in `#60` (or immediately in `#53` if compiler normalization is pulled forward).

### 2.2 Two-Turn, Weather-Modified & Candidate Curated Unique Moves

All 27 two-turn catalog slugs are present in `moves.json`. Their baseline compiler status is noted; **none** currently carries `PendingAction` charge/recharge/semi-invulnerable semantics — compiled entries execute as ordinary one-turn moves, so `F6-07` (`#57`) must add the queue semantics (curated overrides or explicit multi-turn metadata) without inflating the raw `COMPILED` count.

| Group | Catalog count | Slugs & current status (live compiler → label-fixed combined) |
|---|---:|---|
| **Charge** (2-turn) | 10 | `solar-beam` CURATED; `solar-blade`, `skull-bash`, `meteor-beam` COMPILED; `freeze-shock`, `ice-burn` UNSUPPORTED (hyphen label → COMPILED with label fix); `geomancy` UNSUPPORTED (7-stat → COMPILED); `razor-wind`, `sky-attack` UNSUPPORTED (crit/flinch → COMPILED); `electro-shot` UNSUPPORTED (`meta == null`, stays UNSUPPORTED). |
| **Recharge** (2-turn) | 10 | All 10 COMPILED already: `hyper-beam`, `giga-impact`, `blast-burn`, `frenzy-plant`, `hydro-cannon`, `rock-wrecker`, `roar-of-time`, `prismatic-laser`, `eternabeam`, `meteor-assault`. Need explicit recharge semantics from `#57`. |
| **Semi-invulnerable** (2 turns) | 7 | `dig`, `dive`, `fly`, `phantom-force`, `shadow-force`, `sky-drop` baseline COMPILED; `bounce` UNSUPPORTED (hyphen `damage-ailment` → COMPILED with label fix). All need semi-invulnerable charge-turn semantics from `#57`. |

**Weather-modified moves** (live status → label-fixed combined status):

| Move | Catalog facts | Live baseline | After label fix + F6 pillars | F6-06 / #60 semantics needed |
|---|---|---|---|---|
| `solar-beam` | SPECIAL GRASS, 120 power, acc 100, curated | CURATED | CURATED | Currently instant 120 in sun / 60 otherwise; needs 2-turn charge in non-sun (`PendingAction`) and sun 1.5×/no-charge interaction with Fire/Water (see ADR-0004). |
| `solar-blade` | PHYSICAL GRASS, 125 power, acc 100 | COMPILED | COMPILED | Ordinary instant damage today; needs charge/sun-skip in `#57`/`#60`. |
| `thunder` | SPECIAL ELECTRIC, 110 power, acc 70, curated | CURATED | CURATED | Accuracy must become 100% in rain / 50% in sun (F6-06). |
| `hurricane` | SPECIAL FLYING, 110 power, acc 70, `damage-ailment` confusion | UNSUPPORTED | UNSUPPORTED (`confusion` volatile) | Weather-driven accuracy 70→100 (rain) / 50 (sun) only matters if confusion is ever modeled; stays F7 unsupported for now. |
| `blizzard` | SPECIAL ICE, 110 power, acc 70, `damage-ailment` freeze, all-opponents | UNSUPPORTED (hyphen label) | COMPILED | Accuracy 70→100 in hail/snow; needs F6-06 + label fix; multi-target 1v1 maps to single defender. |
| `synthesis`, `moonlight`, `morning-sun` | STATUS, heal 50%, self | COMPILED | COMPILED | Flat 50% today; F6-06 should vary heal to 2/3 in sun, 1/4 in rain/sand/hail. |
| `weather-ball` | SPECIAL NORMAL, 50 power, acc 100 | COMPILED | COMPILED | Flat Normal 50 today; F6-06 should change type and double power to 100 under weather. |
| `growth` | STATUS, `net-good-stats` Atk +1 / SpA +1 | UNSUPPORTED (non-Attack stat) | COMPILED (7-stat) | In sun should raise Atk/SpA by +2 stages; needs weather-aware stat change in `#60`. |
| `sunny-day`, `rain-dance`, `sandstorm`, `hail`, `snowscape` | STATUS, curated setters | CURATED | CURATED | All five are curated; F6-06 adds five-turn duration and resolves `HAIL` vs. `SNOW` in ADR-0004. |

**Candidate curated `unique` / `power == null` moves to pair with `#60` (`F6-10`):**

| Kind | Catalog slugs (all live-present; `power == null` unless noted) |
|---|---|
| Fixed / level / fraction damage | `seismic-toss` (PHYS physical, FIGHTING, acc 100), `night-shade` (SPEC GHOST, acc 100), `dragon-rage` (SPEC DRAGON, acc 100), `sonic-boom` (SPEC NORMAL, acc 90), `super-fang` (PHYS NORMAL, acc 90), `natures-madness` (SPEC FAIRY, acc 90) |
| Weather / status / HP / speed scaling | `weather-ball` (50, weather type+power), `facade` (70, doubles with status), `hex` (65, doubles vs status), `growth` (status+weather stages), `gyro-ball`, `low-kick`, `grass-knot`, `heavy-slam`, `electro-ball`, `flail`, `reversal`, `return`, `frustration`, `magnitude`, `present`, `final-gambit`, `wring-out`, `crush-grip`, `heat-crash` |
| Two-turn curated candidates | `hyper-beam`, `giga-impact`, `blast-burn`, `frenzy-plant`, `hydro-cannon`, `rock-wrecker`, `roar-of-time`, `prismatic-laser`, `eternabeam`, `meteor-assault` (recharge); `fly`, `dig`, `dive`, `bounce`, `phantom-force`, `shadow-force`, `sky-drop` (semi-invulnerable); `solar-blade`, `skull-bash`, `sky-attack`, `razor-wind`, `freeze-shock`, `ice-burn`, `geomancy`, `meteor-beam` (charge) |
| Excluded / stays F7 | `electro-shot` (`meta == null`), all `unique` utility moves (`transform`, `metronome`, `protect`, `substitute`, `trick-room`, `terrain` setters), Z-move variable entries (`*-physical` / `*-special` with `power == null`) |

### 2.3 Remaining Fase 7+ `UNSUPPORTED` Breakdown

Exact reason breakdown after applying the label fix **and** all three F6 pillars (7-stat + crits + flinch): `UNSUPPORTED = 354` (total `COMPILED = 524`, `CURATED = 42`, `PLAYABLE = 566`). Sums strictly to 354.

| Exact unsupported reason | Count | Notes |
|---|---:|---|
| `category:unique` | 105 | Uncurated exotic utility moves. |
| `meta == null` | 92 | Newer Gen IX rows / sparse metadata (e.g. `electro-shot`). |
| `damage(guard)` | 72 | Fixed-power guard failures: `power == null` variable damage, unsupported targets, etc. |
| `category:field-effect` | 15 | Field-effect moves (`field-effect`, not weather). |
| `category:whole-field-effect` | 13 | Non-weather whole-field moves (terrains, Trick Room, etc.). |
| `damage+ailment(trap)` | 10 | Volatile trap ailments. |
| `damage+ailment(confusion)` | 10 | Confusion volatile. |
| `net-good-stats(target)` | 6 | Unsupported stat-change targets. |
| `ailment(confusion)` | 4 | Confusion volatile. |
| `category:swagger` | 4 | Swagger category. |
| `damage+ailment(guard)` | 3 | Guard failures in combined damage+ailment rows. |
| `ailment(no-type-immunity)` | 3 | Ailment with no inferred immunity path. |
| `heal(guard)` | 3 | Heal guard failures (e.g. non-self target/heal bounds). |
| `ailment(guard)` | 2 | Ailment guard failures. |
| `ailment(leech-seed)` / `ailment(nightmare)` / `ailment(infatuation)` / `ailment(torment)` / `ailment(yawn)` / `ailment(embargo)` / `ailment(heal-block)` / `ailment(unknown)` | 1 each (8) | Volatile ailment families. |
| `damage+ailment(unknown)` / `damage+ailment(silence)` / `damage+ailment(leech-seed)` | 1 each (3) | Volatile combined-ailment rows. |
| `net-good-stats(guard)` | 1 | Guard failure. |
| **Total** | **354** | |

For reference, the **current live compiler** combined scenario (`+7-stat + crit + flinch` without label normalization) has `UNSUPPORTED = 495`: the same 354 non-label blockers plus 141 rows still blocked by the hyphenated-category mismatch (175 hyphen rows minus 34 already curated or otherwise counted). Fixing the label mismatch is therefore the single highest-leverage change before `#60` expands compiler coverage.

---

## 3. Contact-Move Metadata Trade-Off Comparison for `ADR-0005`

Grounded in `ADR-0002` (normalized JSON schemas, `schemaVersion: 1`) and `docs/research/pokeapi-v2-payload-audit.md` (PokéAPI v2 `/move/{id}` has no contact/punch/bite/slice flags; `moves.json` currently stores only `meta` + `statChanges` with no flags array).

| Option | Schema Impact (`moves.json`) | Accuracy / Fidelity | Maintenance & Sync Cost | DSL & Runtime Impact | Verdict for ADR-0005 |
|---|---|---|---|---|---|
| **A. Heuristic (`MoveCategory.PHYSICAL` = contact)** | None (`schemaVersion: 1` unchanged) | **Low** — misclassifies major non-contact physical moves (`earthquake`, `rock-slide`, `stone-edge`, `rock-throw`, `bullet-seed`, `icicle-spear`, `self-destruct`, `explosion`, `razor-leaf`, `pin-missile`) and contact special moves (`grass-knot`, `petal-dance`, `draining-kiss`, `infestation`, `wring-out`, `electro-drift`). | Zero | Zero new fields; simple predicate on `MoveCategory`. | **Rejected** — breaks canonical interactions (`Earthquake` triggering `Static` / `Rough Skin`). |
| **B. Curated static `MoveFlags` / contact registry in Java (`com.pokemon.data.MoveFlags`)** | None (`schemaVersion: 1` unchanged; 100% backward-compatible with `CatalogTest` & `PokeApiSyncTest`) | **100% exact** for all 920 cataloged moves once seeded from the canonical Bulbapedia/Showdown flag table (explicit contact set, plus sound/punch/bite/slicing/pulse/wind/bullet/ball/bomb/recoil flags needed by Fase 6 abilities). | Low — single static immutable set/map in `com.pokemon.data`, easily extended; `--sync-pokeapi` stays PokéAPI-only. | Clean: `Move` / `Battle` / `MoveEntry` lookup passes immutable `EnumSet<MoveFlag>` without changing the six `com.pokemon.api` interfaces. | **Recommended (Primary)** under `schemaVersion: 1` — zero JSON migration, zero PokéAPI gap. |
| **C. Bump `moves.json` to `schemaVersion: 2` with `makesContact` / `flags[]`** | Breaking schema bump (`schemaVersion: 2`), updates `MoveEntry`, `Catalog`, `CatalogTest`, `PokeApiNormalizer`, `PokeApiSyncTest`, and requires external flag data because PokéAPI v2 omits flags. | **100% exact** once populated from a secondary data source. | High — `--sync-pokeapi` cannot populate flags from PokéAPI v2 alone, creating a hybrid sync dependency. | Adds `boolean makesContact` / `List<String> flags` to `MoveEntry`. | **Deferred** — unnecessary churn for Fase 6 when Option B gives 100% accuracy under `schemaVersion: 1` and covers punch/bite/slicing/sound flags too. |

**Recommended `MoveFlags` set for ADR-0005:** `CONTACT`, `PUNCH`, `BITE`, `SLICING`, `AURA_PULSE`, `SOUND`, `WIND`, `BULLET_BALL_BOMB`, `RECOIL`, `EXPLOSION` (the last three support `recoil`/`rock-head`/`reckless`, `bulletproof`, and `damp` if promoted). Every flag must be derived from one immutable Java registry keyed by move slug, with an explicit default (`false`) and a unit-test snapshot asserting all 920 slugs resolve deterministically.

---

## 4. Exact Deterministic JUnit 5 Test Collision Map (`F6-03`–`F6-10`)

Scanned all **23** JUnit 5 test classes (158 tests). **17** classes contain assertions/fixtures impacted by Fase 6-03 through F6-10; **6** are unaffected (`HealingEdgeCaseTest`, `PowerPointsTest`, `PokeApiSyncTest`, `PokeApiClientTest`, `RosterSelectorTest`, `StatusConditionsTest` — latter uses NORMAL-type direct status application, so no canonical type-immunity collision).

| Test File | Test Method(s) & Line(s) | Legacy Assumption / Seeded Assertion | Impacted By | Required Alignment |
|---|---|---|---|---|
| `src/test/java/com/pokemon/battle/AbilityTest.java` | `registryLoaderAndLegacyConstructorResolveAbilitiesCorrectly` L75–108; `sturdyBlocksOhkoAndGuillotineWithZeroDamage` L112–136; `sturdySurvivesLethalFormulaAndDirectDamageAtFullHpAndKOsOnSubsequentHit` L140–172; `intimidateLowersOpponentAttackOnBattleStartAndVoluntarySwitch` L175–203; `drizzleSetsRainAndSuppressesDuplicateAnnouncementWhenAlreadyRaining` L206–222; `onEntryFiresOnForcedSwitchAndFaintReplacementButNotWhenPartyIsDefeated` L226–260; `simultaneousEntryFiresFasterFirstAndBreaksSpeedTiesDeterministically` L264–306 | Flat Intimidate `-15`: L186 asserts Attack clamp `10 - 15 -> 1`, L201 asserts `80 - 15 = 65`, L245 asserts `70 - 15 = 55`, L259 asserts `100 - 15 = 85`. Legacy `new Ability(name, effect)` constructors at L268–269, L294–295, L298–299, L302–303. Guillotine seed `4110L`. Drizzle `Rain` announcement at L218–222. | F6-03 (damage attribution, status seeds), F6-04 (Intimidate stage `-1`), F6-06 (weather duration), F6-08/F6-09 (holder-aware Ability API/hooks) | Migrate Intimidate assertions to Attack `-1` stage outcome (e.g. stage value or post-stage Attack), update Ability constructor calls to new holder-aware API, keep Sturdy hook semantics through new hook surface, keep Drizzle rain setter. |
| `src/test/java/com/pokemon/data/AbilityRegistryTest.java` | `everyCatalogAbilityKeyResolvesToNonNullAbility` L52–67; `sturdyPreservesFase4HooksAndMetadata` L84–109; `intimidatePreservesFase4EntryHook` L112–130; `drizzlePreservesFase4EntryHook` L133–152; `unimplementedCatalogAbilitiesResolveAsPassive` L160–190; `passiveCatalogAbilityActsAsSafeNoOpInBattle` L192–226; `pokemonLoaderAttachesPassiveCatalogAbilityMetadata` L229–246; `loadCatalogFromJsonReaderBindsActiveAndPassiveAbilities` L248–288 | L92 asserts `activeKeys() == Set.of("sturdy", "intimidate", "drizzle")` (3 active). L127 asserts Intimidate drops Attack by 15 (`80 -> 65`). Parameterized passive cases L161–173 include `static`, `flash-fire`, `levitate`, `effect-spore`, `synchronize`, `thick-fat`, `guts`, `overgrow`, `blaze`, `torrent` (all Fase 6 Active in this audit); L212–214 asserts passive onEntry no-op; L239–244 asserts Pikachu `static` is passive with `NoEffect.INSTANCE`; L283–287 asserts `wonder-guard` passive. | F6-04 (Intimidate stage), F6-06 (Drizzle/hail), F6-08/F6-09 (active count 3 → 212, hook API for Passive vs Active) | Update `activeKeys()` expectation to the locked F6-09 active set (target 212 if all F6 Active wired); move Fase 6 Active slugs out of the passive parameterized list (keep `cursed-body`, and other true F7 passives); replace `static`/`wonder-guard` passive fixtures with F7 slugs; adapt guard-accessor assertions to new holder-aware `Ability` API. |
| `src/test/java/com/pokemon/battle/BattleRandomDeterminismTest.java` | `matchingSeedsProduceIdenticalPrimitiveSequences` L39–72; `battleEngineProducesIdenticalOutputStreamsForMatchingSeeds` L83–90; `mainCliSeedFlagProducesIdenticalOutputAcrossRuns` L93–102 | Single `FormulaDamage` seeded draw loop (L54, L67–71) and identical-output comparisons assume current RNG consumption order. Extra critical/flinch draws inside damage will shift downstream seeded sequences even though paired-run equality remains true. | F6-05 (crit/flinch RNG draw order), F6-03 (damage pipeline) | Lock RNG consumption order in ADR-0004; keep paired-run equality tests; update any hard-coded seed fixtures in dependent tests together with the pipeline. |
| `src/test/java/com/pokemon/data/CatalogTest.java` | `buildsLevel50BattlerWithAuthenticMovePpAndPassiveAbilityFallback` L288–325; fixture abilities around L24–149 | L301 constructs legacy `new Ability(displayName, new NoEffect())`; L323–324 assert `getBlocksOhko()` / `getSurvivesLethalHit()` guards on passive ability. Fixture moves use synthetic `"damage+ailment"` category at L93 (plus sign). | F6-08 (Ability constructor/hook API), F6-10 (category normalization compatibility) | Replace legacy Ability constructor in fixture with the new holder-aware factory/API; ensure any category normalization still accepts both `"damage+ailment"` fixture and hyphenated catalog rows. |
| `src/test/java/com/pokemon/battle/Fase1EdgeCaseTest.java` | `thunderWaveOnGroundAndParalyzedDefenderPrintsImmunityFirst` L57–77; `willOWispOnFireAndBurnedDefenderPrintsImmunityFirst` L79–99; `furyAttackStopsImmediatelyWhenDefenderFaints` L101–115; `bodySlamTriggersParalysisOnDeterministicSeed` L118–135; `jumpKickMissFaintsAttackerOnCrashDamage` L138–167 | L88 applies `Burn` directly to Fire-type Charizard and asserts `isBurned()` — collides with canonical Fire-type burn immunity if enforced in `Burn`. Seed 1L in Body Slam (L124–133) assumes roll order: hit → damage → paralysis; seed 42L Fury Attack assumes Weighted then damage; `findSeedWithFirstDoubleAtLeast` L36–50 assumes first RNG after CPU pick is accuracy. Jump Kick crash attribution (L161–166) burns Machop; seed finder sensitive to added crit draws. | F6-03 (canonical status type immunities, CrashDamage attribution), F6-05 (crit/flinch RNG order) | Decide whether type immunity lives in `Burn`/status effect or move applicability; if in effect, switch Charizard fixture to a non-Fire target (or pre-apply via test seam); regenerate deterministic seeds after locking RNG order, especially Body Slam/Fury Attack/Jump Kick. |
| `src/test/java/com/pokemon/battle/Fase2SimulationTest.java` | `level50StatFormulaMatchesPokemonLoaderRoster` L61–81; `physicalAndSpecialMovesRouteToRespectiveCombatStats` L84–110; `movePriorityAndSpeedOrderAcrossQuickAttackNormalAndCounter` L115–135; `statusMutualExclusivityAndSleepCountdownWakeUp` L137–183; `endOfRoundResidualDamageAppliesPoisonBurnAndEscalatingToxic` L186–226; `videoDslMovesIntegrateAcrossPainSplitCounterEndeavorAndSelfDestruct` L229–275 | Seeded sleep countdown (`initialSleepTurns` L164, output L181–182) assumes current RNG draw order; Pain Split exact 100 HP L243–244; Counter exact `DamageTaken * 2` L259; residual exact `-10 HP` / `-20 HP` / `-30 HP` L205–206, L223–225; physical/special seeded comparison L109. | F6-03 (damage attribution, residual/status immunity), F6-04 (stage system 0-stage equivalence), F6-05 (crit RNG), F6-06 (weather chip not active in these fixtures) | Keep exact residual/status numbers where events unchanged; regenerate sleep/physical seeds after ADR-0004 RNG lock; verify Counter attribution with clean damage attribution contract. |
| `src/test/java/com/pokemon/effects/FormulaDamageCategoryTest.java` | `physicalAndSpecialCategoriesRouteToDistinctStatPairs` L56–78; `singleArgConstructorDefaultsToPhysicalCategory` L80–95; `moveRegistryRoutesRegisteredSpecialAndPhysicalMovesToExpectedStats` L97–144 | L76–77 exact seeded damage `6` and `272` using seed `42L` first-roll comment L70; L132 asserts special damage `>= 120`; L142 asserts physical damage in `1..15` under seed `514L` initial roll. Extra crit roll / Burn halving / weather modifiers / 7-stat stages alter exact values and RNG draw positions. | F6-03 (Burn physical halving, clean damage), F6-04 (7-stat stages), F6-05 (crit RNG), F6-06 (weather damage modifiers) | Recompute exact seeded expectations after ADR-0004 RNG order lock; ensure uncritted/unburned/neutral-weather fixtures keep deterministic baseline or add explicit crit-disabled fixtures; keep category routing invariants (`>=120`, `1..15`) if thresholds survive. |
| `src/test/java/com/pokemon/data/FullCatalogIntegrityTest.java` | `bundledSnapshotHasCompleteCatalogAndLoadsFastOffline` L28–45; `resolvesFormSlugsSpeciesSlugsDexIdsAndUnicodeDisplayNames` L48–64; `everyCatalogPokemonLoadsIntoPlayableBattlerWithValidMovesAndNonNullAbility` L67–136 | L111–119 asserts Ability hooks `getOnEntry()`, `getBlocksOhko()`, `getSurvivesLethalHit()` non-null; L126–133 smoke-executes first move for all 1,025 battlers in fresh seeded `Battle` probes. Holder-aware Ability API changes accessor surface; active entry/weather hooks may mutate probe state or print. | F6-08/F6-09 (Ability hook API, 212 active abilities), F6-07 (multi-turn pending actions could affect smoke execution) | Update Ability accessor assertions to new hook architecture; ensure `onEntry`/first-move smoke execution remains exception-free and side-effect-safe for active catalog abilities. |
| `src/test/java/com/pokemon/battle/MajorStatusTest.java` | `burnedOrParalyzedBattlerCannotReceiveSecondMajorStatus` L32–68; `sleepingBattlerLosesExactRolledTurnsThenWakesAndActs` L71–101; `frozenBattlerThawsOnKnownLowRollSeedAndActs` L104–131 | Seed `2L` sleep duration expects 2 lost turns L89 (draw order: CPU pick → Spore accuracy → sleep duration); seed `42L` freeze thaw expects first thaw roll `< 0.20` L114–126. Status fixtures are NORMAL-type (safe from type immunity), but extra crit/flinch draws or status-gate reordering shift rolls. | F6-03 (canonical status type immunities, status gates), F6-05 (RNG draw order) | Re-verify/re-seed sleep and freeze fixtures after ADR-0004 pipeline/RNG order lock; keep mutual-exclusivity assertions. |
| `src/test/java/com/pokemon/moves/VideoDslMovesTest.java` | `counterHasNegativePriorityFailsAtZeroDamageAndDoublesLastDamageDealt` L139–163; `psywaveDealsLevelScaledDamageWithinHalfToOnePointFiveTimesLevel` L165–180; `brineDealsBasePowerAboveHalfHpAndDoublesPowerAtOrBelowHalfHp` L323–352; `guillotineUsesThirtyPercentAccuracyAtEqualLevels` L392–411; `guillotineScalesAccuracyWithLevelAdvantage` L413–425; `venoshockExecuteDoublesDamageAgainstPoisonedAndBadlyPoisonedDefenders` L462–497; `cascadeEscalatesDamageAcrossThreeHitsWhenAllStepsConnect` L540–575; `tripleKickEscalatesAcrossAllThreeHitsUnderSeed42` L576–600; `tripleKickHaltsImmediatelyWhenFirstOrSecondKickMisses` L601–628 | Exact seeded brine/venoshock damage `29`/`56` at L349–351 and L493–496; seed `42L`; Triple Kick/Cascade parse seeded per-hit damage L522–539; Counter exact `2 * 25 = 50` L161; Guillotine seeds `4110L`/`6439L` L396–425. Extra crit draws, Burn halving, damage attribution, or +20 → stage change affect exact values/seeds. | F6-03 (CrashDamage/LastDamageDealt attribution, Burn), F6-04 (stat stages in Swords Dance/compiled moves), F6-05 (crit RNG draw in FormulaDamage/Cascade) | Recompute brine/venoshock/Triple Kick seeded expectations after RNG lock; keep `parseHitDamages` invariants and Counter contest semantics; update any Swords Dance `+20` expectations if present in this file/related suites. |
| `src/test/java/com/pokemon/battle/ResidualDamageTest.java` | `burnedBattlerAt160MaxHpLoses10HpPerRoundAndFaintsOn16thTick` L75–90; `poisonedBattlerAt160MaxHpLoses10HpPerRoundAndFaintsOn16thTick` L93–108; `badlyPoisonedBattlerAt160MaxHpRamps10Then20Then30AcrossConsecutiveRounds` L111–136; `fullyParalyzedBattlerSkippedHalfTurnDoesNotSuppressOpponentBurnTick` L139–160 | L79–81 applies `Burn` directly to **Fire-type Charmeleon** and asserts `isBurned()`; L145–146 applies `Paralysis` directly to **Electric-type Pikachu** and asserts `isParalyzed()` at L149; L152 asserts effective speed `60` (`120 / 2`); residual strings `-10 HP`, `-20 HP`, `-30 HP`; seed `1L` full-paralysis roll assumption L141–143. | F6-03 (canonical status type immunities), F6-04 (Speed stages effective speed), F6-05 (RNG draw order), F6-06 (weather residual if added) | If type immunity is enforced in status effect/battler path, switch fixtures to non-immune types (or use a test seam/direct status API); keep 1/16 ticks and toxic ramp; verify speed halving at 0 stages and re-seed paralysis fixture if RNG order changes. |
| `src/test/java/com/pokemon/battle/TurnOrderTest.java` | `slowerBattlerWithQuickAttackActsBeforeFasterBattlerWithZeroPriorityMove` L32–53; `paralysisHalvesEffectiveSpeedAndReversesSubsequentRoundOrderAndDecoratorsDelegatePriority` L55–98; `battleFlipTurnSwapsAttackerAndDefenderAndSecondCallRestoresThem` L99–116; `exactSpeedTiesBreakDeterministicallyWithSharedSeededRandom` L118–132; `faintingOnFirstHalfTurnEndsRoundImmediatelyWithoutSecondMoverActing` L134–160 | Effective speed exact values 110/55/80 at L82–88; seeded tie seeds `1L`/`8096L` at L124–131; priority delegated through decorators L71–72; Quick Attack KO seed L42L at L152–159. Stage multipliers (`-6..+6` Speed) and priority ability hooks can alter order; crit/flinch RNG draws can shift battle engine seeded output. | F6-04 (Speed stage multipliers, stat-stage reset), F6-05 (RNG order), F6-08 (priority ability hooks) | Verify 0-stage effective speed unchanged; add/align stage-speed coverage; re-verify seeded tie and Quick Attack fixtures under locked RNG order; decorators must keep delegating priority. |
| `src/test/java/com/pokemon/battle/PartySwitchTest.java` | `voluntarySwitchSwapsActiveBattlerAndClearsVolatileRoundState` L106–134; `voluntarySwitchResolvesBeforeTheOpponentsMoveAndBattleContinuesToAWinner` L163–185; `forcedFaintReplacementKeepsTheBattleGoingUntilTheWholeSideFaints` L186–208; `forceSwitchDragsOutBenchTeammateDeterministicallyAndClearsVolatileState` L262–303; `fasterRoarCancelsDraggedOutDefendersQueuedActionForThatRound` L353–376 | L125–127 asserts switch clears `lastAttemptHit`, `lastDamageDealt`, `currentMoveElement`; L279–280 same for ForceSwitch. F6 adds stat-stage reset on switch (and switch-out/entry abilities); seeded multi-round outputs rely on current switch/entry behavior; `roar` priority `-6` L309 preserved. | F6-04 (stat-stage reset on switch), F6-08 (switch-in/out ability hooks), F6-07 (volatile/pending state clearing on switch) | Extend switch/ForceSwitch assertions to assert all stat stages reset to 0; verify any new switch-out/in ability hooks remain deterministic and do not change existing 2v2 turn outputs unless fixtures updated. |
| `src/test/java/com/pokemon/battle/WeatherTest.java` | `setWeatherStoresActiveWeatherAndPrintsExactAnnouncement` L48–67; `hasWeatherMatchesOnlyTheActiveWeather` L69–89; `sunnyDayRegisteredMoveSetsSunWeather` L90–107; `solarBeamUsesDoubledBasePowerInSunUnderFixedSeed` L109–131; `battleEngineCarriesWeatherAcrossRoundsAndEmpowersSolarBeam` L133–162; `weatherMovesAreRegisteredAndAssignedToNinetales` L164–181 | Exact seeded Solar Beam damage `27` (no sun) and `52` (sun) L129–130 using seed `42L`; weather announcement literals L59–66, L102–106; `Weather: SUN` display L160; `Weather.values()` iteration L73–87 assumes current enum (HAIL vs SNOW split breaks assumptions); infinite persistence across rounds vs five-turn duration; no chip damage yet. | F6-06 (weather duration, chip, Solar Beam/Sun/Rain modifiers, HAIL vs SNOW), F6-05 (crit RNG shifts seeded 27/52) | Recompute seeded Solar Beam expectations after RNG lock and weather damage modifiers; update announcements/enum iteration for ADR-0004 HAIL/SNOW decision; add five-turn expiry/chip assertions; ensure Ninetales curated `solar-beam`/`sunny-day` assignments survive `#60`. |
| `src/test/java/com/pokemon/data/PokemonLoaderTest.java` | `pikachuHasExpectedLevel50ScaledStatsAuthenticPpAndPassiveAbility` L24–47; `neutralTackleDoesNotOneHitKoEqualLevelOpponent` L88–99; `everyFase4CuratedMoveIsReachableFromBundledCatalog` L101–118; `previouslyUnreachableVideoMovesAreAssignedToRosterSpecies` L121–138 | L43–45 asserts Pikachu ability name `Static`; L94–97 Tackle seeded `42L` non-KO; L101–118 iterates **all** `MoveRegistry.curatedKeys()` except 5 excluded slugs and requires each curated move in `pokemon.json` — any new F6-10 curated override (e.g. 2-turn/unique) not on a roster species fails L113–117. | F6-10 (curated move expansion, MoveCompiler coverage), F6-09 (Ability metadata/active static) | Update curated-override reachability exclusions/assignments for new F6-10 curated moves; keep Static metadata assertions aligned if active status changes; recheck Tackle fixture after crit RNG implementation. |
| `src/test/java/com/pokemon/data/MoveCompilerTest.java` | `curatedMovesTakePrecedenceAndPreserveAuthenticPp` L64–116; `compilesSingleHitDamageAndNullAccuracyMoves` L118–152; `compilesMultiHitDamageMoves` L154–189; `compilesRecoilAndDrainMoves` L191–229; `compilesAilmentMovesWithInferredTypeImmunitiesOutsidePrecondition` L231–290; `compilesHealDamageAilmentOhkoForceSwitchAndAttackStatMoves` L293–382; `unsupportedExoticMovesCompileToInertDslMove` L385–441; `loadCatalogCompilesMixedJsonSnapshot` L443–536 | L95–113 expects `snowscape` → `Weather.HAIL`; L101? curated loop; L199–210 Double-Edge synthetic category `damage`; L216–227 Giga Drain synthetic `damage+heal`; L307–310 Roost 50% heal → 140 HP; L317–324 Nuzzle synthetic `damage+ailment`; L334–341 Horn Drill OHKO; L360–381 Howl/Power-Up Punch assert Attack `110` and `120` from flat `+10`; L386–441 asserts `bite` flinch, `slash` crit, `harden` defense `UNSUPPORTED`; L532–535 snapshot test expects CURATED/COMPILED/UNSUPPORTED mix with plus labels. | F6-04 (stat stages; replace `+10` Attack-absolute checks), F6-05 (crit/flinch compilation), F6-06 (snowscape/HAIL/SNOW), F6-10 (hyphen/plus normalization, expanded MAJOR/ailment and new curated moves) | Replace Attack `110`/`120` assertions with stage assertions (or expected stat after +1 stage); move `bite`/`slash`/`harden` out of UNSUPPORTED fixture list (now compilable under F6-04/05/10) and keep truly F7 cases; update `snowscape` weather expectation per ADR-0004; keep synthetic plus-label fixtures working after normalization or normalize fixtures to hyphenated catalog form. |
| `src/test/java/com/pokemon/data/MoveRegistryTest.java` | `knownKebabCaseKeyResolvesToRegisteredMoveAndCompiledMetadata` L28–43; `allRegisteredAndCuratedKeysAreCanonicalKebabCaseSlugs` L45–62; `pokemonLoaderLoadsBattlersWithCompiledAndUnsupportedCatalogMoves` L64–164 | L56 asserts `assertEquals(42, MoveRegistry.curatedKeys().size())`; L92–155 fixture expects `transform` UNSUPPORTED + `giga-drain` catalog load; curated set expands in `#60`. | F6-10 (curated override count/growth, MoveCompiler coverage) | Update curated count to final F6-10 number (42 + new curated); keep fixture statuses aligned if `giga-drain` normalization changes (it already compiles only with label fix, though this test only checks load size/PP, not status). |

**Unaffected test classes (6):** `HealingEdgeCaseTest` (Drain/RestoreHP invariants unaffected by F6-03..10), `PowerPointsTest` (PP/Struggle only; Pressure hook not asserted), `PokeApiClientTest` (HTTP/cache only), `PokeApiSyncTest` (synthetic sync fixtures; Option B keeps `schemaVersion: 1`), `RosterSelectorTest` (selection/seed robustness only; paired-output equality survives), `StatusConditionsTest` (NORMAL-type direct `applyMajorStatus` fixtures; no type immunity or RNG collision).

---

## 5. Handoff Decisions for `#52` (`ADR-0004` & `ADR-0005`)

### 5.1 Inputs to lock in `ADR-0004` (Combat Pipeline, RNG Order, Weather Model)

1. **Recommended deterministic pipeline order (single `Battle.Random`):**
   1. Turn order resolution (`TurnOrder.resolve`, seeded `nextBoolean()` only on exact effective-speed ties; Speed stage multipliers `-6..+6`, paralysis halving, weather abilities).
   2. Move gates in order: PP availability / Pressure surcharge; status gates in fixed order (sleep countdown/wake, freeze thaw, paralysis full-paralysis check) — preserve existing draw order for unchanged paths where tests depend on it.
   3. Accuracy check (`nextDouble()` once), with stage-modified accuracy/evasion, weather accuracy overrides, `no-guard`/`compound-eyes` modifiers; miss/crash branch (`CrashDamage`) then stops damage path.
   4. Multi-hit count roll (`Weighted` / `Between`) only for multi-hit moves.
   5. Per hit: **critical-hit roll** (`nextDouble()`; skipped when crit-immune or guaranteed), then **damage roll** (`nextDouble()`), then apply stage ratio, crit multiplier, STAB/type, Burn physical halving, weather multipliers, ability damage modifiers, Sturdy/lethal clamp; write clean `lastDamageDealt` to the actual damage event (fix `CrashDamage` attribution collision as part of `#53`).
   6. Secondary effects in deterministic order: status chance roll, stat-change chance roll, flinch roll; then contact-reaction abilities (Static/Flame Body/etc.) with their own rolls; record whether the move made contact from `MoveFlags`.
   7. Faint checks, forced switches/replacements, entry triggers (`onEntry` faster-first with seeded tie-break), and `PendingAction` queue updates (charge/recharge/semi-invulnerable).
   8. End-of-turn in fixed order: weather chip, status residual (Burn/Poison/Toxic), weather-dependent heal/ability hooks (Rain Dish/Ice Body/Dry Skin/Solar Power/Leaf Guard/Hydration/Shed Skin/Moody/etc.), weather duration decrement.
   - Document every `nextDouble`/`nextBoolean`/`nextInt` site in the ADR so `BattleRandomDeterminismTest` and seeded fixtures have one canonical order.
2. **Weather model recommendation:** split `Weather.HAIL` (classic hail: 1/16 chip for non-Ice, Ice Body/Snow Cloak/Slush Rush compatible) and `Weather.SNOW` (modern snow: no chip, Ice-type Defense ×1.5, Snowscape sets SNOW, Hail sets HAIL) **or** explicitly collapse both to one `SNOW` state if scope must stay minimal; in either case lock the enum in `ADR-0004` because `WeatherTest` iterates `Weather.values()` and `MoveCompilerTest` currently expects `snowscape → Weather.HAIL`. Also lock five-turn duration, weather chip, `Weather Ball` type/power, `Solar Beam/Solar Blade` charge/sun-skip, `Thunder/Hurricane/Blizzard` accuracy, `Synthesis/Moonlight/Morning Sun` heal fractions, and `Growth` sun stages.
3. **Critical-hit formula:** catalog `sniper` shortEffect names `3×` versus default `2×`; recommended baseline 2× crit (matching catalog text) with Sniper 3×, plus Battle Armor/Shell Armor immunity and Merciless guaranteed crit vs poisoned. Lock stage `critRate` mapping (`0` base, `+1` etc.) here.

### 5.2 Inputs to lock in `ADR-0005` (Holder-Aware Ability Hooks, `MoveFlags`, Activation Target)

1. **Holder-aware `Ability` hook list:** entry (`onEntry`), switch-out/end-of-turn, damage taken/dealt modifiers, type immunity/absorption, status immunity/cure, stat-stage guard/reaction, contact reaction, priority/action gate, survival/OHKO/crit hooks, weather/Terrain-agnostic hooks, plus display metadata. Preserve `Ability.NONE`, `Ability.NEVER`, `Ability.active(...)` / `Ability.passive(...)` semantics and zero name/`instanceof` dispatch in combat code.
2. **`MoveFlags`:** adopt **Option B** (static immutable Java registry keyed by slug, `schemaVersion: 1` unchanged) covering at minimum `CONTACT`, `PUNCH`, `BITE`, `SLICING`, `AURA_PULSE`, `SOUND`, `WIND`, `BULLET_BALL_BOMB`, `RECOIL`, `EXPLOSION`; verify exact 920-slug coverage with a test.
3. **Exact Fase 6 Active target:** **212 Active / 103 Passive** across the 315 catalog abilities (3 already active: `sturdy`, `intimidate`, `drizzle`). `#59` should wire the 212 F6 Active set without activating F7 slugs (`cursed-body`, held-item/terrain/volatile/form/ally/hazard/primal/catalog-data families).
4. **Compiler prerequisite:** lock category normalization (`damage-ailment`/`damage-lower`/`damage-raise`/`damage-heal` vs plus labels) in `#60` (or pull into `#53`); otherwise 175 catalog rows and 4 compiler handlers stay unreachable.

### 5.3 Exact Test-Fixture Alignment Schedule

| Ticket | Test alignment responsibility |
|---|---|
| **F6-03 / `#53`** | Fix engine collisions (clean `LastDamageDealt`/`CrashDamage` attribution), canonical status type immunities and fixture types (`ResidualDamageTest` Fire Charmeleon / Electric Pikachu, `Fase1EdgeCaseTest` Fire Charizard), update `MajorStatusTest`/`Fase2SimulationTest` status gates; keep `StatusConditionsTest` untouched. |
| **F6-04 / `#54`** | Add 7-stat stages + `StatStageChange`; migrate `AbilityTest`/`AbilityRegistryTest` Intimidate `-15` → `-1` stage; migrate `MoveCompilerTest` Howl/Power-Up Punch `110`/`120` absolute Attack to stage outcomes and curated `swords-dance` `+20` → `+2`; extend `PartySwitchTest` stat-stage reset on switch; align `TurnOrderTest` Speed stage coverage (0-stage values unchanged). |
| **F6-05 / `#55`** | Implement crit/flinch; lock RNG draw order in ADR-0004; regenerate seeded expectations in `FormulaDamageCategoryTest` (6/272, 514L), `WeatherTest` (27/52), `VideoDslMovesTest` (brine/venoshock 29/56, Triple Kick/Cascade seeds), `Fase1EdgeCaseTest` (Body Slam seed 1L, Fury Attack 42L, Jump Kick finder), `Fase2SimulationTest` sleep seed, `BattleRandomDeterminismTest` contract, `MajorStatusTest` sleep/freeze seeds; update `MoveCompilerTest` unsupported crit/flinch cases. |
| **F6-06 / `#56`** | Complete weather duration/chip/modifiers; align `WeatherTest` (announcements, `Weather.values()` HAIL/SNOW split, Solar Beam 27/52, 5-turn expiry), `MoveCompilerTest` snowscape expected weather, `WeatherTest` Ninetales assignments, and label `HAIL` vs `SNOW` in ADR-0004. |
| **F6-07 / `#57`** | Add `PendingAction` queue; no existing test asserts two-turn behavior directly, but verify compiled charge/recharge/semi-invulnerable moves in `MoveCompilerTest`/`FullCatalogIntegrityTest` smoke execution and ensure switch clearing includes pending state (`PartySwitchTest`). |
| **F6-08 & F6-09 / `#58`, `#59`** | Holder-aware `Ability` refactor and 212-active wiring; update `AbilityTest` constructors, `AbilityRegistryTest` `activeKeys()` (3 → 212), passive parameterized list, passive `static`/`wonder-guard` fixtures, `CatalogTest` legacy Ability constructor, `FullCatalogIntegrityTest` hook accessors, `PokemonLoaderTest` ability metadata. |
| **F6-10 / `#60`** | `MoveCompiler` expansion (7-stat, crits, flinch, 2-turn moves, label normalization) + curated `unique`/2-turn list; update `MoveCompilerTest` Attack-stat assertions and unsupported cases, `MoveRegistryTest` curated count `42`, `PokemonLoaderTest` curated reachability exclusions/assignments, and snake-case/plus-label snapshot fixture compatibility. |
| **F6-11 / `#61`** | Cross-feature integration + final doc/map closure; add end-to-end coverage for 5-turn weather, crit/flinch/Burn/status immunity, 7-stat stages, 2-turn queue, active catalog abilities, and full battle-to-faint CLI verification. |
