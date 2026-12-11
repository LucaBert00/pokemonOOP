package com.pokemon.data;

import com.google.gson.JsonParser;
import com.pokemon.Main;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.effects.MoveCategory;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class PokeApiSyncTest
{
    @TempDir
    Path tempDir;

    @Test
    void syncGeneratesValidCatalogHandlingSpeciesVsFormEdgeCasesAndNullMetadata() throws Exception
    {
        Map<String, String> endpoints = buildStubPokéApi();
        AtomicInteger httpCalls = new AtomicInteger(0);

        PokeApiTransport stubTransport = uri -> {
            httpCalls.incrementAndGet();
            String payload = endpoints.get(uri.toString());
            if (payload == null)
            {
                throw new IOException("Unexpected URI in offline test: " + uri);
            }
            return payload;
        };

        Path cacheDir = tempDir.resolve(".pokeapi-cache");
        Path outDir = tempDir.resolve("data");

        PokeApiClient client = new PokeApiClient(
            URI.create("https://pokeapi.co/api/v2/"),
            new PokeApiDiskCache(cacheDir),
            stubTransport
        );

        PokeApiSyncService service = new PokeApiSyncService();
        PokeApiSyncService.SyncReport report = service.sync(client, outDir, null, false);

        assertEquals(2, report.speciesCount());
        assertEquals(3, report.moveCount());
        assertEquals(2, report.abilityCount());
        int firstRunCalls = httpCalls.get();
        assertTrue(firstRunCalls > 0);

        // Re-running sync against the populated disk cache must perform ZERO transport calls
        PokeApiClient cachedClient = new PokeApiClient(
            URI.create("https://pokeapi.co/api/v2/"),
            new PokeApiDiskCache(cacheDir),
            stubTransport
        );
        service.sync(cachedClient, outDir, null, false);
        assertEquals(firstRunCalls, httpCalls.get(), "Second sync must be served 100% from disk cache");

        // Generated files must load cleanly through Catalog.loadFromDirectory and PokemonLoader
        Catalog catalog = Catalog.loadFromDirectory(outDir);
        assertEquals(
            Catalog.SUPPORTED_SCHEMA_VERSION,
            JsonParser.parseString(Files.readString(outDir.resolve("pokemon.json")))
                .getAsJsonObject()
                .get("schemaVersion")
                .getAsInt()
        );
        assertEquals(2, catalog.getPokemon().size());

        // Deoxys resolves speciesSlug="deoxys" -> default formSlug="deoxys-normal"
        PokemonEntry deoxys = catalog.findPokemonBySpeciesSlug("deoxys").orElseThrow();
        assertEquals(386, deoxys.speciesId());
        assertEquals("deoxys-normal", deoxys.formSlug());
        assertEquals("Deoxys", deoxys.displayName());
        assertEquals(List.of(Element.PSYCHIC), deoxys.types());
        assertEquals("pressure", deoxys.abilitySlug());
        // Unsupported move ("teleport" / meta==null) is excluded when playable moves exist
        assertEquals(List.of("psychic", "tackle"), deoxys.moves());

        // Mr. Mime keeps ASCII slug "mr-mime" and Unicode/punctuation displayName "Mr. Mime"
        PokemonEntry mrMime = catalog.findPokemonBySpeciesId(122).orElseThrow();
        assertEquals("mr-mime", mrMime.formSlug());
        assertEquals("Mr. Mime", mrMime.displayName());
        assertEquals(List.of(Element.PSYCHIC, Element.FAIRY), mrMime.types());

        // Gen IX ability with empty effect_entries falls back to English flavor_text_entries
        AbilityEntry pressure = catalog.findAbility("pressure").orElseThrow();
        assertEquals("Raises opposing Pokémon's PP usage.", pressure.shortEffect());

        // Move with meta == null normalizes safely without throwing
        MoveEntry misteryMove = catalog.findMove("tera-blast").orElseThrow();
        assertNull(misteryMove.meta());
        assertEquals(MoveCategory.SPECIAL, misteryMove.damageClass());

        List<Battler> battlers = PokemonLoader.loadAll(catalog);
        assertEquals(2, battlers.size());
    }

    @Test
    void mainCliSyncFlagRunsOfflineAndWritesCatalogFiles() throws Exception
    {
        Path outDir = tempDir.resolve("cli-out");
        Path cacheDir = tempDir.resolve(".pokeapi-cache");
        // Pre-populate disk cache so Main --sync-pokeapi makes zero network requests
        PokeApiDiskCache cache = new PokeApiDiskCache(cacheDir);
        for (Map.Entry<String, String> entry : buildStubPokéApi().entrySet())
        {
            String rel = entry.getKey().replace("https://pokeapi.co/api/v2/", "");
            cache.write(rel, entry.getValue());
        }

        Main.main(new String[]{
            "--sync-pokeapi",
            "--cache-dir", cacheDir.toString(),
            "--output-dir", outDir.toString(),
            "--no-overrides"
        });

        assertTrue(Files.exists(outDir.resolve("pokemon.json")));
        assertTrue(Files.exists(outDir.resolve("moves.json")));
        assertTrue(Files.exists(outDir.resolve("abilities.json")));
        Catalog loaded = Catalog.loadFromDirectory(outDir);
        assertEquals(2, loaded.getPokemon().size());
    }

    private static Map<String, String> buildStubPokéApi()
    {
        Map<String, String> map = new HashMap<>();

        map.put("https://pokeapi.co/api/v2/ability?limit=500&offset=0", """
            {
              "results": [
                {"name": "pressure", "url": "https://pokeapi.co/api/v2/ability/46/"},
                {"name": "filter", "url": "https://pokeapi.co/api/v2/ability/111/"},
                {"name": "mountaineer", "url": "https://pokeapi.co/api/v2/ability/10001/"}
              ]
            }
            """);

        map.put("https://pokeapi.co/api/v2/ability/46", """
            {
              "id": 46,
              "name": "pressure",
              "is_main_series": true,
              "names": [{"name": "Pressure", "language": {"name": "en"}}],
              "effect_entries": [],
              "flavor_text_entries": [
                {"flavor_text": "Raises opposing Pokémon's\\nPP usage.", "language": {"name": "en"}}
              ]
            }
            """);

        map.put("https://pokeapi.co/api/v2/ability/111", """
            {
              "id": 111,
              "name": "filter",
              "is_main_series": true,
              "names": [{"name": "Filter", "language": {"name": "en"}}],
              "effect_entries": [
                {"short_effect": "Reduces super-effective damage.", "language": {"name": "en"}}
              ],
              "flavor_text_entries": []
            }
            """);

        map.put("https://pokeapi.co/api/v2/move?limit=1500&offset=0", """
            {
              "results": [
                {"name": "tackle", "url": "https://pokeapi.co/api/v2/move/33/"},
                {"name": "psychic", "url": "https://pokeapi.co/api/v2/move/94/"},
                {"name": "tera-blast", "url": "https://pokeapi.co/api/v2/move/851/"},
                {"name": "shadow-rush", "url": "https://pokeapi.co/api/v2/move/10001/"}
              ]
            }
            """);

        map.put("https://pokeapi.co/api/v2/move/33", """
            {
              "id": 33,
              "name": "tackle",
              "accuracy": 100,
              "pp": 35,
              "priority": 0,
              "power": 40,
              "damage_class": {"name": "physical"},
              "type": {"name": "normal"},
              "target": {"name": "selected-pokemon"},
              "names": [{"name": "Tackle", "language": {"name": "en"}}],
              "stat_changes": [],
              "meta": {
                "ailment": {"name": "none"},
                "category": {"name": "damage"},
                "min_hits": null,
                "max_hits": null,
                "drain": 0,
                "healing": 0,
                "crit_rate": 0,
                "ailment_chance": 0,
                "flinch_chance": 0,
                "stat_chance": 0
              }
            }
            """);

        map.put("https://pokeapi.co/api/v2/move/94", """
            {
              "id": 94,
              "name": "psychic",
              "accuracy": 100,
              "pp": 10,
              "priority": 0,
              "power": 90,
              "damage_class": {"name": "special"},
              "type": {"name": "psychic"},
              "target": {"name": "selected-pokemon"},
              "names": [{"name": "Psychic", "language": {"name": "en"}}],
              "stat_changes": [],
              "meta": {
                "ailment": {"name": "none"},
                "category": {"name": "damage"},
                "min_hits": null,
                "max_hits": null,
                "drain": 0,
                "healing": 0,
                "crit_rate": 0,
                "ailment_chance": 0,
                "flinch_chance": 0,
                "stat_chance": 0
              }
            }
            """);

        map.put("https://pokeapi.co/api/v2/move/851", """
            {
              "id": 851,
              "name": "tera-blast",
              "accuracy": 100,
              "pp": 10,
              "priority": 0,
              "power": 80,
              "damage_class": {"name": "special"},
              "type": {"name": "normal"},
              "target": {"name": "selected-pokemon"},
              "names": [{"name": "Tera Blast", "language": {"name": "en"}}],
              "stat_changes": [],
              "meta": null
            }
            """);

        map.put("https://pokeapi.co/api/v2/pokemon-species?limit=2000&offset=0", """
            {
              "results": [
                {"name": "mr-mime", "url": "https://pokeapi.co/api/v2/pokemon-species/122/"},
                {"name": "deoxys", "url": "https://pokeapi.co/api/v2/pokemon-species/386/"}
              ]
            }
            """);

        map.put("https://pokeapi.co/api/v2/pokemon-species/122", """
            {
              "id": 122,
              "name": "mr-mime",
              "names": [{"name": "Mr. Mime", "language": {"name": "en"}}],
              "varieties": [
                {"is_default": true, "pokemon": {"name": "mr-mime", "url": "https://pokeapi.co/api/v2/pokemon/122/"}},
                {"is_default": false, "pokemon": {"name": "mr-mime-galar", "url": "https://pokeapi.co/api/v2/pokemon/10168/"}}
              ]
            }
            """);

        map.put("https://pokeapi.co/api/v2/pokemon/122", """
            {
              "id": 122,
              "name": "mr-mime",
              "is_default": true,
              "types": [
                {"slot": 1, "type": {"name": "psychic"}},
                {"slot": 2, "type": {"name": "fairy"}}
              ],
              "stats": [
                {"base_stat": 40, "stat": {"name": "hp"}},
                {"base_stat": 45, "stat": {"name": "attack"}},
                {"base_stat": 65, "stat": {"name": "defense"}},
                {"base_stat": 100, "stat": {"name": "special-attack"}},
                {"base_stat": 120, "stat": {"name": "special-defense"}},
                {"base_stat": 90, "stat": {"name": "speed"}}
              ],
              "abilities": [
                {"is_hidden": false, "slot": 2, "ability": {"name": "filter"}}
              ],
              "moves": [
                {
                  "move": {"name": "psychic"},
                  "version_group_details": [
                    {"level_learned_at": 32, "move_learn_method": {"name": "level-up"}}
                  ]
                }
              ]
            }
            """);

        map.put("https://pokeapi.co/api/v2/pokemon-species/386", """
            {
              "id": 386,
              "name": "deoxys",
              "names": [{"name": "Deoxys", "language": {"name": "en"}}],
              "varieties": [
                {"is_default": true, "pokemon": {"name": "deoxys-normal", "url": "https://pokeapi.co/api/v2/pokemon/386/"}},
                {"is_default": false, "pokemon": {"name": "deoxys-attack", "url": "https://pokeapi.co/api/v2/pokemon/10001/"}}
              ]
            }
            """);

        map.put("https://pokeapi.co/api/v2/pokemon/386", """
            {
              "id": 386,
              "name": "deoxys-normal",
              "is_default": true,
              "types": [
                {"slot": 1, "type": {"name": "psychic"}}
              ],
              "stats": [
                {"base_stat": 50, "stat": {"name": "hp"}},
                {"base_stat": 150, "stat": {"name": "attack"}},
                {"base_stat": 50, "stat": {"name": "defense"}},
                {"base_stat": 150, "stat": {"name": "special-attack"}},
                {"base_stat": 50, "stat": {"name": "special-defense"}},
                {"base_stat": 150, "stat": {"name": "speed"}}
              ],
              "abilities": [
                {"is_hidden": false, "slot": 1, "ability": {"name": "pressure"}}
              ],
              "moves": [
                {
                  "move": {"name": "tera-blast"},
                  "version_group_details": [
                    {"level_learned_at": 1, "move_learn_method": {"name": "level-up"}}
                  ]
                },
                {
                  "move": {"name": "psychic"},
                  "version_group_details": [
                    {"level_learned_at": 25, "move_learn_method": {"name": "level-up"}}
                  ]
                },
                {
                  "move": {"name": "tackle"},
                  "version_group_details": [
                    {"level_learned_at": 1, "move_learn_method": {"name": "level-up"}}
                  ]
                }
              ]
            }
            """);

        return map;
    }
}
