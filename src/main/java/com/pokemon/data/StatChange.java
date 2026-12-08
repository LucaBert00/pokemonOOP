package com.pokemon.data;

/** Normalized PokéAPI stat change delta attached to a {@link MoveEntry}. */
public record StatChange(
    String stat,
    int change
)
{
}
