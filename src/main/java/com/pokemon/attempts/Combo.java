package com.pokemon.attempts;

import com.pokemon.api.*;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.conditions.AlwaysHit;
import com.pokemon.conditions.Probability;
import com.pokemon.data.MoveFlags;

/**
 * Multi-hit move with a single accuracy roll (scaled by ACC/EVA stages for fixed probabilities).
 * Hit count is determined lazily by an INumber (usually Weighted).
 * Applies the same effect every applied hit and reports the applied count.
 */
public class Combo implements IAttempt
{
    private final String             animationName;
    private final ICondition<Battle> accuracy;
    private final INumber            hits;
    private final IEffect            every;

    public Combo(String animationName, ICondition<Battle> accuracy, INumber hits, IEffect every)
    {
        this.animationName = animationName;
        this.accuracy      = accuracy != null ? accuracy : AlwaysHit.INSTANCE;
        this.hits          = hits;
        this.every         = every;
    }

    private boolean rollAccuracy(Battle battle)
    {
        if (accuracy instanceof Probability<Battle> probability && probability.isFixedChance())
        {
            double multiplier = battle.getAttacker().getAccuracyMultiplierAgainst(battle.getDefender());
            return probability.checkScaled(battle, multiplier);
        }
        return accuracy.check(battle);
    }

    @Override
    public void execute(Battle battle)
    {
        Battler defender = battle.getDefender();
        if (!defender.canBeTargetedBy(MoveFlags.forSlug(battle.getCurrentMoveSlug())))
        {
            battle.setLastAttemptHit(false);
            battle.clearLastDamage();
            System.out.println("  " + defender.getInvulnerabilityState().dodgeMessage(defender));
            return;
        }

        boolean hit = rollAccuracy(battle);
        battle.setLastAttemptHit(hit);

        if (hit)
        {
            int hitCount = (int) Math.max(1, hits.evaluate(battle));
            int appliedHits = 0;

            for (int i = 0; i < hitCount; i++)
            {
                if (battle.getDefender().isFainted())
                {
                    break;
                }

                System.out.println("  *" + animationName + "*");
                every.apply(battle);
                appliedHits++;
            }

            String times = appliedHits == 1 ? "time" : "times";
            System.out.println("  It hit " + appliedHits + " " + times + "!");
        }
        else
        {
            System.out.println("  The attack missed!");
        }
    }
}
