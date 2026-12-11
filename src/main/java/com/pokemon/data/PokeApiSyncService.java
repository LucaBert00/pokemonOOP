package com.pokemon.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Fetches and normalizes PokéAPI v2 resources via {@link PokeApiClient} into
 * the locked ADR-0002 JSON snapshot files ({@code abilities.json}, {@code moves.json},
 * {@code pokemon.json}).
 */
public final class PokeApiSyncService
{
    public static final Path DEFAULT_OUTPUT_DIR = Path.of("src/main/resources/data");
    private static final String DEFAULT_SOURCE = "pokeapi-v2";
    private static final String OVERRIDES_FILE = "curated-overrides.json";

    private static final Gson PRETTY_GSON = new GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls()
        .disableHtmlEscaping()
        .create();

    public record SyncReport(
        int speciesCount,
        int moveCount,
        int abilityCount,
        int playableMoveCount,
        Path outputDir
    )
    {
    }

    private record AbilitiesEnvelope(int schemaVersion, String source, String syncedAt, List<AbilityEntry> abilities)
    {
    }

    private record MovesEnvelope(int schemaVersion, String source, String syncedAt, List<MoveEntry> moves)
    {
    }

    private record PokemonEnvelope(int schemaVersion, String source, String syncedAt, List<PokemonEntry> pokemon)
    {
    }

    public SyncReport sync(Path cacheDir, Path outputDir, Integer maxSpecies, boolean applyOverrides)
        throws IOException, InterruptedException
    {
        return sync(new PokeApiClient(cacheDir), outputDir, maxSpecies, applyOverrides);
    }

    public SyncReport sync(PokeApiClient client, Path outputDir, Integer maxSpecies, boolean applyOverrides)
        throws IOException, InterruptedException
    {
        Objects.requireNonNull(client, "client must not be null");
        Objects.requireNonNull(outputDir, "outputDir must not be null");

        Map<String, PokeApiNormalizer.CuratedPokemonOverride> overrides = applyOverrides
            ? loadOverrides(outputDir)
            : Map.of();

        // 1. Abilities
        List<Integer> abilityIds = client.listResourceIds("ability", 500);
        Map<String, AbilityEntry> abilitiesBySlug = new LinkedHashMap<>();
        for (int id : abilityIds)
        {
            Optional<AbilityEntry> entry = PokeApiNormalizer.normalizeAbility(client.fetchAbility(id));
            entry.ifPresent(a -> abilitiesBySlug.putIfAbsent(a.slug(), a));
        }
        List<AbilityEntry> abilities = abilitiesBySlug.values().stream()
            .sorted(Comparator.comparingInt(AbilityEntry::id))
            .toList();

        // 2. Moves
        List<Integer> moveIds = client.listResourceIds("move", 1500);
        Map<String, MoveEntry> movesBySlug = new LinkedHashMap<>();
        for (int id : moveIds)
        {
            Optional<MoveEntry> entry = PokeApiNormalizer.normalizeMove(client.fetchMove(id));
            entry.ifPresent(m -> movesBySlug.putIfAbsent(m.slug(), m));
        }
        List<MoveEntry> moves = movesBySlug.values().stream()
            .sorted(Comparator.comparingInt(MoveEntry::id))
            .toList();

        // Classify moves using MoveRegistry's hybrid DSL compiler without mutating runtime state
        Map<String, CompilationStatus> moveStatusBySlug = classifyMoves(moves);
        int playableMoves = (int) moveStatusBySlug.values().stream()
            .filter(s -> s != CompilationStatus.UNSUPPORTED)
            .count();

        // 3. Species -> Default Mechanical Form
        List<Integer> speciesIds = client.listResourceIds("pokemon-species", 2000);
        if (maxSpecies != null)
        {
            if (maxSpecies <= 0)
            {
                throw new IllegalArgumentException("maxSpecies must be > 0, got " + maxSpecies);
            }
            if (speciesIds.size() > maxSpecies)
            {
                speciesIds = speciesIds.subList(0, maxSpecies);
            }
        }

        Set<String> validAbilitySlugs = abilitiesBySlug.keySet();
        Set<String> activeAbilitySlugs = AbilityRegistry.activeKeys();
        List<PokemonEntry> pokemon = new ArrayList<>(speciesIds.size());

        for (int speciesId : speciesIds)
        {
            JsonObject speciesRaw = client.fetchPokemonSpecies(speciesId);
            int defaultPokemonId = PokeApiNormalizer.resolveDefaultPokemonId(speciesRaw);
            JsonObject pokemonRaw = client.fetchPokemon(defaultPokemonId);
            String formSlug = pokemonRaw.get("name").getAsString().trim().toLowerCase(Locale.ROOT);

            PokemonEntry entry = PokeApiNormalizer.normalizePokemon(
                speciesRaw,
                pokemonRaw,
                movesBySlug,
                moveStatusBySlug,
                validAbilitySlugs,
                activeAbilitySlugs,
                overrides.get(formSlug)
            );
            pokemon.add(entry);
        }

        // Validate full snapshot against Catalog invariants before writing to disk
        String syncedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        String abilitiesJson = PRETTY_GSON.toJson(
            new AbilitiesEnvelope(Catalog.SUPPORTED_SCHEMA_VERSION, DEFAULT_SOURCE, syncedAt, abilities)) + "\n";
        String movesJson = PRETTY_GSON.toJson(
            new MovesEnvelope(Catalog.SUPPORTED_SCHEMA_VERSION, DEFAULT_SOURCE, syncedAt, moves)) + "\n";
        String pokemonJson = PRETTY_GSON.toJson(
            new PokemonEnvelope(Catalog.SUPPORTED_SCHEMA_VERSION, DEFAULT_SOURCE, syncedAt, pokemon)) + "\n";

        Catalog validated = Catalog.load(
            new StringReader(pokemonJson),
            new StringReader(movesJson),
            new StringReader(abilitiesJson)
        );

        Files.createDirectories(outputDir);
        Files.writeString(outputDir.resolve("abilities.json"), abilitiesJson, StandardCharsets.UTF_8);
        Files.writeString(outputDir.resolve("moves.json"), movesJson, StandardCharsets.UTF_8);
        Files.writeString(outputDir.resolve("pokemon.json"), pokemonJson, StandardCharsets.UTF_8);

        return new SyncReport(
            validated.getPokemon().size(),
            validated.getMoves().size(),
            validated.getAbilities().size(),
            playableMoves,
            outputDir
        );
    }

