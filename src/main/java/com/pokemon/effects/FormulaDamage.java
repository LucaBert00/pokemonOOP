package com.pokemon.effects;

import com.pokemon.abilities.AbilityContext;
import com.pokemon.abilities.MoveContext;
import com.pokemon.api.IEffect;
import com.pokemon.api.INumber;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.MajorStatus;
import com.pokemon.battle.Weather;
import com.pokemon.data.MoveFlags;
import com.pokemon.data.TypeChart;
import java.util.Objects;

public class FormulaDamage implements IEffect
{
    public static final double CRITICAL_HIT_MULTIPLIER = 1.5;

    private final INumber      power;
    private final MoveCategory category;
    private final int          critRate;

    public FormulaDamage(INumber power)
    {
        this(power, MoveCategory.PHYSICAL, 0);
    }

    public FormulaDamage(INumber power, MoveCategory category)
    {
        this(power, category, 0);
    }

    public FormulaDamage(INumber power, MoveCategory category, int critRate)
    {
        this.power    = Objects.requireNonNull(power, "power must not be null");
        this.category = Objects.requireNonNull(category, "category must not be null");
        if (this.category == MoveCategory.STATUS)
        {
            throw new IllegalArgumentException("FormulaDamage does not support MoveCategory.STATUS");
        }
        if (critRate < 0)
        {
            throw new IllegalArgumentException("critRate must be >= 0, got " + critRate);
        }
        this.critRate = critRate;
    }

    public MoveCategory getCategory()
    {
        return category;
    }

    public int getCritRate()
    {
        return critRate;
    }

    /** Gen VI+ critical hit stage probability: 0 -> 1/24, 1 -> 1/8, 2 -> 1/2, 3+ -> 1/1. */
    public static double critChanceForStage(int critStage)
    {
        if (critStage <= 0)
        {
            return 1.0 / 24.0;
        }
        if (critStage == 1)
        {
            return 1.0 / 8.0;
        }
        if (critStage == 2)
        {
            return 1.0 / 2.0;
        }
        return 1.0;
    }

