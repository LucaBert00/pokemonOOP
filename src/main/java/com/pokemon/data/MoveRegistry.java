package com.pokemon.data;

import com.pokemon.api.*;
import com.pokemon.attempts.*;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Element;
import com.pokemon.battle.InvulnerabilityState;
import com.pokemon.battle.PendingAction;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.conditions.*;
import com.pokemon.effects.*;
import com.pokemon.moves.*;
import com.pokemon.numbers.*;
import com.pokemon.targets.*;
import java.io.Reader;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Central move registry backed by the Hybrid DSL Move Compiler (ADR-0003).
 * Resolves curated overrides first (all 38 Fase 4 moves + weather setters),
 * compiles normalized PokéAPI JSON entries from {@code data/moves.json} into
 * {@code com.pokemon.api} object graphs, and provides an inert DSL fallback for
 * unsupported exotic moves.
 */
public class MoveRegistry
{
    private static final Attacker ATK = new Attacker();
    private static final Defender DEF = new Defender();
    private static final String   STATUS_PRECONDITION_FAILED =
        "  But it failed! Target is already affected by a major status.";

    private static final Map<String, IMove>        CURATED_OVERRIDES = createCuratedOverrides();
    private static final MoveCompiler              COMPILER          = new MoveCompiler(CURATED_OVERRIDES);
    private static final Map<String, CompiledMove> REGISTRY          = loadCatalog(Catalog.loadMovesFromClasspath());

    private static Map<String, IMove> createCuratedOverrides()
    {
        Map<String, IMove> curated = new LinkedHashMap<>();

        // ── From the video examples ───────────────────────────────────────────

        // 1. Tackle  (Chapter 27)
        curated.put("tackle", new Move(
            "Tackle", Element.NORMAL,
            new Attempt(
                "Tackle",
                new Probability<>(0.95),
                new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)
            )
        ));

        // 2. Body Slam  (Chapter 28) — damage + 30% paralysis on hit
        curated.put("body-slam", new Move(
            "Body Slam", Element.NORMAL,
            new Attempt(
                "Body Slam",
                new Sequence(
                    new FormulaDamage(new Exactly(85), MoveCategory.PHYSICAL),
                    new ConditionalEffect(
                        new Probability<>(0.30),
                        new Paralysis(DEF)
                    )
                )
            )
        ));

        // 3. Triple Kick  (Chapter 29) — Cascade of 3 escalating attempts, 10/20/30 damage
        curated.put("triple-kick", new Move(
            "Triple Kick", Element.FIGHTING,
            new Cascade(
                3,
                step -> new Attempt(
                    "Kick",
                    new Probability<>(0.90),
                    new FormulaDamage(new Exactly((step + 1) * 10), MoveCategory.PHYSICAL)
                )
            )
        ));

