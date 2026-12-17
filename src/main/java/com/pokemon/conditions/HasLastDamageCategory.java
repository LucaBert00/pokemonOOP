package com.pokemon.conditions;

import com.pokemon.api.ICondition;
import com.pokemon.battle.Battle;
import com.pokemon.effects.MoveCategory;
import java.util.Objects;

/**
 * Battle-level condition that holds when {@code battle.getLastDamageCategory() == category}.
 * Enables Counter (PHYSICAL) and future Mirror Coat (SPECIAL) without engine branching.
 */
public class HasLastDamageCategory implements ICondition<Battle>
{
    private final MoveCategory category;

    public HasLastDamageCategory(MoveCategory category)
    {
        this.category = Objects.requireNonNull(category, "category must not be null");
    }

    @Override
    public boolean check(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        return battle.getLastDamageCategory() == category;
    }
}
