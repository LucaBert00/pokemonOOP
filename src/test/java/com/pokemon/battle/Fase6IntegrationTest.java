package com.pokemon.battle;

import static org.junit.jupiter.api.Assertions.*;

import com.pokemon.BattleEngine;
import com.pokemon.abilities.Ability;
import com.pokemon.abilities.AbilityContext;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.data.AbilityRegistry;
import com.pokemon.data.Catalog;
import com.pokemon.data.MoveFlags;
import com.pokemon.data.MoveFlags.MoveFlag;
import com.pokemon.data.MoveRegistry;
import com.pokemon.data.PokemonLoader;
import com.pokemon.effects.DirectDamage;
import com.pokemon.effects.Flinch;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.Sequence;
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

    @Nested
    @DisplayName("2. Intimidate vs. Clear Body & Burned Guts vs. Standard Burn")
    class IntimidateClearBodyAndGutsBurn {

        @Test
        @DisplayName("Intimidate drops standard opponent Attack by -1 stage while Clear Body blocks the drop")
        void intimidateLowersStandardAttackAndClearBodyBlocksIt() {
            Battler arcanine = battler(
                "Arcanine", List.of(Element.FIRE), 200, 110, 80, 100, 80, 95,
                List.of(idleMove()), AbilityRegistry.get("intimidate")
            );
            Battler snorlax = battler(
                "Snorlax", List.of(Element.NORMAL), 250, 110, 65, 65, 110, 30,
                List.of(idleMove()), Ability.NONE
            );
            Battler metagross = battler(
                "Metagross", List.of(Element.STEEL, Element.PSYCHIC), 200, 135, 130, 95, 90, 70,
                List.of(idleMove()), AbilityRegistry.get("clear-body")
            );

            int snorlaxInitialAtk = snorlax.getEffectiveAttack();
            Battle b1 = new Battle(arcanine, snorlax, 1L);
            arcanine.getAbility().onEntry(new AbilityContext(b1, arcanine, snorlax));
            assertEquals(-1, snorlax.getStatStage(Stat.ATTACK), "Intimidate must lower standard target Attack by 1 stage");
            assertTrue(snorlax.getEffectiveAttack() < snorlaxInitialAtk, "Effective Attack must decrease at -1 stage");

            int metagrossInitialAtk = metagross.getEffectiveAttack();
            Battle b2 = new Battle(arcanine, metagross, 1L);
            arcanine.getAbility().onEntry(new AbilityContext(b2, arcanine, metagross));
            assertEquals(0, metagross.getStatStage(Stat.ATTACK), "Clear Body must block Intimidate Attack drop");
            assertEquals(metagrossInitialAtk, metagross.getEffectiveAttack());
        }

        @Test
        @DisplayName("Burned Guts user boosts Attack 1.5x and ignores Burn 0.5x penalty while standard Burn halves physical damage")
        void burnedGutsIgnoresBurnPenaltyWhileStandardBurnHalvesDamage() {
            IMove physicalStrike = new Move(
                "Strength",
                Element.NORMAL,
                Attempt.guaranteed("Strength", new FormulaDamage(new Exactly(80), MoveCategory.PHYSICAL))
            );

            Battler healthyStandard = battler(
                "Healthy", List.of(Element.NORMAL), 300, 100, 80, 80, 80, 80,
                List.of(physicalStrike), Ability.NONE
            );
            Battler burnedStandard = battler(
                "BurnedStd", List.of(Element.NORMAL), 300, 100, 80, 80, 80, 80,
                List.of(physicalStrike), Ability.NONE
            );
            burnedStandard.applyMajorStatus(MajorStatus.BURNED);

            Battler burnedGuts = battler(
                "Machamp", List.of(Element.NORMAL), 300, 100, 80, 80, 80, 80,
                List.of(physicalStrike), AbilityRegistry.get("guts")
            );
            burnedGuts.applyMajorStatus(MajorStatus.BURNED);

            assertEquals(150, burnedGuts.getEffectiveAttack(), "Burned Guts must multiply effective Attack by 1.5x");
            assertTrue(burnedGuts.getAbility().ignoresBurnAttackPenalty(), "Guts must ignore Burn's 0.5x physical penalty");

            Battler targetHealthy = battler("T1", List.of(Element.NORMAL), 500, 80, 100, 80, 100, 50, List.of(), Ability.NONE);
            Battler targetBurned  = battler("T2", List.of(Element.NORMAL), 500, 80, 100, 80, 100, 50, List.of(), Ability.NONE);
            Battler targetGuts    = battler("T3", List.of(Element.NORMAL), 500, 80, 100, 80, 100, 50, List.of(), Ability.NONE);

            physicalStrike.execute(new Battle(healthyStandard, targetHealthy, 99L));
            physicalStrike.execute(new Battle(burnedStandard, targetBurned, 99L));
            physicalStrike.execute(new Battle(burnedGuts, targetGuts, 99L));

            int healthyDmg = 500 - targetHealthy.getCurrentHp();
            int burnedDmg  = 500 - targetBurned.getCurrentHp();
            int gutsDmg    = 500 - targetGuts.getCurrentHp();

            assertTrue(healthyDmg > 20);
            assertTrue(
                Math.abs(burnedDmg * 2 - healthyDmg) <= 1,
                "Standard burned physical damage (" + burnedDmg + ") must be ~0.5x healthy damage (" + healthyDmg + ")"
            );
            assertTrue(
                gutsDmg > healthyDmg,
                "Burned Guts damage (" + gutsDmg + ") must exceed healthy standard damage (" + healthyDmg + ")"
            );
            assertTrue(
                gutsDmg >= burnedDmg * 2,
                "Burned Guts damage (" + gutsDmg + ") must vastly exceed standard burned damage (" + burnedDmg + ")"
            );
        }
    }

    @Nested
    @DisplayName("3. Semi-Invulnerable Fly + Counter Hit + Flinch Interruption + Single PP Deduction")
    class SemiInvulnerableFlyAndFlinch {

        @Test
        @DisplayName("Fly enters AIRBORNE on Turn 1, dodges Tackle, and gets struck by Thunder (HITS_AIRBORNE)")
        void flyDodgesNonCounterAndIsHitByThunder() {
            assertTrue(MoveFlags.hasFlag("thunder", MoveFlag.HITS_AIRBORNE));
            assertFalse(MoveFlags.hasFlag("tackle", MoveFlag.HITS_AIRBORNE));

            Battler pidgeot = battler(
                "Pidgeot", List.of(Element.NORMAL, Element.FLYING), 400, 80, 75, 70, 70, 120,
                List.of(MoveRegistry.get("fly")), Ability.NONE
            );
            Battler raichu = battler(
                "Raichu", List.of(Element.ELECTRIC), 400, 90, 55, 90, 80, 100,
                List.of(MoveRegistry.get("tackle"), MoveRegistry.get("thunder")), Ability.NONE
            );

            Battle battle = new Battle(pidgeot, raichu, 42L);
            MoveRegistry.get("fly").execute(battle);

            assertTrue(pidgeot.hasPendingAction());
            assertEquals(PendingAction.Phase.SEMI_INVULNERABLE, pidgeot.getPendingAction().getPhase());
            assertEquals(InvulnerabilityState.AIRBORNE, pidgeot.getInvulnerabilityState());

            battle.flipTurn();
            String dodgeOut = captureStdOut(() -> MoveRegistry.get("tackle").execute(battle));
            assertFalse(battle.isLastAttemptHit(), "Tackle must miss AIRBORNE target");
            assertEquals(400, pidgeot.getCurrentHp(), "AIRBORNE Pidgeot must take 0 damage from Tackle");
            assertTrue(dodgeOut.contains("flew up high and avoided the attack!"), dodgeOut);

            // Rain makes Thunder guaranteed-hit while MoveFlag.HITS_AIRBORNE bypasses AIRBORNE
            battle.setWeather(Weather.RAIN);
            MoveRegistry.get("thunder").execute(battle);
            assertTrue(battle.isLastAttemptHit(), "Thunder (HITS_AIRBORNE) must hit AIRBORNE target");
            assertTrue(pidgeot.getCurrentHp() < 400, "Thunder must deal damage to AIRBORNE Pidgeot");
        }

        @Test
        @DisplayName("Flinch on Turn 2 cancels queued Fly release, clears AIRBORNE state, and deducts PP only once on Turn 1")
        void flyInterruptedByTurn2FlinchClearsPendingActionAndDeductsPpOnce() {
            assertTrue(MoveFlags.hasFlag("twister", MoveFlag.HITS_AIRBORNE));

            IMove fly = MoveRegistry.get("fly");
            IMove priorityFinisher = finisherMove(1);
            IMove guaranteedAirborneFlinch = new Move(
                "Twister",
                Element.DRAGON,
                Attempt.guaranteed(
                    "Twister",
                    new Sequence(
                        new FormulaDamage(new Exactly(20), MoveCategory.SPECIAL),
                        new Flinch(new Defender())
                    )
                )
            );

            Battler pidgeot = battler(
                "Pidgeot", List.of(Element.NORMAL, Element.FLYING), 500, 80, 75, 70, 70, 100,
                List.of(fly, priorityFinisher),
                List.of(15, 20),
                Ability.NONE
            );
            // Starts slower (80) on Turn 1 so Pidgeot lifts off first; Speed Boost raises CPU to 120 for Turn 2
            Battler yanmega = battler(
                "Yanmega", List.of(Element.BUG, Element.FLYING), 400, 76, 86, 60, 56, 80,
                List.of(guaranteedAirborneFlinch),
                List.of(20),
                AbilityRegistry.get("speed-boost")
            );

            // Turn 1: Pidgeot chooses slot 1 (Fly -> lifts off, PP 15 -> 14); Yanmega Speed Boosts at EOT 1
            // Turn 2: Pidgeot auto-commits pending Fly (no input consumed); faster Yanmega uses Twister -> flinches Pidgeot
            // Turn 3: PendingAction is cleared, so Pidgeot is prompted again and chooses slot 2 (priority +1 Finisher)
            String output = runEngine(new Party(pidgeot), new Party(yanmega), "1\n2\n2\n", 42L);

            assertTrue(yanmega.isFainted(), "Battle should finish on Turn 3");
            assertEquals(14, pidgeot.getCurrentPp(0), "Fly PP must be deducted only once on Turn 1, never on Turn 2");
            assertFalse(pidgeot.hasPendingAction(), "Flinch interruption must clear PendingAction");
            assertEquals(InvulnerabilityState.NONE, pidgeot.getInvulnerabilityState(), "Flinch interruption must clear AIRBORNE");

            String turn1 = turnSection(output, 1);
            assertTrue(turn1.contains("Pidgeot flew up high!"), turn1);

            String turn2 = turnSection(output, 2);
            assertFalse(turn2.contains("What will Pidgeot do?"), "Turn 2 must auto-commit without prompting:\n" + turn2);
            assertTrue(turn2.contains("Pidgeot flinched and couldn't move!"), "Turn 2 Flinch must cancel Fly release:\n" + turn2);
            assertFalse(turn2.contains("Pidgeot dealt "), "Cancelled Fly release must deal no damage:\n" + turn2);

            String turn3 = turnSection(output, 3);
            assertTrue(turn3.contains("What will Pidgeot do?"), "Turn 3 must prompt again after PendingAction cleared:\n" + turn3);
        }
    }

    @Nested
    @DisplayName("4. Recoil Attribution + Counter & Secondary Status Type-Immunity")
    class RecoilCounterAndStatusImmunity {

        @Test
        @DisplayName("Double-Edge recoil preserves LastDamageDealt so Counter reflects exact 2x hit damage")
        void doubleEdgeRecoilPreservesCounterAttribution() {
            IMove doubleEdge = MoveRegistry.get("double-edge");
            IMove counter = MoveRegistry.get("counter");

            Battler tauros = battler(
                "Tauros", List.of(Element.NORMAL), 600, 100, 95, 40, 70, 110,
                List.of(doubleEdge), Ability.NONE
            );
            Battler snorlax = battler(
                "Snorlax", List.of(Element.NORMAL), 600, 80, 90, 65, 110, 30,
                List.of(counter), Ability.NONE
            );

            Battle battle = new Battle(tauros, snorlax, 42L);
            doubleEdge.execute(battle);

            int hitDamage = 600 - snorlax.getCurrentHp();
            int recoilTaken = 600 - tauros.getCurrentHp();
            assertTrue(hitDamage > 0, "Double-Edge must deal positive physical damage");
            assertTrue(recoilTaken > 0, "Double-Edge must apply self-recoil damage");
            assertEquals(hitDamage, battle.getLastDamageDealt(), "Recoil must not overwrite LastDamageDealt");
            assertEquals(MoveCategory.PHYSICAL, battle.getLastDamageCategory());

            battle.flipTurn();
            int taurosHpBeforeCounter = tauros.getCurrentHp();
            counter.execute(battle);
            assertEquals(
                hitDamage * 2,
                taurosHpBeforeCounter - tauros.getCurrentHp(),
                "Counter must reflect exact 2x physical hit damage, not 2x recoil"
            );
        }

        @Test
        @DisplayName("Flamethrower secondary burn is blocked on Fire-types while still burning non-Fire targets")
        void flamethrowerSecondaryBurnBlockedOnFireType() {
            IMove flamethrower = MoveRegistry.get("flamethrower");
            Battler attacker = battler(
                "Charizard", List.of(Element.FIRE, Element.FLYING), 300, 84, 78, 109, 85, 100,
                List.of(flamethrower), Ability.NONE
            );

            boolean normalBurned = false;
            for (long seed = 0; seed < 100; seed++) {
                Battler fireDefender = battler(
                    "Arcanine", List.of(Element.FIRE), 500, 110, 80, 100, 80, 95,
                    List.of(idleMove()), Ability.NONE
                );
                flamethrower.execute(new Battle(attacker, fireDefender, seed));
                assertTrue(fireDefender.getCurrentHp() < 500, "Flamethrower must still deal damage to Fire-type");
                assertFalse(fireDefender.isBurned(), "Fire-type target must never be burned by Flamethrower (seed " + seed + ")");

                if (!normalBurned) {
                    Battler normalDefender = battler(
                        "Snorlax", List.of(Element.NORMAL), 500, 110, 65, 65, 110, 30,
                        List.of(idleMove()), Ability.NONE
                    );
                    flamethrower.execute(new Battle(attacker, normalDefender, seed));
                    if (normalDefender.isBurned()) {
                        normalBurned = true;
                    }
                }
            }
            assertTrue(normalBurned, "Flamethrower's 10% secondary burn should trigger on a non-Fire target across 100 seeds");
        }
    }

    @Nested
    @DisplayName("5. Contact vs. Non-Contact Ability Boundary (MoveFlags)")
    class ContactBoundary {

        @Test
        @DisplayName("Tackle triggers Static while non-contact Flamethrower and Thunderbolt never do")
        void tackleTriggersStaticWhileNonContactMovesNeverDo() {
            assertTrue(MoveFlags.hasFlag("tackle", MoveFlag.CONTACT));
            assertFalse(MoveFlags.hasFlag("flamethrower", MoveFlag.CONTACT));
            assertFalse(MoveFlags.hasFlag("thunderbolt", MoveFlag.CONTACT));

            Battler pikachu = battler(
                "Pikachu", List.of(Element.ELECTRIC), 2000, 55, 80, 50, 80, 90,
                List.of(idleMove()), AbilityRegistry.get("static")
            );

            boolean paralyzedByTackle = false;
            for (long seed = 0; seed < 60 && !paralyzedByTackle; seed++) {
                Battler contactUser = battler(
                    "Eevee", List.of(Element.NORMAL), 300, 55, 50, 45, 65, 55,
                    List.of(MoveRegistry.get("tackle")), Ability.NONE
                );
                MoveRegistry.get("tackle").execute(new Battle(contactUser, pikachu, seed));
                paralyzedByTackle = contactUser.isParalyzed();
            }
            assertTrue(paralyzedByTackle, "Contact move Tackle must trigger Static paralysis");

            for (IMove nonContact : List.of(MoveRegistry.get("flamethrower"), MoveRegistry.get("thunderbolt"))) {
                Battler nonContactUser = battler(
                    "Porygon", List.of(Element.NORMAL), 300, 60, 70, 85, 75, 40,
                    List.of(nonContact), Ability.NONE
                );
                for (long seed = 0; seed < 40; seed++) {
                    nonContact.execute(new Battle(nonContactUser, pikachu, seed));
                }
                assertEquals(
                    MajorStatus.NONE,
                    nonContactUser.getMajorStatus(),
                    "Non-contact move must never trigger Static"
                );
            }
        }
    }

    @Nested
    @DisplayName("6. Deterministic Seeded 2v2 Full Catalog Battle")
    class DeterministicFullCatalogBattle {

        @Test
        @DisplayName("Seeded 2v2 catalog battle with active abilities, stat-stage moves, and multi-turn moves produces identical stdout")
        void seeded2v2CatalogBattleRunsDeterministicallyToFaint() {
            Catalog catalog = Catalog.loadFromClasspath();
            String scriptedInputs = "1\n2\n3\n4\n".repeat(150);

            String firstOutput = runSeededCatalog2v2(catalog, scriptedInputs, 42L);
            String secondOutput = runSeededCatalog2v2(catalog, scriptedInputs, 42L);

            assertEquals(firstOutput, secondOutput, "Identical seed and inputs must yield byte-identical stdout");
            assertTrue(firstOutput.contains("BATTLE START"), firstOutput);
            assertTrue(firstOutput.contains("Ability:"), "HUD must display active abilities");
            assertTrue(
                firstOutput.contains("You won!") || firstOutput.contains("You lost...") || firstOutput.contains("It's a draw!"),
                "2v2 catalog battle must terminate cleanly with a battle result"
            );
        }

        private String runSeededCatalog2v2(Catalog catalog, String scriptedInputs, long seed) {
            Battler venusaur  = PokemonLoader.toBattler(catalog.findPokemonByFormSlug("venusaur").orElseThrow(), catalog);
            Battler charizard = PokemonLoader.toBattler(catalog.findPokemonByFormSlug("charizard").orElseThrow(), catalog);
            Battler gyarados  = PokemonLoader.toBattler(catalog.findPokemonByFormSlug("gyarados").orElseThrow(), catalog);
            Battler pikachu   = PokemonLoader.toBattler(catalog.findPokemonByFormSlug("pikachu").orElseThrow(), catalog);

            assertTrue(venusaur.getAbility().isActive(), "Venusaur must have an active Fase 6 ability");
            assertTrue(charizard.getAbility().isActive(), "Charizard must have an active Fase 6 ability");
            assertTrue(gyarados.getAbility().isActive(), "Gyarados must have an active Fase 6 ability");
            assertTrue(pikachu.getAbility().isActive(), "Pikachu must have an active Fase 6 ability");

            Party playerParty = new Party(List.of(venusaur, charizard));
            Party cpuParty    = new Party(List.of(gyarados, pikachu));

            String output = runEngine(playerParty, cpuParty, scriptedInputs, seed);
            assertTrue(playerParty.isDefeated() || cpuParty.isDefeated(), "One party must be defeated at battle end");
            return output;
        }
    }
}
