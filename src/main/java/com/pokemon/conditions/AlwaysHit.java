package com.pokemon.conditions;

import com.pokemon.api.ICondition;
import com.pokemon.battle.Battle;

/**
 * Null-Object accuracy condition for guaranteed-hit moves ({@code accuracy == null}),
 * bypassing Accuracy/Evasion stage checks and consuming no RNG.
 */
public final class AlwaysHit implements ICondition<Battle>
{
    public static final AlwaysHit INSTANCE = new AlwaysHit();

    private AlwaysHit()
    {
    }

    @Override
    public boolean check(Battle battle)
    {
        return true;
    }
}
