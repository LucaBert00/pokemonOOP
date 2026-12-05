# PokéAPI v2 Payload & Static Snapshot Audit

| Field | Value |
|---|---|
| Issue | #40 — Audit PokéAPI v2 payloads (`pokemon`, `pokemon-species`, `move`, `ability`) and static snapshot sources |
| Parent | #39 — `[Wayfinder Map] Fase 5 — JSON Catalog & PokéAPI Integration` |
| Unblocks | #42 (Normalized JSON catalog schemas & ADR-0002), #43 (Hybrid DSL Move Compiler contract) |
| Date | 2026-12-05 |
| Primary Sources | PokéAPI v2 OpenAPI 3.2 reference (`https://pokeapi.co/v2/openapi/operations/*`), PokéAPI Species/Varieties/Forms guide (`https://pokeapi.co/how-tos/pokemon`), PokéAPI v2 docs & Fair Use Policy (`https://pokeapi.co/docs/v2`, `https://pokeapi.co/v2/`), `PokeAPI/pokeapi` CSV source (`https://github.com/PokeAPI/pokeapi/tree/master/data/v2/csv`), `PokeAPI/api-data` static JSON mirror (`https://github.com/PokeAPI/api-data`) |

---

## 1. Endpoint Inventory & Resource Counts

PokéAPI v2 serves read-only JSON resources over `https://pokeapi.co/api/v2/` and mirrors them as static JSON files in `PokeAPI/api-data` under `data/api/v2/{resource}/{id}/index.json`.

| Endpoint | Approximate Count (Dec 2026) | ID Ranges & Filtering Rules | Source |
|---|---:|---|---|
| `/api/v2/pokemon-species/` | **1,025** | `1..1025` (`bulbasaur` .. `pecharunt`), 1-to-1 with National Pokédex. | `pokeapi.co/how-tos/pokemon`, `PokeAPI/pokeapi/data/v2/csv/pokemon_species.csv` |
| `/api/v2/pokemon/` | **1,351** | `1..1025` default varieties + `10001..10326+` alternate mechanical varieties (Megas, regional variants, battle forms). `pokemon.csv` has 1,352 lines including header. | `PokeAPI/pokeapi/data/v2/csv/pokemon.csv` (`e4f981e`) |
| `/api/v2/move/` | **~937** (~919 main-series) | `1..919` main-series moves (Gen I–IX DLC) + `10001..10018` Colosseum/XD Shadow moves (`type.name == "shadow"`). Exclude IDs `>= 10001`. | `pokeapi.co/v2/openapi/operations/move_retrieve` |
| `/api/v2/ability/` | **~367** (~307 main-series) | `1..307` main-series (`is_main_series: true`) + `10001..10060` Conquest abilities (`is_main_series: false`). Filter `is_main_series == true`. | `pokeapi.co/v2/openapi/operations/ability_retrieve` |
| `/api/v2/move-category/` | **14** | IDs `0..13` (`damage` through `unique`). | `pokeapi.co/v2/openapi/operations/move_category_list` |
| `/api/v2/move-ailment/` | **22** | ID `-1` (`unknown`), `0` (`none`), `1..42` (sparse IDs covering major + volatile ailments). | `pokeapi.co/v2/openapi/operations/move_ailment_list` |
| `/api/v2/move-damage-class/` | **3** | `1` (`status`), `2` (`physical`), `3` (`special`). | `pokeapi.co/v2/openapi/operations/move_damage_class_list` |
| `/api/v2/type/` | **21** | 18 standard battle types + `stellar` (empty `damage_relations`), `unknown`, `shadow`. Restrict to the 18 values in `com.pokemon.battle.Element`. | `pokeapi.co/v2/` |

> **Snapshot-time check:** When running the snapshot normalizer in #42, log exact live/mirror counts from `pokemon-species/index.json`, `pokemon/index.json`, `move/index.json`, and `ability/index.json` because PokéAPI merges Gen IX / Legends Z-A updates continuously into `PokeAPI/pokeapi` and `PokeAPI/api-data`.

---

## 2. Exact Schema Samples & Field Audits

Schemas below reflect PokéAPI's OpenAPI 3.2 specification (`pokeapi.co/v2/openapi/operations/*`) with only battle-relevant fields highlighted and large repetitive arrays (`sprites`, `game_indices`, `flavor_text_entries`) elided for clarity.

### 2.1 `GET /api/v2/pokemon/{id}`

**Source:** `https://pokeapi.co/v2/openapi/operations/pokemon_retrieve`

