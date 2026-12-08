package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Loads Battlers from catalog entries (and, until CSV retirement, the legacy CSV resource).
 */
public class PokemonLoader
{
    public static final int DEFAULT_LEVEL = 50;

    public static List<Battler> loadAll()
    {
        List<Battler> roster = new ArrayList<>();
        InputStream resource = PokemonLoader.class.getClassLoader().getResourceAsStream("pokemon.csv");

        if (resource == null)
        {
            System.err.println("[PokemonLoader] pokemon.csv not found in resources!");
            return roster;
        }

        try (BufferedReader br = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8)))
        {
            String line;

            while ((line = br.readLine()) != null)
            {
                line = line.trim();

                if (line.isEmpty() || line.startsWith("#"))
                {
                    continue;
                }

                String[] parts = line.split(",");

                if (parts.length < 14)
                {
                    System.err.println("[PokemonLoader] Skipping malformed line: " + line);
                    continue;
                }

                Battler b = parseRow(parts);

                if (b != null)
                {
                    roster.add(b);
                }
            }
        }
        catch (IOException e)
        {
            System.err.println("[PokemonLoader] Error reading pokemon.csv: " + e.getMessage());
        }
        return roster;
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

    public static Battler parseRow(String[] p)
    {
        try
        {
            String name     = p[0].trim();
            List<Element> elements = new ArrayList<>();
            elements.add(Element.valueOf(p[1].trim().toUpperCase()));

            if (!p[2].trim().equals("-"))
            {
                elements.add(Element.valueOf(p[2].trim().toUpperCase()));
            }

            int baseHp      = Integer.parseInt(p[3].trim());
            int level       = Integer.parseInt(p[4].trim());
            int baseAttack  = Integer.parseInt(p[5].trim());
            int baseDefense = Integer.parseInt(p[6].trim());
            int baseSpAttack  = Integer.parseInt(p[7].trim());
            int baseSpDefense = Integer.parseInt(p[8].trim());
            int baseSpeed   = Integer.parseInt(p[9].trim());

            int maxHp     = scaleHp(baseHp, level);
            int attack    = scaleStat(baseAttack, level);
            int defense   = scaleStat(baseDefense, level);
            int spAttack  = scaleStat(baseSpAttack, level);
            int spDefense = scaleStat(baseSpDefense, level);
            int speed     = scaleStat(baseSpeed, level);

            List<IMove> moves = new ArrayList<>();

            for (int i = 10; i < Math.min(p.length, 14); i++)
            {
                String key = p[i].trim();

                if (!key.isEmpty())
                {
                    moves.add(MoveRegistry.get(key));
                }
            }

            Ability ability = Ability.NONE;
            if (p.length >= 15)
            {
                String abilityToken = p[14].trim();
                if (!abilityToken.isEmpty() && !abilityToken.equals("-"))
                {
                    ability = AbilityRegistry.get(abilityToken);
                }
            }

            return new Battler(name, elements, maxHp, level, attack, defense,
                               spAttack, spDefense, speed, moves, ability);
        }
        catch (Exception e)
        {
            System.err.println("[PokemonLoader] Parse error: " + e.getMessage());
            return null;
        }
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
