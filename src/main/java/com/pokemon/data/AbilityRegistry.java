package com.pokemon.data;

import com.pokemon.abilities.Ability;
import com.pokemon.abilities.AbilityContext;
import com.pokemon.abilities.AbilityHooks;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.MajorStatus;
import com.pokemon.battle.Party;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.data.MoveFlags.MoveFlag;
import com.pokemon.effects.Flinch;
import com.pokemon.effects.MoveCategory;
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
 * Central registry loading {@code data/abilities.json}, binding holder-aware declarative
 * hook bundles (ADR-0005) for all 215 Fase 6 Active Abilities, and representing all 100
 * Fase 7+ catalog abilities as non-null Passive Catalog {@link Ability} instances.
 */
public class AbilityRegistry
{
    private static final Map<String, Consumer<Ability.Builder>> ACTIVE_BUILDERS = createActiveBuilders();
    private static final Map<String, Ability>                   REGISTRY        = loadCatalog(Catalog.loadAbilitiesFromClasspath());

    private static Map<String, Consumer<Ability.Builder>> createActiveBuilders()
    {
        Map<String, Consumer<Ability.Builder>> map = new LinkedHashMap<>();

        registerEntryAndWeather(map);
        registerTypeImmunityAndAbsorb(map);
        registerDamageAndPowerModifiers(map);
        registerDefenseAndSurvival(map);
        registerStatusFlinchAndStatGuards(map);
        registerContactHitKoAndEot(map);
        registerPriorityAccuracyBypassAndField(map);

        return Collections.unmodifiableMap(map);
    }

    // ── 1. Entry, Weather Setters, Weather Suppression & Weather Synergy ─────

