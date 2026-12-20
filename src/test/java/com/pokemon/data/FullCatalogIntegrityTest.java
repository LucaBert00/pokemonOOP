package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Full normalized JSON snapshot integrity & offline performance")
class FullCatalogIntegrityTest
{
    @Test
    @DisplayName("Bundled snapshot contains all species, moves, and abilities and loads offline in milliseconds")
    void bundledSnapshotHasCompleteCatalogAndLoadsFastOffline()
    {
        // Warm JVM/Gson once, then measure steady-state offline load time.
        Catalog warmup = Catalog.loadFromClasspath();
        assertNotNull(warmup);

        long startNanos = System.nanoTime();
        Catalog catalog = Catalog.loadFromClasspath();
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;

        assertTrue(catalog.getPokemon().size() >= 1000,
            "Expected full Pokédex (>= 1000 species), got " + catalog.getPokemon().size());
        assertTrue(catalog.getMoves().size() >= 800,
            "Expected full main-series moves (>= 800), got " + catalog.getMoves().size());
        assertTrue(catalog.getAbilities().size() >= 300,
            "Expected full main-series abilities (>= 300), got " + catalog.getAbilities().size());
        assertTrue(elapsedMs < 2000L,
            "Offline catalog load should complete in milliseconds (< 2000ms), took " + elapsedMs + "ms");
    }

    @Test
    @DisplayName("Species-vs-form and special-character lookups resolve cleanly across the full catalog")
    void resolvesFormSlugsSpeciesSlugsDexIdsAndUnicodeDisplayNames()
    {
        Catalog catalog = Catalog.loadFromClasspath();

        PokemonEntry deoxys = catalog.findPokemon("deoxys").orElseThrow();
        assertAll(
            () -> assertEquals(386, deoxys.speciesId()),
            () -> assertEquals("deoxys", deoxys.speciesSlug()),
            () -> assertEquals("deoxys-normal", deoxys.formSlug()),
            () -> assertEquals(deoxys, catalog.findPokemon("deoxys-normal").orElseThrow()),
            () -> assertEquals(deoxys, catalog.findPokemon("386").orElseThrow()),
            () -> assertEquals(deoxys, catalog.findPokemon("Deoxys").orElseThrow())
        );

        assertAll(
            () -> assertEquals(29, catalog.findPokemon("nidoran-f").orElseThrow().speciesId()),
            () -> assertEquals(122, catalog.findPokemon("mr-mime").orElseThrow().speciesId()),
            () -> assertEquals(150, catalog.findPokemon("mewtwo").orElseThrow().speciesId()),
            () -> assertEquals("giratina-altered", catalog.findPokemon("giratina").orElseThrow().formSlug())
        );
    }

    @Test
    @DisplayName("Every Pokémon in the catalog loads into a playable Battler with valid moves and non-null Ability")
    void everyCatalogPokemonLoadsIntoPlayableBattlerWithValidMovesAndNonNullAbility()
    {
        Catalog catalog = Catalog.loadFromClasspath();
        List<Battler> roster = PokemonLoader.loadAll(catalog);

        assertEquals(catalog.getPokemon().size(), roster.size(),
            "Every catalog entry must produce one Battler");

        PrintStream originalOut = System.out;
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try
        {
            System.setOut(new PrintStream(sink, true, StandardCharsets.UTF_8));

            for (int idx = 0; idx < catalog.getPokemon().size(); idx++)
            {
                PokemonEntry entry = catalog.getPokemon().get(idx);
                Battler battler = roster.get(idx);

                assertNotNull(battler, "Battler must not be null for " + entry.formSlug());
                assertFalse(battler.getName().isBlank(), "Blank name for " + entry.formSlug());
                assertEquals(50, battler.getLevel(), "Level must be 50 for " + entry.formSlug());
                assertFalse(battler.getElements().isEmpty(), "Missing elements for " + entry.formSlug());
                assertTrue(battler.getMaxHp() > 0, "Invalid maxHp for " + entry.formSlug());
                assertEquals(battler.getMaxHp(), battler.getCurrentHp(),
                    "Initial currentHp must equal maxHp for " + entry.formSlug());
                assertTrue(battler.getAttack() > 0 && battler.getDefense() > 0
                    && battler.getSpAttack() > 0 && battler.getSpDefense() > 0
                    && battler.getSpeed() > 0,
                    "All scaled stats must be positive for " + entry.formSlug());

                Ability ability = battler.getAbility();
                assertNotNull(ability, "Ability must never be null for " + entry.formSlug());
                assertNotNull(ability.getOnEntry(), "onEntry must never be null for " + entry.formSlug());
                assertNotNull(ability.getBlocksOhko(), "blocksOhko must never be null for " + entry.formSlug());
                assertNotNull(ability.getSurvivesLethalHit(),
                    "survivesLethalHit must never be null for " + entry.formSlug());

                List<IMove> moves = battler.getMoves();
                assertFalse(moves.isEmpty(), "Moves must not be empty for " + entry.formSlug());
                assertTrue(moves.size() <= 4, "Moves must be <= 4 for " + entry.formSlug());
                for (int slot = 0; slot < moves.size(); slot++)
                {
                    assertNotNull(moves.get(slot),
                        "Null move at slot " + slot + " for " + entry.formSlug());
                    assertTrue(battler.getMaxPp(slot) >= 1,
                        "Move PP must be >= 1 at slot " + slot + " for " + entry.formSlug());
                    assertEquals(battler.getMaxPp(slot), battler.getCurrentPp(slot));
                }

                // Smoke-execute the first move in a seeded Battle to guarantee zero runtime exceptions.
                Battler dummy = new Battler(
                    "Dummy",
                    List.of(Element.NORMAL),
                    500, 50, 50, 50, 50, 50, 50,
                    List.of(MoveRegistry.get("tackle"))
                );
                Battle probe = new Battle(battler, dummy, 42L);
                assertDoesNotThrow(() -> ability.getOnEntry().apply(probe),
                    "onEntry threw for " + entry.formSlug());
                assertDoesNotThrow(() -> moves.get(0).execute(probe),
                    "First move threw for " + entry.formSlug());
            }
        }
        finally
        {
            System.setOut(originalOut);
        }
    }