```json
{
  "id": 25,
  "name": "pikachu",
  "base_experience": 112,
  "height": 4,
  "weight": 60,
  "is_default": true,
  "order": 35,
  "species": {
    "name": "pikachu",
    "url": "https://pokeapi.co/api/v2/pokemon-species/25/"
  },
  "types": [
    {
      "slot": 1,
      "type": { "name": "electric", "url": "https://pokeapi.co/api/v2/type/13/" }
    }
  ],
  "stats": [
    { "base_stat": 35, "effort": 0, "stat": { "name": "hp", "url": ".../stat/1/" } },
    { "base_stat": 55, "effort": 0, "stat": { "name": "attack", "url": ".../stat/2/" } },
    { "base_stat": 40, "effort": 0, "stat": { "name": "defense", "url": ".../stat/3/" } },
    { "base_stat": 50, "effort": 0, "stat": { "name": "special-attack", "url": ".../stat/4/" } },
    { "base_stat": 50, "effort": 0, "stat": { "name": "special-defense", "url": ".../stat/5/" } },
    { "base_stat": 90, "effort": 2, "stat": { "name": "speed", "url": ".../stat/6/" } }
  ],
  "abilities": [
    { "is_hidden": false, "slot": 1, "ability": { "name": "static", "url": ".../ability/9/" } },
    { "is_hidden": true,  "slot": 3, "ability": { "name": "lightning-rod", "url": ".../ability/31/" } }
  ],
  "moves": [
    {
      "move": { "name": "thunderbolt", "url": "https://pokeapi.co/api/v2/move/85/" },
      "version_group_details": [
        {
          "level_learned_at": 36,
          "move_learn_method": { "name": "level-up", "url": ".../move-learn-method/1/" },
          "version_group": { "name": "scarlet-violet", "url": ".../version-group/25/" }
        }
      ]
    }
  ],
  "forms": [
    { "name": "pikachu", "url": "https://pokeapi.co/api/v2/pokemon-form/25/" }
  ],
  "past_types": [],
  "past_abilities": [],
  "past_stats": [],
  "held_items": [],
  "game_indices": [],
  "location_area_encounters": "/api/v2/pokemon/25/encounters",
  "sprites": { "...": "..." },
  "cries": { "latest": "...", "legacy": "..." }
}
```

**Audit notes for `/pokemon/{id}`:**
- Raw payloads are large (**~150–370 KB** for older multi-gen Pokémon like Charizard/Pikachu), almost entirely because `moves[].version_group_details[]` repeats every move across ~25 version groups and `sprites` nests per-generation image URLs.
- `stats[]` always contains 6 entries keyed by `stat.name`: `hp`, `attack`, `defense`, `special-attack`, `special-defense`, `speed`. Match by `stat.name` rather than array position.
- `abilities[]` uses slots `1`, `2` (standard) and `3` (`is_hidden: true`). `past_abilities[].abilities[].ability` can be `null` (representing an empty slot in an earlier generation).
- `is_default` is `true` for exactly one `pokemon` entry per `pokemon-species`.

---

### 2.2 `GET /api/v2/pokemon-species/{id}`

**Source:** `https://pokeapi.co/v2/openapi/operations/pokemon_species_retrieve/`

```json
{
  "id": 386,
  "name": "deoxys",
  "order": 416,
  "gender_rate": -1,
  "capture_rate": 3,
  "base_happiness": 0,
  "is_baby": false,
  "is_legendary": false,
  "is_mythical": true,
  "hatch_counter": 120,
  "has_gender_differences": false,
  "forms_switchable": true,
  "generation": { "name": "generation-iii", "url": ".../generation/3/" },
  "evolution_chain": { "url": ".../evolution-chain/202/" },
  "names": [
    { "name": "Deoxys", "language": { "name": "en", "url": ".../language/9/" } }
  ],
  "varieties": [
    { "is_default": true,  "pokemon": { "name": "deoxys-normal",  "url": ".../pokemon/386/" } },
    { "is_default": false, "pokemon": { "name": "deoxys-attack",  "url": ".../pokemon/10001/" } },
    { "is_default": false, "pokemon": { "name": "deoxys-defense", "url": ".../pokemon/10002/" } },
    { "is_default": false, "pokemon": { "name": "deoxys-speed",   "url": ".../pokemon/10003/" } }
  ],
  "pokedex_numbers": [],
  "egg_groups": [],
  "flavor_text_entries": [],
  "genera": []
}
```

**Audit notes for `/pokemon-species/{id}`:**
- `names[]` (filtered by `language.name == "en"`) provides the canonical UI display name (`"Mr. Mime"`, `"Nidoran♀"`, `"Farfetch'd"`, `"Ho-Oh"`, `"Flabébé"`), avoiding fragile title-casing of hyphenated slugs.
- `varieties[]` is the sole authoritative bridge from species identity to battle-ready `/pokemon/{id}` resources.
- `flavor_text_entries[].flavor_text` contains raw game control characters (`\n`, `\f`); strip/normalize whitespace if ever stored.

---

### 2.3 `GET /api/v2/move/{id}`

**Source:** `https://pokeapi.co/v2/openapi/operations/move_retrieve`

