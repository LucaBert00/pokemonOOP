package com.pokemon.battle;

import static org.junit.jupiter.api.Assertions.*;

import com.pokemon.BattleEngine;
import com.pokemon.api.IMove;
import com.pokemon.attempts.Attempt;
import com.pokemon.conditions.Probability;
import com.pokemon.data.MoveRegistry;
import com.pokemon.effects.BadlyPoison;
import com.pokemon.effects.Burn;
import com.pokemon.effects.ConditionalEffect;
import com.pokemon.effects.CrashDamage;
import com.pokemon.effects.FormulaDamage;
import com.pokemon.effects.Freeze;
import com.pokemon.effects.MoveCategory;
import com.pokemon.effects.Paralysis;
import com.pokemon.effects.Poison;
import com.pokemon.effects.RecoilDamage;
import com.pokemon.effects.Sequence;
import com.pokemon.moves.Move;
import com.pokemon.numbers.Exactly;
import com.pokemon.numbers.LastDamageDealt;
import com.pokemon.numbers.MaxHP;
import com.pokemon.numbers.Product;
import com.pokemon.targets.Attacker;
import com.pokemon.targets.Defender;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Random;
import java.util.Scanner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Issue #53 — Engine Collision Hardening, Attribution & Status Immunities")
class EngineHardeningTest
{
    private static Battler battler(String name, List<Element> types, int hp, int atk, int def,
                                   int spAtk, int spDef, int speed, List<IMove> moves)
    {
        return new Battler(name, types, hp, 50, atk, def, spAtk, spDef, speed, moves);
    }

    // ── AC 1: RecoilDamage & CrashDamage never overwrite lastDamageDealt ─────

    @Test
    @DisplayName("RecoilDamage preserves opponent damage attribution so Counter reflects hit damage")
    void recoilDamage_doesNotOverwriteLastDamageDealt()
    {
        IMove recoilMove = new Move(
            "Double-Edge",
            Element.NORMAL,
            new Attempt(
                "Double-Edge",
                new Sequence(
                    new FormulaDamage(new Exactly(120), MoveCategory.PHYSICAL),
                    new RecoilDamage(new Attacker(), new Product(new LastDamageDealt(), new Exactly(0.33)))
                )
            )
        );
        Battler striker = battler("Tauros", List.of(Element.NORMAL), 300, 110, 95, 40, 70, 110, List.of(recoilMove));
        Battler tank    = battler("Onix", List.of(Element.NORMAL), 300, 60, 100, 40, 60, 50, List.of(MoveRegistry.get("counter")));
        Battle battle   = new Battle(striker, tank, 42L);

        recoilMove.execute(battle);

        int hitDamage = 300 - tank.getCurrentHp();
        int recoilTaken = 300 - striker.getCurrentHp();
        assertTrue(hitDamage > 0, "Offensive hit should deal positive damage");
        assertTrue(recoilTaken > 0, "RecoilDamage should hurt the attacker");
        assertEquals(hitDamage, battle.getLastDamageDealt(),
            "RecoilDamage must not overwrite battle.lastDamageDealt");
        assertEquals(MoveCategory.PHYSICAL, battle.getLastDamageCategory());

        battle.flipTurn();
        int strikerHpBeforeCounter = striker.getCurrentHp();
        MoveRegistry.get("counter").execute(battle);
        assertEquals(hitDamage * 2, strikerHpBeforeCounter - striker.getCurrentHp(),
            "Counter must reflect 2x the physical hit damage, not 2x recoil");
    }

