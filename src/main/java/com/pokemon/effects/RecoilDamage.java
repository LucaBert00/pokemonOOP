package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.api.INumber;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import java.util.Objects;

/**
 * Self-inflicted recoil damage (e.g. Double-Edge, Struggle).
 * Never mutates {@code battle.lastDamageDealt} or {@code battle.lastDamageCategory},
 * so opponent move attribution remains intact for Counter / Mirror Coat / Drain.
 */
public class RecoilDamage implements IEffect
{
    private final ITarget target;
    private final INumber amount;

    public RecoilDamage(ITarget target, INumber amount)
    {
        this.target = Objects.requireNonNull(target, "target must not be null");
        this.amount = Objects.requireNonNull(amount, "amount must not be null");
    }

    @Override
    public void apply(Battle battle)
    {
        Battler t = target.resolve(battle);
        if (t.isFainted())
        {
            return;
        }
        if (!"struggle".equals(battle.getCurrentMoveSlug()))
        {
            Battler opp = t == battle.getAttacker() ? battle.getDefender() : battle.getAttacker();
            com.pokemon.abilities.AbilityContext ctx = new com.pokemon.abilities.AbilityContext(battle, t, opp);
            if (t.getAbility().blocksRecoil(ctx) || t.getAbility().blocksIndirectDamage(ctx))
            {
                return;
            }
        }
        double raw = amount.evaluate(battle);
        if (raw <= 0.0)
        {
            return;
        }
        int dmg = (int) Math.max(1, raw);
        t.takeDamage(dmg);
        System.out.printf("  %s was damaged by recoil! (-%d HP)%n", t.getName(), dmg);
    }
}
