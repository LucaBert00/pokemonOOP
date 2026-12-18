package com.pokemon.abilities;

import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.MajorStatus;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.effects.MoveCategory;
import java.util.Objects;

/**
 * Shared declarative building blocks used by {@link com.pokemon.data.AbilityRegistry}
 * to compose holder-aware {@link Ability} instances without per-ability subclasses.
 */
public final class AbilityHooks {

    private AbilityHooks() {
    }

    /**
     * Applies a stat stage change to {@code target} from {@code source}, honoring
     * holder-aware stat-drop immunity hooks (e.g. Clear Body, Inner Focus, Own Tempo)
     * and Mold Breaker bypass.
     */
    public static int applyStatStageChange(
        Battle battle,
        Battler target,
        Battler source,
        Stat stat,
        int stages,
        boolean fromAbility
    ) {
        Objects.requireNonNull(battle, "battle must not be null");
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(stat, "stat must not be null");

        if (target.isFainted() || stages == 0) {
            return 0;
        }

        if (stages < 0 && source != target && !battle.canBypassDefenderAbility(source, target)) {
            AbilityContext defCtx = new AbilityContext(battle, target, source);
            StatChangeContext statCtx = new StatChangeContext(source, stat, stages, fromAbility);
            if (target.getAbility().blocksStatDrop(defCtx, statCtx)) {
                System.out.println("  " + target.getName() + "'s " + target.getAbility().getName()
                    + " prevents its " + stat.displayName() + " from being lowered!");
                return 0;
            }
        }

        int applied = target.modifyStatStage(stat, stages);
        printStageMessage(target, stat, stages, applied);
        return applied;
    }

    /**
     * Applies a major status condition to {@code target} from {@code source}, honoring
     * type immunities, holder-aware status immunity hooks, and Synchronize mirroring
     * (guarded against recursive ping-pong).
     */
    public static boolean applyMajorStatus(
        Battle battle,
        Battler target,
        Battler source,
        MajorStatus status,
        boolean announceAlreadyStatused
    ) {
        Objects.requireNonNull(battle, "battle must not be null");
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(status, "status must not be null");

        if (status == MajorStatus.NONE || target.isFainted()) {
            return false;
        }
        if (isTypeImmuneToStatus(target, status)) {
            return false;
        }
        if (!battle.canBypassDefenderAbility(source, target)) {
            AbilityContext defCtx = new AbilityContext(battle, target, source);
            if (target.getAbility().blocksStatus(defCtx, status)) {
                System.out.println("  " + target.getName() + "'s " + target.getAbility().getName()
                    + " prevents " + status.name().toLowerCase().replace('_', ' ') + "!");
                return false;
            }
        }
        if (!target.applyMajorStatus(status)) {
            if (announceAlreadyStatused) {
                System.out.println("  " + target.getName() + " is already affected by a major status!");
            }
            return false;
        }
        if (status == MajorStatus.ASLEEP) {
            int turns = battle.getRandom().nextInt(3) + 1;
            target.setSleepTurnsRemaining(turns);
        }
        printStatusInflicted(target, status);

        if (source != target && !battle.isSynchronizeActive()) {
            AbilityContext defCtx = new AbilityContext(battle, target, source);
            target.getAbility().onStatusInflicted(defCtx, status, source);
        }
        return true;
    }

    public static boolean isTypeImmuneToStatus(Battler target, MajorStatus status) {
        return switch (status) {
            case BURNED -> target.hasElement(Element.FIRE);
            case FROZEN -> target.hasElement(Element.ICE);
            case POISONED, BADLY_POISONED -> target.hasElement(Element.POISON) || target.hasElement(Element.STEEL);
            case PARALYZED -> target.hasElement(Element.ELECTRIC);
            default -> false;
        };
    }

    public static Ability.EntryHook setWeatherOnEntry(Weather weather) {
        return ctx -> {
            if (ctx.battle().getWeather() == weather) {
                return;
            }
            ctx.battle().setWeather(weather);
            System.out.println("  " + ctx.holder().getName() + "'s " + ctx.holder().getAbility().getName() + "!");
            System.out.println("  " + weather.announcement());
        };
    }

