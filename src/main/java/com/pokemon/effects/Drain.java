package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.api.INumber;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;

/**
 * Reads battle.lastDamageDealt (set by FormulaDamage before this runs)
 * and heals the attacker by that amount × fraction.
 *
 * Usage: Sequence(FormulaDamage(power), Drain(Attacker(), Exactly(0.5)))
 */

public class Drain implements IEffect
{
    private final ITarget target;   // who gets healed (usually Attacker)
    private final INumber fraction; // what fraction of damage dealt to drain

    public Drain(ITarget target, INumber fraction)
    {
        this.target   = target;
        this.fraction = fraction;
    }

    @Override
    public void apply(Battle battle)
    {
        double dealt = battle.getLastDamageDealt();
        if (dealt <= 0)
        {
            return;
        }
        Battler beneficiary = target.resolve(battle);
        Battler victim = beneficiary == battle.getAttacker() ? battle.getDefender() : battle.getAttacker();
        int requested = Math.max(1, (int) Math.floor(dealt * fraction.evaluate(battle)));
        if (victim.getAbility().invertsDrain(new com.pokemon.abilities.AbilityContext(battle, victim, beneficiary)))
        {
            if (!beneficiary.getAbility().blocksIndirectDamage(
                new com.pokemon.abilities.AbilityContext(battle, beneficiary, victim)))
            {
                beneficiary.takeDamage(requested);
                System.out.println("  " + beneficiary.getName() + " sucked up the liquid ooze! (-" + requested + " HP)");
            }
            return;
        }
        int missingHp = beneficiary.getMaxHp() - beneficiary.getCurrentHp();
        if (missingHp <= 0)
        {
            return;
        }
        int actual = Math.min(missingHp, requested);
        if (actual <= 0)
        {
            return;
        }
        beneficiary.restoreHp(actual);
        System.out.println("  " + beneficiary.getName() + " absorbed " + actual + " HP!");
    }
}
