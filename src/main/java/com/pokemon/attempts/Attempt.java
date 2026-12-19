package com.pokemon.attempts;

import com.pokemon.abilities.AbilityContext;
import com.pokemon.abilities.MoveContext;
import com.pokemon.api.*;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.conditions.AlwaysHit;
import com.pokemon.conditions.ConditionalCondition;
import com.pokemon.conditions.Probability;
import com.pokemon.data.MoveFlags;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.MoveCategory;

/**
 * Leaf attempt. Has its own accuracy roll, animation, and three effect slots:
 *   onHit  — applied when accuracy check passes
 *   onMiss — applied when accuracy check fails   (defaults to NoEffect)
 *   after  — always applied                      (defaults to NoEffect)
 *
 * Fixed-chance {@link Probability} accuracy rolls scale by net ACC - EVA stages.
 * {@link AlwaysHit} (guaranteed-hit / {@code accuracy == null}) and dynamic
 * {@link Probability}(INumber) (e.g. OHKO) bypass ACC/EVA stage modifiers.
 * Opponent-targeted attempts respect semi-invulnerable states via {@link MoveFlags}.
 */
public class Attempt implements IAttempt
{
    private final String             animationName;
    private final ICondition<Battle> accuracy;
    private final IEffect            onHit;
    private final IEffect            onMiss;
    private final IEffect            after;
    private final boolean            targetsDefender;

    /** Full constructor. A null accuracy condition maps to {@link AlwaysHit#INSTANCE}. */
    public Attempt(String animationName,
                   ICondition<Battle> accuracy,
                   IEffect onHit,
                   IEffect onMiss,
                   IEffect after)
    {
        this(animationName, accuracy, onHit, onMiss, after, true);
    }

    private Attempt(String animationName,
                    ICondition<Battle> accuracy,
                    IEffect onHit,
                    IEffect onMiss,
                    IEffect after,
                    boolean targetsDefender)
    {
        this.animationName   = animationName;
        this.accuracy        = accuracy != null ? accuracy : AlwaysHit.INSTANCE;
        this.onHit           = onHit != null ? onHit : NoEffect.INSTANCE;
        this.onMiss          = onMiss != null ? onMiss : NoEffect.INSTANCE;
        this.after           = after != null ? after : NoEffect.INSTANCE;
        this.targetsDefender = targetsDefender;
    }

    /** Convenience constructor — onMiss and after default to NoEffect (Null Object Pattern). */
    public Attempt(String animationName, ICondition<Battle> accuracy, IEffect onHit)
    {
        this(animationName, accuracy, onHit, NoEffect.INSTANCE, NoEffect.INSTANCE, true);
    }

    /** Convenience constructor — 100% base accuracy (scaled by ACC/EVA stages). */
    public Attempt(String animationName, IEffect onHit)
    {
        this(animationName, new Probability<>(1.0), onHit, NoEffect.INSTANCE, NoEffect.INSTANCE, true);
    }

    /** Full constructor with 100% base accuracy — onMiss and after are explicit. */
    public Attempt(String animationName, IEffect onHit, IEffect onMiss, IEffect after)
    {
        this(animationName, new Probability<>(1.0), onHit, onMiss, after, true);
    }

    /** Guaranteed-hit opponent-targeted attempt ({@code accuracy == null}): bypasses ACC/EVA and consumes no RNG. */
    public static Attempt guaranteed(String animationName, IEffect onHit)
    {
        return new Attempt(animationName, AlwaysHit.INSTANCE, onHit, NoEffect.INSTANCE, NoEffect.INSTANCE, true);
    }

    /** Guaranteed-hit opponent-targeted attempt with explicit onMiss and after effects. */
    public static Attempt guaranteed(String animationName, IEffect onHit, IEffect onMiss, IEffect after)
    {
        return new Attempt(animationName, AlwaysHit.INSTANCE, onHit, onMiss, after, true);
    }

    /** Self- or field-targeted attempt: guaranteed hit, consumes no RNG, and ignores opponent semi-invulnerability. */
    public static Attempt selfTargeted(String animationName, IEffect onHit)
    {
        return new Attempt(animationName, AlwaysHit.INSTANCE, onHit, NoEffect.INSTANCE, NoEffect.INSTANCE, false);
    }

