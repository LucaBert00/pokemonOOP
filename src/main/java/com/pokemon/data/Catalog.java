package com.pokemon.data;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable, validated view of the normalized JSON catalog
 * ({@code pokemon.json}, {@code moves.json}, {@code abilities.json}).
 */
public final class Catalog
{
    public static final int    SUPPORTED_SCHEMA_VERSION = 1;
    public static final String POKEMON_RESOURCE         = "data/pokemon.json";
    public static final String MOVES_RESOURCE           = "data/moves.json";
    public static final String ABILITIES_RESOURCE       = "data/abilities.json";

    private static final Gson GSON = new Gson();

    private final List<PokemonEntry>        pokemon;
    private final List<MoveEntry>           moves;
    private final List<AbilityEntry>        abilities;
    private final Map<String, PokemonEntry> pokemonByFormSlug;
    private final Map<String, PokemonEntry> pokemonBySpeciesSlug;
    private final Map<Integer, PokemonEntry> pokemonBySpeciesId;
    private final Map<String, PokemonEntry> pokemonByDisplayName;
    private final Map<String, MoveEntry>    movesBySlug;
    private final Map<String, AbilityEntry> abilitiesBySlug;

    private Catalog(
        List<PokemonEntry> pokemon,
        List<MoveEntry> moves,
        List<AbilityEntry> abilities,
        Map<String, PokemonEntry> pokemonByFormSlug,
        Map<String, PokemonEntry> pokemonBySpeciesSlug,
        Map<Integer, PokemonEntry> pokemonBySpeciesId,
        Map<String, PokemonEntry> pokemonByDisplayName,
        Map<String, MoveEntry> movesBySlug,
        Map<String, AbilityEntry> abilitiesBySlug)
    {
        this.pokemon              = List.copyOf(pokemon);
        this.moves                = List.copyOf(moves);
        this.abilities            = List.copyOf(abilities);
        this.pokemonByFormSlug    = Collections.unmodifiableMap(pokemonByFormSlug);
        this.pokemonBySpeciesSlug = Collections.unmodifiableMap(pokemonBySpeciesSlug);
        this.pokemonBySpeciesId   = Collections.unmodifiableMap(pokemonBySpeciesId);
        this.pokemonByDisplayName = Collections.unmodifiableMap(pokemonByDisplayName);
        this.movesBySlug          = Collections.unmodifiableMap(movesBySlug);
        this.abilitiesBySlug      = Collections.unmodifiableMap(abilitiesBySlug);
    }

    /** Loads the bundled classpath Snapshot under {@code src/main/resources/data/}. */
    public static Catalog loadFromClasspath()
    {
        try (Reader pokemonReader   = openResource(POKEMON_RESOURCE);
             Reader movesReader     = openResource(MOVES_RESOURCE);
             Reader abilitiesReader = openResource(ABILITIES_RESOURCE))
        {
            return load(pokemonReader, movesReader, abilitiesReader);
        }
        catch (IOException e)
        {
            throw new IllegalStateException("Failed to close catalog resource stream", e);
        }
    }

    /** Loads and validates only {@code moves.json} from the classpath Snapshot. */
    public static List<MoveEntry> loadMovesFromClasspath()
    {
        try (Reader movesReader = openResource(MOVES_RESOURCE))
        {
            return loadMoves(movesReader);
        }
        catch (IOException e)
        {
            throw new IllegalStateException("Failed to close catalog resource stream", e);
        }
    }

    /** Parses and validates a {@code moves.json} document from a reader. */
    public static List<MoveEntry> loadMoves(Reader movesReader)
    {
        Objects.requireNonNull(movesReader, "movesReader must not be null");
        return List.copyOf(parseMoves(movesReader).values());
    }

    /** Loads and validates only {@code abilities.json} from the classpath Snapshot. */
    public static List<AbilityEntry> loadAbilitiesFromClasspath()
    {
        try (Reader abilitiesReader = openResource(ABILITIES_RESOURCE))
        {
            return loadAbilities(abilitiesReader);
        }
        catch (IOException e)
        {
            throw new IllegalStateException("Failed to close catalog resource stream", e);
        }
    }

