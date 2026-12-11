package com.pokemon.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Persistent local disk cache (default {@code .pokeapi-cache/}) storing raw PokéAPI v2
 * JSON payloads to honor PokéAPI's Fair Use Policy and prevent redundant requests.
 */
public final class PokeApiDiskCache
{
    public static final Path DEFAULT_CACHE_DIR = Path.of(".pokeapi-cache");

    private final Path cacheDir;

    public PokeApiDiskCache()
    {
        this(DEFAULT_CACHE_DIR);
    }

    public PokeApiDiskCache(Path cacheDir)
    {
        this.cacheDir = Objects.requireNonNull(cacheDir, "cacheDir must not be null");
    }

    public Path getCacheDir()
    {
        return cacheDir;
    }

    public Optional<String> read(String cacheKey) throws IOException
    {
        Path file = resolvePath(cacheKey);
        if (!Files.isRegularFile(file))
        {
            return Optional.empty();
        }
        String content = Files.readString(file, StandardCharsets.UTF_8);
        return content.isBlank() ? Optional.empty() : Optional.of(content);
    }

    public void write(String cacheKey, String jsonPayload) throws IOException
    {
        Objects.requireNonNull(jsonPayload, "jsonPayload must not be null");
        Path file = resolvePath(cacheKey);
        Path parent = file.getParent();
        if (parent != null)
        {
            Files.createDirectories(parent);
        }
        Files.writeString(file, jsonPayload, StandardCharsets.UTF_8);
    }

    public Path resolvePath(String cacheKey)
    {
        Objects.requireNonNull(cacheKey, "cacheKey must not be null");
        String trimmed = cacheKey.replaceAll("^/+|/+$", "");
        if (trimmed.isEmpty())
        {
            throw new IllegalArgumentException("cacheKey must not be blank");
        }
        String sanitized = trimmed.replace('?', '_').replace('&', '_').replace('=', '_');
        if (!sanitized.endsWith(".json"))
        {
            sanitized = sanitized + ".json";
        }
        return cacheDir.resolve(sanitized);
    }
}
