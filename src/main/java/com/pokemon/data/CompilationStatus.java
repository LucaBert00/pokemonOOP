package com.pokemon.data;

/** Three-tier classification for moves resolved by the Hybrid DSL Move Compiler (ADR-0003). */
public enum CompilationStatus
{
    CURATED,
    COMPILED,
    UNSUPPORTED
}
