package com.pokemon.battle;

import java.util.Locale;

/**
 * The seven battle stats that track transient {@code [-6, +6]} stat stages on a {@link Battler}.
 */
public enum Stat
{
    ATTACK("attack", "Attack", false),
    DEFENSE("defense", "Defense", false),
    SP_ATTACK("special-attack", "Sp. Atk", false),
    SP_DEFENSE("special-defense", "Sp. Def", false),
    SPEED("speed", "Speed", false),
    ACCURACY("accuracy", "accuracy", true),
    EVASION("evasion", "evasion", true);

    private final String  slug;
    private final String  displayName;
    private final boolean accuracyBased;

    Stat(String slug, String displayName, boolean accuracyBased)
    {
        this.slug          = slug;
        this.displayName   = displayName;
        this.accuracyBased = accuracyBased;
    }

    public String  slug()            { return slug; }
    public String  displayName()     { return displayName; }
    public boolean isAccuracyBased() { return accuracyBased; }

    /** Resolves a PokéAPI stat slug (e.g. {@code "special-attack"}) to its {@link Stat}, or {@code null}. */
    public static Stat fromSlug(String slug)
    {
        if (slug == null || slug.isBlank())
        {
            return null;
        }
        String normalized = slug.trim().toLowerCase(Locale.ROOT);
        for (Stat stat : values())
        {
            if (stat.slug.equals(normalized))
            {
                return stat;
            }
        }
        return null;
    }
}
