package com.pokemon.abilities;

import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import java.util.Objects;

/**
 * Explicit holder/opponent role context passed to holder-aware Ability hooks (ADR-0005).
 * Eliminates directional collisions in mirrored matchups (e.g. Intimidate vs. Intimidate,
 * Sturdy vs. Sturdy, Synchronize vs. Synchronize).
 */
public record AbilityContext(
    Battle battle,
    Battler holder,
    Battler opponent
) {
    public AbilityContext {
        Objects.requireNonNull(battle, "battle must not be null");
        Objects.requireNonNull(holder, "holder must not be null");
        Objects.requireNonNull(opponent, "opponent must not be null");
    }
}
