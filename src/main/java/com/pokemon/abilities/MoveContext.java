package com.pokemon.abilities;

import com.pokemon.battle.Element;
import com.pokemon.data.MoveFlags.MoveFlag;
import com.pokemon.effects.MoveCategory;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable move metadata snapshot passed to holder-aware Ability hooks during move resolution.
 */
public record MoveContext(
    String moveSlug,
    Element moveElement,
    MoveCategory category,
    double basePower,
    Set<MoveFlag> flags
) {
    public MoveContext {
        moveSlug = moveSlug == null ? "" : moveSlug;
        Objects.requireNonNull(moveElement, "moveElement must not be null");
        Objects.requireNonNull(category, "category must not be null");
        flags = flags == null ? Set.of() : Set.copyOf(flags);
    }

    public boolean hasFlag(MoveFlag flag) {
        return flags.contains(flag);
    }
}
