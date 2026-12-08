package com.pokemon.data;

import com.pokemon.battle.Element;
import java.util.List;

/** Normalized catalog record for a playable Pokémon Form from {@code pokemon.json}. */
public record PokemonEntry(
    int speciesId,
    String speciesSlug,
    String formSlug,
    boolean isDefaultForm,
    String displayName,
    List<Element> types,
    BaseStats baseStats,
    String abilitySlug,
    List<String> moves
)
{
    public PokemonEntry
    {
        types = types == null ? List.of() : List.copyOf(types);
        moves = moves == null ? List.of() : List.copyOf(moves);
    }
}
