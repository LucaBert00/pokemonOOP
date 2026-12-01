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

/**
 * Central registry mapping CSV ability keys to declarative {@link Ability} instances.
 */
public class AbilityRegistry
{
    private static final Map<String, Ability> registry = new HashMap<>();

    static
    {
        registry.put("Sturdy", new Ability(
            "Sturdy",
            new NoEffect(),
            battle -> true,
            battle -> true));

        registry.put("Intimidate", new Ability(
            "Intimidate",
            new AttackStatChange(new Defender(), new Exactly(-15))));

        registry.put("Drizzle", new Ability(
            "Drizzle",
            new ConditionalEffect(
                new Not<>(new HasWeather(Weather.RAIN)),
                new SetWeather(Weather.RAIN))));
    }

    public static Ability get(String key)
    {
        Ability ability = registry.get(key);
        if (ability == null)
        {
            throw new IllegalArgumentException("Unknown ability: " + key);
        }
        return ability;
    }
}
