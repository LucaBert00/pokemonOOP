package com.pokemon;

import com.pokemon.battle.Element;
import com.pokemon.data.Catalog;
import com.pokemon.data.PokemonEntry;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Scanner;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Scalable CLI team selector supporting 1,000+ cataloged Pokémon via:
 * starter quick-list, National Pokédex number (#dex / dex), name/slug search
 * with disambiguation, paginated browsing, and deterministic random picks.
 */
public final class RosterSelector
{
    public static final int PAGE_SIZE = 20;
    private static final int MAX_SEARCH_RESULTS = 15;

    private static final List<String> STARTER_SLUGS = List.of(
        "pikachu", "charizard", "squirtle", "bulbasaur",
        "gengar", "machop", "pidgeot", "onix",
        "weezing", "alakazam", "lapras", "dewgong",
        "muk", "ninetales", "pinsir", "snorlax"
    );

    private final Catalog catalog;
    private final PrintStream out;
    private final List<PokemonEntry> quickStarters;

    public RosterSelector(Catalog catalog, PrintStream out)
    {
        this.catalog = Objects.requireNonNull(catalog, "catalog must not be null");
        this.out = Objects.requireNonNull(out, "out must not be null");
        this.quickStarters = buildQuickStarters(catalog);
    }

    public List<PokemonEntry> getQuickStarters()
    {
        return quickStarters;
    }

    public List<PokemonEntry> pickPlayerTeam(Scanner scanner, Random rng, int teamSize)
    {
        List<PokemonEntry> team = new ArrayList<>(teamSize);
        Set<String> chosenSlugs = new LinkedHashSet<>();

        for (int slot = 1; slot <= teamSize; slot++)
        {
            String label = teamSize == 1 ? "your Pokémon" : "Pokémon #" + slot;
            PokemonEntry picked = pickPokemon(scanner, rng, chosenSlugs, label);
            team.add(picked);
            chosenSlugs.add(picked.formSlug());
            out.println("  Selected: " + formatEntrySummary(picked));
        }
        return List.copyOf(team);
    }

    public List<PokemonEntry> pickCpuTeam(Random rng, int teamSize, Set<String> excludedFormSlugs)
    {
        List<PokemonEntry> pool = new ArrayList<>();
        for (PokemonEntry entry : catalog.getPokemon())
        {
            if (!excludedFormSlugs.contains(entry.formSlug()))
            {
                pool.add(entry);
            }
        }
        if (pool.size() < teamSize)
        {
            throw new IllegalStateException("Not enough available Pokémon in catalog for CPU team");
        }

        List<PokemonEntry> cpuTeam = new ArrayList<>(teamSize);
        for (int i = 0; i < teamSize; i++)
        {
            int idx = rng.nextInt(pool.size());
            cpuTeam.add(pool.remove(idx));
        }
        return List.copyOf(cpuTeam);
    }

    public PokemonEntry pickPokemon(
        Scanner scanner,
        Random rng,
        Set<String> excludedFormSlugs,
        String promptLabel)
    {
        printQuickStarterMenu(excludedFormSlugs);
        while (true)
        {
            out.print("Pick " + promptLabel
                + " [1-" + quickStarters.size()
                + ", #<dex>, <name>, 'page <n>', or 'random']: ");
            String raw = scanner.nextLine().trim();
            if (raw.isEmpty())
            {
                continue;
            }

            String lower = raw.toLowerCase(Locale.ROOT);

            if (lower.equals("random") || lower.equals("r"))
            {
                PokemonEntry randomPick = pickRandomAvailable(rng, excludedFormSlugs);
                if (randomPick != null)
                {
                    return randomPick;
                }
                out.println("  No remaining Pokémon available.");
                continue;
            }

            if (lower.equals("page") || lower.startsWith("page ") || lower.equals("p") || lower.startsWith("p "))
            {
                int page = parsePageNumber(raw);
                printPage(page, excludedFormSlugs);
                continue;
            }

            if (lower.equals("starters") || lower.equals("s"))
            {
                printQuickStarterMenu(excludedFormSlugs);
                continue;
            }

            Optional<PokemonEntry> resolved = resolveInput(raw, scanner);
            if (resolved.isEmpty())
            {
                continue;
            }

            PokemonEntry candidate = resolved.get();
            if (excludedFormSlugs.contains(candidate.formSlug()))
            {
                out.println("  " + candidate.displayName() + " is already on your team! Pick a different Pokémon.");
                continue;
            }
            return candidate;
        }
    }

    private Optional<PokemonEntry> resolveInput(String raw, Scanner scanner)
    {
        // 1. Explicit National Pokédex number (#150)
        if (raw.startsWith("#"))
        {
            String digits = raw.substring(1).trim();
            try
            {
                int dex = Integer.parseInt(digits);
                Optional<PokemonEntry> byDex = catalog.findPokemonBySpeciesId(dex);
                if (byDex.isEmpty())
                {
                    out.println("  No Pokémon found with Pokédex #" + dex + ".");
                }
                return byDex;
            }
            catch (NumberFormatException e)
            {
                out.println("  Invalid Pokédex number: " + raw);
                return Optional.empty();
            }
        }

        // 2. Plain number: 1..quickStarters.size() -> starter quick-pick; larger -> Pokédex ID
        try
        {
            int num = Integer.parseInt(raw);
            if (num >= 1 && num <= quickStarters.size())
            {
                return Optional.of(quickStarters.get(num - 1));
            }
            Optional<PokemonEntry> byDex = catalog.findPokemonBySpeciesId(num);
            if (byDex.isEmpty())
            {
                out.println("  No Pokémon found for #" + num + ".");
            }
            return byDex;
        }
        catch (NumberFormatException ignored)
        {
            // Continue to name/slug lookup.
        }

        // 3. Exact catalog match (formSlug, speciesSlug, or exact case-insensitive displayName)
        Optional<PokemonEntry> exact = catalog.findPokemon(raw);
        if (exact.isPresent())
        {
            return exact;
        }

        // 4. Case-insensitive substring search across displayName, speciesSlug, and formSlug
        String needle = raw.toLowerCase(Locale.ROOT);
        List<PokemonEntry> matches = catalog.getPokemon().stream()
            .filter(e -> e.displayName().toLowerCase(Locale.ROOT).contains(needle)
                || e.speciesSlug().contains(needle)
                || e.formSlug().contains(needle))
            .sorted(Comparator
                .comparing((PokemonEntry e) -> !e.displayName().toLowerCase(Locale.ROOT).startsWith(needle))
                .thenComparingInt(PokemonEntry::speciesId))
            .toList();

        if (matches.isEmpty())
        {
            out.println("  No Pokémon matched '" + raw + "'. Try a name, #<dex>, 'page 1', or 'random'.");
            return Optional.empty();
        }
        if (matches.size() == 1)
        {
            return Optional.of(matches.get(0));
        }

        int shown = Math.min(matches.size(), MAX_SEARCH_RESULTS);
        out.println("\nMatches for '" + raw + "' (" + matches.size() + " found):");
        for (int i = 0; i < shown; i++)
        {
            out.printf("  [%2d] %s%n", i + 1, formatEntrySummary(matches.get(i)));
        }
        if (matches.size() > shown)
        {
            out.println("  ... and " + (matches.size() - shown) + " more. Refine your search to narrow results.");
        }
        out.print("Pick match [1-" + shown + "] or press Enter to search again: ");
        String choice = scanner.nextLine().trim();
        if (choice.isEmpty())
        {
            return Optional.empty();
        }
        try
        {
            int idx = Integer.parseInt(choice);
            if (idx >= 1 && idx <= shown)
            {
                return Optional.of(matches.get(idx - 1));
            }
        }
        catch (NumberFormatException ignored)
        {
            // Fall through to invalid message.
        }
        out.println("  Invalid selection. Returning to roster prompt.");
        return Optional.empty();
    }

    private PokemonEntry pickRandomAvailable(Random rng, Set<String> excludedFormSlugs)
    {
        List<PokemonEntry> candidates = new ArrayList<>();
        for (PokemonEntry entry : catalog.getPokemon())
        {
            if (!excludedFormSlugs.contains(entry.formSlug()))
            {
                candidates.add(entry);
            }
        }
        if (candidates.isEmpty())
        {
            return null;
        }
        return candidates.get(rng.nextInt(candidates.size()));
    }

    private void printQuickStarterMenu(Set<String> excludedFormSlugs)
    {
        out.println("\n=== Quick-Pick Starters (Catalog: " + catalog.getPokemon().size() + " Pokémon) ===");
        int half = (quickStarters.size() + 1) / 2;
        for (int row = 0; row < half; row++)
        {
            String left = formatQuickSlot(row, excludedFormSlugs);
            int rightIdx = row + half;
            if (rightIdx < quickStarters.size())
            {
                String right = formatQuickSlot(rightIdx, excludedFormSlugs);
                out.printf("  %-36s  %s%n", left, right);
            }
            else
            {
                out.println("  " + left);
            }
        }
        out.println("  Commands: [1-" + quickStarters.size()
            + "] starter | #<dex> | <name/slug> | page <n> | random");
    }

    private String formatQuickSlot(int index, Set<String> excludedFormSlugs)
    {
        PokemonEntry entry = quickStarters.get(index);
        String tag = excludedFormSlugs.contains(entry.formSlug()) ? " [picked]" : "";
        return String.format("[%2d] %-12s (%s)%s%s",
            index + 1,
            entry.displayName(),
            formatTypes(entry.types()),
            formatAbilityTag(entry),
            tag);
    }

    private void printPage(int requestedPage, Set<String> excludedFormSlugs)
    {
        List<PokemonEntry> all = catalog.getPokemon();
        int totalPages = Math.max(1, (all.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(1, Math.min(requestedPage, totalPages));
        int from = (page - 1) * PAGE_SIZE;
        int to = Math.min(all.size(), from + PAGE_SIZE);

        out.println("\n--- Catalog Page " + page + "/" + totalPages
            + " (entries " + (from + 1) + "-" + to + " of " + all.size() + ") ---");
        for (int i = from; i < to; i++)
        {
            PokemonEntry e = all.get(i);
            String tag = excludedFormSlugs.contains(e.formSlug()) ? " [picked]" : "";
            out.println("  " + formatEntrySummary(e) + tag);
        }
    }

    private static int parsePageNumber(String raw)
    {
        String[] parts = raw.split("\\s+");
        if (parts.length >= 2)
        {
            try
            {
                return Integer.parseInt(parts[1]);
            }
            catch (NumberFormatException ignored)
            {
                return 1;
            }
        }
        return 1;
    }

    private String formatEntrySummary(PokemonEntry entry)
    {
        return String.format("#%04d %-16s [%s]%s",
            entry.speciesId(),
            entry.displayName(),
            formatTypes(entry.types()),
            formatAbilityTag(entry));
    }

    private String formatAbilityTag(PokemonEntry entry)
    {
        if (entry.abilitySlug() == null || entry.abilitySlug().isBlank())
        {
            return "";
        }
        String name = catalog.findAbility(entry.abilitySlug())
            .map(com.pokemon.data.AbilityEntry::displayName)
            .orElse(entry.abilitySlug());
        return " [" + name + "]";
    }

    private static String formatTypes(List<Element> types)
    {
        return types.stream().map(Enum::name).collect(Collectors.joining("/"));
    }

    private static List<PokemonEntry> buildQuickStarters(Catalog catalog)
    {
        List<PokemonEntry> starters = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String slug : STARTER_SLUGS)
        {
            catalog.findPokemonByFormSlug(slug).ifPresent(e ->
            {
                if (seen.add(e.formSlug()))
                {
                    starters.add(e);
                }
            });
        }
        if (starters.isEmpty())
        {
            int limit = Math.min(16, catalog.getPokemon().size());
            starters.addAll(catalog.getPokemon().subList(0, limit));
        }
        return List.copyOf(starters);
    }
}
