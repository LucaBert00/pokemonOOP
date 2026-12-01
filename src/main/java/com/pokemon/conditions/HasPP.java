package com.pokemon.conditions;

import com.pokemon.api.ICondition;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import java.util.Objects;

/**
 * Battle-level condition that holds while the target side's active Pokémon
 * still has PP left in the given move slot.
 */
public class HasPP implements ICondition<Battle>
{
    private final ITarget target;
    private final int     slot;

    public HasPP(ITarget target, int slot)
    {
        this.target = Objects.requireNonNull(target, "target must not be null");
        if (slot < 0)
        {
            throw new IllegalArgumentException("slot must be >= 0, got " + slot);
        }
        this.slot = slot;
    }

    @Override
    public boolean check(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        return battle.getParty(target).getActive().hasPp(slot);
    }
}
