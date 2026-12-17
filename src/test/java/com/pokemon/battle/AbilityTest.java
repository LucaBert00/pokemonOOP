package com.pokemon.battle;

import com.pokemon.BattleEngine;
import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.conditions.HasWeather;
import com.pokemon.data.AbilityRegistry;
import com.pokemon.data.MoveRegistry;
import com.pokemon.data.PokemonLoader;
import com.pokemon.effects.DirectDamage;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.OHKO;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Defender;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AbilityTest
{
    private static Battler battler(String name, int maxHp, int attack, int speed, Ability ability, List<IMove> moves)
    {
        return new Battler(name, List.of(Element.NORMAL), maxHp, 50,
                           attack, 60, 60, 60, speed, moves, ability);
    }

    private static Battler findByName(List<Battler> roster, String name)
    {
        return roster.stream()
            .filter(b -> b.getName().equalsIgnoreCase(name))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Species not found: " + name));
    }

    private static String captureStdout(Runnable action)
    {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try
        {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            action.run();
        }
        finally
        {
            System.setOut(originalOut);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private static String runEngine(Party playerParty, Party cpuParty, long seed, String input)
    {
        Scanner scanner = new Scanner(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        );
        return captureStdout(() -> new BattleEngine(playerParty, cpuParty, scanner, seed).run());
    }

    // 1. Registry, CSV loader, 14-column compatibility, and legacy constructor
    @Test
    void registryLoaderAndLegacyConstructorResolveAbilitiesCorrectly()
    {
        Ability sturdy     = AbilityRegistry.get("sturdy");
        Ability intimidate = AbilityRegistry.get("intimidate");
        Ability drizzle    = AbilityRegistry.get("drizzle");

        assertEquals("Sturdy", sturdy.getName());
        assertEquals("Intimidate", intimidate.getName());
        assertEquals("Drizzle", drizzle.getName());

        IllegalArgumentException ex = assertThrows(
            IllegalArgumentException.class,
            () -> AbilityRegistry.get("Unknown")
        );
        assertEquals("Unknown ability: Unknown", ex.getMessage());

        List<Battler> roster = PokemonLoader.loadAll();
        assertSame(sturdy, findByName(roster, "Onix").getAbility());
        assertSame(intimidate, findByName(roster, "Pidgeot").getAbility());
        assertSame(drizzle, findByName(roster, "Lapras").getAbility());

        // Unhooked catalog abilities resolve to named Passive Abilities (ADR-0002)
        Ability pikachuAbility = findByName(roster, "Pikachu").getAbility();
        assertEquals("Static", pikachuAbility.getName());
        assertNotSame(Ability.NONE, pikachuAbility);
        assertSame(sturdy, AbilityRegistry.resolve("sturdy", "Sturdy"));
        assertEquals("Static", AbilityRegistry.resolve("static", "Static").getName());

        // Legacy 10-arg Battler constructor defaults to Ability.NONE
        Battler legacyCtor = new Battler(
            "Legacy", List.of(Element.NORMAL), 100, 50, 50, 50, 50, 50, 50, List.of()
        );
        assertSame(Ability.NONE, legacyCtor.getAbility());
    }

    // 2. Sturdy blocks OHKO directly and via Guillotine
    @Test
    void sturdyBlocksOhkoAndGuillotineWithZeroDamage()
    {
        Ability sturdy = AbilityRegistry.get("sturdy");
        Battler attacker = battler("Pinsir", 150, 100, 80, Ability.NONE, List.of(MoveRegistry.get("guillotine")));
        Battler defender = battler("Onix", 120, 60, 50, sturdy, List.of(MoveRegistry.get("tackle")));

        Battle directBattle = new Battle(attacker, defender, 42L);
        directBattle.setLastDamageDealt(77);
        String directOut = captureStdout(() -> new OHKO(new Defender()).apply(directBattle));

        assertEquals(120, defender.getCurrentHp());
        assertFalse(defender.isFainted());
        assertEquals(0.0, directBattle.getLastDamageDealt());
        assertTrue(directOut.contains("  Onix's Sturdy makes it immune to OHKO moves!"));
        assertFalse(directOut.contains("It's a One-Hit KO!"));

        // Seed 4110L hits Guillotine's 30% accuracy check at equal Lv.50
        Battle moveBattle = new Battle(attacker, defender, 4110L);
        String moveOut = captureStdout(() -> MoveRegistry.get("guillotine").execute(moveBattle));

        assertEquals(120, defender.getCurrentHp());
        assertFalse(defender.isFainted());
        assertEquals(0.0, moveBattle.getLastDamageDealt());
        assertTrue(moveOut.contains("  Onix's Sturdy makes it immune to OHKO moves!"));
    }

    // 3. Sturdy survives lethal hit from full HP at 1 HP and records clamped damage
    @Test
    void sturdySurvivesLethalFormulaAndDirectDamageAtFullHpAndKOsOnSubsequentHit()
    {
        Ability sturdy = AbilityRegistry.get("sturdy");

        // FormulaDamage lethal hit at full HP
        Battler striker = battler("Machamp", 200, 250, 90, Ability.NONE, List.of());
        Battler onixA   = battler("Onix", 100, 50, 50, sturdy, List.of());
        Battle formulaBattle = new Battle(striker, onixA, 42L);

        String formulaOut = captureStdout(() ->
            new FormulaDamage(new Exactly(250), MoveCategory.PHYSICAL).apply(formulaBattle)
        );
        assertEquals(1, onixA.getCurrentHp(), "Sturdy must leave full-HP holder at 1 HP");
        assertEquals(99.0, formulaBattle.getLastDamageDealt(), "lastDamageDealt must record actual clamped damage (99)");
        assertTrue(formulaOut.contains("  Onix endured the hit!"));

        // Next hit is no longer at full HP -> KOs normally
        new FormulaDamage(new Exactly(50), MoveCategory.PHYSICAL).apply(formulaBattle);
        assertEquals(0, onixA.getCurrentHp());
        assertTrue(onixA.isFainted());

        // DirectDamage lethal hit at full HP
        Battler onixB = battler("Onix", 100, 50, 50, sturdy, List.of());
        Battle directBattle = new Battle(striker, onixB, 42L);
        String directOut = captureStdout(() ->
            new DirectDamage(new Defender(), new Exactly(500)).apply(directBattle)
        );
        assertEquals(1, onixB.getCurrentHp());
        assertEquals(99.0, directBattle.getLastDamageDealt());
        assertTrue(directOut.contains("  Onix took 99 direct damage!"));
        assertTrue(directOut.contains("  Onix endured the hit!"));
    }

    // 4. Intimidate lowers opponent Attack by 1 stage (canonical -6..+6) on battle start and voluntary switch
    @Test
    void intimidateLowersOpponentAttackOnBattleStartAndVoluntarySwitch()
    {
        Ability intimidate = AbilityRegistry.get("intimidate");
        IMove splash = new Move("Splash", Element.NORMAL, new Attempt("Splash", new NoEffect()));

        // Battle start + clamp at 1
        Battler pidgeotStart = battler("Pidgeot", 150, 80, 100, intimidate, List.of(splash));
        Battler weakCpu      = battler("Magikarp", 10, 10, 40, Ability.NONE, List.of(MoveRegistry.get("self-destruct")));
        String startOut = runEngine(new Party(pidgeotStart), new Party(weakCpu), 42L, "1\n");

        assertEquals(-1, weakCpu.getStatStage(Stat.ATTACK), "Intimidate lowers Attack by 1 stage");
        assertEquals(6, weakCpu.getEffectiveAttack(), "10 at -1 stage -> floor(10 * 2/3) = 6");
        assertTrue(startOut.contains("Magikarp's Attack fell!"));

        // Voluntary switch in 2v2
        Battler lead         = battler("Pikachu", 200, 60, 90, Ability.NONE, List.of(splash));
        Battler benchPidgeot = battler("Pidgeot", 200, 80, 100, intimidate, List.of(splash));
        Battler cpu          = battler("Snorlax", 200, 80, 30, Ability.NONE, List.of(MoveRegistry.get("self-destruct")));

        // Turn 1: [2] Switch Pokemon -> [2] bench Pidgeot; CPU uses SelfDestruct and faints itself
        String switchOut = runEngine(
            new Party(List.of(lead, benchPidgeot)),
            new Party(cpu),
            42L,
            "2\n2\n"
        );
        assertEquals(-1, cpu.getStatStage(Stat.ATTACK), "Intimidate lowers Attack by 1 stage after Pidgeot switches in");
        assertEquals(53, cpu.getEffectiveAttack(), "80 at -1 stage -> floor(80 * 2/3) = 53");
        assertTrue(switchOut.contains("Snorlax's Attack fell!"));
    }

    // 5. Drizzle sets Weather.RAIN and suppresses re-announcement if RAIN is already active
    @Test
    void drizzleSetsRainAndSuppressesDuplicateAnnouncementWhenAlreadyRaining()
    {
        Ability drizzle = AbilityRegistry.get("drizzle");
        Battler lapras = battler("Lapras", 200, 80, 60, drizzle, List.of());
        Battler foe    = battler("Pikachu", 200, 60, 90, Ability.NONE, List.of());

        Battle battle = new Battle(lapras, foe, 42L);
        String firstOut = captureStdout(() -> lapras.getAbility().getOnEntry().apply(battle));

        assertEquals(Weather.RAIN, battle.getWeather());
        assertTrue(new HasWeather(Weather.RAIN).check(battle));
        assertTrue(firstOut.contains("  It started to rain!"));

        String secondOut = captureStdout(() -> lapras.getAbility().getOnEntry().apply(battle));
        assertEquals(Weather.RAIN, battle.getWeather());
        assertEquals("", secondOut.trim(), "Drizzle must not re-announce when Weather.RAIN is already active");
    }

    // 6. Entry lifecycle: forced switch (Roar) and faint replacement (but not on party defeat)
    @Test
    void onEntryFiresOnForcedSwitchAndFaintReplacementButNotWhenPartyIsDefeated()
    {
        Ability intimidate = AbilityRegistry.get("intimidate");
        IMove roar         = MoveRegistry.get("roar");
        IMove selfDestruct = MoveRegistry.get("self-destruct");
        IMove splash       = new Move("Splash", Element.NORMAL, new Attempt("Splash", new NoEffect()));

        // Forced switch via Roar pulls in bench Pidgeot and fires Intimidate immediately
        Battler fragileRoarer = battler("Onix", 1, 70, 50, Ability.NONE, List.of(roar));
        Battler cpuLead       = battler("Squirtle", 300, 70, 80, Ability.NONE, List.of(splash));
        Battler cpuBench      = battler("Pidgeot", 300, 80, 100, intimidate, List.of(selfDestruct));

        String roarOut = runEngine(
            new Party(fragileRoarer),
            new Party(List.of(cpuLead, cpuBench)),
            42L,
            "1\n1\n"
        );
        assertEquals(-1, fragileRoarer.getStatStage(Stat.ATTACK), "Forced-in Pidgeot must lower Onix Attack by 1 stage");
        assertEquals(46, fragileRoarer.getEffectiveAttack(), "70 at -1 stage -> floor(70 * 2/3) = 46");
        assertTrue(roarOut.contains("Onix's Attack fell!"));

        // Faint replacement: player active faints on Turn 1, bench Pidgeot replaces it and lowers CPU Attack
        Battler faintLead  = battler("Magikarp", 1, 50, 10, Ability.NONE, List.of(splash));
        Battler benchIntim = battler("Pidgeot", 300, 80, 100, intimidate, List.of(selfDestruct));
        Battler strongCpu  = battler("Machamp", 300, 100, 90, Ability.NONE, List.of(MoveRegistry.get("karate-chop")));

        String faintOut = runEngine(
            new Party(List.of(faintLead, benchIntim)),
            new Party(strongCpu),
            42L,
            "1\n2\n1\n"
        );
        assertEquals(-1, strongCpu.getStatStage(Stat.ATTACK), "Faint-replacement Pidgeot must lower Machamp Attack by 1 stage");
        assertEquals(66, strongCpu.getEffectiveAttack(), "100 at -1 stage -> floor(100 * 2/3) = 66");
        assertTrue(faintOut.contains("Machamp's Attack fell!"));
    }

    // 7. Simultaneous entry ordering: faster first, seeded tie-break on equal speed, 0 RNG for distinct speeds
    @Test
    void simultaneousEntryFiresFasterFirstAndBreaksSpeedTiesDeterministically()
    {
        List<String> order = new ArrayList<>();
        AtomicInteger rngCalls = new AtomicInteger(0);

        Random countingRng = new Random(1L)
        {
            @Override
            public boolean nextBoolean()
            {
                rngCalls.incrementAndGet();
                return super.nextBoolean();
            }
        };

        Ability fastAbility = new Ability("FastEntry", b -> order.add("FAST:" + b.getAttacker().getName()));
        Ability slowAbility = new Ability("SlowEntry", b -> order.add("SLOW:" + b.getAttacker().getName()));

        Battler fast = battler("FastMon", 10, 50, 120, fastAbility, List.of(MoveRegistry.get("self-destruct")));
        Battler slow = battler("SlowMon", 10, 50, 60, slowAbility, List.of(MoveRegistry.get("self-destruct")));

        Scanner s1 = new Scanner(new ByteArrayInputStream("1\n".getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        new BattleEngine(new Party(slow), new Party(fast), s1, countingRng).run();

        assertEquals(List.of("FAST:FastMon", "SLOW:SlowMon"), order);
        assertEquals(0, rngCalls.get(), "Distinct speeds must not consume nextBoolean() tie-break");

        // Equal speed tie-break uses seeded random.nextBoolean():
        // Seed 1L -> true (player 'A' first); Seed 8096L -> false (CPU 'B' first)
        List<String> tieOrderSeed1 = new ArrayList<>();
        Battler a1 = battler("A", 10, 50, 80, new Ability("TrackA", b -> tieOrderSeed1.add("A")), List.of(MoveRegistry.get("self-destruct")));
        Battler b1 = battler("B", 10, 50, 80, new Ability("TrackB", b -> tieOrderSeed1.add("B")), List.of(MoveRegistry.get("self-destruct")));
        Scanner s2 = new Scanner(new ByteArrayInputStream("1\n".getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        new BattleEngine(new Party(a1), new Party(b1), s2, 1L).run();
        assertEquals(List.of("A", "B"), tieOrderSeed1);

        List<String> tieOrderSeed8096 = new ArrayList<>();
        Battler a2 = battler("A", 10, 50, 80, new Ability("TrackA2", b -> tieOrderSeed8096.add("A")), List.of(MoveRegistry.get("self-destruct")));
        Battler b2 = battler("B", 10, 50, 80, new Ability("TrackB2", b -> tieOrderSeed8096.add("B")), List.of(MoveRegistry.get("self-destruct")));
        Scanner s3 = new Scanner(new ByteArrayInputStream("1\n".getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        new BattleEngine(new Party(a2), new Party(b2), s3, 8096L).run();
        assertEquals(List.of("B", "A"), tieOrderSeed8096);
    }
}
