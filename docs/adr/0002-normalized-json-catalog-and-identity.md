# ADR-0002: Normalized JSON Catalog Schemas, Species-vs-Form Identity, and Offline Snapshot Contract

- **Status:** Accepted
- **Date:** 2026-12-07
- **Issue:** #42 (Parent: #39 — Fase 5: JSON Catalog & PokéAPI Integration)

## Context

In Fases 1–4, the battle roster lived in a flat 15-column `src/main/resources/pokemon.csv` (16 species), while moves and abilities lived exclusively in `MoveRegistry` and `AbilityRegistry` keyed by PascalCase names (`"ThunderWave"`, `"Sturdy"`). Scaling to the full PokéAPI v2 catalog (1,025 species, 937+ moves, 307+ main-series abilities) exposed three structural mismatches audited in `#40` (`docs/research/pokeapi-v2-payload-audit.md`):

1. **Species vs. Form identity:** PokéAPI splits `pokemon-species` (`1..1025`) from mechanical `pokemon` varieties (`1..1025` defaults plus `10001+` alternate forms) and visual-only `pokemon-form` entries. Over 35 species have default `pokemon` slugs that differ from their `species` slug (e.g., `deoxys` -> `deoxys-normal`, `giratina` -> `giratina-altered`), and PokéAPI rejects punctuation in display names with HTTP 403.
2. **Flat CSV limits:** `pokemon.csv` cannot cleanly express nullable move metadata (`power`, `accuracy`, `meta`, `statChanges`), ability descriptions, or catalog versioning without brittle custom escaping.
3. **Offline playability vs. PokéAPI freshness:** Normal gameplay and `mvn test` must remain 100% offline, deterministic, and fast, while PokéAPI v2 requires local caching under its Fair Use Policy.

## Decision

### 1. Single Runtime Catalog (`pokemon.csv` Retired)
- Bundled normalized JSON files under `src/main/resources/data/` (`pokemon.json`, `moves.json`, `abilities.json`) become the **sole** runtime catalog.
- `src/main/resources/pokemon.csv` will be **retired and deleted in `#44`** (explicitly superseding the earlier `#40` note about keeping `pokemon.csv` as an offline fallback).

### 2. Species-vs-Form Identity & Lookups
- The baseline `pokemon.json` catalog contains **one default mechanical Form per Species** (`1..1025`, `isDefaultForm: true`), uniquely keyed by PokéAPI's `formSlug` (e.g., `"deoxys-normal"`, `"pikachu"`), while also storing `speciesId`, `speciesSlug`, and English `displayName` (`"Deoxys"`, `"Mr. Mime"`, `"Nidoran♀"`).
- Alternate mechanical forms (`id >= 10001`) are out of baseline scope, though keying by `formSlug` makes adding them later non-breaking.
- **Cosmetic Forms** (visual-only `pokemon-form` variants with identical battle mechanics) are permanently ignored.
- Runtime lookups resolve by `formSlug`, `speciesSlug`, `speciesId`, or case-insensitive `displayName`.

### 3. Naming & Serialization Conventions
- **JSON runtime dependency:** `com.google.code.gson:gson` (added as the sole runtime dependency with `maven-shade-plugin` uber-JAR packaging in `#41`) is accepted as the single narrow exception to the zero-runtime-dependency rule.
- **Entity IDs & registry keys:** Lowercase ASCII kebab-case PokéAPI slugs (`"thunder-wave"`, `"sturdy"`, `"deoxys-normal"`) across all three JSON files and registries (`MoveRegistry` and `AbilityRegistry` migrate to canonical slugs in `#43`/`#44`).
- **JSON property names:** `camelCase` (`schemaVersion`, `syncedAt`, `speciesId`, `formSlug`, `baseStats`, `damageClass`, `ailmentChance`, `shortEffect`, `statChanges`).
- **Closed Java domain enums:** `UPPER_SNAKE_CASE` (`element`: `"ELECTRIC"`, `damageClass`: `"PHYSICAL" | "SPECIAL" | "STATUS"`) so Gson deserializes directly into `Element` and `MoveCategory`.
- **PokéAPI taxonomy fields:** Exact PokéAPI lowercase strings (`target`: `"selected-pokemon"`, `meta.category`: `"damage+ailment"`, `meta.ailment`: `"paralysis"`, `statChanges[].stat`: `"attack"`).

### 4. Normalized JSON Envelope & Schemas

Every catalog file wraps its collection in a top-level metadata envelope (`schemaVersion`, `source`, `syncedAt`) so loaders can validate compatibility and track snapshot age.

#### `src/main/resources/data/pokemon.json`
```json
{
  "schemaVersion": 1,
  "source": "pokeapi-v2",
  "syncedAt": "2026-12-07T00:00:00Z",
  "pokemon": [
    {
      "speciesId": 25,
      "speciesSlug": "pikachu",
      "formSlug": "pikachu",
      "isDefaultForm": true,
      "displayName": "Pikachu",
      "types": ["ELECTRIC"],
      "baseStats": {
        "hp": 35,
        "attack": 55,
        "defense": 40,
        "spAttack": 50,
        "spDefense": 50,
        "speed": 90
      },
      "abilitySlug": "static",
      "moves": ["quick-attack", "thunder-wave", "thunderbolt", "agility"]
    }
  ]
}
```
- Stores raw PokéAPI `baseStats`; Level-50 battle stats remain computed at load time using the existing Fase 2 formulas (`(2 * base * level) / 100 + level + 10` for HP; `(2 * base * level) / 100 + 5` for all other stats).
- Stores an explicit `moves` array of **1..4 canonical move slugs** per entry; no full learnset is shipped in `pokemon.json`.

