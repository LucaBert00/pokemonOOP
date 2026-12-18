package com.pokemon.battle;

import static org.junit.jupiter.api.Assertions.*;

import com.pokemon.BattleEngine;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.attempts.Combo;
import com.pokemon.attempts.ConditionalAttempt;
import com.pokemon.conditions.Geq;
import com.pokemon.conditions.HasWeather;
import com.pokemon.conditions.Probability;
import com.pokemon.data.Catalog;
import com.pokemon.data.CompilationStatus;
import com.pokemon.data.CompiledMove;
import com.pokemon.data.MoveEntry;
import com.pokemon.data.MoveFlags;
import com.pokemon.data.MoveFlags.MoveFlag;
import com.pokemon.data.MoveRegistry;
import com.pokemon.effects.ConditionalEffect;
import com.pokemon.effects.DirectDamage;
import com.pokemon.effects.Flinch;
import com.pokemon.effects.ForceSwitch;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.Freeze;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.Paralysis;
import com.pokemon.effects.QueuePendingAction;
import com.pokemon.effects.Recharge;
import com.pokemon.effects.Sequence;
import com.pokemon.effects.Sleep;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.numbers.LastDamageDealt;
import com.pokemon.targets.Defender;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("Multi-Turn Moves & PendingAction Move Queue (#57)")
class MultiTurnMoveTest
{
    private final PrintStream originalOut = System.out;

    @AfterEach
    void restoreOut()
    {
        System.setOut(originalOut);
    }

