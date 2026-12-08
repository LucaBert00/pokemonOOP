package com.pokemon.data;

/** Normalized PokéAPI move metadata block for a {@link MoveEntry}. */
public record MoveMeta(
    String category,
    String ailment,
    int ailmentChance,
    Integer minHits,
    Integer maxHits,
    int drain,
    int healing,
    int critRate,
    int flinchChance,
    int statChance
)
{
}
