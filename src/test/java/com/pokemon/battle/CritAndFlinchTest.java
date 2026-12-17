package com.pokemon.battle;

import static org.junit.jupiter.api.Assertions.*;

import com.pokemon.BattleEngine;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.data.MoveRegistry;
import com.pokemon.effects.Flinch;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.Sequence;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Defender;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Critical Hit & Flinch Mechanics (#55)")
class CritAndFlinchTest
{
    private static Battler dummy(String name, Element element, int hp, int atk, int def, int spa, int spd, int spe, List<IMove> moves)
    {
        return new Battler(name, List.of(element), hp, 50, atk, def, spa, spd, spe, moves);
    }

    private static String captureStdout(Runnable action)
    {
        PrintStream original = System.out;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (PrintStream ps = new PrintStream(baos, true, StandardCharsets.UTF_8))
        {
            System.setOut(ps);
            action.run();
        }
        finally
        {
            System.setOut(original);
        }
        return baos.toString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("critChanceForStage matches canonical Gen VI+ rates")
    void critStageProbabilitiesMatchGen6Plus()
    {
        assertEquals(1.0 / 24.0, FormulaDamage.critChanceForStage(0), 1e-9);
        assertEquals(1.0 / 8.0,  FormulaDamage.critChanceForStage(1), 1e-9);
        assertEquals(1.0 / 2.0,  FormulaDamage.critChanceForStage(2), 1e-9);
        assertEquals(1.0,        FormulaDamage.critChanceForStage(3), 1e-9);
        assertEquals(1.0,        FormulaDamage.critChanceForStage(6), 1e-9);
    }

    @Test
    @DisplayName("Negative critRate is rejected")
    void negativeCritRateThrows()
    {
        assertThrows(IllegalArgumentException.class,
            () -> new FormulaDamage(new Exactly(50), MoveCategory.PHYSICAL, -1));
    }

    @Test
    @DisplayName("Seeded crit rates match 1/24, 1/8, 1/2, and 1/1")
    void seededCritRatesMatchCanonicalStages()
    {
        int trials = 12_000;
        double[] expected = { 1.0 / 24.0, 1.0 / 8.0, 1.0 / 2.0, 1.0 };

        for (int stage = 0; stage <= 3; stage++)
        {
            int crits = 0;
            Random rng = new Random(1000L + stage);
            FormulaDamage dmg = new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL, stage);

            for (int i = 0; i < trials; i++)
            {
                Battler atk = dummy("Atk", Element.NORMAL, 500, 100, 100, 100, 100, 100, List.of());
                Battler def = dummy("Def", Element.ROCK,   500, 100, 100, 100, 100, 100, List.of());
                Battle battle = new Battle(atk, def, rng);
                battle.setCurrentMoveElement(Element.NORMAL);
                dmg.apply(battle);
                if (battle.isLastHitWasCritical())
                {
                    crits++;
                }
            }

            double observed = (double) crits / trials;
            if (stage == 3)
            {
                assertEquals(1.0, observed, "Stage 3+ must always crit");
            }
            else
            {
                assertEquals(expected[stage], observed, 0.015,
                    "Stage " + stage + " observed rate " + observed + " deviated from " + expected[stage]);
            }
        }
    }

    @Test
    @DisplayName("ADR-0004 RNG order: crit roll precedes damage factor; stage 3+ skips crit roll")
    void rngDrawOrderMatchesAdr0004()
    {
        long seed = 777L;
        Random probe = new Random(seed);
        double firstDraw = probe.nextDouble();
        double secondDraw = probe.nextDouble();
        boolean expectedCrit = firstDraw < (1.0 / 24.0);

        Battler atk = dummy("Atk", Element.WATER, 500, 100, 100, 100, 100, 100, List.of());
        Battler def = dummy("Def", Element.NORMAL, 500, 100, 100, 100, 100, 100, List.of());
        Random battleRng = new Random(seed);
        Battle battle = new Battle(atk, def, battleRng);
        battle.setCurrentMoveElement(Element.FIRE);

        new FormulaDamage(new Exactly(80), MoveCategory.PHYSICAL, 0).apply(battle);

        assertEquals(expectedCrit, battle.isLastHitWasCritical());
        // Both RNGs must now be at the exact same stream position (2 draws consumed)
        assertEquals(probe.nextDouble(), battleRng.nextDouble(), 1e-12);

        // Stage 3+ guaranteed crit skips the crit RNG draw and consumes only 1 draw (damage factor)
        Random guaranteedProbe = new Random(seed);
        guaranteedProbe.nextDouble(); // only the damage factor draw
        Random guaranteedBattleRng = new Random(seed);
        Battle guaranteedBattle = new Battle(
            dummy("Atk", Element.WATER, 500, 100, 100, 100, 100, 100, List.of()),
            dummy("Def", Element.NORMAL, 500, 100, 100, 100, 100, 100, List.of()),
            guaranteedBattleRng
        );
        guaranteedBattle.setCurrentMoveElement(Element.FIRE);
        new FormulaDamage(new Exactly(80), MoveCategory.PHYSICAL, 3).apply(guaranteedBattle);

        assertTrue(guaranteedBattle.isLastHitWasCritical());
        assertEquals(guaranteedProbe.nextDouble(), guaranteedBattleRng.nextDouble(), 1e-12);
    }

    @Test
    @DisplayName("Critical hit deals 1.5x damage and prints battle log line")
    void critDeals150PercentDamageAndLogs()
    {
        // Pick a seed where stage-0 roll does NOT crit
        long nonCritSeed = 1L;
        while (new Random(nonCritSeed).nextDouble() < (1.0 / 24.0))
        {
            nonCritSeed++;
        }

        // Advance RNG by 1 draw for the guaranteed crit so both hits receive the EXACT same damage variance roll
        Random normalRng = new Random(nonCritSeed);
        Random critRng = new Random(nonCritSeed);
        critRng.nextDouble(); // align with post-crit-roll variance draw

        Battler atk1 = dummy("Atk", Element.WATER, 500, 120, 100, 120, 100, 100, List.of());
        Battler def1 = dummy("Def", Element.NORMAL, 500, 100, 100, 100, 100, 100, List.of());
        Battle b1 = new Battle(atk1, def1, normalRng);
        b1.setCurrentMoveElement(Element.FIRE);
        String outNormal = captureStdout(() ->
            new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL, 0).apply(b1));

        Battler atk2 = dummy("Atk", Element.WATER, 500, 120, 100, 120, 100, 100, List.of());
        Battler def2 = dummy("Def", Element.NORMAL, 500, 100, 100, 100, 100, 100, List.of());
        Battle b2 = new Battle(atk2, def2, critRng);
        b2.setCurrentMoveElement(Element.FIRE);
        String outCrit = captureStdout(() ->
            new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL, 3).apply(b2));

        assertFalse(b1.isLastHitWasCritical());
        assertTrue(b2.isLastHitWasCritical());
        assertFalse(outNormal.contains("A critical hit!"));
        assertTrue(outCrit.contains("A critical hit!"));

        double ratio = b2.getLastDamageDealt() / b1.getLastDamageDealt();
        assertEquals(1.5, ratio, 0.05, "Crit damage should be ~1.5x normal damage");
    }

    @Test
    @DisplayName("Critical hit ignores negative offensive and positive defensive stages, preserves beneficial stages and Burn")
    void critStageBypassAndBurnPreservation()
    {
        // Baseline guaranteed crit with 0 stages
        Battler baseAtk = dummy("Atk", Element.WATER, 999, 100, 100, 100, 100, 100, List.of());
        Battler baseDef = dummy("Def", Element.NORMAL, 999, 100, 100, 100, 100, 100, List.of());
        Battle baseBattle = new Battle(baseAtk, baseDef, new Random(42));
        baseBattle.setCurrentMoveElement(Element.FIRE);
        new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL, 3).apply(baseBattle);
        double baselineDmg = baseBattle.getLastDamageDealt();

        // Negative ATK (-4) and positive DEF (+4) must be ignored on crit -> identical damage
        Battler debuffedAtk = dummy("Atk", Element.WATER, 999, 100, 100, 100, 100, 100, List.of());
        debuffedAtk.modifyStatStage(Stat.ATTACK, -4);
        Battler buffedDef = dummy("Def", Element.NORMAL, 999, 100, 100, 100, 100, 100, List.of());
        buffedDef.modifyStatStage(Stat.DEFENSE, +4);
        Battle bypassBattle = new Battle(debuffedAtk, buffedDef, new Random(42));
        bypassBattle.setCurrentMoveElement(Element.FIRE);
        new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL, 3).apply(bypassBattle);
        assertEquals(baselineDmg, bypassBattle.getLastDamageDealt(),
            "Crit must ignore negative ATK and positive DEF stages");

        // Positive ATK (+2) and negative DEF (-2) must be preserved on crit -> strictly greater damage
        Battler boostedAtk = dummy("Atk", Element.WATER, 999, 100, 100, 100, 100, 100, List.of());
        boostedAtk.modifyStatStage(Stat.ATTACK, +2);
        Battler droppedDef = dummy("Def", Element.NORMAL, 999, 100, 100, 100, 100, 100, List.of());
        droppedDef.modifyStatStage(Stat.DEFENSE, -2);
        Battle preservedBattle = new Battle(boostedAtk, droppedDef, new Random(42));
        preservedBattle.setCurrentMoveElement(Element.FIRE);
        new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL, 3).apply(preservedBattle);
        assertTrue(preservedBattle.getLastDamageDealt() > baselineDmg * 3.5,
            "Crit must preserve +2 ATK (2x) and -2 DEF (2x)");

        // Same stage-bypass check for SPECIAL (SPA / SPD)
        Battler spBaseAtk = dummy("Atk", Element.WATER, 999, 100, 100, 100, 100, 100, List.of());
        Battler spBaseDef = dummy("Def", Element.NORMAL, 999, 100, 100, 100, 100, 100, List.of());
        Battle spBase = new Battle(spBaseAtk, spBaseDef, new Random(42));
        spBase.setCurrentMoveElement(Element.FIRE);
        new FormulaDamage(new Exactly(100), MoveCategory.SPECIAL, 3).apply(spBase);

        Battler spDebuffedAtk = dummy("Atk", Element.WATER, 999, 100, 100, 100, 100, 100, List.of());
        spDebuffedAtk.modifyStatStage(Stat.SP_ATTACK, -3);
        Battler spBuffedDef = dummy("Def", Element.NORMAL, 999, 100, 100, 100, 100, 100, List.of());
        spBuffedDef.modifyStatStage(Stat.SP_DEFENSE, +3);
        Battle spBypass = new Battle(spDebuffedAtk, spBuffedDef, new Random(42));
        spBypass.setCurrentMoveElement(Element.FIRE);
        new FormulaDamage(new Exactly(100), MoveCategory.SPECIAL, 3).apply(spBypass);
        assertEquals(spBase.getLastDamageDealt(), spBypass.getLastDamageDealt(),
            "Crit must ignore negative SPA and positive SPD stages");

        // Burn 0.5x physical penalty still applies on crit
        Battler burnedAtk = dummy("Atk", Element.WATER, 999, 100, 100, 100, 100, 100, List.of());
        burnedAtk.applyMajorStatus(MajorStatus.BURNED);
        Battler normalDef = dummy("Def", Element.NORMAL, 999, 100, 100, 100, 100, 100, List.of());
        Battle burnedBattle = new Battle(burnedAtk, normalDef, new Random(42));
        burnedBattle.setCurrentMoveElement(Element.FIRE);
        new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL, 3).apply(burnedBattle);
        assertEquals(0.5, burnedBattle.getLastDamageDealt() / baselineDmg, 0.05,
            "Burn 0.5x physical penalty must still apply on crit");
    }

    @Test
    @DisplayName("Curated high-crit moves (karate-chop, cross-chop) elevate crit stage to 1")
    void curatedHighCritMovesUseElevatedRate()
    {
        IMove karateChop = MoveRegistry.get("karate-chop");
        int trials = 4_000;
        int crits = 0;
        Random rng = new Random(909L);

        for (int i = 0; i < trials; i++)
        {
            Battler atk = dummy("Machop", Element.FIGHTING, 500, 80, 80, 50, 50, 50, List.of(karateChop));
            Battler def = dummy("Target", Element.NORMAL,   500, 80, 80, 50, 50, 50, List.of());
            Battle battle = new Battle(atk, def, rng);
            karateChop.execute(battle);
            if (battle.isLastHitWasCritical())
            {
                crits++;
            }
        }
        double observed = (double) crits / trials;
        assertEquals(1.0 / 8.0, observed, 0.02, "karate-chop should crit at ~1/8 (stage 1)");
    }

    @Test
    @DisplayName("Type-immune hit does not crit and consumes no RNG")
    void typeImmuneHitNeverCritsOrConsumesRng()
    {
        Random rng = new Random(55L);
        Random probe = new Random(55L);
        Battler atk = dummy("Atk", Element.NORMAL, 200, 100, 100, 100, 100, 100, List.of());
        Battler ghost = dummy("Gengar", Element.GHOST, 200, 100, 100, 100, 100, 100, List.of());
        Battle battle = new Battle(atk, ghost, rng);
        battle.setCurrentMoveElement(Element.NORMAL);

        String out = captureStdout(() ->
            new FormulaDamage(new Exactly(80), MoveCategory.PHYSICAL, 3).apply(battle));

        assertFalse(battle.isLastHitWasCritical());
        assertFalse(out.contains("A critical hit!"));
        assertEquals(0.0, battle.getLastDamageDealt());
        assertEquals(probe.nextDouble(), rng.nextDouble(), 1e-12);
    }

    @Test
    @DisplayName("Flinch IEffect triggers after damage, skips fainted/immune targets, and clears on switch-out")
    void flinchEffectGuardsAndSwitchReset()
    {
        // 1. Zero damage / immune -> does not flinch
        Battler atk = dummy("Atk", Element.NORMAL, 200, 100, 100, 100, 100, 100, List.of());
        Battler ghost = dummy("Gengar", Element.GHOST, 200, 100, 100, 100, 100, 100, List.of());
        Battle immuneBattle = new Battle(atk, ghost, new Random(1));
        immuneBattle.setCurrentMoveElement(Element.NORMAL);
        new Sequence(
            new FormulaDamage(new Exactly(60), MoveCategory.PHYSICAL),
            new Flinch(new Defender())
        ).apply(immuneBattle);
        assertFalse(ghost.isFlinched(), "Immune hit must not flinch");

        // 2. Damaging hit on surviving defender -> flinches
        Battler target = dummy("Target", Element.NORMAL, 500, 100, 100, 100, 100, 100, List.of());
        Battle hitBattle = new Battle(atk, target, new Random(2));
        hitBattle.setCurrentMoveElement(Element.FIGHTING);
        new Sequence(
            new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL),
            new Flinch(new Defender())
        ).apply(hitBattle);
        assertTrue(target.isFlinched(), "Damaging hit should set flinched");

        // Switch-out clears flinch
        Battler bench = dummy("Bench", Element.NORMAL, 200, 100, 100, 100, 100, 100, List.of());
        Party party = new Party(List.of(target, bench));
        party.switchTo(1);
        assertFalse(target.isFlinched(), "Switch-out must clear flinched state");

        // 3. Lethal hit -> fainted target does not flinch
        Battler fragile = dummy("Fragile", Element.NORMAL, 1, 100, 10, 100, 10, 100, List.of());
        Battle koBattle = new Battle(atk, fragile, new Random(3));
        koBattle.setCurrentMoveElement(Element.FIGHTING);
        new Sequence(
            new FormulaDamage(new Exactly(120), MoveCategory.PHYSICAL),
            new Flinch(new Defender())
        ).apply(koBattle);
        assertTrue(fragile.isFainted());
        assertFalse(fragile.isFlinched(), "Fainted target must not flinch");
    }

    @Test
    @DisplayName("BattleEngine cancels slower flinched target without deducting PP and clears flinch next turn")
    void battleEngineFlinchCancelsWithoutPpCostAndClearsNextTurn()
    {
        IMove flinchHit = new Move(
            "Headbutt", Element.NORMAL,
            Attempt.guaranteed("Headbutt", new Sequence(
                new FormulaDamage(new Exactly(15), MoveCategory.PHYSICAL),
                new Flinch(new Defender())
            ))
        );
        IMove plainHit = new Move(
            "Tap", Element.NORMAL,
            Attempt.guaranteed("Tap", new FormulaDamage(new Exactly(2000), MoveCategory.PHYSICAL))
        );
        IMove cpuMove = new Move(
            "CounterTap", Element.NORMAL,
            Attempt.guaranteed("CounterTap", new FormulaDamage(new Exactly(10), MoveCategory.PHYSICAL))
        );

        // Player is faster (Speed 120 vs 50): Turn 1 uses Headbutt (flinches CPU -> CPU skips & keeps 5/5 PP),
        // Turn 2 uses Tap (KO) or let's verify Turn 2 CPU acts when player does NOT flinch.
        IMove lightNonFlinch = new Move(
            "Poke", Element.NORMAL,
            Attempt.guaranteed("Poke", new FormulaDamage(new Exactly(10), MoveCategory.PHYSICAL))
        );

        Battler fastPlayer = new Battler("Fast", List.of(Element.NORMAL), 500, 50, 80, 80, 80, 80, 120,
            List.of(flinchHit, lightNonFlinch, plainHit), List.of(5, 5, 5));
        Battler slowCpu = new Battler("Slow", List.of(Element.NORMAL), 500, 50, 80, 80, 80, 80, 50,
            List.of(cpuMove), List.of(5));

        // Turn 1: choice 1 (Headbutt -> flinches Slow, Slow keeps 5 PP)
        // Turn 2: choice 2 (Poke -> no flinch, Slow acts and spends 1 PP -> 4 PP left)
        // Turn 3: choice 3 (Tap -> KOs Slow to end battle cleanly)
        Scanner input = new Scanner("1\n2\n3\n");
        String output = captureStdout(() ->
            new BattleEngine(fastPlayer, slowCpu, input, 42L).run());

        assertTrue(output.contains("Slow flinched and couldn't move!"),
            "Expected flinch cancellation message on Turn 1");
        assertEquals(4, slowCpu.getCurrentPp(0),
            "Slow should spend 0 PP on flinched Turn 1 and 1 PP on Turn 2 (5 -> 4)");
        assertTrue(fastPlayer.getCurrentHp() < fastPlayer.getMaxHp(),
            "Slow must act normally on Turn 2 after flinch clears");
    }

    @Test
    @DisplayName("Flinch inflicted by slower battler on second half-turn never persists into next turn")
    void slowerFlinchDoesNotLeakToNextTurn()
    {
        IMove lightHit = new Move(
            "Poke", Element.NORMAL,
            Attempt.guaranteed("Poke", new FormulaDamage(new Exactly(10), MoveCategory.PHYSICAL))
        );
        IMove finisher = new Move(
            "Finish", Element.NORMAL,
            Attempt.guaranteed("Finish", new FormulaDamage(new Exactly(2000), MoveCategory.PHYSICAL))
        );
        IMove slowFlinch = new Move(
            "SlowBite", Element.DARK,
            Attempt.guaranteed("SlowBite", new Sequence(
                new FormulaDamage(new Exactly(10), MoveCategory.PHYSICAL),
                new Flinch(new Defender())
            ))
        );

        Battler fastPlayer = new Battler("Fast", List.of(Element.NORMAL), 500, 50, 80, 80, 80, 80, 120,
            List.of(lightHit, finisher), List.of(5, 5));
        Battler slowCpu = new Battler("Slow", List.of(Element.DARK), 500, 50, 80, 80, 80, 80, 50,
            List.of(slowFlinch), List.of(5));

        // Turn 1: Fast pokes, Slow hits with SlowBite (inflicts flinch at end of Turn 1)
        // Turn 2: Fast must NOT be flinched and must immediately KO Slow with Finish
        Scanner input = new Scanner("1\n2\n");
        String output = captureStdout(() ->
            new BattleEngine(fastPlayer, slowCpu, input, 42L).run());

        assertFalse(output.contains("Fast flinched and couldn't move!"),
            "Flinch from slower battler on Turn 1 must never leak into Turn 2");
        assertTrue(slowCpu.isFainted());
    }
}
