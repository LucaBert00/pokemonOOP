package com.pokemon.conditions;

import com.pokemon.api.ICondition;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import java.util.Objects;

/**
 * Battle-level condition that holds when the target side has at least one
 * conscious (non-fainted) Pokémon on its bench.
 */
public class HasBenchPokemon implements ICondition<Battle>
{
    private final ITarget target;

    public HasBenchPokemon(ITarget target)
    {
        this.target = Objects.requireNonNull(target, "target must not be null");
    }

    @Override
    public boolean check(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        return battle.getParty(target).hasHealthyBench();
    }
}
