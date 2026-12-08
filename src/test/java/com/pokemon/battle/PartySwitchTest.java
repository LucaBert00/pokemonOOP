package com.pokemon.battle;

import com.pokemon.BattleEngine;
import com.pokemon.api.IEffect;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.conditions.HasBenchPokemon;
import com.pokemon.conditions.Probability;
import com.pokemon.data.MoveRegistry;
import com.pokemon.data.PokemonLoader;
import com.pokemon.effects.ForceSwitch;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Attacker;
import com.pokemon.targets.Defender;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Scanner;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Acceptance suite for issue #32: 1v1 and 2v2 party selection, voluntary
 * switching before moves, and forced replacement when the active Pokémon
 * faints while a healthy bench teammate remains.
 */
class PartySwitchTest
{
    private static IMove guaranteedStrike(String name, int power)
    {
        return new Move(name, Element.NORMAL,
            new Attempt(name, new Probability<>(1.0),
                new FormulaDamage(new Exactly(power), MoveCategory.PHYSICAL)));
    }

    private static IMove waitMove()
    {
        return new Move("Wait", Element.NORMAL,
            new Attempt("Wait", new Probability<>(1.0), new NoEffect()));
    }

    private static Battler battler(String name, int maxHp, int speed, List<IMove> moves)
    {
        // 20 PP per slot: these fixtures repeat moves across many rounds.
        return new Battler(name, List.of(Element.NORMAL), maxHp, 50,
            100, 100, 100, 100, speed, moves,
            java.util.Collections.nCopies(moves.size(), 20));
    }

    private static Scanner scanner(String input)
    {
        return new Scanner(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8);
    }

    private static String script(String... lines)
    {
        return String.join("\n", lines) + "\n";
    }

