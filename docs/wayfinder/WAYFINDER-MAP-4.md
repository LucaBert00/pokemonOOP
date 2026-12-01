# Wayfinder Map 4 — Fase 4: Abilities

| | |
|---|---|
| Status | **locked** — ready for implementation in #36 |
| Parent | #25 — `[Wayfinder Map] Fase 4 — Complete Video DSL & Expanded Battle Mechanics` |
| Ticket | #35 — Decide DSL architecture and initial roster for Abilities (`wayfinder:grilling`) |
| Blocks | #36 — Implement Ability model and wire initial abilities into `BattleEngine` and `pokemon.csv` |
| Settlement | Round 1: Q1 A, Q2 A, Q3 A · Round 2: Q1 A, Q2 A · **no open frontier** |
| Evidence | `TRANSCRIPT-01` 42:01 (*"Pandora's box"*), 42:11–42:41 (`OHKO` separated from `DirectDamage` for Sturdy); #31 weather; #32 switching |
| Related | [ADR-0001](../adr/0001-declarative-hook-bundle-abilities.md) |

This file is the implementation contract for #36. It records the settled answers; it does not
re-open them. Anything not stated here belongs to #36's implementation judgement, not to a
new ability-architecture decision.

## 1. Domain model and registry

### 1.1 `com.pokemon.abilities.Ability`

An immutable **class** (not a record, mirroring `Move` and the style rule in `FINDINGS.md`:
no new language features just for novelty). Four final fields, no setters:

```java
package com.pokemon.abilities;

public final class Ability
{
    public static final Ability NONE = new Ability("None", new NoEffect());

    private final String                name;
    private final IEffect               onEntry;
    private final ICondition<Battle>    blocksOhko;
    private final ICondition<Battle>    survivesLethalHit;

    /** Defaults both passive guards to "never". */
    public Ability(String name, IEffect onEntry)
    {
        this(name, onEntry, battle -> false, battle -> false);
    }

    public Ability(String name, IEffect onEntry,
                   ICondition<Battle> blocksOhko,
                   ICondition<Battle> survivesLethalHit)
    {
        this.name              = Objects.requireNonNull(name, "name must not be null");
        this.onEntry           = Objects.requireNonNull(onEntry, "onEntry must not be null");
        this.blocksOhko        = Objects.requireNonNull(blocksOhko, "blocksOhko must not be null");
        this.survivesLethalHit = Objects.requireNonNull(survivesLethalHit, "survivesLethalHit must not be null");
    }

    public String             getName()              { return name; }
    public IEffect            getOnEntry()           { return onEntry; }
    public ICondition<Battle> getBlocksOhko()        { return blocksOhko; }
    public ICondition<Battle> getSurvivesLethalHit() { return survivesLethalHit; }
}
```

Rules:

- `Ability.NONE` has name `"None"`, `new NoEffect()`, and both guards returning `false`.
- Fields, accessor names and constructor order are fixed. `ICondition.check(T)` (not `test`) is
  the predicate method; `IEffect.apply(Battle)` is the effect method.
- No `null` is allowed anywhere: a `Battler` always has an `Ability`, and an `Ability` always has
  non-null hooks (`NoEffect` and `battle -> false` are the neutral hooks).
- No subclasses, no `IAbility` interface, no name/`instanceof`/`switch` dispatch.

### 1.2 `com.pokemon.data.AbilityRegistry`

Mirrors `MoveRegistry` exactly:

```java
package com.pokemon.data;

public class AbilityRegistry
{
    private static final Map<String, Ability> registry = new HashMap<>();

    static
    {
        registry.put("Sturdy", new Ability(
            "Sturdy",
            new NoEffect(),
            battle -> true,
            battle -> true));

        registry.put("Intimidate", new Ability(
            "Intimidate",
            new AttackStatChange(new Defender(), new Exactly(-15))));

        registry.put("Drizzle", new Ability(
            "Drizzle",
            new ConditionalEffect(
                new Not<>(new HasWeather(Weather.RAIN)),
                new SetWeather(Weather.RAIN))));
    }

    public static Ability get(String key)
    {
        Ability ability = registry.get(key);
        if (ability == null)
        {
            throw new IllegalArgumentException("Unknown ability: " + key);
        }
        return ability;
    }
}
```

Only the three named abilities are registered. `Ability.NONE` is the in-memory default and is
never looked up by the loader (`"-"` maps directly to it). No `keys()` method is required by
this contract.

### 1.3 `Battler`

Add one final field and four constructors (two existing signatures are preserved verbatim):

