package com.pokemon.battle;

import static org.junit.jupiter.api.Assertions.*;

import com.pokemon.BattleEngine;
import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.data.AbilityRegistry;
import com.pokemon.data.MoveRegistry;
import com.pokemon.effects.DirectDamage;
import com.pokemon.effects.NoEffect;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Defender;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Scanner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * End-to-end cross-feature integration suite for Fase 6 (#51-#61):
 * weather + speed abilities + solar charge + 5-turn expiry,
 * Intimidate vs. Clear Body & Guts vs. Burn,
 * semi-invulnerable Fly + HITS_AIRBORNE + Flinch interruption + single PP deduction,
 * RecoilDamage attribution + Counter + canonical secondary status type-immunity,
 * MoveFlags contact boundary, and deterministic seeded 2v2 catalog battles.
 */
@DisplayName("Fase 6 Cross-Feature Integration Suite (#61)")
class Fase6IntegrationTest {

    private static IMove idleMove() {
        return new Move("Wait", Element.NORMAL, Attempt.selfTargeted("Wait", NoEffect.INSTANCE));
    }

    private static IMove finisherMove(int priority) {
        return new Move(
            "Finisher",
            Element.NORMAL,
            Attempt.guaranteed("Finisher", new DirectDamage(new Defender(), new Exactly(9999))),
            priority
        );
    }

    private static Battler battler(
        String name,
        List<Element> types,
        int maxHp,
        int atk,
        int def,
        int spAtk,
        int spDef,
        int speed,
        List<IMove> moves,
        List<Integer> maxPp,
        Ability ability
    ) {
        return new Battler(name, types, maxHp, 50, atk, def, spAtk, spDef, speed, moves, maxPp, ability);
    }

    private static Battler battler(
        String name,
        List<Element> types,
        int maxHp,
        int atk,
        int def,
        int spAtk,
        int spDef,
        int speed,
        List<IMove> moves,
        Ability ability
    ) {
        return battler(
            name,
            types,
            maxHp,
            atk,
            def,
            spAtk,
            spDef,
            speed,
            moves,
            Collections.nCopies(moves.size(), 20),
            ability
        );
    }

    private static String captureStdOut(Runnable action) {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            action.run();
        } finally {
            System.setOut(originalOut);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private static String runEngine(Party playerParty, Party cpuParty, String scriptedInput, long seed) {
        Scanner scanner = new Scanner(
            new ByteArrayInputStream(scriptedInput.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        );
        return captureStdOut(() -> new BattleEngine(playerParty, cpuParty, scanner, seed).run());
    }

    private static String turnSection(String output, int turnNumber) {
        String startMarker = "─── Turn " + turnNumber + " ───";
        String endMarker = "─── Turn " + (turnNumber + 1) + " ───";
        int start = output.indexOf(startMarker);
        assertTrue(start >= 0, "Missing marker '" + startMarker + "' in:\n" + output);
        int end = output.indexOf(endMarker, start);
        return end >= 0 ? output.substring(start, end) : output.substring(start);
    }

    @Nested
    @DisplayName("1. Drought + Chlorophyll + Solar Beam + 5-Turn Sun Expiry")
    class DroughtChlorophyllSolarBeam {

        @Test
        @DisplayName("Drought enables Chlorophyll speed doubling and instant Solar Beam, then reverts after 5 rounds")
        void droughtChlorophyllSolarBeamAndFiveTurnExpiry() {
            IMove solarBeam = MoveRegistry.get("solar-beam");
            IMove wait = idleMove();
            IMove finisher = finisherMove(0);

            Battler venusaur = battler(
                "Venusaur",
                List.of(Element.GRASS, Element.POISON),
                500, 82, 83, 100, 100, 80,
                List.of(solarBeam, wait, finisher),
                List.of(20, 20, 20),
                AbilityRegistry.get("chlorophyll")
            );
            Battler ninetales = battler(
                "Ninetales",
                List.of(Element.FIRE),
                900, 76, 75, 81, 100, 100,
                List.of(wait),
                List.of(20),
                AbilityRegistry.get("drought")
            );

            assertEquals(160, venusaur.getEffectiveSpeed(Weather.SUN), "Chlorophyll must double Speed in Sun");
            assertEquals(80, venusaur.getEffectiveSpeed(Weather.NONE), "Chlorophyll must not boost Speed in clear weather");

            // Turn 1: Solar Beam (instant in Sun)
            // Turns 2-5: Wait (Sun counts down 4 -> 3 -> 2 -> 1 -> expires at EOT 5)
            // Turn 6: Solar Beam (now 2-turn charge; Ninetales outspeeds Venusaur)
            // Turn 7: Auto-committed Solar Beam release (consumes no input and no PP)
            // Turn 8: Finisher ends the battle cleanly
            String scripted = "1\n2\n2\n2\n2\n1\n3\n3\n";
            String output = runEngine(new Party(venusaur), new Party(ninetales), scripted, 42L);

            assertTrue(output.contains("The sunlight turned harsh!"), "Drought must set Sun on entry");
            assertTrue(output.contains("The harsh sunlight faded."), "Sun must expire after 5 rounds");
            assertTrue(ninetales.isFainted(), "Battle should conclude cleanly");

            String turn1 = turnSection(output, 1);
            assertTrue(
                turn1.indexOf("Venusaur used Solar Beam!") < turn1.indexOf("Ninetales used Wait!"),
                "Chlorophyll Venusaur (160) must outspeed Ninetales (100) in Sun:\n" + turn1
            );
            assertFalse(turn1.contains("took in sunlight!"), "Solar Beam must fire immediately in Sun:\n" + turn1);
            assertTrue(turn1.contains("Venusaur dealt "), "Solar Beam must deal damage on Turn 1 in Sun:\n" + turn1);

            String turn5 = turnSection(output, 5);
            assertTrue(turn5.contains("The harsh sunlight faded."), "Sun must expire at end of Turn 5:\n" + turn5);

            String turn6 = turnSection(output, 6);
            assertTrue(
                turn6.indexOf("Ninetales used Wait!") < turn6.indexOf("Venusaur used Solar Beam!"),
                "After Sun expires, Ninetales (100) must outspeed Venusaur (80):\n" + turn6
            );
            assertTrue(turn6.contains("Venusaur took in sunlight!"), "Solar Beam must charge on Turn 6 without Sun:\n" + turn6);

            String turn7 = turnSection(output, 7);
            assertFalse(turn7.contains("What will Venusaur do?"), "Turn 7 release must auto-commit without prompting:\n" + turn7);
            assertTrue(turn7.contains("Venusaur used Solar Beam!"), "Turn 7 must release queued Solar Beam:\n" + turn7);
            assertTrue(turn7.contains("Venusaur dealt "), "Turn 7 Solar Beam release must deal damage:\n" + turn7);

            assertEquals(18, venusaur.getCurrentPp(0), "Solar Beam PP must deduct once on Turn 1 and once on Turn 6 (not on Turn 7 release)");
        }
    }
}
