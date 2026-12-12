package com.pokemon;

import com.pokemon.data.Catalog;
import com.pokemon.data.PokemonEntry;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Scalable CLI RosterSelector across 1,000+ Pokémon")
class RosterSelectorTest
{
    private static final Catalog CATALOG = Catalog.loadFromClasspath();

    private static SelectionResult runPick(String input, long seed, Set<String> excluded)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream ps = new PrintStream(out, true, StandardCharsets.UTF_8);
        Scanner scanner = new Scanner(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        );
        RosterSelector selector = new RosterSelector(CATALOG, ps);
        PokemonEntry picked = selector.pickPokemon(scanner, new Random(seed), excluded, "your Pokémon");
        return new SelectionResult(picked, out.toString(StandardCharsets.UTF_8));
    }

    private record SelectionResult(PokemonEntry entry, String output) { }

    @Test
    @DisplayName("Quick-pick starter [1] selects Pikachu without dumping the full 1,000+ line catalog")
    void quickPickStarterSelectsPikachuWithCompactOutput()
    {
        SelectionResult res = runPick("1\n", 42L, Set.of());

        assertEquals("pikachu", res.entry().formSlug());
        assertTrue(res.output().contains("Pikachu"));
        long lineCount = res.output().lines().count();
        assertTrue(lineCount < 45,
            "Prompt must stay compact (< 45 lines), got " + lineCount + " lines");
    }

    @Test
    @DisplayName("Selects any Pokémon by National Pokédex number (#150 or 386)")
    void selectsByPokedexNumberWithOrWithoutHashPrefix()
    {
        SelectionResult byHash = runPick("#150\n", 42L, Set.of());
        assertEquals(150, byHash.entry().speciesId());
        assertEquals("mewtwo", byHash.entry().formSlug());

        SelectionResult byBareDex = runPick("386\n", 42L, Set.of());
        assertEquals(386, byBareDex.entry().speciesId());
        assertEquals("deoxys-normal", byBareDex.entry().formSlug());
    }

    @Test
    @DisplayName("Selects Pokémon by exact name/slug and disambiguates partial search matches")
    void selectsByExactNameOrPartialSearchDisambiguation()
    {
        SelectionResult exact = runPick("mr-mime\n", 42L, Set.of());
        assertEquals(122, exact.entry().speciesId());

        // "bulba" uniquely matches Bulbasaur
        SelectionResult uniqueSubstring = runPick("bulba\n", 42L, Set.of());
        assertEquals("bulbasaur", uniqueSubstring.entry().formSlug());

        // Exact match ("mew") resolves directly without disambiguation prompt
        SelectionResult exactMew = runPick("mew\n", 42L, Set.of());
        assertEquals("mew", exactMew.entry().formSlug());

        // "nido" is a non-exact prefix matching Nidoran/Nidorina/Nidoqueen/... -> disambiguates
        SelectionResult multi = runPick("nido\n3\n", 42L, Set.of());
        assertEquals("nidoqueen", multi.entry().formSlug());
        assertTrue(multi.output().contains("Nidorina"));
        assertTrue(multi.output().contains("Nidoqueen"));
    }

    @Test
    @DisplayName("Paginated browsing prints 20 entries per page and lets the user pick afterward")
    void supportsPaginatedBrowsingBeforeSelection()
    {
        SelectionResult res = runPick("page 1\n#1\n", 42L, Set.of());

        assertEquals("bulbasaur", res.entry().formSlug());
        assertTrue(res.output().contains("Page 1/"));
        assertTrue(res.output().contains("#0001 Bulbasaur"));
        assertTrue(res.output().lines().count() < 80,
            "Paginated view must never dump 1,000+ entries");
    }

    @Test
    @DisplayName("Random pick is deterministic under matching --seed values and respects exclusions")
    void randomPickIsDeterministicAndRespectsExclusions()
    {
        SelectionResult r1 = runPick("random\n", 42L, Set.of());
        SelectionResult r2 = runPick("r\n", 42L, Set.of());
        assertEquals(r1.entry(), r2.entry(), "Same seed must pick identical random Pokémon");

        SelectionResult excluded = runPick("random\n", 42L, Set.of(r1.entry().formSlug()));
        assertNotEquals(r1.entry().formSlug(), excluded.entry().formSlug(),
            "Random pick must exclude already-picked Pokémon");
    }

    @Test
    @DisplayName("2v2 team selection rejects duplicate picks and preserves deterministic CPU team selection")
    void twoVsTwoTeamSelectionRejectsDuplicatesAndIsDeterministic()
    {
        String input = "pikachu\npikachu\n#150\n";
        ByteArrayOutputStream out1 = new ByteArrayOutputStream();
        RosterSelector s1 = new RosterSelector(CATALOG, new PrintStream(out1, true, StandardCharsets.UTF_8));
        List<PokemonEntry> playerTeam = s1.pickPlayerTeam(
            new Scanner(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8),
            new Random(42L),
            2
        );

        assertEquals(List.of("pikachu", "mewtwo"),
            playerTeam.stream().map(PokemonEntry::formSlug).toList());
        assertTrue(out1.toString(StandardCharsets.UTF_8).contains("already on your team"));

        List<PokemonEntry> cpu1 = s1.pickCpuTeam(new Random(42L), 2, Set.of("pikachu", "mewtwo"));
        List<PokemonEntry> cpu2 = s1.pickCpuTeam(new Random(42L), 2, Set.of("pikachu", "mewtwo"));
        assertEquals(2, cpu1.size());
        assertEquals(cpu1, cpu2, "CPU 2v2 team must be deterministic for a fixed seed");
        assertNotEquals(cpu1.get(0).formSlug(), cpu1.get(1).formSlug());
        assertFalse(cpu1.stream().anyMatch(e -> e.formSlug().equals("pikachu") || e.formSlug().equals("mewtwo")));
    }

    @Test
    @DisplayName("Main CLI supports deterministic 1v1 and 2v2 --seed battles using search and random selection")
    void mainCliSupportsDeterministic1v1And2v2SeededRuns()
    {
        // 1v1: mode [1], pick #150 (Mewtwo), then choose move [1] until battle ends
        String input1v1 = "1\n#150\n" + "1\n".repeat(60);
        String run1v1A = runMain(new String[]{"--seed", "42"}, input1v1);
        String run1v1B = runMain(new String[]{"--seed", "42"}, input1v1);
        assertTrue(run1v1A.contains("You chose: Mewtwo!"));
        assertEquals(run1v1A, run1v1B);

        // 2v2: mode [2], pick "mewtwo" and "random", then choose move [1] / replacement [2]
        String input2v2 = "2\nmewtwo\nrandom\n" + "1\n".repeat(120);
        String run2v2A = runMain(new String[]{"--seed", "42"}, input2v2);
        String run2v2B = runMain(new String[]{"--seed", "42"}, input2v2);
        assertTrue(run2v2A.contains("Your team: Mewtwo, "));
        assertEquals(run2v2A, run2v2B);
    }

    private static String runMain(String[] args, String scriptedInput)
    {
        InputStream originalIn = System.in;
        PrintStream originalOut = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try
        {
            System.setIn(new ByteArrayInputStream(scriptedInput.getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            Main.main(args);
        }
        finally
        {
            System.setIn(originalIn);
            System.setOut(originalOut);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