    /** Parses and validates an {@code abilities.json} document from a reader. */
    public static List<AbilityEntry> loadAbilities(Reader abilitiesReader)
    {
        Objects.requireNonNull(abilitiesReader, "abilitiesReader must not be null");
        return List.copyOf(parseAbilities(abilitiesReader).values());
    }

    /** Loads a normalized catalog snapshot from a filesystem directory. */
    public static Catalog loadFromDirectory(Path dir)
    {
        Objects.requireNonNull(dir, "dir must not be null");
        try (Reader pokemonReader   = Files.newBufferedReader(dir.resolve("pokemon.json"), StandardCharsets.UTF_8);
             Reader movesReader     = Files.newBufferedReader(dir.resolve("moves.json"), StandardCharsets.UTF_8);
             Reader abilitiesReader = Files.newBufferedReader(dir.resolve("abilities.json"), StandardCharsets.UTF_8))
        {
            return load(pokemonReader, movesReader, abilitiesReader);
        }
        catch (IOException e)
        {
            throw new IllegalArgumentException("Failed to read catalog directory " + dir + ": " + e.getMessage(), e);
        }
    }

    /** Parses and validates all three catalog JSON documents from readers. */
    public static Catalog load(Reader pokemonReader, Reader movesReader, Reader abilitiesReader)
    {
        Objects.requireNonNull(pokemonReader, "pokemonReader must not be null");
        Objects.requireNonNull(movesReader, "movesReader must not be null");
        Objects.requireNonNull(abilitiesReader, "abilitiesReader must not be null");

        Map<String, AbilityEntry> abilitiesBySlug = parseAbilities(abilitiesReader);
        List<AbilityEntry> abilitiesList = List.copyOf(abilitiesBySlug.values());

        Map<String, MoveEntry> movesBySlug = parseMoves(movesReader);
        List<MoveEntry> movesList = List.copyOf(movesBySlug.values());

        PokemonEnvelope pokemonEnv = parseEnvelope(pokemonReader, PokemonEnvelope.class, "pokemon.json");
        validateEnvelope(pokemonEnv.schemaVersion, pokemonEnv.source, pokemonEnv.pokemon, "pokemon.json");

        Map<String, PokemonEntry> pokemonByFormSlug    = new LinkedHashMap<>();
        Map<String, PokemonEntry> pokemonBySpeciesSlug = new LinkedHashMap<>();
        Map<Integer, PokemonEntry> pokemonBySpeciesId  = new LinkedHashMap<>();
        Map<String, PokemonEntry> pokemonByDisplayName = new LinkedHashMap<>();

        for (PokemonEntry entry : pokemonEnv.pokemon)
        {
            if (entry == null)
            {
                throw new IllegalArgumentException("Null entry in pokemon.json");
            }
            requireNonBlank(entry.formSlug(), "pokemon.formSlug");
            requireNonBlank(entry.speciesSlug(), "pokemon.speciesSlug");
            requireNonBlank(entry.displayName(), "pokemon.displayName");
            if (entry.speciesId() <= 0)
            {
                throw new IllegalArgumentException("Invalid speciesId for " + entry.formSlug() + ": " + entry.speciesId());
            }
            if (entry.types().isEmpty() || entry.types().stream().anyMatch(Objects::isNull))
            {
                throw new IllegalArgumentException("Invalid types for pokemon: " + entry.formSlug());
            }
            if (entry.baseStats() == null)
            {
                throw new IllegalArgumentException("Missing baseStats for pokemon: " + entry.formSlug());
            }
            if (entry.moves().isEmpty())
            {
                throw new IllegalArgumentException("Empty moves list for pokemon: " + entry.formSlug());
            }
            for (String moveSlug : entry.moves())
            {
                if (moveSlug == null || !movesBySlug.containsKey(moveSlug))
                {
                    throw new IllegalArgumentException(
                        "Pokemon " + entry.formSlug() + " references unknown move: " + moveSlug);
                }
            }
            if (entry.abilitySlug() != null && !entry.abilitySlug().isBlank()
                && !abilitiesBySlug.containsKey(entry.abilitySlug()))
            {
                throw new IllegalArgumentException(
                    "Pokemon " + entry.formSlug() + " references unknown ability: " + entry.abilitySlug());
            }
            if (pokemonByFormSlug.put(entry.formSlug(), entry) != null)
            {
                throw new IllegalArgumentException("Duplicate pokemon formSlug: " + entry.formSlug());
            }
            if (entry.isDefaultForm())
            {
                if (pokemonBySpeciesSlug.put(entry.speciesSlug(), entry) != null)
                {
                    throw new IllegalArgumentException("Duplicate default form for speciesSlug: " + entry.speciesSlug());
                }
                if (pokemonBySpeciesId.put(entry.speciesId(), entry) != null)
                {
                    throw new IllegalArgumentException("Duplicate default form for speciesId: " + entry.speciesId());
                }
            }
            pokemonByDisplayName.putIfAbsent(entry.displayName().toLowerCase(Locale.ROOT), entry);
        }

        return new Catalog(
            pokemonEnv.pokemon,
            movesList,
            abilitiesList,
            pokemonByFormSlug,
            pokemonBySpeciesSlug,
            pokemonBySpeciesId,
            pokemonByDisplayName,
            movesBySlug,
            abilitiesBySlug
        );
    }

