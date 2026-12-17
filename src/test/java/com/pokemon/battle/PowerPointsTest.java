package com.pokemon.battle;

import com.pokemon.BattleEngine;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.conditions.HasPP;
import com.pokemon.data.MoveRegistry;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Attacker;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Acceptance suite for issue #34: per-slot PP tracking, {@link HasPP}
 * ({@code ICondition<Battle>}), and the automatic {@code Struggle} fallback.
 */
class PowerPointsTest
{
    private static IMove strike(String name, int power)
    {
        return new Move(name, Element.NORMAL,
            new Attempt(name, new FormulaDamage(new Exactly(power), MoveCategory.PHYSICAL)));
    }

    private static IMove idle(String name)
    {
        return new Move(name, Element.NORMAL, new Attempt(name, new NoEffect()));
    }

    private static Battler legacyBattler(String name, int maxHp, int speed, List<IMove> moves)
    {
        return new Battler(name, List.of(Element.NORMAL), maxHp, 50,
            100, 100, 100, 100, speed, moves);
    }

    private static Battler ppBattler(String name, int maxHp, int speed, List<IMove> moves, int... maxPp)
    {
        List<Integer> pp = Arrays.stream(maxPp).boxed().toList();
        return new Battler(name, List.of(Element.NORMAL), maxHp, 50,
            100, 100, 100, 100, speed, moves, pp);
    }

    private static Scanner scanner(String input)
    {
        return new Scanner(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8);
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
    void engineDecrementsPpOfTheUsedSlotAndDisplaysCurrentOverMax()
    {
        Battler player = ppBattler("Pikachu", 300, 200, List.of(strike("Zap", 60)), 2);
        Battler cpu    = ppBattler("Foe", 1, 10, List.of(idle("Wait")), 5);

        String output = captureStdOut(() ->
            new BattleEngine(player, cpu, scanner("1\n"), 42L).run());

        assertEquals(1, player.getCurrentPp(0), "Using a move must spend one PP");
        assertEquals(2, player.getMaxPp(0));
        assertTrue(output.contains("[1] Zap (2/2)"), "Menu must display current/max PP:\n" + output);
        assertTrue(output.contains("Pikachu used Zap!"), output);
    }

    @Test
    void hasPpReadsTheSlotAndLegacyBattlersUseTheDefaultPp()
    {
        Battler legacy = legacyBattler("Default", 300, 100, List.of(strike("Hit", 40)));
        assertEquals(Battler.DEFAULT_MAX_PP, legacy.getMaxPp(0));
        assertEquals(Battler.DEFAULT_MAX_PP, legacy.getCurrentPp(0));

        Battler user = ppBattler("Snorlax", 300, 100, List.of(strike("Body", 40)), 1);
        Battler foe  = ppBattler("Foe", 300, 100, List.of(idle("Wait")), 5);
        Battle battle = new Battle(user, foe, 42L);
        HasPP firstSlot = new HasPP(new Attacker(), 0);

        assertTrue(firstSlot.check(battle));
        user.spendPp(user.getMoves().get(0));
        assertEquals(0, user.getCurrentPp(0));
        assertFalse(firstSlot.check(battle), "HasPP must be false at 0 PP");
        assertFalse(user.hasAnyPp());
    }

    @Test
    void zeroPpSelectionIsRejectedAndThePromptAcceptsAnotherMove()
    {
        Battler player = ppBattler("Pikachu", 300, 200,
            List.of(strike("Zap", 1), strike("Bash", 999)), 1, 2);
        Battler cpu = ppBattler("Foe", 50, 10, List.of(idle("Wait")), 5);

        String output = captureStdOut(() ->
            new BattleEngine(player, cpu, scanner("1\n1\n2\n"), 42L).run());

        assertTrue(output.contains("Zap has no PP left!"), output);
        assertEquals(0, player.getCurrentPp(0), "A rejected pick must not spend PP");
        assertTrue(output.contains("Pikachu used Bash!"), output);
        assertEquals(1, player.getCurrentPp(1));
    }

    @Test
    void exhaustingEverySlotForcesStruggleWithQuarterMaxHpRecoil()
    {
        Battler player = ppBattler("Snorlax", 300, 200,
            List.of(idle("Wait"), idle("Rest")), 1, 1);
        Battler cpu = ppBattler("Foe", 300, 10, List.of(idle("Idle")), 5);

        String output = captureStdOut(() ->
            new BattleEngine(player, cpu, scanner("1\n2\n"), 42L).run());

        assertEquals(0, player.getCurrentPp(0));
        assertEquals(0, player.getCurrentPp(1));
        assertFalse(new HasPP(new Attacker(), 0).check(new Battle(player, cpu, 42L)));

        assertTrue(output.contains("Snorlax has no moves left!"), output);
        assertTrue(output.contains("Snorlax used Struggle!"), output);
        assertTrue(output.contains("Snorlax was damaged by recoil! (-75 HP)"),
            "Struggle must take 1/4 of 300 max HP as recoil:\n" + output);
        assertTrue(cpu.getCurrentHp() < 300, "Struggle must damage the defender");
        assertTrue(player.isFainted(), "Recoil must eventually faint the user");
    }

    @Test
    void struggleIsRegisteredAndCostsAQuarterOfMaxHp()
    {
        IMove struggle = MoveRegistry.get("struggle");
        Battler user = ppBattler("User", 200, 100, List.of(idle("Wait")), 5);
        Battler foe  = ppBattler("Foe", 1000, 50, List.of(idle("Wait")), 5);

        captureStdOut(() -> struggle.execute(new Battle(user, foe, 42L)));

        assertEquals(150, user.getCurrentHp(), "Struggle must cost 1/4 of max HP");
        assertTrue(foe.getCurrentHp() < 1000, "Struggle must damage the defender");
    }
}
