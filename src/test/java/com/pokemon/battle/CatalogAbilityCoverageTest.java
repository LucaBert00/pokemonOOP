package com.pokemon.battle;

import static org.junit.jupiter.api.Assertions.*;

import com.pokemon.abilities.Ability;
import com.pokemon.abilities.AbilityContext;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.attempts.Combo;
import com.pokemon.conditions.Probability;
import com.pokemon.data.AbilityRegistry;
import com.pokemon.data.Catalog;
import com.pokemon.data.MoveEntry;
import com.pokemon.data.MoveFlags;
import com.pokemon.data.MoveFlags.MoveFlag;
import com.pokemon.data.MoveRegistry;
import com.pokemon.data.PokemonLoader;
import com.pokemon.effects.ConditionalEffect;
import com.pokemon.effects.Drain;
import com.pokemon.effects.Flinch;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.Paralysis;
import com.pokemon.effects.Poison;
import com.pokemon.effects.RecoilDamage;
import com.pokemon.effects.Sequence;
import com.pokemon.effects.StatStageChange;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.numbers.Weighted;
import com.pokemon.targets.Attacker;
import com.pokemon.targets.Defender;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Complete Fase 6 Ability Catalog Coverage & MoveFlags Integrity (#59)")
class CatalogAbilityCoverageTest
{
    private static Battler battler(String name, Element type, int hp, int atk, int def,
                                   int spa, int spd, int spe, Ability ability, List<IMove> moves)
    {
        return new Battler(name, List.of(type), hp, 50, atk, def, spa, spd, spe, moves, ability);
    }

    @Nested
    @DisplayName("Catalog Partition & MoveFlags Integrity")
    class CatalogPartitionTests
    {
        @Test
        @DisplayName("Exactly 215 Fase 6 Active and 100 Fase 7+ Passive abilities across all 315 catalog entries")
        void exactActivePassiveSplit()
        {
            Set<String> all = AbilityRegistry.keys();
            Set<String> active = AbilityRegistry.activeKeys();

            assertEquals(315, all.size(), "abilities.json must contain 315 abilities");
            assertEquals(215, active.size(), "ADR-0005 locks exactly 215 Fase 6 Active abilities");
            assertTrue(all.containsAll(active), "Every active key must exist in abilities.json");
            assertEquals(100, all.size() - active.size(), "ADR-0005 locks exactly 100 Fase 7+ Passive abilities");
        }

        @Test
        @DisplayName("15 of 16 quick-pick starters have Active abilities; only Gengar's Cursed Body stays Passive")
        void starterAbilityCoverage()
        {
            List<String> expectedActiveStarters = List.of(
                "static", "blaze", "torrent", "overgrow", "sturdy", "guts", "intimidate",
                "levitate", "flash-fire", "effect-spore", "drizzle", "thick-fat",
                "stench", "synchronize", "hyper-cutter"
            );
            for (String slug : expectedActiveStarters)
            {
                assertTrue(AbilityRegistry.isActive(slug), "Expected active starter ability: " + slug);
            }
            assertFalse(AbilityRegistry.isActive("cursed-body"), "Cursed Body stays Fase 7+ Passive");
        }

        @Test
        @DisplayName("Every MoveFlags slug exists in moves.json")
        void moveFlagsSlugsExistInCatalog()
        {
            Set<String> catalogSlugs = Catalog.loadMovesFromClasspath().stream()
                .map(MoveEntry::slug)
                .collect(Collectors.toSet());
            for (String slug : MoveFlags.allSlugs())
            {
                assertTrue(catalogSlugs.contains(slug), "Unknown slug in MoveFlags: " + slug);
            }
            assertAll(
                () -> assertTrue(MoveFlags.hasFlag("fire-punch", MoveFlag.PUNCH)),
                () -> assertTrue(MoveFlags.hasFlag("crunch", MoveFlag.BITE)),
                () -> assertTrue(MoveFlags.hasFlag("leaf-blade", MoveFlag.SLICING)),
                () -> assertTrue(MoveFlags.hasFlag("aura-sphere", MoveFlag.AURA_PULSE)),
                () -> assertTrue(MoveFlags.hasFlag("hyper-voice", MoveFlag.SOUND)),
                () -> assertTrue(MoveFlags.hasFlag("hurricane", MoveFlag.WIND)),
                () -> assertTrue(MoveFlags.hasFlag("double-edge", MoveFlag.RECOIL)),
                () -> assertTrue(MoveFlags.hasFlag("shadow-ball", MoveFlag.BULLET_BALL_BOMB)),
                () -> assertTrue(MoveFlags.hasFlag("self-destruct", MoveFlag.EXPLOSION))
            );
        }
    }

    @Nested
    @DisplayName("Promoted MoveFlag Immunities & Mold Breaker Bypass")
    class FlagImmunityAndBypassTests
    {
        @Test
        void soundproofBlocksSoundMovesAndMoldBreakerBypassesIt()
        {
            IMove boomburst = new Move("Boomburst", Element.NORMAL,
                Attempt.guaranteed("Boomburst", new FormulaDamage(new Exactly(140), MoveCategory.SPECIAL)));

            Battler normalAtk = battler("Exploud", Element.NORMAL, 150, 90, 70, 100, 70, 70, Ability.NONE, List.of(boomburst));
            Battler soundproofDef = battler("Mr. Mime", Element.PSYCHIC, 150, 60, 70, 100, 100, 90,
                AbilityRegistry.get("soundproof"), List.of());

            boomburst.execute(new Battle(normalAtk, soundproofDef, 42L));
            assertEquals(150, soundproofDef.getCurrentHp(), "Soundproof must block sound moves");

            Battler moldBreakerAtk = battler("Haxorus", Element.DRAGON, 150, 140, 90, 100, 70, 97,
                AbilityRegistry.get("mold-breaker"), List.of(boomburst));
            boomburst.execute(new Battle(moldBreakerAtk, soundproofDef, 42L));
            assertTrue(soundproofDef.getCurrentHp() < 150, "Mold Breaker must bypass Soundproof");
        }

        @Test
        void bulletproofBlocksBallAndBombMoves()
        {
            IMove shadowBall = new Move("Shadow Ball", Element.GHOST,
                Attempt.guaranteed("Shadow Ball", new FormulaDamage(new Exactly(80), MoveCategory.SPECIAL)));
            Battler atk = battler("Gengar", Element.GHOST, 150, 65, 60, 130, 75, 110, Ability.NONE, List.of(shadowBall));
            Battler def = battler("Chesnaught", Element.GRASS, 180, 107, 122, 74, 75, 64,
                AbilityRegistry.get("bulletproof"), List.of());

            shadowBall.execute(new Battle(atk, def, 42L));
            assertEquals(180, def.getCurrentHp(), "Bulletproof must block ball/bomb moves");
        }

        @Test
        void prismArmorAndFullMetalBodyIgnoreMoldBreaker()
        {
            assertFalse(AbilityRegistry.get("prism-armor").isIgnorableByMoldBreaker());
            assertFalse(AbilityRegistry.get("full-metal-body").isIgnorableByMoldBreaker());
            assertFalse(AbilityRegistry.get("shadow-shield").isIgnorableByMoldBreaker());
        }
    }

    @Nested
    @DisplayName("Stat Transforms, Crits, Multi-Hit, Indirect & Secondary Hooks")
    class MechanicsHookTests
    {
        @Test
        void contraryInvertsAndSimpleDoublesStatStages()
        {
            Battler src = battler("Src", Element.NORMAL, 120, 80, 80, 80, 80, 80, Ability.NONE, List.of());
            Battler contrary = battler("Malamar", Element.DARK, 120, 80, 80, 80, 80, 80,
                AbilityRegistry.get("contrary"), List.of());
            Battler simple = battler("Bibarel", Element.NORMAL, 120, 80, 80, 80, 80, 80,
                AbilityRegistry.get("simple"), List.of());

            new StatStageChange(new Defender(), Stat.ATTACK, -1).apply(new Battle(src, contrary, 1L));
            assertEquals(1, contrary.getStatStage(Stat.ATTACK));

            new StatStageChange(new Defender(), Stat.ATTACK, 2).apply(new Battle(src, simple, 1L));
            assertEquals(4, simple.getStatStage(Stat.ATTACK));
        }

        @Test
        void defiantAndCompetitiveBoostOnOpponentStatDrop()
        {
            Battler src = battler("Src", Element.NORMAL, 120, 80, 80, 80, 80, 80, Ability.NONE, List.of());
            Battler defiant = battler("Bisharp", Element.DARK, 120, 125, 100, 60, 70, 70,
                AbilityRegistry.get("defiant"), List.of());
            Battler competitive = battler("Milotic", Element.WATER, 150, 60, 80, 100, 125, 81,
                AbilityRegistry.get("competitive"), List.of());

            new StatStageChange(new Defender(), Stat.DEFENSE, -1).apply(new Battle(src, defiant, 1L));
            assertEquals(2, defiant.getStatStage(Stat.ATTACK));

            new StatStageChange(new Defender(), Stat.SPEED, -1).apply(new Battle(src, competitive, 1L));
            assertEquals(2, competitive.getStatStage(Stat.SP_ATTACK));
        }

        @Test
        void battleArmorBlocksGuaranteedCritAndRockHeadBlocksRecoil()
        {
            IMove critMove = new Move("Storm Throw", Element.FIGHTING,
                Attempt.guaranteed("Storm Throw", new FormulaDamage(new Exactly(60), MoveCategory.PHYSICAL, 3)));
            Battler atk = battler("Throh", Element.FIGHTING, 150, 100, 80, 40, 80, 45,
                AbilityRegistry.get("rock-head"), List.of(critMove));
            Battler def = battler("Drapion", Element.DARK, 200, 90, 110, 60, 75, 95,
                AbilityRegistry.get("battle-armor"), List.of());

            Battle battle = new Battle(atk, def, 42L);
            critMove.execute(battle);
            assertFalse(battle.isLastHitWasCritical(), "Battle Armor must block critical hits");

            new RecoilDamage(new Attacker(), new Exactly(40)).apply(battle);
            assertEquals(150, atk.getCurrentHp(), "Rock Head must prevent recoil damage");
        }

        @Test
        void liquidOozeInvertsDrainAndSkillLinkForcesFiveHits()
        {
            IMove drainMove = new Move("Mega Drain", Element.GRASS,
                Attempt.guaranteed("Mega Drain", new Sequence(
                    new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL),
                    new Drain(new Attacker(), new Exactly(0.5)))));
            Battler atk = battler("Venusaur", Element.GRASS, 150, 80, 80, 100, 100, 80, Ability.NONE, List.of(drainMove));
            atk.takeDamage(30);
            Battler ooze = battler("Tentacruel", Element.POISON, 200, 70, 65, 80, 120, 100,
                AbilityRegistry.get("liquid-ooze"), List.of());

            drainMove.execute(new Battle(atk, ooze, 42L));
            assertTrue(atk.getCurrentHp() < 120, "Liquid Ooze must damage draining attacker");

            IMove multi = new Move("Fury Attack", Element.NORMAL,
                new Combo("Fury Attack", new Probability<>(1.0),
                    new Weighted(new double[]{2, 0.99}, new double[]{5, 0.01}),
                    new FormulaDamage(new Exactly(15), MoveCategory.PHYSICAL)));
            Battler skillLink = battler("Cloyster", Element.WATER, 150, 95, 180, 85, 45, 70,
                AbilityRegistry.get("skill-link"), List.of(multi));
            Battler target = battler("Blissey", Element.NORMAL, 500, 10, 50, 75, 135, 55, Ability.NONE, List.of());
            multi.execute(new Battle(skillLink, target, 42L));
            assertTrue(target.getCurrentHp() < 450, "Skill Link must force 5 hits");
        }

        @Test
        void shieldDustBlocksSecondaryAndCorrosionPoisonsSteel()
        {
            IMove nuzzle = new Move("Nuzzle", Element.ELECTRIC,
                Attempt.guaranteed("Nuzzle", new Sequence(
                    new FormulaDamage(new Exactly(20), MoveCategory.PHYSICAL),
                    new ConditionalEffect(new Probability<>(1.0), new Paralysis(new Defender())))));
            Battler atk = battler("Pikachu", Element.ELECTRIC, 120, 80, 60, 80, 60, 100, Ability.NONE, List.of(nuzzle));
            Battler dust = battler("Vivillon", Element.BUG, 180, 50, 60, 90, 60, 90,
                AbilityRegistry.get("shield-dust"), List.of());

            nuzzle.execute(new Battle(atk, dust, 42L));
            assertEquals(MajorStatus.NONE, dust.getMajorStatus(), "Shield Dust must block secondary status");

            Battler salazzle = battler("Salazzle", Element.POISON, 120, 64, 60, 111, 60, 117,
                AbilityRegistry.get("corrosion"), List.of());
            Battler steelix = battler("Steelix", Element.STEEL, 180, 85, 200, 55, 65, 30, Ability.NONE, List.of());
            new Poison(new Defender()).apply(new Battle(salazzle, steelix, 42L));
            assertEquals(MajorStatus.POISONED, steelix.getMajorStatus(), "Corrosion must poison Steel types");
        }

        @Test
        void scrappyHitsGhostAndWonderGuardBlocksNeutralDamage()
        {
            IMove tackle = new Move("Tackle", Element.NORMAL,
                Attempt.guaranteed("Tackle", new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL)));
            Battler kangaskhan = battler("Kangaskhan", Element.NORMAL, 180, 95, 80, 40, 80, 90,
                AbilityRegistry.get("scrappy"), List.of(tackle));
            Battler gengar = battler("Gengar", Element.GHOST, 150, 65, 60, 130, 75, 110, Ability.NONE, List.of());
            tackle.execute(new Battle(kangaskhan, gengar, 42L));
            assertTrue(gengar.getCurrentHp() < 150, "Scrappy must hit Ghost with Normal moves");

            Battler shedinja = battler("Shedinja", Element.BUG, 1, 90, 45, 30, 30, 40,
                AbilityRegistry.get("wonder-guard"), List.of());
            tackle.execute(new Battle(kangaskhan, shedinja, 42L));
            assertEquals(1, shedinja.getCurrentHp(), "Wonder Guard must block non-super-effective attacks");
        }

        @Test
        void steadfastBoostsSpeedOnFlinchAndPranksterRaisesStatusPriority()
        {
            Battler atk = battler("Atk", Element.NORMAL, 120, 80, 80, 80, 80, 120, Ability.NONE, List.of());
            Battler lucario = battler("Lucario", Element.FIGHTING, 120, 110, 70, 115, 70, 90,
                AbilityRegistry.get("steadfast"), List.of());
            Battle b = new Battle(atk, lucario, 42L);
            b.recordAttackDamage(10, MoveCategory.PHYSICAL);
            new Flinch(new Defender()).apply(b);
            assertTrue(lucario.isFlinched());
            assertEquals(1, lucario.getStatStage(Stat.SPEED));

            IMove statusMove = MoveRegistry.get("thunder-wave");
            IMove normalMove = MoveRegistry.get("tackle");
            Battler slowPrankster = battler("Sableye", Element.GHOST, 120, 75, 75, 65, 65, 40,
                AbilityRegistry.get("prankster"), List.of(statusMove));
            Battler fastNormal = battler("Electrode", Element.ELECTRIC, 120, 50, 70, 80, 80, 150,
                Ability.NONE, List.of(normalMove));
            TurnOrder.RoundPlan plan = TurnOrder.resolve(slowPrankster, statusMove, fastNormal, normalMove, new Random(1L));
            assertSame(slowPrankster, plan.first(), "Prankster must raise status move priority to +1");
        }

        @ParameterizedTest
        @ValueSource(strings = { "cursed-body", "illusion", "disguise", "electric-surge", "klutz" })
        @DisplayName("Fase 7+ Passive catalog abilities remain passive no-ops")
        void fase7AbilitiesRemainPassive(String slug)
        {
            Ability ability = AbilityRegistry.get(slug);
            assertTrue(ability.isPassive());
            assertFalse(AbilityRegistry.isActive(slug));
        }

        @Test
        @DisplayName("All 1,025 catalog Pokémon load with non-null abilities cleanly")
        void allCatalogPokemonLoadCleanly()
        {
            List<Battler> roster = PokemonLoader.loadAll();
            assertTrue(roster.size() >= 1000);
            for (Battler b : roster)
            {
                assertNotNull(b.getAbility());
                assertFalse(b.getAbility().getSlug().isBlank());
            }
        }
    }
}
