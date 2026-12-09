package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;

/**
 * Null Object Pattern — does nothing.
 * Used as the default for optional effect slots (onMiss, after) and Passive Abilities
 * to eliminate null checks throughout the system.
 */
public class NoEffect implements IEffect
{
    /** Shared stateless singleton instance for zero-allocation no-op slots. */
    public static final NoEffect INSTANCE = new NoEffect();

    @Override
    public void apply(Battle battle)
    {
        /* intentionally empty */
    }
}
