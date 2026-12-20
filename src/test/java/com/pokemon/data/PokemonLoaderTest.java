package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PokemonLoaderTest
{
    private static Battler findByName(List<Battler> roster, String name)
    {
        return roster.stream()
            .filter(b -> b.getName().equalsIgnoreCase(name))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Species not found in JSON catalog: " + name));
    }

    @Test
    void pikachuHasExpectedLevel50ScaledStatsAuthenticPpAndPassiveAbility()
    {
        Battler pikachu = findByName(PokemonLoader.loadAll(), "Pikachu");

        assertAll(
            () -> assertEquals(50, pikachu.getLevel()),
            () -> assertEquals(95, pikachu.getMaxHp()),
            () -> assertEquals(95, pikachu.getCurrentHp()),
            () -> assertEquals(60, pikachu.getAttack()),
            () -> assertEquals(45, pikachu.getDefense()),
            () -> assertEquals(55, pikachu.getSpAttack()),
            () -> assertEquals(55, pikachu.getSpDefense()),
            () -> assertEquals(95, pikachu.getSpeed()),
            () -> assertEquals(20, pikachu.getMaxPp(0), "thunder-wave authentic PP"),
            () -> assertEquals(15, pikachu.getMaxPp(1), "thunderbolt authentic PP"),
            () -> assertEquals(10, pikachu.getMaxPp(2), "thunder authentic PP"),
            () -> assertEquals(30, pikachu.getMaxPp(3), "quick-attack authentic PP"),
            () -> assertEquals("Static", pikachu.getAbility().getName()),
            () -> assertNotSame(Ability.NONE, pikachu.getAbility())
        );
    }

    @Test
    void squirtleHasExpectedLevel50ScaledStats()
    {
        Battler squirtle = findByName(PokemonLoader.loadAll(), "Squirtle");

        assertAll(
            () -> assertEquals(50, squirtle.getLevel()),
            () -> assertEquals(104, squirtle.getMaxHp()),
            () -> assertEquals(104, squirtle.getCurrentHp()),
            () -> assertEquals(53, squirtle.getAttack()),
            () -> assertEquals(70, squirtle.getDefense()),
            () -> assertEquals(55, squirtle.getSpAttack()),
            () -> assertEquals(69, squirtle.getSpDefense()),
            () -> assertEquals(48, squirtle.getSpeed())
        );
    }

    @Test
    void allLoadedSpeciesInitializeCurrentHpEqualToScaledMaxHpAndAuthenticPp()
    {
        Catalog catalog = Catalog.loadFromClasspath();
        List<Battler> roster = PokemonLoader.loadAll(catalog);

        assertEquals(catalog.getPokemon().size(), roster.size(),
            "Loaded roster size must match pokemon.json entry count");
        assertTrue(roster.size() >= 1000,
            "Bundled snapshot must contain the full Pokédex (>= 1000 species), got " + roster.size());

        for (Battler battler : roster)
        {
            assertEquals(50, battler.getLevel());
            assertTrue(battler.getMaxHp() > 60,
                () -> battler.getName() + " maxHp should be scaled above 60, got " + battler.getMaxHp());
            assertEquals(battler.getMaxHp(), battler.getCurrentHp(),
                () -> battler.getName() + " currentHp should equal maxHp on load");
            for (int i = 0; i < battler.getMoves().size(); i++)
            {
                int slot = i;
                assertTrue(battler.getMaxPp(slot) >= 1,
                    () -> battler.getName() + " move slot " + slot + " should have authentic catalog PP >= 1");
                assertEquals(battler.getMaxPp(i), battler.getCurrentPp(i));
            }
        }
    }

    @Test
    void neutralTackleDoesNotOneHitKoEqualLevelOpponent()
    {
        List<Battler> roster = PokemonLoader.loadAll();
        Battler pikachu  = findByName(roster, "Pikachu");
        Battler squirtle = findByName(roster, "Squirtle");

        Battle battle = new Battle(pikachu, squirtle, 42L);
        IMove tackle  = MoveRegistry.get("tackle");
        tackle.execute(battle);

        assertFalse(squirtle.isFainted(), "Scaled Level-50 Squirtle should survive a single neutral Tackle");
        assertTrue(squirtle.getCurrentHp() > 0, "Squirtle should retain positive HP after one Tackle");
    }

    @Test
    void everyFase4CuratedMoveIsReachableFromBundledCatalog()
    {
        Set<IMove> reachable = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Battler battler : PokemonLoader.loadAll())
        {
            reachable.addAll(battler.getMoves());
        }

        // struggle is the exhausted-PP fallback; weather-only additions (rain-dance/sandstorm/hail/snowscape)
        // and Fase 6 curated unique additions (seismic-toss/night-shade/mirror-coat) are curated compiler
        // overrides rather than starter-only slots in data/pokemon.json.
        Set<String> excludedFromReachability = Set.of(
            "struggle", "rain-dance", "sandstorm", "hail", "snowscape",
            "blizzard", "hurricane", "morning-sun", "synthesis", "moonlight",
            "seismic-toss", "night-shade", "mirror-coat"
        );
        List<String> missingKeys = MoveRegistry.curatedKeys().stream()
            .filter(key -> !excludedFromReachability.contains(key))
            .filter(key -> !reachable.contains(MoveRegistry.get(key)))
            .sorted()
            .toList();

        assertTrue(missingKeys.isEmpty(),
            () -> "Curated Fase 4 moves missing from data/pokemon.json: " + missingKeys);
    }

    @Test
    void previouslyUnreachableVideoMovesAreAssignedToRosterSpecies()
    {
        Set<IMove> reachable = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Battler battler : PokemonLoader.loadAll())
        {
            reachable.addAll(battler.getMoves());
        }

        List<String> targetKeys = List.of(
            "pain-split", "self-destruct", "counter", "psywave", "endeavor", "cross-chop"
        );
        assertAll(targetKeys.stream().map(key -> () -> assertTrue(
            reachable.contains(MoveRegistry.get(key)),
            "Expected registered move key '" + key + "' to be assigned in data/pokemon.json"
        )));
    }

    @Test
    void legacyPokemonCsvIsRetiredFromClasspath()
    {
        assertNull(
            PokemonLoader.class.getResourceAsStream("/pokemon.csv"),
            "pokemon.csv must be deleted once JSON catalog cutover is complete"
        );
    }
}
