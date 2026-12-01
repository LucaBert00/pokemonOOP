package com.pokemon.data;

import com.pokemon.api.*;
import com.pokemon.attempts.*;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Element;
import com.pokemon.battle.Weather;
import com.pokemon.conditions.*;
import com.pokemon.conditions.HasWeather;
import com.pokemon.effects.*;
import com.pokemon.effects.SetWeather;
import com.pokemon.moves.*;
import com.pokemon.numbers.*;
import com.pokemon.targets.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Defines all moves using the full DSL from the video.
 * Each move is constructed as a composition of IMove, IAttempt, IEffect,
 * ICondition, and INumber objects — no special cases, no switch statements.
 *
 * Shared ITarget singletons (attacker/defender) for readability.
 */

public class MoveRegistry
{
    private static final Attacker ATK = new Attacker();
    private static final Defender DEF = new Defender();
    private static final String   STATUS_PRECONDITION_FAILED =
        "  But it failed! Target is already affected by a major status.";

    private static final Map<String, IMove> registry = new HashMap<>();

    static
    {
        // ── From the video examples ───────────────────────────────────────────

        // 1. Tackle  (Chapter 27)
        registry.put("Tackle", new Move(
            "Tackle", Element.NORMAL,
            new Attempt(
                "Tackle",
                new Probability<>(0.95),
                new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)
            )
        ));