```java
private final Ability ability;

// Existing 10-arg signature: unchanged, defaults Ability.NONE.
public Battler(String name, List<Element> elements, int maxHp, int level,
               int attack, int defense, int spAttack, int spDefense,
               int speed, List<IMove> moves)

// Existing PP-aware signature: unchanged, defaults Ability.NONE.
public Battler(String name, List<Element> elements, int maxHp, int level,
               int attack, int defense, int spAttack, int spDefense,
               int speed, List<IMove> moves, List<Integer> maxPp)

// New: canonical constructor, rejects a null Ability.
public Battler(String name, List<Element> elements, int maxHp, int level,
               int attack, int defense, int spAttack, int spDefense,
               int speed, List<IMove> moves, List<Integer> maxPp, Ability ability)

// New: default PP, used by PokemonLoader.
public Battler(String name, List<Element> elements, int maxHp, int level,
               int attack, int defense, int spAttack, int spDefense,
               int speed, List<IMove> moves, Ability ability)

public Ability getAbility() { return ability; }
```

The two existing constructors delegate with `Ability.NONE`. `getAbility()` never returns `null`.
The 11-arg `(moves, Ability)` and the existing `(moves, maxPp)` overloads are unambiguous
because their last parameter types differ.

## 2. Hook semantics

### 2.1 `onEntry` — when and with which orientation

`onEntry` fires every time a `Battler` becomes the active combatant:

1. **Battle start**, after the `BATTLE START` banner and before Turn 1.
2. **Voluntary switch** (`Battle.switchAttacker`), immediately after the switch and before the
   opponent's move for that round.
3. **Forced switch** (`ForceSwitch` / `Roar`), immediately after the switch effect changes the
   defending active, during the same half-turn.
4. **Forced faint replacement** in `BattleEngine.resolveFaints()`, after both replacements are
   resolved for the round.

Orientation is mandatory: the entering holder is `battle.getAttacker()` and the opposing active
Pokémon is `battle.getDefender()`. Therefore `new Defender()` inside an `onEntry` composition
always resolves the opponent. A helper orients the battle and restores it:

```java
private void fireEntry(Battle battle, Battler entrant)
{
    boolean flipped = battle.getDefender() == entrant;
    if (flipped)
    {
        battle.flipTurn();
    }

    entrant.getAbility().getOnEntry().apply(battle);

    if (flipped)
    {
        battle.flipTurn();
    }
}
```

`NoEffect` is applied like any other effect and prints nothing; do **not** add an
`instanceof NoEffect` check or a "skip" branch.

### 2.2 Simultaneous entry order

When two battlers enter in the same event (battle start, or both actives faint and are replaced
in the same `resolveFaints()` call), fire both `onEntry` effects in **descending
`getEffectiveSpeed()` order**, breaking an exact speed tie with `random.nextBoolean()` — the
same rule as `TurnOrder`. Snapshot the order before applying either effect, so an entry effect
cannot reorder the pair. A single entrant fires directly and consumes no RNG draw.

```java
private List<Battler> inEntryOrder(Battler a, Battler b)
{
    boolean aFirst = a.getEffectiveSpeed() != b.getEffectiveSpeed()
        ? a.getEffectiveSpeed() > b.getEffectiveSpeed()
        : random.nextBoolean();
    return aFirst ? List.of(a, b) : List.of(b, a);
}
```

At battle start, the two entrants are the player's active and the CPU's active. At faint
replacement, they are only the battlers that actually replaced a fainted active.

### 2.3 `blocksOhko` — inside `OHKO.apply(Battle)`

Check the resolved target's ability **before** any damage or KO message:

```java
Battler t = target.resolve(battle);

if (t.getAbility().getBlocksOhko().check(battle))
{
    battle.setLastDamageDealt(0);
    System.out.println("  " + t.getName() + "'s "
        + t.getAbility().getName() + " makes it immune to OHKO moves!");
    return;
}

// existing OHKO path unchanged
```

`Guillotine` targets `Defender()`, so this is the defending battler. HP is unchanged,
`lastDamageDealt` is `0`, and the normal `"It's a One-Hit KO! ... fainted!"` line is not printed.

### 2.4 `survivesLethalHit` — inside both damage effects

Applied in `FormulaDamage.apply(Battle)` and `DirectDamage.apply(Battle)`, after the final
damage number is known and **before** `takeDamage`:

- condition: `target.getCurrentHp() == target.getMaxHp()`, the final damage is `>=` current HP,
  and `target.getAbility().getSurvivesLethalHit().check(battle)` is `true`;
- clamp: final damage becomes `target.getMaxHp() - 1`, leaving exactly `1 HP`;
- record: `battle.setLastDamageDealt(<clamped damage>)`, so `Drain` and `Counter` read the HP
  actually lost;