        // 4. Jump Kick  (Chapter 30) — crash damage on miss (half attacker's max HP)
        curated.put("jump-kick", new Move(
            "Jump Kick", Element.FIGHTING,
            new Attempt(
                "Jump Kick",
                new Probability<>(0.95),
                new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL),
                new CrashDamage(ATK,
                    new Product(new MaxHP(ATK), new Exactly(0.5))),
                new NoEffect()
            )
        ));

        // 5. Fury Attack  (Chapter 31) — Combo: 85% accuracy, 2–5 weighted hits
        curated.put("fury-attack", new Move(
            "Fury Attack", Element.NORMAL,
            new Combo(
                "Fury Attack",
                new Probability<>(0.85),
                new Weighted(
                    new double[]{2, 0.375},
                    new double[]{3, 0.375},
                    new double[]{4, 0.125},
                    new double[]{5, 0.125}
                ),
                new FormulaDamage(new Exactly(15), MoveCategory.PHYSICAL)
            )
        ));

        // 6. Thunder Wave  (Chapter 32) — full decorator chain
        curated.put("thunder-wave", new WithApplicability(
            new And<>(
                new Not<>(new HasElement(Element.GROUND)),
                new Not<>(new HasElement(Element.ELECTRIC))
            ),
            new WithPrecondition(
                new Not<>(new For(DEF, new HasMajorStatus())),
                new Move(
                    "Thunder Wave", Element.ELECTRIC,
                    new Attempt(
                        "Thunder Wave",
                        new Probability<>(0.90),
                        new Paralysis(DEF),
                        new NoEffect(),
                        new NoEffect()
                    )
                ),
                STATUS_PRECONDITION_FAILED
            )
        ));

        // ── Additional Fase 4 moves ───────────────────────────────────────────

        curated.put("ember", new Move(
            "Ember", Element.FIRE,
            new Attempt(
                "Ember",
                new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL)
            )
        ));

        curated.put("flamethrower", new Move(
            "Flamethrower", Element.FIRE,
            new Attempt(
                "Flamethrower",
                new Sequence(
                    new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL),
                    new ConditionalEffect(
                        new Probability<>(0.10),
                        new Burn(DEF)
                    )
                )
            )
        ));

        curated.put("water-gun", new Move(
            "Water Gun", Element.WATER,
            new Attempt(
                "Water Gun",
                new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL)
            )
        ));

        curated.put("surf", new Move(
            "Surf", Element.WATER,
            new Attempt(
                "Surf",
                new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL)
            )
        ));

        curated.put("thunderbolt", new WithApplicability(
            new Not<>(new HasElement(Element.GROUND)),
            new Move(
                "Thunderbolt", Element.ELECTRIC,
                new Attempt(
                    "Thunderbolt",
                    new Sequence(
                        new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL),
                        new ConditionalEffect(
                            new Probability<>(0.10),
                            new Paralysis(DEF)
                        )
                    )
                )
            )
        ));

        curated.put("thunder", new WithApplicability(
            new Not<>(new HasElement(Element.GROUND)),
            new Move(
                "Thunder", Element.ELECTRIC,
                new Attempt(
                    "Thunder",
                    rainSunAccuracy(),
                    new Sequence(
                        new FormulaDamage(new Exactly(110), MoveCategory.SPECIAL),
                        new ConditionalEffect(
                            new Probability<>(0.30),
                            new Paralysis(DEF)
                        )
                    )
                )
            )
        ));

        curated.put("vine-whip", new Move(
            "Vine Whip", Element.GRASS,
            new Attempt(
                "Vine Whip",
                new FormulaDamage(new Exactly(45), MoveCategory.PHYSICAL)
            )
        ));

        // Mega Drain — deals damage then drains 50%
        curated.put("mega-drain", new Move(
            "Mega Drain", Element.GRASS,
            new Attempt(
                "Mega Drain",
                new Sequence(
                    new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL),
                    new Drain(ATK, new Exactly(0.5))
                )
            )
        ));

        curated.put("scratch", new Move(
            "Scratch", Element.NORMAL,
            new Attempt(
                "Scratch",
                new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)
            )
        ));

        curated.put("quick-attack", new Move(
            "Quick Attack", Element.NORMAL,
            new Attempt(
                "Quick Attack",
                new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)
            ),
            1
        ));

        curated.put("rock-throw", new Move(
            "Rock Throw", Element.ROCK,
            new Attempt(
                "Rock Throw",
                new Probability<>(0.90),
                new FormulaDamage(new Exactly(50), MoveCategory.PHYSICAL)
            )
        ));

        curated.put("karate-chop", new Move(
            "Karate Chop", Element.FIGHTING,
            new Attempt(
                "Karate Chop",
                new FormulaDamage(new Exactly(50), MoveCategory.PHYSICAL, 1)
            )
        ));

        curated.put("cross-chop", new Move(
            "Cross Chop", Element.FIGHTING,
            new Attempt(
                "Cross Chop",
                new Probability<>(0.80),
                new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL, 1)
            )
        ));

        // Swords Dance — raises Attack by 2 stages
        curated.put("swords-dance", new Move(
            "Swords Dance", Element.NORMAL,
            Attempt.selfTargeted(
                "Swords Dance",
                new StatStageChange(ATK, Stat.ATTACK, 2)
            )
        ));

        // Guillotine — OHKO
        curated.put("guillotine", new WithPrecondition(
            new Geq(new Level(ATK), new Level(DEF)),
            new Move(
                "Guillotine", Element.NORMAL,
                new Attempt(
                    "Guillotine",
                    new Probability<>(
                        new Quotient(
                            new Sum(
                                new Sum(new Level(ATK), new Product(new Level(DEF), new Exactly(-1))),
                                new Exactly(30)
                            ),
                            new Exactly(100)
                        )
                    ),
                    new OHKO(DEF)
                )
            )
        ));

        // Recover — restore half max HP
        curated.put("recover", new Move(
            "Recover", Element.NORMAL,
            Attempt.selfTargeted(
                "Recover",
                new RestoreHP(ATK,
                    new Product(new MaxHP(ATK), new Exactly(0.5)))
            )
        ));

        // Will-O-Wisp — applies Burn; fails if defender is already affected or is Fire-type
        curated.put("will-o-wisp", new WithApplicability(
            new Not<>(new HasElement(Element.FIRE)),
            new WithPrecondition(
                new Not<>(new For(DEF, new HasMajorStatus())),
                new Move(
                    "Will-O-Wisp", Element.FIRE,
                    new Attempt(
                        "Will-O-Wisp",
                        new Probability<>(0.85),
                        new Burn(DEF),
                        new NoEffect(),
                        new NoEffect()
                    )
                ),
                STATUS_PRECONDITION_FAILED
            )
        ));

        // Toxic — badly poisons the defender; fails if already affected
        curated.put("toxic", new WithApplicability(
            new And<>(
                new Not<>(new HasElement(Element.POISON)),
                new Not<>(new HasElement(Element.STEEL))
            ),
            new WithPrecondition(
                new Not<>(new For(DEF, new HasMajorStatus())),
                new Move(
                    "Toxic", Element.POISON,
                    new Attempt(
                        "Toxic",
                        new Probability<>(0.90),
                        new BadlyPoison(DEF),
                        new NoEffect(),
                        new NoEffect()
                    )
                ),
                STATUS_PRECONDITION_FAILED
            )
        ));

        // Spore — puts the defender to sleep; fails if already affected
        curated.put("spore", new WithPrecondition(
            new Not<>(new For(DEF, new HasMajorStatus())),
            new Move(
                "Spore", Element.GRASS,
                new Attempt(
                    "Spore",
                    new Sleep(DEF),
                    new NoEffect(),
                    new NoEffect()
                )
            ),
            STATUS_PRECONDITION_FAILED
        ));

        // Ice Beam — 90 damage + 10% chance to freeze
        curated.put("ice-beam", new Move(
            "Ice Beam", Element.ICE,
            new Attempt(
                "Ice Beam",
                new Sequence(
                    new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL),
                    new ConditionalEffect(
                        new Probability<>(0.10),
                        new Freeze(DEF)
                    )
                )
            )
        ));

        // Sludge Bomb — 90 damage + 30% chance to poison
        curated.put("sludge-bomb", new Move(
            "Sludge Bomb", Element.POISON,
            new Attempt(
                "Sludge Bomb",
                new Sequence(
                    new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL),
                    new ConditionalEffect(
                        new Probability<>(0.30),
                        new Poison(DEF)
                    )
                )
            )
        ));

        // ── Remaining video DSL moves (#23) ───────────────────────────────────

        INumber painSplitAvg = new Quotient(
            new Sum(new CurrentHP(ATK), new CurrentHP(DEF)),
            new Exactly(2)
        );
        curated.put("pain-split", new Move(
            "Pain Split", Element.NORMAL,
            Attempt.guaranteed(
                "Pain Split",
                new SetHP(painSplitAvg, ATK, DEF)
            )
        ));

        curated.put("self-destruct", new Move(
            "Self-Destruct", Element.NORMAL,
            new Attempt(
                "Self-Destruct",
                new Sequence(
                    new FormulaDamage(new Exactly(200), MoveCategory.PHYSICAL),
                    new Faint(ATK)
                )
            )
        ));

        curated.put("counter", new WithPrecondition(
            new And<>(
                new Geq(new LastDamageDealt(), 1.0),
                new HasLastDamageCategory(MoveCategory.PHYSICAL)
            ),
            new Move(
                "Counter", Element.FIGHTING,
                new Attempt(
                    "Counter",
                    new DirectDamage(DEF, new Product(new LastDamageDealt(), new Exactly(2)))
                ),
                -5
            )
        ));

        curated.put("psywave", new Move(
            "Psywave", Element.PSYCHIC,
            new Attempt(
                "Psywave",
                new DirectDamage(
                    DEF,
                    new Max(
                        new Exactly(1),
                        new Product(new Level(ATK), new Between(0.5, 1.5))
                    ),
                    MoveCategory.SPECIAL
                )
            )
        ));

        curated.put("brine", new Move(
            "Brine", Element.WATER,
            new Attempt(
                "Brine",
                new FormulaDamage(
                    new ConditionalNumber(
                        new Leq(
                            new CurrentHP(DEF),
                            new Product(new MaxHP(DEF), new Exactly(0.5))
                        ),
                        new Exactly(130),
                        new Exactly(65)
                    ),
                    MoveCategory.SPECIAL
                )
            )
        ));

        curated.put("endeavor", new WithPrecondition(
            new And<>(
                new Leq(new CurrentHP(ATK), new CurrentHP(DEF)),
                new Not<>(new Geq(new CurrentHP(ATK), new CurrentHP(DEF)))
            ),
            new Move(
                "Endeavor", Element.NORMAL,
                new Attempt(
                    "Endeavor",
                    new SetHP(DEF, new CurrentHP(ATK))
                )
            )
        ));

        curated.put("venoshock", new Move(
            "Venoshock", Element.POISON,
            new Attempt(
                "Venoshock",
                new FormulaDamage(
                    new ConditionalNumber(
                        new For(DEF, new Or<>(new IsPoisoned(), new IsBadlyPoisoned())),
                        new Exactly(130),
                        new Exactly(65)
                    ),
                    MoveCategory.SPECIAL
                )
            )
        ));

        curated.put("sunny-day", weatherSetterMove("Sunny Day", Element.FIRE, Weather.SUN));

        INumber solarBeamPower = new ConditionalNumber(
            new Or<>(new HasWeather(Weather.SUN), new HasWeather(Weather.NONE)),
            new Exactly(120),
            new Exactly(60)
        );
        IMove solarBeamRelease = new Move(
            "Solar Beam",
            Element.GRASS,
            new Attempt(
                "Solar Beam",
                new FormulaDamage(solarBeamPower, MoveCategory.SPECIAL)
            )
        );
        curated.put("solar-beam", new Move(
            "Solar Beam",
            Element.GRASS,
            new ConditionalAttempt(
                new HasWeather(Weather.SUN),
                new Attempt(
                    "Solar Beam",
                    new FormulaDamage(new Exactly(120), MoveCategory.SPECIAL)
                ),
                Attempt.selfTargeted(
                    "Solar Beam",
                    new QueuePendingAction(
                        PendingAction.charge(solarBeamRelease),
                        "took in sunlight!"
                    )
                )
            )
        ));

        // ── Multi-turn Recharge & Semi-Invulnerable moves (ADR-0004 §5 / #57) ──

        curated.put("hyper-beam", rechargeMove("Hyper Beam", Element.NORMAL, MoveCategory.SPECIAL, 150, 0.90));

        curated.put("giga-impact", rechargeMove("Giga Impact", Element.NORMAL, MoveCategory.PHYSICAL, 150, 0.90));

        curated.put("fly", semiInvulnerableMove(
            "Fly", Element.FLYING, MoveCategory.PHYSICAL, 90, 0.95,
            InvulnerabilityState.AIRBORNE, "flew up high!"
        ));

        curated.put("dig", semiInvulnerableMove(
            "Dig", Element.GROUND, MoveCategory.PHYSICAL, 80, 1.0,
            InvulnerabilityState.UNDERGROUND, "burrowed its way under the ground!"
        ));

        curated.put("dive", semiInvulnerableMove(
            "Dive", Element.WATER, MoveCategory.PHYSICAL, 80, 1.0,
            InvulnerabilityState.UNDERWATER, "hid underwater!"
        ));

        curated.put("struggle", new Move(
            "Struggle",
            Element.NORMAL,
            Attempt.guaranteed(
                "Struggle",
                new Sequence(
                    new FormulaDamage(new Exactly(50), MoveCategory.PHYSICAL),
                    new RecoilDamage(ATK, new Quotient(new MaxHP(ATK), new Exactly(4)))
                )
            )
        ));

        curated.put("roar", new WithPrecondition(
            new HasBenchPokemon(DEF),
            new Move(
                "Roar",
                Element.NORMAL,
                Attempt.guaranteed("Roar", new ForceSwitch(DEF)),
                -6
            )
        ));

        // ── Remaining weather setters (ADR-0003 / ADR-0004) ───────────────────

        curated.put("rain-dance", weatherSetterMove("Rain Dance", Element.WATER, Weather.RAIN));

        curated.put("sandstorm", weatherSetterMove("Sandstorm", Element.ROCK, Weather.SANDSTORM));

        // Legacy PokéAPI slug "hail" maps to Gen IX Weather.SNOW per ADR-0004
        curated.put("hail", weatherSetterMove("Hail", Element.ICE, Weather.SNOW));

        curated.put("snowscape", weatherSetterMove("Snowscape", Element.ICE, Weather.SNOW));

        // ── Weather-modified moves (ADR-0004 / #56) ───────────────────────────

        curated.put("blizzard", new Move(
            "Blizzard",
            Element.ICE,
            new Attempt(
                "Blizzard",
                new ConditionalCondition<>(
                    new HasWeather(Weather.SNOW),
                    AlwaysHit.INSTANCE,
                    new Probability<>(0.70)
                ),
                new Sequence(
                    new FormulaDamage(new Exactly(110), MoveCategory.SPECIAL),
                    new ConditionalEffect(
                        new Probability<>(0.10),
                        new Freeze(DEF)
                    )
                )
            )
        ));

        curated.put("hurricane", new Move(
            "Hurricane",
            Element.FLYING,
            new Attempt(
                "Hurricane",
                rainSunAccuracy(),
                new FormulaDamage(new Exactly(110), MoveCategory.SPECIAL)
            )
        ));

        curated.put("morning-sun", weatherHealMove("Morning Sun", Element.NORMAL));

        curated.put("synthesis", weatherHealMove("Synthesis", Element.GRASS));

        curated.put("moonlight", weatherHealMove("Moonlight", Element.FAIRY));

        // ── Curated unique variable/fixed-damage moves (Fase 6 / #60) ─────────

        curated.put("seismic-toss", new WithApplicability(
            new Not<>(new HasElement(Element.GHOST)),
            new Move(
                "Seismic Toss", Element.FIGHTING,
                new Attempt(
                    "Seismic Toss",
                    new DirectDamage(DEF, new Level(ATK), MoveCategory.PHYSICAL)
                )
            )
        ));

        curated.put("night-shade", new WithApplicability(
            new Not<>(new HasElement(Element.NORMAL)),
            new Move(
                "Night Shade", Element.GHOST,
                new Attempt(
                    "Night Shade",
                    new DirectDamage(DEF, new Level(ATK), MoveCategory.SPECIAL)
                )
            )
        ));

        curated.put("mirror-coat", new WithApplicability(
            new Not<>(new HasElement(Element.DARK)),
            new WithPrecondition(
                new And<>(
                    new Geq(new LastDamageDealt(), 1.0),
                    new HasLastDamageCategory(MoveCategory.SPECIAL)
                ),
                new Move(
                    "Mirror Coat", Element.PSYCHIC,
                    new Attempt(
                        "Mirror Coat",
                        new DirectDamage(
                            DEF,
                            new Product(new LastDamageDealt(), new Exactly(2)),
                            MoveCategory.SPECIAL
                        )
                    ),
                    -5
                )
            )
        ));

        curated.put("facade", new Move(
            "Facade", Element.NORMAL,
            new Attempt(
                "Facade",
                new FormulaDamage(
                    new ConditionalNumber(
                        new For(ATK, new Or<>(
                            new IsBurned(),
                            new Or<>(
                                new IsPoisoned(),
                                new Or<>(new IsBadlyPoisoned(), new IsParalyzed())
                            )
                        )),
                        new Exactly(140),
                        new Exactly(70)
                    ),
                    MoveCategory.PHYSICAL
                )
            )
        ));

        curated.put("hex", new Move(
            "Hex", Element.GHOST,
            new Attempt(
                "Hex",
                new FormulaDamage(
                    new ConditionalNumber(
                        new For(DEF, new HasMajorStatus()),
                        new Exactly(130),
                        new Exactly(65)
                    ),
                    MoveCategory.SPECIAL
                )
            )
        ));

        return Collections.unmodifiableMap(curated);
    }

    private static ICondition<Battle> rainSunAccuracy()
    {
        return new ConditionalCondition<>(
            new HasWeather(Weather.RAIN),
            AlwaysHit.INSTANCE,
            new ConditionalCondition<>(
                new HasWeather(Weather.SUN),
                new Probability<>(0.50),
                new Probability<>(0.70)
            )
        );
    }

    private static IMove weatherHealMove(String name, Element element)
    {
        INumber healAmount = new Product(
            new MaxHP(ATK),
            new ConditionalNumber(
                new HasWeather(Weather.SUN),
                new Quotient(new Exactly(2), new Exactly(3)),
                new ConditionalNumber(
                    new HasWeather(Weather.NONE),
                    new Exactly(0.5),
                    new Exactly(0.25)
                )
            )
        );
        return new Move(
            name,
            element,
            Attempt.selfTargeted(name, new RestoreHP(ATK, healAmount))
        );
    }

    private static IMove weatherSetterMove(String name, Element element, Weather targetWeather)
    {
        return new WithPrecondition(
            new Not<>(HasWeather.raw(targetWeather)),
            new Move(
                name,
                element,
                Attempt.selfTargeted(name, new SetWeather(targetWeather))
            )
        );
    }

    private static IMove rechargeMove(String name, Element element, MoveCategory category,
                                      int power, double accuracy)
    {
        IMove rechargeAction = new Move(
            "Recharge",
            Element.NORMAL,
            Attempt.selfTargeted("Recharge", Recharge.INSTANCE)
        );
        return new Move(
            name,
            element,
            new Attempt(
                name,
                new Probability<>(accuracy),
                new Sequence(
                    new FormulaDamage(new Exactly(power), category),
                    new ConditionalEffect(
                        new Geq(new LastDamageDealt(), 1.0),
                        new QueuePendingAction(PendingAction.recharge(rechargeAction))
                    )
                )
            )
        );
    }

    private static IMove semiInvulnerableMove(String name, Element element, MoveCategory category,
                                              int power, double accuracy,
                                              InvulnerabilityState state, String liftOffMessage)
    {
        IMove release = new Move(
            name,
            element,
            new Attempt(
                name,
                new Probability<>(accuracy),
                new FormulaDamage(new Exactly(power), category)
            )
        );
        return new Move(
            name,
            element,
            Attempt.selfTargeted(
                name,
                new QueuePendingAction(
                    PendingAction.semiInvulnerable(state, release),
                    liftOffMessage
                )
            )
        );
    }

    /** Returns an unmodifiable view of the curated override table. */
    public static Map<String, IMove> curatedOverrides()
    {
        return CURATED_OVERRIDES;
    }

    /** Returns an unmodifiable set of all curated override slugs. */
    public static Set<String> curatedKeys()
    {
        return CURATED_OVERRIDES.keySet();
    }

    /** Compiles all entries from a normalized {@code moves.json} catalog into an unmodifiable slug-keyed map. */
    public static Map<String, CompiledMove> loadCatalog(List<MoveEntry> entries)
    {
        Objects.requireNonNull(entries, "entries must not be null");
        Map<String, CompiledMove> loaded = new LinkedHashMap<>();
        for (MoveEntry entry : entries)
        {
            Objects.requireNonNull(entry, "move entry must not be null");
            CompiledMove compiled = resolveOrCompile(entry);
            if (loaded.put(entry.slug(), compiled) != null)
            {
                throw new IllegalArgumentException("Duplicate move slug: " + entry.slug());
            }
        }
        return Collections.unmodifiableMap(loaded);
    }

    /** Parses a {@code moves.json} reader and compiles every entry into a {@link CompiledMove}. */
    public static Map<String, CompiledMove> loadCatalog(Reader movesReader)
    {
        return loadCatalog(Catalog.loadMoves(movesReader));
    }

    /** Returns an unmodifiable snapshot of all cataloged move slugs loaded from {@code moves.json}. */
    public static Set<String> keys()
    {
        return Set.copyOf(REGISTRY.keySet());
    }

    /**
     * Returns the {@link IMove} registered under {@code key}.
     *
     * @throws IllegalArgumentException if {@code key} is not registered
     */
    public static IMove get(String key)
    {
        return getCompiled(key).move();
    }

    /**
     * Returns the {@link CompiledMove} metadata and {@link IMove} graph registered under {@code key}.
     *
     * @throws IllegalArgumentException if {@code key} is not registered
     */
    public static CompiledMove getCompiled(String key)
    {
        if (key != null)
        {
            CompiledMove registered = REGISTRY.get(key);
            if (registered != null)
            {
                return registered;
            }
            IMove curatedOnly = CURATED_OVERRIDES.get(key);
            if (curatedOnly != null)
            {
                return new CompiledMove(
                    key,
                    extractMoveName(curatedOnly, key),
                    curatedOnly,
                    defaultCuratedPp(key),
                    CompilationStatus.CURATED
                );
            }
        }
        throw new IllegalArgumentException("Unknown move: " + key);
    }

    private static CompiledMove resolveOrCompile(MoveEntry entry)
    {
        CompiledMove fresh = COMPILER.compile(entry);
        if (REGISTRY != null)
        {
            CompiledMove cached = REGISTRY.get(entry.slug());
            if (cached != null
                && cached.displayName().equals(fresh.displayName())
                && cached.pp() == fresh.pp()
                && cached.status() == fresh.status()
                && cached.status() == CompilationStatus.CURATED)
            {
                return cached;
            }
        }
        return fresh;
    }

    private static String extractMoveName(IMove move, String fallback)
    {
        if (move instanceof Move leaf)
        {
            return leaf.getName();
        }
        if (move instanceof WithPrecondition pre)
        {
            return extractMoveName(pre.getWrapped(), fallback);
        }
        if (move instanceof WithApplicability app)
        {
            return extractMoveName(app.getWrapped(), fallback);
        }
        return fallback;
    }

    private static int defaultCuratedPp(String slug)
    {
        return switch (slug)
        {
            case "rain-dance", "hail", "blizzard", "morning-sun", "synthesis", "moonlight",
                 "hyper-beam", "giga-impact" -> 5;
            case "sandstorm", "snowscape", "hurricane", "dig", "dive" -> 10;
            case "fly", "night-shade" -> 15;
            case "seismic-toss", "mirror-coat", "facade" -> 20;
            case "hex" -> 10;
            default -> 5;
        };
    }
}
