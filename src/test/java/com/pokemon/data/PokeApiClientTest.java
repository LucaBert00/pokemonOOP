package com.pokemon.data;

import com.google.gson.JsonObject;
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

class PokeApiClientTest
{
    @TempDir
    Path tempDir;

    @Test
    void diskCachePreventsRedundantTransportRequests() throws Exception
    {
        Map<String, String> responses = new HashMap<>();
        responses.put("https://pokeapi.co/api/v2/pokemon/25",
            "{\"id\":25,\"name\":\"pikachu\"}");

        AtomicInteger calls = new AtomicInteger(0);
        PokeApiTransport transport = uri -> {
            calls.incrementAndGet();
            String body = responses.get(uri.toString());
            if (body == null)
            {
                throw new IOException("404 for " + uri);
            }
            return body;
        };

        PokeApiDiskCache cache = new PokeApiDiskCache(tempDir.resolve(".pokeapi-cache"));
        PokeApiClient client = new PokeApiClient(URI.create("https://pokeapi.co/api/v2/"), cache, transport);

        JsonObject first = client.fetchPokemon(25);
        assertEquals(25, first.get("id").getAsInt());
        assertEquals("pikachu", first.get("name").getAsString());
        assertEquals(1, calls.get(), "First fetch should hit transport once");

        // Second fetch on a fresh client sharing the same disk cache must make 0 transport calls
        PokeApiClient secondClient = new PokeApiClient(URI.create("https://pokeapi.co/api/v2/"), cache, transport);
        JsonObject second = secondClient.fetchPokemon(25);
        assertEquals("pikachu", second.get("name").getAsString());
        assertEquals(1, calls.get(), "Cached response must prevent redundant network calls");
        assertTrue(Files.exists(tempDir.resolve(".pokeapi-cache/pokemon/25.json")));
    }

    @Test
    void listResourceIdsFiltersOutNonMainSeriesEntriesAbove10000() throws Exception
    {
        String indexPayload = """
            {
              "count": 4,
              "results": [
                {"name": "bulbasaur", "url": "https://pokeapi.co/api/v2/pokemon-species/1/"},
                {"name": "pikachu", "url": "https://pokeapi.co/api/v2/pokemon-species/25/"},
                {"name": "deoxys-attack", "url": "https://pokeapi.co/api/v2/pokemon/10001/"}
              ]
            }
            """;

        PokeApiDiskCache cache = new PokeApiDiskCache(tempDir.resolve(".pokeapi-cache"));
        PokeApiClient client = new PokeApiClient(
            URI.create("https://pokeapi.co/api/v2/"),
            cache,
            uri -> indexPayload
        );

        List<Integer> ids = client.listResourceIds("pokemon-species", 2000);
        assertEquals(List.of(1, 25), ids);
    }
}
