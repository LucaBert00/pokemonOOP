package com.pokemon.data;

/** Normalized catalog record for a Pokémon Ability from {@code abilities.json}. */
public record AbilityEntry(
    int id,
    String slug,
    String displayName,
    String shortEffect
)
{
}
