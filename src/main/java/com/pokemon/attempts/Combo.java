package com.pokemon.attempts;

import com.pokemon.abilities.AbilityContext;
import com.pokemon.abilities.MoveContext;
import com.pokemon.api.*;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.conditions.AlwaysHit;
import com.pokemon.conditions.Probability;
import com.pokemon.data.MoveFlags;
import com.pokemon.effects.MoveCategory;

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
            Battler attacker = battle.getAttacker();
            Battler defender = battle.getDefender();
            double scale = attacker.getAccuracyMultiplierAgainst(defender);
            Element element = battle.getCurrentMoveElement() != null ? battle.getCurrentMoveElement() : Element.NORMAL;
            MoveContext move = new MoveContext(battle.getCurrentMoveSlug(), element, MoveCategory.STATUS,
                0.0, MoveFlags.forSlug(battle.getCurrentMoveSlug()));
            scale = attacker.getAbility().modifyAccuracy(new AbilityContext(battle, attacker, defender), move, scale);
            return probability.checkScaled(battle, scale);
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

        Battler attacker = battle.getAttacker();
        Element element = battle.getCurrentMoveElement();
        if (!defender.isFainted() && element != null && !battle.canBypassDefenderAbility(attacker, defender))
        {
            MoveContext move = new MoveContext(battle.getCurrentMoveSlug(), element, MoveCategory.STATUS,
                0.0, MoveFlags.forSlug(battle.getCurrentMoveSlug()));
            if (defender.getAbility().onIncomingMoveIntercept(new AbilityContext(battle, defender, attacker), move))
            {
                battle.setLastAttemptHit(false);
                battle.clearLastDamage();
                return;
            }
        }

        boolean hit = rollAccuracy(battle);
        battle.setLastAttemptHit(hit);

        if (hit)
        {
            int hitCount = (battle.getAttacker().getAbility().forcesMaxMultiHits()
                && hits instanceof com.pokemon.numbers.Weighted)
                ? 5
                : (int) Math.max(1, hits.evaluate(battle));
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