    @Override
    public void apply(Battle battle)
    {
        Battler attacker = battle.getAttacker();
        Battler defender = battle.getDefender();

        Element rawElement = battle.getCurrentMoveElement();
        AbilityContext atkCtx = new AbilityContext(battle, attacker, defender);
        AbilityContext defCtx = new AbilityContext(battle, defender, attacker);
        double rawPower = power.evaluate(battle);
        String moveSlug = battle.getCurrentMoveSlug();
        MoveContext rawMoveCtx = new MoveContext(moveSlug, rawElement != null ? rawElement : Element.NORMAL,
            category, rawPower, MoveFlags.forSlug(moveSlug));

        // Family 5: Move element rewrite (-ate abilities, Normalize, Liquid Voice)
        Element moveElement = rawElement != null
            ? attacker.getAbility().modifyMoveElement(atkCtx, rawMoveCtx)
            : null;
        MoveContext moveCtx = new MoveContext(moveSlug, moveElement != null ? moveElement : Element.NORMAL,
            category, rawPower, MoveFlags.forSlug(moveSlug));

        if (moveElement != null && !battle.canBypassDefenderAbility(attacker, defender)
            && defender.getAbility().onIncomingMoveIntercept(defCtx, moveCtx))
        {
            battle.clearLastDamage();
            return;
        }

        double effectiveness = 1.0;
        if (moveElement != null)
        {
            effectiveness = com.pokemon.abilities.AbilityHooks.effectiveTypeMultiplier(atkCtx, moveElement, defender);
            if (effectiveness == 0.0)
            {
                System.out.println("  It has no effect on " + defender.getName() + "!");
                battle.clearLastDamage();
                return;
            }
        }

        // ADR-0004 Step 5: crit roll precedes 0.85..1.00 variance; Battle Armor / Shell Armor block crits
        boolean critBlocked = !battle.canBypassDefenderAbility(attacker, defender)
            && defender.getAbility().blocksCrit(defCtx);
        int effectiveCritStage = Math.max(0, attacker.getAbility().modifyCritStage(atkCtx, moveCtx, critRate));
        boolean criticalHit = !critBlocked && (effectiveCritStage >= 3
            || battle.nextDouble() < critChanceForStage(effectiveCritStage));
        battle.setLastHitWasCritical(criticalHit);

        Weather effectiveWeather = battle.getEffectiveWeather();

        boolean ignoreAtkStages = !battle.canBypassDefenderAbility(attacker, defender)
            && defender.getAbility().ignoresAttackerStatStages(defCtx);
        boolean ignoreDefStages = attacker.getAbility().ignoresTargetStatStages(atkCtx);

        int attackStat = ignoreAtkStages
            ? attacker.getEffectiveStatIgnoringStages(
                category == MoveCategory.PHYSICAL ? com.pokemon.battle.Stat.ATTACK : com.pokemon.battle.Stat.SP_ATTACK,
                effectiveWeather)
            : category.offensiveStat(attacker, criticalHit);
        int defenseStat = ignoreDefStages
            ? defender.getEffectiveStatIgnoringStages(
                category == MoveCategory.PHYSICAL ? com.pokemon.battle.Stat.DEFENSE : com.pokemon.battle.Stat.SP_DEFENSE,
                effectiveWeather)
            : category.defensiveStat(defender, criticalHit);

        double weatherDefenseMod = effectiveWeather.defenseMultiplier(defender, category);
        if (weatherDefenseMod != 1.0)
        {
            defenseStat = Math.max(1, (int) Math.floor(defenseStat * weatherDefenseMod));
        }

        double basePower = attacker.getAbility().modifyOutgoingPower(atkCtx, moveCtx, rawPower);
        // -ate / Normalize 1.2x bonus when element was rewritten
        if (rawElement != null && moveElement != rawElement
            && !"liquid-voice".equals(attacker.getAbility().getSlug()))
        {
            basePower *= 1.2;
        }
        int level = attacker.getLevel();

        double damage = (((2.0 * level / 5.0 + 2.0) * basePower * attackStat / defenseStat) / 50.0) + 2.0;

        if (moveElement != null)
        {
            if (attacker.hasElement(moveElement))
            {
                damage *= attacker.getAbility().modifyStab(atkCtx, moveCtx, 1.5);
            }
            damage *= effectiveness;
            damage *= effectiveWeather.damageMultiplier(moveElement);
        }

        double randomFactor = 0.85 + battle.nextDouble() * 0.15;
        damage *= randomFactor;

        if (criticalHit)
        {
            damage *= attacker.getAbility().modifyCritMultiplier(atkCtx, moveCtx, CRITICAL_HIT_MULTIPLIER);
        }

        if (category == MoveCategory.PHYSICAL && attacker.getMajorStatus() == MajorStatus.BURNED
            && !attacker.getAbility().ignoresBurnAttackPenalty())
        {
            damage *= 0.5;
        }

        damage = attacker.getAbility().modifyOutgoingDamage(atkCtx, moveCtx, damage);
        if (!battle.canBypassDefenderAbility(attacker, defender))
        {
            damage = defender.getAbility().modifyIncomingDamage(defCtx, moveCtx, damage);
        }

        if (criticalHit)
        {
            System.out.println("  A critical hit!");
        }
        if (moveElement != null)
        {
            if (effectiveness > 1.0)
            {
                System.out.println("  It's super effective!");
            }
            else if (effectiveness < 1.0)
            {
                System.out.println("  It's not very effective...");
            }
        }

        int hpBeforeHit = defender.getCurrentHp();
        int finalDamage = (int) Math.max(1.0, damage);
        boolean endured = false;

        if (defender.getCurrentHp() == defender.getMaxHp()
            && finalDamage >= defender.getCurrentHp()
            && !battle.canBypassDefenderAbility(attacker, defender)
            && defender.getAbility().survivesLethalHit(defCtx))
        {
            finalDamage = defender.getMaxHp() - 1;
            endured = true;
        }

        defender.takeDamage(finalDamage);
        battle.recordAttackDamage(finalDamage, category);
        System.out.printf("  %s dealt %d damage to %s!%n", attacker.getName(), finalDamage, defender.getName());

        if (endured)
        {
            System.out.println("  " + defender.getName() + " endured the hit!");
        }

        // Parental Bond second hit
        double extraHitMult = attacker.getAbility().getExtraHitMultiplier();
        if (extraHitMult > 0.0 && finalDamage > 0 && !defender.isFainted())
        {
            int bonusDmg = Math.max(1, (int) Math.floor(finalDamage * extraHitMult));
            defender.takeDamage(bonusDmg);
            battle.recordAttackDamage(finalDamage + bonusDmg, category);
            System.out.printf("  %s dealt %d bonus damage to %s!%n", attacker.getName(), bonusDmg, defender.getName());
        }

        if (finalDamage > 0)
        {
            boolean makesContact = moveCtx.hasFlag(MoveFlags.MoveFlag.CONTACT)
                && !attacker.getAbility().overridesContactFalse();

            if (!defender.isFainted())
            {
                attacker.getAbility().onHitDealt(atkCtx, moveCtx, finalDamage);
                if (makesContact)
                {
                    attacker.getAbility().onContactDealt(atkCtx, moveCtx);
                }
                defender.getAbility().onHitTaken(defCtx, moveCtx, finalDamage, criticalHit, hpBeforeHit);
            }
            else
            {
                defender.getAbility().onFaintFromHit(defCtx, moveCtx, hpBeforeHit);
                attacker.getAbility().onKoDealt(atkCtx, moveCtx);
            }

            if (makesContact && !attacker.isFainted())
            {
                defender.getAbility().onContactTaken(defCtx, moveCtx);
            }
        }
    }
}
