package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.MajorStatus;

/** Applies the paralysis status condition to the target. */

public class Paralysis implements IEffect
{
    private final ITarget target;

    public Paralysis(ITarget target)
    {
        this.target = target;
    }

    @Override
    public void apply(Battle battle)
    {
        Battler targetBattler = target.resolve(battle);
        if (targetBattler.isFainted() || targetBattler.hasElement(Element.ELECTRIC))
        {
            return;
        }
        if (!targetBattler.applyMajorStatus(MajorStatus.PARALYZED))
        {
            System.out.println("  " + targetBattler.getName() + " is already affected by a major status!");
            return;
        }
        System.out.println("  " + targetBattler.getName() + " was paralyzed!");
    }
}
