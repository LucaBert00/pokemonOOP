package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.abilities.AbilityHooks;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.MajorStatus;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.effects.Flinch;
import com.pokemon.targets.Defender;
import java.io.Reader;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Central registry loading the normalized JSON ability catalog ({@code data/abilities.json}),
 * binding holder-aware declarative hook bundles (ADR-0005) for Active Abilities, and representing
 * all other catalog abilities as non-null Passive Catalog {@link Ability} instances.
 */
public class AbilityRegistry {

    private static final Map<String, Consumer<Ability.Builder>> ACTIVE_BUILDERS = createActiveBuilders();
    private static final Map<String, Ability>                   REGISTRY        = loadCatalog(Catalog.loadAbilitiesFromClasspath());

    private static Map<String, Consumer<Ability.Builder>> createActiveBuilders() {
        Map<String, Consumer<Ability.Builder>> map = new LinkedHashMap<>();

        // ── 1. Entry Hooks (Intimidate + 4 Weather Setters) ───────────────────
        map.put("intimidate", b -> b.onEntry(ctx -> {
            if (!ctx.opponent().isFainted()) {
                System.out.println("  " + ctx.holder().getName() + "'s Intimidate cuts "
                    + ctx.opponent().getName() + "'s Attack!");
                AbilityHooks.applyStatStageChange(
                    ctx.battle(), ctx.opponent(), ctx.holder(), Stat.ATTACK, -1, true);
            }
        }));
        map.put("drizzle",      b -> b.onEntry(AbilityHooks.setWeatherOnEntry(Weather.RAIN)));
        map.put("drought",      b -> b.onEntry(AbilityHooks.setWeatherOnEntry(Weather.SUN)));
        map.put("sand-stream",  b -> b.onEntry(AbilityHooks.setWeatherOnEntry(Weather.SANDSTORM)));
        map.put("snow-warning", b -> b.onEntry(AbilityHooks.setWeatherOnEntry(Weather.SNOW)));

        // ── Weather Suppression (ADR-0004 / #56) ──────────────────────────────
        map.put("cloud-nine", b -> b.negatesWeather(true));
        map.put("air-lock",   b -> b.negatesWeather(true));

        // ── 2. Type Immunity & Absorb Hooks ───────────────────────────────────
        map.put("levitate", b -> b.onIncomingMoveIntercept((ctx, move) -> {
            if (move.moveElement() != Element.GROUND) {
                return false;
            }
            System.out.println("  " + ctx.holder().getName() + "'s Levitate makes Ground moves miss!");
            return true;
        }));
        map.put("water-absorb",  b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForHeal(Element.WATER, 4)));
        map.put("volt-absorb",   b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForHeal(Element.ELECTRIC, 4)));
        map.put("flash-fire",    b -> b
            .onIncomingMoveIntercept((ctx, move) -> {
                if (move.moveElement() != Element.FIRE) {
                    return false;
                }
                ctx.holder().setFlashFireBoosted(true);
                System.out.println("  " + ctx.holder().getName()
                    + "'s Flash Fire raised the power of its Fire-type moves!");
                return true;
            })
            .modifyOutgoingPower((ctx, move, power) ->
                (move.moveElement() == Element.FIRE && ctx.holder().isFlashFireBoosted())
                    ? power * 1.5
                    : power));
        map.put("sap-sipper",    b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.GRASS, Stat.ATTACK, 1)));
        map.put("lightning-rod", b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.ELECTRIC, Stat.SP_ATTACK, 1)));
        map.put("storm-drain",   b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.WATER, Stat.SP_ATTACK, 1)));
        map.put("motor-drive",   b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.ELECTRIC, Stat.SPEED, 1)));

        // ── 3. Damage / Stat / Speed / Crit / Accuracy / Survival Modifiers ───
        map.put("blaze",    b -> b.modifyOutgoingPower(AbilityHooks.pinchBoost(Element.FIRE)));
        map.put("torrent",  b -> b.modifyOutgoingPower(AbilityHooks.pinchBoost(Element.WATER)));
        map.put("overgrow", b -> b.modifyOutgoingPower(AbilityHooks.pinchBoost(Element.GRASS)));
        map.put("swarm",    b -> b.modifyOutgoingPower(AbilityHooks.pinchBoost(Element.BUG)));

        map.put("chlorophyll", b -> b.modifyEffectiveStat(AbilityHooks.weatherSpeedDoubler(Weather.SUN)));
        map.put("swift-swim",  b -> b.modifyEffectiveStat(AbilityHooks.weatherSpeedDoubler(Weather.RAIN)));
        map.put("sand-rush",   b -> b
            .modifyEffectiveStat(AbilityHooks.weatherSpeedDoubler(Weather.SANDSTORM))
            .blocksWeatherChip((holder, weather) -> weather == Weather.SANDSTORM));
        map.put("slush-rush",  b -> b.modifyEffectiveStat(AbilityHooks.weatherSpeedDoubler(Weather.SNOW)));

        map.put("guts", b -> b
            .modifyEffectiveStat((holder, stat, weather, value) ->
                (stat == Stat.ATTACK && holder.hasMajorStatus()) ? value * 1.5 : value)
            .ignoresBurnAttackPenalty(true));
        map.put("technician", b -> b.modifyOutgoingPower((ctx, move, power) ->
            power <= 60.0 ? power * 1.5 : power));
        map.put("huge-power", b -> b.modifyEffectiveStat((holder, stat, weather, value) ->
            stat == Stat.ATTACK ? value * 2.0 : value));
        map.put("compound-eyes", b -> b.modifyAccuracy((ctx, move, mult) -> mult * 1.3));
        map.put("sniper",        b -> b.modifyCritMultiplier((ctx, move, critMult) -> 2.25));
        map.put("thick-fat",     b -> b.modifyIncomingDamage((ctx, move, damage) ->
            (move.moveElement() == Element.FIRE || move.moveElement() == Element.ICE)
                ? damage * 0.5
                : damage));
        map.put("marvel-scale",  b -> b.modifyEffectiveStat((holder, stat, weather, value) ->
            (stat == Stat.DEFENSE && holder.hasMajorStatus()) ? value * 1.5 : value));
        map.put("adaptability",  b -> b.modifyStab((ctx, move, stab) -> 2.0));
        map.put("sturdy",        b -> b
            .blocksOhko(ctx -> true)
            .survivesLethalHit(ctx -> ctx.holder().getCurrentHp() == ctx.holder().getMaxHp()));

        // ── 4. Status / Flinch / Stat-Drop Immunities ─────────────────────────
        map.put("clear-body",  b -> b.blocksStatDrop((ctx, sc) -> sc.isDrop() && sc.source() != ctx.holder()));
        map.put("inner-focus", b -> b
            .blocksFlinch(ctx -> true)
            .blocksStatDrop((ctx, sc) ->
                sc.fromAbility() && sc.isDrop() && sc.stat() == Stat.ATTACK && sc.source() != ctx.holder()));
        map.put("immunity",    b -> b.blocksStatus((ctx, status) ->
            status == MajorStatus.POISONED || status == MajorStatus.BADLY_POISONED));
        map.put("limber",      b -> b.blocksStatus((ctx, status) -> status == MajorStatus.PARALYZED));
        map.put("insomnia",    b -> b.blocksStatus((ctx, status) -> status == MajorStatus.ASLEEP));
        map.put("water-veil",  b -> b.blocksStatus((ctx, status) -> status == MajorStatus.BURNED));
        map.put("magma-armor", b -> b.blocksStatus((ctx, status) -> status == MajorStatus.FROZEN));
        map.put("own-tempo",   b -> b.blocksStatDrop((ctx, sc) ->
            sc.fromAbility() && sc.isDrop() && sc.stat() == Stat.ATTACK && sc.source() != ctx.holder()));

        // ── 5. On-Contact & On-Hit Reactions ──────────────────────────────────
        map.put("static",       b -> b.onContactTaken(AbilityHooks.contactStatusChance(MajorStatus.PARALYZED, 0.30)));
        map.put("flame-body",   b -> b.onContactTaken(AbilityHooks.contactStatusChance(MajorStatus.BURNED, 0.30)));
        map.put("poison-point", b -> b.onContactTaken(AbilityHooks.contactStatusChance(MajorStatus.POISONED, 0.30)));
        map.put("effect-spore", b -> b.onContactTaken((ctx, move) -> {
            Battler attacker = ctx.opponent();
            if (attacker.isFainted() || attacker.hasMajorStatus() || attacker.hasElement(Element.GRASS)) {
                return;
            }
            double roll = ctx.battle().getRandom().nextDouble();
            MajorStatus inflicted = MajorStatus.NONE;
            if (roll < 0.11) {
                inflicted = MajorStatus.ASLEEP;
            } else if (roll < 0.21) {
                inflicted = MajorStatus.PARALYZED;
            } else if (roll < 0.30) {
                inflicted = MajorStatus.POISONED;
            }
            if (inflicted != MajorStatus.NONE) {
                System.out.println("  " + ctx.holder().getName() + "'s Effect Spore activated!");
                AbilityHooks.applyMajorStatus(ctx.battle(), attacker, ctx.holder(), inflicted, false);
            }
        }));
        map.put("rough-skin", b -> b.onContactTaken((ctx, move) -> {
            Battler attacker = ctx.opponent();
            if (attacker.isFainted()) {
                return;
            }
            int chip = Math.max(1, attacker.getMaxHp() / 8);
            attacker.takeDamage(chip);
            System.out.printf("  %s was hurt by %s's Rough Skin! (-%d HP)%n",
                attacker.getName(), ctx.holder().getName(), chip);
        }));
        map.put("synchronize", b -> b.onStatusInflicted((ctx, status, source) -> {
            if (status != MajorStatus.BURNED
                && status != MajorStatus.PARALYZED
                && status != MajorStatus.POISONED
                && status != MajorStatus.BADLY_POISONED) {
                return;
            }
            if (source == ctx.holder() || source.isFainted() || source.hasMajorStatus()) {
                return;
            }
            ctx.battle().setSynchronizeActive(true);
            try {
                System.out.println("  " + ctx.holder().getName() + "'s Synchronize activated!");
                AbilityHooks.applyMajorStatus(ctx.battle(), source, ctx.holder(), status, false);
            } finally {
                ctx.battle().setSynchronizeActive(false);
            }
        }));
        map.put("stench", b -> b.onHitDealt((ctx, move, dmg) -> {
            if (dmg > 0 && !ctx.opponent().isFainted() && ctx.battle().getRandom().nextDouble() < 0.10) {
                new Flinch(new Defender()).apply(ctx.battle());
            }
        }));

        // ── 6. End-of-Round Hooks ─────────────────────────────────────────────
        map.put("speed-boost", b -> b.onEndOfTurn(ctx -> {
            if (!ctx.holder().isFainted() && !ctx.holder().isSwitchedInThisTurn()) {
                System.out.println("  " + ctx.holder().getName() + "'s Speed Boost!");
                AbilityHooks.applyStatStageChange(
                    ctx.battle(), ctx.holder(), ctx.holder(), Stat.SPEED, 1, true);
            }
        }));
        map.put("rain-dish",   b -> b.onEndOfTurn(AbilityHooks.weatherHealEndOfTurn(Weather.RAIN, 16)));
        map.put("ice-body",    b -> b.onEndOfTurn(AbilityHooks.weatherHealEndOfTurn(Weather.SNOW, 16)));
        map.put("shed-skin",   b -> b.onEndOfTurn(ctx -> {
            if (!ctx.holder().isFainted()
                && ctx.holder().hasMajorStatus()
                && ctx.battle().getRandom().nextDouble() < 0.30) {
                ctx.holder().clearStatus();
                System.out.println("  " + ctx.holder().getName() + "'s Shed Skin cured its status!");
            }
        }));
        map.put("poison-heal", b -> b.invertsPoisonDamage(true));

        return Collections.unmodifiableMap(map);
    }

    /** Returns an unmodifiable view of all cataloged ability slugs. */
    public static Set<String> keys() {
        return REGISTRY.keySet();
    }

    /** Returns an unmodifiable view of all Active Ability slugs wired with battle hooks. */
    public static Set<String> activeKeys() {
        return ACTIVE_BUILDERS.keySet();
    }

    /** Returns {@code true} if {@code slug} has active battle hooks registered. */
    public static boolean isActive(String slug) {
        return slug != null && ACTIVE_BUILDERS.containsKey(slug);
    }

    /**
     * Returns the {@link Ability} registered under {@code key} from the loaded JSON catalog
     * (either an Active Ability with hooks or a Passive Catalog Ability).
     *
     * @throws IllegalArgumentException if {@code key} is not in the loaded catalog
     */
    public static Ability get(String key) {
        Ability ability = key == null ? null : REGISTRY.get(key);
        if (ability == null) {
            throw new IllegalArgumentException("Unknown ability: " + key);
        }
        return ability;
    }

    /**
     * Resolves an ability slug for a Pokémon entry; returns {@link Ability#NONE} for null/blank,
     * registered catalog ability when present, or a passive fallback preserving {@code fallbackName}.
     */
    public static Ability resolve(String slug, String fallbackName) {
        if (slug == null || slug.isBlank()) {
            return Ability.NONE;
        }
        Ability registered = REGISTRY.get(slug);
        if (registered != null) {
            return registered;
        }
        String display = (fallbackName == null || fallbackName.isBlank()) ? slug : fallbackName;
        return Ability.passive(slug, display, "");
    }

    /** Binds a catalog of {@link AbilityEntry} items loaded from JSON into {@link Ability} instances. */
    public static Map<String, Ability> loadCatalog(List<AbilityEntry> entries) {
        Objects.requireNonNull(entries, "entries must not be null");
        Map<String, Ability> result = new LinkedHashMap<>(entries.size());
        for (AbilityEntry entry : entries) {
            result.put(entry.slug(), bind(entry));
        }
        return Collections.unmodifiableMap(result);
    }

    /** Convenience overload loading abilities directly from a JSON {@link Reader}. */
    public static Map<String, Ability> loadCatalog(Reader reader) {
        return loadCatalog(Catalog.loadAbilities(reader));
    }

    private static Ability bind(AbilityEntry entry) {
        String normalizedShortEffect = entry.shortEffect() == null ? "" : entry.shortEffect();
        if (REGISTRY != null) {
            Ability registered = REGISTRY.get(entry.slug());
            if (registered != null
                && registered.getName().equals(entry.displayName())
                && registered.getShortEffect().equals(normalizedShortEffect)) {
                return registered;
            }
        }
        Consumer<Ability.Builder> customizer = ACTIVE_BUILDERS.get(entry.slug());
        if (customizer != null) {
            Ability.Builder builder = Ability.builder(entry.slug(), entry.displayName(), normalizedShortEffect)
                .active(true);
            customizer.accept(builder);
            return builder.build();
        }
        return Ability.passive(entry.slug(), entry.displayName(), normalizedShortEffect);
    }
}
