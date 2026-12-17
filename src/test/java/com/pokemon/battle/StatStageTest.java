package com.pokemon.battle;

import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.attempts.Combo;
import com.pokemon.conditions.Probability;
import com.pokemon.data.AbilityRegistry;
import com.pokemon.data.MoveRegistry;
import com.pokemon.effects.DirectDamage;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.StatStageChange;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Attacker;
import com.pokemon.targets.Defender;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class StatStageTest
{
    private static Battler makeBattler(String name, List<Element> types, int hp,
                                       int atk, int def, int spa, int spd, int spe,
                                       List<IMove> moves, Ability ability)
    {
        return new Battler(name, types, hp, 50, atk, def, spa, spd, spe, moves, ability);
    }

    private static Battler makeStandard(String name, int spe, Ability ability, IMove... moves)
    {
        List<IMove> moveList = moves.length == 0
            ? List.of(MoveRegistry.get("tackle"))
            : List.of(moves);
        return makeBattler(name, List.of(Element.NORMAL), 200, 100, 100, 100, 100, spe, moveList, ability);
    }

    private static String captureStdout(Runnable action)
    {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
        try
        {
            action.run();
        }
        finally
        {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @ParameterizedTest(name = "stage {0} on base 100 -> effective {1}")
    @CsvSource({
        "-6, 25",
        "-5, 28",
        "-4, 33",
        "-3, 40",
        "-2, 50",
        "-1, 66",
        "0, 100",
        "1, 150",
        "2, 200",
        "3, 250",
        "4, 300",
        "5, 350",
        "6, 400"
    })
    void combatStageMultipliersMatchCanonicalFormula(int stage, int expectedEffective)
    {
        Battler b = makeStandard("Tester", 100, Ability.NONE);

        b.modifyStatStage(Stat.ATTACK, stage);
        b.modifyStatStage(Stat.DEFENSE, stage);
        b.modifyStatStage(Stat.SP_ATTACK, stage);
        b.modifyStatStage(Stat.SP_DEFENSE, stage);
        b.modifyStatStage(Stat.SPEED, stage);

        assertEquals(expectedEffective, b.getEffectiveAttack());
        assertEquals(expectedEffective, b.getEffectiveDefense());
        assertEquals(expectedEffective, b.getEffectiveSpAttack());
        assertEquals(expectedEffective, b.getEffectiveSpDefense());
        assertEquals(expectedEffective, b.getEffectiveSpeed());
    }

    @ParameterizedTest(name = "acc {0} vs eva {1} -> multiplier {2}")
    @CsvSource({
        "-6,  0, 0.3333333333333333",
        "-3,  0, 0.5",
        "-1,  0, 0.75",
        " 0,  0, 1.0",
        " 1,  0, 1.3333333333333333",
        " 3,  0, 2.0",
        " 6,  0, 3.0",
        " 0,  6, 0.3333333333333333",
        " 6, -6, 3.0",
        "-6,  6, 0.3333333333333333",
        " 2,  4, 0.6"
    })
    void accuracyEvasionNetStageClampsAndScales(int accStage, int evaStage, double expectedMultiplier)
    {
        assertEquals(expectedMultiplier, Battler.accuracyStageMultiplier(accStage, evaStage), 1e-9);
    }

    @Test
    @DisplayName("All 7 stat stages clamp to [-6, +6] and reset to 0 on switch-out")
    void allSevenStagesClampAndResetOnSwitchOut()
    {
        Battler lead = makeStandard("Lead", 100, Ability.NONE);
        Battler bench = makeStandard("Bench", 90, Ability.NONE);
        Party party = new Party(List.of(lead, bench));

        for (Stat stat : Stat.values())
        {
            assertEquals(0, lead.getStatStage(stat));
            assertEquals(6, lead.modifyStatStage(stat, 10));
            assertEquals(6, lead.getStatStage(stat));
            assertEquals(0, lead.modifyStatStage(stat, 1));
            assertEquals(-12, lead.modifyStatStage(stat, -20));
            assertEquals(-6, lead.getStatStage(stat));
            assertEquals(0, lead.modifyStatStage(stat, -1));
        }

        party.switchTo(1);

        for (Stat stat : Stat.values())
        {
            assertEquals(0, lead.getStatStage(stat), "Stage for " + stat + " should reset on switch-out");
        }
    }

    @Test
    @DisplayName("StatStageChange prints canonical messages and boundary warnings at +6 and -6")
    void statStageChangeBoundaryMessages()
    {
        Battler atk = makeStandard("Atk", 100, Ability.NONE);
        Battler def = makeStandard("Def", 100, Ability.NONE);
        Battle battle = new Battle(atk, def, new Random(1L));

        String rise2 = captureStdout(() -> new StatStageChange(new Attacker(), Stat.ATTACK, 2).apply(battle));
        assertTrue(rise2.contains("Atk's Attack rose sharply!"), rise2);
        assertEquals(2, atk.getStatStage(Stat.ATTACK));

        atk.modifyStatStage(Stat.ATTACK, 4); // now at +6
        String capHigh = captureStdout(() -> new StatStageChange(new Attacker(), Stat.ATTACK, 2).apply(battle));
        assertTrue(capHigh.contains("Atk's Attack won't go any higher!"), capHigh);
        assertEquals(6, atk.getStatStage(Stat.ATTACK));

        String fall1 = captureStdout(() -> new StatStageChange(new Defender(), Stat.DEFENSE, -1).apply(battle));
        assertTrue(fall1.contains("Def's Defense fell!"), fall1);
        assertEquals(-1, def.getStatStage(Stat.DEFENSE));

        def.modifyStatStage(Stat.DEFENSE, -5); // now at -6
        String capLow = captureStdout(() -> new StatStageChange(new Defender(), Stat.DEFENSE, -1).apply(battle));
        assertTrue(capLow.contains("Def's Defense won't go any lower!"), capLow);
        assertEquals(-6, def.getStatStage(Stat.DEFENSE));
    }

    @Test
    @DisplayName("FormulaDamage uses effective ATK/DEF for physical and SPA/SPD for special moves")
    void formulaDamageUsesEffectiveCombatStages()
    {
        FormulaDamage physical = new FormulaDamage(new Exactly(60), MoveCategory.PHYSICAL);
        FormulaDamage special = new FormulaDamage(new Exactly(60), MoveCategory.SPECIAL);

        Battler neutralAtk = makeStandard("A1", 100, Ability.NONE);
        Battler neutralDef = makeStandard("D1", 100, Ability.NONE);
        Battle neutralBattle = new Battle(neutralAtk, neutralDef, new Random(42L));
        neutralBattle.setCurrentMoveElement(Element.FIRE);
        physical.apply(neutralBattle);
        int basePhys = (int) neutralBattle.getLastDamageDealt();

        Battler boostedAtk = makeStandard("A2", 100, Ability.NONE);
        boostedAtk.modifyStatStage(Stat.ATTACK, 2); // 2.0x ATK
        Battler normalDef = makeStandard("D2", 100, Ability.NONE);
        Battle boostedBattle = new Battle(boostedAtk, normalDef, new Random(42L));
        boostedBattle.setCurrentMoveElement(Element.FIRE);
        physical.apply(boostedBattle);
        int boostedPhys = (int) boostedBattle.getLastDamageDealt();

        Battler tankDef = makeStandard("D3", 100, Ability.NONE);
        tankDef.modifyStatStage(Stat.DEFENSE, 2); // 2.0x DEF
        Battle tankBattle = new Battle(makeStandard("A3", 100, Ability.NONE), tankDef, new Random(42L));
        tankBattle.setCurrentMoveElement(Element.FIRE);
        physical.apply(tankBattle);
        int reducedPhys = (int) tankBattle.getLastDamageDealt();

        assertTrue(boostedPhys > basePhys, "Boosted ATK should increase physical damage");
        assertTrue(reducedPhys < basePhys, "Boosted DEF should reduce physical damage");

        Battler spaAtk = makeStandard("S1", 100, Ability.NONE);
        spaAtk.modifyStatStage(Stat.SP_ATTACK, 2);
        Battler spdDef = makeStandard("S2", 100, Ability.NONE);
        Battle spaBattle = new Battle(spaAtk, spdDef, new Random(42L));
        spaBattle.setCurrentMoveElement(Element.WATER);
        special.apply(spaBattle);
        int boostedSpec = (int) spaBattle.getLastDamageDealt();

        Battler spdWall = makeStandard("S3", 100, Ability.NONE);
        spdWall.modifyStatStage(Stat.SP_DEFENSE, 2);
        Battle wallBattle = new Battle(makeStandard("S4", 100, Ability.NONE), spdWall, new Random(42L));
        wallBattle.setCurrentMoveElement(Element.WATER);
        special.apply(wallBattle);
        int reducedSpec = (int) wallBattle.getLastDamageDealt();

        assertTrue(boostedSpec > basePhys, "Boosted SPA should increase special damage");
        assertTrue(reducedSpec < basePhys, "Boosted SPD should reduce special damage");
    }

    @Test
    @DisplayName("TurnOrder uses stage-modified SPE and paralysis halves effective Speed")
    void turnOrderUsesEffectiveSpeedStages()
    {
        IMove tackle = MoveRegistry.get("tackle");
        Battler slow = makeStandard("Slow", 80, Ability.NONE);
        Battler fast = makeStandard("Fast", 100, Ability.NONE);

        assertEquals(fast, TurnOrder.resolve(slow, tackle, fast, tackle, new Random(1L)).first());

        slow.modifyStatStage(Stat.SPEED, 1); // 80 * 1.5 = 120 > 100
        assertEquals(120, slow.getEffectiveSpeed());
        assertEquals(slow, TurnOrder.resolve(slow, tackle, fast, tackle, new Random(1L)).first());

        slow.applyMajorStatus(MajorStatus.PARALYZED); // 120 / 2 = 60 < 100
        assertEquals(60, slow.getEffectiveSpeed());
        assertEquals(fast, TurnOrder.resolve(slow, tackle, fast, tackle, new Random(1L)).first());
    }

    @Test
    @DisplayName("Attempt and Combo scale accuracy by ACC/EVA while accuracy==null and OHKO bypass stages")
    void attemptAccuracyStagesAndBypasses()
    {
        // 100% base accuracy Attempt misses often at ACC -6 (effective 1/3)
        Battler atk = makeStandard("Attacker", 100, Ability.NONE);
        Battler def = makeStandard("Defender", 100, Ability.NONE);
        atk.modifyStatStage(Stat.ACCURACY, -6);

        Battle battle = new Battle(atk, def, new Random(12345L));
        Attempt hundredAcc = new Attempt("Hit100", new Probability<>(1.0), NoEffect.INSTANCE);
        int hits = 0;
        for (int i = 0; i < 60; i++)
        {
            hundredAcc.execute(battle);
            if (battle.isLastAttemptHit())
            {
                hits++;
            }
        }
        assertTrue(hits > 0 && hits < 60, "100% move at -6 ACC should both hit and miss, got " + hits + "/60");

        // Combo scales accuracy by ACC/EVA too
        Battle comboBattle = new Battle(atk, def, new Random(12345L));
        Combo combo = new Combo("Multi", new Probability<>(1.0), new Exactly(2), NoEffect.INSTANCE);
        int comboHits = 0;
        for (int i = 0; i < 60; i++)
        {
            combo.execute(comboBattle);
            if (comboBattle.isLastAttemptHit())
            {
                comboHits++;
            }
        }
        assertTrue(comboHits > 0 && comboHits < 60, "Combo at -6 ACC should miss sometimes, got " + comboHits + "/60");

        // Guaranteed-hit (accuracy == null) bypasses ACC -6 / EVA +6
        def.modifyStatStage(Stat.EVASION, 6);
        Battle guaranteedBattle = new Battle(atk, def, new Random(99L));
        Attempt guaranteed = Attempt.guaranteed("Swift", NoEffect.INSTANCE);
        IMove swift = MoveRegistry.get("swift");
        for (int i = 0; i < 30; i++)
        {
            guaranteed.execute(guaranteedBattle);
            assertTrue(guaranteedBattle.isLastAttemptHit(), "Attempt.guaranteed must never miss");
            swift.execute(guaranteedBattle);
            assertTrue(guaranteedBattle.isLastAttemptHit(), "Catalog accuracy==null move (swift) must never miss");
        }

        // OHKO (Guillotine) bypasses ACC/EVA stages completely
        IMove guillotine = MoveRegistry.get("guillotine");
        Battler ohkoAtkNormal = makeStandard("G1", 100, Ability.NONE);
        Battler ohkoDefNormal = makeStandard("T1", 100, Ability.NONE);
        Battle ohkoNormal = new Battle(ohkoAtkNormal, ohkoDefNormal, new Random(777L));

        Battler ohkoAtkBlind = makeStandard("G2", 100, Ability.NONE);
        Battler ohkoDefEvade = makeStandard("T2", 100, Ability.NONE);
        ohkoAtkBlind.modifyStatStage(Stat.ACCURACY, -6);
        ohkoDefEvade.modifyStatStage(Stat.EVASION, 6);
        Battle ohkoStaged = new Battle(ohkoAtkBlind, ohkoDefEvade, new Random(777L));

        for (int i = 0; i < 15; i++)
        {
            ohkoDefNormal.setCurrentHp(200);
            ohkoDefEvade.setCurrentHp(200);
            guillotine.execute(ohkoNormal);
            guillotine.execute(ohkoStaged);
            assertEquals(ohkoNormal.isLastAttemptHit(), ohkoStaged.isLastAttemptHit(),
                "OHKO accuracy must not be altered by ACC/EVA stages on trial " + i);
        }
    }

    @Test
    @DisplayName("Growl (-1 ATK), Swords Dance (+2 ATK), and Intimidate (-1 ATK) operate on canonical stages with clamping")
    void growlSwordsDanceAndIntimidateUseCanonicalStages()
    {
        Battler user = makeStandard("User", 100, Ability.NONE);
        Battler foe = makeStandard("Foe", 90, Ability.NONE);
        Battle battle = new Battle(user, foe, new Random(7L));

        // Swords Dance: +2 ATK per use, clamps at +6 on 3rd use, boundary warning on 4th
        IMove swordsDance = MoveRegistry.get("swords-dance");
        swordsDance.execute(battle);
        assertEquals(2, user.getStatStage(Stat.ATTACK));
        assertEquals(200, user.getEffectiveAttack());
        assertEquals(100, user.getAttack(), "Base Attack stat must remain immutable");

        swordsDance.execute(battle);
        swordsDance.execute(battle);
        assertEquals(6, user.getStatStage(Stat.ATTACK));
        assertEquals(400, user.getEffectiveAttack());

        String cappedUp = captureStdout(() -> swordsDance.execute(battle));
        assertTrue(cappedUp.contains("won't go any higher!"), cappedUp);
        assertEquals(6, user.getStatStage(Stat.ATTACK));

        // Growl: -1 ATK per use, clamps at -6 on 6th use, boundary warning on 7th
        IMove growl = MoveRegistry.get("growl");
        for (int i = 1; i <= 6; i++)
        {
            growl.execute(battle);
            assertEquals(-i, foe.getStatStage(Stat.ATTACK));
        }
        assertEquals(25, foe.getEffectiveAttack());

        String cappedDown = captureStdout(() -> growl.execute(battle));
        assertTrue(cappedDown.contains("won't go any lower!"), cappedDown);
        assertEquals(-6, foe.getStatStage(Stat.ATTACK));

        // Intimidate: -1 ATK on entry
        Battler intimidator = makeStandard("Pidgeot", 120, AbilityRegistry.get("intimidate"));
        Battler victim = makeStandard("Victim", 100, Ability.NONE);
        Battle entryBattle = new Battle(intimidator, victim, new Random(11L));
        String entryOut = captureStdout(() -> intimidator.getAbility().getOnEntry().apply(entryBattle));
        assertEquals(-1, victim.getStatStage(Stat.ATTACK));
        assertEquals(66, victim.getEffectiveAttack());
        assertTrue(entryOut.contains("Victim's Attack fell!"), entryOut);
    }
}
