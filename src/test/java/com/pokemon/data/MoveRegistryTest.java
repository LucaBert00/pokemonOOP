package com.pokemon.data;

import com.pokemon.api.IMove;
import com.pokemon.battle.Battler;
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
        assertEquals(42, MoveRegistry.curatedKeys().size());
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
}
