package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.api.ICondition;
import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Weather;
import com.pokemon.conditions.HasWeather;
import com.pokemon.conditions.Not;
import com.pokemon.effects.AttackStatChange;
import com.pokemon.effects.ConditionalEffect;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.SetWeather;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Defender;
import java.io.Reader;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Central registry loading the normalized JSON ability catalog ({@code data/abilities.json}),
 * binding declarative hook bundles for Active Abilities, and representing all other catalog
 * abilities as non-null Passive Catalog {@link Ability} instances.
 */
public class AbilityRegistry
{
    private record HookBundle(
        IEffect onEntry,
        ICondition<Battle> blocksOhko,
        ICondition<Battle> survivesLethalHit
    )
    {
        private HookBundle(IEffect onEntry)
        {
            this(onEntry, Ability.NEVER, Ability.NEVER);
        }
    }

    private static final Map<String, HookBundle> ACTIVE_HOOKS = createActiveHooks();
    private static final Map<String, Ability>    REGISTRY     = loadCatalog(Catalog.loadAbilitiesFromClasspath());

    private static Map<String, HookBundle> createActiveHooks()
    {
        Map<String, HookBundle> hooks = new LinkedHashMap<>();

        hooks.put("sturdy", new HookBundle(
            NoEffect.INSTANCE,
            battle -> true,
            battle -> true));

        hooks.put("intimidate", new HookBundle(
            new AttackStatChange(new Defender(), new Exactly(-15))));

        hooks.put("drizzle", new HookBundle(
            new ConditionalEffect(
                new Not<>(new HasWeather(Weather.RAIN)),
                new SetWeather(Weather.RAIN))));

        return Collections.unmodifiableMap(hooks);
    }

    /**
     * Binds all entries from a normalized {@code abilities.json} catalog into an
     * unmodifiable slug-keyed map of Active and Passive Catalog {@link Ability} instances.
     */
    public static Map<String, Ability> loadCatalog(List<AbilityEntry> entries)
    {
        Objects.requireNonNull(entries, "entries must not be null");
        Map<String, Ability> loaded = new LinkedHashMap<>();
        for (AbilityEntry entry : entries)
        {
            Objects.requireNonNull(entry, "ability entry must not be null");
            Ability ability = bind(entry);
            if (loaded.put(entry.slug(), ability) != null)
            {
                throw new IllegalArgumentException("Duplicate ability slug: " + entry.slug());
            }
        }
        return Collections.unmodifiableMap(loaded);
    }

    /** Parses an {@code abilities.json} reader and binds every entry to an {@link Ability}. */
    public static Map<String, Ability> loadCatalog(Reader abilitiesReader)
    {
        return loadCatalog(Catalog.loadAbilities(abilitiesReader));
    }

    /** Returns an unmodifiable set of all cataloged ability slugs loaded from {@code abilities.json}. */
    public static Set<String> keys()
    {
        return Set.copyOf(REGISTRY.keySet());
    }

    /** Returns an unmodifiable set of slugs that have active declarative battle hooks. */
    public static Set<String> activeKeys()
    {
        return Set.copyOf(ACTIVE_HOOKS.keySet());
    }

    /** Returns {@code true} if {@code slug} has active battle hooks registered. */
    public static boolean isActive(String slug)
    {
        return slug != null && ACTIVE_HOOKS.containsKey(slug);
    }

    /**
     * Returns the {@link Ability} registered under {@code key} from the loaded JSON catalog
     * (either an Active Ability with hooks or a Passive Catalog Ability).
     *
     * @throws IllegalArgumentException if {@code key} is not in the loaded catalog
     */
    public static Ability get(String key)
    {
        Ability ability = key == null ? null : REGISTRY.get(key);
        if (ability == null)
        {
            throw new IllegalArgumentException("Unknown ability: " + key);
        }
        return ability;
    }

    /**
     * Resolves a catalog {@link AbilityEntry} to its Active hook bundle if implemented,
     * or a Passive Catalog {@link Ability} carrying its full metadata otherwise.
     */
    public static Ability resolve(AbilityEntry entry)
    {
        Objects.requireNonNull(entry, "entry must not be null");
        return bind(entry);
    }

    /**
     * Resolves an ability slug to its loaded catalog {@link Ability} (Active or Passive),
     * falling back to a Passive {@link Ability} with {@code displayName} for synthetic
     * entries not present in the bundled snapshot.
     */
    public static Ability resolve(String slug, String displayName)
    {
        Objects.requireNonNull(slug, "slug must not be null");
        Objects.requireNonNull(displayName, "displayName must not be null");
        Ability registered = REGISTRY.get(slug);
        if (registered != null && registered.getName().equals(displayName))
        {
            return registered;
        }
        HookBundle hooks = ACTIVE_HOOKS.get(slug);
        if (hooks != null)
        {
            return Ability.active(slug, displayName, "", hooks.onEntry(), hooks.blocksOhko(), hooks.survivesLethalHit());
        }
        return Ability.passive(slug, displayName, "");
    }

    private static Ability bind(AbilityEntry entry)
    {
        String normalizedShortEffect = entry.shortEffect() == null ? "" : entry.shortEffect();
        if (REGISTRY != null)
        {
            Ability registered = REGISTRY.get(entry.slug());
            if (registered != null
                && registered.getName().equals(entry.displayName())
                && registered.getShortEffect().equals(normalizedShortEffect))
            {
                return registered;
            }
        }
        HookBundle hooks = ACTIVE_HOOKS.get(entry.slug());
        if (hooks != null)
        {
            return Ability.active(
                entry.slug(),
                entry.displayName(),
                normalizedShortEffect,
                hooks.onEntry(),
                hooks.blocksOhko(),
                hooks.survivesLethalHit());
        }
        return Ability.passive(entry.slug(), entry.displayName(), normalizedShortEffect);
    }
}