    @Test
    @DisplayName("All 920 catalog moves compile cleanly, jump in playable coverage, and execute without crashes")
    void all920CatalogMovesCompileReportCoverageAndExecuteWithoutCrashes()
    {
        List<MoveEntry> entries = Catalog.loadMovesFromClasspath();
        assertEquals(920, entries.size(), "Expected full 920-move snapshot");

        int curated = 0;
        int compiled = 0;
        int unsupported = 0;

        PrintStream origOut = System.out;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        try
        {
            for (int i = 0; i < entries.size(); i++)
            {
                MoveEntry entry = entries.get(i);
                CompiledMove cm = MoveRegistry.getCompiled(entry.slug());
                assertNotNull(cm, "CompiledMove missing for " + entry.slug());

                switch (cm.status())
                {
                    case CURATED     -> curated++;
                    case COMPILED    -> compiled++;
                    case UNSUPPORTED -> unsupported++;
                }

                // Smoke-execute every move in a seeded 1v1 battle (and its pending follow-up if queued)
                Battler attacker = new Battler(
                    "Attacker", List.of(Element.NORMAL), 300, 50, 100, 100, 100, 100, 100, List.of(cm.move())
                );
                Battler defender = new Battler(
                    "Defender", List.of(Element.NORMAL), 300, 50, 100, 100, 100, 100, 90, List.of()
                );
                Battle battle = new Battle(attacker, defender, 1000L + i);
                assertDoesNotThrow(() -> cm.move().execute(battle),
                    "Move crashed during smoke execution: " + entry.slug());

                if (attacker.hasPendingAction())
                {
                    IMove followUp = attacker.getPendingAction().getMove();
                    attacker.clearPendingAction();
                    assertDoesNotThrow(() -> followUp.execute(battle),
                        "Pending follow-up crashed for: " + entry.slug());
                }
            }
        }
        finally
        {
            System.setOut(origOut);
        }

        int playable = curated + compiled;
        System.out.printf(
            "[MoveCompiler Coverage] total=%d | CURATED=%d | COMPILED=%d | PLAYABLE=%d (%.1f%%) | UNSUPPORTED=%d%n",
            entries.size(), curated, compiled, playable, (playable * 100.0) / entries.size(), unsupported
        );

        assertEquals(entries.size(), curated + compiled + unsupported);
        assertEquals(57, curated, "Expected 57 curated overrides after Fase 6 #60");
        assertTrue(playable >= 560,
            "Expected significant Fase 6 playable move coverage jump (>= 560/920), got " + playable);
    }

    @Test
    @DisplayName("All 1,025 catalog Pokémon load and execute every assigned move with zero crashes")
    void all1025PokemonExecuteAssignedMovesWithoutCrashes()
    {
        Catalog catalog = Catalog.loadFromClasspath();
        List<PokemonEntry> allSpecies = catalog.getPokemon();
        assertEquals(1025, allSpecies.size(), "Expected all 1,025 catalog Pokémon Forms");

        PrintStream origOut = System.out;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        try
        {
            for (int i = 0; i < allSpecies.size(); i++)
            {
                PokemonEntry entry = allSpecies.get(i);
                Battler battler = assertDoesNotThrow(
                    () -> PokemonLoader.toBattler(entry, catalog),
                    "Failed to build Battler for " + entry.formSlug()
                );
                assertFalse(battler.getMoves().isEmpty(),
                    "Battler must have at least 1 move: " + entry.formSlug());

                for (int m = 0; m < battler.getMoves().size(); m++)
                {
                    IMove move = battler.getMoves().get(m);
                    Battler attacker = PokemonLoader.toBattler(entry, catalog);
                    Battler defender = new Battler(
                        "TargetDummy", List.of(Element.NORMAL), 400, 50, 90, 90, 90, 90, 80, List.of()
                    );
                    Battle battle = new Battle(attacker, defender, 5000L + (i * 10L) + m);
                    assertDoesNotThrow(() -> move.execute(battle),
                        "Move slot " + m + " crashed for species " + entry.formSlug());
                }
            }
        }
        finally
        {
            System.setOut(origOut);
        }
    }

}