    private String captureOutput(Runnable action)
    {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
        try
        {
            action.run();
        }
        finally
        {
            System.setOut(originalOut);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private static Battler battler(String name, List<Element> types, int hp, int atk, int def,
                                   int spa, int spd, int spe, List<IMove> moves)
    {
        return new Battler(name, types, hp, 50, atk, def, spa, spd, spe, moves);
    }

    private static Battler battlerWithPp(String name, List<Element> types, int hp, int atk, int def,
                                         int spa, int spd, int spe, List<IMove> moves, List<Integer> pp)
    {
        return new Battler(name, types, hp, 50, atk, def, spa, spd, spe, moves, pp);
    }

    private static IMove scriptedMove(IMove... turns)
    {
        AtomicInteger turn = new AtomicInteger(0);
        return battle ->
        {
            int idx = Math.min(turn.getAndIncrement(), turns.length - 1);
            turns[idx].execute(battle);
        };
    }

    private static IMove waitMove()
    {
        return new Move("Wait", Element.NORMAL, Attempt.selfTargeted("Wait", NoEffect.INSTANCE));
    }

    private static IMove lethalMove()
    {
        return new Move("Finish", Element.NORMAL,
            Attempt.guaranteed("Finish", new DirectDamage(new Defender(), new Exactly(9999))));
    }

    @Nested
    @DisplayName("PendingAction & Battler lifecycle")
    class PendingActionAndBattlerTests
    {
        @Test
        void defaultPendingActionIsNoneAndTargetable()
        {
            Battler b = battler("Pikachu", List.of(Element.ELECTRIC), 120, 90, 60, 90, 60, 120, List.of());

            assertAll(
                () -> assertEquals(PendingAction.NONE, b.getPendingAction()),
                () -> assertFalse(b.hasPendingAction()),
                () -> assertEquals(InvulnerabilityState.NONE, b.getInvulnerabilityState()),
                () -> assertTrue(b.canBeTargetedBy(Set.of()))
            );
        }

        @Test
        void semiInvulnerableRejectsNoneState()
        {
            IMove release = new Move("Fly", Element.FLYING, Attempt.guaranteed("Fly", NoEffect.INSTANCE));
            assertThrows(IllegalArgumentException.class,
                () -> PendingAction.semiInvulnerable(InvulnerabilityState.NONE, release));
        }

        @Test
        void switchOutAndFaintClearPendingActionAndInvulnerability()
        {
            IMove release = new Move("Dig", Element.GROUND, Attempt.guaranteed("Dig", NoEffect.INSTANCE));
            Battler active = battler("Dugtrio", List.of(Element.GROUND), 100, 100, 60, 60, 60, 120, List.of(release));
            Battler bench = battler("Onix", List.of(Element.ROCK), 100, 60, 160, 40, 60, 70, List.of());
            Party party = new Party(List.of(active, bench));

            active.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.UNDERGROUND, release));
            assertTrue(active.hasPendingAction());
            assertEquals(InvulnerabilityState.UNDERGROUND, active.getInvulnerabilityState());

            party.switchTo(1);
            assertEquals(PendingAction.NONE, active.getPendingAction());
            assertEquals(InvulnerabilityState.NONE, active.getInvulnerabilityState());

            bench.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.AIRBORNE, release));
            bench.takeDamage(bench.getMaxHp());
            assertEquals(PendingAction.NONE, bench.getPendingAction());
            assertEquals(InvulnerabilityState.NONE, bench.getInvulnerabilityState());
        }

        @Test
        void forceSwitchClearsDefenderPendingAction()
        {
            IMove release = new Move("Solar Beam", Element.GRASS, Attempt.guaranteed("Solar Beam", NoEffect.INSTANCE));
            Battler attacker = battler("Onix", List.of(Element.ROCK), 120, 80, 160, 40, 60, 70, List.of());
            Battler defender = battler("Ninetales", List.of(Element.FIRE), 120, 80, 80, 100, 100, 100, List.of(release));
            Battler bench = battler("Muk", List.of(Element.POISON), 120, 100, 80, 70, 100, 60, List.of());
            defender.setPendingAction(PendingAction.charge(release));

            Battle battle = new Battle(new Party(attacker), new Party(List.of(defender, bench)), new Random(42));
            new ForceSwitch(new Defender()).apply(battle);

            assertEquals(PendingAction.NONE, defender.getPendingAction());
            assertEquals(InvulnerabilityState.NONE, defender.getInvulnerabilityState());
        }
    }

    @Nested
    @DisplayName("Semi-invulnerable states & MoveFlags counter bypasses")
    class SemiInvulnerabilityTests
    {
        @Test
        void attemptAndComboMissOrdinaryMoveAgainstAirborneAndClearLastDamage()
        {
            IMove tackle = new Move("Tackle", Element.NORMAL,
                new Attempt("Tackle", new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)));
            IMove fury = new Move("Fury Attack", Element.NORMAL,
                new Combo("Fury Attack", new Probability<>(1.0),
                    new Exactly(3), new FormulaDamage(new Exactly(15), MoveCategory.PHYSICAL)));

            Battler attacker = battler("Snorlax", List.of(Element.NORMAL), 200, 110, 80, 70, 110, 50, List.of(tackle, fury));
            Battler defender = battler("Pidgeot", List.of(Element.FLYING), 150, 90, 80, 80, 80, 120, List.of());
            defender.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.AIRBORNE, tackle));

            Battle battle = new Battle(attacker, defender, new Random(1));
            battle.recordAttackDamage(77, MoveCategory.PHYSICAL);

            String out1 = captureOutput(() -> tackle.execute(battle));
            assertAll(
                () -> assertEquals(150, defender.getCurrentHp()),
                () -> assertFalse(battle.isLastAttemptHit()),
                () -> assertEquals(0.0, battle.getLastDamageDealt()),
                () -> assertTrue(out1.contains("avoided the attack!"))
            );

            String out2 = captureOutput(() -> fury.execute(battle));
            assertAll(
                () -> assertEquals(150, defender.getCurrentHp()),
                () -> assertFalse(battle.isLastAttemptHit()),
                () -> assertTrue(out2.contains("avoided the attack!"))
            );
        }

        @Test
        void canonicalCounterMovesHitEachSemiInvulnerableState()
        {
            IMove thunder = new Move("Thunder", Element.ELECTRIC,
                Attempt.guaranteed("Thunder", new FormulaDamage(new Exactly(110), MoveCategory.SPECIAL)));
            IMove hurricane = new Move("Hurricane", Element.FLYING,
                Attempt.guaranteed("Hurricane", new FormulaDamage(new Exactly(110), MoveCategory.SPECIAL)));
            IMove gust = new Move("Gust", Element.FLYING,
                Attempt.guaranteed("Gust", new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL)));
            IMove earthquake = new Move("Earthquake", Element.GROUND,
                Attempt.guaranteed("Earthquake", new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL)));
            IMove surf = new Move("Surf", Element.WATER,
                Attempt.guaranteed("Surf", new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL)));

            Battler attacker = battler("Tester", List.of(Element.NORMAL), 200, 100, 100, 100, 100, 100, List.of());

            for (IMove airCounter : List.of(thunder, hurricane, gust))
            {
                Battler target = battler("Flyer", List.of(Element.NORMAL), 200, 80, 80, 80, 80, 80, List.of());
                target.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.AIRBORNE, airCounter));
                airCounter.execute(new Battle(attacker, target, new Random(7)));
                assertTrue(target.getCurrentHp() < 200, "Expected counter to hit AIRBORNE");
            }

            Battler underground = battler("Digger", List.of(Element.NORMAL), 200, 80, 80, 80, 80, 80, List.of());
            underground.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.UNDERGROUND, earthquake));
            earthquake.execute(new Battle(attacker, underground, new Random(7)));
            assertTrue(underground.getCurrentHp() < 200, "Earthquake should hit UNDERGROUND");

            Battler underwater = battler("Diver", List.of(Element.NORMAL), 200, 80, 80, 80, 80, 80, List.of());
            underwater.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.UNDERWATER, surf));
            surf.execute(new Battle(attacker, underwater, new Random(7)));
            assertTrue(underwater.getCurrentHp() < 200, "Surf should hit UNDERWATER");
        }

        @Test
        void nonCounterMovesMissUndergroundAndUnderwater()
        {
            IMove gust = new Move("Gust", Element.FLYING,
                Attempt.guaranteed("Gust", new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL)));
            IMove eq = new Move("Earthquake", Element.GROUND,
                Attempt.guaranteed("Earthquake", new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL)));
            Battler attacker = battler("Attacker", List.of(Element.NORMAL), 200, 100, 100, 100, 100, 100, List.of());

            Battler underground = battler("Digger", List.of(Element.NORMAL), 200, 80, 80, 80, 80, 80, List.of());
            underground.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.UNDERGROUND, eq));
            gust.execute(new Battle(attacker, underground, new Random(3)));
            assertEquals(200, underground.getCurrentHp());

            Battler underwater = battler("Diver", List.of(Element.NORMAL), 200, 80, 80, 80, 80, 80, List.of());
            underwater.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.UNDERWATER, eq));
            eq.execute(new Battle(attacker, underwater, new Random(3)));
            assertEquals(200, underwater.getCurrentHp());
        }

        @Test
        void selfTargetedAttemptIgnoresOpponentSemiInvulnerability()
        {
            IMove chargeMove = new Move("Solar Beam", Element.GRASS, Attempt.guaranteed("Solar Beam", NoEffect.INSTANCE));
            IMove setup = new Move("Charge", Element.GRASS,
                Attempt.selfTargeted("Charge", new QueuePendingAction(PendingAction.charge(chargeMove), "took in sunlight!")));
            Battler attacker = battler("Ninetales", List.of(Element.FIRE), 150, 80, 80, 100, 100, 100, List.of(setup));
            Battler defender = battler("Pidgeot", List.of(Element.FLYING), 150, 80, 80, 80, 80, 100, List.of());
            defender.setPendingAction(PendingAction.semiInvulnerable(InvulnerabilityState.AIRBORNE, chargeMove));

            setup.execute(new Battle(attacker, defender, new Random(5)));
            assertEquals(PendingAction.Phase.CHARGE, attacker.getPendingAction().getPhase());
        }

        @Test
        void moveFlagsSlugsAllExistInCatalogAndMapExpectedFlags()
        {
            Set<String> catalogSlugs = Catalog.loadMovesFromClasspath().stream()
                .map(MoveEntry::slug)
                .collect(Collectors.toSet());
            for (String slug : MoveFlags.allSlugs())
            {
                assertTrue(catalogSlugs.contains(slug), "MoveFlags references unknown slug: " + slug);
            }
            assertAll(
                () -> assertTrue(MoveFlags.forMoveName("Thunder").contains(MoveFlag.HITS_AIRBORNE)),
                () -> assertTrue(MoveFlags.forMoveName("Hurricane").contains(MoveFlag.HITS_AIRBORNE)),
                () -> assertTrue(MoveFlags.forMoveName("Gust").contains(MoveFlag.HITS_AIRBORNE)),
                () -> assertTrue(MoveFlags.forMoveName("Sky Uppercut").contains(MoveFlag.HITS_AIRBORNE)),
                () -> assertTrue(MoveFlags.forMoveName("Earthquake").contains(MoveFlag.HITS_UNDERGROUND)),
                () -> assertTrue(MoveFlags.forMoveName("Surf").contains(MoveFlag.HITS_UNDERWATER)),
                () -> assertTrue(MoveFlags.forMoveName("Tackle").contains(MoveFlag.CONTACT))
            );
        }
    }

    @Nested
    @DisplayName("Charge & Recharge DSL mechanics")
    class ChargeAndRechargeDslTests
    {
        @Test
        void solarBeamFiresImmediatelyInSunAndChargesInNormalWeather()
        {
            IMove solar = MoveRegistry.get("solar-beam");

            Battler atkNormal = battler("Ninetales", List.of(Element.FIRE), 150, 80, 80, 100, 100, 100, List.of(solar));
            Battler defNormal = battler("Snorlax", List.of(Element.NORMAL), 250, 60, 100, 40, 80, 70, List.of());
            Battle normalBattle = new Battle(atkNormal, defNormal, new Random(42));
            String chargeOut = captureOutput(() -> solar.execute(normalBattle));
            assertAll(
                () -> assertEquals(250, defNormal.getCurrentHp()),
                () -> assertEquals(PendingAction.Phase.CHARGE, atkNormal.getPendingAction().getPhase()),
                () -> assertTrue(chargeOut.contains("took in sunlight!"))
            );

            Battler atkSun = battler("Ninetales", List.of(Element.FIRE), 150, 80, 80, 100, 100, 100, List.of(solar));
            Battler defSun = battler("Snorlax", List.of(Element.NORMAL), 250, 60, 100, 40, 80, 70, List.of());
            Battle sunBattle = new Battle(atkSun, defSun, new Random(42));
            sunBattle.setWeather(Weather.SUN);
            solar.execute(sunBattle);
            assertAll(
                () -> assertTrue(defSun.getCurrentHp() < 250),
                () -> assertEquals(PendingAction.NONE, atkSun.getPendingAction())
            );
        }

        @Test
        void solarBeamReleaseDealsHalvedPowerInRain()
        {
            IMove solar = MoveRegistry.get("solar-beam");

            Battler atkClear = battler("Ninetales", List.of(Element.FIRE), 150, 80, 80, 100, 100, 100, List.of(solar));
            Battler defClear = battler("Snorlax", List.of(Element.NORMAL), 300, 60, 100, 40, 80, 70, List.of());
            solar.execute(new Battle(atkClear, defClear, new Random(42)));
            IMove releaseClear = atkClear.getPendingAction().getMove();
            releaseClear.execute(new Battle(atkClear, defClear, new Random(99)));
            int dmgClear = 300 - defClear.getCurrentHp();

            Battler atkRain = battler("Ninetales", List.of(Element.FIRE), 150, 80, 80, 100, 100, 100, List.of(solar));
            Battler defRain = battler("Snorlax", List.of(Element.NORMAL), 300, 60, 100, 40, 80, 70, List.of());
            Battle rainBattle = new Battle(atkRain, defRain, new Random(42));
            rainBattle.setWeather(Weather.RAIN);
            solar.execute(rainBattle);
            IMove releaseRain = atkRain.getPendingAction().getMove();
            Battle rainReleaseBattle = new Battle(atkRain, defRain, new Random(99));
            rainReleaseBattle.setWeather(Weather.RAIN);
            releaseRain.execute(rainReleaseBattle);
            int dmgRain = 300 - defRain.getCurrentHp();

            assertTrue(dmgClear > dmgRain * 1.5,
                "Expected clear-weather Solar Beam (" + dmgClear + ") to deal ~2x rain damage (" + dmgRain + ")");
        }

        @Test
        void rechargeQueuedOnHitSkippedOnGhostImmunityAndMiss()
        {
            IMove hyperBeam = MoveRegistry.get("hyper-beam");
            IMove gigaImpact = MoveRegistry.get("giga-impact");

            Battler a1 = battler("Snorlax", List.of(Element.NORMAL), 200, 110, 100, 110, 100, 100, List.of(hyperBeam));
            Battler normalTarget = battler("Raticate", List.of(Element.NORMAL), 250, 80, 80, 80, 80, 80, List.of());
            hyperBeam.execute(new Battle(a1, normalTarget, new Random(42)));
            assertEquals(PendingAction.Phase.RECHARGE, a1.getPendingAction().getPhase());

            Battler a2 = battler("Snorlax", List.of(Element.NORMAL), 200, 110, 100, 110, 100, 100, List.of(gigaImpact));
            Battler ghostTarget = battler("Gengar", List.of(Element.GHOST), 200, 80, 80, 80, 80, 80, List.of());
            gigaImpact.execute(new Battle(a2, ghostTarget, new Random(42)));
            assertEquals(PendingAction.NONE, a2.getPendingAction());

            IMove rechargeMove = new Move("Recharge", Element.NORMAL,
                Attempt.selfTargeted("Recharge", Recharge.INSTANCE));
            IMove guaranteedMissBeam = new Move("Hyper Beam", Element.NORMAL,
                new Attempt("Hyper Beam", new Probability<>(0.0), new Sequence(
                    new FormulaDamage(new Exactly(150), MoveCategory.SPECIAL),
                    new ConditionalEffect(
                        new Geq(new LastDamageDealt(), 1.0),
                        new QueuePendingAction(PendingAction.recharge(rechargeMove))))));
            Battler a3 = battler("Snorlax", List.of(Element.NORMAL), 200, 110, 100, 110, 100, 100, List.of(guaranteedMissBeam));
            Battler t3 = battler("Raticate", List.of(Element.NORMAL), 250, 80, 80, 80, 80, 80, List.of());
            guaranteedMissBeam.execute(new Battle(a3, t3, new Random(42)));
            assertEquals(PendingAction.NONE, a3.getPendingAction());
        }
    }

    @Nested
    @DisplayName("BattleEngine Move Queue auto-execution & interruption lifecycle")
    class EngineLifecycleTests
    {
        @Test
        void curatedMultiTurnMovesResolveAsCurated()
        {
            for (String slug : List.of("solar-beam", "hyper-beam", "giga-impact", "fly", "dig", "dive"))
            {
                CompiledMove cm = MoveRegistry.getCompiled(slug);
                assertEquals(CompilationStatus.CURATED, cm.status(), slug + " should be CURATED");
            }
        }

        @Test
        void solarBeamAutoExecutesTurn2WithoutPromptOrExtraPpEvenAtZeroPp()
        {
            IMove solar = MoveRegistry.get("solar-beam");
            Battler player = battlerWithPp("Ninetales", List.of(Element.FIRE), 200, 80, 80, 150, 100, 120,
                List.of(solar), List.of(1));
            Battler cpu = battlerWithPp("Onix", List.of(Element.ROCK, Element.GROUND), 120, 60, 100, 40, 40, 40,
                List.of(waitMove()), List.of(20));

            // Only ONE input line ("1"); Turn 2 MUST auto-fire without prompting or spending PP
            String out = captureOutput(() ->
                new BattleEngine(player, cpu, new Scanner("1\n"), 42L).run());

            assertAll(
                () -> assertTrue(cpu.isFainted(), "Turn 2 Solar Beam should KO Onix"),
                () -> assertEquals(0, player.getCurrentPp(0), "Exactly 1 PP spent across both turns"),
                () -> assertEquals(PendingAction.NONE, player.getPendingAction()),
                () -> assertTrue(out.contains("took in sunlight!"), out),
                () -> assertTrue(out.contains("Turn 2"), out)
            );
        }

        @Test
        void hyperBeamQueuesMandatoryRechargeOnKoWithoutPromptOrExtraPp()
        {
            IMove hyperBeam = MoveRegistry.get("hyper-beam");
            Battler player = battlerWithPp("Snorlax", List.of(Element.NORMAL), 250, 110, 100, 160, 100, 120,
                List.of(hyperBeam), List.of(1));
            Battler cpuLead = battlerWithPp("Rattata", List.of(Element.NORMAL), 10, 50, 40, 40, 40, 40,
                List.of(waitMove()), List.of(20));
            Battler cpuBench = battlerWithPp("Dragonite", List.of(Element.DRAGON), 250, 120, 100, 100, 100, 40,
                List.of(lethalMove()), List.of(20));

            // Only ONE input line ("1"): Turn 1 KOs Rattata, Turn 2 auto-recharges, Dragonite KOs Snorlax
            String out = captureOutput(() ->
                new BattleEngine(new Party(player), new Party(List.of(cpuLead, cpuBench)), new Scanner("1\n"), 42L).run());

            assertAll(
                () -> assertTrue(cpuLead.isFainted()),
                () -> assertTrue(player.isFainted()),
                () -> assertEquals(0, player.getCurrentPp(0)),
                () -> assertEquals(PendingAction.NONE, player.getPendingAction()),
                () -> assertTrue(out.contains("Snorlax must recharge!"), out)
            );
        }

        @Test
        void flyGrantsTurn1SemiInvulnerabilityAndAutoConnectsTurn2()
        {
            IMove fly = MoveRegistry.get("fly");
            IMove sureTackle = new Move("Tackle", Element.NORMAL,
                new Attempt("Tackle", new Probability<>(1.0), new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)));

            Battler player = battlerWithPp("Pidgeot", List.of(Element.FLYING), 200, 140, 80, 80, 80, 120,
                List.of(fly), List.of(1));
            Battler cpu = battlerWithPp("Machop", List.of(Element.FIGHTING), 100, 80, 40, 40, 40, 50,
                List.of(sureTackle), List.of(20));

            String out = captureOutput(() ->
                new BattleEngine(player, cpu, new Scanner("1\n"), 42L).run());

            assertAll(
                () -> assertTrue(cpu.isFainted(), "Turn 2 Fly should KO Machop"),
                () -> assertEquals(200, player.getCurrentHp(), "Tackle must miss airborne Pidgeot on Turn 1"),
                () -> assertEquals(0, player.getCurrentPp(0)),
                () -> assertEquals(InvulnerabilityState.NONE, player.getInvulnerabilityState()),
                () -> assertTrue(out.contains("flew up high and avoided the attack!"), out)
            );
        }

        @Test
        void digAndDiveDodgedByNormalMovesAndHitByEarthquakeAndSurf()
        {
            IMove dig = MoveRegistry.get("dig");
            IMove dive = MoveRegistry.get("dive");
            IMove eq = new Move("Earthquake", Element.GROUND,
                Attempt.guaranteed("Earthquake", new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL)));
            IMove surf = new Move("Surf", Element.WATER,
                Attempt.guaranteed("Surf", new FormulaDamage(new Exactly(90), MoveCategory.SPECIAL)));

            Battler digger = battlerWithPp("Dugtrio", List.of(Element.GROUND), 250, 140, 80, 60, 60, 130,
                List.of(dig), List.of(1));
            Battler eqCpu = battlerWithPp("Pikachu", List.of(Element.ELECTRIC), 90, 90, 40, 60, 60, 50,
                List.of(eq), List.of(20));
            captureOutput(() -> new BattleEngine(digger, eqCpu, new Scanner("1\n"), 42L).run());
            assertAll(
                () -> assertTrue(digger.getCurrentHp() < 250, "Earthquake must hit underground Dugtrio"),
                () -> assertTrue(eqCpu.isFainted(), "Turn 2 Dig should KO Pikachu")
            );

            Battler diver = battlerWithPp("Lapras", List.of(Element.WATER), 250, 140, 80, 80, 80, 130,
                List.of(dive), List.of(1));
            Battler surfCpu = battlerWithPp("Charmander", List.of(Element.FIRE), 90, 60, 40, 90, 60, 50,
                List.of(surf), List.of(20));
            captureOutput(() -> new BattleEngine(diver, surfCpu, new Scanner("1\n"), 42L).run());
            assertAll(
                () -> assertTrue(diver.getCurrentHp() < 250, "Surf must hit underwater Lapras"),
                () -> assertTrue(surfCpu.isFainted(), "Turn 2 Dive should KO Charmander")
            );
        }

        @Test
        void flinchOnTurn2CancelsChargeAndClearsPendingAction()
        {
            IMove solar = MoveRegistry.get("solar-beam");
            IMove flinchHit = new Move("Bite", Element.DARK,
                Attempt.guaranteed("Bite", new Sequence(
                    new DirectDamage(new Defender(), new Exactly(10)),
                    new Flinch(new Defender()))));

            Battler player = battlerWithPp("Ninetales", List.of(Element.FIRE), 200, 80, 80, 120, 100, 50,
                List.of(solar), List.of(5));
            Battler cpu = battlerWithPp("Crobat", List.of(Element.POISON), 300, 90, 80, 80, 80, 130,
                List.of(scriptedMove(waitMove(), flinchHit, lethalMove())), List.of(20));

            // Turn 1: "1" queues Solar Beam; Turn 2: flinch cancels charge (NO prompt); Turn 3: "1" prompted again, CPU KOs
            String out = captureOutput(() ->
                new BattleEngine(player, cpu, new Scanner("1\n1\n"), 42L).run());

            assertAll(
                () -> assertEquals(300, cpu.getCurrentHp(), "Cancelled Solar Beam must not fire on Turn 2"),
                () -> assertEquals(PendingAction.NONE, player.getPendingAction()),
                () -> assertTrue(out.contains("flinched and couldn't move!"), out)
            );
        }

        @Test
        void sleepFreezeAndFullParalysisInterruptTurn2AndClearSemiInvulnerability()
        {
            // Sleep interrupts Fly on Turn 2 (airborne hit bypassed by Thunder-style counter or direct Sleep move)
            IMove fly = MoveRegistry.get("fly");
            IMove thunderSleep = new Move("Thunder", Element.ELECTRIC,
                Attempt.guaranteed("Thunder", new Sleep(new Defender())));

            Battler p1 = battlerWithPp("Pidgeot", List.of(Element.FLYING), 200, 100, 80, 80, 80, 50,
                List.of(fly), List.of(5));
            Battler c1 = battlerWithPp("Jolteon", List.of(Element.ELECTRIC), 300, 80, 80, 80, 80, 130,
                List.of(scriptedMove(waitMove(), thunderSleep, lethalMove())), List.of(20));

            String outSleep = captureOutput(() ->
                new BattleEngine(p1, c1, new Scanner("1\n1\n"), 42L).run());
            assertAll(
                () -> assertEquals(300, c1.getCurrentHp()),
                () -> assertEquals(PendingAction.NONE, p1.getPendingAction()),
                () -> assertEquals(InvulnerabilityState.NONE, p1.getInvulnerabilityState()),
                () -> assertTrue(outSleep.contains("is fast asleep!"), outSleep)
            );

            // Freeze interrupts Solar Beam charge on Turn 2
            IMove solar = MoveRegistry.get("solar-beam");
            IMove instantFreeze = new Move("Ice Ray", Element.ICE,
                Attempt.guaranteed("Ice Ray", new Freeze(new Defender())));
            Battler p2 = battlerWithPp("Ninetales", List.of(Element.FIRE), 200, 80, 80, 120, 100, 50,
                List.of(solar), List.of(5));
            Battler c2 = battlerWithPp("Weavile", List.of(Element.ICE), 300, 80, 80, 80, 80, 130,
                List.of(scriptedMove(waitMove(), instantFreeze, lethalMove())), List.of(20));

            long freezeNoThawSeed = findSeedWhereNextDoubleAtLeast(0.20);
            String outFreeze = captureOutput(() ->
                new BattleEngine(p2, c2, new Scanner("1\n1\n"), freezeNoThawSeed).run());
            assertAll(
                () -> assertEquals(300, c2.getCurrentHp()),
                () -> assertEquals(PendingAction.NONE, p2.getPendingAction()),
                () -> assertTrue(outFreeze.contains("frozen solid"), outFreeze)
            );

            // Full paralysis interrupts Solar Beam charge on Turn 2
            IMove instantPar = new Move("Zap", Element.ELECTRIC,
                Attempt.guaranteed("Zap", new Paralysis(new Defender())));
            Battler p3 = battlerWithPp("Ninetales", List.of(Element.FIRE), 200, 80, 80, 120, 100, 50,
                List.of(solar), List.of(5));
            Battler c3 = battlerWithPp("Raichu", List.of(Element.ELECTRIC), 300, 80, 80, 80, 80, 130,
                List.of(scriptedMove(waitMove(), instantPar, lethalMove())), List.of(20));

            long fullParaSeed = findSeedWhereNextDoubleBelow(0.25);
            String outPara = captureOutput(() ->
                new BattleEngine(p3, c3, new Scanner("1\n1\n"), fullParaSeed).run());
            assertAll(
                () -> assertEquals(300, c3.getCurrentHp()),
                () -> assertEquals(PendingAction.NONE, p3.getPendingAction()),
                () -> assertTrue(outPara.contains("paralyzed and can't move!"), outPara)
            );
        }

        private static long findSeedWhereNextDoubleAtLeast(double threshold)
        {
            for (long s = 1; s < 10_000; s++)
            {
                Random r = new Random(s);
                r.nextInt(1); // Turn 1 CPU pick
                r.nextInt(1); // Turn 2 CPU pick
                if (r.nextDouble() >= threshold)
                {
                    return s;
                }
            }
            throw new IllegalStateException("No seed found");
        }

        private static long findSeedWhereNextDoubleBelow(double threshold)
        {
            for (long s = 1; s < 10_000; s++)
            {
                Random r = new Random(s);
                r.nextInt(1); // Turn 1 CPU pick
                r.nextInt(1); // Turn 2 CPU pick
                if (r.nextDouble() < threshold)
                {
                    return s;
                }
            }
            throw new IllegalStateException("No seed found");
        }
    }
}
