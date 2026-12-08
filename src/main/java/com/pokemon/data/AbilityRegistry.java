package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.battle.Weather;
import com.pokemon.conditions.HasWeather;
import com.pokemon.conditions.Not;
import com.pokemon.effects.AttackStatChange;
import com.pokemon.effects.ConditionalEffect;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.SetWeather;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Defender;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Central registry mapping canonical kebab-case ability slugs to declarative
 * Active {@link Ability} instances, with Passive Ability fallback for unhooked catalog entries.
 */
public class AbilityRegistry
{
    private static final Map<String, Ability> registry = new HashMap<>();

    static
    {
        registry.put("sturdy", new Ability(
            "Sturdy",
            new NoEffect(),
            battle -> true,
            battle -> true));

        registry.put("intimidate", new Ability(
            "Intimidate",
            new AttackStatChange(new Defender(), new Exactly(-15))));

        registry.put("drizzle", new Ability(
            "Drizzle",
            new ConditionalEffect(
                new Not<>(new HasWeather(Weather.RAIN)),
                new SetWeather(Weather.RAIN))));
    }

    /** Returns an unmodifiable snapshot of all registered Active Ability slugs. */
    public static Set<String> keys()
    {
        return Set.copyOf(registry.keySet());
    }

    /** Returns {@code true} if {@code slug} has active battle hooks registered. */
    public static boolean isActive(String slug)
    {
        return slug != null && registry.containsKey(slug);
    }

    /**
     * Returns the Active {@link Ability} registered under {@code key}.
     *
     * @throws IllegalArgumentException if {@code key} is not registered
     */
    public static Ability get(String key)
    {
        Ability ability = registry.get(key);
        if (ability == null)
        {
            throw new IllegalArgumentException("Unknown ability: " + key);
        }
        return ability;
    }

    /**
     * Resolves a cataloged ability slug to its registered Active {@link Ability},
     * or falls back to a named Passive Ability ({@code new Ability(displayName, new NoEffect())}).
     */
    public static Ability resolve(String slug, String displayName)
    {
        Objects.requireNonNull(slug, "slug must not be null");
        Objects.requireNonNull(displayName, "displayName must not be null");
        Ability active = registry.get(slug);
        if (active != null)
        {
            return active;
        }
        return new Ability(displayName, new NoEffect());
    }
}
