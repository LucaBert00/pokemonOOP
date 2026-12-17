package com.pokemon.effects;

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
        Battler t = target.resolve(battle);
        if (t.isFainted())
        {
            return;
        }

        int requested = (int) Math.round(stages.evaluate(battle));
        if (requested == 0)
        {
            return;
        }

        int applied = t.modifyStatStage(stat, requested);
        String label = t.getName() + "'s " + stat.displayName();

        if (applied == 0)
        {
            String limit = requested > 0 ? "won't go any higher!" : "won't go any lower!";
            System.out.println("  " + label + " " + limit);
        }
        else if (applied > 0)
        {
            String suffix = applied == 1 ? "rose!"
                : (applied == 2 ? "rose sharply!" : "rose drastically!");
            System.out.println("  " + label + " " + suffix);
        }
        else
        {
            String suffix = applied == -1 ? "fell!"
                : (applied == -2 ? "fell harshly!" : "fell severely!");
            System.out.println("  " + label + " " + suffix);
        }
    }
}
