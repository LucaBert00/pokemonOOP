package com.pokemon.data;

/** Raw PokéAPI base stats for a cataloged Pokémon Form. */
public record BaseStats(
    int hp,
    int attack,
    int defense,
    int spAttack,
    int spDefense,
    int speed
)
{
}
