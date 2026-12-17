package com.pokemon.data;

import com.pokemon.api.ICondition;
import com.pokemon.api.IEffect;
import com.pokemon.api.IMove;
import com.pokemon.api.ITarget;
import com.pokemon.attempts.Attempt;
import com.pokemon.attempts.Combo;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.Stat;
import com.pokemon.conditions.AlwaysHit;
import com.pokemon.conditions.And;
import com.pokemon.conditions.For;
import com.pokemon.conditions.Geq;
import com.pokemon.conditions.HasBenchPokemon;
import com.pokemon.conditions.HasElement;
import com.pokemon.conditions.HasMajorStatus;
import com.pokemon.conditions.Not;
import com.pokemon.conditions.Probability;
import com.pokemon.effects.Burn;
import com.pokemon.effects.ConditionalEffect;
import com.pokemon.effects.RecoilDamage;
import com.pokemon.effects.Drain;
import com.pokemon.effects.ForceSwitch;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.Freeze;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.OHKO;
import com.pokemon.effects.Paralysis;
import com.pokemon.effects.Poison;
import com.pokemon.effects.RestoreHP;
import com.pokemon.effects.Sequence;
import com.pokemon.effects.Sleep;
import com.pokemon.effects.StatStageChange;
import com.pokemon.moves.Move;
import com.pokemon.moves.WithApplicability;
import com.pokemon.moves.WithPrecondition;
import com.pokemon.numbers.Exactly;
import com.pokemon.numbers.LastDamageDealt;
import com.pokemon.numbers.Level;
import com.pokemon.numbers.MaxHP;
import com.pokemon.numbers.Product;
import com.pokemon.numbers.Quotient;
import com.pokemon.numbers.Sum;
import com.pokemon.numbers.Weighted;
import com.pokemon.targets.Attacker;
import com.pokemon.targets.Defender;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Load-time Hybrid DSL Move Compiler (ADR-0003).
 * Resolves curated overrides first, strictly compiles supported normalized PokéAPI
 * move definitions into pure {@code com.pokemon.api} object graphs, and falls back to
 * an inert DSL {@link Move} for unsupported exotic moves.
 */
public final class MoveCompiler
{
    private static final Attacker ATK = new Attacker();
    private static final Defender DEF = new Defender();
    private static final String   STATUS_PRECONDITION_FAILED =
        "  But it failed! Target is already affected by a major status.";

    private static final Set<String> OPPONENT_TARGETS = Set.of(
        "selected-pokemon",
        "all-opponents",
        "random-opponent",
        "all-other-pokemon",
        "selected-pokemon-me-first"
    );

    private final Map<String, IMove> curatedOverrides;

    public MoveCompiler(Map<String, IMove> curatedOverrides)
    {
        Objects.requireNonNull(curatedOverrides, "curatedOverrides must not be null");
        this.curatedOverrides = Collections.unmodifiableMap(new LinkedHashMap<>(curatedOverrides));
    }

    /** Compiles a single normalized {@link MoveEntry} into a {@link CompiledMove}. */
    public CompiledMove compile(MoveEntry entry)
    {
        Objects.requireNonNull(entry, "entry must not be null");

        IMove curated = curatedOverrides.get(entry.slug());
        if (curated != null)
        {
            return new CompiledMove(
                entry.slug(),
                entry.displayName(),
                curated,
                entry.pp(),
                CompilationStatus.CURATED
            );
        }

        IMove compiled = tryCompile(entry);
        if (compiled != null)
        {
            return new CompiledMove(
                entry.slug(),
                entry.displayName(),
                compiled,
                entry.pp(),
                CompilationStatus.COMPILED
            );
        }

        Element element = entry.element() != null ? entry.element() : Element.NORMAL;
        IMove inert = new Move(
            entry.displayName(),
            element,
            Attempt.guaranteed(entry.displayName(), NoEffect.INSTANCE),
            entry.priority()
        );
        return new CompiledMove(
            entry.slug(),
            entry.displayName(),
            inert,
            entry.pp(),
            CompilationStatus.UNSUPPORTED
        );
    }

