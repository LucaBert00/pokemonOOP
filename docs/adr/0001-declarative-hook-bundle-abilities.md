# ADR-0001: Declarative Hook-Bundle Abilities Instead of Per-Ability Subclasses

## Status
accepted

## Date
2026-12-01

## Context
Introducing Pokémon Abilities risks breaking the project's core DSL invariant ("no `switch`,
`instanceof`, or name-based branching") or creating a proliferation of single-use ability
subclasses. The engine already has composable `IEffect` and `ICondition<Battle>` primitives,
and #31 (weather), #32 (switching) and #33 (`ForceSwitch`) supply the hooks abilities need.

## Decision
Model `Ability` (`com.pokemon.abilities`) as an immutable hook-bundle data object registered in
`AbilityRegistry` (`com.pokemon.data`) with an `Ability.NONE` sentinel. It delegates entry
effects (`onEntry`) to `IEffect` and passive guards (`blocksOhko`, `survivesLethalHit`) to
`ICondition<Battle>`. `Battler` owns a non-null `Ability`, defaulting to `Ability.NONE`.

The full contract is recorded in
[`docs/wayfinder/WAYFINDER-MAP-4.md`](../wayfinder/WAYFINDER-MAP-4.md).

## Considered Options
- **Per-ability Java classes implementing an `IAbility` interface**: rejected because simple
  abilities such as `Drizzle` and `Intimidate` would duplicate existing `IEffect` compositions
  (`SetWeather`, `AttackStatChange`), and dispatch would have to select an implementation.
- **Generic event-listener map (`Map<AbilityEvent, IEffect>`)**: rejected because passive damage
  clamping (`survivesLethalHit`) and OHKO interception (`blocksOhko`) are boolean guards on
  existing effects, not standalone post-hooks.

## Consequences
- `BattleEngine`, `OHKO`, `FormulaDamage` and `DirectDamage` dispatch ability behavior uniformly
  with zero ability-name or type checks.
- Future abilities (e.g., `Drought`, `SandStream`) can be added purely as `AbilityRegistry`
  entries composed from existing DSL primitives.
- The two guards receive only `Battle`, not the holder. The initial roster only needs constant
  predicates (`battle -> true`); an ability whose guard must inspect its own holder's state would
  need a holder-aware condition in a later change.