    @Test
    @DisplayName("Struggle recoil does not corrupt Counter attribution")
    void struggleRecoil_preservesLastDamageDealt()
    {
        Battler striker = battler("Rattata", List.of(Element.NORMAL), 200, 100, 60, 40, 60, 90, List.of());
        Battler target  = battler("Snorlax", List.of(Element.NORMAL), 300, 100, 80, 60, 80, 30, List.of(MoveRegistry.get("counter")));
        Battle battle   = new Battle(striker, target, 7L);

        MoveRegistry.get("struggle").execute(battle);

        int hitDamage = 300 - target.getCurrentHp();
        assertTrue(hitDamage > 0);
        assertEquals(150, striker.getCurrentHp(), "Struggle recoil should deduct 1/4 max HP");
        assertEquals(hitDamage, battle.getLastDamageDealt());
        assertEquals(MoveCategory.PHYSICAL, battle.getLastDamageCategory());
    }

    @Test
    @DisplayName("CrashDamage on Jump Kick miss never writes lastDamageDealt so Counter fails")
    void crashDamage_neverCorruptsCounter()
    {
        IMove guaranteedMissJumpKick = new Move(
            "Jump Kick",
            Element.FIGHTING,
            new Attempt(
                "Jump Kick",
                new Probability<>(0.0),
                new FormulaDamage(new Exactly(100), MoveCategory.PHYSICAL),
                new CrashDamage(new Attacker(), new Product(new MaxHP(new Attacker()), new Exactly(0.5))),
                com.pokemon.effects.NoEffect.INSTANCE
            )
        );
        Battler kicker = battler("Hitmonlee", List.of(Element.FIGHTING), 200, 120, 60, 40, 80, 100, List.of(guaranteedMissJumpKick));
        Battler target = battler("Wobbuffet", List.of(Element.NORMAL), 300, 50, 60, 50, 60, 30, List.of(MoveRegistry.get("counter")));
        Battle battle  = new Battle(kicker, target, 1L);

        guaranteedMissJumpKick.execute(battle);

        assertEquals(100, kicker.getCurrentHp(), "CrashDamage should still deal 50% max HP self-damage");
        assertEquals(0.0, battle.getLastDamageDealt(), "CrashDamage must not write battle.lastDamageDealt");
        assertEquals(MoveCategory.STATUS, battle.getLastDamageCategory());

        battle.flipTurn();
        MoveRegistry.get("counter").execute(battle);
        assertEquals(100, kicker.getCurrentHp(), "Counter must fail after a crash miss");
    }

    // ── AC 2: Counter reflects PHYSICAL only, never SPECIAL ──────────────────

    @Test
    @DisplayName("Counter reflects physical damage and fails against special damage")
    void counter_reflectsPhysicalOnly_ignoresSpecial()
    {
        IMove physHit = new Move("Punch", Element.NORMAL,
            new Attempt("Punch", new FormulaDamage(new Exactly(60), MoveCategory.PHYSICAL)));
        IMove specHit = new Move("Beam", Element.WATER,
            new Attempt("Beam", new FormulaDamage(new Exactly(60), MoveCategory.SPECIAL)));

        // Physical case -> Counter succeeds
        Battler physAttacker = battler("Machamp", List.of(Element.NORMAL), 300, 100, 80, 100, 80, 90, List.of(physHit));
        Battler defender1    = battler("Onix", List.of(Element.NORMAL), 300, 60, 80, 60, 80, 40, List.of(MoveRegistry.get("counter")));
        Battle physBattle    = new Battle(physAttacker, defender1, 11L);

        physHit.execute(physBattle);
        int physDmg = 300 - defender1.getCurrentHp();
        assertEquals(MoveCategory.PHYSICAL, physBattle.getLastDamageCategory());
        physBattle.flipTurn();
        MoveRegistry.get("counter").execute(physBattle);
        assertEquals(300 - (physDmg * 2), physAttacker.getCurrentHp());

        // Special case -> Counter fails
        Battler specAttacker = battler("Alakazam", List.of(Element.PSYCHIC), 300, 60, 80, 120, 80, 110, List.of(specHit));
        Battler defender2    = battler("Onix", List.of(Element.NORMAL), 300, 60, 80, 60, 80, 40, List.of(MoveRegistry.get("counter")));
        Battle specBattle    = new Battle(specAttacker, defender2, 11L);

        specHit.execute(specBattle);
        assertTrue(300 - defender2.getCurrentHp() > 0);
        assertEquals(MoveCategory.SPECIAL, specBattle.getLastDamageCategory());
        specBattle.flipTurn();
        MoveRegistry.get("counter").execute(specBattle);
        assertEquals(300, specAttacker.getCurrentHp(), "Counter must deal 0 damage after a special attack");
    }

