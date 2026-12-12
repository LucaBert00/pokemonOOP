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
}
