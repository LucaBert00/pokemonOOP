package com.pokemon.effects;

import com.pokemon.abilities.AbilityContext;
import com.pokemon.api.IEffect;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;

/**
 * One-Hit KO. Distinct from Faint to allow ability interactions
 * and show a different message.
 */

public class OHKO implements IEffect
{
    private final ITarget target;

    public OHKO(ITarget target)
    {
        this.target = target;
    }

    @Override
    public void apply(Battle battle)
    {
        Battler t = target.resolve(battle);
        Battler source = t == battle.getAttacker() ? battle.getDefender() : battle.getAttacker();

        if (!battle.canBypassDefenderAbility(source, t)
            && t.getAbility().blocksOhko(new AbilityContext(battle, t, source)))
        {
            battle.clearLastDamage();
            System.out.println("  " + t.getName() + "'s "
                + t.getAbility().getName() + " makes it immune to OHKO moves!");
            return;
        }

        int dmg = t.getCurrentHp();
        t.takeDamage(dmg);
        if (t != battle.getAttacker())
        {
            battle.recordAttackDamage(dmg, MoveCategory.PHYSICAL);
        }
        System.out.println("  It's a One-Hit KO! " + t.getName() + " fainted!");
    }
}