    private static void registerEntryAndWeather(Map<String, Consumer<Ability.Builder>> map)
    {
        map.put("intimidate", b -> b.onEntry(ctx -> {
            if (!ctx.opponent().isFainted())
            {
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
        map.put("orichalcum-pulse", b -> b
            .onEntry(AbilityHooks.setWeatherOnEntry(Weather.SUN))
            .modifyEffectiveStat((h, s, w, v) ->
                (s == Stat.ATTACK && w == Weather.SUN) ? v * 1.3333 : v));

        map.put("download", b -> b.onEntry(ctx -> {
            if (ctx.opponent().isFainted()) { return; }
            Stat boost = ctx.opponent().getDefense() < ctx.opponent().getSpDefense()
                ? Stat.ATTACK : Stat.SP_ATTACK;
            System.out.println("  " + ctx.holder().getName() + "'s Download activated!");
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), boost, 1, true);
        }));
        map.put("intrepid-sword",   b -> b.onEntry(AbilityHooks.oncePerBattleEntryBoost(Stat.ATTACK, 1)));
        map.put("dauntless-shield", b -> b.onEntry(AbilityHooks.oncePerBattleEntryBoost(Stat.DEFENSE, 1)));
        map.put("supersweet-syrup", b -> b.onEntry(ctx -> {
            if (ctx.holder().isOncePerBattleAbilityUsed() || ctx.opponent().isFainted()) { return; }
            ctx.holder().markOncePerBattleAbilityUsed();
            System.out.println("  " + ctx.holder().getName() + "'s Supersweet Syrup lowers evasion!");
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.opponent(), ctx.holder(), Stat.EVASION, -1, true);
        }));
        map.put("special-order", b -> b.onEntry(ctx -> {
            System.out.println("  " + ctx.holder().getName() + "'s Special Order activated!");
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.SP_ATTACK, 1, true);
        }));
        map.put("anticipation", b -> b.onEntry(ctx -> {
            if (ctx.opponent().isFainted()) { return; }
            for (com.pokemon.api.IMove m : ctx.opponent().getMoves())
            {
                if (m instanceof com.pokemon.moves.Move mv)
                {
                    String slug = MoveFlags.toSlug(mv.getName());
                    boolean dangerous = MoveFlags.hasFlag(slug, MoveFlag.EXPLOSION)
                        || slug.equals("fissure") || slug.equals("guillotine")
                        || slug.equals("horn-drill") || slug.equals("sheer-cold")
                        || (!MoveFlags.isStatusMoveSlug(slug)
                            && TypeChart.getEffectiveness(mv.getElement(), ctx.holder().getElements()) > 1.0);
                    if (dangerous)
                    {
                        System.out.println("  " + ctx.holder().getName() + " shuddered in anticipation!");
                        return;
                    }
                }
            }
        }));
        map.put("forewarn", b -> b.onEntry(ctx -> {
            if (ctx.opponent().isFainted() || ctx.opponent().getMoves().isEmpty()) { return; }
            com.pokemon.api.IMove first = ctx.opponent().getMoves().get(0);
            String name = (first instanceof com.pokemon.moves.Move mv) ? mv.getName() : "a move";
            System.out.println("  " + ctx.holder().getName() + "'s Forewarn alerted it to " + name + "!");
        }));
        map.put("mega-sol", b -> b.modifyOutgoingPower((ctx, move, p) -> {
            if (ctx.battle().getEffectiveWeather() == Weather.SUN) { return p; }
            if (move.moveElement() == Element.FIRE) { return p * 1.5; }
            if (move.moveElement() == Element.WATER) { return p * 0.5; }
            return p;
        }));

        // Weather suppression
        map.put("cloud-nine", b -> b.negatesWeather(true));
        map.put("air-lock",   b -> b.negatesWeather(true));

        // Weather speed / accuracy / power / EOT / immunity
        map.put("chlorophyll", b -> b.modifyEffectiveStat(AbilityHooks.weatherSpeedDoubler(Weather.SUN)));
        map.put("swift-swim",  b -> b.modifyEffectiveStat(AbilityHooks.weatherSpeedDoubler(Weather.RAIN)));
        map.put("sand-rush",   b -> b
            .modifyEffectiveStat(AbilityHooks.weatherSpeedDoubler(Weather.SANDSTORM))
            .blocksWeatherChip((h, w) -> w == Weather.SANDSTORM));
        map.put("slush-rush",  b -> b.modifyEffectiveStat(AbilityHooks.weatherSpeedDoubler(Weather.SNOW)));
        map.put("sand-veil",   b -> b
            .modifyAccuracy((ctx, move, mult) ->
                (ctx.holder() == ctx.battle().getDefender() && ctx.battle().getEffectiveWeather() == Weather.SANDSTORM)
                    ? mult * 0.8 : mult)
            .blocksWeatherChip((h, w) -> w == Weather.SANDSTORM));
        map.put("snow-cloak",  b -> b
            .modifyAccuracy((ctx, move, mult) ->
                (ctx.holder() == ctx.battle().getDefender() && ctx.battle().getEffectiveWeather() == Weather.SNOW)
                    ? mult * 0.8 : mult));
        map.put("sand-force",  b -> b
            .modifyOutgoingPower((ctx, move, p) ->
                (ctx.battle().getEffectiveWeather() == Weather.SANDSTORM
                    && (move.moveElement() == Element.ROCK || move.moveElement() == Element.GROUND || move.moveElement() == Element.STEEL))
                    ? p * 1.3 : p)
            .blocksWeatherChip((h, w) -> w == Weather.SANDSTORM));
        map.put("solar-power", b -> b
            .modifyEffectiveStat((h, s, w, v) -> (s == Stat.SP_ATTACK && w == Weather.SUN) ? v * 1.5 : v)
            .onEndOfTurn(ctx -> {
                Battler h = ctx.holder();
                if (!h.isFainted() && ctx.battle().getEffectiveWeather() == Weather.SUN)
                {
                    int dmg = Math.max(1, h.getMaxHp() / 8);
                    h.takeDamage(dmg);
                    System.out.printf("  %s lost %d HP to Solar Power!%n", h.getName(), dmg);
                }
            }));
        map.put("rain-dish", b -> b.onEndOfTurn(AbilityHooks.weatherHealEndOfTurn(Weather.RAIN, 16)));
        map.put("ice-body",  b -> b.onEndOfTurn(AbilityHooks.weatherHealEndOfTurn(Weather.SNOW, 16)));
        map.put("leaf-guard", b -> b.blocksStatus((ctx, st) -> ctx.battle().getEffectiveWeather() == Weather.SUN));
        map.put("hydration",  b -> b.onEndOfTurn(ctx -> {
            if (!ctx.holder().isFainted() && ctx.holder().hasMajorStatus()
                && ctx.battle().getEffectiveWeather() == Weather.RAIN)
            {
                ctx.holder().clearStatus();
                System.out.println("  " + ctx.holder().getName() + "'s Hydration cured its status!");
            }
        }));
        map.put("overcoat", b -> b
            .blocksWeatherChip((h, w) -> w == Weather.SANDSTORM)
            .onIncomingMoveIntercept(AbilityHooks.immuneToFlag(MoveFlag.POWDER_SPORE, "powder moves")));
        map.put("sand-spit", b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            if (dmg > 0 && ctx.battle().getWeather() != Weather.SANDSTORM)
            {
                ctx.battle().setWeather(Weather.SANDSTORM);
                System.out.println("  " + ctx.holder().getName() + "'s Sand Spit kicked up a sandstorm!");
            }
        }));
        map.put("dry-skin", b -> b
            .onIncomingMoveIntercept(AbilityHooks.absorbElementForHeal(Element.WATER, 4))
            .modifyIncomingDamage((ctx, move, d) -> move.moveElement() == Element.FIRE ? d * 1.25 : d)
            .onEndOfTurn(ctx -> {
                Battler h = ctx.holder();
                if (h.isFainted()) { return; }
                Weather w = ctx.battle().getEffectiveWeather();
                if (w == Weather.RAIN && h.getCurrentHp() < h.getMaxHp())
                {
                    int heal = Math.max(1, h.getMaxHp() / 8);
                    h.restoreHp(heal);
                    System.out.printf("  %s's Dry Skin restored %d HP!%n", h.getName(), heal);
                }
                else if (w == Weather.SUN)
                {
                    int dmg = Math.max(1, h.getMaxHp() / 8);
                    h.takeDamage(dmg);
                    System.out.printf("  %s was hurt by the harsh sunlight! (-%d HP)%n", h.getName(), dmg);
                }
            }));
    }

    // ── 2. Type / Flag Immunities & Absorb Hooks ─────────────────────────────

    private static void registerTypeImmunityAndAbsorb(Map<String, Consumer<Ability.Builder>> map)
    {
        map.put("levitate", b -> b.onIncomingMoveIntercept((ctx, move) -> {
            if (move.moveElement() != Element.GROUND) { return false; }
            System.out.println("  " + ctx.holder().getName() + "'s Levitate makes Ground moves miss!");
            return true;
        }));
        map.put("eelevate", b -> b
            .onIncomingMoveIntercept((ctx, move) -> {
                if (move.moveElement() != Element.GROUND) { return false; }
                System.out.println("  " + ctx.holder().getName() + "'s Eelevate makes Ground moves miss!");
                return true;
            })
            .onKoDealt((ctx, move) -> {
                if (!ctx.holder().isFainted())
                {
                    Stat best = AbilityHooks.highestNonHpStat(ctx.holder());
                    AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), best, 1, true);
                }
            }));
        map.put("water-absorb",    b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForHeal(Element.WATER, 4)));
        map.put("volt-absorb",     b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForHeal(Element.ELECTRIC, 4)));
        map.put("earth-eater",     b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForHeal(Element.GROUND, 4)));
        map.put("sap-sipper",      b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.GRASS, Stat.ATTACK, 1)));
        map.put("lightning-rod",   b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.ELECTRIC, Stat.SP_ATTACK, 1)));
        map.put("storm-drain",     b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.WATER, Stat.SP_ATTACK, 1)));
        map.put("motor-drive",     b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.ELECTRIC, Stat.SPEED, 1)));
        map.put("well-baked-body", b -> b.onIncomingMoveIntercept(AbilityHooks.absorbElementForStatBoost(Element.FIRE, Stat.DEFENSE, 2)));
        map.put("flash-fire", b -> b
            .onIncomingMoveIntercept((ctx, move) -> {
                if (move.moveElement() != Element.FIRE) { return false; }
                ctx.holder().setFlashFireBoosted(true);
                System.out.println("  " + ctx.holder().getName() + "'s Flash Fire raised the power of its Fire-type moves!");
                return true;
            })
            .modifyOutgoingPower((ctx, move, p) ->
                (move.moveElement() == Element.FIRE && ctx.holder().isFlashFireBoosted()) ? p * 1.5 : p));
        map.put("wind-rider", b -> b.onIncomingMoveIntercept((ctx, move) -> {
            if (!move.hasFlag(MoveFlag.WIND)) { return false; }
            System.out.println("  " + ctx.holder().getName() + "'s Wind Rider absorbed the wind!");
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.ATTACK, 1, true);
            return true;
        }));
        map.put("wind-power", b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            if (dmg > 0 && move.hasFlag(MoveFlag.WIND))
            {
                ctx.holder().setFlashFireBoosted(true);
                System.out.println("  " + ctx.holder().getName() + " became charged by Wind Power!");
            }
        }).modifyOutgoingPower((ctx, move, p) ->
            (move.moveElement() == Element.ELECTRIC && ctx.holder().isFlashFireBoosted()) ? p * 2.0 : p));
        map.put("thermal-exchange", b -> b
            .blocksStatus((ctx, st) -> st == MajorStatus.BURNED)
            .onHitTaken(AbilityHooks.hitElementStatBoost(Element.FIRE, Stat.ATTACK, 1)));
        map.put("purifying-salt", b -> b
            .blocksStatus((ctx, st) -> st != MajorStatus.NONE)
            .modifyIncomingDamage((ctx, move, d) -> move.moveElement() == Element.GHOST ? d * 0.5 : d));
        map.put("good-as-gold", b -> b.onIncomingMoveIntercept((ctx, move) -> {
            if (move.category() != MoveCategory.STATUS) { return false; }
            System.out.println("  " + ctx.holder().getName() + "'s Good as Gold blocks status moves!");
            return true;
        }));
        map.put("wonder-guard", b -> b.onIncomingMoveIntercept((ctx, move) -> {
            if (move.category() == MoveCategory.STATUS) { return false; }
            double eff = TypeChart.getEffectiveness(move.moveElement(), ctx.holder().getElements());
            if (eff <= 1.0)
            {
                System.out.println("  " + ctx.holder().getName() + "'s Wonder Guard avoided damage!");
                return true;
            }
            return false;
        }));

        // ADR-0005 §4 promoted MoveFlags abilities (212 -> 215)
        map.put("soundproof",  b -> b.onIncomingMoveIntercept(AbilityHooks.immuneToFlag(MoveFlag.SOUND, "sound moves")));
        map.put("bulletproof", b -> b.onIncomingMoveIntercept(AbilityHooks.immuneToFlag(MoveFlag.BULLET_BALL_BOMB, "ball and bomb moves")));
        map.put("damp",        b -> b.blocksExplosion(ctx -> true));
    }

    // ── 3. Damage, Power, Stat, Crit & Type-Rewrite Modifiers ────────────────

    private static void registerDamageAndPowerModifiers(Map<String, Consumer<Ability.Builder>> map)
    {
        // Pinch boosts
        map.put("blaze",    b -> b.modifyOutgoingPower(AbilityHooks.pinchBoost(Element.FIRE)));
        map.put("torrent",  b -> b.modifyOutgoingPower(AbilityHooks.pinchBoost(Element.WATER)));
        map.put("overgrow", b -> b.modifyOutgoingPower(AbilityHooks.pinchBoost(Element.GRASS)));
        map.put("swarm",    b -> b.modifyOutgoingPower(AbilityHooks.pinchBoost(Element.BUG)));

        // Stat doublers & conditional stat modifiers
        map.put("huge-power", b -> b.modifyEffectiveStat(AbilityHooks.flatStatMultiplier(Stat.ATTACK, 2.0)));
        map.put("pure-power", b -> b.modifyEffectiveStat(AbilityHooks.flatStatMultiplier(Stat.ATTACK, 2.0)));
        map.put("guts", b -> b
            .modifyEffectiveStat(AbilityHooks.statusStatBoost(Stat.ATTACK, 1.5))
            .ignoresBurnAttackPenalty(true));
        map.put("flare-boost", b -> b.modifyOutgoingPower((ctx, move, p) ->
            (move.category() == MoveCategory.SPECIAL && ctx.holder().isBurned()) ? p * 1.5 : p));
        map.put("toxic-boost", b -> b.modifyOutgoingPower((ctx, move, p) ->
            (move.category() == MoveCategory.PHYSICAL && (ctx.holder().isPoisoned() || ctx.holder().isBadlyPoisoned()))
                ? p * 1.5 : p));
        map.put("quick-feet", b -> b.modifyEffectiveStat((h, s, w, v) ->
            (s == Stat.SPEED && h.hasMajorStatus()) ? v * (h.isParalyzed() ? 3.0 : 1.5) : v));
        map.put("hustle", b -> b
            .modifyEffectiveStat(AbilityHooks.flatStatMultiplier(Stat.ATTACK, 1.5))
            .modifyAccuracy((ctx, move, mult) ->
                (ctx.holder() == ctx.battle().getAttacker() && move.category() != MoveCategory.STATUS)
                    ? mult * 0.8 : mult));
        map.put("defeatist", b -> b.modifyEffectiveStat((h, s, w, v) ->
            ((s == Stat.ATTACK || s == Stat.SP_ATTACK) && h.getCurrentHp() * 2 <= h.getMaxHp())
                ? v * 0.5 : v));
        map.put("slow-start", b -> b
            .onEntry(AbilityHooks.announceOnEntry("can't get it going because of Slow Start!"))
            .modifyEffectiveStat((h, s, w, v) ->
                ((s == Stat.ATTACK || s == Stat.SPEED) && h.getTurnsOnField() < 5) ? v * 0.5 : v));

        // Flag-driven & category power boosts
        map.put("technician",    b -> b.modifyOutgoingPower((ctx, move, p) -> p <= 60.0 ? p * 1.5 : p));
        map.put("tough-claws",   b -> b.modifyOutgoingPower(AbilityHooks.flagPowerBoost(MoveFlag.CONTACT, 1.3)));
        map.put("iron-fist",     b -> b.modifyOutgoingPower(AbilityHooks.flagPowerBoost(MoveFlag.PUNCH, 1.2)));
        map.put("strong-jaw",    b -> b.modifyOutgoingPower(AbilityHooks.flagPowerBoost(MoveFlag.BITE, 1.5)));
        map.put("sharpness",     b -> b.modifyOutgoingPower(AbilityHooks.flagPowerBoost(MoveFlag.SLICING, 1.5)));
        map.put("mega-launcher", b -> b.modifyOutgoingPower(AbilityHooks.flagPowerBoost(MoveFlag.AURA_PULSE, 1.5)));
        map.put("reckless",      b -> b.modifyOutgoingPower(AbilityHooks.flagPowerBoost(MoveFlag.RECOIL, 1.2)));
        map.put("punk-rock",     b -> b
            .modifyOutgoingPower(AbilityHooks.flagPowerBoost(MoveFlag.SOUND, 1.3))
            .modifyIncomingDamage((ctx, move, d) -> move.hasFlag(MoveFlag.SOUND) ? d * 0.5 : d));
        map.put("sheer-force",   b -> b
            .suppressesSecondaryEffects(ctx -> true)
            .modifyOutgoingPower((ctx, move, p) -> MoveFlags.hasSecondaryEffect(move.moveSlug()) ? p * 1.3 : p));

        // Element & STAB boosts
        map.put("adaptability",  b -> b.modifyStab((ctx, move, stab) -> 2.0));
        map.put("steelworker",   b -> b.modifyOutgoingPower(AbilityHooks.elementPowerBoost(Element.STEEL, 1.5)));
        map.put("fire-mane",     b -> b.modifyOutgoingPower(AbilityHooks.elementPowerBoost(Element.FIRE, 1.5)));
        map.put("transistor",    b -> b.modifyOutgoingPower(AbilityHooks.elementPowerBoost(Element.ELECTRIC, 1.3)));
        map.put("dragons-maw",   b -> b.modifyOutgoingPower(AbilityHooks.elementPowerBoost(Element.DRAGON, 1.5)));
        map.put("rocky-payload", b -> b.modifyOutgoingPower(AbilityHooks.elementPowerBoost(Element.ROCK, 1.5)));
        map.put("water-bubble",  b -> b
            .modifyOutgoingPower(AbilityHooks.elementPowerBoost(Element.WATER, 2.0))
            .modifyIncomingDamage((ctx, move, d) -> move.moveElement() == Element.FIRE ? d * 0.5 : d)
            .blocksStatus((ctx, st) -> st == MajorStatus.BURNED));

        // Type-rewriting abilities (-ate, Normalize, Liquid Voice)
        map.put("aerilate",     b -> b.modifyMoveElement((ctx, m) -> m.moveElement() == Element.NORMAL ? Element.FLYING : m.moveElement()));
        map.put("pixilate",     b -> b.modifyMoveElement((ctx, m) -> m.moveElement() == Element.NORMAL ? Element.FAIRY : m.moveElement()));
        map.put("refrigerate",  b -> b.modifyMoveElement((ctx, m) -> m.moveElement() == Element.NORMAL ? Element.ICE : m.moveElement()));
        map.put("galvanize",    b -> b.modifyMoveElement((ctx, m) -> m.moveElement() == Element.NORMAL ? Element.ELECTRIC : m.moveElement()));
        map.put("dragonize",    b -> b.modifyMoveElement((ctx, m) -> m.moveElement() == Element.NORMAL ? Element.DRAGON : m.moveElement()));
        map.put("normalize",    b -> b.modifyMoveElement((ctx, m) -> Element.NORMAL));
        map.put("liquid-voice", b -> b.modifyMoveElement((ctx, m) -> m.hasFlag(MoveFlag.SOUND) ? Element.WATER : m.moveElement()));

        // Situational damage multipliers & Crits
        map.put("sniper",      b -> b.modifyCritMultiplier((ctx, m, mult) -> 2.25));
        map.put("super-luck",  b -> b.modifyCritStage((ctx, m, stage) -> stage + 1));
        map.put("merciless",   b -> b.modifyCritStage((ctx, m, stage) ->
            (ctx.opponent().isPoisoned() || ctx.opponent().isBadlyPoisoned()) ? 3 : stage));
        map.put("tinted-lens", b -> b.modifyOutgoingDamage((ctx, m, d) -> {
            double eff = AbilityHooks.effectiveTypeMultiplier(ctx, m.moveElement(), ctx.opponent());
            return (eff > 0.0 && eff < 1.0) ? d * 2.0 : d;
        }));
        map.put("neuroforce",  b -> b.modifyOutgoingDamage((ctx, m, d) -> {
            double eff = AbilityHooks.effectiveTypeMultiplier(ctx, m.moveElement(), ctx.opponent());
            return eff > 1.0 ? d * 1.25 : d;
        }));
        map.put("analytic",    b -> b.modifyOutgoingPower((ctx, m, p) ->
            ctx.opponent().hasActedThisTurn() ? p * 1.3 : p));
        map.put("stakeout",    b -> b.modifyOutgoingDamage((ctx, m, d) ->
            ctx.opponent().isSwitchedInThisTurn() ? d * 2.0 : d));
        map.put("supreme-overlord", b -> b.modifyOutgoingPower((ctx, m, p) -> {
            Party party = AbilityHooks.partyOf(ctx.battle(), ctx.holder());
            long fainted = party.getMembers().stream().filter(Battler::isFainted).count();
            return p * (1.0 + 0.1 * Math.min(5, fainted));
        }));
        map.put("dark-aura",  b -> b.modifyOutgoingPower(AbilityHooks.elementPowerBoost(Element.DARK, 1.33)));
        map.put("fairy-aura", b -> b.modifyOutgoingPower(AbilityHooks.elementPowerBoost(Element.FAIRY, 1.33)));
        map.put("aura-break", b -> b.modifyIncomingDamage((ctx, m, d) ->
            (m.moveElement() == Element.DARK || m.moveElement() == Element.FAIRY) ? d * 0.75 : d));

        // Treasures of Ruin (single-battle 0.75x opponent stat aura equivalents)
        map.put("sword-of-ruin",   b -> b.modifyOutgoingDamage((ctx, m, d) -> m.category() == MoveCategory.PHYSICAL ? d / 0.75 : d));
        map.put("beads-of-ruin",   b -> b.modifyOutgoingDamage((ctx, m, d) -> m.category() == MoveCategory.SPECIAL ? d / 0.75 : d));
        map.put("tablets-of-ruin", b -> b.modifyIncomingDamage((ctx, m, d) -> m.category() == MoveCategory.PHYSICAL ? d * 0.75 : d).ignorableByMoldBreaker(false));
        map.put("vessel-of-ruin",  b -> b.modifyIncomingDamage((ctx, m, d) -> m.category() == MoveCategory.SPECIAL ? d * 0.75 : d).ignorableByMoldBreaker(false));

        // Multi-hit & Parental Bond (propeller-tail redirection is Doubles-only, stays Fase 7+ Passive so own-tempo Intimidate guard keeps exact 215/100 split)
        map.put("skill-link",     b -> b.forcesMaxMultiHits(true));
        map.put("parental-bond",  b -> b.extraHitMultiplier(0.25));
        map.put("stalwart",       b -> b.modifyOutgoingDamage((ctx, m, d) -> d));
    }

    // ── 4. Defense, Damage Reduction, Survival & Indirect Damage ─────────────

    private static void registerDefenseAndSurvival(Map<String, Consumer<Ability.Builder>> map)
    {
        map.put("sturdy", b -> b
            .blocksOhko(ctx -> true)
            .survivesLethalHit(ctx -> ctx.holder().getCurrentHp() == ctx.holder().getMaxHp()));
        map.put("battle-armor", b -> b.blocksCrit(ctx -> true));
        map.put("shell-armor",  b -> b.blocksCrit(ctx -> true));
        map.put("thick-fat",    b -> b.modifyIncomingDamage((ctx, m, d) ->
            (m.moveElement() == Element.FIRE || m.moveElement() == Element.ICE) ? d * 0.5 : d));
        map.put("heatproof",    b -> b.modifyIncomingDamage((ctx, m, d) ->
            m.moveElement() == Element.FIRE ? d * 0.5 : d));
        map.put("filter",       b -> b.modifyIncomingDamage(AbilityHooks.superEffectiveDamageModifier(0.75)));
        map.put("solid-rock",   b -> b.modifyIncomingDamage(AbilityHooks.superEffectiveDamageModifier(0.75)));
        map.put("prism-armor",  b -> b
            .modifyIncomingDamage(AbilityHooks.superEffectiveDamageModifier(0.75))
            .ignorableByMoldBreaker(false));
        map.put("multiscale",   b -> b.modifyIncomingDamage(AbilityHooks.fullHpDamageReduction(0.5)));
        map.put("shadow-shield", b -> b
            .modifyIncomingDamage(AbilityHooks.fullHpDamageReduction(0.5))
            .ignorableByMoldBreaker(false));
        map.put("tera-shell",   b -> b.modifyIncomingDamage((ctx, m, d) -> {
            if (ctx.holder().getCurrentHp() != ctx.holder().getMaxHp()) { return d; }
            double eff = TypeChart.getEffectiveness(m.moveElement(), ctx.holder().getElements());
            return eff > 0.5 ? d * (0.5 / eff) : d;
        }));
        map.put("aura-guard",   b -> b.modifyIncomingDamage((ctx, m, d) ->
            m.hasFlag(MoveFlag.CONTACT) ? d * 0.5 : d));
        map.put("fur-coat",     b -> b.modifyEffectiveStat(AbilityHooks.flatStatMultiplier(Stat.DEFENSE, 2.0)));
        map.put("ice-scales",   b -> b.modifyIncomingDamage((ctx, m, d) ->
            m.category() == MoveCategory.SPECIAL ? d * 0.5 : d));
        map.put("fluffy",       b -> b.modifyIncomingDamage((ctx, m, d) -> {
            double out = d;
            if (m.hasFlag(MoveFlag.CONTACT)) { out *= 0.5; }
            if (m.moveElement() == Element.FIRE) { out *= 2.0; }
            return out;
        }));
        map.put("marvel-scale", b -> b.modifyEffectiveStat(AbilityHooks.statusStatBoost(Stat.DEFENSE, 1.5)));
        map.put("rock-head",    b -> b.blocksRecoil(ctx -> true));
        map.put("magic-guard",  b -> b
            .blocksIndirectDamage(ctx -> true)
            .blocksWeatherChip((h, w) -> true));
        map.put("liquid-ooze",  b -> b.invertsDrain(ctx -> true));
        map.put("unaware",      b -> b
            .ignoresTargetStatStages(ctx -> true)
            .ignoresAttackerStatStages(ctx -> true));
    }

    // ── 5. Status, Flinch, Secondary & Stat-Drop Guards / Reactions ──────────

    private static void registerStatusFlinchAndStatGuards(Map<String, Consumer<Ability.Builder>> map)
    {
        // Status immunities & cures
        map.put("immunity",     b -> b.blocksStatus((ctx, st) -> st == MajorStatus.POISONED || st == MajorStatus.BADLY_POISONED));
        map.put("pastel-veil",  b -> b.blocksStatus((ctx, st) -> st == MajorStatus.POISONED || st == MajorStatus.BADLY_POISONED));
        map.put("limber",       b -> b.blocksStatus((ctx, st) -> st == MajorStatus.PARALYZED));
        map.put("insomnia",     b -> b.blocksStatus((ctx, st) -> st == MajorStatus.ASLEEP));
        map.put("vital-spirit", b -> b.blocksStatus((ctx, st) -> st == MajorStatus.ASLEEP));
        map.put("sweet-veil",   b -> b.blocksStatus((ctx, st) -> st == MajorStatus.ASLEEP));
        map.put("water-veil",   b -> b.blocksStatus((ctx, st) -> st == MajorStatus.BURNED));
        map.put("magma-armor",  b -> b.blocksStatus((ctx, st) -> st == MajorStatus.FROZEN));
        map.put("comatose",     b -> b.alwaysCountsAsAsleep(true));
        map.put("early-bird",   b -> b.halvesSleepDuration(true));
        map.put("shield-dust",  b -> b.blocksSecondaryEffects(ctx -> true));
        map.put("serene-grace", b -> b.secondaryChanceMultiplier(2.0));
        map.put("poison-heal",  b -> b.invertsPoisonDamage(true));
        map.put("corrosion",    b -> b.ignoresStatusTypeImmunity((ctx, st) ->
            st == MajorStatus.POISONED || st == MajorStatus.BADLY_POISONED));
        map.put("natural-cure", b -> b.onSwitchOut(ctx -> {
            if (ctx.holder().hasMajorStatus())
            {
                ctx.holder().clearStatus();
                System.out.println("  " + ctx.holder().getName() + "'s Natural Cure healed its status!");
            }
        }));
        map.put("regenerator",  b -> b.onSwitchOut(ctx -> {
            Battler h = ctx.holder();
            if (!h.isFainted() && h.getCurrentHp() < h.getMaxHp())
            {
                h.restoreHp(Math.max(1, h.getMaxHp() / 3));
            }
        }));
        map.put("synchronize",  b -> b.onStatusInflicted((ctx, status, source) -> {
            if (status != MajorStatus.BURNED && status != MajorStatus.PARALYZED
                && status != MajorStatus.POISONED && status != MajorStatus.BADLY_POISONED)
            {
                return;
            }
            if (source == ctx.holder() || source.isFainted() || source.hasMajorStatus())
            {
                return;
            }
            ctx.battle().setSynchronizeActive(true);
            try
            {
                System.out.println("  " + ctx.holder().getName() + "'s Synchronize activated!");
                AbilityHooks.applyMajorStatus(ctx.battle(), source, ctx.holder(), status, false);
            }
            finally
            {
                ctx.battle().setSynchronizeActive(false);
            }
        }));

        // Flinch & Intimidate guards
        map.put("inner-focus", b -> b
            .blocksFlinch(ctx -> true)
            .blocksStatDrop(AbilityHooks.intimidateOnlyGuard()));
        map.put("steadfast",   b -> b.onFlinch(ctx -> {
            System.out.println("  " + ctx.holder().getName() + "'s Steadfast raised its Speed!");
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.SPEED, 1, true);
        }));
        map.put("own-tempo",   b -> b.blocksStatDrop(AbilityHooks.intimidateOnlyGuard()));
        map.put("scrappy",     b -> b
            .blocksStatDrop(AbilityHooks.intimidateOnlyGuard())
            .ignoresTypeImmunity((ctx, m, d) ->
                d == Element.GHOST && (m == Element.NORMAL || m == Element.FIGHTING)));
        map.put("minds-eye",   b -> b
            .ignoresEvasion(ctx -> true)
            .blocksStatDrop(AbilityHooks.singleStatDropGuard(Stat.ACCURACY))
            .ignoresTypeImmunity((ctx, m, d) ->
                d == Element.GHOST && (m == Element.NORMAL || m == Element.FIGHTING)));

        // Stat-drop guards & stat-stage transforms / reactions
        map.put("clear-body",      b -> b.blocksStatDrop(AbilityHooks.allStatDropGuard()));
        map.put("white-smoke",     b -> b.blocksStatDrop(AbilityHooks.allStatDropGuard()));
        map.put("full-metal-body", b -> b
            .blocksStatDrop(AbilityHooks.allStatDropGuard())
            .ignorableByMoldBreaker(false));
        map.put("hyper-cutter",    b -> b.blocksStatDrop(AbilityHooks.singleStatDropGuard(Stat.ATTACK)));
        map.put("big-pecks",       b -> b.blocksStatDrop(AbilityHooks.singleStatDropGuard(Stat.DEFENSE)));
        map.put("keen-eye",        b -> b
            .blocksStatDrop(AbilityHooks.singleStatDropGuard(Stat.ACCURACY))
            .ignoresEvasion(ctx -> true));
        map.put("mirror-armor",    b -> b.blocksStatDrop((ctx, sc) -> {
            if (!sc.isDrop() || sc.source() == ctx.holder() || ctx.battle().isMirrorArmorActive())
            {
                return false;
            }
            ctx.battle().setMirrorArmorActive(true);
            try
            {
                System.out.println("  " + ctx.holder().getName() + "'s Mirror Armor reflected the stat drop!");
                AbilityHooks.applyStatStageChange(ctx.battle(), sc.source(), ctx.holder(), sc.stat(), sc.stages(), true);
            }
            finally
            {
                ctx.battle().setMirrorArmorActive(false);
            }
            return true;
        }));
        map.put("opportunist",     b -> b.onHitDealt((ctx, move, dmg) -> {
            for (Stat s : new Stat[] { Stat.ATTACK, Stat.DEFENSE, Stat.SP_ATTACK, Stat.SP_DEFENSE, Stat.SPEED, Stat.ACCURACY, Stat.EVASION })
            {
                int oppStage = ctx.opponent().getStatStage(s);
                int ownStage = ctx.holder().getStatStage(s);
                if (oppStage > 0 && oppStage > ownStage)
                {
                    AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), s, oppStage - ownStage, true);
                }
            }
        }));
        map.put("contrary",        b -> b.modifyStatStageDelta((ctx, sc, d) -> -d));
        map.put("simple",          b -> b.modifyStatStageDelta((ctx, sc, d) -> d * 2));
        map.put("defiant",         b -> b.onStatDrop((ctx, sc) -> {
            System.out.println("  " + ctx.holder().getName() + "'s Defiant sharply raised its Attack!");
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.ATTACK, 2, true);
        }));
        map.put("competitive",     b -> b.onStatDrop((ctx, sc) -> {
            System.out.println("  " + ctx.holder().getName() + "'s Competitive sharply raised its Sp. Atk!");
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.SP_ATTACK, 2, true);
        }));
        map.put("guard-dog",       b -> b
            .blocksStatDrop(AbilityHooks.intimidateOnlyGuard())
            .onStatDrop((ctx, sc) -> {
                if (sc.fromAbility() && sc.stat() == Stat.ATTACK)
                {
                    AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.ATTACK, 1, true);
                }
            }));
    }

    // ── 6. On-Contact, On-Hit, On-KO, On-Faint & End-of-Turn Hooks ───────────

    private static void registerContactHitKoAndEot(Map<String, Consumer<Ability.Builder>> map)
    {
        // On-contact taken
        map.put("static",        b -> b.onContactTaken(AbilityHooks.contactStatusChance(MajorStatus.PARALYZED, 0.30)));
        map.put("flame-body",    b -> b.onContactTaken(AbilityHooks.contactStatusChance(MajorStatus.BURNED, 0.30)));
        map.put("poison-point",  b -> b.onContactTaken(AbilityHooks.contactStatusChance(MajorStatus.POISONED, 0.30)));
        map.put("effect-spore",  b -> b.onContactTaken((ctx, move) -> {
            Battler attacker = ctx.opponent();
            if (attacker.isFainted() || attacker.hasMajorStatus() || attacker.hasElement(Element.GRASS)) { return; }
            double roll = ctx.battle().getRandom().nextDouble();
            MajorStatus inflicted = roll < 0.11 ? MajorStatus.ASLEEP
                : (roll < 0.21 ? MajorStatus.PARALYZED
                : (roll < 0.30 ? MajorStatus.POISONED : MajorStatus.NONE));
            if (inflicted != MajorStatus.NONE)
            {
                System.out.println("  " + ctx.holder().getName() + "'s Effect Spore activated!");
                AbilityHooks.applyMajorStatus(ctx.battle(), attacker, ctx.holder(), inflicted, false);
            }
        }));
        map.put("rough-skin",    b -> b.onContactTaken(AbilityHooks.contactChip(8)));
        map.put("iron-barbs",    b -> b.onContactTaken(AbilityHooks.contactChip(8)));
        map.put("gooey",         b -> b.onContactTaken(AbilityHooks.contactStatDrop(Stat.SPEED, -1)));
        map.put("tangling-hair", b -> b.onContactTaken(AbilityHooks.contactStatDrop(Stat.SPEED, -1)));

        // On-contact / on-hit dealt
        map.put("long-reach",   b -> b.overridesContactFalse(true));
        map.put("poison-touch", b -> b.onContactDealt((ctx, move) -> {
            Battler target = ctx.opponent();
            if (!target.isFainted() && !target.hasMajorStatus()
                && ctx.battle().getRandom().nextDouble() < 0.30)
            {
                System.out.println("  " + ctx.holder().getName() + "'s Poison Touch activated!");
                AbilityHooks.applyMajorStatus(ctx.battle(), target, ctx.holder(), MajorStatus.POISONED, false);
            }
        }));
        map.put("toxic-chain",  b -> b.onHitDealt((ctx, move, dmg) -> {
            Battler target = ctx.opponent();
            if (dmg > 0 && !target.isFainted() && !target.hasMajorStatus()
                && ctx.battle().getRandom().nextDouble() < 0.30)
            {
                System.out.println("  " + ctx.holder().getName() + "'s Toxic Chain activated!");
                AbilityHooks.applyMajorStatus(ctx.battle(), target, ctx.holder(), MajorStatus.BADLY_POISONED, false);
            }
        }));
        map.put("stench",       b -> b.onHitDealt((ctx, move, dmg) -> {
            if (dmg > 0 && !ctx.opponent().isFainted() && ctx.battle().getRandom().nextDouble() < 0.10)
            {
                new Flinch(new Defender()).apply(ctx.battle());
            }
        }));

        // On-hit taken reactions
        map.put("justified",        b -> b.onHitTaken(AbilityHooks.hitElementStatBoost(Element.DARK, Stat.ATTACK, 1)));
        map.put("water-compaction", b -> b.onHitTaken(AbilityHooks.hitElementStatBoost(Element.WATER, Stat.DEFENSE, 2)));
        map.put("stamina",          b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            if (dmg > 0 && !ctx.holder().isFainted())
            {
                AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.DEFENSE, 1, true);
            }
        }));
        map.put("weak-armor",       b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            if (dmg > 0 && move.category() == MoveCategory.PHYSICAL && !ctx.holder().isFainted())
            {
                AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.DEFENSE, -1, true);
                AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.SPEED, 2, true);
            }
        }));
        map.put("rattled",          b -> b
            .onHitTaken((ctx, move, dmg, crit, hp) -> {
                if (dmg > 0 && !ctx.holder().isFainted()
                    && (move.moveElement() == Element.BUG || move.moveElement() == Element.DARK || move.moveElement() == Element.GHOST))
                {
                    AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.SPEED, 1, true);
                }
            })
            .onStatDrop((ctx, sc) -> {
                if (sc.fromAbility() && sc.stat() == Stat.ATTACK)
                {
                    AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.SPEED, 1, true);
                }
            }));
        map.put("anger-point",      b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            if (crit && !ctx.holder().isFainted())
            {
                System.out.println("  " + ctx.holder().getName() + "'s Anger Point maxed its Attack!");
                AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.ATTACK, 12, true);
            }
        }));
        map.put("steam-engine",     b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            if (dmg > 0 && !ctx.holder().isFainted()
                && (move.moveElement() == Element.FIRE || move.moveElement() == Element.WATER))
            {
                AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.SPEED, 6, true);
            }
        }));
        map.put("berserk",          b -> b.onHitTaken((ctx, move, dmg, crit, hpBefore) -> {
            Battler h = ctx.holder();
            if (dmg > 0 && !h.isFainted() && hpBefore * 2 > h.getMaxHp() && h.getCurrentHp() * 2 <= h.getMaxHp())
            {
                AbilityHooks.applyStatStageChange(ctx.battle(), h, h, Stat.SP_ATTACK, 1, true);
            }
        }));
        map.put("anger-shell",      b -> b.onHitTaken((ctx, move, dmg, crit, hpBefore) -> {
            Battler h = ctx.holder();
            if (dmg > 0 && !h.isFainted() && hpBefore * 2 > h.getMaxHp() && h.getCurrentHp() * 2 <= h.getMaxHp())
            {
                AbilityHooks.applyStatStageChange(ctx.battle(), h, h, Stat.DEFENSE, -1, true);
                AbilityHooks.applyStatStageChange(ctx.battle(), h, h, Stat.SP_DEFENSE, -1, true);
                AbilityHooks.applyStatStageChange(ctx.battle(), h, h, Stat.ATTACK, 1, true);
                AbilityHooks.applyStatStageChange(ctx.battle(), h, h, Stat.SP_ATTACK, 1, true);
                AbilityHooks.applyStatStageChange(ctx.battle(), h, h, Stat.SPEED, 1, true);
            }
        }));
        map.put("cotton-down",      b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            if (dmg > 0 && !ctx.opponent().isFainted())
            {
                AbilityHooks.applyStatStageChange(ctx.battle(), ctx.opponent(), ctx.holder(), Stat.SPEED, -1, true);
            }
        }));
        map.put("electromorphosis", b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            if (dmg > 0 && !ctx.holder().isFainted())
            {
                ctx.holder().setFlashFireBoosted(true);
            }
        }).modifyOutgoingPower((ctx, move, p) ->
            (move.moveElement() == Element.ELECTRIC && ctx.holder().isFlashFireBoosted()) ? p * 2.0 : p));
        map.put("spicy-spray", b -> b.onHitTaken((ctx, move, dmg, crit, hp) -> {
            Battler attacker = ctx.opponent();
            if (dmg > 0 && !attacker.isFainted() && !attacker.hasMajorStatus())
            {
                System.out.println("  " + ctx.holder().getName() + "'s Spicy Spray activated!");
                AbilityHooks.applyMajorStatus(ctx.battle(), attacker, ctx.holder(), MajorStatus.BURNED, false);
            }
        }));
        Ability.HitTakenHook retreatBelowHalf = (ctx, move, dmg, crit, hpBefore) -> {
            Battler h = ctx.holder();
            if (dmg <= 0 || h.isFainted() || hpBefore * 2 <= h.getMaxHp() || h.getCurrentHp() * 2 > h.getMaxHp())
            {
                return;
            }
            Party party = AbilityHooks.partyOf(ctx.battle(), h);
            if (!party.hasHealthyBench()) { return; }
            List<Battler> members = party.getMembers();
            for (int i = 0; i < members.size(); i++)
            {
                if (i != party.getActiveIndex() && !members.get(i).isFainted())
                {
                    System.out.println("  " + h.getName() + "'s " + h.getAbility().getName() + " triggered a switch!");
                    party.switchTo(i);
                    return;
                }
            }
        };
        map.put("emergency-exit", b -> b.onHitTaken(retreatBelowHalf));
        map.put("wimp-out",       b -> b.onHitTaken(retreatBelowHalf));

        // On-KO dealt & On-faint from hit
        map.put("moxie",          b -> b.onKoDealt(AbilityHooks.koStatBoost(Stat.ATTACK, 1)));
        map.put("chilling-neigh", b -> b.onKoDealt(AbilityHooks.koStatBoost(Stat.ATTACK, 1)));
        map.put("grim-neigh",     b -> b.onKoDealt(AbilityHooks.koStatBoost(Stat.SP_ATTACK, 1)));
        map.put("soul-heart",     b -> b.onKoDealt(AbilityHooks.koStatBoost(Stat.SP_ATTACK, 1)));
        map.put("beast-boost",    b -> b.onKoDealt((ctx, move) -> {
            if (!ctx.holder().isFainted())
            {
                Stat best = AbilityHooks.highestNonHpStat(ctx.holder());
                AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), best, 1, true);
            }
        }));
        map.put("aftermath", b -> b.onFaintFromHit((ctx, move, hpBefore) -> {
            Battler attacker = ctx.opponent();
            if (!move.hasFlag(MoveFlag.CONTACT) || attacker.isFainted()) { return; }
            if (attacker.getAbility().blocksExplosion(new AbilityContext(ctx.battle(), attacker, ctx.holder()))
                || attacker.getAbility().blocksIndirectDamage(new AbilityContext(ctx.battle(), attacker, ctx.holder())))
            {
                return;
            }
            int dmg = Math.max(1, attacker.getMaxHp() / 4);
            attacker.takeDamage(dmg);
            System.out.printf("  %s was hurt by %s's Aftermath! (-%d HP)%n",
                attacker.getName(), ctx.holder().getName(), dmg);
        }));
        map.put("innards-out", b -> b.onFaintFromHit((ctx, move, hpBefore) -> {
            Battler attacker = ctx.opponent();
            if (attacker.isFainted() || hpBefore <= 0
                || attacker.getAbility().blocksIndirectDamage(new AbilityContext(ctx.battle(), attacker, ctx.holder())))
            {
                return;
            }
            attacker.takeDamage(hpBefore);
            System.out.printf("  %s was hurt by %s's Innards Out! (-%d HP)%n",
                attacker.getName(), ctx.holder().getName(), hpBefore);
        }));

        // End-of-turn hooks
        map.put("speed-boost", b -> b.onEndOfTurn(ctx -> {
            if (!ctx.holder().isFainted() && !ctx.holder().isSwitchedInThisTurn())
            {
                System.out.println("  " + ctx.holder().getName() + "'s Speed Boost!");
                AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), Stat.SPEED, 1, true);
            }
        }));
        map.put("shed-skin", b -> b.onEndOfTurn(ctx -> {
            if (!ctx.holder().isFainted() && ctx.holder().hasMajorStatus()
                && ctx.battle().getRandom().nextDouble() < 0.30)
            {
                ctx.holder().clearStatus();
                System.out.println("  " + ctx.holder().getName() + "'s Shed Skin cured its status!");
            }
        }));
        map.put("bad-dreams", b -> b.onEndOfTurn(ctx -> {
            Battler opp = ctx.opponent();
            if (!opp.isFainted() && (opp.isAsleep() || opp.getAbility().alwaysCountsAsAsleep())
                && !opp.getAbility().blocksIndirectDamage(new AbilityContext(ctx.battle(), opp, ctx.holder())))
            {
                int dmg = Math.max(1, opp.getMaxHp() / 8);
                opp.takeDamage(dmg);
                System.out.printf("  %s is tormented by %s's Bad Dreams! (-%d HP)%n",
                    opp.getName(), ctx.holder().getName(), dmg);
            }
        }));
        map.put("moody", b -> b.onEndOfTurn(ctx -> {
            if (ctx.holder().isFainted()) { return; }
            Stat[] pool = { Stat.ATTACK, Stat.DEFENSE, Stat.SP_ATTACK, Stat.SP_DEFENSE, Stat.SPEED };
            int upIdx = ctx.battle().getRandom().nextInt(pool.length);
            int downIdx = (upIdx + 1 + ctx.battle().getRandom().nextInt(pool.length - 1)) % pool.length;
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), pool[upIdx], 2, true);
            AbilityHooks.applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), pool[downIdx], -1, true);
        }));
    }

    // ── 7. Priority, Accuracy, Action Gates, PP Pressure & Mold Breaker ──────

    private static void registerPriorityAccuracyBypassAndField(Map<String, Consumer<Ability.Builder>> map)
    {
        // Priority modifiers & guards
        map.put("prankster", b -> b.modifyPriority((ctx, move, p) ->
            (move.category() == MoveCategory.STATUS && !ctx.opponent().hasElement(Element.DARK)) ? p + 1 : p));
        map.put("gale-wings", b -> b.modifyPriority((ctx, move, p) ->
            (move.moveElement() == Element.FLYING && ctx.holder().getCurrentHp() == ctx.holder().getMaxHp())
                ? p + 1 : p));
        map.put("triage", b -> b.modifyPriority((ctx, move, p) ->
            move.hasFlag(MoveFlag.HEALING) ? p + 3 : p));
        map.put("quick-draw", b -> b.modifyPriority((ctx, move, p) ->
            (move.category() != MoveCategory.STATUS && ctx.battle().getRandom().nextDouble() < 0.30)
                ? p + 1 : p));
        map.put("dazzling",        b -> b.blocksIncomingPriority((ctx, move, p) -> p > 0));
        map.put("queenly-majesty", b -> b.blocksIncomingPriority((ctx, move, p) -> p > 0));
        map.put("armor-tail",      b -> b.blocksIncomingPriority((ctx, move, p) -> p > 0));
        map.put("stall",           b -> b.actsLastInBracket((ctx, move) -> true));
        map.put("mycelium-might",  b -> b
            .actsLastInBracket((ctx, move) -> move.category() == MoveCategory.STATUS)
            .bypassesDefenderAbility(true));

        // Action gate & PP pressure
        map.put("truant",   b -> b.canActThisTurn(ctx -> ctx.holder().getTurnsOnField() % 2 == 0));
        map.put("pressure", b -> b
            .onEntry(AbilityHooks.announceOnEntry("is exerting its Pressure!"))
            .extraPpCost(1));

        // Accuracy & Evasion
        map.put("compound-eyes", b -> b.modifyAccuracy((ctx, m, mult) ->
            ctx.holder() == ctx.battle().getAttacker() ? mult * 1.3 : mult));
        map.put("victory-star",  b -> b.modifyAccuracy((ctx, m, mult) ->
            ctx.holder() == ctx.battle().getAttacker() ? mult * 1.1 : mult));
        map.put("no-guard",      b -> b.bypassesAccuracy((ctx, m) -> true));
        map.put("wonder-skin",   b -> b.modifyAccuracy((ctx, m, mult) ->
            (ctx.holder() == ctx.battle().getDefender() && m.category() == MoveCategory.STATUS)
                ? mult * 0.5 : mult));

        // Mold Breaker family (ADR-0005 §2)
        map.put("mold-breaker", b -> b
            .onEntry(AbilityHooks.announceOnEntry("breaks the mold!"))
            .bypassesDefenderAbility(true));
        map.put("teravolt", b -> b
            .onEntry(AbilityHooks.announceOnEntry("is radiating a bursting aura!"))
            .bypassesDefenderAbility(true));
        map.put("turboblaze", b -> b
            .onEntry(AbilityHooks.announceOnEntry("is radiating a blazing aura!"))
            .bypassesDefenderAbility(true));
    }

    // ── Public Registry API ───────────────────────────────────────────────────

    public static Set<String> keys() { return REGISTRY.keySet(); }

    public static Set<String> activeKeys() { return ACTIVE_BUILDERS.keySet(); }

    public static boolean isActive(String slug) { return slug != null && ACTIVE_BUILDERS.containsKey(slug); }

    public static Ability get(String key)
    {
        Ability ability = key == null ? null : REGISTRY.get(key);
        if (ability == null)
        {
            throw new IllegalArgumentException("Unknown ability: " + key);
        }
        return ability;
    }

    public static Ability resolve(String slug, String fallbackName)
    {
        if (slug == null || slug.isBlank()) { return Ability.NONE; }
        Ability registered = REGISTRY.get(slug);
        if (registered != null) { return registered; }
        String display = (fallbackName == null || fallbackName.isBlank()) ? slug : fallbackName;
        return Ability.passive(slug, display, "");
    }

    public static Map<String, Ability> loadCatalog(List<AbilityEntry> entries)
    {
        Objects.requireNonNull(entries, "entries must not be null");
        Map<String, Ability> result = new LinkedHashMap<>(entries.size());
        for (AbilityEntry entry : entries)
        {
            result.put(entry.slug(), bind(entry));
        }
        return Collections.unmodifiableMap(result);
    }

    public static Map<String, Ability> loadCatalog(Reader reader)
    {
        return loadCatalog(Catalog.loadAbilities(reader));
    }

    private static Ability bind(AbilityEntry entry)
    {
        String normalizedShortEffect = entry.shortEffect() == null ? "" : entry.shortEffect();
        if (REGISTRY != null)
        {
            Ability registered = REGISTRY.get(entry.slug());
            if (registered != null
                && registered.getName().equals(entry.displayName())
                && registered.getShortEffect().equals(normalizedShortEffect))
            {
                return registered;
            }
        }
        Consumer<Ability.Builder> customizer = ACTIVE_BUILDERS.get(entry.slug());
        if (customizer != null)
        {
            Ability.Builder builder = Ability.builder(entry.slug(), entry.displayName(), normalizedShortEffect)
                .active(true);
            customizer.accept(builder);
            return builder.build();
        }
        return Ability.passive(entry.slug(), entry.displayName(), normalizedShortEffect);
    }
}