    // ── AC 4: Burn 0.5x physical damage modifier (special unaffected) ────────

    @Test
    @DisplayName("Burned battler deals 0.5x physical damage while special damage is unaffected")
    void burnModifier_halvesPhysicalDamage_leavesSpecialUnchanged()
    {
        IMove physMove = new Move("Slash", Element.NORMAL,
            new Attempt("Slash", new FormulaDamage(new Exactly(80), MoveCategory.PHYSICAL)));
        IMove specMove = new Move("Pulse", Element.NORMAL,
            new Attempt("Pulse", new FormulaDamage(new Exactly(80), MoveCategory.SPECIAL)));

        Battler healthyPhys = battler("A", List.of(Element.NORMAL), 300, 120, 80, 120, 80, 80, List.of(physMove));
        Battler burnedPhys  = battler("B", List.of(Element.NORMAL), 300, 120, 80, 120, 80, 80, List.of(physMove));
        burnedPhys.applyMajorStatus(MajorStatus.BURNED);

        Battler target1 = battler("T1", List.of(Element.NORMAL), 500, 80, 100, 80, 100, 50, List.of());
        Battler target2 = battler("T2", List.of(Element.NORMAL), 500, 80, 100, 80, 100, 50, List.of());

        physMove.execute(new Battle(healthyPhys, target1, 99L));
        physMove.execute(new Battle(burnedPhys, target2, 99L));

        int healthyDmg = 500 - target1.getCurrentHp();
        int burnedDmg  = 500 - target2.getCurrentHp();
        assertTrue(healthyDmg > 10);
        assertTrue(Math.abs(burnedDmg * 2 - healthyDmg) <= 1,
            "Burned physical damage (" + burnedDmg + ") should be ~0.5x healthy damage (" + healthyDmg + ")");

        Battler target3 = battler("T3", List.of(Element.NORMAL), 500, 80, 100, 80, 100, 50, List.of());
        Battler target4 = battler("T4", List.of(Element.NORMAL), 500, 80, 100, 80, 100, 50, List.of());

        specMove.execute(new Battle(healthyPhys, target3, 99L));
        specMove.execute(new Battle(burnedPhys, target4, 99L));

        assertEquals(500 - target3.getCurrentHp(), 500 - target4.getCurrentHp(),
            "Burn must not reduce special damage");
    }

    // ── AC 3: Canonical status type-immunities inside status IEffects ────────

