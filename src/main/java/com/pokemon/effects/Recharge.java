package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;
import java.util.Objects;

/**
 * Turn-2 mandatory recharge effect for Recharge moves (Hyper Beam, Giga Impact).
 */
public class Recharge implements IEffect
{
    public static final Recharge INSTANCE = new Recharge();

    public Recharge() { }

    @Override
    public void apply(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        System.out.println("  " + battle.getAttacker().getName() + " must recharge!");
    }
}