```json
{
  "id": 34,
  "name": "body-slam",
  "accuracy": 100,
  "effect_chance": 30,
  "pp": 15,
  "priority": 0,
  "power": 85,
  "damage_class": { "name": "physical", "url": ".../move-damage-class/2/" },
  "type":         { "name": "normal",   "url": ".../type/1/" },
  "target":       { "name": "selected-pokemon", "url": ".../move-target/10/" },
  "generation":   { "name": "generation-i", "url": ".../generation/1/" },
  "names": [
    { "name": "Body Slam", "language": { "name": "en", "url": ".../language/9/" } }
  ],
  "stat_changes": [],
  "meta": {
    "ailment":        { "name": "paralysis",      "url": ".../move-ailment/1/" },
    "category":       { "name": "damage+ailment", "url": ".../move-category/4/" },
    "min_hits":       null,
    "max_hits":       null,
    "min_turns":      null,
    "max_turns":      null,
    "drain":          0,
    "healing":        0,
    "crit_rate":      0,
    "ailment_chance": 30,
    "flinch_chance":  0,
    "stat_chance":    0
  },
  "effect_entries": [
    {
      "effect": "Inflicts regular damage. Has a $effect_chance% chance to paralyze the target.",
      "short_effect": "Has a $effect_chance% chance to paralyze the target.",
      "language": { "name": "en", "url": ".../language/9/" }
    }
  ],
  "effect_changes": [],
  "past_values": []
}
```