    @Test
    @DisplayName("Damaging secondary status effects respect canonical type immunities")
    void secondaryStatusEffects_respectTypeImmunities()
    {
        IMove fireSecondary = new Move("Heat Wave", Element.FIRE, new Attempt("Heat Wave",
            new Sequence(new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL),
                new ConditionalEffect(new Probability<>(1.0), new Burn(new Defender())))));
        IMove iceSecondary = new Move("Ice Beam", Element.ICE, new Attempt("Ice Beam",
            new Sequence(new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL),
                new ConditionalEffect(new Probability<>(1.0), new Freeze(new Defender())))));
        IMove poisonSecondary = new Move("Sludge Bomb", Element.POISON, new Attempt("Sludge Bomb",
            new Sequence(new FormulaDamage(new Exactly(40), MoveCategory.SPECIAL),
                new ConditionalEffect(new Probability<>(1.0), new Poison(new Defender())))));
        IMove toxicSecondary = new Move("Poison Fang", Element.POISON, new Attempt("Poison Fang",
            new Sequence(new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL),
                new ConditionalEffect(new Probability<>(1.0), new BadlyPoison(new Defender())))));
        IMove paraSecondary = new Move("Body Slam", Element.NORMAL, new Attempt("Body Slam",
            new Sequence(new FormulaDamage(new Exactly(40), MoveCategory.PHYSICAL),
                new ConditionalEffect(new Probability<>(1.0), new Paralysis(new Defender())))));

        Battler atk = battler("Attacker", List.of(Element.NORMAL), 300, 80, 80, 80, 80, 80, List.of());

        Battler fireDef     = battler("Charizard", List.of(Element.FIRE, Element.FLYING), 300, 80, 80, 80, 80, 80, List.of());
        Battler iceDef      = battler("Glalie", List.of(Element.ICE), 300, 80, 80, 80, 80, 80, List.of());
        Battler poisonDef   = battler("Muk", List.of(Element.POISON), 300, 80, 80, 80, 80, 80, List.of());
        Battler steelDef    = battler("Steelix", List.of(Element.STEEL, Element.GROUND), 300, 80, 80, 80, 80, 80, List.of());
        Battler electricDef = battler("Pikachu", List.of(Element.ELECTRIC), 300, 80, 80, 80, 80, 80, List.of());
        Battler normalDef   = battler("Snorlax", List.of(Element.NORMAL), 300, 80, 80, 80, 80, 80, List.of());

        fireSecondary.execute(new Battle(atk, fireDef, 1L));
        assertFalse(fireDef.isBurned(), "Fire-type must be immune to secondary Burn");
        assertTrue(fireDef.getCurrentHp() < 300, "Damaging move still deals HP damage");

        iceSecondary.execute(new Battle(atk, iceDef, 1L));
        assertFalse(iceDef.isFrozen(), "Ice-type must be immune to secondary Freeze");
        assertTrue(iceDef.getCurrentHp() < 300);

        poisonSecondary.execute(new Battle(atk, poisonDef, 1L));
        assertFalse(poisonDef.isPoisoned(), "Poison-type must be immune to secondary Poison");

        poisonSecondary.execute(new Battle(atk, steelDef, 1L));
        assertFalse(steelDef.isPoisoned(), "Steel-type must be immune to secondary Poison");

        toxicSecondary.execute(new Battle(atk, poisonDef, 1L));
        assertFalse(poisonDef.isBadlyPoisoned(), "Poison-type must be immune to BadlyPoison");

        toxicSecondary.execute(new Battle(atk, steelDef, 1L));
        assertFalse(steelDef.isBadlyPoisoned(), "Steel-type must be immune to BadlyPoison");

        paraSecondary.execute(new Battle(atk, electricDef, 1L));
        assertFalse(electricDef.isParalyzed(), "Electric-type must be immune to secondary Paralysis");
        assertTrue(electricDef.getCurrentHp() < 300);

        // Positive control: non-immune target still receives secondary status
        fireSecondary.execute(new Battle(atk, normalDef, 1L));
        assertTrue(normalDef.isBurned(), "Non-Fire target should still be burned");
    }

    // ── AC 5: Switch-out resets Toxic counter & turn tracking; faint-safe EOT ─

    @Test
    @DisplayName("Switch-out resets Toxic escalation counter and transient turn tracking")
    void switchOut_resetsToxicCounterAndTurnTracking()
    {
        Battler lead  = battler("Lead", List.of(Element.NORMAL), 200, 80, 80, 80, 80, 80, List.of());
        Battler bench = battler("Bench", List.of(Element.NORMAL), 200, 80, 80, 80, 80, 80, List.of());
        Battler foe   = battler("Foe", List.of(Element.NORMAL), 200, 80, 80, 80, 80, 80, List.of());

        lead.applyMajorStatus(MajorStatus.BADLY_POISONED);
        lead.incrementToxicCounter(); // 2
        lead.incrementToxicCounter(); // 3
        assertEquals(3, lead.getToxicCounter());

        Battle battle = new Battle(new Party(List.of(lead, bench)), new Party(foe), 42L);
        battle.recordAttackDamage(45.0, MoveCategory.PHYSICAL);

        battle.switchAttacker(1);

        assertTrue(lead.isBadlyPoisoned(), "Major status persists on the bench");
        assertEquals(1, lead.getToxicCounter(), "Toxic counter must reset to 1 on switch-out");
        assertEquals(0.0, battle.getLastDamageDealt(), "Switch-out must clear lastDamageDealt");
        assertEquals(MoveCategory.STATUS, battle.getLastDamageCategory(), "Switch-out must clear lastDamageCategory");
    }

    @Test
    @DisplayName("Faint-safe EOT ticks faster battler first and stops immediately when battle ends")
    void endOfRound_fasterFaintsFirst_preventsFalseDraw()
    {
        IMove noop = new Move("Splash", Element.NORMAL,
            new Attempt("Splash", com.pokemon.effects.NoEffect.INSTANCE));

        Battler fastPlayer = battler("FastPlayer", List.of(Element.NORMAL), 160, 80, 80, 80, 80, 120, List.of(noop));
        Battler slowCpu    = battler("SlowCpu", List.of(Element.NORMAL), 160, 80, 80, 80, 80, 40, List.of(noop));
        fastPlayer.setCurrentHp(5);
        slowCpu.setCurrentHp(5);
        fastPlayer.applyMajorStatus(MajorStatus.BURNED);
        slowCpu.applyMajorStatus(MajorStatus.BURNED);

        PrintStream origOut = System.out;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf));
        try
        {
            new BattleEngine(fastPlayer, slowCpu, new Scanner("1\n"), new Random(42L)).run();
        }
        finally
        {
            System.setOut(origOut);
        }

        String out = buf.toString();
        assertTrue(fastPlayer.isFainted(), "Faster 5-HP burned battler should faint first at EOT");
        assertFalse(slowCpu.isFainted(), "Slower battler must not take EOT damage after battle is already decided");
        assertEquals(5, slowCpu.getCurrentHp());
        assertTrue(out.contains("SlowCpu wins!"), "Output should declare SlowCpu the winner, not a draw");
        assertFalse(out.contains("It's a draw!"), "Must not produce a false draw");
    }

    @Test
    @DisplayName("Faint-safe EOT allows slower CPU to faint first when CPU is faster")
    void endOfRound_fasterCpuFaintsFirst_playerSurvivesAndWins()
    {
        IMove noop = new Move("Splash", Element.NORMAL,
            new Attempt("Splash", com.pokemon.effects.NoEffect.INSTANCE));

        Battler slowPlayer = battler("SlowPlayer", List.of(Element.NORMAL), 160, 80, 80, 80, 80, 40, List.of(noop));
        Battler fastCpu    = battler("FastCpu", List.of(Element.NORMAL), 160, 80, 80, 80, 80, 120, List.of(noop));
        slowPlayer.setCurrentHp(5);
        fastCpu.setCurrentHp(5);
        slowPlayer.applyMajorStatus(MajorStatus.BURNED);
        fastCpu.applyMajorStatus(MajorStatus.BURNED);

        PrintStream origOut = System.out;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf));
        try
        {
            new BattleEngine(slowPlayer, fastCpu, new Scanner("1\n"), new Random(42L)).run();
        }
        finally
        {
            System.setOut(origOut);
        }

        String out = buf.toString();
        assertTrue(fastCpu.isFainted(), "Faster CPU should faint first at EOT");
        assertFalse(slowPlayer.isFainted(), "Slower player must survive once CPU party is defeated");
        assertEquals(5, slowPlayer.getCurrentHp());
        assertTrue(out.contains("SlowPlayer wins! You won!"));
    }
}
