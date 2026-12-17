package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import java.util.Objects;

/**
 * Inflicts the single-turn transient Flinch state on the resolved target.
 * Guarded against fainted targets and immune/zero-damage hits.
 */
public class Flinch implements IEffect
{
    private final ITarget target;

    public Flinch(ITarget target)
    {
        this.target = Objects.requireNonNull(target, "target must not be null");
    }

    @Override
    public void apply(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        Battler resolved = target.resolve(battle);
        if (resolved.isFainted() || battle.getLastDamageDealt() <= 0)
        {
            return;
        }
        resolved.setFlinched(true);
    }
}
