package com.pokemon.effects;

import com.pokemon.abilities.AbilityContext;
import com.pokemon.api.IEffect;
import com.pokemon.api.INumber;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import java.util.Objects;

/**
 * Inflicts an exact amount of HP damage, bypassing the formula.
 * Ignores type matchups and stats.
 */

public class DirectDamage implements IEffect
{
    private final ITarget target;
    private final INumber amount;
    private final MoveCategory category;

    public DirectDamage(ITarget target, INumber amount)
    {
        this(target, amount, MoveCategory.STATUS);
    }

    public DirectDamage(ITarget target, INumber amount, MoveCategory category)
    {
        this.target = target;
        this.amount = amount;
        this.category = Objects.requireNonNull(category, "category must not be null");
    }

    @Override
    public void apply(Battle battle)
    {
        Battler t = target.resolve(battle);
        Battler source = t == battle.getAttacker() ? battle.getDefender() : battle.getAttacker();
        int dmg   = (int) Math.max(1, amount.evaluate(battle));
        boolean endured = false;

        if (t.getCurrentHp() == t.getMaxHp()
            && dmg >= t.getCurrentHp()
            && !battle.canBypassDefenderAbility(source, t)
            && t.getAbility().survivesLethalHit(new AbilityContext(battle, t, source)))
        {
            dmg = t.getMaxHp() - 1;
            endured = true;
        }

        t.takeDamage(dmg);
        if (t != battle.getAttacker())
        {
            battle.recordAttackDamage(dmg, category);
        }
        System.out.printf("  %s took %d direct damage!%n", t.getName(), dmg);

        if (endured)
        {
            System.out.println("  " + t.getName() + " endured the hit!");
        }
    }
}
