package com.pokemon.data;

import com.pokemon.api.IMove;
import com.pokemon.battle.Battle;
import com.pokemon.battle.PendingAction;
import com.pokemon.battle.InvulnerabilityState;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.MajorStatus;
import com.pokemon.battle.Party;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.effects.MoveCategory;
import com.pokemon.moves.Move;
import com.pokemon.moves.WithApplicability;
import com.pokemon.moves.WithPrecondition;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Hybrid DSL Move Compiler (ADR-0003)")
class MoveCompilerTest
{
    private static Battler battler(String name, Element type, int maxHp, int level,
                                   int atk, int def, int spAtk, int spDef, int speed)
    {
        return new Battler(
            name, List.of(type), maxHp, level, atk, def, spAtk, spDef, speed, List.of()
        );
    }

    private static MoveEntry entry(
        int id, String slug, String displayName, Element element, MoveCategory damageClass,
        Integer power, Integer accuracy, int pp, int priority, String target,
        MoveMeta meta, List<StatChange> statChanges)
    {
        return new MoveEntry(
            id, slug, displayName, element, damageClass,
            power, accuracy, pp, priority, target, meta, statChanges
        );
    }

    private static String captureExecution(IMove move, Battle battle)
    {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try
        {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            move.execute(battle);
        }
        finally
        {
            System.setOut(originalOut);
        }
        return buffer.toString();
    }

