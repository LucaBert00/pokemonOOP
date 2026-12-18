package com.pokemon.battle;

import com.pokemon.BattleEngine;
import com.pokemon.RosterSelector;
import com.pokemon.abilities.Ability;
import com.pokemon.abilities.AbilityContext;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.data.AbilityRegistry;
import com.pokemon.data.Catalog;
import com.pokemon.data.MoveFlags;
import com.pokemon.data.MoveRegistry;
import com.pokemon.data.PokemonEntry;
import com.pokemon.data.PokemonLoader;
import com.pokemon.effects.Burn;
import com.pokemon.effects.Flinch;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.Freeze;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.OHKO;
import com.pokemon.effects.Paralysis;
import com.pokemon.effects.Poison;
import com.pokemon.effects.Sleep;
import com.pokemon.effects.StatStageChange;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Defender;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Holder-Aware Ability Hook Architecture, Core Families & CLI Display (#58)")
class HolderAwareAbilityTest {

    private static Battler dummy(String name, Element type, int hp, int atk, int def, int spAtk, int spDef, int speed, Ability ability) {
        return new Battler(
            name, List.of(type), hp, 50, atk, def, spAtk, spDef, speed,
            List.of(MoveRegistry.get("tackle")), ability);
    }

    @Nested
    @DisplayName("Mirrored Matchup Isolation (Zero State Leakage)")
    class MirroredMatchups {

        @Test
        void intimidateVsIntimidateLowersEachOpponentIndependently() {
            Battler a = dummy("Pidgeot A", Element.NORMAL, 150, 100, 80, 70, 70, 100, AbilityRegistry.get("intimidate"));
            Battler b = dummy("Pidgeot B", Element.NORMAL, 150, 100, 80, 70, 70, 90,  AbilityRegistry.get("intimidate"));
            Battle battle = new Battle(a, b, new Random(1));

            a.getAbility().onEntry(new AbilityContext(battle, a, b));
            assertEquals(0, a.getStatStage(Stat.ATTACK));
            assertEquals(-1, b.getStatStage(Stat.ATTACK));

            b.getAbility().onEntry(new AbilityContext(battle, b, a));
            assertEquals(-1, a.getStatStage(Stat.ATTACK));
            assertEquals(-1, b.getStatStage(Stat.ATTACK));
        }

        @Test
        void sturdyVsSturdyOnlyProtectsFullHpDefender() {
            Battler attacker = dummy("Onix A", Element.ROCK, 100, 300, 100, 50, 50, 80, AbilityRegistry.get("sturdy"));
            Battler defender = dummy("Onix B", Element.ROCK, 100, 100, 40,  50, 50, 60, AbilityRegistry.get("sturdy"));
            defender.takeDamage(10); // not full HP, while attacker IS full HP

            Battle battle = new Battle(attacker, defender, new Random(42));
            Move nuke = new Move("Surf", Element.WATER,
                Attempt.guaranteed("nuke", new FormulaDamage(new Exactly(200), MoveCategory.PHYSICAL)));
            nuke.execute(battle);

            assertTrue(defender.isFainted(), "Damaged Sturdy defender must NOT borrow full-HP attacker's Sturdy");
        }

        @Test
        void synchronizeVsSynchronizeDoesNotInfiniteLoop() {
            Battler a = dummy("Alakazam A", Element.PSYCHIC, 120, 60, 60, 120, 80, 110, AbilityRegistry.get("synchronize"));
            Battler b = dummy("Alakazam B", Element.PSYCHIC, 120, 60, 60, 120, 80, 100, AbilityRegistry.get("synchronize"));
            Battle battle = new Battle(a, b, new Random(7));

            new Burn(new Defender()).apply(battle);

            assertEquals(MajorStatus.BURNED, b.getMajorStatus());
            assertEquals(MajorStatus.BURNED, a.getMajorStatus());
            assertFalse(battle.isSynchronizeActive());
        }

        @Test
        void flashFireVsFlashFireLatchesOnlyHitHolder() {
            Battler a = dummy("Ninetales A", Element.FIRE, 140, 80, 80, 100, 100, 100, AbilityRegistry.get("flash-fire"));
            Battler b = dummy("Ninetales B", Element.FIRE, 140, 80, 80, 100, 100, 90,  AbilityRegistry.get("flash-fire"));
            Battle battle = new Battle(a, b, new Random(3));

            MoveRegistry.get("flamethrower").execute(battle);

            assertTrue(b.isFlashFireBoosted());
            assertFalse(a.isFlashFireBoosted());
            assertEquals(140, b.getCurrentHp());
        }
    }

    @Nested
    @DisplayName("Entry, Immunity & Absorb Hook Families")
    class EntryAndAbsorb {

        @Test
        void weatherSettersSetCanonicalWeatherOnEntry() {
            Battler opp = dummy("Target", Element.NORMAL, 150, 80, 80, 80, 80, 80, Ability.NONE);

            for (var pair : List.of(
                new Object[]{"drizzle", Weather.RAIN},
                new Object[]{"drought", Weather.SUN},
                new Object[]{"sand-stream", Weather.SANDSTORM},
                new Object[]{"snow-warning", Weather.SNOW}
            )) {
                String slug = (String) pair[0];
                Weather expected = (Weather) pair[1];
                Battler setter = dummy("Setter", Element.NORMAL, 150, 80, 80, 80, 80, 90, AbilityRegistry.get(slug));
                Battle battle = new Battle(setter, opp, new Random(1));
                setter.getAbility().onEntry(new AbilityContext(battle, setter, opp));
                assertEquals(expected, battle.getWeather(), slug + " should set " + expected);
            }
        }

        @Test
        void levitateBlocksGroundMoves() {
            Battler atk = dummy("Onix", Element.ROCK, 120, 100, 100, 50, 50, 70, Ability.NONE);
            Battler def = dummy("Weezing", Element.POISON, 120, 80, 100, 80, 70, 60, AbilityRegistry.get("levitate"));
            Battle battle = new Battle(atk, def, new Random(1));
            Move eq = new Move("Earthquake", Element.GROUND,
                Attempt.guaranteed("eq", new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL)));

            eq.execute(battle);
            assertEquals(120, def.getCurrentHp());
        }

        @Test
        void waterAndVoltAbsorbHealQuarterMaxHp() {
            Battler atk = dummy("Attacker", Element.NORMAL, 120, 100, 80, 100, 80, 80, Ability.NONE);
            Battler vaporeon = dummy("Vaporeon", Element.WATER, 200, 70, 70, 100, 90, 65, AbilityRegistry.get("water-absorb"));
            vaporeon.takeDamage(100);
            MoveRegistry.get("surf").execute(new Battle(atk, vaporeon, new Random(1)));
            assertEquals(150, vaporeon.getCurrentHp());

            Battler jolteon = dummy("Jolteon", Element.ELECTRIC, 200, 70, 70, 100, 90, 130, AbilityRegistry.get("volt-absorb"));
            jolteon.takeDamage(100);
            MoveRegistry.get("thunderbolt").execute(new Battle(atk, jolteon, new Random(1)));
            assertEquals(150, jolteon.getCurrentHp());
        }

        @Test
        void sapSipperLightningRodStormDrainMotorDriveBoostCorrespondingStat() {
            Battler atk = dummy("Attacker", Element.NORMAL, 120, 100, 80, 100, 80, 80, Ability.NONE);

            Battler sap = dummy("Bouffalant", Element.NORMAL, 150, 100, 90, 50, 90, 55, AbilityRegistry.get("sap-sipper"));
            MoveRegistry.get("vine-whip").execute(new Battle(atk, sap, new Random(1)));
            assertEquals(150, sap.getCurrentHp());
            assertEquals(1, sap.getStatStage(Stat.ATTACK));

            Battler rod = dummy("Raichu", Element.ELECTRIC, 150, 90, 60, 100, 80, 100, AbilityRegistry.get("lightning-rod"));
            MoveRegistry.get("thunderbolt").execute(new Battle(atk, rod, new Random(1)));
            assertEquals(150, rod.getCurrentHp());
            assertEquals(1, rod.getStatStage(Stat.SP_ATTACK));

            Battler drain = dummy("Gastrodon", Element.WATER, 150, 80, 70, 100, 80, 40, AbilityRegistry.get("storm-drain"));
            MoveRegistry.get("surf").execute(new Battle(atk, drain, new Random(1)));
            assertEquals(150, drain.getCurrentHp());
            assertEquals(1, drain.getStatStage(Stat.SP_ATTACK));

            Battler motor = dummy("Electivire", Element.ELECTRIC, 150, 110, 70, 95, 85, 95, AbilityRegistry.get("motor-drive"));
            MoveRegistry.get("thunderbolt").execute(new Battle(atk, motor, new Random(1)));
            assertEquals(150, motor.getCurrentHp());
            assertEquals(1, motor.getStatStage(Stat.SPEED));
        }
    }

    @Nested
    @DisplayName("Damage, Stat, Speed, Crit & Accuracy Modifiers")
    class Modifiers {

        @Test
        void weatherSpeedAbilitiesDoubleSpeedInMatchingWeatherOnly() {
            Battler chloro = dummy("Venusaur", Element.GRASS, 150, 80, 80, 100, 100, 80, AbilityRegistry.get("chlorophyll"));
            assertEquals(160, chloro.getEffectiveSpeed(Weather.SUN));
            assertEquals(80, chloro.getEffectiveSpeed(Weather.NONE));

            Battler swift = dummy("Kingdra", Element.WATER, 150, 80, 80, 100, 100, 85, AbilityRegistry.get("swift-swim"));
            assertEquals(170, swift.getEffectiveSpeed(Weather.RAIN));

            Battler sand = dummy("Excadrill", Element.GROUND, 150, 120, 60, 50, 65, 88, AbilityRegistry.get("sand-rush"));
            assertEquals(176, sand.getEffectiveSpeed(Weather.SANDSTORM));
            assertFalse(Weather.SANDSTORM.dealsChipDamage(sand));

            Battler slush = dummy("Beartic", Element.ICE, 150, 120, 80, 70, 80, 50, AbilityRegistry.get("slush-rush"));
            assertEquals(100, slush.getEffectiveSpeed(Weather.SNOW));
        }

        @Test
        void gutsHugePowerMarvelScaleModifyStatsAndGutsIgnoresBurnPenalty() {
            Battler guts = dummy("Machop", Element.FIGHTING, 150, 100, 80, 50, 50, 60, AbilityRegistry.get("guts"));
            assertEquals(100, guts.getEffectiveAttack());
            guts.applyMajorStatus(MajorStatus.BURNED);
            assertEquals(150, guts.getEffectiveAttack());
            assertTrue(guts.getAbility().ignoresBurnAttackPenalty());

            Battler huge = dummy("Azumarill", Element.WATER, 150, 50, 80, 60, 80, 50, AbilityRegistry.get("huge-power"));
            assertEquals(100, huge.getEffectiveAttack());

            Battler marvel = dummy("Milotic", Element.WATER, 150, 60, 80, 100, 125, 81, AbilityRegistry.get("marvel-scale"));
            assertEquals(80, marvel.getEffectiveDefense());
            marvel.applyMajorStatus(MajorStatus.PARALYZED);
            assertEquals(120, marvel.getEffectiveDefense());
        }

        @Test
        void pinchAbilitiesTechnicianAdaptabilityThickFatSniperModifyDamage() {
            Battler target = dummy("Snorlax", Element.NORMAL, 500, 80, 100, 80, 100, 30, Ability.NONE);

            Battler blazeUser = dummy("Charmander", Element.FIRE, 120, 80, 80, 100, 80, 80, AbilityRegistry.get("blaze"));
            Move ember = new Move("Ember", Element.FIRE,
                Attempt.guaranteed("ember", new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL)));
            Battle b1 = new Battle(blazeUser, target, new Random(10));
            ember.execute(b1);
            int fullHpDmg = (int) b1.getLastDamageDealt();

            blazeUser.takeDamage(90); // 30/120 <= 1/3
            Battle b2 = new Battle(blazeUser, target, new Random(10));
            ember.execute(b2);
            int pinchDmg = (int) b2.getLastDamageDealt();
            assertTrue(pinchDmg > fullHpDmg, "Blaze should boost Fire damage at <= 1/3 HP");

            Battler tech = dummy("Scizor", Element.BUG, 150, 100, 100, 50, 80, 65, AbilityRegistry.get("technician"));
            Battler plain = dummy("ScizorPlain", Element.BUG, 150, 100, 100, 50, 80, 65, Ability.NONE);
            Move scratch = new Move("Scratch", Element.NORMAL,
                Attempt.guaranteed("scratch", new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)));
            Battle bt = new Battle(tech, target, new Random(12));
            Battle bp = new Battle(plain, target, new Random(12));
            scratch.execute(bt);
            scratch.execute(bp);
            assertTrue(bt.getLastDamageDealt() > bp.getLastDamageDealt(), "Technician should boost <=60 BP moves");

            Battler adapt = dummy("Porygon-Z", Element.NORMAL, 150, 100, 80, 100, 80, 90, AbilityRegistry.get("adaptability"));
            Battler noAdapt = dummy("Plain", Element.NORMAL, 150, 100, 80, 100, 80, 90, Ability.NONE);
            Battle ba = new Battle(adapt, target, new Random(15));
            Battle bn = new Battle(noAdapt, target, new Random(15));
            scratch.execute(ba);
            scratch.execute(bn);
            assertTrue(ba.getLastDamageDealt() > bn.getLastDamageDealt(), "Adaptability should raise STAB to 2.0x");

            Battler thickFat = dummy("Dewgong", Element.WATER, 500, 70, 80, 70, 100, 70, AbilityRegistry.get("thick-fat"));
            Battler noThick = dummy("DewgongPlain", Element.WATER, 500, 70, 80, 70, 100, 70, Ability.NONE);
            Battle btf = new Battle(blazeUser, thickFat, new Random(10));
            Battle bnt = new Battle(blazeUser, noThick, new Random(10));
            ember.execute(btf);
            ember.execute(bnt);
            assertTrue(btf.getLastDamageDealt() < bnt.getLastDamageDealt(), "Thick Fat should halve incoming Fire damage");

            Battler sniper = dummy("Kingdra", Element.WATER, 150, 100, 80, 100, 80, 85, AbilityRegistry.get("sniper"));
            Battler normalCrit = dummy("KingdraPlain", Element.WATER, 150, 100, 80, 100, 80, 85, Ability.NONE);
            Move guaranteedCrit = new Move("Frost Breath", Element.ICE,
                Attempt.guaranteed("crit", new FormulaDamage(new Exactly(60), MoveCategory.SPECIAL, 3)));
            Battle bs = new Battle(sniper, target, new Random(20));
            Battle bnc = new Battle(normalCrit, target, new Random(20));
            guaranteedCrit.execute(bs);
            guaranteedCrit.execute(bnc);
            assertTrue(bs.getLastDamageDealt() > bnc.getLastDamageDealt(), "Sniper should boost crit multiplier to 2.25x");
        }

        @Test
        void compoundEyesBoostsMoveAccuracy() {
            Battler eyes = dummy("Butterfree", Element.BUG, 120, 50, 50, 90, 80, 70, AbilityRegistry.get("compound-eyes"));
            Battler def = dummy("Target", Element.NORMAL, 500, 50, 50, 50, 50, 50, Ability.NONE);
            Move eighty = new Move("Sleep Powder", Element.GRASS,
                new Attempt("powder", new com.pokemon.conditions.Probability<>(0.80),
                    new FormulaDamage(new Exactly(10), MoveCategory.SPECIAL)));
            // 0.80 * 1.3 = 1.04 -> always hits
            int hits = 0;
            for (int seed = 0; seed < 30; seed++) {
                Battle b = new Battle(eyes, def, new Random(seed));
                eighty.execute(b);
                if (b.isLastAttemptHit()) {
                    hits++;
                }
            }
            assertEquals(30, hits, "Compound Eyes 1.3x should make 80% accuracy never miss");
        }
    }

    @Nested
    @DisplayName("Status, Flinch & Stat-Drop Immunities")
    class Immunities {

        @Test
        void clearBodyInnerFocusOwnTempoAndStatusImmunitiesBlockCanonicalEffects() {
            Battler atk = dummy("Attacker", Element.NORMAL, 150, 100, 80, 80, 80, 80, AbilityRegistry.get("intimidate"));

            Battler metagross = dummy("Metagross", Element.STEEL, 150, 120, 120, 90, 90, 70, AbilityRegistry.get("clear-body"));
            Battle bClear = new Battle(atk, metagross, new Random(1));
            new StatStageChange(new Defender(), Stat.DEFENSE, -1).apply(bClear);
            assertEquals(0, metagross.getStatStage(Stat.DEFENSE));

            Battler lucario = dummy("Lucario", Element.FIGHTING, 150, 110, 70, 115, 70, 90, AbilityRegistry.get("inner-focus"));
            Battle bFocus = new Battle(atk, lucario, new Random(1));
            bFocus.recordAttackDamage(20, MoveCategory.PHYSICAL);
            new Flinch(new Defender()).apply(bFocus);
            assertFalse(lucario.isFlinched());
            atk.getAbility().onEntry(new AbilityContext(bFocus, atk, lucario));
            assertEquals(0, lucario.getStatStage(Stat.ATTACK));

            Battler slowbro = dummy("Slowbro", Element.WATER, 150, 75, 110, 100, 80, 30, AbilityRegistry.get("own-tempo"));
            Battle bTempo = new Battle(atk, slowbro, new Random(1));
            atk.getAbility().onEntry(new AbilityContext(bTempo, atk, slowbro));
            assertEquals(0, slowbro.getStatStage(Stat.ATTACK));

            Battler snorlax = dummy("Snorlax", Element.NORMAL, 200, 110, 65, 65, 110, 30, AbilityRegistry.get("immunity"));
            new Poison(new Defender()).apply(new Battle(atk, snorlax, new Random(1)));
            assertEquals(MajorStatus.NONE, snorlax.getMajorStatus());

            Battler ditto = dummy("Ditto", Element.NORMAL, 100, 50, 50, 50, 50, 50, AbilityRegistry.get("limber"));
            new Paralysis(new Defender()).apply(new Battle(atk, ditto, new Random(1)));
            assertEquals(MajorStatus.NONE, ditto.getMajorStatus());

            Battler hypno = dummy("Hypno", Element.PSYCHIC, 150, 70, 70, 70, 115, 67, AbilityRegistry.get("insomnia"));
            new Sleep(new Defender()).apply(new Battle(atk, hypno, new Random(1)));
            assertEquals(MajorStatus.NONE, hypno.getMajorStatus());

            Battler wailord = dummy("Wailord", Element.WATER, 200, 90, 45, 90, 45, 60, AbilityRegistry.get("water-veil"));
            new Burn(new Defender()).apply(new Battle(atk, wailord, new Random(1)));
            assertEquals(MajorStatus.NONE, wailord.getMajorStatus());

            Battler camerupt = dummy("Camerupt", Element.GROUND, 150, 100, 70, 105, 75, 40, AbilityRegistry.get("magma-armor"));
            new Freeze(new Defender()).apply(new Battle(atk, camerupt, new Random(1)));
            assertEquals(MajorStatus.NONE, camerupt.getMajorStatus());
        }
    }

    @Nested
    @DisplayName("Contact Contract (MoveFlags) & On-Contact / On-Hit / End-of-Round Hooks")
    class ContactAndEndOfRound {

        @Test
        void roughSkinTriggersOnContactMoveButNotOnNonContactMove() {
            assertTrue(MoveFlags.hasFlag("tackle", MoveFlags.MoveFlag.CONTACT));
            assertFalse(MoveFlags.hasFlag("thunderbolt", MoveFlags.MoveFlag.CONTACT));

            Battler atk = dummy("Attacker", Element.NORMAL, 160, 80, 80, 80, 80, 80, Ability.NONE);
            Battler shark = dummy("Sharpedo", Element.WATER, 300, 100, 80, 95, 80, 95, AbilityRegistry.get("rough-skin"));

            MoveRegistry.get("thunderbolt").execute(new Battle(atk, shark, new Random(1)));
            assertEquals(160, atk.getCurrentHp(), "Non-contact Thunderbolt must NOT trigger Rough Skin");

            MoveRegistry.get("tackle").execute(new Battle(atk, shark, new Random(1)));
            assertEquals(140, atk.getCurrentHp(), "Contact Tackle must deal 1/8 max HP Rough Skin recoil");
        }

        @Test
        void staticFlameBodyPoisonPointEffectSporeObeyContactContract() {
            Battler pikachu = dummy("Pikachu", Element.ELECTRIC, 500, 70, 70, 70, 70, 90, AbilityRegistry.get("static"));
            boolean paralyzed = false;
            for (int seed = 0; seed < 50 && !paralyzed; seed++) {
                Battler atk = dummy("Attacker", Element.NORMAL, 150, 60, 80, 60, 80, 80, Ability.NONE);
                MoveRegistry.get("tackle").execute(new Battle(atk, pikachu, new Random(seed)));
                paralyzed = (atk.getMajorStatus() == MajorStatus.PARALYZED);
            }
            assertTrue(paralyzed, "Static should trigger on contact move Tackle");

            Battler nonContactAtk = dummy("NonContact", Element.NORMAL, 150, 60, 80, 60, 80, 80, Ability.NONE);
            for (int seed = 0; seed < 30; seed++) {
                MoveRegistry.get("flamethrower").execute(new Battle(nonContactAtk, pikachu, new Random(seed)));
            }
            assertEquals(MajorStatus.NONE, nonContactAtk.getMajorStatus(), "Non-contact move must never trigger Static");
        }

        @Test
        void speedBoostRainDishIceBodyShedSkinPoisonHealWorkAtEndOfTurn() {
            Battler blaziken = dummy("Blaziken", Element.FIRE, 150, 120, 70, 110, 70, 80, AbilityRegistry.get("speed-boost"));
            Battler opp = dummy("Opp", Element.NORMAL, 150, 80, 80, 80, 80, 80, Ability.NONE);
            Battle b = new Battle(blaziken, opp, new Random(1));
            blaziken.getAbility().onEndOfTurn(new AbilityContext(b, blaziken, opp));
            assertEquals(1, blaziken.getStatStage(Stat.SPEED));

            Battler ludicolo = dummy("Ludicolo", Element.WATER, 160, 70, 70, 90, 100, 70, AbilityRegistry.get("rain-dish"));
            ludicolo.takeDamage(40);
            Battle rainBattle = new Battle(ludicolo, opp, new Random(1));
            rainBattle.setWeather(Weather.RAIN);
            ludicolo.getAbility().onEndOfTurn(new AbilityContext(rainBattle, ludicolo, opp));
            assertEquals(130, ludicolo.getCurrentHp());

            Battler walrein = dummy("Walrein", Element.ICE, 160, 80, 90, 95, 90, 65, AbilityRegistry.get("ice-body"));
            walrein.takeDamage(40);
            Battle snowBattle = new Battle(walrein, opp, new Random(1));
            snowBattle.setWeather(Weather.SNOW);
            walrein.getAbility().onEndOfTurn(new AbilityContext(snowBattle, walrein, opp));
            assertEquals(130, walrein.getCurrentHp());

            Battler gliscor = dummy("Gliscor", Element.GROUND, 160, 95, 125, 45, 75, 95, AbilityRegistry.get("poison-heal"));
            assertTrue(gliscor.getAbility().invertsPoisonDamage());

            boolean cured = false;
            Random seeds = new Random(42);
            for (int seed = 0; seed < 50 && !cured; seed++) {
                Battler arbok = dummy("Arbok", Element.POISON, 150, 85, 69, 65, 79, 80, AbilityRegistry.get("shed-skin"));
                arbok.applyMajorStatus(MajorStatus.PARALYZED);
                arbok.getAbility().onEndOfTurn(new AbilityContext(new Battle(arbok, opp, new Random(seeds.nextLong())), arbok, opp));
                cured = !arbok.hasMajorStatus();
            }
            assertTrue(cured, "Shed Skin should cure major status at end of turn");
        }
    }

    @Nested
    @DisplayName("15 Showcase Starter Abilities & CLI Display")
    class StartersAndCli {

        @Test
        void all15Fase6StarterAbilitiesAreActiveAndCursedBodyRemainsPassive() {
            Set<String> expectedActiveStarterSlugs = Set.of(
                "static", "blaze", "torrent", "overgrow", "sturdy",
                "guts", "intimidate", "levitate", "flash-fire", "effect-spore",
                "drizzle", "thick-fat", "stench", "synchronize"
            );
            for (String slug : expectedActiveStarterSlugs) {
                assertTrue(AbilityRegistry.isActive(slug), slug + " must be active");
                assertTrue(AbilityRegistry.get(slug).isActive(), slug + " Ability instance must be active");
            }
            assertFalse(AbilityRegistry.isActive("cursed-body"), "cursed-body must remain Passive until Fase 7+");
            assertTrue(AbilityRegistry.get("cursed-body").isPassive());
        }

        @Test
        void rosterSelectorDisplaysAbilityNames() {
            Catalog catalog = Catalog.loadFromClasspath();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            RosterSelector selector = new RosterSelector(catalog, new PrintStream(baos));

            List<PokemonEntry> picked = selector.pickPlayerTeam(new Scanner("1\n"), new Random(42), 1);
            String output = baos.toString();

            assertEquals(1, picked.size());
            assertTrue(output.contains("Static"), "RosterSelector quick-list should display Pikachu's Static ability");
            assertTrue(output.contains("Sturdy"), "RosterSelector quick-list should display Onix's Sturdy ability");
        }

        @Test
        void battleEngineHudDisplaysActiveAbilities() {
            Catalog catalog = Catalog.loadFromClasspath();
            Battler p = PokemonLoader.toBattler(catalog.findPokemonByFormSlug("pikachu").orElseThrow(), catalog);
            Battler c = PokemonLoader.toBattler(catalog.findPokemonByFormSlug("onix").orElseThrow(), catalog);

            PrintStream originalOut = System.out;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            System.setOut(new PrintStream(baos));
            try {
                // Drive enough inputs to finish battle cleanly
                StringBuilder inputs = new StringBuilder();
                for (int i = 0; i < 60; i++) {
                    inputs.append("1\n");
                }
                new BattleEngine(new Party(p), new Party(c), new Scanner(inputs.toString()), new Random(42)).run();
            } finally {
                System.setOut(originalOut);
            }
            String output = baos.toString();
            assertTrue(output.contains("Static"), "Battle HUD should display player's active Ability");
            assertTrue(output.contains("Sturdy"), "Battle HUD should display opponent's active Ability");
        }
    }
}
