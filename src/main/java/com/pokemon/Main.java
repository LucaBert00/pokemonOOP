package com.pokemon;

import com.pokemon.battle.Battler;
import com.pokemon.battle.Party;
import com.pokemon.data.PokeApiDiskCache;
import com.pokemon.data.PokeApiSyncService;
import com.pokemon.data.PokemonLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import java.util.stream.Collectors;

/**
 * Entry point. Loads the Pokémon roster from the JSON catalog (data/pokemon.json),
 * lets the player choose 1v1 or 2v2, pick their team, assigns a random
 * opponent team, then starts the battle engine.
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

        Random random = (options.seed() != null) ? new Random(options.seed()) : new Random();

        Scanner scanner = new Scanner(System.in);
        List<Battler> roster = PokemonLoader.loadAll();
        if (roster.isEmpty())
        {
            System.out.println("No Pokémon found! Check data/pokemon.json in resources.");
            return;
        }

        printBanner();
        int partySize = promptPartySize(scanner);
        List<Battler> playerTeam = pickPlayerTeam(scanner, roster, partySize);
        List<Battler> cpuTeam    = pickCpuTeam(roster, playerTeam, partySize, random);

        String cpuNames = cpuTeam.stream().map(Battler::getName).collect(Collectors.joining(" & "));
        System.out.println("\n  The CPU chose: " + cpuNames + "!");
        for (Battler battler : cpuTeam)
        {
            System.out.println("  " + battler);
        }

        new BattleEngine(new Party(playerTeam), new Party(cpuTeam), scanner, random).run();
        scanner.close();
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

    // ── Party size selection ──
    private static int promptPartySize(Scanner scanner)
    {
        System.out.println("\n  Choose battle mode:");
        System.out.println("    [1] 1v1");
        System.out.println("    [2] 2v2");
        System.out.print("\n  > ");

        while (true)
        {
            if (!scanner.hasNextLine())
            {
                throw new IllegalStateException("No battle mode input available");
            }
            try
            {
                int choice = Integer.parseInt(scanner.nextLine().trim());
                if (choice == 1 || choice == 2)
                {
                    return choice;
                }
            }
            catch (NumberFormatException ignored)
            {
                // Nothing
            }
            System.out.print("  Enter 1 or 2: ");
        }
    }

    // ── Player selection ──
    private static List<Battler> pickPlayerTeam(Scanner scanner, List<Battler> roster, int partySize)
    {
        List<Battler> team = new ArrayList<>();
        for (int slot = 1; slot <= partySize; slot++)
        {
            List<Battler> candidates = roster.stream()
                    .filter(b -> !team.contains(b))
                    .collect(Collectors.toList());
            String header = partySize == 1
                    ? "Choose your Pokémon:"
                    : "Choose Pokémon " + slot + " of " + partySize + ":";
            team.add(pickPokemon(scanner, candidates, header));
        }
        return team;
    }

    private static Battler pickPokemon(Scanner scanner, List<Battler> candidates, String header)
    {
        System.out.println("\n  " + header);
        for (int i = 0; i < candidates.size(); i++)
        {
            System.out.printf("    [%d] %s%n", i + 1, candidates.get(i));
        }
        System.out.print("\n  > ");
        while (true)
        {
            try
            {
                int choice = Integer.parseInt(scanner.nextLine().trim());
                if (choice >= 1 && choice <= candidates.size())
                {
                    Battler pick = candidates.get(choice - 1);
                    System.out.println("\n  You chose: " + pick.getName() + "!");
                    return pick;
                }
            }
            catch (NumberFormatException ignored)
            {
            }
            System.out.print("  Enter 1-" + candidates.size() + ": ");
        }
    }

    // ── CPU selection (random, distinct from the player's team) ──
    private static List<Battler> pickCpuTeam(List<Battler> roster, List<Battler> playerTeam,
                                             int partySize, Random random)
    {
        List<Battler> candidates = roster.stream()
                .filter(b -> !playerTeam.contains(b))
                .collect(Collectors.toList());

        List<Battler> team = new ArrayList<>();
        for (int i = 0; i < partySize; i++)
        {
            team.add(candidates.remove(random.nextInt(candidates.size())));
        }
        return team;
    }

    // ── Banner ──
    private static void printBanner()
    {
        System.out.println();
        System.out.println("  ╔════════════════════════════════════════════════════╗");
        System.out.println("  ║          REBUILDING POKÉMON WITH OOP               ║");
        System.out.println("  ║        Faithful to the video's DSL architecture    ║");
        System.out.println("  ╚════════════════════════════════════════════════════╝");
    }
}
