package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.api.INumber;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.Weather;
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

        Element moveElement = battle.getCurrentMoveElement();
        double effectiveness = 1.0;
        if (moveElement != null)
        {
            effectiveness = TypeChart.getEffectiveness(moveElement, defender.getElements());
            if (effectiveness == 0.0)
            {
                System.out.println("  It has no effect on " + defender.getName() + "!");
                battle.clearLastDamage();
                return;
            }
        }

        // ADR-0004 Step 5: crit roll precedes the 0.85..1.00 damage variance draw;
        // stage 3+ guarantees a crit without consuming RNG.
        boolean criticalHit = critRate >= 3
            || battle.nextDouble() < critChanceForStage(critRate);
        battle.setLastHitWasCritical(criticalHit);

        Weather effectiveWeather = battle.getEffectiveWeather();

        int attackStat  = category.offensiveStat(attacker, criticalHit);
        int defenseStat = category.defensiveStat(defender, criticalHit);
        double weatherDefenseMod = effectiveWeather.defenseMultiplier(defender, category);
        if (weatherDefenseMod != 1.0)
        {
            defenseStat = Math.max(1, (int) Math.floor(defenseStat * weatherDefenseMod));
        }

        double basePower = power.evaluate(battle);
        int level = attacker.getLevel();

        double damage = (((2.0 * level / 5.0 + 2.0) * basePower * attackStat / defenseStat) / 50.0) + 2.0;

        if (moveElement != null)
        {
            if (attacker.hasElement(moveElement))
            {
                damage *= 1.5;
            }
            damage *= effectiveness;
            damage *= effectiveWeather.damageMultiplier(moveElement);
        }

        double randomFactor = 0.85 + battle.nextDouble() * 0.15;
        damage *= randomFactor;

        if (criticalHit)
        {
            damage *= CRITICAL_HIT_MULTIPLIER;
        }

        if (category == MoveCategory.PHYSICAL && attacker.isBurned())
        {
            damage *= 0.5;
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

        int finalDamage = (int) Math.max(1.0, damage);
        boolean endured = false;

        if (defender.getCurrentHp() == defender.getMaxHp()
            && finalDamage >= defender.getCurrentHp()
            && defender.getAbility().getSurvivesLethalHit().check(battle))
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
    }
}
