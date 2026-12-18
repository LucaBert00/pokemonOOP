package com.pokemon.abilities;

import com.pokemon.battle.Battler;
import com.pokemon.battle.Stat;
import java.util.Objects;

/**
 * Context passed to stat-drop immunity and reaction Ability hooks (e.g. Clear Body, Inner Focus, Own Tempo).
 */
public record StatChangeContext(
    Battler source,
    Stat stat,
    int stages,
    boolean fromAbility
) {
    public StatChangeContext {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(stat, "stat must not be null");
    }

    public boolean isDrop() {
        return stages < 0;
    }
}
