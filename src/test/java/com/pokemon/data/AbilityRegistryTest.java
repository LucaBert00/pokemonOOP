package com.pokemon.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pokemon.abilities.Ability;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.effects.DirectDamage;
import com.pokemon.effects.NoEffect;
import com.pokemon.effects.OHKO;
import com.pokemon.numbers.Exactly;
import com.pokemon.targets.Defender;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("AbilityRegistry JSON catalog loading & Passive Catalog Ability fallback")
class AbilityRegistryTest
{
    private static Battler battlerWithAbility(String name, int maxHp, int attack, Ability ability)
    {
        return new Battler(
            name,
            List.of(Element.NORMAL),
            maxHp,
            50,
            attack,
            80,
            80,
            80,
            80,
            List.of(MoveRegistry.get("tackle")),
            ability
        );
    }

    @Test
    @DisplayName("Every key in abilities.json resolves to a non-null Ability with matching metadata")
    void everyCatalogAbilityKeyResolvesToNonNullAbility()
    {
        List<AbilityEntry> entries = Catalog.loadAbilitiesFromClasspath();
        assertTrue(entries.size() >= 300,
            "Bundled abilities.json should contain the full main-series ability catalog, got " + entries.size());
        assertEquals(entries.size(), AbilityRegistry.keys().size());

        for (AbilityEntry entry : entries)
        {
            Ability resolved = AbilityRegistry.get(entry.slug());
            assertNotNull(resolved, "Ability must never be null for catalog key: " + entry.slug());
            assertEquals(entry.slug(), resolved.getSlug());
            assertEquals(entry.displayName(), resolved.getName());
            assertEquals(entry.shortEffect(), resolved.getShortEffect());
        }
    }

    @Test
    @DisplayName("Unknown or null ability keys still throw IllegalArgumentException")
    void unknownAbilityKeyThrowsIllegalArgumentException()
    {
        IllegalArgumentException unknown = assertThrows(
            IllegalArgumentException.class,
            () -> AbilityRegistry.get("not-a-catalog-ability")
        );
        assertTrue(unknown.getMessage().contains("not-a-catalog-ability"));

        assertThrows(IllegalArgumentException.class, () -> AbilityRegistry.get(null));
    }

    @Test
    @DisplayName("Sturdy preserves Fase 4 OHKO immunity, lethal-hit endurance, and catalog metadata")
    void sturdyPreservesFase4HooksAndMetadata()
    {
        Ability sturdy = AbilityRegistry.get("sturdy");

        assertTrue(sturdy.isActive());
        assertFalse(sturdy.isPassive());
        assertTrue(AbilityRegistry.isActive("sturdy"));
        assertEquals(Set.of("sturdy", "intimidate", "drizzle"), AbilityRegistry.activeKeys());
        assertEquals("sturdy", sturdy.getSlug());
        assertEquals("Sturdy", sturdy.getName());
        assertFalse(sturdy.getShortEffect().isBlank());
        assertSame(NoEffect.INSTANCE, sturdy.getOnEntry());

        Battler attacker = battlerWithAbility("Attacker", 120, 90, Ability.NONE);
        Battler defender = battlerWithAbility("Onix", 100, 60, sturdy);
        Battle battle = new Battle(attacker, defender, 42L);

        new OHKO(new Defender()).apply(battle);
        assertEquals(100, defender.getCurrentHp(), "Sturdy must block OHKO");
        assertEquals(0.0, battle.getLastDamageDealt());

        new DirectDamage(new Defender(), new Exactly(500)).apply(battle);
        assertEquals(1, defender.getCurrentHp(), "Sturdy must endure a lethal hit from full HP at 1 HP");
        assertEquals(99.0, battle.getLastDamageDealt());
    }

    @Test
    @DisplayName("Intimidate preserves Fase 4 entry Attack drop and catalog metadata")
    void intimidatePreservesFase4EntryHook()
    {
        Ability intimidate = AbilityRegistry.get("intimidate");

        assertTrue(intimidate.isActive());
        assertEquals("intimidate", intimidate.getSlug());
        assertEquals("Intimidate", intimidate.getName());
        assertFalse(intimidate.getShortEffect().isBlank());

        Battler entrant = battlerWithAbility("Pidgeot", 140, 85, intimidate);
        Battler opponent = battlerWithAbility("Target", 120, 80, Ability.NONE);
        Battle battle = new Battle(entrant, opponent, 42L);

        intimidate.getOnEntry().apply(battle);
        assertEquals(-1, opponent.getStatStage(Stat.ATTACK), "Intimidate must drop opposing Attack by 1 stage");
        assertEquals(53, opponent.getEffectiveAttack(), "80 at -1 stage -> floor(80 * 2/3) = 53");
        assertFalse(intimidate.getBlocksOhko().check(battle));
        assertFalse(intimidate.getSurvivesLethalHit().check(battle));
    }

    @Test
    @DisplayName("Drizzle preserves Fase 4 rain entry trigger and catalog metadata")
    void drizzlePreservesFase4EntryHook()
    {
        Ability drizzle = AbilityRegistry.get("drizzle");

        assertTrue(drizzle.isActive());
        assertEquals("drizzle", drizzle.getSlug());
        assertEquals("Drizzle", drizzle.getName());
        assertFalse(drizzle.getShortEffect().isBlank());

        Battler entrant = battlerWithAbility("Lapras", 180, 85, drizzle);
        Battler opponent = battlerWithAbility("Target", 120, 80, Ability.NONE);
        Battle battle = new Battle(entrant, opponent, 42L);
        assertEquals(Weather.NONE, battle.getWeather());

        drizzle.getOnEntry().apply(battle);
        assertEquals(Weather.RAIN, battle.getWeather(), "Drizzle must summon rain on entry");
        assertFalse(drizzle.getBlocksOhko().check(battle));
        assertFalse(drizzle.getSurvivesLethalHit().check(battle));
    }