        // 2. Body Slam  (Chapter 28) — damage + 30% paralysis on hit
        registry.put("BodySlam", new Move(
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

        // 3. Triple Kick  (Chapter 29) — Cascade of 3 attempts, 10/20/30 damage
        registry.put("TripleKick", new Move(
            "Triple Kick", Element.FIGHTING,
            new Cascade(
                new Attempt("Kick", new Probability<>(0.90),
                    new FormulaDamage(new Exactly(10), MoveCategory.PHYSICAL)),
                new Attempt("Kick", new Probability<>(0.90),
                    new FormulaDamage(new Exactly(20), MoveCategory.PHYSICAL)),
                new Attempt("Kick", new Probability<>(0.90),
                    new FormulaDamage(new Exactly(30), MoveCategory.PHYSICAL))
            )
        ));

        // 4. Jump Kick  (Chapter 30) — crash damage on miss (half attacker's max HP)
        registry.put("JumpKick", new Move(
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
        registry.put("FuryAttack", new Move(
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
        //    Precondition: defender not already paralyzed
        //    Applicability: defender is not Ground-type
        registry.put("ThunderWave", new WithApplicability(
            new Not<>(new HasElement(Element.GROUND)),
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

        // ── Additional moves ──────────────────────────────────────────────────

        registry.put("Ember", new Move(
            "Ember", Element.FIRE,
            new Attempt(
                "Ember",
                new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL)
            )
        ));

        registry.put("Flamethrower", new Move(
            "Flamethrower", Element.FIRE,
            new Attempt(
                "Flamethrower",
                new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL)
            )
        ));

        registry.put("WaterGun", new Move(
            "Water Gun", Element.WATER,
            new Attempt(
                "Water Gun",
                new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL)
            )
        ));

        registry.put("Surf", new Move(
            "Surf", Element.WATER,
            new Attempt(
                "Surf",
                new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL)
            )
        ));

        registry.put("Thunderbolt", new WithApplicability(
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

        registry.put("Thunder", new WithApplicability(
            new Not<>(new HasElement(Element.GROUND)),
            new Move(
                "Thunder", Element.ELECTRIC,
                new Attempt(
                    "Thunder",
                    new Probability<>(0.70),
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

        registry.put("VineWhip", new Move(
            "Vine Whip", Element.GRASS,
            new Attempt(
                "Vine Whip",
                new FormulaDamage(new Exactly(45), MoveCategory.PHYSICAL)
            )
        ));

        // Mega Drain — deals damage then drains 50%
        registry.put("MegaDrain", new Move(
            "Mega Drain", Element.GRASS,
            new Attempt(
                "Mega Drain",
                new Sequence(
                    new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL),
                    new Drain(ATK, new Exactly(0.5))
                )
            )
        ));

        registry.put("Scratch", new Move(
            "Scratch", Element.NORMAL,
            new Attempt(
                "Scratch",
                new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)
            )
        ));

        registry.put("QuickAttack", new Move(
            "Quick Attack", Element.NORMAL,
            new Attempt(
                "Quick Attack",
                new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)
            ),
            1
        ));

        registry.put("RockThrow", new Move(
            "Rock Throw", Element.ROCK,
            new Attempt(
                "Rock Throw",
                new Probability<>(0.90),
                new FormulaDamage(new Exactly(50), MoveCategory.PHYSICAL)
            )
        ));

        registry.put("KarateChop", new Move(
            "Karate Chop", Element.FIGHTING,
            new Attempt(
                "Karate Chop",
                new FormulaDamage(new Exactly(50), MoveCategory.PHYSICAL)
            )
        ));

        registry.put("CrossChop", new Move(
            "Cross Chop", Element.FIGHTING,
            new Attempt(
                "Cross Chop",
                new Probability<>(0.80),
                new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL)
            )
        ));

        // Swords Dance — raises Attack by 20
        registry.put("SwordsDance", new Move(
            "Swords Dance", Element.NORMAL,
            new Attempt(
                "Swords Dance",
                new AttackStatChange(ATK, new Exactly(20))
            )
        ));

        // Guillotine — OHKO
        registry.put("Guillotine", new WithPrecondition(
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
        registry.put("Recover", new Move(
            "Recover", Element.NORMAL,
            new Attempt(
                "Recover",
                new RestoreHP(ATK,
                    new Product(new MaxHP(ATK), new Exactly(0.5)))
            )
        ));

        // Will-O-Wisp — applies Burn; fails if defender is already affected or is Fire-type
        registry.put("WillOWisp", new WithApplicability(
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
        registry.put("Toxic", new WithPrecondition(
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
        ));

        // Spore — puts the defender to sleep; fails if already affected
        registry.put("Spore", new WithPrecondition(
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
        registry.put("IceBeam", new Move(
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
        registry.put("SludgeBomb", new Move(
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

        // Pain Split — averages attacker and defender current HP (floored)
        INumber painSplitAvg = new Quotient(
            new Sum(new CurrentHP(ATK), new CurrentHP(DEF)),
            new Exactly(2)
        );
        registry.put("PainSplit", new Move(
            "Pain Split", Element.NORMAL,
            new Attempt(
                "Pain Split",
                new SetHP(painSplitAvg, ATK, DEF)
            )
        ));

        // Self-Destruct — 200-power physical attack; user faints
        registry.put("SelfDestruct", new Move(
            "Self-Destruct", Element.NORMAL,
            new Attempt(
                "Self-Destruct",
                new Sequence(
                    new FormulaDamage(new Exactly(200), MoveCategory.PHYSICAL),
                    new Faint(ATK)
                )
            )
        ));

        // Counter — priority -5; inflicts 2x last damage dealt, or fails if none
        registry.put("Counter", new WithPrecondition(
            new Geq(new LastDamageDealt(), 1.0),
            new Move(
                "Counter", Element.FIGHTING,
                new Attempt(
                    "Counter",
                    new DirectDamage(DEF, new Product(new LastDamageDealt(), new Exactly(2)))
                ),
                -5
            )
        ));

        // Psywave — inflicts level-scaled damage in [0.5 * level, 1.5 * level], floored at 1
        registry.put("Psywave", new Move(
            "Psywave", Element.PSYCHIC,
            new Attempt(
                "Psywave",
                new DirectDamage(
                    DEF,
                    new Max(
                        new Exactly(1),
                        new Product(new Level(ATK), new Between(0.5, 1.5))
                    )
                )
            )
        ));

        // Brine — 65 base power, doubling to 130 when defender HP <= 50% max HP
        registry.put("Brine", new Move(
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

        // Endeavor — sets defender's HP to attacker's HP when attacker HP < defender HP
        registry.put("Endeavor", new WithPrecondition(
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

        // Venoshock — 65 base power, doubling to 130 when defender is poisoned or badly poisoned
        registry.put("Venoshock", new Move(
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

        registry.put("SunnyDay", new Move(
            "Sunny Day",
            Element.FIRE,
            new Attempt("Sunny Day", new SetWeather(Weather.SUN))
        ));

        registry.put("SolarBeam", new Move(
            "Solar Beam",
            Element.GRASS,
            new Attempt(
                "Solar Beam",
                new FormulaDamage(
                    new ConditionalNumber(
                        new HasWeather(Weather.SUN),
                        new Exactly(120),
                        new Exactly(60)
                    ),
                    MoveCategory.SPECIAL
                )
            )
        ));

        // Struggle — the exhausted-moveset fallback; 50 power, 1/4 max HP recoil
        registry.put("Struggle", new Move(
            "Struggle",
            Element.NORMAL,
            new Attempt(
                "Struggle",
                new Sequence(
                    new FormulaDamage(new Exactly(50), MoveCategory.PHYSICAL),
                    new DirectDamage(ATK, new Quotient(new MaxHP(ATK), new Exactly(4)))
                )
            )
        ));

        // Roar — priority -6; forces defender to switch, fails if defender has no healthy bench
        registry.put("Roar", new WithPrecondition(
            new HasBenchPokemon(DEF),
            new Move(
                "Roar",
                Element.NORMAL,
                new Attempt("Roar", new ForceSwitch(DEF)),
                -6
            )
        ));
    }

    /** Returns an unmodifiable snapshot of all registered move keys. */
    public static Set<String> keys()
    {
        return Set.copyOf(registry.keySet());
    }

    /**
     * Returns the {@link IMove} registered under {@code key}.
     *
     * @throws IllegalArgumentException if {@code key} is not registered
     */
    public static IMove get(String key)
    {
        IMove move = registry.get(key);
        if (move == null)
        {
            throw new IllegalArgumentException("Unknown move: " + key);
        }
        return move;
    }

}