    @Test
    @DisplayName("All 38 Fase 4 moves and 4 weather setters resolve as CURATED with precedence over generic compilation")
    void curatedMovesTakePrecedenceAndPreserveAuthenticPp()
    {
        Catalog catalog = Catalog.loadFromClasspath();
        assertTrue(catalog.getMoves().size() >= 800,
            "Bundled moves.json should contain the full main-series move catalog, got " + catalog.getMoves().size());

        for (String curatedKey : MoveRegistry.curatedKeys())
        {
            MoveEntry moveEntry = catalog.findMove(curatedKey).orElseThrow(
                () -> new AssertionError("Curated move missing from moves.json: " + curatedKey));
            CompiledMove compiled = MoveRegistry.getCompiled(moveEntry.slug());
            assertEquals(CompilationStatus.CURATED, compiled.status(), moveEntry.slug());
            assertEquals(moveEntry.slug(), compiled.slug());
            assertEquals(moveEntry.displayName(), compiled.displayName());
            assertEquals(moveEntry.pp(), compiled.pp());
            assertSame(MoveRegistry.get(moveEntry.slug()), compiled.move());
            assertTrue(compiled.isPlayable());
        }

        // Even if a catalog entry looks like a plain move, curated override wins
        MoveEntry overriddenTackle = entry(
            33, "tackle", "Tackle", Element.NORMAL, MoveCategory.PHYSICAL,
            999, 100, 35, 0, "selected-pokemon",
            new MoveMeta("damage", "none", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        MoveCompiler compiler = new MoveCompiler(MoveRegistry.curatedOverrides());
        CompiledMove tackleResult = compiler.compile(overriddenTackle);
        assertEquals(CompilationStatus.CURATED, tackleResult.status());
        assertSame(MoveRegistry.get("tackle"), tackleResult.move());

        // Weather setters (rain-dance, sandstorm, hail, snowscape) compile as CURATED
        Map<String, Weather> expectedWeather = Map.of(
            "rain-dance", Weather.RAIN,
            "sandstorm", Weather.SANDSTORM,
            "hail", Weather.SNOW,
            "snowscape", Weather.SNOW
        );
        for (Map.Entry<String, Weather> weatherCase : expectedWeather.entrySet())
        {
            CompiledMove weatherMove = MoveRegistry.getCompiled(weatherCase.getKey());
            assertEquals(CompilationStatus.CURATED, weatherMove.status());
            Battle battle = new Battle(
                battler("Caster", Element.NORMAL, 120, 50, 80, 80, 80, 80, 80),
                battler("Target", Element.NORMAL, 120, 50, 80, 80, 80, 80, 80),
                42L
            );
            weatherMove.move().execute(battle);
            assertEquals(weatherCase.getValue(), battle.getWeather(), weatherCase.getKey());
        }
    }

    @Test
    @DisplayName("Compiles single-hit physical/special damage, priority, and null-accuracy moves")
    void compilesSingleHitDamageAndNullAccuracyMoves()
    {
        MoveCompiler compiler = new MoveCompiler(MoveRegistry.curatedOverrides());

        // Aerial Ace: physical 60 power, null accuracy (always hits)
        MoveEntry aerialAce = entry(
            332, "aerial-ace", "Aerial Ace", Element.FLYING, MoveCategory.PHYSICAL,
            60, null, 20, 0, "selected-pokemon",
            new MoveMeta("damage", "none", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledAerialAce = compiler.compile(aerialAce);
        assertEquals(CompilationStatus.COMPILED, compiledAerialAce.status());
        assertEquals(20, compiledAerialAce.pp());
        assertInstanceOf(Move.class, compiledAerialAce.move());

        Battler atk = battler("Pidgeot", Element.FLYING, 150, 50, 100, 80, 70, 70, 110);
        Battler def = battler("Machop", Element.FIGHTING, 150, 50, 80, 60, 50, 50, 50);
        Battle battle = new Battle(atk, def, 42L);
        compiledAerialAce.move().execute(battle);
        assertTrue(def.getCurrentHp() < 150, "Super-effective Aerial Ace must deal damage");

        // Aqua Jet: physical 40 power, priority +1
        MoveEntry aquaJet = entry(
            453, "aqua-jet", "Aqua Jet", Element.WATER, MoveCategory.PHYSICAL,
            40, 100, 20, 1, "selected-pokemon",
            new MoveMeta("damage", "none", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledAquaJet = compiler.compile(aquaJet);
        assertEquals(CompilationStatus.COMPILED, compiledAquaJet.status());
        assertEquals(1, compiledAquaJet.move().priority());
    }

    @Test
    @DisplayName("Compiles fixed multi-hit and 2..5 weighted multi-hit moves using Combo")
    void compilesMultiHitDamageMoves()
    {
        MoveCompiler compiler = new MoveCompiler(MoveRegistry.curatedOverrides());

        // Double Kick: 30 power, 2..2 fixed hits
        MoveEntry doubleKick = entry(
            24, "double-kick", "Double Kick", Element.FIGHTING, MoveCategory.PHYSICAL,
            30, 100, 30, 0, "selected-pokemon",
            new MoveMeta("damage", "none", 0, 2, 2, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledDoubleKick = compiler.compile(doubleKick);
        assertEquals(CompilationStatus.COMPILED, compiledDoubleKick.status());

        Battler atk = battler("Nidoran", Element.POISON, 120, 50, 80, 70, 60, 60, 70);
        Battler def = battler("Snorlax", Element.NORMAL, 250, 50, 80, 80, 80, 80, 40);
        String out = captureExecution(compiledDoubleKick.move(), new Battle(atk, def, 42L));
        assertTrue(out.contains("It hit 2 times!"), "Fixed 2-hit move must hit 2 times: " + out);

        // Bullet Seed: 25 power, 2..5 weighted hits
        MoveEntry bulletSeed = entry(
            331, "bullet-seed", "Bullet Seed", Element.GRASS, MoveCategory.PHYSICAL,
            25, 100, 30, 0, "selected-pokemon",
            new MoveMeta("damage", "none", 0, 2, 5, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledBulletSeed = compiler.compile(bulletSeed);
        assertEquals(CompilationStatus.COMPILED, compiledBulletSeed.status());

        Battler bulbasaur = battler("Bulbasaur", Element.GRASS, 120, 50, 80, 70, 80, 80, 60);
        Battler target = battler("Target", Element.NORMAL, 300, 50, 80, 80, 80, 80, 40);
        String multiOut = captureExecution(compiledBulletSeed.move(), new Battle(bulbasaur, target, 42L));
        assertTrue(multiOut.matches("(?s).*It hit [2-5] times!.*"), "2-5 Combo must hit 2..5 times: " + multiOut);
    }

    @Test
    @DisplayName("Compiles negative-drain recoil moves and positive-drain damage+heal moves")
    void compilesRecoilAndDrainMoves()
    {
        MoveCompiler compiler = new MoveCompiler(MoveRegistry.curatedOverrides());

        // Double-Edge: 120 power, drain -33 (recoil)
        MoveEntry doubleEdge = entry(
            38, "double-edge", "Double-Edge", Element.NORMAL, MoveCategory.PHYSICAL,
            120, 100, 15, 0, "selected-pokemon",
            new MoveMeta("damage", "none", 0, null, null, -33, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledDoubleEdge = compiler.compile(doubleEdge);
        assertEquals(CompilationStatus.COMPILED, compiledDoubleEdge.status());

        Battler atk = battler("Tauros", Element.NORMAL, 180, 50, 110, 95, 60, 70, 110);
        Battler def = battler("Target", Element.NORMAL, 250, 50, 80, 80, 80, 80, 50);
        Battle recoilBattle = new Battle(atk, def, 42L);
        compiledDoubleEdge.move().execute(recoilBattle);
        assertTrue(def.getCurrentHp() < 250, "Target must take Double-Edge damage");
        assertTrue(atk.getCurrentHp() < 180, "Attacker must take recoil damage");

        // Giga Drain: 75 power, category damage+heal, drain +50
        MoveEntry gigaDrain = entry(
            202, "giga-drain", "Giga Drain", Element.GRASS, MoveCategory.SPECIAL,
            75, 100, 10, 0, "selected-pokemon",
            new MoveMeta("damage+heal", "none", 0, null, null, 50, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledGigaDrain = compiler.compile(gigaDrain);
        assertEquals(CompilationStatus.COMPILED, compiledGigaDrain.status());

        Battler healer = battler("Venusaur", Element.GRASS, 160, 50, 80, 80, 110, 100, 80);
        healer.takeDamage(80);
        Battler waterTarget = battler("Blastoise", Element.WATER, 200, 50, 80, 90, 80, 90, 70);
        compiledGigaDrain.move().execute(new Battle(healer, waterTarget, 42L));
        assertTrue(healer.getCurrentHp() > 80, "Giga Drain must restore attacker HP");
    }

    @Test
    @DisplayName("Compiles major-status ailment moves with WithApplicability outside WithPrecondition")
    void compilesAilmentMovesWithInferredTypeImmunitiesOutsidePrecondition()
    {
        MoveCompiler compiler = new MoveCompiler(MoveRegistry.curatedOverrides());

        // Poison Powder: POISON ailment, 75% accuracy -> Poison & Steel immune outside status precondition
        MoveEntry poisonPowder = entry(
            77, "poison-powder", "Poison Powder", Element.POISON, MoveCategory.STATUS,
            null, 75, 35, 0, "selected-pokemon",
            new MoveMeta("ailment", "poison", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledPoisonPowder = compiler.compile(poisonPowder);
        assertEquals(CompilationStatus.COMPILED, compiledPoisonPowder.status());
        assertInstanceOf(WithApplicability.class, compiledPoisonPowder.move());
        assertInstanceOf(WithPrecondition.class, ((WithApplicability) compiledPoisonPowder.move()).getWrapped());

        // Steel-type already burned: outer WithApplicability must fail first ("doesn't affect")
        Battler user = battler("Bulbasaur", Element.GRASS, 120, 50, 70, 70, 80, 80, 70);
        Battler steelBurned = battler("Steelix", Element.STEEL, 150, 50, 90, 150, 60, 70, 40);
        steelBurned.applyMajorStatus(MajorStatus.BURNED);
        String immuneOut = captureExecution(compiledPoisonPowder.move(), new Battle(user, steelBurned, 42L));
        assertTrue(immuneOut.contains("It doesn't affect Steelix!"), immuneOut);
        assertEquals(MajorStatus.BURNED, steelBurned.getMajorStatus());

        // Normal-type already burned: inner WithPrecondition must fail ("already affected")
        Battler normalBurned = battler("Snorlax", Element.NORMAL, 200, 50, 100, 80, 70, 90, 40);
        normalBurned.applyMajorStatus(MajorStatus.BURNED);
        String statusOut = captureExecution(compiledPoisonPowder.move(), new Battle(user, normalBurned, 42L));
        assertTrue(statusOut.contains("Target is already affected by a major status."), statusOut);

        // Glare: NORMAL-type paralysis -> Electric immune, Ground NOT immune
        MoveEntry glare = entry(
            137, "glare", "Glare", Element.NORMAL, MoveCategory.STATUS,
            null, 100, 30, 0, "selected-pokemon",
            new MoveMeta("ailment", "paralysis", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledGlare = compiler.compile(glare);
        assertEquals(CompilationStatus.COMPILED, compiledGlare.status());

        Battler groundTarget = battler("Onix", Element.GROUND, 120, 50, 60, 140, 40, 50, 60);
        compiledGlare.move().execute(new Battle(user, groundTarget, 42L));
        assertEquals(MajorStatus.PARALYZED, groundTarget.getMajorStatus());

        Battler electricTarget = battler("Pikachu", Element.ELECTRIC, 100, 50, 60, 50, 60, 60, 95);
        compiledGlare.move().execute(new Battle(user, electricTarget, 42L));
        assertEquals(MajorStatus.NONE, electricTarget.getMajorStatus());

        // Sleep Powder: SLEEP ailment -> no inferred type immunity (WithPrecondition outer)
        MoveEntry sleepPowder = entry(
            79, "sleep-powder", "Sleep Powder", Element.GRASS, MoveCategory.STATUS,
            null, 100, 15, 0, "selected-pokemon",
            new MoveMeta("ailment", "sleep", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledSleepPowder = compiler.compile(sleepPowder);
        assertEquals(CompilationStatus.COMPILED, compiledSleepPowder.status());
        assertInstanceOf(WithPrecondition.class, compiledSleepPowder.move());
    }

    @Test
    @DisplayName("Compiles heal, damage+ailment, ohko, force-switch, and Attack-only stat moves")
    void compilesHealDamageAilmentOhkoForceSwitchAndAttackStatMoves()
    {
        MoveCompiler compiler = new MoveCompiler(MoveRegistry.curatedOverrides());

        // 1. Heal (Roost: 50% max HP)
        MoveEntry roost = entry(
            355, "roost", "Roost", Element.FLYING, MoveCategory.STATUS,
            null, null, 5, 0, "user",
            new MoveMeta("heal", "none", 0, null, null, 0, 50, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledRoost = compiler.compile(roost);
        assertEquals(CompilationStatus.COMPILED, compiledRoost.status());
        Battler bird = battler("Pidgeot", Element.FLYING, 160, 50, 90, 80, 80, 80, 100);
        bird.takeDamage(100);
        compiledRoost.move().execute(new Battle(bird, battler("Foe", Element.NORMAL, 100, 50, 70, 70, 70, 70, 70), 42L));
        assertEquals(140, bird.getCurrentHp());

        // 2. damage+ailment with ailmentChance == 0 (Nuzzle: 20 power, 100% paralysis on hit)
        MoveEntry nuzzle = entry(
            609, "nuzzle", "Nuzzle", Element.ELECTRIC, MoveCategory.PHYSICAL,
            20, 100, 20, 0, "selected-pokemon",
            new MoveMeta("damage+ailment", "paralysis", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledNuzzle = compiler.compile(nuzzle);
        assertEquals(CompilationStatus.COMPILED, compiledNuzzle.status());
        Battler pikachu = battler("Pikachu", Element.ELECTRIC, 100, 50, 70, 50, 60, 60, 95);
        Battler foe = battler("Squirtle", Element.WATER, 140, 50, 60, 70, 60, 70, 50);
        compiledNuzzle.move().execute(new Battle(pikachu, foe, 42L));
        assertEquals(MajorStatus.PARALYZED, foe.getMajorStatus());

        // 3. OHKO (Horn Drill)
        MoveEntry hornDrill = entry(
            32, "horn-drill", "Horn Drill", Element.NORMAL, MoveCategory.PHYSICAL,
            null, 30, 5, 0, "selected-pokemon",
            new MoveMeta("ohko", "none", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledHornDrill = compiler.compile(hornDrill);
        assertEquals(CompilationStatus.COMPILED, compiledHornDrill.status());
        assertInstanceOf(WithPrecondition.class, compiledHornDrill.move());
        Battler lowLevel = battler("Low", Element.NORMAL, 100, 40, 80, 80, 80, 80, 80);
        Battler highLevel = battler("High", Element.NORMAL, 100, 50, 80, 80, 80, 80, 80);
        compiledHornDrill.move().execute(new Battle(lowLevel, highLevel, 42L));
        assertFalse(highLevel.isFainted(), "OHKO must fail when attacker level < defender level");

        // 4. Damaging force-switch (Dragon Tail: 60 power, priority -6)
        MoveEntry dragonTail = entry(
            525, "dragon-tail", "Dragon Tail", Element.DRAGON, MoveCategory.PHYSICAL,
            60, 100, 10, -6, "selected-pokemon",
            new MoveMeta("force-switch", "none", 0, null, null, 0, 0, 0, 0, 0),
            List.of()
        );
        CompiledMove compiledDragonTail = compiler.compile(dragonTail);
        assertEquals(CompilationStatus.COMPILED, compiledDragonTail.status());
        assertEquals(-6, compiledDragonTail.move().priority());
        Battler dragon = battler("Dragonite", Element.DRAGON, 160, 50, 110, 90, 90, 90, 80);
        Battler activeDef = battler("Lead", Element.NORMAL, 200, 50, 70, 70, 70, 70, 60);
        Battler benchDef = battler("Bench", Element.NORMAL, 200, 50, 70, 70, 70, 70, 60);
        Battle switchBattle = new Battle(new Party(dragon), new Party(List.of(activeDef, benchDef)), 42L);
        compiledDragonTail.move().execute(switchBattle);
        assertTrue(activeDef.getCurrentHp() < 200, "Dragon Tail must deal damage before forcing switch");
        assertSame(benchDef, switchBattle.getDefender(), "Dragon Tail must force bench Pokémon in");

        // 5. Attack-only net-good-stats (Howl: +1 Attack stage) & damage+raise (Power-Up Punch: +1 Attack stage)
        MoveEntry howl = entry(
            336, "howl", "Howl", Element.NORMAL, MoveCategory.STATUS,
            null, null, 40, 0, "user",
            new MoveMeta("net-good-stats", "none", 0, null, null, 0, 0, 0, 0, 0),
            List.of(new StatChange("attack", 1))
        );
        CompiledMove compiledHowl = compiler.compile(howl);
        assertEquals(CompilationStatus.COMPILED, compiledHowl.status());
        Battler wolf = battler("Arcanine", Element.FIRE, 150, 50, 100, 80, 90, 80, 95);
        compiledHowl.move().execute(new Battle(wolf, foe, 42L));
        assertEquals(1, wolf.getStatStage(Stat.ATTACK));
        assertEquals(150, wolf.getEffectiveAttack());

        MoveEntry powerUpPunch = entry(
            612, "power-up-punch", "Power-Up Punch", Element.FIGHTING, MoveCategory.PHYSICAL,
            40, 100, 20, 0, "selected-pokemon",
            new MoveMeta("damage+raise", "none", 0, null, null, 0, 0, 0, 0, 0),
            List.of(new StatChange("attack", 1))
        );
        CompiledMove compiledPup = compiler.compile(powerUpPunch);
        assertEquals(CompilationStatus.COMPILED, compiledPup.status());
        compiledPup.move().execute(new Battle(wolf, foe, 42L));
        assertEquals(2, wolf.getStatStage(Stat.ATTACK));
        assertEquals(200, wolf.getEffectiveAttack());
    }

    @Test
    @DisplayName("Unsupported exotic moves fall back cleanly to inert DSL Move without crashes or nulls")
    void unsupportedExoticMovesCompileToInertDslMove()
    {
        MoveCompiler compiler = new MoveCompiler(MoveRegistry.curatedOverrides());

        List<MoveEntry> unsupportedCases = List.of(
            // 1. meta == null (newer Gen IX row)
            entry(901, "tera-starstorm", "Tera Starstorm", Element.NORMAL, MoveCategory.SPECIAL,
                120, 100, 5, 0, "selected-pokemon", null, List.of()),
            // 2. variable power (power == null)
            entry(67, "low-kick", "Low Kick", Element.FIGHTING, MoveCategory.PHYSICAL,
                null, 100, 20, 0, "selected-pokemon",
                new MoveMeta("damage", "none", 0, null, null, 0, 0, 0, 0, 0), List.of()),
            // 3. volatile ailment (confusion)
            entry(109, "confuse-ray", "Confuse Ray", Element.GHOST, MoveCategory.STATUS,
                null, 100, 10, 0, "selected-pokemon",
                new MoveMeta("ailment", "confusion", 0, null, null, 0, 0, 0, 0, 0), List.of()),
            // 4. swagger category (confusion + opponent Attack raise)
            entry(207, "swagger", "Swagger", Element.NORMAL, MoveCategory.STATUS,
                null, 85, 15, 0, "selected-pokemon",
                new MoveMeta("swagger", "confusion", 0, null, null, 0, 0, 0, 0, 0),
                List.of(new StatChange("attack", 2))),
            // 5. field-effect category (Spikes)
            entry(191, "spikes", "Spikes", Element.GROUND, MoveCategory.STATUS,
                null, null, 20, 0, "opponents-field",
                new MoveMeta("field-effect", "none", 0, null, null, 0, 0, 0, 0, 0), List.of()),
            // 6. whole-field-effect category (Trick Room)
            entry(433, "trick-room", "Trick Room", Element.PSYCHIC, MoveCategory.STATUS,
                null, null, 5, -7, "entire-field",
                new MoveMeta("whole-field-effect", "none", 0, null, null, 0, 0, 0, 0, 0), List.of()),
            // 7. uncurated unique (transform)
            entry(144, "transform", "Transform", Element.NORMAL, MoveCategory.STATUS,
                null, null, 10, 0, "selected-pokemon",
                new MoveMeta("unique", "none", 0, null, null, 0, 0, 0, 0, 0), List.of())
        );

        for (MoveEntry exotic : unsupportedCases)
        {
            CompiledMove result = assertDoesNotThrow(() -> compiler.compile(exotic));
            assertNotNull(result);
            assertNotNull(result.move());
            assertEquals(CompilationStatus.UNSUPPORTED, result.status(), exotic.slug());
            assertFalse(result.isPlayable(), exotic.slug());
            assertEquals(exotic.pp(), result.pp(), exotic.slug());

            Battler atk = battler("Ditto", Element.NORMAL, 100, 50, 60, 60, 60, 60, 60);
            Battler def = battler("Target", Element.NORMAL, 100, 50, 60, 60, 60, 60, 60);
            Battle battle = new Battle(atk, def, 42L);
            String out = captureExecution(result.move(), battle);

            assertEquals(100, def.getCurrentHp(), "Unsupported move must deal 0 damage: " + exotic.slug());
            assertEquals(100, atk.getCurrentHp(), "Unsupported move must not alter attacker HP: " + exotic.slug());
            assertEquals(MajorStatus.NONE, def.getMajorStatus(), exotic.slug());
            assertTrue(out.contains("*" + exotic.displayName() + "*"), out);
        }
    }

    @Test
    @DisplayName("MoveRegistry.loadCatalog compiles mixed JSON snapshots end-to-end")
    void loadCatalogCompilesMixedJsonSnapshot()
    {
        String movesJson = """
            {
              "schemaVersion": 1,
              "source": "pokeapi-v2",
              "syncedAt": "2026-12-10T00:00:00Z",
              "moves": [
                {
                  "id": 33,
                  "slug": "tackle",
                  "displayName": "Tackle",
                  "element": "NORMAL",
                  "damageClass": "PHYSICAL",
                  "power": 40,
                  "accuracy": 100,
                  "pp": 35,
                  "priority": 0,
                  "target": "selected-pokemon",
                  "meta": {
                    "category": "damage",
                    "ailment": "none",
                    "ailmentChance": 0,
                    "minHits": null,
                    "maxHits": null,
                    "drain": 0,
                    "healing": 0,
                    "critRate": 0,
                    "flinchChance": 0,
                    "statChance": 0
                  },
                  "statChanges": []
                },
                {
                  "id": 202,
                  "slug": "giga-drain",
                  "displayName": "Giga Drain",
                  "element": "GRASS",
                  "damageClass": "SPECIAL",
                  "power": 75,
                  "accuracy": 100,
                  "pp": 10,
                  "priority": 0,
                  "target": "selected-pokemon",
                  "meta": {
                    "category": "damage+heal",
                    "ailment": "none",
                    "ailmentChance": 0,
                    "minHits": null,
                    "maxHits": null,
                    "drain": 50,
                    "healing": 0,
                    "critRate": 0,
                    "flinchChance": 0,
                    "statChance": 0
                  },
                  "statChanges": []
                },
                {
                  "id": 144,
                  "slug": "transform",
                  "displayName": "Transform",
                  "element": "NORMAL",
                  "damageClass": "STATUS",
                  "power": null,
                  "accuracy": null,
                  "pp": 10,
                  "priority": 0,
                  "target": "selected-pokemon",
                  "meta": {
                    "category": "unique",
                    "ailment": "none",
                    "ailmentChance": 0,
                    "minHits": null,
                    "maxHits": null,
                    "drain": 0,
                    "healing": 0,
                    "critRate": 0,
                    "flinchChance": 0,
                    "statChance": 0
                  },
                  "statChanges": []
                }
              ]
            }
            """;

        Map<String, CompiledMove> loaded = MoveRegistry.loadCatalog(new StringReader(movesJson));
        assertEquals(3, loaded.size());
        assertEquals(CompilationStatus.CURATED, loaded.get("tackle").status());
        assertEquals(CompilationStatus.COMPILED, loaded.get("giga-drain").status());
        assertEquals(CompilationStatus.UNSUPPORTED, loaded.get("transform").status());
    }

    // ── Fase 6 (#60): Category Normalization, 7-Stat, Crits, Flinch, Recoil & Multi-Turn ──

    @Test
    @DisplayName("Hyphenated and plus-sign combined categories compile identically from moves.json")
    void compilesHyphenatedCatalogCategories()
    {
        CompiledMove nuzzle = MoveRegistry.getCompiled("nuzzle");
        assertEquals(CompilationStatus.COMPILED, nuzzle.status());

        CompiledMove gigaDrain = MoveRegistry.getCompiled("giga-drain");
        assertEquals(CompilationStatus.COMPILED, gigaDrain.status());

        CompiledMove crunch = MoveRegistry.getCompiled("crunch");
        assertEquals(CompilationStatus.COMPILED, crunch.status());

        CompiledMove powerUpPunch = MoveRegistry.getCompiled("power-up-punch");
        assertEquals(CompilationStatus.COMPILED, powerUpPunch.status());

        CompiledMove howl = MoveRegistry.getCompiled("howl");
        assertEquals(CompilationStatus.COMPILED, howl.status());
    }

    @Test
    @DisplayName("7-stat net-good-stats, damage-raise, and damage-lower compile across all 7 stats")
    void compilesAllSevenStatStageMoves()
    {
        // Multi-stat self boost: Dragon Dance (+1 ATK, +1 SPE)
        CompiledMove dragonDance = MoveRegistry.getCompiled("dragon-dance");
        assertEquals(CompilationStatus.COMPILED, dragonDance.status());

        Battler atk = new Battler("Dragonite", List.of(Element.DRAGON), 200, 50, 130, 100, 100, 100, 80, List.of(dragonDance.move()));
        Battler def = new Battler("Snorlax", List.of(Element.NORMAL), 250, 50, 110, 80, 65, 110, 30, List.of());
        dragonDance.move().execute(new Battle(atk, def, 1L));
        assertEquals(1, atk.getStatStage(Stat.ATTACK));
        assertEquals(1, atk.getStatStage(Stat.SPEED));

        // Multi-stat self boost: Calm Mind (+1 SPA, +1 SPD)
        CompiledMove calmMind = MoveRegistry.getCompiled("calm-mind");
        assertEquals(CompilationStatus.COMPILED, calmMind.status());
        calmMind.move().execute(new Battle(atk, def, 2L));
        assertEquals(1, atk.getStatStage(Stat.SP_ATTACK));
        assertEquals(1, atk.getStatStage(Stat.SP_DEFENSE));

        // Evasion & Accuracy moves: Double Team (+1 EVA) & Sand Attack (-1 ACC)
        CompiledMove doubleTeam = MoveRegistry.getCompiled("double-team");
        CompiledMove sandAttack = MoveRegistry.getCompiled("sand-attack");
        assertEquals(CompilationStatus.COMPILED, doubleTeam.status());
        assertEquals(CompilationStatus.COMPILED, sandAttack.status());
        doubleTeam.move().execute(new Battle(atk, def, 3L));
        assertEquals(1, atk.getStatStage(Stat.EVASION));
        sandAttack.move().execute(new Battle(atk, def, 4L));
        assertEquals(-1, def.getStatStage(Stat.ACCURACY));

        // damage-raise with negative self drops: Close Combat (-1 DEF, -1 SPD on attacker)
        CompiledMove closeCombat = MoveRegistry.getCompiled("close-combat");
        assertEquals(CompilationStatus.COMPILED, closeCombat.status());
        Battler lucario = new Battler("Lucario", List.of(Element.FIGHTING), 200, 50, 110, 80, 115, 80, 90, List.of(closeCombat.move()));
        Battler tank    = new Battler("Blissey", List.of(Element.NORMAL), 400, 50, 20, 60, 75, 135, 55, List.of());
        closeCombat.move().execute(new Battle(lucario, tank, 5L));
        assertTrue(tank.getCurrentHp() < 400);
        assertEquals(-1, lucario.getStatStage(Stat.DEFENSE));
        assertEquals(-1, lucario.getStatStage(Stat.SP_DEFENSE));

        // damage-lower 100% Speed drop: Icy Wind (-1 SPE on defender)
        CompiledMove icyWind = MoveRegistry.getCompiled("icy-wind");
        assertEquals(CompilationStatus.COMPILED, icyWind.status());
        Battler glalie = new Battler("Glalie", List.of(Element.ICE), 200, 50, 80, 80, 100, 80, 80, List.of(icyWind.move()));
        Battler target = new Battler("Snorlax", List.of(Element.NORMAL), 300, 50, 100, 80, 60, 80, 50, List.of());
        icyWind.move().execute(new Battle(glalie, target, 1L));
        assertTrue(target.getCurrentHp() < 300);
        assertEquals(-1, target.getStatStage(Stat.SPEED));
    }

    @Test
    @DisplayName("High-crit moves compile with critRate > 0 and land guaranteed crits at stage 3")
    void compilesHighCritMoves()
    {
        CompiledMove slash = MoveRegistry.getCompiled("slash");
        assertEquals(CompilationStatus.COMPILED, slash.status());

        CompiledMove frostBreath = MoveRegistry.getCompiled("frost-breath");
        assertEquals(CompilationStatus.COMPILED, frostBreath.status());

        // Synthetic stage-3 crit guarantees critical hit cleanly via MoveCompiler
        MoveCompiler compiler = new MoveCompiler(Map.of());
        MoveEntry guaranteedCrit = new MoveEntry(
            9991, "storm-test", "Storm Test", Element.FIGHTING, MoveCategory.PHYSICAL,
            60, 100, 10, 0, "selected-pokemon",
            new MoveMeta("damage", "none", 0, null, null, 0, 0, 3, 0, 0),
            List.of()
        );
        CompiledMove compiled = compiler.compile(guaranteedCrit);
        assertEquals(CompilationStatus.COMPILED, compiled.status());

        Battler atk = new Battler("Throh", List.of(Element.FIGHTING), 200, 50, 100, 85, 40, 85, 45, List.of(compiled.move()));
        Battler def = new Battler("Snorlax", List.of(Element.NORMAL), 300, 50, 100, 80, 60, 80, 30, List.of());
        Battle battle = new Battle(atk, def, 10L);
        compiled.move().execute(battle);
        assertTrue(battle.isLastHitWasCritical(), "Compiled critRate >= 3 move must land a critical hit");
    }

    @Test
    @DisplayName("Flinch moves compile with flinchChance > 0 and set defender flinch state")
    void compilesFlinchMoves()
    {
        CompiledMove airSlash = MoveRegistry.getCompiled("air-slash");
        assertEquals(CompilationStatus.COMPILED, airSlash.status());

        CompiledMove ironHead = MoveRegistry.getCompiled("iron-head");
        assertEquals(CompilationStatus.COMPILED, ironHead.status());

        MoveCompiler compiler = new MoveCompiler(Map.of());
        MoveEntry guaranteedFlinch = new MoveEntry(
            9992, "fake-flinch", "Fake Flinch", Element.NORMAL, MoveCategory.PHYSICAL,
            40, 100, 10, 0, "selected-pokemon",
            new MoveMeta("damage", "none", 0, null, null, 0, 0, 0, 100, 0),
            List.of()
        );
        CompiledMove compiled = compiler.compile(guaranteedFlinch);
        assertEquals(CompilationStatus.COMPILED, compiled.status());

        Battler atk = new Battler("Ambipom", List.of(Element.NORMAL), 200, 50, 100, 66, 60, 66, 115, List.of(compiled.move()));
        Battler def = new Battler("Snorlax", List.of(Element.NORMAL), 300, 50, 110, 65, 65, 110, 30, List.of());
        Battle battle = new Battle(atk, def, 12L);
        compiled.move().execute(battle);
        assertTrue(def.isFlinched(), "100% flinch compiled move must set defender flinched");
    }

    @Test
    @DisplayName("Compiled recoil moves use RecoilDamage and preserve clean lastDamageDealt attribution")
    void compilesRecoilMovesPreservingLastDamageDealt()
    {
        CompiledMove doubleEdge = MoveRegistry.getCompiled("double-edge");
        assertEquals(CompilationStatus.COMPILED, doubleEdge.status());

        CompiledMove flareBlitz = MoveRegistry.getCompiled("flare-blitz");
        assertEquals(CompilationStatus.COMPILED, flareBlitz.status());

        Battler atk = new Battler("Tauros", List.of(Element.NORMAL), 300, 50, 110, 95, 40, 70, 110, List.of(doubleEdge.move()));
        Battler def = new Battler("Snorlax", List.of(Element.NORMAL), 400, 50, 110, 80, 65, 110, 30, List.of());
        Battle battle = new Battle(atk, def, 42L);

        doubleEdge.move().execute(battle);
        int dealt = 400 - def.getCurrentHp();
        int recoil = 300 - atk.getCurrentHp();
        assertTrue(dealt > 0);
        assertTrue(recoil > 0);
        assertEquals(dealt, battle.getLastDamageDealt(),
            "Compiled recoil move must preserve hit damage in battle.lastDamageDealt");
        assertEquals(MoveCategory.PHYSICAL, battle.getLastDamageCategory());
    }

    @Test
    @DisplayName("Compiled Recharge, Charge, Solar Blade, and Semi-Invulnerable moves use PendingAction queue")
    void compilesSupportedMultiTurnMovesOntoPendingActionQueue()
    {
        // Recharge: Blast Burn
        CompiledMove blastBurn = MoveRegistry.getCompiled("blast-burn");
        assertEquals(CompilationStatus.COMPILED, blastBurn.status());
        Battler charizard = new Battler("Charizard", List.of(Element.FIRE), 250, 50, 84, 78, 120, 85, 100, List.of(blastBurn.move()));
        Battler tank = new Battler("Snorlax", List.of(Element.NORMAL), 500, 50, 110, 65, 65, 110, 30, List.of());
        blastBurn.move().execute(new Battle(charizard, tank, 1L));
        assertTrue(tank.getCurrentHp() < 500);
        assertEquals(PendingAction.Phase.RECHARGE, charizard.getPendingAction().getPhase());

        // Charge with Turn-1 boost: Skull Bash (+1 DEF + CHARGE)
        CompiledMove skullBash = MoveRegistry.getCompiled("skull-bash");
        assertEquals(CompilationStatus.COMPILED, skullBash.status());
        Battler blastoise = new Battler("Blastoise", List.of(Element.WATER), 250, 50, 100, 100, 85, 105, 78, List.of(skullBash.move()));
        Battler foe = new Battler("Snorlax", List.of(Element.NORMAL), 500, 50, 110, 65, 65, 110, 30, List.of());
        Battle bashBattle = new Battle(blastoise, foe, 2L);
        skullBash.move().execute(bashBattle);
        assertEquals(1, blastoise.getStatStage(Stat.DEFENSE));
        assertEquals(500, foe.getCurrentHp(), "Turn 1 of Skull Bash charges without hitting");
        assertEquals(PendingAction.Phase.CHARGE, blastoise.getPendingAction().getPhase());
        IMove release = blastoise.getPendingAction().getMove();
        blastoise.clearPendingAction();
        release.execute(bashBattle);
        assertTrue(foe.getCurrentHp() < 500, "Turn 2 release of Skull Bash deals damage");

        // Solar Blade: charges in clear weather, fires immediately in SUN
        CompiledMove solarBlade = MoveRegistry.getCompiled("solar-blade");
        assertEquals(CompilationStatus.COMPILED, solarBlade.status());
        Battler lurantis = new Battler("Lurantis", List.of(Element.GRASS), 250, 50, 115, 90, 80, 90, 45, List.of(solarBlade.move()));
        Battler foe2 = new Battler("Snorlax", List.of(Element.NORMAL), 500, 50, 110, 65, 65, 110, 30, List.of());
        Battle clearBattle = new Battle(lurantis, foe2, 3L);
        solarBlade.move().execute(clearBattle);
        assertEquals(PendingAction.Phase.CHARGE, lurantis.getPendingAction().getPhase());
        lurantis.clearPendingAction();
        clearBattle.setWeather(Weather.SUN);
        solarBlade.move().execute(clearBattle);
        assertTrue(foe2.getCurrentHp() < 500, "Solar Blade fires immediately in SUN");
        assertFalse(lurantis.hasPendingAction());

        // Semi-invulnerable: Bounce (AIRBORNE) & Phantom Force (VANISHED)
        CompiledMove bounce = MoveRegistry.getCompiled("bounce");
        CompiledMove phantomForce = MoveRegistry.getCompiled("phantom-force");
        assertEquals(CompilationStatus.COMPILED, bounce.status());
        assertEquals(CompilationStatus.COMPILED, phantomForce.status());

        Battler gyarados = new Battler("Gyarados", List.of(Element.WATER, Element.FLYING), 250, 50, 125, 79, 60, 100, 81, List.of(bounce.move()));
        bounce.move().execute(new Battle(gyarados, foe2, 4L));
        assertEquals(PendingAction.Phase.SEMI_INVULNERABLE, gyarados.getPendingAction().getPhase());
        assertEquals(InvulnerabilityState.AIRBORNE, gyarados.getInvulnerabilityState());

        Battler dragapult = new Battler("Dragapult", List.of(Element.DRAGON, Element.GHOST), 250, 50, 120, 75, 100, 75, 142, List.of(phantomForce.move()));
        phantomForce.move().execute(new Battle(dragapult, foe2, 5L));
        assertEquals(PendingAction.Phase.SEMI_INVULNERABLE, dragapult.getPendingAction().getPhase());
        assertEquals(InvulnerabilityState.VANISHED, dragapult.getInvulnerabilityState());

        // Exotic multi-turn move stays UNSUPPORTED
        assertEquals(CompilationStatus.UNSUPPORTED, MoveRegistry.getCompiled("sky-drop").status());
    }

}