    @ParameterizedTest
    @CsvSource({
        "stench, Stench",
        "static, Static",
        "flash-fire, Flash Fire",
        "levitate, Levitate",
        "effect-spore, Effect Spore",
        "synchronize, Synchronize",
        "thick-fat, Thick Fat",
        "guts, Guts",
        "overgrow, Overgrow",
        "blaze, Blaze",
        "torrent, Torrent",
        "cursed-body, Cursed Body"
    })
    @DisplayName("Unimplemented catalog abilities resolve as Passive Catalog Abilities with NoEffect.INSTANCE and false guards")
    void unimplementedCatalogAbilitiesResolveAsPassive(String slug, String expectedDisplayName)
    {
        Ability ability = AbilityRegistry.get(slug);
        Battle battle = new Battle(
            battlerWithAbility("A", 100, 80, ability),
            battlerWithAbility("B", 100, 80, Ability.NONE),
            42L
        );

        assertNotNull(ability);
        assertFalse(ability.isActive());
        assertTrue(ability.isPassive());
        assertFalse(AbilityRegistry.isActive(slug));
        assertEquals(slug, ability.getSlug());
        assertEquals(expectedDisplayName, ability.getName());
        assertFalse(ability.getShortEffect().isBlank());
        assertSame(NoEffect.INSTANCE, ability.getOnEntry());
        assertFalse(ability.getBlocksOhko().check(battle));
        assertFalse(ability.getSurvivesLethalHit().check(battle));
    }

    @Test
    @DisplayName("Passive Catalog Ability acts as a safe no-op during entry, OHKO, and lethal damage")
    void passiveCatalogAbilityActsAsSafeNoOpInBattle()
    {
        Ability staticAbility = AbilityRegistry.get("static");
        Battler attacker = battlerWithAbility("Attacker", 100, 80, Ability.NONE);
        Battler passiveHolder = battlerWithAbility("Pikachu", 100, 80, staticAbility);
        Battle entryBattle = new Battle(passiveHolder, attacker, 42L);

        PrintStream originalOut = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        try
        {
            System.setOut(new PrintStream(captured));
            passiveHolder.getAbility().getOnEntry().apply(entryBattle);
        }
        finally
        {
            System.setOut(originalOut);
        }

        assertEquals("", captured.toString(), "Passive onEntry must print nothing");
        assertEquals(80, attacker.getAttack(), "Passive onEntry must not alter opponent Attack");
        assertEquals(Weather.NONE, entryBattle.getWeather(), "Passive onEntry must not alter weather");

        Battle lethalBattle = new Battle(attacker, passiveHolder, 42L);
        new DirectDamage(new Defender(), new Exactly(500)).apply(lethalBattle);
        assertEquals(0, passiveHolder.getCurrentHp(), "Passive ability must not endure lethal hits");
        assertTrue(passiveHolder.isFainted());

        Battler freshPassiveHolder = battlerWithAbility("Pikachu", 100, 80, staticAbility);
        Battle ohkoBattle = new Battle(attacker, freshPassiveHolder, 42L);
        new OHKO(new Defender()).apply(ohkoBattle);
        assertEquals(0, freshPassiveHolder.getCurrentHp(), "Passive ability must not block OHKO");
        assertTrue(freshPassiveHolder.isFainted());
    }

    @Test
    @DisplayName("PokemonLoader attaches catalog-backed Passive Abilities with full metadata")
    void pokemonLoaderAttachesPassiveCatalogAbilityMetadata()
    {
        List<Battler> roster = PokemonLoader.loadAll();
        Battler pikachu = roster.stream()
            .filter(b -> "Pikachu".equals(b.getName()))
            .findFirst()
            .orElseThrow();

        Ability ability = pikachu.getAbility();
        assertSame(AbilityRegistry.get("static"), ability);
        assertEquals("static", ability.getSlug());
        assertEquals("Static", ability.getName());
        assertFalse(ability.getShortEffect().isBlank());
        assertTrue(ability.isPassive());
        assertSame(NoEffect.INSTANCE, ability.getOnEntry());
    }

    @Test
    @DisplayName("loadCatalog binds both active hooks and new unimplemented entries from any abilities.json reader")
    void loadCatalogFromJsonReaderBindsActiveAndPassiveAbilities()
    {
        String json = """
            {
              "schemaVersion": 1,
              "source": "pokeapi-v2",
              "syncedAt": "2026-12-09T00:00:00Z",
              "abilities": [
                {
                  "id": 5,
                  "slug": "sturdy",
                  "displayName": "Sturdy",
                  "shortEffect": "Survives lethal hits from full HP."
                },
                {
                  "id": 25,
                  "slug": "wonder-guard",
                  "displayName": "Wonder Guard",
                  "shortEffect": "Only supereffective moves will hit."
                }
              ]
            }
            """;

        Map<String, Ability> loaded = AbilityRegistry.loadCatalog(new StringReader(json));
        assertEquals(2, loaded.size());

        Ability sturdy = loaded.get("sturdy");
        assertNotNull(sturdy);
        assertTrue(sturdy.isActive());
        assertEquals("Survives lethal hits from full HP.", sturdy.getShortEffect());

        Ability wonderGuard = loaded.get("wonder-guard");
        assertNotNull(wonderGuard);
        assertTrue(wonderGuard.isPassive());
        assertEquals("wonder-guard", wonderGuard.getSlug());
        assertEquals("Wonder Guard", wonderGuard.getName());
        assertEquals("Only supereffective moves will hit.", wonderGuard.getShortEffect());
        assertSame(NoEffect.INSTANCE, wonderGuard.getOnEntry());
    }
}