- print: the existing damage line reports the clamped number, then
  `"  " + target.getName() + " endured the hit!"`.

For `FormulaDamage`, `target` is `battle.getDefender()`. For `DirectDamage`, target resolution
is **not** always the defender (`Struggle` recoil targets `Attacker()`), so use the resolved
battler:

```java
Battler t = target.resolve(battle);
int dmg = (int) Math.max(1, amount.evaluate(battle));
boolean endured = false;

if (t.getCurrentHp() == t.getMaxHp() && dmg >= t.getCurrentHp()
    && t.getAbility().getSurvivesLethalHit().check(battle))
{
    dmg = t.getMaxHp() - 1;
    endured = true;
}

t.takeDamage(dmg);
battle.setLastDamageDealt(dmg);
System.out.printf("  %s took %d direct damage!%n", t.getName(), dmg);

if (endured)
{
    System.out.println("  " + t.getName() + " endured the hit!");
}
```

`Combo` (`FuryAttack`) and `Cascade` (`TripleKick`) call `FormulaDamage` once per hit. After the
first hit leaves the holder below max HP, the full-HP guard no longer holds, so a later lethal
hit KOs normally. That is intended, not a bug.

## 3. Initial roster

| Ability | Holder | `onEntry` | `blocksOhko` | `survivesLethalHit` |
|---|---|---|---|---|
| **Sturdy** | Onix | `new NoEffect()` | `battle -> true` | `battle -> true` |
| **Intimidate** | Pidgeot | `new AttackStatChange(new Defender(), new Exactly(-15))` | `battle -> false` | `battle -> false` |
| **Drizzle** | Lapras | `new ConditionalEffect(new Not<>(new HasWeather(Weather.RAIN)), new SetWeather(Weather.RAIN))` | `battle -> false` | `battle -> false` |

Observable effects:

- **Sturdy**: immune to `Guillotine`/`OHKO`; a lethal hit taken at full HP leaves 1 HP and prints
  `"<name> endured the hit!"`.
- **Intimidate**: lowers the opposing active's Attack by 15 on entry, clamping at 1 via
  `Battler.modifyAttack`; prints `AttackStatChange`'s existing `"<name>'s Attack fell!"` line.
- **Drizzle**: sets `Weather.RAIN` and prints `"It started to rain!"`; if rain is already active,
  the `ConditionalEffect` guard suppresses the effect and the announcement.
- There is no generic `"<name>'s Ability activated!"` line: the composed effect prints, or does
  not print, on its own.

## 4. CSV schema and loader

`src/main/resources/pokemon.csv` gains a 15th `ability` column after the four move slots:

```text
name, element1, element2-or-"-", maxHp, level, attack, defense,
spAttack, spDefense, speed, move1, move2, move3, move4, ability-or-"-"
```

Rows to change:

```csv
Onix,ROCK,GROUND,35,50,45,160,30,45,70,RockThrow,Roar,Counter,Guillotine,Sturdy
Pidgeot,NORMAL,FLYING,83,50,80,75,70,70,101,Endeavor,BodySlam,QuickAttack,FuryAttack,Intimidate
Lapras,WATER,ICE,130,50,85,80,85,95,60,IceBeam,Surf,WaterGun,BodySlam,Drizzle
```

The other 13 species append `,-`. The comment line at the top of the file is updated to document
the new column.

`PokemonLoader` rules:

- `parts.length < 14` still skips the row as malformed.
- If `parts.length == 14`, the ability is `Ability.NONE` (legacy rows stay valid).
- If `parts.length >= 15`, trim `parts[14]`; a blank value or `"-"` maps to `Ability.NONE`;
  anything else is resolved through `AbilityRegistry.get(token)`.
- The loader's existing `catch (Exception e)` in `parse` stays in force: an unknown ability key
  is reported as `[PokemonLoader] Parse error: Unknown ability: <key>` and that row is skipped,
  exactly like an unknown move key. `AbilityRegistry.get` itself throws; the loader policy for a
  malformed row does not change.
- `PokemonLoader` constructs `Battler` through the new `(moves, Ability)` overload; PP defaults
  remain `Battler.DEFAULT_MAX_PP`.

## 5. Engine integration points (`BattleEngine`)

1. **Battle start** (after the banner, before the loop): create one `Battle` with the two parties
   and the engine's `Random`, carry the current `weather` in, fire the two entrants in entry
   order, then copy `weather` back out. The round loop keeps creating one `Battle` per round as
   it does today.
2. **Voluntary switch** (existing switch path): after `battle.switchAttacker(index)` and before
   `battle.flipTurn()`, fire `fireEntry(battle, player)`. Entry effects that set weather must be
   applied to the live battle so the opponent's move in the same round sees the new weather.
