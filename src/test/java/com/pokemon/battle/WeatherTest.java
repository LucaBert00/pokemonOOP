package com.pokemon.battle;

import com.pokemon.BattleEngine;
import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.conditions.HasWeather;
import com.pokemon.data.MoveRegistry;
import com.pokemon.data.PokemonLoader;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.SetWeather;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class WeatherTest
{
    private static String captureStdout(Runnable action)
    {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream capture = new PrintStream(buffer, true, StandardCharsets.UTF_8))
        {
            System.setOut(capture);
            action.run();
        }
        finally
        {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private static Battler battler(String name, Element element, int maxHp, int currentHp, int level, int speed)
    {
        return battler(name, List.of(element), maxHp, currentHp, level, speed, Ability.NONE);
    }

    private static Battler battler(
        String name,
        List<Element> elements,
        int maxHp,
        int currentHp,
        int level,
        int speed,
        Ability ability)
    {
        Battler b = new Battler(name, elements, maxHp, level, 80, 80, 80, 80, speed, List.of(), ability);
        if (currentHp < maxHp)
        {
            b.takeDamage(maxHp - currentHp);
        }
        return b;
    }

    private static IMove fixedHitMove(String name, Element element, int power, MoveCategory category, int critRate)
    {
        return new Move(name, element, battle -> new FormulaDamage(new Exactly(power), category, critRate).apply(battle));
    }

    private static IMove idleMove()
    {
        return new Move("Idle", Element.NORMAL, battle -> {});
    }

    private static IMove koMove()
    {
        return new Move("Finisher", Element.NORMAL, battle -> {
            Battler def = battle.getDefender();
            def.takeDamage(def.getCurrentHp());
        });
    }

    // ── Existing baseline contracts ──────────────────────────────────────────

    @Test
    void setWeatherStoresActiveWeatherAndPrintsExactAnnouncement()
    {
        Battle battle = new Battle(
            battler("Ninetales", Element.FIRE, 200, 200, 50, 100),
            battler("Snorlax", Element.NORMAL, 200, 200, 50, 30),
            42L
        );
        assertEquals(Weather.NONE, battle.getWeather());
        assertEquals(0, battle.getWeatherTurnsRemaining());

        String sunOutput = captureStdout(() -> new SetWeather(Weather.SUN).apply(battle));
        assertEquals(Weather.SUN, battle.getWeather());
        assertEquals(Weather.DEFAULT_DURATION, battle.getWeatherTurnsRemaining());
        assertTrue(sunOutput.contains("  The sunlight turned harsh!"),
            "Expected harsh sunlight announcement, got:\n" + sunOutput);

        String normalOutput = captureStdout(() -> new SetWeather(Weather.NONE).apply(battle));
        assertEquals(Weather.NONE, battle.getWeather());
        assertEquals(0, battle.getWeatherTurnsRemaining());
        assertTrue(normalOutput.contains("  The weather returned to normal!"),
            "Expected normal weather announcement, got:\n" + normalOutput);
    }

    @Test
    void hasWeatherMatchesOnlyTheActiveWeather()
    {
        for (Weather active : Weather.values())
        {
            Battle battle = new Battle(
                battler("Attacker", Element.NORMAL, 100, 100, 50, 50),
                battler("Defender", Element.NORMAL, 100, 100, 50, 50),
                42L
            );
            battle.setWeather(active);

            for (Weather probe : Weather.values())
            {
                boolean expected = (probe == active);
                assertEquals(expected, new HasWeather(probe).check(battle),
                    () -> "Expected HasWeather(" + probe + ") == " + expected + " when active weather is " + active);
            }
        }
    }

    @Test
    void sunnyDayRegisteredMoveSetsSunWeather()
    {
        Battle battle = new Battle(
            battler("Ninetales", Element.FIRE, 200, 200, 50, 100),
            battler("Snorlax", Element.NORMAL, 200, 200, 50, 30),
            42L
        );
        IMove sunnyDay = MoveRegistry.get("sunny-day");

        String output = captureStdout(() -> sunnyDay.execute(battle));

        assertEquals(Weather.SUN, battle.getWeather());
        assertEquals(5, battle.getWeatherTurnsRemaining());
        assertTrue(output.contains("*Sunny Day*"),
            "Expected move animation line '*Sunny Day*', got:\n" + output);
        assertTrue(output.contains("  The sunlight turned harsh!"),
            "Expected harsh sunlight announcement, got:\n" + output);
    }

    @Test
    void solarBeamFiresImmediatelyInSunAndChargesInNeutralWeatherUnderFixedSeed()
    {
        IMove solarBeam = MoveRegistry.get("solar-beam");

        Battler attacker1 = battler("Ninetales", Element.FIRE, 1000, 1000, 50, 100);
        Battler defender1 = battler("Snorlax", Element.NORMAL, 1000, 1000, 50, 30);
        Battle normalBattle = new Battle(attacker1, defender1, 42L);
        solarBeam.execute(normalBattle);
        assertEquals(0, 1000 - defender1.getCurrentHp(),
            "Solar Beam must charge on Turn 1 in neutral weather");
        assertEquals(PendingAction.Phase.CHARGE, attacker1.getPendingAction().getPhase());
        attacker1.getPendingAction().getMove().execute(normalBattle);
        int normalDamage = 1000 - defender1.getCurrentHp();

        Battler attacker2 = battler("Ninetales", Element.FIRE, 1000, 1000, 50, 100);
        Battler defender2 = battler("Snorlax", Element.NORMAL, 1000, 1000, 50, 30);
        Battle sunBattle = new Battle(attacker2, defender2, 42L);
        sunBattle.setWeather(Weather.SUN);
        solarBeam.execute(sunBattle);
        int sunDamage = 1000 - defender2.getCurrentHp();

        assertEquals(49, normalDamage);
        assertEquals(49, sunDamage);
        assertEquals(PendingAction.NONE, attacker2.getPendingAction());
    }

    @Test
    void battleEngineCarriesWeatherAcrossRoundsAndEmpowersSolarBeam()
    {
        IMove sunnyDay = MoveRegistry.get("sunny-day");
        IMove solarBeam = MoveRegistry.get("solar-beam");
        IMove idle = idleMove();

        Battler ninetales = new Battler(
            "Ninetales", List.of(Element.FIRE), 200, 50, 76, 75, 80, 100, 100,
            List.of(sunnyDay, solarBeam)
        );
        Battler snorlax = new Battler(
            "Snorlax", List.of(Element.NORMAL), 40, 50, 110, 65, 65, 80, 30,
            List.of(idle)
        );

        String scriptedMoves = "1\n2\n";
        Scanner scanner = new Scanner(
            new ByteArrayInputStream(scriptedMoves.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        );
        String output = captureStdout(() -> new BattleEngine(ninetales, snorlax, scanner, 42L).run());

        assertTrue(snorlax.isFainted(), "Sun-boosted Solar Beam in Round 2 must KO 40-HP Snorlax");
        assertTrue(output.contains("  The sunlight turned harsh!"),
            "Expected Sunny Day announcement in Round 1, got:\n" + output);
        assertTrue(output.contains("  Weather: SUN"),
            "Expected BattleEngine status to display active weather across rounds, got:\n" + output);
    }

    @Test
    void weatherMovesAreRegisteredAndAssignedToNinetales()
    {
        IMove sunnyDay = MoveRegistry.get("sunny-day");
        IMove solarBeam = MoveRegistry.get("solar-beam");
        assertNotNull(sunnyDay);
        assertNotNull(solarBeam);

        Battler ninetales = PokemonLoader.loadAll().stream()
            .filter(b -> "Ninetales".equals(b.getName()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Ninetales not found in PokemonLoader.loadAll()"));

        assertTrue(ninetales.getMoves().contains(sunnyDay),
            "Ninetales must have SunnyDay assigned in data/pokemon.json");
        assertTrue(ninetales.getMoves().contains(solarBeam),
            "Ninetales must have SolarBeam assigned in data/pokemon.json");
    }

    // ── #56: Duration, Expiry & Redundant Weather Guards ─────────────────────

    @ParameterizedTest
    @EnumSource(value = Weather.class, names = {"SUN", "RAIN", "SANDSTORM", "SNOW"})
    void activeWeatherExpiresAfterExactlyFiveRoundsWithCanonicalMessage(Weather targetWeather)
    {
        String slug = switch (targetWeather)
        {
            case SUN -> "sunny-day";
            case RAIN -> "rain-dance";
            case SANDSTORM -> "sandstorm";
            case SNOW -> "snowscape";
            default -> throw new AssertionError("Unexpected weather: " + targetWeather);
        };

        IMove setter = MoveRegistry.get(slug);
        IMove idle = idleMove();
        IMove ko = koMove();

        Battler player = new Battler(
            "Setter", List.of(Element.ROCK), 500, 50, 80, 80, 80, 80, 100,
            List.of(setter, idle, ko), List.of(10, 10, 10), Ability.NONE
        );
        Battler cpu = new Battler(
            "Target", List.of(Element.GROUND), 500, 50, 80, 80, 80, 80, 50,
            List.of(idle), List.of(10), Ability.NONE
        );

        // Turn 1: set weather; Turns 2-5: idle; Turn 6: KO after expiry
        String scripted = "1\n2\n2\n2\n2\n3\n";
        Scanner scanner = new Scanner(
            new ByteArrayInputStream(scripted.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        );

        String output = captureStdout(() -> new BattleEngine(player, cpu, scanner, 42L).run());

        assertTrue(output.contains("  " + targetWeather.announcement()),
            "Expected announcement for " + targetWeather + ", got:\n" + output);
        assertTrue(output.contains("  " + targetWeather.expiryMessage()),
            "Expected canonical expiry message after 5 rounds for " + targetWeather + ", got:\n" + output);
        int turn5Index = output.indexOf("─── Turn 5 ───");
        int turn6Index = output.indexOf("─── Turn 6 ───");
        int expiryIndex = output.indexOf(targetWeather.expiryMessage());
        assertTrue(expiryIndex > turn5Index && expiryIndex < turn6Index,
            "Weather must expire at the end of Turn 5, got:\n" + output);
    }

    @Test
    void redundantWeatherMoveFailsWithoutResettingDurationWhileDifferentWeatherOverwrites()
    {
        Battle battle = new Battle(
            battler("Ninetales", Element.FIRE, 200, 200, 50, 100),
            battler("Snorlax", Element.NORMAL, 200, 200, 50, 30),
            42L
        );

        MoveRegistry.get("sunny-day").execute(battle);
        assertEquals(Weather.SUN, battle.getWeather());
        assertEquals(5, battle.getWeatherTurnsRemaining());

        battle.tickWeather();
        battle.tickWeather();
        assertEquals(3, battle.getWeatherTurnsRemaining());

        String redundantOutput = captureStdout(() -> MoveRegistry.get("sunny-day").execute(battle));
        assertTrue(redundantOutput.contains("  But it failed!"),
            "Expected redundant Sunny Day to fail gracefully, got:\n" + redundantOutput);
        assertEquals(Weather.SUN, battle.getWeather());
        assertEquals(3, battle.getWeatherTurnsRemaining(),
            "Redundant weather move must NOT reset remaining turns");

        String overwriteOutput = captureStdout(() -> MoveRegistry.get("rain-dance").execute(battle));
        assertTrue(overwriteOutput.contains("  It started to rain!"),
            "Expected Rain Dance to overwrite Sun, got:\n" + overwriteOutput);
        assertEquals(Weather.RAIN, battle.getWeather());
        assertEquals(5, battle.getWeatherTurnsRemaining(),
            "Switching to a different weather must reset duration to 5 turns");
    }

    // ── #56: Sandstorm Chip, Immunities & Rock Sp. Defense Boost ─────────────

    @Test
    void sandstormDealsOneSixteenthChipToNonImmuneTypesAndExemptsRockGroundSteel()
    {
        IMove sandstorm = MoveRegistry.get("sandstorm");
        IMove idle = idleMove();
        IMove ko = koMove();

        Battler normalPlayer = new Battler(
            "Snorlax", List.of(Element.NORMAL), 160, 50, 80, 80, 80, 80, 90,
            List.of(sandstorm, idle, ko), List.of(10, 10, 10), Ability.NONE
        );
        Battler rockCpu = new Battler(
            "Onix", List.of(Element.ROCK, Element.GROUND), 160, 50, 80, 80, 80, 80, 50,
            List.of(idle), List.of(10), Ability.NONE
        );

        // Turn 1 sets Sandstorm (ticks 10 HP on Snorlax, 0 on Onix), Turn 2 KOs Onix
        String scripted = "1\n3\n";
        Scanner scanner = new Scanner(
            new ByteArrayInputStream(scripted.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        );
        String output = captureStdout(() -> new BattleEngine(normalPlayer, rockCpu, scanner, 42L).run());

        assertEquals(150, normalPlayer.getCurrentHp(), "Non-immune Snorlax must lose 1/16 max HP (10 HP) in Sandstorm");
        assertTrue(output.contains("Snorlax is buffeted by the sandstorm! (-10 HP)"),
            "Expected Sandstorm chip log for Snorlax, got:\n" + output);
        assertFalse(output.contains("Onix is buffeted by the sandstorm!"),
            "Rock/Ground Onix must be immune to Sandstorm chip, got:\n" + output);

        // Explicit Steel immunity check
        assertFalse(Weather.SANDSTORM.dealsChipDamage(battler("Steelix", Element.STEEL, 160, 160, 50, 50)));
        assertFalse(Weather.SANDSTORM.dealsChipDamage(battler("Golem", Element.ROCK, 160, 160, 50, 50)));
        assertFalse(Weather.SANDSTORM.dealsChipDamage(battler("Dugtrio", Element.GROUND, 160, 160, 50, 50)));
        assertTrue(Weather.SANDSTORM.dealsChipDamage(battler("Eevee", Element.NORMAL, 160, 160, 50, 50)));
    }

    @Test
    void sandstormBoostsRockSpDefenseByOnePointFiveEvenOnCriticalHit()
    {
        IMove specialHit = fixedHitMove("SpecialTest", Element.NORMAL, 100, MoveCategory.SPECIAL, 0);
        IMove physicalHit = fixedHitMove("PhysicalTest", Element.NORMAL, 100, MoveCategory.PHYSICAL, 0);
        IMove guaranteedCritSpecial = fixedHitMove("CritSpecial", Element.NORMAL, 100, MoveCategory.SPECIAL, 3);

        Battler atk1 = battler("Attacker", Element.PSYCHIC, 500, 500, 50, 100);
        Battler rockNone = battler("RockNone", Element.ROCK, 500, 500, 50, 50);
        specialHit.execute(new Battle(atk1, rockNone, 42L));
        int noneSpecialDmg = 500 - rockNone.getCurrentHp();

        Battler atk2 = battler("Attacker", Element.PSYCHIC, 500, 500, 50, 100);
        Battler rockSand = battler("RockSand", Element.ROCK, 500, 500, 50, 50);
        Battle sandBattle = new Battle(atk2, rockSand, 42L);
        sandBattle.setWeather(Weather.SANDSTORM);
        specialHit.execute(sandBattle);
        int sandSpecialDmg = 500 - rockSand.getCurrentHp();

        assertTrue(sandSpecialDmg < noneSpecialDmg,
            "Sandstorm 1.5x Rock Sp. Def must reduce special damage (" + sandSpecialDmg + " vs " + noneSpecialDmg + ")");

        // Physical damage against Rock is unaffected by Sandstorm
        Battler atk3 = battler("Attacker", Element.PSYCHIC, 500, 500, 50, 100);
        Battler rockPhysNone = battler("RockPhysNone", Element.ROCK, 500, 500, 50, 50);
        physicalHit.execute(new Battle(atk3, rockPhysNone, 42L));

        Battler atk4 = battler("Attacker", Element.PSYCHIC, 500, 500, 50, 100);
        Battler rockPhysSand = battler("RockPhysSand", Element.ROCK, 500, 500, 50, 50);
        Battle sandPhysBattle = new Battle(atk4, rockPhysSand, 42L);
        sandPhysBattle.setWeather(Weather.SANDSTORM);
        physicalHit.execute(sandPhysBattle);

        assertEquals(500 - rockPhysNone.getCurrentHp(), 500 - rockPhysSand.getCurrentHp(),
            "Sandstorm must not modify physical Defense");

        // Crit does NOT bypass Sandstorm's 1.5x Rock Sp. Def boost
        Battler atk5 = battler("Attacker", Element.PSYCHIC, 500, 500, 50, 100);
        Battler rockCritNone = battler("RockCritNone", Element.ROCK, 500, 500, 50, 50);
        guaranteedCritSpecial.execute(new Battle(atk5, rockCritNone, 42L));

        Battler atk6 = battler("Attacker", Element.PSYCHIC, 500, 500, 50, 100);
        Battler rockCritSand = battler("RockCritSand", Element.ROCK, 500, 500, 50, 50);
        Battle sandCritBattle = new Battle(atk6, rockCritSand, 42L);
        sandCritBattle.setWeather(Weather.SANDSTORM);
        guaranteedCritSpecial.execute(sandCritBattle);

        assertTrue((500 - rockCritSand.getCurrentHp()) < (500 - rockCritNone.getCurrentHp()),
            "Sandstorm 1.5x Rock Sp. Def must still apply on critical hits");
    }

    // ── #56: Gen IX Weather.SNOW (Legacy hail, No Chip, Ice Def, Blizzard) ───

    @ParameterizedTest
    @ValueSource(strings = {"hail", "snowscape"})
    void hailAndSnowscapeBothSetGenIXSnowWithNoChipDamage(String slug)
    {
        IMove setter = MoveRegistry.get(slug);
        IMove idle = idleMove();
        IMove ko = koMove();

        Battler player = new Battler(
            "Glalie", List.of(Element.NORMAL), 160, 50, 80, 80, 80, 80, 90,
            List.of(setter, ko), List.of(10, 10), Ability.NONE
        );
        Battler cpu = new Battler(
            "Snorlax", List.of(Element.NORMAL), 160, 50, 80, 80, 80, 80, 50,
            List.of(idle), List.of(10), Ability.NONE
        );

        // Verify raw move sets Weather.SNOW directly
        Battle direct = new Battle(
            battler("User", Element.ICE, 160, 160, 50, 80),
            battler("Foe", Element.NORMAL, 160, 160, 50, 50),
            42L
        );
        setter.execute(direct);
        assertEquals(Weather.SNOW, direct.getWeather());

        // Turn 1 sets Snow, Turn 2 KOs; neither non-Ice battler takes chip damage
        String scripted = "1\n2\n";
        Scanner scanner = new Scanner(
            new ByteArrayInputStream(scripted.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        );
        String output = captureStdout(() -> new BattleEngine(player, cpu, scanner, 42L).run());

        assertEquals(160, player.getCurrentHp(), "Gen IX Weather.SNOW must deal zero end-of-round chip damage");
        assertTrue(output.contains("  It started to snow!"), "Expected Snow announcement, got:\n" + output);
        assertTrue(output.contains("  Weather: SNOW"), "Expected Weather: SNOW status line, got:\n" + output);
    }

    @Test
    void snowBoostsIceDefenseByOnePointFiveForPhysicalMovesOnly()
    {
        IMove physicalHit = fixedHitMove("PhysicalTest", Element.NORMAL, 100, MoveCategory.PHYSICAL, 0);
        IMove specialHit = fixedHitMove("SpecialTest", Element.NORMAL, 100, MoveCategory.SPECIAL, 0);

        Battler atk1 = battler("Attacker", Element.NORMAL, 500, 500, 50, 100);
        Battler iceNone = battler("IceNone", Element.ICE, 500, 500, 50, 50);
        physicalHit.execute(new Battle(atk1, iceNone, 42L));

        Battler atk2 = battler("Attacker", Element.NORMAL, 500, 500, 50, 100);
        Battler iceSnow = battler("IceSnow", Element.ICE, 500, 500, 50, 50);
        Battle snowBattle = new Battle(atk2, iceSnow, 42L);
        snowBattle.setWeather(Weather.SNOW);
        physicalHit.execute(snowBattle);

        assertTrue((500 - iceSnow.getCurrentHp()) < (500 - iceNone.getCurrentHp()),
            "Snow 1.5x Ice Defense must reduce physical damage");

        // Special moves are unaffected by Snow
        Battler atk3 = battler("Attacker", Element.NORMAL, 500, 500, 50, 100);
        Battler iceSpNone = battler("IceSpNone", Element.ICE, 500, 500, 50, 50);
        specialHit.execute(new Battle(atk3, iceSpNone, 42L));

        Battler atk4 = battler("Attacker", Element.NORMAL, 500, 500, 50, 100);
        Battler iceSpSnow = battler("IceSpSnow", Element.ICE, 500, 500, 50, 50);
        Battle snowSpBattle = new Battle(atk4, iceSpSnow, 42L);
        snowSpBattle.setWeather(Weather.SNOW);
        specialHit.execute(snowSpBattle);

        assertEquals(500 - iceSpNone.getCurrentHp(), 500 - iceSpSnow.getCurrentHp(),
            "Snow must not modify Sp. Defense");
    }

    @Test
    void blizzardBypassesAccuracyAndEvasionInSnowButCanMissOutsideSnow()
    {
        IMove blizzard = MoveRegistry.get("blizzard");

        // Shared RNG: consecutive small seeds produce clustered first nextDouble() values.
        Random rng = new Random(42L);
        int snowHits = 0;
        int noneHits = 0;
        for (int i = 0; i < 40; i++)
        {
            Battler atkSnow = battler("Lapras", Element.ICE, 500, 500, 50, 80);
            Battler defSnow = battler("Snorlax", Element.NORMAL, 500, 500, 50, 50);
            atkSnow.modifyStatStage(Stat.ACCURACY, -6);
            defSnow.modifyStatStage(Stat.EVASION, 6);
            Battle snowBattle = new Battle(atkSnow, defSnow, rng);
            snowBattle.setWeather(Weather.SNOW);
            blizzard.execute(snowBattle);
            if (snowBattle.isLastAttemptHit())
            {
                snowHits++;
            }

            Battler atkNone = battler("Lapras", Element.ICE, 500, 500, 50, 80);
            Battler defNone = battler("Snorlax", Element.NORMAL, 500, 500, 50, 50);
            Battle noneBattle = new Battle(atkNone, defNone, rng);
            blizzard.execute(noneBattle);
            if (noneBattle.isLastAttemptHit())
            {
                noneHits++;
            }
        }

        assertEquals(40, snowHits, "Blizzard must bypass accuracy/evasion and hit 100% in Snow");
        assertTrue(noneHits > 0 && noneHits < 40, "Blizzard must use 70% accuracy outside Snow, got " + noneHits + "/40");
    }

    // ── #56: SUN & RAIN Damage Scaling, Thunder/Hurricane Accuracy, Solar Beam ─

    @Test
    void sunAndRainScaleFireAndWaterDamageByOnePointFiveAndZeroPointFive()
    {
        IMove fireMove = fixedHitMove("Flamethrower", Element.FIRE, 90, MoveCategory.SPECIAL, 0);
        IMove waterMove = fixedHitMove("Surf", Element.WATER, 90, MoveCategory.SPECIAL, 0);

        int fireNone = measureDamage(fireMove, Weather.NONE);
        int fireSun  = measureDamage(fireMove, Weather.SUN);
        int fireRain = measureDamage(fireMove, Weather.RAIN);

        int waterNone = measureDamage(waterMove, Weather.NONE);
        int waterRain = measureDamage(waterMove, Weather.RAIN);
        int waterSun  = measureDamage(waterMove, Weather.SUN);

        assertTrue(fireSun > fireNone && fireNone > fireRain,
            "Fire damage must satisfy SUN (" + fireSun + ") > NONE (" + fireNone + ") > RAIN (" + fireRain + ")");
        assertEquals((int) Math.floor(fireNone * 1.5), fireSun, 1);
        assertEquals((int) Math.floor(fireNone * 0.5), fireRain, 1);

        assertTrue(waterRain > waterNone && waterNone > waterSun,
            "Water damage must satisfy RAIN (" + waterRain + ") > NONE (" + waterNone + ") > SUN (" + waterSun + ")");
        assertEquals((int) Math.floor(waterNone * 1.5), waterRain, 1);
        assertEquals((int) Math.floor(waterNone * 0.5), waterSun, 1);
    }

    private static int measureDamage(IMove move, Weather weather)
    {
        Battler atk = battler("User", Element.NORMAL, 1000, 1000, 50, 100);
        Battler def = battler("Target", Element.NORMAL, 1000, 1000, 50, 50);
        Battle battle = new Battle(atk, def, 42L);
        battle.setWeather(weather);
        move.execute(battle);
        return 1000 - def.getCurrentHp();
    }

    @ParameterizedTest
    @ValueSource(strings = {"thunder", "hurricane"})
    void thunderAndHurricaneAlwaysHitInRainAndDropToFiftyPercentInSun(String slug)
    {
        IMove move = MoveRegistry.get(slug);

        int rainHits = 0;
        int noneHits = 0;
        int sunHits = 0;
        int trials = 200;
        // Shared RNG: consecutive small seeds produce clustered first nextDouble() values.
        Random rng = new Random(42L);

        for (int i = 0; i < trials; i++)
        {
            Battler atkRain = battler("User", Element.NORMAL, 500, 500, 50, 100);
            Battler defRain = battler("Target", Element.NORMAL, 500, 500, 50, 50);
            atkRain.modifyStatStage(Stat.ACCURACY, -6);
            defRain.modifyStatStage(Stat.EVASION, 6);
            Battle rainBattle = new Battle(atkRain, defRain, rng);
            rainBattle.setWeather(Weather.RAIN);
            move.execute(rainBattle);
            if (rainBattle.isLastAttemptHit())
            {
                rainHits++;
            }

            Battle noneBattle = new Battle(
                battler("User", Element.NORMAL, 500, 500, 50, 100),
                battler("Target", Element.NORMAL, 500, 500, 50, 50),
                rng
            );
            move.execute(noneBattle);
            if (noneBattle.isLastAttemptHit())
            {
                noneHits++;
            }

            Battle sunBattle = new Battle(
                battler("User", Element.NORMAL, 500, 500, 50, 100),
                battler("Target", Element.NORMAL, 500, 500, 50, 50),
                rng
            );
            sunBattle.setWeather(Weather.SUN);
            move.execute(sunBattle);
            if (sunBattle.isLastAttemptHit())
            {
                sunHits++;
            }
        }

        assertEquals(trials, rainHits, slug + " must bypass accuracy/evasion in Rain");
        assertTrue(noneHits > sunHits,
            slug + " must hit more often in NONE (" + noneHits + ") than SUN (" + sunHits + ")");
        assertTrue(sunHits >= 75 && sunHits <= 125,
            slug + " in SUN should be ~50% accuracy over 200 trials, got " + sunHits);
    }

    @Test
    void solarBeamChargesOutsideSunAndHalvesReleasePowerInNonSunNonNeutralWeathers()
    {
        IMove solarBeam = MoveRegistry.get("solar-beam");

        int sunDmg = measureDamage(solarBeam, Weather.SUN);
        int noneDmg = measureChargedSolarBeamDamage(Weather.NONE);
        int rainDmg = measureChargedSolarBeamDamage(Weather.RAIN);
        int sandDmg = measureChargedSolarBeamDamage(Weather.SANDSTORM);
        int snowDmg = measureChargedSolarBeamDamage(Weather.SNOW);

        assertEquals(49, sunDmg, "Sun must fire 120-power Solar Beam immediately");
        assertEquals(49, noneDmg, "Neutral weather release must deal full 120-power damage");
        assertEquals(25, rainDmg, "Rain must halve Solar Beam release power to 60");
        assertEquals(25, sandDmg, "Sandstorm must halve Solar Beam release power to 60");
        assertEquals(25, snowDmg, "Snow must halve Solar Beam release power to 60");
    }

    private static int measureChargedSolarBeamDamage(Weather weather)
    {
        IMove solarBeam = MoveRegistry.get("solar-beam");
        Battler atk = battler("User", Element.NORMAL, 1000, 1000, 50, 100);
        Battler def = battler("Target", Element.NORMAL, 1000, 1000, 50, 50);
        Battle battle = new Battle(atk, def, 42L);
        battle.setWeather(weather);
        solarBeam.execute(battle);
        assertEquals(0, 1000 - def.getCurrentHp(), "Turn 1 must charge in " + weather);
        assertEquals(PendingAction.Phase.CHARGE, atk.getPendingAction().getPhase());
        atk.getPendingAction().getMove().execute(battle);
        return 1000 - def.getCurrentHp();
    }

    // ── #56: Weather-Scaled Healing (Morning Sun / Synthesis / Moonlight) ────

    @ParameterizedTest
    @ValueSource(strings = {"morning-sun", "synthesis", "moonlight"})
    void weatherHealingMovesRestoreTwoThirdsInSunHalfInNoneAndQuarterInOtherWeather(String slug)
    {
        IMove healMove = MoveRegistry.get(slug);

        assertEquals(80, measureHeal(healMove, Weather.SUN),       slug + " must heal 2/3 max HP in SUN");
        assertEquals(60, measureHeal(healMove, Weather.NONE),      slug + " must heal 1/2 max HP in NONE");
        assertEquals(30, measureHeal(healMove, Weather.RAIN),      slug + " must heal 1/4 max HP in RAIN");
        assertEquals(30, measureHeal(healMove, Weather.SANDSTORM), slug + " must heal 1/4 max HP in SANDSTORM");
        assertEquals(30, measureHeal(healMove, Weather.SNOW),      slug + " must heal 1/4 max HP in SNOW");
    }

    private static int measureHeal(IMove healMove, Weather weather)
    {
        Battler user = battler("Healer", Element.NORMAL, 120, 10, 50, 80);
        Battler foe = battler("Target", Element.NORMAL, 120, 120, 50, 50);
        Battle battle = new Battle(user, foe, 42L);
        battle.setWeather(weather);
        healMove.execute(battle);
        return user.getCurrentHp() - 10;
    }

    // ── #56: Cloud Nine / Air Lock Suppression via getEffectiveWeather() ─────

    @Test
    void cloudNineSuppressesAllWeatherEffectsWhilePreservingRawWeatherAndCountdown()
    {
        Ability cloudNine = Ability.weatherSuppressing(
            "cloud-nine", "Cloud Nine", "Negates all effects of weather, but does not prevent the weather itself."
        );

        // 1. Suppresses SUN Fire boost, Solar Beam boost, and Synthesis 2/3 heal -> reverts to NONE behavior
        Battler atk = battler("Golduck", List.of(Element.NORMAL), 120, 10, 50, 100, cloudNine);
        Battler def = battler("Target", List.of(Element.NORMAL), 1000, 1000, 50, 50, Ability.NONE);
        Battle suppressedSun = new Battle(atk, def, 42L);
        suppressedSun.setWeather(Weather.SUN);

        assertEquals(Weather.SUN, suppressedSun.getWeather(), "Raw weather must remain SUN");
        assertEquals(Weather.NONE, suppressedSun.getEffectiveWeather(), "Effective weather must be NONE under Cloud Nine");
        assertFalse(new HasWeather(Weather.SUN).check(suppressedSun));
        assertTrue(HasWeather.raw(Weather.SUN).check(suppressedSun));

        MoveRegistry.get("synthesis").execute(suppressedSun);
        assertEquals(70, atk.getCurrentHp(), "Synthesis under Cloud Nine in SUN must heal 1/2 (60 HP), not 2/3");

        int beforeHp = def.getCurrentHp();
        IMove solarBeam = MoveRegistry.get("solar-beam");
        solarBeam.execute(suppressedSun);
        assertEquals(beforeHp, def.getCurrentHp(),
            "Solar Beam under Cloud Nine in SUN must charge on Turn 1 (effective weather is NONE)");
        assertEquals(PendingAction.Phase.CHARGE, atk.getPendingAction().getPhase());
        atk.getPendingAction().getMove().execute(suppressedSun);
        assertEquals(49, beforeHp - def.getCurrentHp(),
            "Cloud Nine must suppress raw SUN on release, dealing full 120-power damage");

        // 2. Suppresses Sandstorm EOT chip while still decrementing the 5-turn timer to expiry
        IMove sandstorm = MoveRegistry.get("sandstorm");
        IMove idle = idleMove();
        IMove ko = koMove();
        Battler cloudPlayer = new Battler(
            "Golduck", List.of(Element.WATER), 160, 50, 80, 80, 80, 80, 90,
            List.of(sandstorm, idle, ko), List.of(10, 10, 10), cloudNine
        );
        Battler normalCpu = new Battler(
            "Snorlax", List.of(Element.NORMAL), 160, 50, 80, 80, 80, 80, 50,
            List.of(idle), List.of(10), Ability.NONE
        );

        String scripted = "1\n2\n2\n2\n2\n3\n";
        Scanner scanner = new Scanner(
            new ByteArrayInputStream(scripted.getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        );
        String output = captureStdout(() -> new BattleEngine(cloudPlayer, normalCpu, scanner, 42L).run());

        assertEquals(160, cloudPlayer.getCurrentHp(), "Cloud Nine must prevent Sandstorm chip on holder");
        assertFalse(output.contains("buffeted by the sandstorm"), "Cloud Nine must prevent Sandstorm chip on both sides");
        assertTrue(output.contains("  The sandstorm subsided."),
            "Suppressed weather must still count down and expire after 5 turns, got:\n" + output);
    }
}
