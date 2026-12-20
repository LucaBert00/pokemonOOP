package com.pokemon.data;

import com.pokemon.api.IMove;
import com.pokemon.battle.Battler;
import com.pokemon.effects.MoveCategory;
import com.pokemon.battle.MajorStatus;
import com.pokemon.battle.Element;
import com.pokemon.battle.Battle;
import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MoveRegistryTest
{
    @Test
    void unknownKeyThrowsIllegalArgumentExceptionWithExactMessage()
    {
        IllegalArgumentException ex = assertThrows(
            IllegalArgumentException.class,
            () -> MoveRegistry.get("not-a-real-move")
        );
        assertEquals("Unknown move: not-a-real-move", ex.getMessage());
        assertThrows(IllegalArgumentException.class, () -> MoveRegistry.getCompiled(null));
    }

    @Test
    void knownKebabCaseKeyResolvesToRegisteredMoveAndCompiledMetadata()
    {
        IMove tackle = MoveRegistry.get("tackle");
        assertNotNull(tackle);
        assertEquals(0, tackle.priority());

        CompiledMove compiledTackle = MoveRegistry.getCompiled("tackle");
        assertEquals("tackle", compiledTackle.slug());
        assertEquals("Tackle", compiledTackle.displayName());
        assertEquals(35, compiledTackle.pp());
        assertEquals(CompilationStatus.CURATED, compiledTackle.status());
        assertSame(tackle, compiledTackle.move());
    }

    @Test
    void allRegisteredAndCuratedKeysAreCanonicalKebabCaseSlugs()
    {
        assertTrue(MoveRegistry.keys().size() >= 800,
            "MoveRegistry should load all main-series moves from moves.json, got " + MoveRegistry.keys().size());
        assertEquals(Catalog.loadMovesFromClasspath().size(), MoveRegistry.keys().size());
        assertEquals(57, MoveRegistry.curatedKeys().size());
        for (String key : MoveRegistry.keys())
        {
            assertTrue(key.matches("[a-z0-9]+(-+[a-z0-9]+)*"),
                "MoveRegistry key must be lowercase ASCII kebab-case, got: " + key);
        }
        for (String key : MoveRegistry.curatedKeys())
        {
            assertTrue(key.matches("[a-z0-9]+(-[a-z0-9]+)*"),
                "Curated override key must be lowercase ASCII kebab-case, got: " + key);
        }
    }

    @Test
    void pokemonLoaderLoadsBattlersWithCompiledAndUnsupportedCatalogMoves()
    {
        String pokemonJson = """
            {
              "schemaVersion": 1,
              "source": "pokeapi-v2",
              "syncedAt": "2026-12-10T00:00:00Z",
              "pokemon": [
                {
                  "speciesId": 132,
                  "speciesSlug": "ditto",
                  "formSlug": "ditto",
                  "isDefaultForm": true,
                  "displayName": "Ditto",
                  "types": ["NORMAL"],
                  "baseStats": { "hp": 48, "attack": 48, "defense": 48, "spAttack": 48, "spDefense": 48, "speed": 48 },
                  "abilitySlug": "limber",
                  "moves": ["transform", "giga-drain"]
                }
              ]
            }
            """;
        String movesJson = """
            {
              "schemaVersion": 1,
              "source": "pokeapi-v2",
              "syncedAt": "2026-12-10T00:00:00Z",
              "moves": [
                {
                  "id": 144,
                  "slug": "transform",
                  "displayName": "Transform",
                  "element": "NORMAL",
                  "damageClass": "STATUS",
                  "power": null,
                  "accuracy": null,
                  "pp": 10,
                  "priority": 0,
                  "target": "selected-pokemon",
                  "meta": {
                    "category": "unique",
                    "ailment": "none",
                    "ailmentChance": 0,
                    "minHits": null,
                    "maxHits": null,
                    "drain": 0,
                    "healing": 0,
                    "critRate": 0,
                    "flinchChance": 0,
                    "statChance": 0
                  },
                  "statChanges": []
                },
                {
                  "id": 202,
                  "slug": "giga-drain",
                  "displayName": "Giga Drain",
                  "element": "GRASS",
                  "damageClass": "SPECIAL",
                  "power": 75,
                  "accuracy": 100,
                  "pp": 10,
                  "priority": 0,
                  "target": "selected-pokemon",
                  "meta": {
                    "category": "damage+heal",
                    "ailment": "none",
                    "ailmentChance": 0,
                    "minHits": null,
                    "maxHits": null,
                    "drain": 50,
                    "healing": 0,
                    "critRate": 0,
                    "flinchChance": 0,
                    "statChance": 0
                  },
                  "statChanges": []
                }
              ]
            }
            """;
        String abilitiesJson = """
            {
              "schemaVersion": 1,
              "source": "pokeapi-v2",
              "syncedAt": "2026-12-10T00:00:00Z",
              "abilities": [
                {
                  "id": 7,
                  "slug": "limber",
                  "displayName": "Limber",
                  "shortEffect": "Prevents paralysis."
                }
              ]
            }
            """;

        Catalog customCatalog = Catalog.load(
            new StringReader(pokemonJson),
            new StringReader(movesJson),
            new StringReader(abilitiesJson)
        );
        List<Battler> roster = PokemonLoader.loadAll(customCatalog);
        assertEquals(1, roster.size());
        Battler ditto = roster.get(0);
        assertEquals(2, ditto.getMoves().size());
        assertEquals(10, ditto.getMaxPp(0));
        assertEquals(10, ditto.getMaxPp(1));
    }

    @Test
    void curatedUniqueMovesPreserveExactBehavior()
    {
        assertEquals(CompilationStatus.CURATED, MoveRegistry.getCompiled("seismic-toss").status());
        assertEquals(CompilationStatus.CURATED, MoveRegistry.getCompiled("night-shade").status());
        assertEquals(CompilationStatus.CURATED, MoveRegistry.getCompiled("mirror-coat").status());
        assertEquals(CompilationStatus.CURATED, MoveRegistry.getCompiled("facade").status());
        assertEquals(CompilationStatus.CURATED, MoveRegistry.getCompiled("hex").status());

        // Seismic Toss: fixed damage == attacker level (50), blocked by Ghost
        Battler machamp = new Battler("Machamp", List.of(Element.FIGHTING), 200, 50, 130, 80, 65, 85, 55, List.of(MoveRegistry.get("seismic-toss")));
        Battler snorlax = new Battler("Snorlax", List.of(Element.NORMAL), 300, 50, 110, 65, 65, 110, 30, List.of());
        Battler gengar  = new Battler("Gengar", List.of(Element.GHOST, Element.POISON), 200, 50, 65, 60, 130, 75, 110, List.of());
        MoveRegistry.get("seismic-toss").execute(new Battle(machamp, snorlax, 1L));
        assertEquals(250, snorlax.getCurrentHp(), "Seismic Toss should deal exact level (50) damage");
        MoveRegistry.get("seismic-toss").execute(new Battle(machamp, gengar, 1L));
        assertEquals(200, gengar.getCurrentHp(), "Seismic Toss must not affect Ghost-types");

        // Night Shade: fixed damage == attacker level (50), blocked by Normal
        MoveRegistry.get("night-shade").execute(new Battle(gengar, machamp, 2L));
        assertEquals(150, machamp.getCurrentHp(), "Night Shade should deal exact level (50) damage");
        MoveRegistry.get("night-shade").execute(new Battle(gengar, snorlax, 2L));
        assertEquals(250, snorlax.getCurrentHp(), "Night Shade must not affect Normal-types");

        // Mirror Coat: reflects 2x SPECIAL damage, ignores PHYSICAL, blocked by Dark
        Battler alakazam  = new Battler("Alakazam", List.of(Element.PSYCHIC), 300, 50, 50, 45, 135, 95, 120, List.of(MoveRegistry.get("flamethrower")));
        Battler wobbuffet = new Battler("Wobbuffet", List.of(Element.PSYCHIC), 400, 50, 33, 58, 33, 58, 33, List.of(MoveRegistry.get("mirror-coat")));
        Battle mirrorBattle = new Battle(alakazam, wobbuffet, 3L);
        MoveRegistry.get("flamethrower").execute(mirrorBattle);
        int specDmg = 400 - wobbuffet.getCurrentHp();
        assertTrue(specDmg > 0);
        assertEquals(MoveCategory.SPECIAL, mirrorBattle.getLastDamageCategory());
        mirrorBattle.flipTurn();
        MoveRegistry.get("mirror-coat").execute(mirrorBattle);
        assertEquals(300 - specDmg * 2, alakazam.getCurrentHp(), "Mirror Coat must deal 2x last special damage");

        // Mirror Coat fails after physical damage
        Battler physicalFoe = new Battler("Tauros", List.of(Element.NORMAL), 300, 50, 100, 95, 40, 70, 110, List.of(MoveRegistry.get("tackle")));
        Battler wobb2       = new Battler("Wobbuffet", List.of(Element.PSYCHIC), 400, 50, 33, 58, 33, 58, 33, List.of(MoveRegistry.get("mirror-coat")));
        Battle physBattle = new Battle(physicalFoe, wobb2, 4L);
        MoveRegistry.get("tackle").execute(physBattle);
        physBattle.flipTurn();
        MoveRegistry.get("mirror-coat").execute(physBattle);
        assertEquals(300, physicalFoe.getCurrentHp(), "Mirror Coat must fail after physical damage");

        // Facade: doubles base power (70 -> 140) when attacker is paralyzed/poisoned/burned
        Battler healthyUser = new Battler("Ursaring", List.of(Element.NORMAL), 300, 50, 130, 75, 75, 75, 55, List.of(MoveRegistry.get("facade")));
        Battler statusUser  = new Battler("Ursaring", List.of(Element.NORMAL), 300, 50, 130, 75, 75, 75, 55, List.of(MoveRegistry.get("facade")));
        statusUser.applyMajorStatus(MajorStatus.POISONED);
        Battler dummy1 = new Battler("Dummy1", List.of(Element.NORMAL), 500, 50, 80, 100, 80, 100, 50, List.of());
        Battler dummy2 = new Battler("Dummy2", List.of(Element.NORMAL), 500, 50, 80, 100, 80, 100, 50, List.of());
        MoveRegistry.get("facade").execute(new Battle(healthyUser, dummy1, 5L));
        MoveRegistry.get("facade").execute(new Battle(statusUser, dummy2, 5L));
        int healthyFacadeDmg = 500 - dummy1.getCurrentHp();
        int boostedFacadeDmg = 500 - dummy2.getCurrentHp();
        assertTrue(boostedFacadeDmg > healthyFacadeDmg * 1.8,
            "Facade should roughly double damage when poisoned (" + healthyFacadeDmg + " -> " + boostedFacadeDmg + ")");

        // Hex: doubles base power (65 -> 130) when defender has any major status
        Battler hexUser = new Battler("Gengar", List.of(Element.GHOST), 250, 50, 65, 60, 130, 75, 110, List.of(MoveRegistry.get("hex")));
        Battler cleanDef  = new Battler("Clean", List.of(Element.PSYCHIC), 500, 50, 80, 80, 80, 100, 50, List.of());
        Battler statusDef = new Battler("Statused", List.of(Element.PSYCHIC), 500, 50, 80, 80, 80, 100, 50, List.of());
        statusDef.applyMajorStatus(MajorStatus.PARALYZED);
        MoveRegistry.get("hex").execute(new Battle(hexUser, cleanDef, 6L));
        MoveRegistry.get("hex").execute(new Battle(hexUser, statusDef, 6L));
        int cleanHexDmg = 500 - cleanDef.getCurrentHp();
        int statusHexDmg = 500 - statusDef.getCurrentHp();
        assertTrue(statusHexDmg > cleanHexDmg * 1.8,
            "Hex should roughly double damage against statused defender (" + cleanHexDmg + " -> " + statusHexDmg + ")");
    }

}