    private static Map<String, MoveEntry> parseMoves(Reader movesReader)
    {
        MovesEnvelope movesEnv = parseEnvelope(movesReader, MovesEnvelope.class, "moves.json");
        validateEnvelope(movesEnv.schemaVersion, movesEnv.source, movesEnv.moves, "moves.json");

        Map<String, MoveEntry> movesBySlug = new LinkedHashMap<>();
        for (MoveEntry entry : movesEnv.moves)
        {
            if (entry == null)
            {
                throw new IllegalArgumentException("Null entry in moves.json");
            }
            requireNonBlank(entry.slug(), "move.slug");
            requireNonBlank(entry.displayName(), "move.displayName");
            if (entry.id() <= 0)
            {
                throw new IllegalArgumentException("Invalid move id for " + entry.slug() + ": " + entry.id());
            }
            if (entry.element() == null)
            {
                throw new IllegalArgumentException("Missing or invalid element for move: " + entry.slug());
            }
            if (entry.damageClass() == null)
            {
                throw new IllegalArgumentException("Missing or invalid damageClass for move: " + entry.slug());
            }
            if (entry.pp() < 0)
            {
                throw new IllegalArgumentException("Negative pp for move: " + entry.slug());
            }
            if (movesBySlug.put(entry.slug(), entry) != null)
            {
                throw new IllegalArgumentException("Duplicate move slug: " + entry.slug());
            }
        }
        return movesBySlug;
    }

    private static Map<String, AbilityEntry> parseAbilities(Reader abilitiesReader)
    {
        AbilitiesEnvelope abilitiesEnv = parseEnvelope(abilitiesReader, AbilitiesEnvelope.class, "abilities.json");
        validateEnvelope(abilitiesEnv.schemaVersion, abilitiesEnv.source, abilitiesEnv.abilities, "abilities.json");

        Map<String, AbilityEntry> abilitiesBySlug = new LinkedHashMap<>();
        for (AbilityEntry entry : abilitiesEnv.abilities)
        {
            if (entry == null)
            {
                throw new IllegalArgumentException("Null entry in abilities.json");
            }
            requireNonBlank(entry.slug(), "ability.slug");
            requireNonBlank(entry.displayName(), "ability.displayName");
            if (entry.id() <= 0)
            {
                throw new IllegalArgumentException("Invalid ability id for " + entry.slug() + ": " + entry.id());
            }
            if (abilitiesBySlug.put(entry.slug(), entry) != null)
            {
                throw new IllegalArgumentException("Duplicate ability slug: " + entry.slug());
            }
        }
        return abilitiesBySlug;
    }

    public List<PokemonEntry> getPokemon()
    {
        return pokemon;
    }

    public List<MoveEntry> getMoves()
    {
        return moves;
    }

    public List<AbilityEntry> getAbilities()
    {
        return abilities;
    }

    public Optional<PokemonEntry> findPokemonByFormSlug(String formSlug)
    {
        if (formSlug == null)
        {
            return Optional.empty();
        }
        return Optional.ofNullable(pokemonByFormSlug.get(formSlug.trim()));
    }