**Critical nullability & semantic gotchas on `/move/{id}`:**
1. **`accuracy: null`** means the move **bypasses accuracy checks** (always hits / self-targets, e.g., `Swift`, `Recover`, `Swords Dance`, `Sunny Day`), NOT `0%`. Map `null` -> `new Probability<>(1.0)` (or default-accuracy `Attempt` overload).
2. **`power: null`** occurs on status moves AND on fixed/variable-damage attacks (`Psywave`, `Counter`, `Endeavor`, `Guillotine`, `Low Kick`, `Seismic Toss`). Never treat `power == null` as `0`-power `FormulaDamage`.
3. **`meta: null`** occurs on a subset of newer Gen VIII/IX moves whose `move_meta` rows are absent in upstream PokéAPI CSVs. Both the snapshot normalizer (#42) and the move compiler (#43) **must** handle `meta == null` without throwing.
4. **`drain` is signed:** positive (`> 0`) = attacker heals `%` of damage dealt (`mega-drain`: `+50`, `giga-drain`: `+50`); negative (`< 0`) = recoil damage equal to `|drain|%` of damage dealt (`double-edge`: `-33`, `take-down`: `-25`, `flare-blitz`: `-33`). Note that `Struggle` recoil is `1/4` of *max HP*, not damage dealt, so `Struggle` stays a curated override.
5. **`healing` is `%` of max HP** (`recover`: `50`, `roost`: `50`, `synthesis`: `50`; negative values do not occur in practice, though schema allows signed int).
6. **`ailment_chance == 0` on `category == "ailment"`** means **100% on hit** (status-only moves like `thunder-wave`, `will-o-wisp`, `toxic`, `spore` encode `ailment_chance: 0` because the ailment *is* the primary effect). Only when `category == "damage+ailment"` is `ailment_chance` an explicit secondary percentage (`10`, `20`, `30`, etc.; if `0` there, also treat as guaranteed on hit, e.g., `nuzzle` has `ailment_chance: 100`).
7. **`stat_chance == 0` on `category == "net-good-stats"`** similarly means **100% on hit**, whereas on `damage+lower` / `damage+raise` it is the secondary roll probability (`10`–`100`, with `0` meaning `100%`).
8. **`stat_changes[]`** entries have `{ "change": <int -6..+6>, "stat": { "name": "attack" | "defense" | "special-attack" | "special-defense" | "speed" | "accuracy" | "evasion" } }`. Note that PokéAPI uses mainline stat *stages* (`-6..+6`), whereas our existing `AttackStatChange` applies a flat integer delta (`+20` for `SwordsDance`, `-15` for `Intimidate`). #43 must define a clean stage-to-delta conversion or keep flat scaling consistent.
9. **`min_hits` / `max_hits`:** `null` for single-hit moves; `min_hits == max_hits` for fixed multi-hit (`double-kick`: `2..2`, `triple-axel`/`triple-kick`: `3..3`); `min_hits: 2, max_hits: 5` for standard weighted multi-hit (`fury-attack`, `bullet-seed`, `icicle-spear` — mainline distribution `35% / 35% / 15% / 15%`, or Gen I–IV `37.5% / 37.5% / 12.5% / 12.5%` already modeled in `FuryAttack`).
10. **`crit_rate`:** integer stage bonus (`0` normal, `1` high-crit like `karate-chop` / `cross-chop`, `2` very high, `6` always crit). Our `FormulaDamage` currently has no critical-hit mechanic, so `crit_rate` is retained in normalized JSON as metadata for future use without breaking compilation.
11. **`effect_entries` placeholder:** `$effect_chance%` is a literal template token in PokéAPI prose that must be substituted with `effect_chance` if displayed.

---

### 2.4 `GET /api/v2/ability/{id}`

**Source:** `https://pokeapi.co/v2/openapi/operations/ability_retrieve`

```json
{
  "id": 5,
  "name": "sturdy",
  "is_main_series": true,
  "generation": { "name": "generation-iii", "url": ".../generation/3/" },
  "names": [
    { "name": "Sturdy", "language": { "name": "en", "url": ".../language/9/" } }
  ],
  "effect_entries": [
    {
      "effect": "When this Pokémon is at full HP, any hit that would knock it out will instead leave it with 1 HP. Regardless of its current HP, it is also immune to one-hit KO moves.",
      "short_effect": "Prevents being KOed from full HP, leaving 1 HP instead. Protects against the one-hit KO moves regardless of HP.",
      "language": { "name": "en", "url": ".../language/9/" }
    }
  ],
  "effect_changes": [],
  "flavor_text_entries": [
    {
      "flavor_text": "The Pokémon cannot be knocked out by a single hit as long as its HP is full. One-hit KO moves will also fail to knock it out.",
      "language": { "name": "en", "url": ".../language/9/" },
      "version_group": { "name": "scarlet-violet", "url": ".../version-group/25/" }
    }
  ],
  "pokemon": [
    { "is_hidden": false, "slot": 2, "pokemon": { "name": "onix", "url": ".../pokemon/95/" } }
  ]
}
```

**Audit notes for `/ability/{id}`:**
- **Zero structured battle rules:** PokéAPI exposes only human-readable prose (`effect_entries`, `flavor_text_entries`) and reverse Pokémon membership (`pokemon[]`).
- **Architectural consequence:** Consistent with ADR-0001 (`docs/adr/0001-declarative-hook-bundle-abilities.md`), mechanical hooks (`onEntry`, `blocksOhko`, `survivesLethalHit`) remain declaratively registered in `AbilityRegistry` (e.g., `sturdy`, `intimidate`, `drizzle`, plus future weather setters like `drought`, `sand-stream`, `snow-warning`). Any PokéAPI ability slug not yet implemented in `AbilityRegistry` safely resolves to `Ability.NONE` at battle runtime while preserving its normalized metadata (`id`, `slug`, `displayName`, `shortEffect`) in the catalog.
- **Gen IX prose gap:** Several newer Gen VIII/IX abilities have an empty `effect_entries` array and only populate `flavor_text_entries`; fallback to the latest English `flavor_text_entries` entry when building `shortEffect`.

---

## 3. Species vs. Default-Form Resolution Rules & Edge-Case Names

**Source:** `https://pokeapi.co/how-tos/pokemon` (updated 2026-12-03) and PokéAPI v2 firewall policies.

### 3.1 Three-Tier Resolution Algorithm

PokéAPI separates lore identity, battle mechanics, and visuals into three resources:

```text
pokemon-species/{speciesId}  (1..1025 — National Dex identity, localized display name)
  └── varieties[]
        ├── is_default == true  ──► pokemon/{defaultPokemonId}  (stats, types, abilities, moves)
        └── is_default == false ──► pokemon/{10001+}            (Megas, regional forms, battle forms)
              └── forms[]       ──► pokemon-form/{formId}       (cosmetic sprites & form flags)
```

**Mandatory resolution rule for #42:**
1. Enumerate species strictly from `pokemon-species` (`1..1025`), NOT from `pokemon`.
2. Find the unique `varieties[]` element where `is_default == true`.
3. Fetch/read the referenced `pokemon` resource by its numeric ID (extracted from `varieties[default].pokemon.url`) or exact slug (`varieties[default].pokemon.name`).
4. **Never** construct `/api/v2/pokemon/{species.name}` directly — it returns `404` for every multi-variety species whose default slug carries a form suffix.

### 3.2 Edge-Case Taxonomy

| Category | Examples (`species.name` -> `default pokemon.name` / `displayName`) | Impact & Rule |
|---|---|---|
| **Default-slug suffix (`404` if queried by species name)** | `deoxys` -> `deoxys-normal`, `wormadam` -> `wormadam-plant`, `giratina` -> `giratina-altered`, `shaymin` -> `shaymin-land`, `basculin` -> `basculin-red-striped`, `darmanitan` -> `darmanitan-standard`, `tornadus`/`thundurus`/`landorus`/`enamorus` -> `*-incarnate`, `keldeo` -> `keldeo-ordinary`, `meloetta` -> `meloetta-aria`, `meowstic`/`indeedee`/`basculegion`/`oinkologne` -> `*-male`, `aegislash` -> `aegislash-shield`, `pumpkaboo`/`gourgeist` -> `*-average`, `zygarde` -> `zygarde-50`, `oricorio` -> `oricorio-baile`, `lycanroc` -> `lycanroc-midday`, `wishiwashi` -> `wishiwashi-solo`, `minior` -> `minior-red-meteor`, `mimikyu` -> `mimikyu-disguised`, `toxtricity` -> `toxtricity-amped`, `eiscue` -> `eiscue-ice`, `morpeko` -> `morpeko-full-belly`, `urshifu` -> `urshifu-single-strike`, `maushold` -> `maushold-family-of-four`, `squawkabilly` -> `squawkabilly-green-plumage`, `palafin` -> `palafin-zero`, `tatsugiri` -> `tatsugiri-curly`, `dudunsparce` -> `dudunsparce-two-segment` (~35+ species) | Store both `speciesSlug` (`deoxys`) and `defaultVarietySlug` (`deoxys-normal`), plus `speciesId` (`386`). Resolve lookups by species slug, numeric Dex ID, or case-insensitive display name. |
| **Punctuation, gender symbols & Unicode (Cloudflare `403` trap)** | `nidoran-f` (`Nidoran♀`), `nidoran-m` (`Nidoran♂`), `mr-mime` (`Mr. Mime`), `mime-jr` (`Mime Jr.`), `mr-rime` (`Mr. Rime`), `farfetchd` (`Farfetch'd`), `sirfetchd` (`Sirfetch'd`), `ho-oh` (`Ho-Oh`), `porygon-z` (`Porygon-Z`), `porygon2` (`Porygon2`), `type-null` (`Type: Null`), `tapu-koko`/`tapu-lele`/`tapu-bulu`/`tapu-fini`, `flabebe` (`Flabébé`), `jangmo-o`/`hakamo-o`/`kommo-o`, `wo-chien`/`chien-pao`/`ting-lu`/`chi-yu` | PokéAPI's Cloudflare WAF returns **HTTP 403 HTML** on URLs containing `. , * % ; : ' ! @ + [` or non-`limit`/`offset` query params. Always use canonical lowercase ASCII slugs as internal keys and load `displayName` from `species.names[en]`. |
| **Non-default mechanical varieties (`id >= 10001`)** | `charizard-mega-x` (`10034`), `raichu-alola`, `meowth-galar`, `aegislash-blade`, `palafin-hero`, `*-gmax`, `meowstic-female-mega` (`10326`) | Excluded from the 1,025 default-species roster baseline, or optionally modeled as secondary form records keyed by `varietySlug` in ADR-0002 (#42). |
| **Cosmetic forms (`pokemon-form` only)** | `vivillon-polar`, `flabebe-red`, `burmy-sandy`, `shellos-east`, `unown-b` | Have no separate `/pokemon/{name}` endpoint (querying `/pokemon/flabebe-red` returns `404`). Ignored by the battle catalog; note that `arceus` and `silvally` store type overrides on `pokemon-form.types` (out of baseline scope). |
| **Purely visual gender differences** | `venusaur`, `pikachu`, `gyarados` (`has_gender_differences: true`) | Single `pokemon` variety; no separate battle entity needed. |

---

## 4. `move.meta.category` Breakdown & DSL Coverage Estimate

Below is the complete inventory of all **14** PokéAPI `move-category` values (`0..13`) mapped against our existing `com.pokemon.api` primitives (`Move`, `WithPrecondition`, `WithApplicability`, `Attempt`, `Combo`, `Cascade`, `FormulaDamage`, `DirectDamage`, `CrashDamage`, `Drain`, `RestoreHP`, `OHKO`, `Faint`, `SetHP`, `SetWeather`, `ForceSwitch`, `AttackStatChange`, `Paralysis`, `Burn`, `Freeze`, `Poison`, `BadlyPoison`, `Sleep`, `Sequence`, `ConditionalEffect`, `NoEffect`, `Probability`, `HasMajorStatus`, `HasElement`, `HasWeather`, `HasBenchPokemon`, `Leq`, `Geq`, `Weighted`, `Exactly`, `Product`, `Quotient`, `Sum`, `Max`, `ConditionalNumber`).

| ID | `meta.category.name` | PokéAPI Semantics | Est. Share (~919 moves) | Mapping to Existing `com.pokemon.api` Primitives | Coverage Verdict |
|---:|---|---|---:|---|---|
| `0` | `damage` | Direct damaging moves (single hit, multi-hit via `min_hits`/`max_hits`, recoil via `drain < 0`). | ~320 (~35%) | Single-hit (`power > 0`): `Move` -> `Attempt(acc, FormulaDamage(power, cat))`. Multi-hit (`min_hits..max_hits`): `Combo(acc, Weighted/Exactly, FormulaDamage)`. Recoil (`drain < 0`): `Sequence(FormulaDamage, DirectDamage(ATK, Product(LastDamageDealt, Exactly(\|drain\|/100))))`. Variable-power (`power == null`, ~45 moves) -> curated or fallback. | **Full** for fixed-power (~275 moves); **Curated/Fallback** for `power == null` (~45). |
| `1` | `ailment` | Non-damaging status infliction (`meta.ailment.name`). | ~55 (~6%) | Major statuses (`paralysis`, `burn`, `freeze`, `poison`, `sleep`): `WithPrecondition(Not(For(DEF, HasMajorStatus)), Move(..., Attempt(acc, StatusEffect(DEF))))`. (`Toxic` = curated override for `BadlyPoison`; `ThunderWave`/`WillOWisp` = curated/applicability overrides). Volatile ailments (`confusion`, `leech-seed`, `yawn`, `perish-song`, `disable`, `torment`, `infatuation`, `embargo`, `heal-block`, `nightmare`, `ingrain`, etc.) lack engine state. | **Full** for 5 major statuses (~22 moves); **Unsupported** for volatile ailments (~33). |
| `2` | `net-good-stats` | Non-damaging stat boosts (user) or drops (target). | ~125 (~14%) | `stat_changes` targeting only `attack`: `AttackStatChange(ATK/DEF, Exactly(delta))`. Other stats (`defense`, `special-attack`, `special-defense`, `speed`, `accuracy`, `evasion`) are immutable/absent on `Battler` today. | **Partial** — Attack-only (~12 moves); **Unsupported** for other stats (~113) until multi-stat stages exist. |
| `3` | `heal` | Non-damaging HP restoration (`meta.healing > 0`). | ~20 (~2%) | `Move` -> `Attempt(acc, RestoreHP(ATK, Product(MaxHP(ATK), Exactly(healing / 100.0))))`. | **Full** (~18–20 moves). |
| `4` | `damage+ailment` | Damage + secondary status roll (`ailment_chance`). | ~120 (~13%) | Major statuses (`burn`, `paralysis`, `freeze`, `poison`, `sleep`): `Sequence(FormulaDamage, ConditionalEffect(Probability(chance), StatusEffect(DEF)))`. Volatile secondary ailments (`confusion`, `trap`, `flinch`-only) -> damage-only degraded mode or fallback. | **Full** for major statuses (~80 moves); **Degraded/Fallback** for volatile (~40). |
| `5` | `swagger` | Inflicts ailment (`confusion`) + raises target stat (`Swagger`, `Flatter`). | ~2 (<1%) | Requires volatile `confusion` + target stat boost. | **Unsupported** (2 moves). |
| `6` | `damage+lower` | Damage + chance (`stat_chance`) to lower defender's stats. | ~90 (~10%) | Attack-only drops: `Sequence(FormulaDamage, ConditionalEffect(Probability(chance), AttackStatChange(DEF, ...)))`. Non-Attack drops (`defense`, `speed`, `special-defense`, `accuracy`, etc.) lack target stat mutation. | **Partial** — Attack-only (~12 moves); **Degraded (damage-only) or Fallback** (~78). |
| `7` | `damage+raise` | Damage + chance (`stat_chance`) to raise attacker's stats. | ~35 (~4%) | Attack-only raises: `Sequence(FormulaDamage, ConditionalEffect(Probability(chance), AttackStatChange(ATK, ...)))`. Non-Attack boosts lack stat mutation. | **Partial** — Attack-only (~6 moves); **Degraded (damage-only) or Fallback** (~29). |
| `8` | `damage+heal` | Damage + absorb `drain%` of damage dealt (`meta.drain > 0`). | ~22 (~2%) | `Sequence(FormulaDamage, Drain(ATK, Exactly(drain / 100.0)))`. | **Full** (~20–22 moves). |
| `9` | `ohko` | One-hit KO (`Guillotine`, `Horn Drill`, `Fissure`, `Sheer Cold`). | 4 (<1%) | `WithPrecondition(Geq(Level(ATK), Level(DEF)), Move(..., Attempt(Probability((AtkLv - DefLv + 30)/100), OHKO(DEF))))`. | **Full** (4/4 moves). |
| `10` | `whole-field-effect` | Battle-wide weather, terrains, Trick Room, Gravity. | ~20 (~2%) | Weather setters (`Sunny Day`, `Rain Dance`, `Sandstorm`, `Hail`/`Snowscape`): `SetWeather(...)` via curated overrides. Terrains/Trick Room/Gravity lack battle state. | **Curated** for 4–5 weather setters; **Unsupported** for terrains/rooms (~15). |
| `11` | `field-effect` | Side-specific screens, entry hazards, Tailwind, Safeguard. | ~25 (~3%) | No side-hazard/screen state on `Party` or `Battle`. | **Unsupported** (~25 moves). |
| `12` | `force-switch` | Forces defender to switch (`Roar`, `Whirlwind`, `Dragon Tail`, `Circle Throw`). | ~5 (<1%) | Status (`Roar`/`Whirlwind`): `WithPrecondition(HasBenchPokemon(DEF), Move(..., ForceSwitch(DEF), priority))`. Damaging (`Dragon Tail`/`Circle Throw`): `Sequence(FormulaDamage, ConditionalEffect(HasBenchPokemon(DEF), ForceSwitch(DEF)))`. | **Full** (4–5 moves). |
| `13` | `unique` | Bespoke mechanics (`Pain Split`, `Counter`, `Psywave`, `Endeavor`, `Self-Destruct`, `Jump Kick`, `Triple Kick`, `Brine`, `Venoshock`, `Solar Beam`, `Struggle`, `Protect`, `Substitute`, `Transform`, etc.) + `meta == null` moves. | ~75+ (~8%) | Covered selectively by curated `MoveRegistry` overrides (~15+ already implemented in Fase 1–4); remaining uncurated moves route to the explicit fallback in #43. | **Curated overrides** (~15–25 moves); **Fallback** (~55+). |

### 4.1 Coverage Rollup & Compiler Implications (#43)

- **Full mechanical fidelity with existing `com.pokemon.api` primitives (zero new DSL classes):** **~440–500 moves (~48%–54%)** across `damage`, `damage+ailment` (major statuses), `damage+heal`, `ailment` (major statuses), `heal`, `ohko`, `force-switch`, Attack-only stat moves, and existing curated `MoveRegistry` overrides.
- **Playable with secondary-effect degradation (optional policy for #43):** Compiling `damage+ailment` (volatile), `damage+lower` (non-Attack), `damage+raise` (non-Attack), and `flinch_chance > 0` moves as pure `FormulaDamage` (ignoring unsupported secondary hooks while logging/tagging them) adds **~160–190 moves (~18%–21%)**, raising total playable damaging coverage to **~65%–75%**.
- **Strict unsupported bucket:** **~240–300 moves (~26%–33%)** (pure non-Attack stat moves, side hazards/screens, terrains, volatile-only status moves, uncurated `unique` moves, and `meta == null` Gen IX moves). #43 must define a deterministic, safe fallback (e.g., skipping unsupported moves during default moveset selection and/or compiling unknown keys to a clear explicit fallback `IMove` without crashing).
- **Status-move type immunities:** `FormulaDamage` already checks `TypeChart`, but non-damaging status moves (`Thunder Wave` vs. Ground, `Will-O-Wisp` vs. Fire, `Toxic`/`Poison Powder` vs. Poison/Steel, `Spore` vs. Grass) cannot be derived solely from `TypeChart` and require either curated overrides or explicit `WithApplicability` rules in #43.
- **Move ailment taxonomy (`move-ailment`):** Only **5** of 22 PokéAPI ailments map directly to `MajorStatus`: `paralysis`, `burn`, `freeze`, `poison` (note: PokéAPI encodes `Toxic` as `poison` with `meta.category == "ailment"`, distinguishing badly poisoned only in `effect_entries` / move identity!), and `sleep`. All other 15 non-empty ailments (`confusion`, `infatuation`, `trap`, `nightmare`, `torment`, `disable`, `yawn`, `heal-block`, `no-type-immunity`, `leech-seed`, `embargo`, `perish-song`, `ingrain`, `silence`, `tar-shot`) are volatile/unsupported.

---

## 5. Live REST API vs. `PokeAPI/api-data` Static Repository

| Dimension | Live PokéAPI v2 REST (`https://pokeapi.co/api/v2/`) | Official `PokeAPI/api-data` (`https://github.com/PokeAPI/api-data`) |
|---|---|---|
| **Authority & Freshness** | Primary production API served behind Cloudflare CDN from `PokeAPI/pokeapi`. | Official first-party static JSON export regenerated automatically by `pokeapi-machine-user` (`Updater Bot` via `ditto`) whenever `PokeAPI/pokeapi` updates (e.g., commit `c0b639f` from `PokeAPI/pokeapi#1734`). |
| **Transfer Pattern & Payload Size** | ~3,276 separate HTTP GET requests (1,025 species + 1,025 default pokemon + ~919 moves + ~307 abilities) totaling **~200–350 MB** raw JSON (`pokemon/{id}` alone is up to ~370 KB each). | Single `git clone --depth 1` (or GitHub archive tarball) pulls the entire static `data/api/v2/` tree once locally (hundreds of MB, tens of thousands of small `index.json` files across all endpoints), plus `data/schema/` JSON Schemas. |
| **Fair-Use Policy & Caching** | Fair Use Policy (`pokeapi.co/docs/v2`) removed hard rate limits in favor of Cloudflare caching (`Cache-Control: max-age=432000` observed), **requiring** developers to *"Locally cache resources whenever you request them"*. Non-compliance results in **permanent IP bans**. Cloudflare WAF returns **403 HTML** for invalid URL chars or extra query params. | **Zero live API load** once cloned/archived locally. Ideal for reproducible offline builds and CI pipelines without risking IP bans or transient network failures. |
| **License** | BSD-3-Clause (`PokeAPI/pokeapi`). | BSD-3-Clause (`PokeAPI/api-data`). |
| **Fit for PokemonOOP (Java 27, zero runtime deps)** | **Unsuitable at game runtime or in `mvn test`** (slow, network-dependent, violates offline determinism, risks Fair Use violations). Acceptable only inside an opt-in offline refresh tool with persistent disk caching. | **Recommended primary ingestion source** for an offline/dev-time catalog generator that produces compact, versioned JSON snapshots committed under `src/main/resources/`, keeping `pokemon.csv` as an offline fallback. |

---

## 6. Estimated Disk & JAR Footprint of a Normalized JSON Snapshot

Raw PokéAPI payloads (~200–350 MB) are dominated by multi-generation `moves[].version_group_details[]`, localized `flavor_text_entries[]` (10+ languages), `sprites`, `game_indices`, and `held_items`. Stripping non-battle fields yields a compact, deterministic snapshot suitable for bundling directly inside the executable JAR.

### 6.1 Per-Resource Byte Estimates (Minified UTF-8 JSON)

| Catalog File | Record Count | Normalized Fields Included | Avg. Bytes / Record | Uncompressed Size | Est. JAR Size (DEFLATE ~3–4×) |
|---|---:|---|---:|---:|---:|
| `species.json` (Option A: compact battle moveset, 4–12 moves) | 1,025 | `id`, `slug`, `displayName`, `defaultVarietySlug`, `types[1..2]`, `baseStats[6]`, `abilities[1..3]`, `moves[4..12]` | ~380–450 B | **~390–460 KB** | **~110–145 KB** |
| `species.json` (Option B: level-up learnset, ~15–25 move slugs) | 1,025 | Same + level-up move slugs (latest version group) | ~580–700 B | **~595–720 KB** | **~165–210 KB** |
| `species.json` (Option C: full all-method learnset, ~70 slugs) | 1,025 | Same + full learnset across methods | ~1,250–1,400 B | **~1.28–1.44 MB** | **~320–400 KB** |
| `moves.json` | ~919 | `id`, `slug`, `displayName`, `element`, `damageClass`, `power`, `accuracy`, `pp`, `priority`, `target`, `meta` (`category`, `ailment`, `ailmentChance`, `minHits`, `maxHits`, `drain`, `healing`, `critRate`, `flinchChance`, `statChance`, `statChanges[]`) | ~300–340 B | **~275–315 KB** | **~65–85 KB** |
| `abilities.json` | ~307 | `id`, `slug`, `displayName`, `shortEffect` (English only, `is_main_series == true`) | ~190–230 B | **~58–71 KB** | **~20–28 KB** |

### 6.2 Total Snapshot Budget

| Profile | Disk Footprint (Minified) | Disk Footprint (Pretty-Printed, 2-space) | Added Executable JAR Size |
|---|---:|---:|---:|
| **Recommended (Option A/B: default moveset or level-up learnset)** | **~0.72 – 1.10 MB** | **~1.15 – 1.65 MB** | **~195 – 325 KB** |
| **Full Learnset (Option C)** | **~1.62 – 1.82 MB** | **~2.35 – 2.75 MB** | **~405 – 515 KB** |

- **Compression ratio:** JSON key names and enum strings (`"PHYSICAL"`, `"SPECIAL"`, `"damage"`, `"selected-pokemon"`) compress ~3.2×–4.2× under standard JAR ZIP/DEFLATE.
- **Reduction vs. raw PokéAPI:** **~200×–350× smaller** on disk and **< 0.35 MB** added to `target/PokemonOOP-1.0-SNAPSHOT.jar` under the recommended profile.
- **Zero-dependency note:** With a compact, strictly typed normalized schema (< 1.1 MB total), a minimal zero-dependency Java 27 JSON parser in `com.pokemon.data` (or whatever ADR-0002 settles in #42) can parse the entire catalog in well under ~50 ms at startup without violating `AGENTS.md`'s zero runtime dependency rule.

---

## 7. Handoff Inputs for Blocked Issues (#42 & #43)

1. **For #42 (Normalized JSON Catalog Schemas, Species-vs-Form Identity & ADR-0002):**
   - Key species by National Dex `id` (`1..1025`) and canonical `speciesSlug` (`deoxys`, `nidoran-f`, `mr-mime`); store `defaultVarietySlug` (`deoxys-normal`) and localized English `displayName` (`Mr. Mime`, `Nidoran♀`).
   - Source snapshots offline from `PokeAPI/api-data` (or a disk-cached fetcher honoring Fair Use Policy); never hit live PokéAPI in `Main` or `mvn test`.
   - Keep `pokemon.csv` intact as the zero-setup offline fallback and regression baseline.
   - Decide in ADR-0002 whether `Battler` uses PokéAPI's authentic `pp` (`5..40`) for catalog-loaded species (while keeping `Battler.DEFAULT_MAX_PP = 2` for CSV rows) and confirm zero-runtime-dependency JSON parsing vs. a build-only generator tool.
2. **For #43 (Hybrid DSL Move Compiler Contract):**
   - Structure move resolution in three explicit tiers: **(1) Curated `MoveRegistry` overrides** (exact video DSL moves, `Toxic`, weather setters, `JumpKick`, `TripleKick`, `PainSplit`, `Counter`, `Psywave`, `Endeavor`, `Brine`, `Venoshock`, `SolarBeam`, `Struggle`, and status type-immunity decorators) -> **(2) Data-driven DSL compiler** from normalized `moves.json` (`damage`, `ailment`, `heal`, `damage+ailment`, `damage+heal`, `ohko`, `force-switch`, Attack-only stat changes, multi-hit `Combo`, negative-`drain` recoil) -> **(3) Explicit unsupported-move fallback** (handling `meta == null`, volatile ailments, non-Attack stat moves, side hazards/terrains, and uncurated `unique` moves).
   - Guard all compiler edge cases audited in §2.3: `accuracy == null` -> `1.0`, `power == null` != `FormulaDamage(0)`, `drain < 0` -> recoil, `ailment_chance == 0` on `category == "ailment"` -> `100%`, and `meta == null` -> fallback.
