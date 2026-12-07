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
