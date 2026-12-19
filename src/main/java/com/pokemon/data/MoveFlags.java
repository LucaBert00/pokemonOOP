package com.pokemon.data;

import com.pokemon.effects.MoveCategory;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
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
        POWDER_SPORE,
        HEALING,
        HITS_AIRBORNE,
        HITS_UNDERGROUND,
        HITS_UNDERWATER
    }

    private static final Map<String, Set<MoveFlag>> FLAGS = buildFlags();
    private static final Set<String>                STATUS_SLUGS = buildStatusSlugs();
    private static final Set<String>                SECONDARY_SLUGS = buildSecondarySlugs();

    private MoveFlags() { }

    private static Set<String> buildStatusSlugs()
    {
        Set<String> set = new HashSet<>();
        for (MoveEntry entry : Catalog.loadMovesFromClasspath())
        {
            if (entry.damageClass() == MoveCategory.STATUS)
            {
                set.add(entry.slug());
            }
        }
        return Collections.unmodifiableSet(set);
    }

    private static Set<String> buildSecondarySlugs()
    {
        Set<String> set = new HashSet<>();
        for (MoveEntry entry : Catalog.loadMovesFromClasspath())
        {
            MoveMeta meta = entry.meta();
            if (entry.damageClass() != MoveCategory.STATUS && meta != null)
            {
                boolean hasAilment = meta.ailment() != null && !"none".equals(meta.ailment())
                    && meta.ailmentChance() > 0;
                boolean hasFlinch = meta.flinchChance() > 0;
                boolean hasStat = !entry.statChanges().isEmpty() && meta.statChance() > 0;
                if (hasAilment || hasFlinch || hasStat)
                {
                    set.add(entry.slug());
                }
            }
        }
        return Collections.unmodifiableSet(set);
    }

    private static Map<String, Set<MoveFlag>> buildFlags()
    {
        Map<String, EnumSet<MoveFlag>> map = new LinkedHashMap<>();

        // Canonical counters vs. semi-invulnerable states (ADR-0004 §5)
        add(map, MoveFlag.HITS_AIRBORNE,
            "thunder", "hurricane", "gust", "twister",
            "sky-uppercut", "smack-down", "thousand-arrows");
        add(map, MoveFlag.HITS_UNDERGROUND,
            "earthquake", "magnitude", "fissure");
        add(map, MoveFlag.HITS_UNDERWATER,
            "surf", "whirlpool");

        // PUNCH (Iron Fist)
        add(map, MoveFlag.PUNCH,
            "bullet-punch", "comet-punch", "dizzy-punch", "double-iron-bash", "drain-punch",
            "dynamic-punch", "fire-punch", "focus-punch", "hammer-arm", "headlong-rush",
            "ice-hammer", "ice-punch", "jet-punch", "mach-punch", "mega-punch",
            "meteor-mash", "plasma-fists", "power-up-punch", "rage-fist", "shadow-punch",
            "sky-uppercut", "surging-strikes", "thunder-punch", "wicked-blow");

        // BITE (Strong Jaw)
        add(map, MoveFlag.BITE,
            "bite", "crunch", "fire-fang", "fishious-rend", "hyper-fang",
            "ice-fang", "jaw-lock", "poison-fang", "psychic-fangs", "thunder-fang");

        // SLICING (Sharpness)
        add(map, MoveFlag.SLICING,
            "aerial-ace", "air-cutter", "air-slash", "aqua-cutter", "behemoth-blade",
            "bitter-blade", "ceaseless-edge", "cross-poison", "cut", "fury-cutter",
            "kowtow-cleave", "leaf-blade", "night-slash", "population-bomb", "psyblade",
            "psycho-cut", "razor-leaf", "razor-shell", "sacred-sword", "secret-sword",
            "slash", "solar-blade", "stone-axe", "x-scissor");

        // AURA_PULSE (Mega Launcher)
        add(map, MoveFlag.AURA_PULSE,
            "aura-sphere", "dark-pulse", "dragon-pulse", "heal-pulse", "origin-pulse",
            "terrain-pulse", "water-pulse");

        // SOUND (Soundproof, Punk Rock, Liquid Voice)
        add(map, MoveFlag.SOUND,
            "alluring-voice", "boomburst", "bug-buzz", "chatter", "clanging-scales",
            "clangorous-soul", "confide", "disarming-voice", "echoed-voice", "eerie-spell",
            "grass-whistle", "growl", "heal-bell", "howl", "hyper-voice",
            "metal-sound", "noble-roar", "overdrive", "parting-shot", "perish-song",
            "psychic-noise", "relic-song", "roar", "round", "screech",
            "sing", "snarl", "snore", "sparkling-aria", "supersonic",
            "torch-song", "uproar");

        // WIND (Wind Rider, Wind Power)
        add(map, MoveFlag.WIND,
            "aeroblast", "air-cutter", "bleakwind-storm", "blizzard", "fairy-wind",
            "gust", "heat-wave", "hurricane", "icy-wind", "petal-blizzard",
            "sandsear-storm", "sandstorm", "springtide-storm", "tailwind", "twister",
            "whirlwind", "wildbolt-storm");

        // RECOIL (Reckless, Rock Head)
        add(map, MoveFlag.RECOIL,
            "brave-bird", "chloroblast", "double-edge", "flare-blitz", "head-charge",
            "head-smash", "high-jump-kick", "jump-kick", "light-of-ruin", "mind-blown",
            "steel-beam", "submission", "take-down", "volt-tackle", "wave-crash",
            "wild-charge", "wood-hammer");

        // BULLET_BALL_BOMB (Bulletproof)
        add(map, MoveFlag.BULLET_BALL_BOMB,
            "acid-spray", "aura-sphere", "barrage", "beak-blast", "bullet-seed",
            "egg-bomb", "electro-ball", "energy-ball", "focus-blast", "gyro-ball",
            "ice-ball", "magnet-bomb", "mist-ball", "mud-bomb", "octazooka",
            "pollen-puff", "pyro-ball", "rock-blast", "rock-wrecker", "searing-shot",
            "seed-bomb", "shadow-ball", "sludge-bomb", "syrup-bomb", "weather-ball",
            "zap-cannon");

        // EXPLOSION (Damp)
        add(map, MoveFlag.EXPLOSION,
            "explosion", "mind-blown", "misty-explosion", "self-destruct");

        // POWDER_SPORE (Overcoat)
        add(map, MoveFlag.POWDER_SPORE,
            "cotton-spore", "magic-powder", "poison-powder", "powder",
            "rage-powder", "sleep-powder", "spore", "stun-spore");

        // HEALING (Triage)
        add(map, MoveFlag.HEALING,
            "absorb", "bitter-blade", "drain-punch", "draining-kiss", "giga-drain",
            "heal-order", "heal-pulse", "horn-leech", "leech-life", "matcha-gotcha",
            "mega-drain", "milk-drink", "moonlight", "morning-sun", "oblivion-wing",
            "parabolic-charge", "recover", "rest", "roost", "shore-up",
            "slack-off", "soft-boiled", "strength-sap", "synthesis", "wish");

        // CONTACT (Tough Claws, Static, Flame Body, Poison Point, Rough Skin, Iron Barbs, etc.)
        add(map, MoveFlag.CONTACT,
            "tackle", "scratch", "quick-attack", "vine-whip", "body-slam",
            "fury-attack", "karate-chop", "triple-kick", "jump-kick", "cross-chop",
            "double-edge", "struggle", "guillotine", "endeavor", "counter",
            "giga-impact", "fly", "dig", "dive",
            "pound", "slam", "stomp", "headbutt", "horn-attack",
            "take-down", "thrash", "bite", "crunch", "peck",
            "drill-peck", "wing-attack", "cut", "slash",
            "fire-punch", "ice-punch", "thunder-punch", "mega-punch", "mega-kick",
            "rolling-kick", "submission", "low-kick", "seismic-toss",
            "wrap", "bind", "clamp", "constrict", "fury-swipes",
            "double-slap", "comet-punch", "iron-tail", "extreme-speed",
            "mach-punch", "bullet-punch", "aqua-jet", "shadow-sneak",
            "sucker-punch", "brick-break", "close-combat", "superpower",
            "drain-punch", "sky-uppercut", "dynamic-punch", "aerial-ace",
            "brave-bird", "acrobatics", "u-turn", "volt-tackle",
            "wild-charge", "flare-blitz", "flame-charge", "waterfall",
            "liquidation", "leaf-blade", "wood-hammer", "power-whip",
            "shadow-claw", "night-slash", "x-scissor", "megahorn",
            "leech-life", "dragon-claw", "outrage", "play-rough",
            "poison-jab", "zen-headbutt", "iron-head", "meteor-mash",
            "heavy-slam", "rock-smash", "knock-off", "pursuit",
            "feint-attack", "spark", "thunder-fang", "ice-fang",
            "fire-fang", "facade", "return", "frustration",
            "hyper-fang", "super-fang", "astonish", "fake-out",
            "covet", "thief", "pluck", "bug-bite",
            "flame-wheel", "crush-claw", "metal-claw", "steel-wing", "nuzzle",
            "draining-kiss", "grass-knot", "petal-dance", "trump-card", "wring-out",
            "high-jump-kick", "head-smash", "head-charge", "wave-crash",
            "poison-fang", "psychic-fangs", "jaw-lock", "fishious-rend",
            "aqua-cutter", "bitter-blade", "ceaseless-edge", "cross-poison",
            "fury-cutter", "kowtow-cleave", "population-bomb", "razor-shell",
            "sacred-sword", "solar-blade", "stone-axe", "dizzy-punch",
            "double-iron-bash", "focus-punch", "hammer-arm", "headlong-rush",
            "ice-hammer", "jet-punch", "plasma-fists", "power-up-punch",
            "rage-fist", "shadow-punch", "surging-strikes", "wicked-blow",
            "horn-leech", "bounce", "rapid-spin", "trailblaze", "flip-turn",
            "first-impression", "lunge", "skitter-smack", "throat-chop",
            "lash-out", "darkest-lariat", "foul-play", "crunch", "dragon-rush",
            "dragon-tail", "breaking-swipe", "glaive-rush", "outrage",
            "zing-zap", "plasma-fists", "body-press", "drain-punch",
            "low-sweep", "revenge", "vital-throw", "circle-throw",
            "blaze-kick", "fire-lash", "flame-wheel", "heat-crash",
            "acrobatics", "dual-wingbeat", "drill-peck", "pluck",
            "shadow-claw", "phantom-force", "poltergeist", "astonish",
            "bullet-seed", "trop-kick", "power-whip", "trailblaze",
            "ice-spinner", "icicle-crash", "triple-axel", "avalanche",
            "giga-impact", "double-hit", "tail-slap", "last-resort",
            "cross-poison", "poison-tail", "gunk-shot", "zen-headbutt",
            "psychic-fangs", "accelerock", "head-smash", "rock-climb",
            "gyro-ball", "heavy-slam", "smart-strike", "steel-roller",
            "aqua-tail", "crabhammer", "razor-shell", "waterfall",
            "spirit-break", "play-rough");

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

    public static Set<MoveFlag> forSlug(String slug)
    {
        if (slug == null || slug.isBlank()) { return Set.of(); }
        return FLAGS.getOrDefault(slug.trim().toLowerCase(Locale.ROOT), Set.of());
    }

    public static Set<MoveFlag> forMoveName(String displayName)
    {
        return forSlug(toSlug(displayName));
    }

    public static boolean hasFlag(String slug, MoveFlag flag)
    {
        return forSlug(slug).contains(flag);
    }

    public static boolean isStatusMoveSlug(String slug)
    {
        return slug != null && STATUS_SLUGS.contains(slug.trim().toLowerCase(Locale.ROOT));
    }

    public static boolean hasSecondaryEffect(String slug)
    {
        return slug != null && SECONDARY_SLUGS.contains(slug.trim().toLowerCase(Locale.ROOT));
    }

    public static String toSlug(String name)
    {
        if (name == null || name.isBlank()) { return ""; }
        return name.trim()
            .toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", "-")
            .replaceAll("^-+|-+$", "");
    }

    public static Set<String> allSlugs()
    {
        return FLAGS.keySet();
    }
}
