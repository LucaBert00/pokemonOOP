package com.pokemon.conditions;

import com.pokemon.api.ICondition;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Weather;
import java.util.Objects;

/**
 * Battle-level condition checking weather state.
 * By default inspects {@link Battle#getEffectiveWeather()} so Cloud Nine / Air Lock
 * suppress weather-dependent moves; {@link #raw(Weather)} checks the underlying
 * battlefield weather (for redundant weather-setter guards).
 */
public class HasWeather implements ICondition<Battle>
{
    private final Weather weather;
    private final boolean useEffectiveWeather;

    public HasWeather(Weather weather)
    {
        this(weather, true);
    }

    private HasWeather(Weather weather, boolean useEffectiveWeather)
    {
        this.weather             = Objects.requireNonNull(weather, "weather must not be null");
        this.useEffectiveWeather = useEffectiveWeather;
    }

    /** Checks {@link Battle#getWeather()} regardless of Cloud Nine / Air Lock suppression. */
    public static HasWeather raw(Weather weather)
    {
        return new HasWeather(weather, false);
    }

    @Override
    public boolean check(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        Weather current = useEffectiveWeather ? battle.getEffectiveWeather() : battle.getWeather();
        return current == weather;
    }
}
