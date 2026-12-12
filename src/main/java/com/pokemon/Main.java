package com.pokemon;

import com.pokemon.battle.Battler;
import com.pokemon.battle.Party;
import com.pokemon.data.Catalog;
import com.pokemon.data.PokeApiDiskCache;
import com.pokemon.data.PokeApiSyncService;
import com.pokemon.data.PokemonEntry;
import com.pokemon.data.PokemonLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Entry point. Loads the normalized JSON {@link Catalog} ({@code data/*.json}),
 * lets the player choose 1v1 or 2v2 via {@link RosterSelector}, assigns a
 * seeded opponent team, and runs {@link BattleEngine}.
 *
 * Supports optional CLI flags:
 *   --seed <long>          for deterministic battle runs
 *   --sync-pokeapi         fetches & normalizes PokéAPI v2 resources into JSON snapshots
 */
public class Main
{
    record CliOptions(
        Long seed,
        boolean syncPokeApi,
        Path cacheDir,
        Path outputDir,
        Integer maxSpecies,
        boolean noOverrides
    )
    {
    }

    public static void main(String[] args)
    {
        CliOptions options;
        try
        {
            options = parseArgs(args);
        }
        catch (IllegalArgumentException e)
        {
            System.err.println(e.getMessage());
            return;
        }

        if (options.syncPokeApi())
        {
            runSync(options);
            return;
        }

        Catalog catalog = Catalog.loadFromClasspath();
        if (catalog.getPokemon().size() < 2)
        {
            System.err.println("Not enough Pokémon loaded in catalog!");
            return;
        }

        Random random = (options.seed() != null) ? new Random(options.seed()) : new Random();
        Scanner scanner = new Scanner(System.in);
        RosterSelector selector = new RosterSelector(catalog, System.out);

        printBanner(catalog, options.seed());
        int teamSize = chooseBattleMode(scanner, catalog.getPokemon().size());
        List<PokemonEntry> playerEntries = selector.pickPlayerTeam(scanner, random, teamSize);

        Set<String> playerSlugs = playerEntries.stream()
            .map(PokemonEntry::formSlug)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        List<PokemonEntry> cpuEntries = selector.pickCpuTeam(random, teamSize, playerSlugs);

        List<Battler> playerBattlers = toBattlers(playerEntries, catalog);
        List<Battler> cpuBattlers = toBattlers(cpuEntries, catalog);

        if (teamSize == 1)
        {
            System.out.println("\nYou chose: " + playerBattlers.get(0).getName() + "!");
            System.out.println("Opponent chose: " + cpuBattlers.get(0).getName() + "!");
        }
        else
        {
            System.out.println("\nYour team: " + formatTeam(playerBattlers));
            System.out.println("Opponent's team: " + formatTeam(cpuBattlers));
        }

        new BattleEngine(new Party(playerBattlers), new Party(cpuBattlers), scanner, random).run();
        scanner.close();
    }

    private static List<Battler> toBattlers(List<PokemonEntry> entries, Catalog catalog)
    {
        List<Battler> battlers = new ArrayList<>(entries.size());
        for (PokemonEntry entry : entries)
        {
            battlers.add(PokemonLoader.toBattler(entry, catalog));
        }
        return battlers;
    }

    private static int chooseBattleMode(Scanner scanner, int rosterSize)
    {
        if (rosterSize < 4)
        {
            return 1;
        }
        System.out.println("\nSelect battle mode:");
        System.out.println("  [1] 1v1 Single Battle");
        System.out.println("  [2] 2v2 Party Battle");
        while (true)
        {
            if (!scanner.hasNextLine())
            {
                throw new IllegalStateException("No battle mode input available");
            }
            System.out.print("Mode [1-2]: ");
            try
            {
                int mode = Integer.parseInt(scanner.nextLine().trim());
                if (mode == 1 || mode == 2)
                {
                    return mode;
                }
            }
            catch (NumberFormatException ignored)
            {
                // Re-prompt.
            }
            System.out.println("Invalid choice. Enter 1 or 2.");
        }
    }

    private static String formatTeam(List<Battler> team)
    {
        return team.stream().map(Battler::getName).collect(Collectors.joining(", "));
    }

    private static void printBanner(Catalog catalog, Long seed)
    {
        System.out.println();
        System.out.println("  ╔════════════════════════════════════════════════════╗");
        System.out.println("  ║          REBUILDING POKÉMON WITH OOP               ║");
        System.out.println("  ║        Faithful to the video's DSL architecture    ║");
        System.out.println("  ╚════════════════════════════════════════════════════╝");
        if (seed != null)
        {
            System.out.println("  Seed: " + seed);
        }
        System.out.println("  Loaded " + catalog.getPokemon().size() + " Pokémon, "
            + catalog.getMoves().size() + " moves, "
            + catalog.getAbilities().size() + " abilities.");
    }

    private static void runSync(CliOptions options)
    {
        System.out.println("Syncing PokéAPI v2 catalog (cache: " + options.cacheDir()
            + ", output: " + options.outputDir() + ")...");
        try
        {
            PokeApiSyncService.SyncReport report = new PokeApiSyncService().sync(
                options.cacheDir(),
                options.outputDir(),
                options.maxSpecies(),
                !options.noOverrides()
            );
            System.out.printf(
                "Synced %d species, %d moves (%d playable), and %d abilities into %s%n",
                report.speciesCount(),
                report.moveCount(),
                report.playableMoveCount(),
                report.abilityCount(),
                report.outputDir()
            );
        }
        catch (Exception e)
        {
            System.err.println("PokéAPI sync failed: " + e.getMessage());
        }
    }

    static Long parseSeed(String[] args)
    {
        return parseArgs(args).seed();
    }

    static CliOptions parseArgs(String[] args)
    {
        if (args == null || args.length == 0)
        {
            return new CliOptions(null, false, PokeApiDiskCache.DEFAULT_CACHE_DIR, PokeApiSyncService.DEFAULT_OUTPUT_DIR, null, false);
        }

        Long seed = null;
        boolean syncPokeApi = false;
        Path cacheDir = PokeApiDiskCache.DEFAULT_CACHE_DIR;
        Path outputDir = PokeApiSyncService.DEFAULT_OUTPUT_DIR;
        Integer maxSpecies = null;
        boolean noOverrides = false;

        for (int i = 0; i < args.length; i++)
        {
            String arg = args[i];
            if ("--seed".equals(arg))
            {
                if (i + 1 >= args.length)
                {
                    throw new IllegalArgumentException(usageMessage("Missing value for --seed."));
                }
                seed = parseLong(args[++i], "--seed");
            }
            else if (arg.startsWith("--seed="))
            {
                seed = parseLong(arg.substring("--seed=".length()), "--seed");
            }
            else if ("--sync-pokeapi".equals(arg))
            {
                syncPokeApi = true;
            }
            else if ("--cache-dir".equals(arg))
            {
                if (i + 1 >= args.length)
                {
                    throw new IllegalArgumentException(usageMessage("Missing value for --cache-dir."));
                }
                cacheDir = Path.of(args[++i]);
            }
            else if (arg.startsWith("--cache-dir="))
            {
                cacheDir = Path.of(arg.substring("--cache-dir=".length()));
            }
            else if ("--output-dir".equals(arg))
            {
                if (i + 1 >= args.length)
                {
                    throw new IllegalArgumentException(usageMessage("Missing value for --output-dir."));
                }
                outputDir = Path.of(args[++i]);
            }
            else if (arg.startsWith("--output-dir="))
            {
                outputDir = Path.of(arg.substring("--output-dir=".length()));
            }
            else if ("--max-species".equals(arg))
            {
                if (i + 1 >= args.length)
                {
                    throw new IllegalArgumentException(usageMessage("Missing value for --max-species."));
                }
                maxSpecies = parsePositiveInt(args[++i], "--max-species");
            }
            else if (arg.startsWith("--max-species="))
            {
                maxSpecies = parsePositiveInt(arg.substring("--max-species=".length()), "--max-species");
            }
            else if ("--no-overrides".equals(arg))
            {
                noOverrides = true;
            }
            else
            {
                throw new IllegalArgumentException(usageMessage("Unknown argument: " + arg + "."));
            }
        }

        if (syncPokeApi && seed != null)
        {
            throw new IllegalArgumentException(usageMessage("--seed cannot be combined with --sync-pokeapi."));
        }

        return new CliOptions(seed, syncPokeApi, cacheDir, outputDir, maxSpecies, noOverrides);
    }

    private static String usageMessage(String prefix)
    {
        return prefix + " Usage: java -jar PokemonOOP-1.0-SNAPSHOT.jar [--seed <long> | --sync-pokeapi [--cache-dir <dir>] [--output-dir <dir>] [--max-species <n>] [--no-overrides]]";
    }

    private static long parseLong(String raw, String flag)
    {
        try
        {
            return Long.parseLong(raw);
        }
        catch (NumberFormatException e)
        {
            throw new IllegalArgumentException("Invalid " + flag + " value '" + raw + "': expected a 64-bit integer.");
        }
    }

    private static int parsePositiveInt(String raw, String flag)
    {
        try
        {
            int parsed = Integer.parseInt(raw);
            if (parsed <= 0)
            {
                throw new IllegalArgumentException("Invalid " + flag + " value '" + raw + "': expected a positive integer.");
            }
            return parsed;
        }
        catch (NumberFormatException e)
        {
            throw new IllegalArgumentException("Invalid " + flag + " value '" + raw + "': expected a positive integer.");
        }
    }
}