    /** Self- or field-targeted attempt with explicit onMiss and after effects. */
    public static Attempt selfTargeted(String animationName, IEffect onHit, IEffect onMiss, IEffect after)
    {
        return new Attempt(animationName, AlwaysHit.INSTANCE, onHit, onMiss, after, false);
    }

    private boolean rollAccuracy(Battle battle)
    {
        Battler attacker = battle.getAttacker();
        Battler defender = battle.getDefender();
        Element element = battle.getCurrentMoveElement() != null ? battle.getCurrentMoveElement() : Element.NORMAL;
        MoveContext move = new MoveContext(battle.getCurrentMoveSlug(), element, MoveCategory.STATUS,
            0.0, MoveFlags.forSlug(battle.getCurrentMoveSlug()));
        AbilityContext atkCtx = new AbilityContext(battle, attacker, defender);
        AbilityContext defCtx = new AbilityContext(battle, defender, attacker);

        if (attacker.getAbility().bypassesAccuracy(atkCtx, move)
            || defender.getAbility().bypassesAccuracy(defCtx, move))
        {
            return true;
        }

        ICondition<Battle> effectiveAccuracy = accuracy instanceof ConditionalCondition<Battle> conditional
            ? conditional.resolve(battle)
            : accuracy;
        if (effectiveAccuracy instanceof Probability<Battle> probability && probability.isFixedChance())
        {
            int accStage = (!battle.canBypassDefenderAbility(attacker, defender)
                && defender.getAbility().ignoresAttackerStatStages(defCtx))
                ? 0
                : attacker.getStatStage(com.pokemon.battle.Stat.ACCURACY);
            int evaStage = (attacker.getAbility().ignoresEvasion(atkCtx)
                || attacker.getAbility().ignoresTargetStatStages(atkCtx))
                ? 0
                : defender.getStatStage(com.pokemon.battle.Stat.EVASION);
            int net = Math.max(-6, Math.min(6, accStage - evaStage));
            double scale = net >= 0 ? (3.0 + net) / 3.0 : 3.0 / (3.0 - net);
            scale = attacker.getAbility().modifyAccuracy(atkCtx, move, scale);
            if (!battle.canBypassDefenderAbility(attacker, defender))
            {
                scale = defender.getAbility().modifyAccuracy(defCtx, move, scale);
            }
            return probability.checkScaled(battle, scale);
        }
        return effectiveAccuracy.check(battle);
    }

    @Override
    public void execute(Battle battle)
    {
        System.out.println("  *" + animationName + "*");

        if (targetsDefender)
        {
            Battler defender = battle.getDefender();
            if (!defender.canBeTargetedBy(MoveFlags.forSlug(battle.getCurrentMoveSlug())))
            {
                battle.setLastAttemptHit(false);
                battle.clearLastDamage();
                System.out.println("  " + defender.getInvulnerabilityState().dodgeMessage(defender));
                onMiss.apply(battle);
                after.apply(battle);
                return;
            }
            Battler attacker = battle.getAttacker();
            Element element = battle.getCurrentMoveElement();
            if (!defender.isFainted() && element != null && !battle.canBypassDefenderAbility(attacker, defender))
            {
                MoveContext move = new MoveContext(battle.getCurrentMoveSlug(), element, MoveCategory.STATUS,
                    0.0, MoveFlags.forSlug(battle.getCurrentMoveSlug()));
                if (defender.getAbility().onIncomingMoveIntercept(new AbilityContext(battle, defender, attacker), move))
                {
                    battle.setLastAttemptHit(false);
                    battle.clearLastDamage();
                    return;
                }
            }
        }

        if (rollAccuracy(battle))
        {
            battle.setLastAttemptHit(true);
            onHit.apply(battle);
        }
        else
        {
            battle.setLastAttemptHit(false);
            System.out.println("  The attack missed!");
            onMiss.apply(battle);
        }
        after.apply(battle);
    }
}