    private static String captureStdOut(Runnable action)
    {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try
        {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            action.run();
        }
        finally
        {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void singleMemberPartyConstructorRunsTheSame1v1BattleAsTheTwoBattlerConstructor()
    {
        String input = "1\n".repeat(200);

        BattleEngine twoBattlers = new BattleEngine(
            battler("Pikachu", 300, 120, List.of(guaranteedStrike("Zap", 60))),
            battler("Gengar", 300, 100, List.of(guaranteedStrike("Shadow", 60))),
            scanner(input), 42L);

        BattleEngine singleMemberParties = new BattleEngine(
            new Party(battler("Pikachu", 300, 120, List.of(guaranteedStrike("Zap", 60)))),
            new Party(battler("Gengar", 300, 100, List.of(guaranteedStrike("Shadow", 60)))),
            scanner(input), 42L);

        String legacyOutput = captureStdOut(twoBattlers::run);
        String partyOutput  = captureStdOut(singleMemberParties::run);

        assertEquals(legacyOutput, partyOutput,
            "A 1-member party must reproduce the legacy 1v1 battle exactly");
    }

    @Test
    void voluntarySwitchSwapsActiveBattlerAndClearsVolatileRoundState()
    {
        Battler first  = battler("First", 300, 100, List.of(waitMove()));
        Battler second = battler("Second", 300, 100, List.of(waitMove()));
        Battler foe    = battler("Foe", 300, 100, List.of(waitMove()));
        Party playerParty = new Party(List.of(first, second));
        Party cpuParty    = new Party(List.of(foe));

        Battle battle = new Battle(playerParty, cpuParty, 42L);
        battle.setLastAttemptHit(true);
        battle.setLastDamageDealt(77.0);
        battle.setCurrentMoveElement(Element.FIRE);

        battle.switchAttacker(1);

        assertSame(second, battle.getAttacker(), "Switch must expose the new active battler");
        assertSame(second, playerParty.getActive());
        assertEquals(1, playerParty.getActiveIndex());
        assertFalse(battle.isLastAttemptHit(), "Switch must clear lastAttemptHit");
        assertEquals(0.0, battle.getLastDamageDealt(), "Switch must clear lastDamageDealt");
        assertNull(battle.getCurrentMoveElement(), "Switch must clear currentMoveElement");

        battle.flipTurn();
        assertSame(foe, battle.getAttacker(), "flipTurn must follow the switched-in battler");
        assertSame(second, battle.getDefender());
        battle.flipTurn();
        assertSame(second, battle.getAttacker());
    }

    @Test
    void partyRejectsSwitchingToTheActiveMemberAFaintedMemberOrAnInvalidIndex()
    {
        Battler active  = battler("Active", 300, 100, List.of(waitMove()));
        Battler fainted = battler("Fainted", 300, 100, List.of(waitMove()));
        fainted.takeDamage(999);
        Party party = new Party(List.of(active, fainted));

        assertThrows(IllegalArgumentException.class, () -> party.switchTo(0));
        assertThrows(IllegalArgumentException.class, () -> party.switchTo(1));
        assertThrows(IllegalArgumentException.class, () -> party.switchTo(9));
    }

    @Test
    void partyIsDefeatedOnlyWhenEveryMemberHasFainted()
    {
        Battler first  = battler("First", 300, 100, List.of(waitMove()));
        Battler second = battler("Second", 300, 100, List.of(waitMove()));
        Party party = new Party(List.of(first, second));

        assertFalse(party.isDefeated());
        first.takeDamage(999);
        assertFalse(party.isDefeated(), "One fainted member must not defeat a two-member party");
        second.takeDamage(999);
        assertTrue(party.isDefeated());
    }

    @Test
    void voluntarySwitchResolvesBeforeTheOpponentsMoveAndBattleContinuesToAWinner()
    {
        Battler fragile = battler("First", 1, 10, List.of(waitMove()));
        Battler healthy = battler("Second", 500, 400, List.of(guaranteedStrike("Strike", 200)));
        Battler cpuFirst = battler("CpuOne", 1, 200, List.of(guaranteedStrike("CpuStrike", 100)));
        Battler cpuBench = battler("CpuTwo", 1, 200, List.of(guaranteedStrike("CpuStrike", 100)));

        Party playerParty = new Party(List.of(fragile, healthy));
        Party cpuParty    = new Party(List.of(cpuFirst, cpuBench));

        // [2] Switch Pokémon -> [2] Second -> one Strike on each following round.
        Scanner input = scanner(script("2", "2", "1", "1", "1", "1"));
        String output = captureStdOut(() -> new BattleEngine(playerParty, cpuParty, input, 42L).run());

        assertTrue(output.contains("First, come back!"), output);
        assertTrue(output.contains("Go, Second!"), output);
        assertTrue(output.contains("Second is hurt") || healthy.getCurrentHp() < healthy.getMaxHp(),
            "The opponent's move must resolve against the switched-in battler: " + output);
        assertTrue(cpuParty.isDefeated(), output);
        assertFalse(playerParty.isDefeated(), output);
    }

    @Test
    void forcedFaintReplacementKeepsTheBattleGoingUntilTheWholeSideFaints()
    {
        Battler fragile = battler("Frail", 1, 10, List.of(waitMove()));
        Battler bench   = battler("Bench", 500, 400, List.of(guaranteedStrike("Strike", 300)));
        Battler cpuFirst = battler("CpuFirst", 1, 300, List.of(guaranteedStrike("CpuStrike", 100)));
        Battler cpuBench = battler("CpuBench", 1, 50, List.of(guaranteedStrike("CpuStrike", 100)));

        Party playerParty = new Party(List.of(fragile, bench));
        Party cpuParty    = new Party(List.of(cpuFirst, cpuBench));

        // Frail is KO'd, replacement [2] Bench, then one Strike per remaining round.
        Scanner input = scanner(script("1", "2", "1", "1", "1"));
        String output = captureStdOut(() -> new BattleEngine(playerParty, cpuParty, input, 42L).run());

        assertTrue(output.contains("Frail fainted!"), output);
        assertTrue(output.contains("Go, Bench!"), output);
        assertTrue(output.contains("CpuFirst fainted!"), output);
        assertTrue(output.contains("CpuBench was sent out!"), output);
        assertTrue(cpuParty.isDefeated(), "Battle must end only after the whole CPU party faints");
        assertFalse(playerParty.isDefeated());
    }

    @Test
    void winnerDeclarationNamesASurvivingBenchMemberWhenTheActiveFaintsWithItsOpponent()
    {
        IEffect doubleKo = battle ->
        {
            battle.getDefender().takeDamage(999);
            battle.getAttacker().takeDamage(999);
        };
        IMove boom = new Move("Boom", Element.NORMAL,
            new Attempt("Boom", new Probability<>(1.0), doubleKo));

        Battler fragile    = battler("Frail", 1, 10, List.of(waitMove()));
        Battler cpuActive  = battler("Boomer", 300, 300, List.of(boom));
        Battler cpuSurvivor = battler("Survivor", 300, 50, List.of(waitMove()));

        Party playerParty = new Party(List.of(fragile));
        Party cpuParty    = new Party(List.of(cpuActive, cpuSurvivor));

        String output = captureStdOut(() ->
            new BattleEngine(playerParty, cpuParty, scanner(script("1")), 42L).run());

        assertTrue(output.contains("Survivor wins! You lost..."), output);
        assertFalse(output.contains("Boomer wins!"), output);
    }

    @Test
    void hasBenchPokemonReflectsConsciousTeammatesForAttackerAndDefender()
    {
        Battler atkLead  = battler("AtkLead", 300, 100, List.of(waitMove()));
        Battler atkBench = battler("AtkBench", 300, 100, List.of(waitMove()));
        Battler defLead  = battler("DefLead", 300, 100, List.of(waitMove()));
        Battler defBench = battler("DefBench", 300, 100, List.of(waitMove()));

        HasBenchPokemon atkHasBench = new HasBenchPokemon(new Attacker());
        HasBenchPokemon defHasBench = new HasBenchPokemon(new Defender());

        Battle oneVsOne = new Battle(atkLead, defLead, 42L);
        assertFalse(atkHasBench.check(oneVsOne), "1v1 attacker has no bench Pokémon");
        assertFalse(defHasBench.check(oneVsOne), "1v1 defender has no bench Pokémon");

        Battle twoVsTwo = new Battle(
            new Party(List.of(atkLead, atkBench)),
            new Party(List.of(defLead, defBench)),
            42L);
        assertTrue(atkHasBench.check(twoVsTwo));
        assertTrue(defHasBench.check(twoVsTwo));

        defBench.takeDamage(999);
        assertTrue(atkHasBench.check(twoVsTwo));
        assertFalse(defHasBench.check(twoVsTwo),
            "Fainted bench teammate must not satisfy HasBenchPokemon");
    }

    @Test
    void forceSwitchDragsOutBenchTeammateDeterministicallyAndClearsVolatileState()
    {
        Battler atkLead   = battler("AtkLead", 300, 100, List.of(waitMove()));
        Battler defLead   = battler("DefLead", 300, 100, List.of(waitMove()));
        Battler defBench1 = battler("BenchOne", 300, 100, List.of(waitMove()));

        Party twoMemberDef = new Party(List.of(defLead, defBench1));
        Battle twoVsTwo = new Battle(new Party(atkLead), twoMemberDef, 42L);
        twoVsTwo.setLastAttemptHit(true);
        twoVsTwo.setLastDamageDealt(45.0);
        twoVsTwo.setCurrentMoveElement(Element.NORMAL);

        String output = captureStdOut(() -> new ForceSwitch(new Defender()).apply(twoVsTwo));

        assertSame(defBench1, twoVsTwo.getDefender());
        assertTrue(output.contains("BenchOne was dragged out!"), output);
        assertFalse(twoVsTwo.isLastAttemptHit());
        assertEquals(0.0, twoVsTwo.getLastDamageDealt());
        assertNull(twoVsTwo.getCurrentMoveElement());

        // With multiple healthy bench members, matching Battle seeds pick identically.
        Battle multiBenchA = new Battle(
            new Party(battler("A", 300, 100, List.of(waitMove()))),
            new Party(List.of(
                battler("LeadA", 300, 100, List.of(waitMove())),
                battler("Opt1", 300, 100, List.of(waitMove())),
                battler("Opt2", 300, 100, List.of(waitMove())))),
            99L);
        Battle multiBenchB = new Battle(
            new Party(battler("B", 300, 100, List.of(waitMove()))),
            new Party(List.of(
                battler("LeadB", 300, 100, List.of(waitMove())),
                battler("Opt1", 300, 100, List.of(waitMove())),
                battler("Opt2", 300, 100, List.of(waitMove())))),
            99L);

        captureStdOut(() -> new ForceSwitch(new Defender()).apply(multiBenchA));
        captureStdOut(() -> new ForceSwitch(new Defender()).apply(multiBenchB));
        assertEquals(multiBenchA.getDefender().getName(), multiBenchB.getDefender().getName());
        assertNotEquals("LeadA", multiBenchA.getDefender().getName());
    }

    @Test
    void roarFailsIn1v1AndWhenDefenderBenchHasFainted()
    {
        IMove roar = MoveRegistry.get("roar");
        assertEquals(-6, roar.priority(), "Roar must have priority -6");

        Battler user1v1 = battler("Onix", 300, 100, List.of(roar));
        Battler foe1v1  = battler("Foe", 300, 100, List.of(waitMove()));
        Battle oneVsOne = new Battle(user1v1, foe1v1, 42L);

        String oneVsOneOut = captureStdOut(() -> roar.execute(oneVsOne));
        assertTrue(oneVsOneOut.contains("But it failed!"), oneVsOneOut);
        assertSame(foe1v1, oneVsOne.getDefender());

        Battler defLead  = battler("DefLead", 300, 100, List.of(waitMove()));
        Battler defBench = battler("DefBench", 300, 100, List.of(waitMove()));
        defBench.takeDamage(999);
        Battle faintedBench = new Battle(new Party(user1v1), new Party(List.of(defLead, defBench)), 42L);

        String faintedBenchOut = captureStdOut(() -> roar.execute(faintedBench));
        assertTrue(faintedBenchOut.contains("But it failed!"), faintedBenchOut);
        assertSame(defLead, faintedBench.getDefender());
    }

    @Test
    void roarSucceedsIn2v2AndEngineTracksDraggedOutActive()
    {
        IMove roar   = MoveRegistry.get("roar");
        IMove finish = guaranteedStrike("Finish", 400);

        Battler user      = battler("Onix", 500, 120, List.of(roar, finish));
        Battler cpuLead   = battler("CpuLead", 400, 50, List.of(waitMove()));
        Battler cpuBench  = battler("CpuBench", 50, 50, List.of(waitMove()));
        Party playerParty = new Party(List.of(user));
        Party cpuParty    = new Party(List.of(cpuLead, cpuBench));

        // Round 1: Roar drags CpuBench out (after CpuLead waits, since Roar has priority -6).
        // Round 2: Finish KOs CpuBench (50 HP) rather than CpuLead (400 HP).
        // Round 3: CpuLead returns on faint and is KO'd by Finish.
        Scanner input = scanner(script("1", "2", "2", "2", "2"));
        String output = captureStdOut(() -> new BattleEngine(playerParty, cpuParty, input, 42L).run());

        assertTrue(output.contains("CpuBench was dragged out!"), output);
        assertTrue(output.contains("CpuBench fainted!"), output);
        assertTrue(output.contains("CpuLead was sent out!"), output);
        assertTrue(cpuParty.isDefeated(), output);
    }

    @Test
    void fasterRoarCancelsDraggedOutDefendersQueuedActionForThatRound()
    {
        IMove roar = MoveRegistry.get("roar");

        Battler fastUser     = battler("FastRoarer", 500, 200, List.of(roar, guaranteedStrike("KO", 500)));
        Battler slowRoarLead = battler("CpuLead", 200, 50, List.of(roar));
        Battler cpuBench     = battler("CpuBench", 200, 50, List.of(waitMove()));

        Party playerParty  = new Party(List.of(fastUser));
        Party cpuRoarParty = new Party(List.of(slowRoarLead, cpuBench));

        // Round 1: FastRoarer (200 speed, priority -6) acts before CpuLead (50 speed, priority -6)
        // and drags CpuBench out; CpuLead must not execute Roar back on Round 1.
        // Round 2-3: FastRoarer KOs CpuBench and then CpuLead.
        Scanner input = scanner(script("1", "2", "2"));
        String output = captureStdOut(() -> new BattleEngine(playerParty, cpuRoarParty, input, 42L).run());

        assertTrue(output.contains("CpuBench was dragged out!"), output);
        assertFalse(output.contains("CpuLead used Roar!"),
            "Dragged-out defender must lose its queued action for the round:\n" + output);
        assertTrue(cpuRoarParty.isDefeated(), output);
    }

    @Test
    void roarIsAssignedToOnixInPokemonCsv()
    {
        IMove roar = MoveRegistry.get("roar");
        Battler onix = PokemonLoader.loadAll().stream()
            .filter(b -> "Onix".equals(b.getName()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Onix missing from data/pokemon.json"));

        assertTrue(onix.getMoves().contains(roar),
            "Onix must carry Roar in data/pokemon.json");
    }

    @Test
    void forceSwitchSupportsAttackerTargetAndFailsGracefullyWithoutHealthyBench()
    {
        Battler atkLead  = battler("AtkLead", 300, 100, List.of(waitMove()));
        Battler atkBench = battler("AtkBench", 300, 100, List.of(waitMove()));
        Battler defLead  = battler("DefLead", 300, 100, List.of(waitMove()));

        Battle battle = new Battle(new Party(List.of(atkLead, atkBench)), new Party(defLead), 42L);

        String atkSwitchOut = captureStdOut(() -> new ForceSwitch(new Attacker()).apply(battle));
        assertSame(atkBench, battle.getAttacker());
        assertTrue(atkSwitchOut.contains("AtkBench was dragged out!"), atkSwitchOut);

        String noBenchOut = captureStdOut(() -> new ForceSwitch(new Defender()).apply(battle));
        assertSame(defLead, battle.getDefender());
        assertTrue(noBenchOut.contains("But it failed!"), noBenchOut);
    }
}
