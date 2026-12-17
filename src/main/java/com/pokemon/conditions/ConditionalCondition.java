package com.pokemon.conditions;

import com.pokemon.api.ICondition;
import java.util.Objects;

/**
 * Composite condition that delegates to {@code whenTrue} when {@code predicate}
 * holds, and to {@code whenFalse} otherwise.
 * Mirrors {@link com.pokemon.effects.ConditionalEffect} and
 * {@link com.pokemon.numbers.ConditionalNumber}.
 */
public class ConditionalCondition<T> implements ICondition<T>
{
    private final ICondition<T> predicate;
    private final ICondition<T> whenTrue;
    private final ICondition<T> whenFalse;

    public ConditionalCondition(
        ICondition<T> predicate,
        ICondition<T> whenTrue,
        ICondition<T> whenFalse)
    {
        this.predicate = Objects.requireNonNull(predicate, "predicate must not be null");
        this.whenTrue  = Objects.requireNonNull(whenTrue,  "whenTrue must not be null");
        this.whenFalse = Objects.requireNonNull(whenFalse, "whenFalse must not be null");
    }

    /** Resolves nested conditional branches to the leaf condition active for {@code context}. */
    public ICondition<T> resolve(T context)
    {
        ICondition<T> branch = predicate.check(context) ? whenTrue : whenFalse;
        if (branch instanceof ConditionalCondition<T> nested)
        {
            return nested.resolve(context);
        }
        return branch;
    }

    @Override
    public boolean check(T context)
    {
        return resolve(context).check(context);
    }
}
