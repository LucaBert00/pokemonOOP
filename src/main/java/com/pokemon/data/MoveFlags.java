package com.pokemon.data;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable static move-flag registry under {@code schemaVersion: 1} (ADR-0005 §3).
 * Shared by semi-invulnerable target bypasses (ADR-0004 §5) and holder-aware Ability hooks.
 */
public final class MoveFlags
{
    public enum MoveFlag
    {
        CONTACT,
        PUNCH,
        BITE,
        SLICING,
        AURA_PULSE,
        SOUND,
        WIND,
        RECOIL,
        BULLET_BALL_BOMB,
        EXPLOSION,
        HITS_AIRBORNE,
        HITS_UNDERGROUND,
        HITS_UNDERWATER
    }

    private static final Map<String, Set<MoveFlag>> FLAGS = buildFlags();

    private MoveFlags() { }

    private static Map<String, Set<MoveFlag>> buildFlags()
    {
        Map<String, EnumSet<MoveFlag>> map = new LinkedHashMap<>();

        // Canonical counters vs. InvulnerabilityState.AIRBORNE (Fly / Bounce)
        add(map, MoveFlag.HITS_AIRBORNE,
            "thunder", "hurricane", "gust", "twister",
            "sky-uppercut", "smack-down", "thousand-arrows");

        // Canonical counters vs. InvulnerabilityState.UNDERGROUND (Dig)
        add(map, MoveFlag.HITS_UNDERGROUND,
            "earthquake", "magnitude", "fissure");

        // Canonical counters vs. InvulnerabilityState.UNDERWATER (Dive)
        add(map, MoveFlag.HITS_UNDERWATER,
            "surf", "whirlpool");

        Map<String, Set<MoveFlag>> immutable = new LinkedHashMap<>(map.size());
        for (Map.Entry<String, EnumSet<MoveFlag>> e : map.entrySet())
        {
            immutable.put(e.getKey(), Collections.unmodifiableSet(e.getValue()));
        }
        return Collections.unmodifiableMap(immutable);
    }

    private static void add(Map<String, EnumSet<MoveFlag>> map, MoveFlag flag, String... slugs)
    {
        for (String slug : slugs)
        {
            map.computeIfAbsent(slug, k -> EnumSet.noneOf(MoveFlag.class)).add(flag);
        }
    }

    /** Returns the immutable flag set for a canonical kebab-case move slug (empty when unflagged). */
    public static Set<MoveFlag> forSlug(String slug)
    {
        if (slug == null || slug.isBlank())
        {
            return Set.of();
        }
        return FLAGS.getOrDefault(slug.trim().toLowerCase(Locale.ROOT), Set.of());
    }

    /** Convenience lookup converting a move display name (e.g. "Sky Uppercut") to its canonical slug. */
    public static Set<MoveFlag> forMoveName(String displayName)
    {
        return forSlug(toSlug(displayName));
    }

    /** Normalizes a move display name or slug to canonical lowercase ASCII kebab-case. */
    public static String toSlug(String name)
    {
        if (name == null || name.isBlank())
        {
            return "";
        }
        return name.trim()
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\s+", "-")
            .replaceAll("[^a-z0-9-]", "");
    }

    /** Returns every canonical move slug registered in this table (for catalog integrity tests). */
    public static Set<String> allSlugs()
    {
        return FLAGS.keySet();
    }
}