    private static Map<String, CompilationStatus> classifyMoves(List<MoveEntry> moves)
    {
        Map<String, CompiledMove> compiled = MoveRegistry.loadCatalog(moves);
        Map<String, CompilationStatus> statuses = new HashMap<>(compiled.size());
        for (Map.Entry<String, CompiledMove> entry : compiled.entrySet())
        {
            statuses.put(entry.getKey(), entry.getValue().status());
        }
        return statuses;
    }

    private static Map<String, PokeApiNormalizer.CuratedPokemonOverride> loadOverrides(Path outputDir) throws IOException
    {
        Path fileOnDisk = outputDir.resolve(OVERRIDES_FILE);
        if (Files.isRegularFile(fileOnDisk))
        {
            try (Reader reader = Files.newBufferedReader(fileOnDisk, StandardCharsets.UTF_8))
            {
                return parseOverrides(reader);
            }
        }
        InputStream stream = PokeApiSyncService.class.getClassLoader().getResourceAsStream("data/" + OVERRIDES_FILE);
        if (stream != null)
        {
            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8))
            {
                return parseOverrides(reader);
            }
        }
        return Map.of();
    }

    private static Map<String, PokeApiNormalizer.CuratedPokemonOverride> parseOverrides(Reader reader)
    {
        JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
        JsonObject overridesObj = root.getAsJsonObject("overrides");
        if (overridesObj == null)
        {
            return Map.of();
        }
        Map<String, PokeApiNormalizer.CuratedPokemonOverride> result = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : overridesObj.entrySet())
        {
            JsonObject spec = entry.getValue().getAsJsonObject();
            String abilitySlug = spec.has("abilitySlug") && !spec.get("abilitySlug").isJsonNull()
                ? spec.get("abilitySlug").getAsString()
                : null;
            List<String> moves = new ArrayList<>();
            if (spec.has("moves") && spec.get("moves").isJsonArray())
            {
                for (JsonElement m : spec.getAsJsonArray("moves"))
                {
                    moves.add(m.getAsString());
                }
            }
            result.put(entry.getKey(), new PokeApiNormalizer.CuratedPokemonOverride(abilitySlug, moves));
        }
        return result;
    }
}
