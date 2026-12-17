package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Weather;
import java.util.Objects;

/**
 * Sets the active {@link Weather} on the battle (5-turn duration) and prints its announcement.
 * Redundant non-NONE weather fails gracefully without resetting the duration countdown.
 */
public class SetWeather implements IEffect
{
    private final Weather weather;

    public SetWeather(Weather weather)
    {
        this.weather = Objects.requireNonNull(weather, "weather must not be null");
    }

    @Override
    public void apply(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        if (weather != Weather.NONE && battle.getWeather() == weather)
        {
            System.out.println("  But it failed!");
            return;
        }
        battle.setWeather(weather);
        System.out.println("  " + weather.announcement());
    }
}
