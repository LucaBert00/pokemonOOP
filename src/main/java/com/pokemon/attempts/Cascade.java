package com.pokemon.attempts;

import com.pokemon.api.IAttempt;
import com.pokemon.battle.Battle;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * Sequential chain of attempts. Stops immediately if any attempt misses
 * or if the defender faints.
 * Each attempt has its own accuracy roll, animation, and effect.
 * Supports both fixed attempt lists and step-indexed escalating factories.
 * Does NOT print "Hit X times" — that's Combo's job.
 *
 * Example: Triple Kick — 10/20/30 damage, 90% each, stops on first miss.
 */
public class Cascade implements IAttempt
{
    private final int                   maxHits;
    private final IntFunction<IAttempt> stepFactory;

    public Cascade(IAttempt... attempts)
    {
        this(Arrays.asList(attempts));
    }

    public Cascade(List<IAttempt> attempts)
    {
        List<IAttempt> copy = List.copyOf(Objects.requireNonNull(attempts, "attempts must not be null"));
        this.maxHits     = copy.size();
        this.stepFactory = copy::get;
    }

    public Cascade(int maxHits, IntFunction<IAttempt> stepFactory)
    {
        if (maxHits < 0)
        {
            throw new IllegalArgumentException("maxHits must be >= 0, got " + maxHits);
        }
        this.maxHits     = maxHits;
        this.stepFactory = Objects.requireNonNull(stepFactory, "stepFactory must not be null");
    }

    @Override
    public void execute(Battle battle)
    {
        for (int i = 0; i < maxHits; i++)
        {
            if (battle.getDefender().isFainted())
            {
                return;
            }
            IAttempt attempt = Objects.requireNonNull(stepFactory.apply(i), "stepFactory must not return null");
            attempt.execute(battle);
            if (!battle.isLastAttemptHit())
            {
                return; // Chain broken — stop here
            }
        }
    }
}
