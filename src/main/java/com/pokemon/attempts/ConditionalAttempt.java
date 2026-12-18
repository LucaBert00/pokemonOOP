package com.pokemon.attempts;

import com.pokemon.api.IAttempt;
import com.pokemon.api.ICondition;
import com.pokemon.battle.Battle;
import java.util.Objects;

/**
 * Branching {@link IAttempt} combinator.
 * Selects {@code whenTrue} or {@code whenFalse} dynamically from {@link Battle} state
 * (e.g. Solar Beam firing immediately in SUN vs. queuing a Turn-2 Charge release).
 */
public class ConditionalAttempt implements IAttempt
{
    private final ICondition<Battle> condition;
    private final IAttempt           whenTrue;
    private final IAttempt           whenFalse;

    public ConditionalAttempt(ICondition<Battle> condition, IAttempt whenTrue, IAttempt whenFalse)
    {
        this.condition = Objects.requireNonNull(condition, "condition must not be null");
        this.whenTrue  = Objects.requireNonNull(whenTrue,  "whenTrue must not be null");
        this.whenFalse = Objects.requireNonNull(whenFalse, "whenFalse must not be null");
    }

    @Override
    public void execute(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        if (condition.check(battle))
        {
            whenTrue.execute(battle);
        }
        else
        {
            whenFalse.execute(battle);
        }
    }
}
