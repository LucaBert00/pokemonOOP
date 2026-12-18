package com.pokemon.effects;

import com.pokemon.abilities.AbilityHooks;
import com.pokemon.api.IEffect;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.MajorStatus;

/** Applies the badly poisoned (Toxic) status condition to the target. */
public class BadlyPoison implements IEffect {
    private final ITarget target;

    public BadlyPoison(ITarget target) {
        this.target = target;
    }

    @Override
    public void apply(Battle battle) {
        Battler targetBattler = target.resolve(battle);
        Battler source = (targetBattler == battle.getAttacker()) ? battle.getDefender() : battle.getAttacker();
        AbilityHooks.applyMajorStatus(battle, targetBattler, source, MajorStatus.BADLY_POISONED, true);
    }
}
