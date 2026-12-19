package com.pokemon.effects;

import com.pokemon.api.ICondition;
import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;

/**
 * If/then/else for effects. Checks a condition and branches.
 *
 * Example: Condition(Probability(0.3), Paralysis(Defender))
 *   → 30% chance to apply paralysis.
 */

public class ConditionalEffect implements IEffect
{
    private final ICondition<Battle> condition;
    private final IEffect            onPass;
    private final IEffect            onFail;

    public ConditionalEffect(ICondition<Battle> condition, IEffect onPass, IEffect onFail)
    {
        this.condition = condition;
        this.onPass    = onPass;
        this.onFail    = onFail;
    }

    /** Convenience: onFail defaults to NoEffect. */
    public ConditionalEffect(ICondition<Battle> condition, IEffect onPass)
    {
        this(condition, onPass, new NoEffect());
    }

    @Override
    public void apply(Battle battle)
    {
        if (condition instanceof com.pokemon.conditions.Probability<Battle> prob && prob.isFixedChance())
        {
            com.pokemon.battle.Battler attacker = battle.getAttacker();
            com.pokemon.battle.Battler defender = battle.getDefender();
            com.pokemon.abilities.AbilityContext atkCtx = new com.pokemon.abilities.AbilityContext(battle, attacker, defender);
            com.pokemon.abilities.AbilityContext defCtx = new com.pokemon.abilities.AbilityContext(battle, defender, attacker);
            if (attacker.getAbility().suppressesSecondaryEffects(atkCtx))
            {
                onFail.apply(battle);
                return;
            }
            if (!battle.canBypassDefenderAbility(attacker, defender)
                && defender.getAbility().blocksSecondaryEffects(defCtx))
            {
                onFail.apply(battle);
                return;
            }
            double mult = attacker.getAbility().getSecondaryChanceMultiplier();
            boolean passed = (mult == 1.0) ? prob.check(battle) : prob.checkScaled(battle, mult);
            if (passed) { onPass.apply(battle); } else { onFail.apply(battle); }
            return;
        }
        if (condition.check(battle))
        {
            onPass.apply(battle);
        }
        else
        {
            onFail.apply(battle);
        }
    }
}