    private IMove tryCompile(MoveEntry entry)
    {
        MoveMeta meta = entry.meta();
        if (meta == null || entry.element() == null || entry.damageClass() == null)
        {
            return null;
        }
        if (meta.flinchChance() > 0 || meta.critRate() > 0)
        {
            return null;
        }
        if (entry.accuracy() != null && (entry.accuracy() < 0 || entry.accuracy() > 100))
        {
            return null;
        }
        String category = meta.category();
        if (category == null || category.isBlank())
        {
            return null;
        }

        ICondition<Battle> accuracy = buildAccuracy(entry.accuracy());

        return switch (category)
        {
            case "damage"         -> compileDamage(entry, meta, accuracy);
            case "ailment"        -> compileAilment(entry, meta, accuracy);
            case "heal"           -> compileHeal(entry, meta, accuracy);
            case "damage+ailment" -> compileDamageAilment(entry, meta, accuracy);
            case "damage+heal"    -> compileDamageHeal(entry, meta, accuracy);
            case "ohko"           -> compileOhko(entry, meta);
            case "force-switch"   -> compileForceSwitch(entry, meta, accuracy);
            case "net-good-stats" -> compileNetGoodStats(entry, meta, accuracy);
            case "damage+lower"   -> compileDamageStatChange(entry, meta, accuracy, DEF);
            case "damage+raise"   -> compileDamageStatChange(entry, meta, accuracy, ATK);
            default               -> null;
        };
    }

