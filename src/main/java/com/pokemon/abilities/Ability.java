package com.pokemon.abilities;

import com.pokemon.api.ICondition;
import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;
import com.pokemon.effects.NoEffect;
import java.util.Objects;

/**
 * Immutable declarative hook bundle representing a Pokémon Ability.
 * Delegates entry triggers to {@link IEffect} and passive guards to {@link ICondition}.
 */
public final class Ability
{
    public static final Ability NONE = new Ability("None", new NoEffect());

    private final String             name;
    private final IEffect            onEntry;
    private final ICondition<Battle> blocksOhko;
    private final ICondition<Battle> survivesLethalHit;

    /** Defaults both passive guards to "never". */
    public Ability(String name, IEffect onEntry)
    {
        this(name, onEntry, battle -> false, battle -> false);
    }

    public Ability(String name, IEffect onEntry,
                   ICondition<Battle> blocksOhko,
                   ICondition<Battle> survivesLethalHit)
    {
        this.name              = Objects.requireNonNull(name, "name must not be null");
        this.onEntry           = Objects.requireNonNull(onEntry, "onEntry must not be null");
        this.blocksOhko        = Objects.requireNonNull(blocksOhko, "blocksOhko must not be null");
        this.survivesLethalHit = Objects.requireNonNull(survivesLethalHit, "survivesLethalHit must not be null");
    }

    public String             getName()              { return name; }
    public IEffect            getOnEntry()           { return onEntry; }
    public ICondition<Battle> getBlocksOhko()        { return blocksOhko; }
    public ICondition<Battle> getSurvivesLethalHit() { return survivesLethalHit; }
}