    public Optional<PokemonEntry> findPokemonBySpeciesSlug(String speciesSlug)
    {
        if (speciesSlug == null)
        {
            return Optional.empty();
        }
        return Optional.ofNullable(pokemonBySpeciesSlug.get(speciesSlug.trim()));
    }

    public Optional<PokemonEntry> findPokemonBySpeciesId(int speciesId)
    {
        return Optional.ofNullable(pokemonBySpeciesId.get(speciesId));
    }

    public Optional<PokemonEntry> findPokemonByDisplayName(String displayName)
    {
        if (displayName == null)
        {
            return Optional.empty();
        }
        return Optional.ofNullable(pokemonByDisplayName.get(displayName.trim().toLowerCase(Locale.ROOT)));
    }

    /** Resolves a Pokémon by formSlug, speciesSlug, numeric speciesId, or case-insensitive displayName. */
    public Optional<PokemonEntry> findPokemon(String query)
    {
        if (query == null || query.isBlank())
        {
            return Optional.empty();
        }
        String trimmed = query.trim();
        Optional<PokemonEntry> byForm = findPokemonByFormSlug(trimmed);
        if (byForm.isPresent())
        {
            return byForm;
        }
        Optional<PokemonEntry> bySpecies = findPokemonBySpeciesSlug(trimmed);
        if (bySpecies.isPresent())
        {
            return bySpecies;
        }
        try
        {
            int id = Integer.parseInt(trimmed);
            Optional<PokemonEntry> byId = findPokemonBySpeciesId(id);
            if (byId.isPresent())
            {
                return byId;
            }
        }
        catch (NumberFormatException ignored)
        {
            // Fall through to case-insensitive displayName lookup.
        }
        return findPokemonByDisplayName(trimmed);
    }

    public Optional<MoveEntry> findMove(String slug)
    {
        if (slug == null)
        {
            return Optional.empty();
        }
        return Optional.ofNullable(movesBySlug.get(slug.trim()));
    }

    public Optional<AbilityEntry> findAbility(String slug)
    {
        if (slug == null)
        {
            return Optional.empty();
        }
        return Optional.ofNullable(abilitiesBySlug.get(slug.trim()));
    }

    private static Reader openResource(String resourcePath)
    {
        InputStream stream = Catalog.class.getClassLoader().getResourceAsStream(resourcePath);
        if (stream == null)
        {
            throw new IllegalStateException("Catalog resource not found on classpath: " + resourcePath);
        }
        return new InputStreamReader(stream, StandardCharsets.UTF_8);
    }

    private static <T> T parseEnvelope(Reader reader, Class<T> type, String label)
    {
        try
        {
            T parsed = GSON.fromJson(reader, type);
            if (parsed == null)
            {
                throw new IllegalArgumentException("Empty JSON document: " + label);
            }
            return parsed;
        }
        catch (JsonParseException e)
        {
            throw new IllegalArgumentException("Malformed JSON in " + label + ": " + e.getMessage(), e);
        }
    }

    private static void validateEnvelope(Integer schemaVersion, String source, List<?> items, String label)
    {
        if (schemaVersion == null || schemaVersion != SUPPORTED_SCHEMA_VERSION)
        {
            throw new IllegalArgumentException(
                "Unsupported schemaVersion in " + label + ": expected " + SUPPORTED_SCHEMA_VERSION
                    + ", got " + schemaVersion);
        }
        if (source == null || source.isBlank())
        {
            throw new IllegalArgumentException("Missing source in " + label);
        }
        if (items == null)
        {
            throw new IllegalArgumentException("Missing collection array in " + label);
        }
    }

    private static void requireNonBlank(String value, String fieldName)
    {
        if (value == null || value.isBlank())
        {
            throw new IllegalArgumentException("Missing or blank required field: " + fieldName);
        }
    }

    private static final class PokemonEnvelope
    {
        Integer            schemaVersion;
        String             source;
        String             syncedAt;
        List<PokemonEntry> pokemon;
    }

    private static final class MovesEnvelope
    {
        Integer         schemaVersion;
        String          source;
        String          syncedAt;
        List<MoveEntry> moves;
    }

    private static final class AbilitiesEnvelope
    {
        Integer            schemaVersion;
        String             source;
        String             syncedAt;
        List<AbilityEntry> abilities;
    }
}