    private IMove compileDamage(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (!isDamagingClass(entry.damageClass())
            || !isOpponentTarget(entry.target())
            || !hasFixedPositivePower(entry)
            || !entry.statChanges().isEmpty()
            || meta.healing() != 0
            || !hasNoAilment(meta))
        {
            return null;
        }

        IEffect damage = new FormulaDamage(new Exactly(entry.power()), entry.damageClass());

        if (meta.minHits() != null || meta.maxHits() != null)
        {
            if (meta.minHits() == null || meta.maxHits() == null || meta.drain() != 0)
            {
                return null;
            }
            int min = meta.minHits();
            int max = meta.maxHits();
            if (min < 1 || max < min)
            {
                return null;
            }
            if (min == max)
            {
                return new Move(
                    entry.displayName(),
                    entry.element(),
                    new Combo(entry.displayName(), accuracy, new Exactly(min), damage),
                    entry.priority()
                );
            }
            if (min == 2 && max == 5)
            {
                return new Move(
                    entry.displayName(),
                    entry.element(),
                    new Combo(entry.displayName(), accuracy, standardMultiHitWeights(), damage),
                    entry.priority()
                );
            }
            return null;
        }

        if (meta.drain() > 0)
        {
            return null;
        }

        IEffect onHit = damage;
        if (meta.drain() < 0)
        {
            double recoilFraction = Math.abs(meta.drain()) / 100.0;
            onHit = new Sequence(
                damage,
                new RecoilDamage(ATK, new Product(new LastDamageDealt(), new Exactly(recoilFraction)))
            );
        }

        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, onHit),
            entry.priority()
        );
    }

    private IMove compileAilment(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (entry.damageClass() != MoveCategory.STATUS
            || !isOpponentTarget(entry.target())
            || !entry.statChanges().isEmpty()
            || meta.drain() != 0
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null)
        {
            return null;
        }

        IEffect statusEffect = buildMajorStatusEffect(meta.ailment());
        if (statusEffect == null)
        {
            return null;
        }

        IEffect onHit = applyChance(statusEffect, meta.ailmentChance());
        IMove base = new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, onHit),
            entry.priority()
        );
        IMove guarded = new WithPrecondition(
            new Not<>(new For(DEF, new HasMajorStatus())),
            base,
            STATUS_PRECONDITION_FAILED
        );
        return wrapStatusApplicability(meta.ailment(), entry.element(), guarded);
    }

    private IMove compileHeal(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (entry.damageClass() != MoveCategory.STATUS
            || !isSelfTarget(entry.target())
            || meta.healing() <= 0
            || meta.healing() > 100
            || !entry.statChanges().isEmpty()
            || meta.drain() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || !hasNoAilment(meta))
        {
            return null;
        }

        IEffect heal = new RestoreHP(
            ATK,
            new Product(new MaxHP(ATK), new Exactly(meta.healing() / 100.0))
        );
        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, heal),
            entry.priority()
        );
    }

    private IMove compileDamageAilment(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (!isDamagingClass(entry.damageClass())
            || !isOpponentTarget(entry.target())
            || !hasFixedPositivePower(entry)
            || !entry.statChanges().isEmpty()
            || meta.drain() != 0
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null)
        {
            return null;
        }

        IEffect statusEffect = buildMajorStatusEffect(meta.ailment());
        if (statusEffect == null)
        {
            return null;
        }

        IEffect damage = new FormulaDamage(new Exactly(entry.power()), entry.damageClass());
        IEffect secondary = applyChance(statusEffect, meta.ailmentChance());
        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, new Sequence(damage, secondary)),
            entry.priority()
        );
    }

    private IMove compileDamageHeal(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (!isDamagingClass(entry.damageClass())
            || !isOpponentTarget(entry.target())
            || !hasFixedPositivePower(entry)
            || meta.drain() <= 0
            || meta.drain() > 100
            || !entry.statChanges().isEmpty()
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || !hasNoAilment(meta))
        {
            return null;
        }

        IEffect damage = new FormulaDamage(new Exactly(entry.power()), entry.damageClass());
        IEffect drain = new Drain(ATK, new Exactly(meta.drain() / 100.0));
        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, new Sequence(damage, drain)),
            entry.priority()
        );
    }

    private IMove compileOhko(MoveEntry entry, MoveMeta meta)
    {
        if (!isOpponentTarget(entry.target())
            || !entry.statChanges().isEmpty()
            || meta.drain() != 0
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || !hasNoAilment(meta))
        {
            return null;
        }

        int baseAcc = entry.accuracy() != null ? entry.accuracy() : 30;
        ICondition<Battle> ohkoAccuracy = new Probability<>(
            new Quotient(
                new Sum(
                    new Sum(new Level(ATK), new Product(new Level(DEF), new Exactly(-1))),
                    new Exactly(baseAcc)
                ),
                new Exactly(100)
            )
        );
        return new WithPrecondition(
            new Geq(new Level(ATK), new Level(DEF)),
            new Move(
                entry.displayName(),
                entry.element(),
                new Attempt(entry.displayName(), ohkoAccuracy, new OHKO(DEF)),
                entry.priority()
            )
        );
    }

    private IMove compileForceSwitch(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (!isOpponentTarget(entry.target())
            || !entry.statChanges().isEmpty()
            || meta.drain() != 0
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || !hasNoAilment(meta))
        {
            return null;
        }

        if (entry.damageClass() == MoveCategory.STATUS)
        {
            return new WithPrecondition(
                new HasBenchPokemon(DEF),
                new Move(
                    entry.displayName(),
                    entry.element(),
                    new Attempt(entry.displayName(), accuracy, new ForceSwitch(DEF)),
                    entry.priority()
                )
            );
        }

        if (isDamagingClass(entry.damageClass()) && hasFixedPositivePower(entry))
        {
            IEffect damage = new FormulaDamage(new Exactly(entry.power()), entry.damageClass());
            return new Move(
                entry.displayName(),
                entry.element(),
                new Attempt(
                    entry.displayName(),
                    accuracy,
                    new Sequence(damage, new ConditionalEffect(new HasBenchPokemon(DEF), new ForceSwitch(DEF)))
                ),
                entry.priority()
            );
        }

        return null;
    }

    private IMove compileNetGoodStats(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (entry.damageClass() != MoveCategory.STATUS
            || meta.drain() != 0
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || !hasNoAilment(meta))
        {
            return null;
        }

        Integer attackStages = extractAttackOnlyStages(entry.statChanges());
        if (attackStages == null)
        {
            return null;
        }

        ITarget statTarget = isSelfTarget(entry.target())
            ? ATK
            : (isOpponentTarget(entry.target()) ? DEF : null);
        if (statTarget == null)
        {
            return null;
        }

        IEffect statEffect = new StatStageChange(statTarget, Stat.ATTACK, attackStages);
        IEffect onHit = applyChance(statEffect, meta.statChance());
        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, onHit),
            entry.priority()
        );
    }

    private IMove compileDamageStatChange(MoveEntry entry, MoveMeta meta,
                                          ICondition<Battle> accuracy, ITarget statTarget)
    {
        if (!isDamagingClass(entry.damageClass())
            || !isOpponentTarget(entry.target())
            || !hasFixedPositivePower(entry)
            || meta.drain() != 0
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || !hasNoAilment(meta))
        {
            return null;
        }

        Integer attackStages = extractAttackOnlyStages(entry.statChanges());
        if (attackStages == null)
        {
            return null;
        }

        IEffect damage = new FormulaDamage(new Exactly(entry.power()), entry.damageClass());
        IEffect statEffect = new StatStageChange(statTarget, Stat.ATTACK, attackStages);
        IEffect secondary = applyChance(statEffect, meta.statChance());
        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, new Sequence(damage, secondary)),
            entry.priority()
        );
    }

    private static ICondition<Battle> buildAccuracy(Integer accuracy)
    {
        if (accuracy == null)
        {
            return AlwaysHit.INSTANCE;
        }
        if (accuracy >= 100)
        {
            return new Probability<>(1.0);
        }
        if (accuracy == 0)
        {
            return new Probability<>(0.0);
        }
        return new Probability<>(accuracy / 100.0);
    }

    private static IEffect buildMajorStatusEffect(String ailment)
    {
        if (ailment == null)
        {
            return null;
        }
        return switch (ailment)
        {
            case "paralysis" -> new Paralysis(DEF);
            case "burn"      -> new Burn(DEF);
            case "freeze"    -> new Freeze(DEF);
            case "poison"    -> new Poison(DEF);
            case "sleep"     -> new Sleep(DEF);
            default          -> null;
        };
    }

    private static IMove wrapStatusApplicability(String ailment, Element moveElement, IMove inner)
    {
        return switch (ailment)
        {
            case "burn" -> new WithApplicability(
                new Not<>(new HasElement(Element.FIRE)),
                inner
            );
            case "poison" -> new WithApplicability(
                new And<>(
                    new Not<>(new HasElement(Element.POISON)),
                    new Not<>(new HasElement(Element.STEEL))
                ),
                inner
            );
            case "paralysis" ->
            {
                ICondition<Battler> immunity = moveElement == Element.ELECTRIC
                    ? new And<>(
                        new Not<>(new HasElement(Element.ELECTRIC)),
                        new Not<>(new HasElement(Element.GROUND)))
                    : new Not<>(new HasElement(Element.ELECTRIC));
                yield new WithApplicability(immunity, inner);
            }
            case "freeze" -> new WithApplicability(
                new Not<>(new HasElement(Element.ICE)),
                inner
            );
            default -> inner;
        };
    }

    private static IEffect applyChance(IEffect effect, int chancePercent)
    {
        if (chancePercent <= 0 || chancePercent >= 100)
        {
            return effect;
        }
        return new ConditionalEffect(new Probability<>(chancePercent / 100.0), effect);
    }

    private static Integer extractAttackOnlyStages(List<StatChange> statChanges)
    {
        if (statChanges == null || statChanges.isEmpty())
        {
            return null;
        }
        int totalStages = 0;
        for (StatChange sc : statChanges)
        {
            if (sc == null || !"attack".equals(sc.stat()) || sc.change() == 0)
            {
                return null;
            }
            totalStages += sc.change();
        }
        return totalStages == 0 ? null : totalStages;
    }

    private static Weighted standardMultiHitWeights()
    {
        return new Weighted(
            new double[]{2, 0.375},
            new double[]{3, 0.375},
            new double[]{4, 0.125},
            new double[]{5, 0.125}
        );
    }

    private static boolean isDamagingClass(MoveCategory damageClass)
    {
        return damageClass == MoveCategory.PHYSICAL || damageClass == MoveCategory.SPECIAL;
    }

    private static boolean hasFixedPositivePower(MoveEntry entry)
    {
        return entry.power() != null && entry.power() > 0;
    }

    private static boolean isSelfTarget(String target)
    {
        return "user".equals(target);
    }

    private static boolean isOpponentTarget(String target)
    {
        return target != null && OPPONENT_TARGETS.contains(target);
    }

    private static boolean hasNoAilment(MoveMeta meta)
    {
        return meta.ailment() == null || "none".equals(meta.ailment());
    }
}