    public static Ability.InterceptHook absorbElementForHeal(Element absorbedElement, int divisor) {
        return (ctx, move) -> {
            if (move.moveElement() != absorbedElement) {
                return false;
            }
            Battler holder = ctx.holder();
            int healAmt = Math.max(1, holder.getMaxHp() / divisor);
            int before = holder.getCurrentHp();
            holder.restoreHp(healAmt);
            int gained = holder.getCurrentHp() - before;
            if (gained > 0) {
                System.out.printf("  %s's %s restored %d HP!%n",
                    holder.getName(), holder.getAbility().getName(), gained);
            } else {
                System.out.printf("  %s's %s absorbed the attack!%n",
                    holder.getName(), holder.getAbility().getName());
            }
            return true;
        };
    }

    public static Ability.InterceptHook absorbElementForStatBoost(Element absorbedElement, Stat stat, int stages) {
        return (ctx, move) -> {
            if (move.moveElement() != absorbedElement) {
                return false;
            }
            Battler holder = ctx.holder();
            System.out.printf("  %s's %s absorbed the attack!%n",
                holder.getName(), holder.getAbility().getName());
            applyStatStageChange(ctx.battle(), holder, holder, stat, stages, true);
            return true;
        };
    }

    public static Ability.PowerModifier pinchBoost(Element boostedElement) {
        return (ctx, move, power) -> {
            if (move.moveElement() == boostedElement
                && ctx.holder().getCurrentHp() * 3 <= ctx.holder().getMaxHp()) {
                return power * 1.5;
            }
            return power;
        };
    }

    public static Ability.StatModifier weatherSpeedDoubler(Weather requiredWeather) {
        return (holder, stat, effectiveWeather, value) ->
            (stat == Stat.SPEED && effectiveWeather == requiredWeather) ? value * 2.0 : value;
    }

    public static Ability.ContactHook contactStatusChance(MajorStatus status, double chance) {
        return (ctx, move) -> {
            Battler attacker = ctx.opponent();
            if (attacker.isFainted() || attacker.hasMajorStatus() || isTypeImmuneToStatus(attacker, status)) {
                return;
            }
            if (ctx.battle().getRandom().nextDouble() < chance) {
                System.out.printf("  %s's %s activated!%n",
                    ctx.holder().getName(), ctx.holder().getAbility().getName());
                applyMajorStatus(ctx.battle(), attacker, ctx.holder(), status, false);
            }
        };
    }

    public static Ability.EndOfTurnHook weatherHealEndOfTurn(Weather requiredWeather, int divisor) {
        return ctx -> {
            Battler holder = ctx.holder();
            if (holder.isFainted()
                || ctx.battle().getEffectiveWeather() != requiredWeather
                || holder.getCurrentHp() >= holder.getMaxHp()) {
                return;
            }
            int healAmt = Math.max(1, holder.getMaxHp() / divisor);
            int before = holder.getCurrentHp();
            holder.restoreHp(healAmt);
            int gained = holder.getCurrentHp() - before;
            if (gained > 0) {
                System.out.printf("  %s's %s restored %d HP!%n",
                    holder.getName(), holder.getAbility().getName(), gained);
            }
        };
    }

    private static void printStatusInflicted(Battler target, MajorStatus status) {
        switch (status) {
            case BURNED -> System.out.println("  " + target.getName() + " was burned!");
            case PARALYZED -> System.out.println("  " + target.getName() + " was paralyzed! It may be unable to move!");
            case POISONED -> System.out.println("  " + target.getName() + " was poisoned!");
            case BADLY_POISONED -> System.out.println("  " + target.getName() + " was badly poisoned!");
            case ASLEEP -> System.out.println("  " + target.getName() + " fell asleep!");
            case FROZEN -> System.out.println("  " + target.getName() + " was frozen solid!");
            case NONE -> { }
        }
    }

    private static void printStageMessage(Battler target, Stat stat, int requested, int applied) {
        if (applied == 0) {
            String bound = requested > 0 ? "higher" : "lower";
            System.out.println("  " + target.getName() + "'s " + stat.displayName() + " won't go any " + bound + "!");
            return;
        }
        int abs = Math.abs(applied);
        String verb;
        if (applied > 0) {
            verb = abs == 1 ? "rose!" : (abs == 2 ? "rose sharply!" : "rose drastically!");
        } else {
            verb = abs == 1 ? "fell!" : (abs == 2 ? "fell harshly!" : "fell severely!");
        }
        System.out.println("  " + target.getName() + "'s " + stat.displayName() + " " + verb);
    }
}