#### `src/main/resources/data/moves.json`
```json
{
  "schemaVersion": 1,
  "source": "pokeapi-v2",
  "syncedAt": "2026-12-07T00:00:00Z",
  "moves": [
    {
      "id": 85,
      "slug": "thunderbolt",
      "displayName": "Thunderbolt",
      "element": "ELECTRIC",
      "damageClass": "SPECIAL",
      "power": 90,
      "accuracy": 100,
      "pp": 15,
      "priority": 0,
      "target": "selected-pokemon",
      "meta": {
        "category": "damage+ailment",
        "ailment": "paralysis",
        "ailmentChance": 10,
        "minHits": null,
        "maxHits": null,
        "drain": 0,
        "healing": 0,
        "critRate": 0,
        "flinchChance": 0,
        "statChance": 0
      },
      "statChanges": []
    }
  ]
}
```
- `power`, `accuracy`, and `meta` are nullable to reflect real PokéAPI payloads (e.g., status moves, always-hit moves, and newer-generation entries with missing `meta`).
- `statChanges` is an array of `{ "stat": "<pokeapi-stat-slug>", "change": <int> }`.

#### `src/main/resources/data/abilities.json`
```json
{
  "schemaVersion": 1,
  "source": "pokeapi-v2",
  "syncedAt": "2026-12-07T00:00:00Z",
  "abilities": [
    {
      "id": 5,
      "slug": "sturdy",
      "displayName": "Sturdy",
      "shortEffect": "Prevents being KOed from full HP, leaving 1 HP instead."
    }
  ]
}
```
- Active battle hooks remain owned exclusively by `AbilityRegistry` in Java (no duplicated `implemented` boolean in JSON).

### 5. Runtime PP & Passive Ability Semantics
- **Authentic PP:** Catalog-loaded `Battler`s receive authentic `pp` values from `moves.json`. Legacy `Battler` constructors retain `Battler.DEFAULT_MAX_PP = 2` so existing unit tests stay green without rewrites.
- **Passive Ability fallback:** Any cataloged ability not wired with mechanical hooks in `AbilityRegistry` resolves to a named **Passive Ability** (`new Ability(displayName, new NoEffect())`), preserving Pokédex fidelity under ADR-0001 with zero `null`s or branching.

### 6. Offline Snapshot vs. `--sync-pokeapi` Local Disk Cache
- Normal execution (`java -jar ...` and `mvn test`) is **100% offline** with zero HTTP calls, reading exclusively from the bundled Snapshot under `src/main/resources/data/`.
- Refreshing the Snapshot happens strictly via an explicit `--sync-pokeapi` CLI mode (`#47`) using `java.net.http.HttpClient`, storing raw PokéAPI responses in a gitignored local disk Cache (`.cache/pokeapi/`) to honor PokéAPI's Fair Use Policy before emitting normalized JSON files.

### 7. Deterministic Sync Selection & Curated Starter Preservation
- When `--sync-pokeapi` generates `pokemon.json`:
  - **Ability selection:** Pick the first non-hidden ability (by PokéAPI `slot`) that is an Active Ability in `AbilityRegistry`; if none are implemented yet, fall back to `slot == 1` (resolved as a Passive Ability).
  - **4-move selection:** Prefer playable moves (Curated Moves or `#43`-compilable moves) from level-up moves learned at Level <= 50, ranked deterministically for STAB, coverage, and optional status utility, with fallback to any learnable move for species with fewer than 4 moves (e.g., Ditto, Unown, Magikarp).
- **Initial phase (Option A — active now):** A sync-time-only `src/main/resources/data/curated-overrides.json` is applied by `--sync-pokeapi` (never read at runtime) so re-syncing refreshes PokéAPI stats/names while preserving the 16 Fase 4 starter showcase kits inside `pokemon.json`.
- **Planned future evolution (Option B — deferred):** Once Hybrid Move Compiler (`#43`/`#46`) and Active Ability coverage mature enough that generic algorithmic selection produces rich, faithful kits across all species, `curated-overrides.json` may be retired in favor of purely algorithmic PokéAPI-driven generation.

## Considered Options

- **Retain `pokemon.csv` as an offline fallback:** Rejected because maintaining two parallel rosters creates drift; the bundled JSON Snapshot already guarantees 100% offline execution.
- **Periodic startup HTTP freshness probe against PokéAPI:** Rejected for now to keep normal CLI startup zero-network, instant, and completely decoupled from external availability; `--sync-pokeapi` remains the explicit refresh path.
- **Zero-dependency hand-rolled JSON parser:** Rejected in favor of Gson (`#41`) to avoid maintaining fragile custom parsing for nested PokéAPI payloads and Unicode escapes (`Nidoran♀`, `Flabébé`).
- **Purely algorithmic sync without `curated-overrides.json` (Option B):** Deferred to a future iteration so Fase 4's curated showcase kits (e.g., `Drizzle` Lapras, `TripleKick` Machop) remain intact while compiler and ability coverage expand.

## Consequences

- `com.pokemon.api`'s six core DSL interfaces remain untouched.
- `#43` can design the Hybrid DSL Move Compiler directly against `moves.json`'s exact `camelCase` schema and PokéAPI taxonomy strings.
- `#44` implements the JSON catalog loader, migrates the 16 Fase 4 starters into `src/main/resources/data/*.json`, migrates registry keys to lowercase kebab-case slugs, and deletes `src/main/resources/pokemon.csv`.
- Root `GLOSSARY.md` locks the canonical domain terminology (`Species`, `Form`, `Cosmetic Form`, `Catalog`, `Snapshot`, `Cache`, `Active Ability`, `Passive Ability`, `Curated Move`).
