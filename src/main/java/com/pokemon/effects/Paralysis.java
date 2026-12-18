package com.pokemon.effects;

import com.pokemon.abilities.AbilityHooks;
import com.pokemon.api.IEffect;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.MajorStatus;

/** Applies the paralysis status condition to the target. */
public class Paralysis implements IEffect {
    private final ITarget target;

    public Paralysis(ITarget target) {
        this.target = target;
    }

    @Override
    public void apply(Battle battle) {
        Battler targetBattler = target.resolve(battle);
        Battler source = (targetBattler == battle.getAttacker()) ? battle.getDefender() : battle.getAttacker();
        AbilityHooks.applyMajorStatus(battle, targetBattler, source, MajorStatus.PARALYZED, true);
    }
}
