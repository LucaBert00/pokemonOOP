package com.pokemon.abilities;

import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.MajorStatus;
import com.pokemon.battle.Party;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.data.MoveFlags.MoveFlag;
import com.pokemon.data.TypeChart;
import com.pokemon.effects.MoveCategory;
import com.pokemon.targets.Attacker;
import com.pokemon.targets.Defender;
import java.util.Objects;

/**
 * Shared declarative building blocks used by {@link com.pokemon.data.AbilityRegistry}
 * to compose all 215 Fase 6 Active {@link Ability} instances without per-ability subclasses.
 */
public final class AbilityHooks
{
    private AbilityHooks() { }

    // ── Core Engine Operations (Stat Stages & Major Status) ──────────────────

    public static int applyStatStageChange(
        Battle battle, Battler target, Battler source, Stat stat, int stages, boolean fromAbility)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(stat, "stat must not be null");

        if (target.isFainted() || stages == 0)
        {
            return 0;
        }

        AbilityContext targetCtx = new AbilityContext(battle, target, source);
        StatChangeContext rawCtx = new StatChangeContext(source, stat, stages, fromAbility);

        // Contrary / Simple delta transform (ignorable only if from opponent and marked ignorable)
        int effectiveStages = target.getAbility().modifyStatStageDelta(targetCtx, rawCtx, stages);
        if (effectiveStages == 0)
        {
            return 0;
        }

        StatChangeContext statCtx = new StatChangeContext(source, stat, effectiveStages, fromAbility);
        if (effectiveStages < 0 && source != target && !battle.canBypassDefenderAbility(source, target))
        {
            if (target.getAbility().blocksStatDrop(targetCtx, statCtx))
            {
                System.out.println("  " + target.getName() + "'s " + target.getAbility().getName()
                    + " prevents its " + stat.displayName() + " from being lowered!");
                return 0;
            }
        }

        int applied = target.modifyStatStage(stat, effectiveStages);
        printStageMessage(target, stat, effectiveStages, applied);

