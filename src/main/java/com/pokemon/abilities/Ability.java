package com.pokemon.abilities;

import com.pokemon.api.ICondition;
import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;
import com.pokemon.effects.NoEffect;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable declarative hook bundle representing a Pokémon Ability.
 * Delegates entry triggers to {@link IEffect} and passive guards to {@link ICondition}.
 * Unimplemented catalog abilities are represented as Passive Catalog Abilities carrying
 * authentic catalog metadata with {@link NoEffect#INSTANCE} and always-false guards.
 */
public final class Ability
{
    /** Shared always-false passive guard predicate. */
    public static final ICondition<Battle> NEVER = battle -> false;

    public static final Ability NONE = new Ability(
        "none", "None", "", NoEffect.INSTANCE, NEVER, NEVER, false, false);

    private final String             slug;
    private final String             name;
    private final String             shortEffect;
    private final IEffect            onEntry;
    private final ICondition<Battle> blocksOhko;
    private final ICondition<Battle> survivesLethalHit;
    private final boolean            active;
    private final boolean            negatesWeather;

    /** Defaults both passive guards to "never". */
    public Ability(String name, IEffect onEntry)
    {
        this(name, onEntry, NEVER, NEVER);
    }

    public Ability(String name, IEffect onEntry,
                   ICondition<Battle> blocksOhko,
                   ICondition<Battle> survivesLethalHit)
    {
        this(defaultSlug(name), name, "", onEntry, blocksOhko, survivesLethalHit, true, false);
    }

    private Ability(String slug, String name, String shortEffect,
                    IEffect onEntry,
                    ICondition<Battle> blocksOhko,
                    ICondition<Battle> survivesLethalHit,
                    boolean active,
                    boolean negatesWeather)
    {
        this.slug               = requireNonBlank(slug, "slug must not be null or blank");
        this.name               = Objects.requireNonNull(name, "name must not be null");
        this.shortEffect        = shortEffect == null ? "" : shortEffect;
        this.onEntry            = Objects.requireNonNull(onEntry, "onEntry must not be null");
        this.blocksOhko         = Objects.requireNonNull(blocksOhko, "blocksOhko must not be null");
        this.survivesLethalHit  = Objects.requireNonNull(survivesLethalHit, "survivesLethalHit must not be null");
        this.active             = active;
        this.negatesWeather     = negatesWeather;
    }

    /** Creates an Active Ability bound to catalog metadata and declarative battle hooks. */
    public static Ability active(String slug, String displayName, String shortEffect,
                                 IEffect onEntry,
                                 ICondition<Battle> blocksOhko,
                                 ICondition<Battle> survivesLethalHit)
    {
        return new Ability(slug, displayName, shortEffect, onEntry, blocksOhko, survivesLethalHit, true, false);
    }

    /** Creates an Active Ability that negates weather effects (Cloud Nine / Air Lock). */
    public static Ability weatherSuppressing(String slug, String name, String shortEffect)
    {
        return new Ability(slug, name, shortEffect, NoEffect.INSTANCE, NEVER, NEVER, true, true);
    }

    /** Creates a Passive Catalog Ability preserving catalog metadata with no-op hooks. */
    public static Ability passive(String slug, String displayName, String shortEffect)
    {
        return new Ability(slug, displayName, shortEffect, NoEffect.INSTANCE, NEVER, NEVER, false, false);
    }

    public String             getSlug()              { return slug; }
    public String             getName()              { return name; }
    public String             getShortEffect()       { return shortEffect; }
    public IEffect            getOnEntry()           { return onEntry; }
    public ICondition<Battle> getBlocksOhko()        { return blocksOhko; }
    public ICondition<Battle> getSurvivesLethalHit() { return survivesLethalHit; }
    public boolean            isActive()             { return active; }
    public boolean            isPassive()            { return !active; }
    public boolean            negatesWeather()       { return negatesWeather; }

    private static String defaultSlug(String name)
    {
        Objects.requireNonNull(name, "name must not be null");
        String normalized = name.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        normalized = normalized.replaceAll("^-+|-+$", "");
        return normalized.isEmpty() ? "unnamed" : normalized;
    }

    private static String requireNonBlank(String value, String message)
    {
        Objects.requireNonNull(value, message);
        if (value.isBlank())
        {
            throw new IllegalArgumentException(message);
        }
        return value;
    }
}
