# PokemonOOP Domain Glossary

Canonical domain vocabulary for the PokemonOOP battle engine and catalog. This is a living glossary and will be expanded and refined as new domain concepts crystallize.

## Language

### Identity & Roster

**Species**:
A distinct National Pokédex entry identifying a kind of Pokémon (such as Pikachu or Deoxys).
_Avoid_: Monster, Breed

**Form**:
A distinct mechanical battle configuration of a Species with its own typing, base stats, abilities, or learnable moves.
_Avoid_: Variety, Variant, Subspecies

**Cosmetic Form**:
A visual-only appearance of a Form that has identical battle mechanics and is excluded from the Catalog.
_Avoid_: Skin, Visual Variety

### Catalog Lifecycle

**Catalog**:
The complete collection of playable Pokémon Forms, moves, and abilities available to the battle engine.
_Avoid_: Database, Pokedex, Roster File

**Snapshot**:
A static, normalized, versioned capture of the Catalog bundled for offline play.
_Avoid_: Dump, Seed, Backup

**Cache**:
Temporary raw responses retrieved from an external data source and kept locally to avoid redundant network requests.
_Avoid_: Snapshot, Mirror

### Abilities & Moves

**Active Ability**:
A cataloged ability whose battle rules actively alter battle behavior through declarative hooks.
_Avoid_: Implemented Ability, Real Ability

**Passive Ability**:
A cataloged ability that carries its authentic name and description while applying no active battle hooks.
_Avoid_: Stub Ability, Unimplemented Ability, Null Ability

**Curated Move**:
A move whose bespoke battle mechanics are hand-authored directly in the domain model rather than derived from generic Catalog attributes.
_Avoid_: Hardcoded Move, Special Case

**Compiled Move**:
A cataloged move whose battle behavior is generated strictly from its Catalog attributes without losing any of its effects.
_Avoid_: Generated Move, Auto Move, Parsed Move

**Unsupported Move**:
A cataloged move whose mechanics rely on battle rules not yet modeled by the engine, preserved by name as an inert move rather than partially approximated.
_Avoid_: Stub Move, Broken Move, Null Move, Degraded Move

**Ability Hook**:
A declarative battle trigger owned by an Active Ability that evaluates against its holder, the opponent, and the current battle context.
_Avoid_: Ability Callback, Event Listener, Ability Handler

**Move Flag**:
A canonical gameplay property of a move—such as making physical contact, punching, biting, or emitting sound—consulted by abilities and semi-invulnerability rules.
_Avoid_: Move Tag, Contact Heuristic

### Combat Mechanics

**Stat Stage**:
An integer rank from `-6` to `+6` that temporarily scales one of a battler's seven battle stats until it leaves the field.
_Avoid_: Stat Boost, Buff Level, Stat Delta

**Effective Stat**:
A battler's live stat value during battle after applying its current Stat Stage, status modifiers, weather, and active abilities.
_Avoid_: Modified Stat, Battle Stat

**Critical Hit**:
A damaging strike that multiplies damage by `1.5x` (`2.25x` with Sniper) while ignoring the attacker's negative offensive stages and the defender's positive defensive stages.
_Avoid_: Crit Multiplier, Lucky Hit

**Flinch**:
A single-turn interruption that prevents a slower battler from executing its chosen action after being struck earlier in the same round.
_Avoid_: Stun, Mini-Stun

**Pending Action**:
A queued follow-up turn state—charging, recharging, or semi-invulnerable—that commits a battler automatically on the next round without consuming additional PP.
_Avoid_: Queued Move, Multi-Turn Lock, Charge State

**Weather Duration**:
The finite five-round lifespan of an active battlefield weather condition, counting down at the end of each round until the weather subsides.
_Avoid_: Weather Timer, Infinite Weather
