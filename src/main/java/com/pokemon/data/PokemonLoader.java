package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.battle.Battler;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Loads Level-50 {@link Battler} instances from the normalized JSON {@link Catalog}.
 */
public class PokemonLoader
{
    public static final int DEFAULT_LEVEL = 50;

    /** Loads the full roster from the bundled classpath JSON Snapshot. */
    public static List<Battler> loadAll()
    {
        return loadAll(Catalog.loadFromClasspath());
    }

    /** Loads every Pokémon Form from the given {@link Catalog}. */
    public static List<Battler> loadAll(Catalog catalog)
    {
        Objects.requireNonNull(catalog, "catalog must not be null");
        Map<String, CompiledMove> catalogMoves     = MoveRegistry.loadCatalog(catalog.getMoves());
        Map<String, Ability>      catalogAbilities = AbilityRegistry.loadCatalog(catalog.getAbilities());
        List<Battler> roster = new ArrayList<>(catalog.getPokemon().size());
        for (PokemonEntry entry : catalog.getPokemon())
        {
            roster.add(toBattler(
                entry,
                catalog,
                slug -> {
                    CompiledMove compiled = catalogMoves.get(slug);
                    return compiled != null ? compiled.move() : MoveRegistry.get(slug);
                },
                (slug, displayName) -> catalogAbilities.getOrDefault(
                    slug, AbilityRegistry.resolve(slug, displayName))));
        }
        return roster;
    }

    /** Converts a normalized {@link PokemonEntry} into a Level-50 {@link Battler} using default registries. */
    public static Battler toBattler(PokemonEntry entry, Catalog catalog)
    {
        return toBattler(entry, catalog, MoveRegistry::get, AbilityRegistry::resolve);
    }

    /** Converts a normalized {@link PokemonEntry} into a Level-50 {@link Battler} using authentic catalog PP. */
    public static Battler toBattler(
        PokemonEntry entry,
        Catalog catalog,
        Function<String, IMove> moveResolver,
        BiFunction<String, String, Ability> abilityResolver)
    {
        Objects.requireNonNull(entry, "entry must not be null");
        Objects.requireNonNull(catalog, "catalog must not be null");
        Objects.requireNonNull(moveResolver, "moveResolver must not be null");
        Objects.requireNonNull(abilityResolver, "abilityResolver must not be null");

        BaseStats stats = entry.baseStats();
        int maxHp     = scaleHp(stats.hp(), DEFAULT_LEVEL);
        int attack    = scaleStat(stats.attack(), DEFAULT_LEVEL);
        int defense   = scaleStat(stats.defense(), DEFAULT_LEVEL);
        int spAttack  = scaleStat(stats.spAttack(), DEFAULT_LEVEL);
        int spDefense = scaleStat(stats.spDefense(), DEFAULT_LEVEL);
        int speed     = scaleStat(stats.speed(), DEFAULT_LEVEL);

        List<IMove> moves = new ArrayList<>(entry.moves().size());
        List<Integer> maxPp = new ArrayList<>(entry.moves().size());
        for (String moveSlug : entry.moves())
        {
            MoveEntry moveEntry = catalog.findMove(moveSlug)
                .orElseThrow(() -> new IllegalArgumentException("Unknown move in catalog: " + moveSlug));
            moves.add(moveResolver.apply(moveSlug));
            maxPp.add(moveEntry.pp());
        }

        Ability ability = Ability.NONE;
        if (entry.abilitySlug() != null && !entry.abilitySlug().isBlank())
        {
            AbilityEntry abilityEntry = catalog.findAbility(entry.abilitySlug())
                .orElseThrow(() -> new IllegalArgumentException(
                    "Unknown ability in catalog: " + entry.abilitySlug()));
            ability = abilityResolver.apply(abilityEntry.slug(), abilityEntry.displayName());
        }

        return new Battler(
            entry.displayName(),
            entry.types(),
            maxHp,
            DEFAULT_LEVEL,
            attack,
            defense,
            spAttack,
            spDefense,
            speed,
            moves,
            maxPp,
            ability
        );
    }

    static int scaleHp(int baseHp, int level)
    {
        return (2 * baseHp * level) / 100 + level + 10;
    }

    static int scaleStat(int baseStat, int level)
    {
        return (2 * baseStat * level) / 100 + 5;
    }
}
