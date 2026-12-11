package com.pokemon.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PokéAPI v2 client built on Java 27 {@link HttpClient} + Gson with persistent
 * {@link PokeApiDiskCache} backing and injectable {@link PokeApiTransport}.
 */
public final class PokeApiClient
{
    public static final URI DEFAULT_BASE_URI = URI.create("https://pokeapi.co/api/v2/");
    public static final int MAX_MAIN_SERIES_ID = 10_000;
    private static final Pattern TRAILING_ID_PATTERN = Pattern.compile("/(\\d+)/?$");

    private final URI              baseUri;
    private final PokeApiDiskCache cache;
    private final PokeApiTransport transport;

    public PokeApiClient(Path cacheDir)
    {
        this(DEFAULT_BASE_URI, new PokeApiDiskCache(cacheDir), defaultHttpTransport());
    }

    public PokeApiClient(URI baseUri, PokeApiDiskCache cache, PokeApiTransport transport)
    {
        this.baseUri   = normalizeBaseUri(Objects.requireNonNull(baseUri, "baseUri must not be null"));
        this.cache     = Objects.requireNonNull(cache, "cache must not be null");
        this.transport = Objects.requireNonNull(transport, "transport must not be null");
    }

    public static PokeApiTransport defaultHttpTransport()
    {
        HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(15))
            .build();

        return uri -> {
            HttpRequest request = HttpRequest.newBuilder(uri)
                .GET()
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("User-Agent", "PokemonOOP-CatalogSync/1.0 (https://github.com/LucaBert00/pokemonOOP)")
                .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200)
            {
                throw new IOException("PokéAPI HTTP " + response.statusCode() + " for " + uri);
            }
            return response.body();
        };
    }

    public String fetchRaw(String relativeEndpoint) throws IOException, InterruptedException
    {
        String normalizedEndpoint = relativeEndpoint.replaceAll("^/+", "");
        Optional<String> cached = cache.read(normalizedEndpoint);
        if (cached.isPresent())
        {
            return cached.get();
        }

        URI targetUri = baseUri.resolve(normalizedEndpoint);
        String body = transport.get(targetUri);
        if (body == null || body.isBlank())
        {
            throw new IOException("Empty PokéAPI response for " + targetUri);
        }
        cache.write(normalizedEndpoint, body);
        return body;
    }

    public JsonObject fetchJson(String relativeEndpoint) throws IOException, InterruptedException
    {
        String raw = fetchRaw(relativeEndpoint);
        return JsonParser.parseString(raw).getAsJsonObject();
    }

    /** Lists main-series numeric resource IDs (< 10001) from a paginated PokéAPI index endpoint. */
    public List<Integer> listResourceIds(String resourceName, int limit) throws IOException, InterruptedException
    {
        JsonObject index = fetchJson(resourceName + "?limit=" + limit + "&offset=0");
        JsonArray results = index.getAsJsonArray("results");
        if (results == null)
        {
            return List.of();
        }

        List<Integer> ids = new ArrayList<>(results.size());
        for (JsonElement elem : results)
        {
            JsonObject item = elem.getAsJsonObject();
            String url = item.get("url").getAsString();
            int id = extractIdFromUrl(url);
            if (id > 0 && id <= MAX_MAIN_SERIES_ID)
            {
                ids.add(id);
            }
        }
        Collections.sort(ids);
        return ids;
    }

    public JsonObject fetchPokemonSpecies(int speciesId) throws IOException, InterruptedException
    {
        return fetchJson("pokemon-species/" + speciesId);
    }

    public JsonObject fetchPokemon(int pokemonId) throws IOException, InterruptedException
    {
        return fetchJson("pokemon/" + pokemonId);
    }

    public JsonObject fetchMove(int moveId) throws IOException, InterruptedException
    {
        return fetchJson("move/" + moveId);
    }

    public JsonObject fetchAbility(int abilityId) throws IOException, InterruptedException
    {
        return fetchJson("ability/" + abilityId);
    }

    public static int extractIdFromUrl(String url)
    {
        Matcher matcher = TRAILING_ID_PATTERN.matcher(url.trim());
        if (!matcher.find())
        {
            throw new IllegalArgumentException("Cannot extract numeric ID from PokéAPI URL: " + url);
        }
        return Integer.parseInt(matcher.group(1));
    }

    private static URI normalizeBaseUri(URI uri)
    {
        String text = uri.toString();
        return text.endsWith("/") ? uri : URI.create(text + "/");
    }
}
