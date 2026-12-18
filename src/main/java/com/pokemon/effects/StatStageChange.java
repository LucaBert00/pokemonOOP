package com.pokemon.effects;

import com.pokemon.abilities.AbilityHooks;
import com.pokemon.api.IEffect;
import com.pokemon.api.INumber;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Stat;
import com.pokemon.numbers.Exactly;
import java.util.Objects;

/**
 * Modifies one of the seven canonical {@link Stat} stages on the target {@link Battler},
 * clamping to {@code [-6, +6]} and printing canonical rise/fall/boundary messages.
 */
public class StatStageChange implements IEffect
{
    private final ITarget target;
    private final Stat    stat;
    private final INumber stages;

    public StatStageChange(ITarget target, Stat stat, int stages)
    {
        this(target, stat, new Exactly(stages));
    }

    public StatStageChange(ITarget target, Stat stat, INumber stages)
    {
        this.target = Objects.requireNonNull(target, "target must not be null");
        this.stat   = Objects.requireNonNull(stat, "stat must not be null");
        this.stages = Objects.requireNonNull(stages, "stages must not be null");
    }

    public ITarget getTarget() { return target; }
    public Stat    getStat()   { return stat; }
    public INumber getStages() { return stages; }

    @Override
    public void apply(Battle battle)
    {
        Battler resolved = target.resolve(battle);
        Battler source = battle.getAttacker();
        int delta = (int) Math.round(stages.evaluate(battle));
        AbilityHooks.applyStatStageChange(battle, resolved, source, stat, delta, false);
    }
}
