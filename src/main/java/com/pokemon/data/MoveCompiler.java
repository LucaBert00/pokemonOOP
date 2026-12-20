package com.pokemon.data;

import com.pokemon.api.IAttempt;
import com.pokemon.api.ICondition;
import com.pokemon.api.IEffect;
import com.pokemon.api.IMove;
import com.pokemon.api.INumber;
import com.pokemon.api.ITarget;
import com.pokemon.attempts.Attempt;
import com.pokemon.attempts.Combo;
import com.pokemon.attempts.ConditionalAttempt;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.InvulnerabilityState;
import com.pokemon.battle.PendingAction;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.conditions.AlwaysHit;
import com.pokemon.conditions.And;
import com.pokemon.conditions.For;
import com.pokemon.conditions.Geq;
import com.pokemon.conditions.HasBenchPokemon;
import com.pokemon.conditions.HasElement;
import com.pokemon.conditions.HasMajorStatus;
import com.pokemon.conditions.HasWeather;
import com.pokemon.conditions.Not;
import com.pokemon.conditions.Or;
import com.pokemon.conditions.Probability;
import com.pokemon.effects.Burn;
import com.pokemon.effects.ConditionalEffect;
import com.pokemon.effects.Drain;
import com.pokemon.effects.Flinch;
import com.pokemon.effects.ForceSwitch;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.Freeze;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.OHKO;
import com.pokemon.effects.Paralysis;
import com.pokemon.effects.Poison;
import com.pokemon.effects.QueuePendingAction;
import com.pokemon.effects.Recharge;
import com.pokemon.effects.RecoilDamage;
import com.pokemon.effects.RestoreHP;
import com.pokemon.effects.Sequence;
import com.pokemon.effects.Sleep;
import com.pokemon.effects.StatStageChange;
import com.pokemon.moves.Move;
import com.pokemon.moves.WithApplicability;
import com.pokemon.moves.WithPrecondition;
import com.pokemon.numbers.ConditionalNumber;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Load-time Hybrid DSL Move Compiler (ADR-0003 &amp; ADR-0004).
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

    private static final Set<String> SELF_TARGETS = Set.of(
        "user",
        "user-and-allies"
    );

    private static final IMove RECHARGE_ACTION = new Move(
        "Recharge",
        Element.NORMAL,
        Attempt.selfTargeted("Recharge", Recharge.INSTANCE)
    );

    /** Catalog 2-turn recharge moves compiled onto {@link PendingAction.Phase#RECHARGE}. */
    private static final Set<String> RECHARGE_SLUGS = Set.of(
        "blast-burn",
        "frenzy-plant",
        "hydro-cannon",
        "rock-wrecker",
        "roar-of-time",
        "prismatic-laser",
        "eternabeam",
        "meteor-assault"
    );

    /** Catalog 2-turn solar charge moves (instant in Sun, half power in non-Sun/non-Clear weather). */
    private static final Set<String> SOLAR_CHARGE_SLUGS = Set.of(
        "solar-blade"
    );

    /** Catalog 2-turn charge moves compiled onto {@link PendingAction.Phase#CHARGE}. */
    private static final Map<String, ChargeSpec> CHARGE_SPECS = Map.of(
        "razor-wind",   new ChargeSpec("whipped up a whirlwind!", null, 0),
        "sky-attack",   new ChargeSpec("became cloaked in a harsh light!", null, 0),
        "freeze-shock", new ChargeSpec("became cloaked in a freezing light!", null, 0),
        "ice-burn",     new ChargeSpec("became cloaked in freezing air!", null, 0),
        "geomancy",     new ChargeSpec("is absorbing power!", null, 0),
        "skull-bash",   new ChargeSpec("tucked in its head!", Stat.DEFENSE, 1),
        "meteor-beam",  new ChargeSpec("is overflowing with space power!", Stat.SP_ATTACK, 1)
    );

    /** Catalog 2-turn semi-invulnerable moves compiled onto {@link PendingAction.Phase#SEMI_INVULNERABLE}. */
    private static final Map<String, SemiInvulnerableSpec> SEMI_INVULNERABLE_SPECS = Map.of(
        "bounce",        new SemiInvulnerableSpec(InvulnerabilityState.AIRBORNE, "sprang up!"),
        "phantom-force", new SemiInvulnerableSpec(InvulnerabilityState.VANISHED, "vanished instantly!"),
        "shadow-force",  new SemiInvulnerableSpec(InvulnerabilityState.VANISHED, "vanished instantly!")
    );

    /** Exotic multi-turn/lock moves that must remain UNSUPPORTED rather than degrade to 1-turn attacks. */
    private static final Set<String> EXCLUDED_EXOTIC_SLUGS = Set.of(
        "sky-drop"
    );

    private record ChargeSpec(String announcement, Stat chargeTurnStat, int chargeTurnStages) { }

    private record SemiInvulnerableSpec(InvulnerabilityState state, String announcement) { }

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

        return new CompiledMove(
            entry.slug(),
            entry.displayName(),
            buildInertMove(entry),
            entry.pp(),
            CompilationStatus.UNSUPPORTED
        );
    }

    private IMove tryCompile(MoveEntry entry)
    {
        if (EXCLUDED_EXOTIC_SLUGS.contains(entry.slug()))
        {
            return null;
        }

        MoveMeta meta = entry.meta();
        if (meta == null || meta.category() == null)
        {
            return null;
        }
        if (meta.critRate() < 0 || meta.flinchChance() < 0 || meta.flinchChance() > 100)
        {
            return null;
        }

        ICondition<Battle> accuracy = buildAccuracy(entry.accuracy());

        if (SOLAR_CHARGE_SLUGS.contains(entry.slug()))
        {
            return compileSolarCharge(entry, meta, accuracy);
        }

        ChargeSpec chargeSpec = CHARGE_SPECS.get(entry.slug());
        if (chargeSpec != null)
        {
            return compileChargeMove(entry, meta, accuracy, chargeSpec);
        }

        SemiInvulnerableSpec semiSpec = SEMI_INVULNERABLE_SPECS.get(entry.slug());
        if (semiSpec != null)
        {
            return compileSemiInvulnerableMove(entry, meta, accuracy, semiSpec);
        }

        return compileSingleTurn(entry, meta, accuracy);
    }

    private IMove compileSingleTurn(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        String category = normalizeCategory(meta.category());
        return switch (category)
        {
            case "damage"         -> compileDamage(entry, meta, accuracy);
            case "ailment"        -> compileAilment(entry, meta, accuracy);
            case "heal"           -> compileHeal(entry, meta);
            case "net-good-stats" -> compileNetGoodStats(entry, meta, accuracy);
            case "damage+ailment" -> compileDamageAilment(entry, meta, accuracy);
            case "damage+heal"    -> compileDamageHeal(entry, meta, accuracy);
            case "damage+lower"   -> compileDamageStatChange(entry, meta, accuracy, DEF);
            case "damage+raise"   -> compileDamageStatChange(entry, meta, accuracy, ATK);
            case "ohko"           -> compileOhko(entry, meta);
            case "force-switch"   -> compileForceSwitch(entry, meta, accuracy);
            default               -> null;
        };
    }

    private IMove compileSolarCharge(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (!isDamagingClass(entry.damageClass())
            || !isOpponentTarget(entry.target())
            || !hasFixedPositivePower(entry))
        {
            return null;
        }

        int fullPower = entry.power();
        INumber releasePower = new ConditionalNumber(
            new Or<>(new HasWeather(Weather.SUN), new HasWeather(Weather.NONE)),
            new Exactly(fullPower),
            new Exactly(fullPower / 2.0)
        );
        IMove releaseMove = new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(
                entry.displayName(),
                accuracy,
                new FormulaDamage(releasePower, entry.damageClass(), meta.critRate())
            ),
            entry.priority()
        );
        return new Move(
            entry.displayName(),
            entry.element(),
            new ConditionalAttempt(
                new HasWeather(Weather.SUN),
                new Attempt(
                    entry.displayName(),
                    accuracy,
                    new FormulaDamage(new Exactly(fullPower), entry.damageClass(), meta.critRate())
                ),
                Attempt.selfTargeted(
                    entry.displayName(),
                    new QueuePendingAction(
                        PendingAction.charge(releaseMove),
                        "took in sunlight!"
                    )
                )
            ),
            entry.priority()
        );
    }

    private IMove compileChargeMove(
        MoveEntry entry,
        MoveMeta meta,
        ICondition<Battle> accuracy,
        ChargeSpec spec
    )
    {
        IMove releaseMove;
        if (spec.chargeTurnStat() != null)
        {
            if (!isDamagingClass(entry.damageClass())
                || !isOpponentTarget(entry.target())
                || !hasFixedPositivePower(entry))
            {
                return null;
            }
            List<IEffect> releaseEffects = new ArrayList<>();
            releaseEffects.add(new FormulaDamage(new Exactly(entry.power()), entry.damageClass(), meta.critRate()));
            appendFlinch(releaseEffects, meta);
            releaseMove = new Move(
                entry.displayName(),
                entry.element(),
                new Attempt(entry.displayName(), accuracy, combineEffects(releaseEffects)),
                entry.priority()
            );
        }
        else
        {
            releaseMove = compileSingleTurn(entry, meta, accuracy);
            if (releaseMove == null)
            {
                return null;
            }
        }

        List<IEffect> chargeTurnEffects = new ArrayList<>();
        if (spec.chargeTurnStat() != null && spec.chargeTurnStages() != 0)
        {
            chargeTurnEffects.add(new StatStageChange(ATK, spec.chargeTurnStat(), spec.chargeTurnStages()));
        }
        chargeTurnEffects.add(new QueuePendingAction(PendingAction.charge(releaseMove), spec.announcement()));

        return new Move(
            entry.displayName(),
            entry.element(),
            Attempt.selfTargeted(entry.displayName(), combineEffects(chargeTurnEffects)),
            entry.priority()
        );
    }

    private IMove compileSemiInvulnerableMove(
        MoveEntry entry,
        MoveMeta meta,
        ICondition<Battle> accuracy,
        SemiInvulnerableSpec spec
    )
    {
        IMove releaseMove = compileSingleTurn(entry, meta, accuracy);
        if (releaseMove == null)
        {
            return null;
        }
        return new Move(
            entry.displayName(),
            entry.element(),
            Attempt.selfTargeted(
                entry.displayName(),
                new QueuePendingAction(
                    PendingAction.semiInvulnerable(spec.state(), releaseMove),
                    spec.announcement()
                )
            ),
            entry.priority()
        );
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

        IEffect damage = new FormulaDamage(new Exactly(entry.power()), entry.damageClass(), meta.critRate());

        // Multi-hit moves (Combo)
        if (meta.minHits() != null || meta.maxHits() != null)
        {
            if (meta.drain() != 0 || RECHARGE_SLUGS.contains(entry.slug()))
            {
                return null;
            }
            INumber hits = buildHitCount(meta.minHits(), meta.maxHits());
            if (hits == null)
            {
                return null;
            }
            List<IEffect> perHit = new ArrayList<>();
            perHit.add(damage);
            appendFlinch(perHit, meta);
            return new Move(
                entry.displayName(),
                entry.element(),
                new Combo(entry.displayName(), accuracy, hits, combineEffects(perHit)),
                entry.priority()
            );
        }

        // Single-hit (optionally with recoil, flinch, and/or recharge)
        if (meta.drain() > 0 || meta.drain() < -100)
        {
            return null;
        }

        List<IEffect> effects = new ArrayList<>();
        effects.add(damage);
        if (meta.drain() < 0)
        {
            effects.add(buildRecoilEffect(meta));
        }
        appendFlinch(effects, meta);
        appendRechargeIfRequired(entry.slug(), effects);

        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, combineEffects(effects)),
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
            || meta.maxHits() != null
            || meta.critRate() != 0
            || meta.flinchChance() != 0)
        {
            return null;
        }

        IEffect statusEffect = buildMajorStatusEffect(meta.ailment());
        if (statusEffect == null)
        {
            return null;
        }

        IMove base = new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, statusEffect),
            entry.priority()
        );

        IMove withPrecondition = new WithPrecondition(
            new Not<>(new For(DEF, new HasMajorStatus())),
            base,
            STATUS_PRECONDITION_FAILED
        );

        ICondition<Battler> applicability = buildAilmentApplicability(meta.ailment(), entry.element());
        return applicability != null
            ? new WithApplicability(applicability, withPrecondition)
            : withPrecondition;
    }

    private IMove compileHeal(MoveEntry entry, MoveMeta meta)
    {
        if (entry.damageClass() != MoveCategory.STATUS
            || !SELF_TARGETS.contains(entry.target())
            || meta.healing() <= 0
            || meta.healing() > 100
            || !entry.statChanges().isEmpty()
            || meta.drain() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || !hasNoAilment(meta)
            || meta.critRate() != 0
            || meta.flinchChance() != 0)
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
            Attempt.selfTargeted(entry.displayName(), heal),
            entry.priority()
        );
    }

    private IMove compileNetGoodStats(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (entry.damageClass() != MoveCategory.STATUS
            || !hasNoAilment(meta)
            || meta.drain() != 0
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || meta.critRate() != 0
            || meta.flinchChance() != 0)
        {
            return null;
        }

        boolean selfTarget = SELF_TARGETS.contains(entry.target());
        boolean oppTarget  = isOpponentTarget(entry.target());
        if (!selfTarget && !oppTarget)
        {
            return null;
        }

        ITarget statTarget = selfTarget ? ATK : DEF;
        IEffect statEffect = buildStatEffect(entry.statChanges(), statTarget);
        if (statEffect == null)
        {
            return null;
        }

        IAttempt attempt = selfTarget
            ? Attempt.selfTargeted(entry.displayName(), statEffect)
            : new Attempt(entry.displayName(), accuracy, statEffect);

        return new Move(
            entry.displayName(),
            entry.element(),
            attempt,
            entry.priority()
        );
    }

    private IMove compileDamageAilment(MoveEntry entry, MoveMeta meta, ICondition<Battle> accuracy)
    {
        if (!isDamagingClass(entry.damageClass())
            || !isOpponentTarget(entry.target())
            || !hasFixedPositivePower(entry)
            || !entry.statChanges().isEmpty()
            || meta.drain() > 0
            || meta.drain() < -100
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

        List<IEffect> effects = new ArrayList<>();
        effects.add(new FormulaDamage(new Exactly(entry.power()), entry.damageClass(), meta.critRate()));
        if (meta.drain() < 0)
        {
            effects.add(buildRecoilEffect(meta));
        }
        effects.add(gateOnDamage(applyChance(statusEffect, meta.ailmentChance())));
        appendFlinch(effects, meta);
        appendRechargeIfRequired(entry.slug(), effects);

        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, combineEffects(effects)),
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

        List<IEffect> effects = new ArrayList<>();
        effects.add(new FormulaDamage(new Exactly(entry.power()), entry.damageClass(), meta.critRate()));
        effects.add(new Drain(ATK, new Exactly(meta.drain() / 100.0)));
        appendFlinch(effects, meta);
        appendRechargeIfRequired(entry.slug(), effects);

        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, combineEffects(effects)),
            entry.priority()
        );
    }

    private IMove compileDamageStatChange(
        MoveEntry entry,
        MoveMeta meta,
        ICondition<Battle> accuracy,
        ITarget statTarget
    )
    {
        if (!isDamagingClass(entry.damageClass())
            || !isOpponentTarget(entry.target())
            || !hasFixedPositivePower(entry)
            || meta.drain() > 0
            || meta.drain() < -100
            || meta.healing() != 0
            || meta.minHits() != null
            || meta.maxHits() != null
            || !hasNoAilment(meta))
        {
            return null;
        }

        IEffect statEffect = buildStatEffect(entry.statChanges(), statTarget);
        if (statEffect == null)
        {
            return null;
        }

        List<IEffect> effects = new ArrayList<>();
        effects.add(new FormulaDamage(new Exactly(entry.power()), entry.damageClass(), meta.critRate()));
        if (meta.drain() < 0)
        {
            effects.add(buildRecoilEffect(meta));
        }
        effects.add(gateOnDamage(applyChance(statEffect, meta.statChance())));
        appendFlinch(effects, meta);
        appendRechargeIfRequired(entry.slug(), effects);

        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, combineEffects(effects)),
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
            || !hasNoAilment(meta)
            || meta.critRate() != 0
            || meta.flinchChance() != 0)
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
            if (meta.critRate() != 0 || meta.flinchChance() != 0)
            {
                return null;
            }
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

        if (!hasFixedPositivePower(entry))
        {
            return null;
        }

        List<IEffect> effects = new ArrayList<>();
        effects.add(new FormulaDamage(new Exactly(entry.power()), entry.damageClass(), meta.critRate()));
        appendFlinch(effects, meta);
        effects.add(
            new ConditionalEffect(
                new And<>(new Geq(new LastDamageDealt(), 1.0), new HasBenchPokemon(DEF)),
                new ForceSwitch(DEF)
            )
        );
        return new Move(
            entry.displayName(),
            entry.element(),
            new Attempt(entry.displayName(), accuracy, combineEffects(effects)),
            entry.priority()
        );
    }

    private static IMove buildInertMove(MoveEntry entry)
    {
        return new Move(
            entry.displayName(),
            entry.element(),
            Attempt.guaranteed(entry.displayName(), NoEffect.INSTANCE),
            entry.priority()
        );
    }

    private static String normalizeCategory(String rawCategory)
    {
        return switch (rawCategory)
        {
            case "damage-ailment" -> "damage+ailment";
            case "damage-lower"   -> "damage+lower";
            case "damage-raise"   -> "damage+raise";
            case "damage-heal"    -> "damage+heal";
            default               -> rawCategory;
        };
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
        if (accuracy <= 0)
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

    private static ICondition<Battler> buildAilmentApplicability(String ailment, Element moveElement)
    {
        return switch (ailment)
        {
            case "burn" -> new Not<>(new HasElement(Element.FIRE));
            case "freeze" -> new Not<>(new HasElement(Element.ICE));
            case "poison" -> new And<>(
                new Not<>(new HasElement(Element.POISON)),
                new Not<>(new HasElement(Element.STEEL))
            );
            case "paralysis" -> moveElement == Element.ELECTRIC
                ? new And<>(
                    new Not<>(new HasElement(Element.GROUND)),
                    new Not<>(new HasElement(Element.ELECTRIC))
                )
                : new Not<>(new HasElement(Element.ELECTRIC));
            default -> null;
        };
    }

    private static Stat mapStat(String statName)
    {
        if (statName == null)
        {
            return null;
        }
        return switch (statName)
        {
            case "attack"          -> Stat.ATTACK;
            case "defense"         -> Stat.DEFENSE;
            case "special-attack"  -> Stat.SP_ATTACK;
            case "special-defense" -> Stat.SP_DEFENSE;
            case "speed"           -> Stat.SPEED;
            case "accuracy"        -> Stat.ACCURACY;
            case "evasion"         -> Stat.EVASION;
            default                -> null;
        };
    }

    private static IEffect buildStatEffect(List<StatChange> statChanges, ITarget target)
    {
        if (statChanges == null || statChanges.isEmpty())
        {
            return null;
        }
        List<IEffect> effects = new ArrayList<>(statChanges.size());
        for (StatChange sc : statChanges)
        {
            if (sc == null || sc.change() == 0)
            {
                return null;
            }
            Stat stat = mapStat(sc.stat());
            if (stat == null)
            {
                return null;
            }
            effects.add(new StatStageChange(target, stat, sc.change()));
        }
        return combineEffects(effects);
    }

    private static IEffect buildRecoilEffect(MoveMeta meta)
    {
        double ratio = Math.abs(meta.drain()) / 100.0;
        return gateOnDamage(
            new RecoilDamage(ATK, new Product(new LastDamageDealt(), new Exactly(ratio)))
        );
    }

    private static void appendFlinch(List<IEffect> effects, MoveMeta meta)
    {
        if (meta.flinchChance() > 0)
        {
            effects.add(applyChance(new Flinch(DEF), meta.flinchChance()));
        }
    }

    private static void appendRechargeIfRequired(String slug, List<IEffect> effects)
    {
        if (RECHARGE_SLUGS.contains(slug))
        {
            effects.add(
                new ConditionalEffect(
                    new Geq(new LastDamageDealt(), 1.0),
                    new QueuePendingAction(PendingAction.recharge(RECHARGE_ACTION))
                )
            );
        }
    }

    private static IEffect gateOnDamage(IEffect effect)
    {
        return new ConditionalEffect(new Geq(new LastDamageDealt(), 1.0), effect);
    }

    private static IEffect applyChance(IEffect effect, int percentChance)
    {
        if (percentChance <= 0 || percentChance >= 100)
        {
            return effect;
        }
        return new ConditionalEffect(new Probability<>(percentChance / 100.0), effect);
    }

    private static IEffect combineEffects(List<IEffect> effects)
    {
        if (effects.size() == 1)
        {
            return effects.get(0);
        }
        return new Sequence(effects.toArray(IEffect[]::new));
    }

    private static INumber buildHitCount(Integer minHits, Integer maxHits)
    {
        if (minHits == null || maxHits == null || minHits <= 0 || maxHits < minHits)
        {
            return null;
        }
        if (minHits.equals(maxHits))
        {
            return new Exactly(minHits);
        }
        if (minHits == 2 && maxHits == 5)
        {
            return new Weighted(
                new double[]{2, 0.375},
                new double[]{3, 0.375},
                new double[]{4, 0.125},
                new double[]{5, 0.125}
            );
        }
        int span = maxHits - minHits + 1;
        double weight = 1.0 / span;
        double[][] pairs = new double[span][2];
        for (int i = 0; i < span; i++)
        {
            pairs[i][0] = minHits + i;
            pairs[i][1] = weight;
        }
        return new Weighted(pairs);
    }

    private static boolean isDamagingClass(MoveCategory category)
    {
        return category == MoveCategory.PHYSICAL || category == MoveCategory.SPECIAL;
    }

    private static boolean isOpponentTarget(String target)
    {
        return target != null && OPPONENT_TARGETS.contains(target);
    }

    private static boolean hasFixedPositivePower(MoveEntry entry)
    {
        return entry.power() != null && entry.power() > 0;
    }

    private static boolean hasNoAilment(MoveMeta meta)
    {
        return meta.ailment() == null || "none".equals(meta.ailment());
    }
}
