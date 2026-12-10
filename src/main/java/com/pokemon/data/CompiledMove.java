package com.pokemon.data;

import com.pokemon.api.IMove;
import java.util.Objects;

/**
 * Result of resolving a cataloged move through the Hybrid DSL Move Compiler (ADR-0003).
 */
public record CompiledMove(
    String slug,
    String displayName,
    IMove move,
    int pp,
    CompilationStatus status
)
{
    public CompiledMove
    {
        Objects.requireNonNull(slug, "slug must not be null");
        Objects.requireNonNull(displayName, "displayName must not be null");
        Objects.requireNonNull(move, "move must not be null");
        Objects.requireNonNull(status, "status must not be null");
        if (slug.isBlank())
        {
            throw new IllegalArgumentException("slug must not be blank");
        }
        if (displayName.isBlank())
        {
            throw new IllegalArgumentException("displayName must not be blank");
        }
        if (pp < 0)
        {
            throw new IllegalArgumentException("pp must be >= 0, got " + pp);
        }
    }

    /** True when the move has full battle mechanics ({@link CompilationStatus#CURATED} or {@link CompilationStatus#COMPILED}). */
    public boolean isPlayable()
    {
        return status != CompilationStatus.UNSUPPORTED;
    }
}