        if (applied < 0 && source != target)
        {
            target.getAbility().onStatDrop(targetCtx, statCtx);
        }
        return applied;
    }

    public static boolean applyMajorStatus(
        Battle battle, Battler target, Battler source, MajorStatus status, boolean announceAlreadyStatused)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(status, "status must not be null");

        if (status == MajorStatus.NONE || target.isFainted())
        {
            return false;
        }

        AbilityContext sourceCtx = new AbilityContext(battle, source, target);
        if (isTypeImmuneToStatus(target, status)
            && !source.getAbility().ignoresStatusTypeImmunity(sourceCtx, status))
        {
            return false;
        }

        AbilityContext defCtx = new AbilityContext(battle, target, source);
        if (target.getAbility().alwaysCountsAsAsleep())
        {
            System.out.println("  " + target.getName() + "'s " + target.getAbility().getName()
                + " prevents status conditions!");
            return false;
        }

        if (!battle.canBypassDefenderAbility(source, target)
            && target.getAbility().blocksStatus(defCtx, status))
        {
            System.out.println("  " + target.getName() + "'s " + target.getAbility().getName()
                + " prevents " + status.name().toLowerCase().replace('_', ' ') + "!");
            return false;
        }

        if (!target.applyMajorStatus(status))
        {
            if (announceAlreadyStatused)
            {
                System.out.println("  " + target.getName() + " is already affected by a major status!");
            }
            return false;
        }

        if (status == MajorStatus.ASLEEP)
        {
            int turns = battle.getRandom().nextInt(3) + 1;
            target.setSleepTurnsRemaining(turns);
        }

        printStatusInflicted(target, status);

        if (source != target && !battle.isSynchronizeActive())
        {
            target.getAbility().onStatusInflicted(defCtx, status, source);
        }
        return true;
    }

    public static boolean isTypeImmuneToStatus(Battler target, MajorStatus status)
    {
        return switch (status)
        {
            case BURNED                   -> target.hasElement(Element.FIRE);
            case FROZEN                   -> target.hasElement(Element.ICE);
            case POISONED, BADLY_POISONED -> target.hasElement(Element.POISON) || target.hasElement(Element.STEEL);
            case PARALYZED                -> target.hasElement(Element.ELECTRIC);
            default                       -> false;
        };
    }

    public static double effectiveTypeMultiplier(AbilityContext atkCtx, Element moveElement, Battler defender)
    {
        if (moveElement == null || defender == null)
        {
            return 1.0;
        }
        double mult = 1.0;
        for (Element defElem : defender.getElements())
        {
            double part = TypeChart.getEffectiveness(moveElement, java.util.List.of(defElem));
            if (part == 0.0 && atkCtx.holder().getAbility().ignoresTypeImmunity(atkCtx, moveElement, defElem))
            {
                part = 1.0;
            }
            mult *= part;
        }
        return mult;
    }

    public static Party partyOf(Battle battle, Battler battler)
    {
        return (battler == battle.getAttacker())
            ? battle.getParty(new Attacker())
            : battle.getParty(new Defender());
    }

    // ── Reusable Declarative Factory Helpers (ADR-0005 §4) ───────────────────

    public static Ability.EntryHook setWeatherOnEntry(Weather weather)
    {
        return ctx -> {
            if (ctx.battle().getWeather() == weather)
            {
                return;
            }
            ctx.battle().setWeather(weather);
            System.out.println("  " + ctx.holder().getName() + "'s " + ctx.holder().getAbility().getName() + "!");
            System.out.println("  " + weather.announcement());
        };
    }

    public static Ability.EntryHook announceOnEntry(String message)
    {
        return ctx -> System.out.println("  " + ctx.holder().getName() + " " + message);
    }

    public static Ability.EntryHook oncePerBattleEntryBoost(Stat stat, int stages)
    {
        return ctx -> {
            if (ctx.holder().isOncePerBattleAbilityUsed())
            {
                return;
            }
            ctx.holder().markOncePerBattleAbilityUsed();
            System.out.println("  " + ctx.holder().getName() + "'s " + ctx.holder().getAbility().getName() + "!");
            applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), stat, stages, true);
        };
    }

    public static Ability.InterceptHook absorbElementForHeal(Element absorbedElement, int divisor)
    {
        return (ctx, move) -> {
            if (move.moveElement() != absorbedElement)
            {
                return false;
            }
            Battler holder = ctx.holder();
            int healAmt = Math.max(1, holder.getMaxHp() / divisor);
            int before = holder.getCurrentHp();
            holder.restoreHp(healAmt);
            int gained = holder.getCurrentHp() - before;
            if (gained > 0)
            {
                System.out.printf("  %s's %s restored %d HP!%n",
                    holder.getName(), holder.getAbility().getName(), gained);
            }
            else
            {
                System.out.printf("  %s's %s absorbed the attack!%n",
                    holder.getName(), holder.getAbility().getName());
            }
            return true;
        };
    }

    public static Ability.InterceptHook absorbElementForStatBoost(Element absorbedElement, Stat stat, int stages)
    {
        return (ctx, move) -> {
            if (move.moveElement() != absorbedElement)
            {
                return false;
            }
            Battler holder = ctx.holder();
            System.out.printf("  %s's %s absorbed the attack!%n",
                holder.getName(), holder.getAbility().getName());
            applyStatStageChange(ctx.battle(), holder, holder, stat, stages, true);
            return true;
        };
    }

    public static Ability.InterceptHook immuneToFlag(MoveFlag flag, String reason)
    {
        return (ctx, move) -> {
            if (!move.hasFlag(flag))
            {
                return false;
            }
            System.out.printf("  %s's %s blocks %s!%n",
                ctx.holder().getName(), ctx.holder().getAbility().getName(), reason);
            return true;
        };
    }

    public static Ability.PowerModifier pinchBoost(Element boostedElement)
    {
        return (ctx, move, power) ->
            (move.moveElement() == boostedElement && ctx.holder().getCurrentHp() * 3 <= ctx.holder().getMaxHp())
                ? power * 1.5
                : power;
    }

    public static Ability.PowerModifier elementPowerBoost(Element boostedElement, double factor)
    {
        return (ctx, move, power) -> move.moveElement() == boostedElement ? power * factor : power;
    }

    public static Ability.PowerModifier flagPowerBoost(MoveFlag flag, double factor)
    {
        return (ctx, move, power) -> move.hasFlag(flag) ? power * factor : power;
    }

    public static void applyAteRewrite(Ability.Builder b, Element targetElement)
    {
        b.modifyMoveElement((ctx, move) ->
                move.moveElement() == Element.NORMAL ? targetElement : move.moveElement())
         .modifyOutgoingPower((ctx, move, power) ->
                move.moveElement() == targetElement && !move.moveSlug().isEmpty()
                    ? power * 1.2
                    : power);
    }

    public static Ability.StatModifier weatherSpeedDoubler(Weather requiredWeather)
    {
        return (holder, stat, effectiveWeather, value) ->
            (stat == Stat.SPEED && effectiveWeather == requiredWeather) ? value * 2.0 : value;
    }

    public static Ability.StatModifier flatStatMultiplier(Stat targetStat, double multiplier)
    {
        return (holder, stat, effectiveWeather, value) ->
            stat == targetStat ? value * multiplier : value;
    }

    public static Ability.StatModifier statusStatBoost(Stat targetStat, double multiplier)
    {
        return (holder, stat, effectiveWeather, value) ->
            (stat == targetStat && holder.hasMajorStatus()) ? value * multiplier : value;
    }

    public static Ability.DamageModifier superEffectiveDamageModifier(double factor)
    {
        return (ctx, move, damage) -> {
            double eff = TypeChart.getEffectiveness(move.moveElement(), ctx.holder().getElements());
            return eff > 1.0 ? damage * factor : damage;
        };
    }

    public static Ability.DamageModifier fullHpDamageReduction(double factor)
    {
        return (ctx, move, damage) ->
            ctx.holder().getCurrentHp() == ctx.holder().getMaxHp() ? damage * factor : damage;
    }

    public static Ability.ContactHook contactStatusChance(MajorStatus status, double chance)
    {
        return (ctx, move) -> {
            Battler attacker = ctx.opponent();
            if (attacker.isFainted() || attacker.hasMajorStatus() || isTypeImmuneToStatus(attacker, status))
            {
                return;
            }
            if (ctx.battle().getRandom().nextDouble() < chance)
            {
                System.out.printf("  %s's %s activated!%n",
                    ctx.holder().getName(), ctx.holder().getAbility().getName());
                applyMajorStatus(ctx.battle(), attacker, ctx.holder(), status, false);
            }
        };
    }

    public static Ability.ContactHook contactChip(int divisor)
    {
        return (ctx, move) -> {
            Battler attacker = ctx.opponent();
            if (attacker.isFainted()
                || attacker.getAbility().blocksIndirectDamage(new AbilityContext(ctx.battle(), attacker, ctx.holder())))
            {
                return;
            }
            int chip = Math.max(1, attacker.getMaxHp() / divisor);
            attacker.takeDamage(chip);
            System.out.printf("  %s was hurt by %s's %s! (-%d HP)%n",
                attacker.getName(), ctx.holder().getName(), ctx.holder().getAbility().getName(), chip);
        };
    }

    public static Ability.ContactHook contactStatDrop(Stat stat, int stages)
    {
        return (ctx, move) -> {
            Battler attacker = ctx.opponent();
            if (attacker.isFainted())
            {
                return;
            }
            System.out.printf("  %s's %s activated!%n",
                ctx.holder().getName(), ctx.holder().getAbility().getName());
            applyStatStageChange(ctx.battle(), attacker, ctx.holder(), stat, stages, true);
        };
    }

    public static Ability.HitTakenHook hitElementStatBoost(Element triggerElement, Stat stat, int stages)
    {
        return (ctx, move, dmg, crit, hpBefore) -> {
            if (dmg > 0 && !ctx.holder().isFainted() && move.moveElement() == triggerElement)
            {
                System.out.printf("  %s's %s activated!%n",
                    ctx.holder().getName(), ctx.holder().getAbility().getName());
                applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), stat, stages, true);
            }
        };
    }

    public static Ability.KoDealtHook koStatBoost(Stat stat, int stages)
    {
        return (ctx, move) -> {
            if (!ctx.holder().isFainted())
            {
                System.out.printf("  %s's %s activated!%n",
                    ctx.holder().getName(), ctx.holder().getAbility().getName());
                applyStatStageChange(ctx.battle(), ctx.holder(), ctx.holder(), stat, stages, true);
            }
        };
    }

    public static Ability.EndOfTurnHook weatherHealEndOfTurn(Weather requiredWeather, int divisor)
    {
        return ctx -> {
            Battler holder = ctx.holder();
            if (holder.isFainted()
                || ctx.battle().getEffectiveWeather() != requiredWeather
                || holder.getCurrentHp() >= holder.getMaxHp())
            {
                return;
            }
            int healAmt = Math.max(1, holder.getMaxHp() / divisor);
            int before = holder.getCurrentHp();
            holder.restoreHp(healAmt);
            int gained = holder.getCurrentHp() - before;
            if (gained > 0)
            {
                System.out.printf("  %s's %s restored %d HP!%n",
                    holder.getName(), holder.getAbility().getName(), gained);
            }
        };
    }

    public static Ability.StatDropGuard singleStatDropGuard(Stat protectedStat)
    {
        return (ctx, sc) -> sc.isDrop() && sc.stat() == protectedStat && sc.source() != ctx.holder();
    }

    public static Ability.StatDropGuard allStatDropGuard()
    {
        return (ctx, sc) -> sc.isDrop() && sc.source() != ctx.holder();
    }

    public static Ability.StatDropGuard intimidateOnlyGuard()
    {
        return (ctx, sc) -> sc.fromAbility() && sc.isDrop() && sc.stat() == Stat.ATTACK && sc.source() != ctx.holder();
    }

    public static Stat highestNonHpStat(Battler b)
    {
        Stat best = Stat.ATTACK;
        int bestVal = b.getAttack();
        if (b.getDefense() > bestVal)   { best = Stat.DEFENSE;    bestVal = b.getDefense(); }
        if (b.getSpAttack() > bestVal)  { best = Stat.SP_ATTACK;  bestVal = b.getSpAttack(); }
        if (b.getSpDefense() > bestVal) { best = Stat.SP_DEFENSE; bestVal = b.getSpDefense(); }
        if (b.getSpeed() > bestVal)     { best = Stat.SPEED; }
        return best;
    }

    // ── Console Formatting Helpers ───────────────────────────────────────────

    private static void printStageMessage(Battler target, Stat stat, int requested, int applied)
    {
        if (applied == 0)
        {
            String bound = requested > 0 ? "won't go any higher!" : "won't go any lower!";
            System.out.println("  " + target.getName() + "'s " + stat.displayName() + " " + bound);
            return;
        }
        int abs = Math.abs(applied);
        String verb;
        if (applied > 0)
        {
            verb = abs >= 3 ? "rose drastically!" : (abs == 2 ? "rose sharply!" : "rose!");
        }
        else
        {
            verb = abs >= 3 ? "severely fell!" : (abs == 2 ? "harshly fell!" : "fell!");
        }
        System.out.println("  " + target.getName() + "'s " + stat.displayName() + " " + verb);
    }

    private static void printStatusInflicted(Battler target, MajorStatus status)
    {
        String msg = switch (status)
        {
            case PARALYZED      -> target.getName() + " was paralyzed!";
            case BURNED         -> target.getName() + " was burned!";
            case FROZEN         -> target.getName() + " was frozen solid!";
            case POISONED       -> target.getName() + " was poisoned!";
            case BADLY_POISONED -> target.getName() + " was badly poisoned!";
            case ASLEEP         -> target.getName() + " fell asleep!";
            case NONE           -> "";
        };
        if (!msg.isEmpty())
        {
            System.out.println("  " + msg);
        }
    }
}
