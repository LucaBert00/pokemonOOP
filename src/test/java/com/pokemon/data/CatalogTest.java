package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CatalogTest
{
    private static final String VALID_ABILITIES_JSON = """
        {
          "schemaVersion": 1,
          "source": "pokeapi-v2",
          "syncedAt": "2026-04-19T00:00:00Z",
          "abilities": [
            {
              "id": 9,
              "slug": "static",
              "displayName": "Static",
              "shortEffect": "May cause paralysis on contact."
            },
            {
              "id": 5,
              "slug": "sturdy",
              "displayName": "Sturdy",
              "shortEffect": "Cannot be knocked out with one hit."
            },
            {
              "id": 46,
              "slug": "pressure",
              "displayName": "Pressure",
              "shortEffect": "Raises opposing Pokémon's PP usage."
            }
          ]
        }
        """;

    private static final String VALID_MOVES_JSON = """
        {
          "schemaVersion": 1,
          "source": "pokeapi-v2",
          "syncedAt": "2026-04-19T00:00:00Z",
          "moves": [
            {
              "id": 86,
              "slug": "thunder-wave",
              "displayName": "Thunder Wave",
              "element": "ELECTRIC",
              "damageClass": "STATUS",
              "power": null,
              "accuracy": 90,
              "pp": 20,
              "priority": 0,
              "target": "selected-pokemon",
              "meta": {
                "category": "ailment",
                "ailment": "paralysis",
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
              "id": 85,
              "slug": "thunderbolt",
              "displayName": "Thunderbolt",
              "element": "ELECTRIC",
              "damageClass": "SPECIAL",
              "power": 90,
              "accuracy": 100,
              "pp": 15,
              "priority": 0,
              "target": "selected-pokemon",
              "meta": {
                "category": "damage+ailment",
                "ailment": "paralysis",
                "ailmentChance": 10,
                "minHits": null,
                "maxHits": null,
                "drain": 0,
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

    private static final String VALID_POKEMON_JSON = """
        {
          "schemaVersion": 1,
          "source": "pokeapi-v2",
          "syncedAt": "2026-04-19T00:00:00Z",
          "pokemon": [
            {
              "speciesId": 25,
              "speciesSlug": "pikachu",
              "formSlug": "pikachu",
              "isDefaultForm": true,
              "displayName": "Pikachu",
              "types": ["ELECTRIC"],
              "baseStats": {
                "hp": 35,
                "attack": 55,
                "defense": 40,
                "spAttack": 50,
                "spDefense": 50,
                "speed": 90
              },
              "abilitySlug": "static",
              "moves": ["thunder-wave", "thunderbolt"]
            },
            {
              "speciesId": 386,
              "speciesSlug": "deoxys",
              "formSlug": "deoxys-normal",
              "isDefaultForm": true,
              "displayName": "Deoxys",
              "types": ["PSYCHIC"],
              "baseStats": {
                "hp": 50,
                "attack": 150,
                "defense": 50,
                "spAttack": 150,
                "spDefense": 50,
                "speed": 150
              },
              "abilitySlug": "pressure",
              "moves": ["thunderbolt"]
            }
          ]
        }
        """;

    private static Catalog loadFixture(String pokemonJson, String movesJson, String abilitiesJson)
    {
        return Catalog.load(
            new StringReader(pokemonJson),
            new StringReader(movesJson),
            new StringReader(abilitiesJson)
        );
    }

    @Test
    void loadsSpeciesAndFormIdentityAndResolvesAllLookupKeys()
    {
        Catalog catalog = loadFixture(VALID_POKEMON_JSON, VALID_MOVES_JSON, VALID_ABILITIES_JSON);

        assertEquals(2, catalog.getPokemon().size());
        assertEquals(2, catalog.getMoves().size());
        assertEquals(3, catalog.getAbilities().size());

        PokemonEntry byForm    = catalog.findPokemonByFormSlug("deoxys-normal").orElseThrow();
        PokemonEntry bySpecies = catalog.findPokemonBySpeciesSlug("deoxys").orElseThrow();
        PokemonEntry byId      = catalog.findPokemonBySpeciesId(386).orElseThrow();
        PokemonEntry byName    = catalog.findPokemonByDisplayName("dEoXyS").orElseThrow();

        assertAll(
            () -> assertEquals("deoxys-normal", byForm.formSlug()),
            () -> assertEquals("deoxys", byForm.speciesSlug()),
            () -> assertEquals(386, byForm.speciesId()),
            () -> assertEquals("Deoxys", byForm.displayName()),
            () -> assertTrue(byForm.isDefaultForm()),
            () -> assertEquals(byForm, bySpecies),
            () -> assertEquals(byForm, byId),
            () -> assertEquals(byForm, byName),
            () -> assertEquals(byForm, catalog.findPokemon("deoxys-normal").orElseThrow()),
            () -> assertEquals(byForm, catalog.findPokemon("deoxys").orElseThrow()),
            () -> assertEquals(byForm, catalog.findPokemon("386").orElseThrow()),
            () -> assertEquals(byForm, catalog.findPokemon("DEOXYS").orElseThrow()),
            () -> assertTrue(catalog.findPokemon("missingno").isEmpty())
        );
    }

    @Test
    void deserializesMoveCategoryStatusAndFormulaDamageRejectsStatus()
    {
        Catalog catalog = loadFixture(VALID_POKEMON_JSON, VALID_MOVES_JSON, VALID_ABILITIES_JSON);

        MoveEntry thunderWave = catalog.findMove("thunder-wave").orElseThrow();
        MoveEntry thunderbolt = catalog.findMove("thunderbolt").orElseThrow();

        assertAll(
            () -> assertEquals(MoveCategory.STATUS, thunderWave.damageClass()),
            () -> assertNull(thunderWave.power()),
            () -> assertEquals(90, thunderWave.accuracy()),
            () -> assertEquals(20, thunderWave.pp()),
            () -> assertEquals("ailment", thunderWave.meta().category()),
            () -> assertEquals(MoveCategory.SPECIAL, thunderbolt.damageClass()),
            () -> assertEquals(90, thunderbolt.power()),
            () -> assertEquals(15, thunderbolt.pp())
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> new FormulaDamage(new Exactly(40), MoveCategory.STATUS)
        );
    }

    @Test
    void rejectsUnsupportedSchemaVersionAndMalformedJson()
    {
        String badVersion = VALID_POKEMON_JSON.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2");
        assertThrows(IllegalArgumentException.class,
            () -> loadFixture(badVersion, VALID_MOVES_JSON, VALID_ABILITIES_JSON));

        String missingCollection = """
            { "schemaVersion": 1, "source": "pokeapi-v2", "syncedAt": "2026-04-19T00:00:00Z" }
            """;
        assertThrows(IllegalArgumentException.class,
            () -> loadFixture(missingCollection, VALID_MOVES_JSON, VALID_ABILITIES_JSON));

        assertThrows(IllegalArgumentException.class,
            () -> loadFixture("{ not valid json", VALID_MOVES_JSON, VALID_ABILITIES_JSON));
    }

    @Test
    void rejectsBrokenReferencesBetweenPokemonMovesAndAbilities()
    {
        String unknownMovePokemon = VALID_POKEMON_JSON.replace("\"thunder-wave\"", "\"nonexistent-move\"");
        assertThrows(IllegalArgumentException.class,
            () -> loadFixture(unknownMovePokemon, VALID_MOVES_JSON, VALID_ABILITIES_JSON));

        String unknownAbilityPokemon = VALID_POKEMON_JSON.replace("\"static\"", "\"nonexistent-ability\"");
        assertThrows(IllegalArgumentException.class,
            () -> loadFixture(unknownAbilityPokemon, VALID_MOVES_JSON, VALID_ABILITIES_JSON));
    }

    @Test
    void rejectsDuplicateSlugsWithinCatalogCollections()
    {
        String duplicatePokemon = """
            {
              "schemaVersion": 1,
              "source": "pokeapi-v2",
              "syncedAt": "2026-04-19T00:00:00Z",
              "pokemon": [
                {
                  "speciesId": 25,
                  "speciesSlug": "pikachu",
                  "formSlug": "pikachu",
                  "isDefaultForm": true,
                  "displayName": "Pikachu",
                  "types": ["ELECTRIC"],
                  "baseStats": { "hp": 35, "attack": 55, "defense": 40, "spAttack": 50, "spDefense": 50, "speed": 90 },
                  "abilitySlug": "static",
                  "moves": ["thunderbolt"]
                },
                {
                  "speciesId": 25,
                  "speciesSlug": "pikachu",
                  "formSlug": "pikachu",
                  "isDefaultForm": true,
                  "displayName": "Pikachu Duplicate",
                  "types": ["ELECTRIC"],
                  "baseStats": { "hp": 35, "attack": 55, "defense": 40, "spAttack": 50, "spDefense": 50, "speed": 90 },
                  "abilitySlug": "static",
                  "moves": ["thunderbolt"]
                }
              ]
            }
            """;
        assertThrows(IllegalArgumentException.class,
            () -> loadFixture(duplicatePokemon, VALID_MOVES_JSON, VALID_ABILITIES_JSON));
    }

    @Test
    void buildsLevel50BattlerWithAuthenticMovePpAndPassiveAbilityFallback()
    {
        Catalog catalog = loadFixture(VALID_POKEMON_JSON, VALID_MOVES_JSON, VALID_ABILITIES_JSON);
        PokemonEntry pikachuEntry = catalog.findPokemonByFormSlug("pikachu").orElseThrow();

        IMove dummyWave = new Move("Thunder Wave", Element.ELECTRIC, new Attempt("Thunder Wave", new NoEffect()));
        IMove dummyBolt = new Move("Thunderbolt", Element.ELECTRIC, new Attempt("Thunderbolt", new NoEffect()));

        Battler pikachu = PokemonLoader.toBattler(
            pikachuEntry,
            catalog,
            slug -> slug.equals("thunder-wave") ? dummyWave : dummyBolt,
            (slug, displayName) -> new Ability(displayName, new NoEffect())
        );

        assertAll(
            () -> assertEquals("Pikachu", pikachu.getName()),
            () -> assertEquals(List.of(Element.ELECTRIC), pikachu.getElements()),
            () -> assertEquals(50, pikachu.getLevel()),
            () -> assertEquals(95, pikachu.getMaxHp()),
            () -> assertEquals(95, pikachu.getCurrentHp()),
            () -> assertEquals(60, pikachu.getAttack()),
            () -> assertEquals(45, pikachu.getDefense()),
            () -> assertEquals(55, pikachu.getSpAttack()),
            () -> assertEquals(55, pikachu.getSpDefense()),
            () -> assertEquals(95, pikachu.getSpeed()),
            () -> assertEquals(20, pikachu.getMaxPp(0)),
            () -> assertEquals(20, pikachu.getCurrentPp(0)),
            () -> assertEquals(15, pikachu.getMaxPp(1)),
            () -> assertEquals(15, pikachu.getCurrentPp(1)),
            () -> assertEquals("Static", pikachu.getAbility().getName())
        );

        Battle probe = new Battle(pikachu, pikachu, 1L);
        assertFalse(pikachu.getAbility().getBlocksOhko().check(probe));
        assertFalse(pikachu.getAbility().getSurvivesLethalHit().check(probe));
    }

    @Test
    void nullAbilitySlugResolvesToAbilityNone()
    {
        String noAbilityPokemon = VALID_POKEMON_JSON.replace("\"abilitySlug\": \"static\"", "\"abilitySlug\": null");
        Catalog catalog = loadFixture(noAbilityPokemon, VALID_MOVES_JSON, VALID_ABILITIES_JSON);
        PokemonEntry pikachuEntry = catalog.findPokemonByFormSlug("pikachu").orElseThrow();

        IMove dummyMove = new Move("Dummy", Element.NORMAL, new Attempt("Dummy", new NoEffect()));
        Battler pikachu = PokemonLoader.toBattler(
            pikachuEntry,
            catalog,
            slug -> dummyMove,
            (slug, displayName) -> { throw new AssertionError("Should not resolve null abilitySlug"); }
        );

        assertSame(Ability.NONE, pikachu.getAbility());
    }
}
