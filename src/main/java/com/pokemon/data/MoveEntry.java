package com.pokemon.data;

import com.pokemon.battle.Element;
import com.pokemon.effects.MoveCategory;
import java.util.List;

/** Normalized catalog record for a move from {@code moves.json}. */
public record MoveEntry(
    int id,
    String slug,
    String displayName,
    Element element,
    MoveCategory damageClass,
    Integer power,
    Integer accuracy,
    int pp,
    int priority,
    String target,
    MoveMeta meta,
    List<StatChange> statChanges
)
{
    public MoveEntry
    {
        statChanges = statChanges == null ? List.of() : List.copyOf(statChanges);
    }
}