3. **Forced switch**: in `executeHalfTurn`, capture `Battler defenderBefore = battle.getDefender()`
   before `move.execute(battle)`; if `battle.getDefender() != defenderBefore` afterwards, fire
   `fireEntry(battle, battle.getDefender())` before `syncActives()`. The existing "skip the second
   half-turn if the defender was forced out" check continues to work because the defender object
   is now the entrant.
4. **Faint replacement** (`resolveFaints`): resolve both replacements first (player prompt, CPU
   automatic, `syncActives`), collect the entrants that actually changed, then create one
   `Battle`, carry `weather` in, fire the entrants in entry order, and copy `weather` back out.
   No entry effect fires when a party is defeated and the battle ends.

The engine's existing `random` is the same instance passed to every `Battle`, so entry
tie-breaks stay inside the seeded RNG and `--seed` remains deterministic.

## 6. Acceptance criteria for #36

Minimum test file: `src/test/java/com/pokemon/battle/AbilityTest.java` (as named in #36), with
fixed seeds and `System.out` capture in the style of `WeatherTest`/`PartySwitchTest`.

1. **Registry and loader**
   - `AbilityRegistry.get("Sturdy" | "Intimidate" | "Drizzle")` returns the registered object.
   - `AbilityRegistry.get("Unknown")` throws `IllegalArgumentException("Unknown ability: Unknown")`.
   - Onix/Pidgeot/Lapras load with the right ability; another species loads `Ability.NONE`.
   - A synthetic 14-column row still loads with `Ability.NONE`.
   - A new `Battler` built with the legacy constructor has `Ability.NONE`.
2. **Sturdy / OHKO**: `new OHKO(new Defender()).apply(battle)` against a full-HP Sturdy holder
   deals 0 damage, leaves HP unchanged, sets `lastDamageDealt == 0`, and prints the immunity line.
   At least one fixed-seed `Guillotine` path proves the same through the move.
3. **Sturdy / lethal hit**: a lethal hit at full HP leaves 1 HP, records the actual damage in
   `lastDamageDealt`, and prints the endurance line; the next damage KOs.
4. **Intimidate**: on battle start and after a voluntary switch in a 2v2 fixture, the opposing
   active's Attack is 15 lower (clamped at 1).
5. **Drizzle**: entry sets `Weather.RAIN` and `HasWeather(Weather.RAIN)` becomes true; a second
   entry while rain is already active does not announce again.
6. **Entry lifecycle**: the trigger fires at battle start, voluntary switch, forced switch
   (`Roar`/`ForceSwitch`), and faint replacement.
7. **Entry order**: two entrants fire faster-first; equal `getEffectiveSpeed()` uses the fixed
   seed's `nextBoolean()` outcome; a single entrant consumes no RNG draw.
8. **Terminal proof**: `--seed 42` in 2v2 with Pidgeot and/or Lapras shows the entry lines
   (`Attack fell!`, `It started to rain!`) before Turn 1 and `Weather: RAIN` in the status block.

Compliance check (review, not a test): in `BattleEngine`, `OHKO`, `FormulaDamage` and
`DirectDamage` there is no `switch` on an ability, no `instanceof Ability`, and no comparison of
an ability name to a string literal.

## 7. Resolutions of ambiguous ticket wording

These are precision fixes only; no settled decision is changed.

1. **Package**: #36's body says `com.pokemon.battle` / `com.pokemon.data`; the locked #35 contract
   says `com.pokemon.abilities` & `com.pokemon.data`. The decision ticket wins:
   `com.pokemon.abilities.Ability`, `com.pokemon.data.AbilityRegistry`.
2. **`record/class`**: resolved to a final class with getters, mirroring `Move` and the
   `FINDINGS.md` style rule. The observable message strings are unchanged.
3. **Unknown ability in the CSV**: the registry throws; `PokemonLoader`'s existing per-row catch
   turns that into a skipped row with a parse error, consistent with unknown move keys.
4. **`DirectDamage` guard**: use the resolved target, not always `battle.getDefender()`, because
   `Struggle` recoil targets `Attacker()`.
5. **Entry orientation**: use the live `Battle` wherever one exists (switch/forced switch) so a
   weather-setting entry affects the same round; faint replacement uses a fresh `Battle` seeded
   with the engine's current weather.

## 8. Out of scope for #36

- More than the three abilities above (no `Drought`, `SandStream`, `Levitate`, etc.).
- Turn-based weather expiry; abilities that react to events other than entry, OHKO and lethal hits.
- Displaying ability names in the roster/menu/status output.
- Changing the existing loader policy of skipping a malformed row (one bad row costs one
  Pokémon, not the run).
