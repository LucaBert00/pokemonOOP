package com.pokemon;

import com.pokemon.abilities.Ability;
import com.pokemon.abilities.AbilityContext;
import com.pokemon.api.IMove;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Party;
import com.pokemon.battle.PendingAction;
import com.pokemon.battle.TurnOrder;
import com.pokemon.battle.Weather;
import com.pokemon.conditions.HasPP;
import com.pokemon.conditions.Probability;
import com.pokemon.data.MoveRegistry;
import com.pokemon.moves.Move;
import com.pokemon.moves.WithApplicability;
import com.pokemon.moves.WithPrecondition;
import com.pokemon.targets.Attacker;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Scanner;

/**
 * Drives the terminal battle loop.
 * Handles turn order, paralysis checks, move or switch selection, forced
 * replacement after a faint, and win detection.
 */

public class BattleEngine
{
    private final Party   playerParty;
    private final Party   cpuParty;
    private final Scanner scanner;
    private final Random  random;
    private Weather weather = Weather.NONE;
    private int weatherTurnsRemaining = 0;

    /** Active battlers, kept in sync with the parties after switches and replacements. */
    private Battler player;
    private Battler cpu;

    public BattleEngine(Battler player, Battler cpu, Scanner scanner)
    {
        this(new Party(player), new Party(cpu), scanner, new Random());
    }

    public BattleEngine(Battler player, Battler cpu, Scanner scanner, long seed)
    {
        this(new Party(player), new Party(cpu), scanner, new Random(seed));
    }

    public BattleEngine(Battler player, Battler cpu, Scanner scanner, Random random)
    {
        this(new Party(player), new Party(cpu), scanner, random);
    }

    public BattleEngine(Party playerParty, Party cpuParty, Scanner scanner)
    {
        this(playerParty, cpuParty, scanner, new Random());
    }

    public BattleEngine(Party playerParty, Party cpuParty, Scanner scanner, long seed)
    {
        this(playerParty, cpuParty, scanner, new Random(seed));
    }

    public BattleEngine(Party playerParty, Party cpuParty, Scanner scanner, Random random)
    {
        this.playerParty = Objects.requireNonNull(playerParty, "playerParty must not be null");
        this.cpuParty    = Objects.requireNonNull(cpuParty, "cpuParty must not be null");
        this.scanner     = Objects.requireNonNull(scanner, "scanner must not be null");
        this.random      = Objects.requireNonNull(random, "random must not be null");
        syncActives();
    }

    private void syncActives()
    {
        player = playerParty.getActive();
        cpu    = cpuParty.getActive();
    }

    private void applyWeatherTo(Battle battle)
    {
        if (weather != Weather.NONE && weatherTurnsRemaining > 0)
        {
            battle.setWeather(weather, weatherTurnsRemaining);
        }
        else
        {
            battle.setWeather(Weather.NONE);
        }
    }

    private void syncWeatherFrom(Battle battle)
    {
        weather               = battle.getWeather();
        weatherTurnsRemaining = battle.getWeatherTurnsRemaining();
    }

    // ── Public entry point ────────────────────────────────────────────────────
    public void run()
    {
        printDivider('=', 56);
        System.out.println("  ⚔  BATTLE START");
        System.out.println("  " + player.getName() + " vs " + cpu.getName());
        printDivider('=', 56);

        Battle startBattle = new Battle(playerParty, cpuParty, random);
        applyWeatherTo(startBattle);
        for (Battler entrant : inEntryOrder(player, cpu))
        {
            fireEntry(startBattle, entrant);
        }
        syncWeatherFrom(startBattle);
        printStatus();

        int turnNumber = 1;

        while (!playerParty.isDefeated() && !cpuParty.isDefeated())
        {
            player.setActedThisTurn(false);
            cpu.setActedThisTurn(false);
            System.out.println("\n  ─── Turn " + turnNumber + " ───");

            // Simultaneous blind selection: auto-commit queued PendingAction without prompting or allowing switch
            boolean playerLocked     = player.hasPendingAction();
            RoundAction playerAction = playerLocked
                ? RoundAction.ofPending(player.getPendingAction().getMove())
                : promptPlayerAction();
            boolean cpuLocked        = cpu.hasPendingAction();
            IMove cpuMove            = cpuLocked
                ? cpu.getPendingAction().getMove()
                : pickCpuMove();

            Battle battle;

            if (playerAction.isSwitch())
            {
                // Switches resolve before any move; the opponent still acts this round.
                battle = new Battle(playerParty, cpuParty, random);
                applyWeatherTo(battle);
                System.out.println();
                System.out.println("  " + player.getName() + ", come back!");
                player.getAbility().onSwitchOut(new AbilityContext(battle, player, cpu));
                battle.switchAttacker(playerAction.switchIndex());
                syncActives();
                player.setSwitchedInThisTurn(true);
                System.out.println("  Go, " + player.getName() + "!");

                fireEntry(battle, player);

                battle.flipTurn();
                executeHalfTurn(battle, cpuMove, cpuLocked);
            }
            else
            {
                // Resolve round order by move priority, effective speed, and seeded tie-break
                Weather effectiveWeather = currentEffectiveWeather();
                TurnOrder.RoundPlan plan = TurnOrder.resolve(player, playerAction.move(), cpu, cpuMove, random, effectiveWeather);
                boolean playerFirst      = plan.first() == player;
                boolean firstFromPending = playerFirst ? playerLocked : cpuLocked;
                boolean secondFromPending = playerFirst ? cpuLocked : playerLocked;

                battle = new Battle(playerFirst ? playerParty : cpuParty,
                                    playerFirst ? cpuParty : playerParty,
                                    random);
                applyWeatherTo(battle);

                executeHalfTurn(battle, plan.firstMove(), firstFromPending);

                if (!plan.first().isFainted() && battle.getDefender() == plan.second()
                    && !plan.second().isFainted()
                    && !playerParty.isDefeated() && !cpuParty.isDefeated())
                {
                    battle.flipTurn();
                    executeHalfTurn(battle, plan.secondMove(), secondFromPending);
                }
            }

            clearTurnFlinches();

            // Residual damage ticks only while the battle is undecided; a KO ends the round.
            if (!playerParty.isDefeated() && !cpuParty.isDefeated())
            {
                applyEndOfRoundDamage(battle);
            }

            syncWeatherFrom(battle);
            resolveFaints();
            printStatus();
            turnNumber++;
        }

        printResult();
    }

    // ── One combatant's half-turn ─────────────────────────────────────────────
    private void executeHalfTurn(Battle battle, IMove move, boolean fromPending)
    {
        Battler attacker = battle.getAttacker();
        PendingAction pending = fromPending ? attacker.getPendingAction() : PendingAction.NONE;
        System.out.println();

        // Sleep check — decrements remaining turns; wakes and acts at 0
        if (attacker.isAsleep())
        {
            if (attacker.getSleepTurnsRemaining() > 0)
            {
                attacker.decrementSleepTurns();
                if (attacker.getAbility().halvesSleepDuration() && attacker.getSleepTurnsRemaining() > 0)
                {
                    attacker.decrementSleepTurns();
                }
                if (fromPending)
                {
                    attacker.clearPendingAction();
                }
                System.out.println(attacker.getName() + " is fast asleep!");
                return;
            }
            attacker.clearMajorStatus();
            System.out.println(attacker.getName() + " woke up!");
        }

        // Freeze check — 20% chance to thaw each turn, otherwise skip
        if (attacker.isFrozen())
        {
            boolean thawed = new Probability<>(0.20).check(battle);
            if (thawed)
            {
                attacker.clearMajorStatus();
                System.out.println(attacker.getName() + " thawed out!");
            }
            else
            {
                if (fromPending)
                {
                    attacker.clearPendingAction();
                }
                System.out.println(attacker.getName() + " is frozen solid and can't move!");
                return;
            }
        }

        // Flinch check — cancels action for this turn without deducting PP or rolling paralysis
        if (attacker.isFlinched())
        {
            attacker.clearFlinch();
            if (fromPending)
            {
                attacker.clearPendingAction();
            }
            System.out.println(attacker.getName() + " flinched and couldn't move!");
            return;
        }

        // Paralysis check — 25% chance to be fully paralyzed
        if (attacker.isParalyzed())
        {
            boolean cantMove = new Probability<>(0.25).check(battle);
            if (cantMove)
            {
                if (fromPending)
                {
                    attacker.clearPendingAction();
                }
                System.out.println(attacker.getName() + " is paralyzed and can't move!");
                return;
            }
        }

        Battler defender = battle.getDefender();
        AbilityContext atkCtx = new AbilityContext(battle, attacker, defender);
        if (!attacker.getAbility().canActThisTurn(atkCtx))
        {
            if (fromPending)
            {
                attacker.clearPendingAction();
            }
            System.out.println("  " + attacker.getName() + " is loafing around!");
            return;
        }

        if (fromPending)
        {
            // Clear before executing so InvulnerabilityState returns to NONE and Turn-2 effects cannot loop
            attacker.clearPendingAction();
            if (pending.getPhase() != PendingAction.Phase.RECHARGE)
            {
                System.out.println(attacker.getName() + " used " + moveName(move) + "!");
            }
        }
        else
        {
            System.out.println(attacker.getName() + " used " + moveName(move) + "!");
            int ppCost = 1 + defender.getAbility().getExtraPpCost();
            attacker.spendPp(move, ppCost);
        }

        String slug = com.pokemon.data.MoveFlags.toSlug(moveName(move));
        com.pokemon.abilities.MoveContext mCtx = new com.pokemon.abilities.MoveContext(
            slug,
            battle.getCurrentMoveElement() != null ? battle.getCurrentMoveElement() : com.pokemon.battle.Element.NORMAL,
            com.pokemon.data.MoveFlags.isStatusMoveSlug(slug)
                ? com.pokemon.effects.MoveCategory.STATUS
                : com.pokemon.effects.MoveCategory.PHYSICAL,
            0.0,
            com.pokemon.data.MoveFlags.forSlug(slug));
        int effPriority = attacker.getAbility().modifyPriority(atkCtx, mCtx, move.priority());
        if (effPriority > 0 && !battle.canBypassDefenderAbility(attacker, defender)
            && defender.getAbility().blocksIncomingPriority(new AbilityContext(battle, defender, attacker), mCtx, effPriority))
        {
            System.out.println("  " + defender.getName() + "'s " + defender.getAbility().getName()
                + " blocked the priority move!");
            attacker.setActedThisTurn(true);
            return;
        }
        if (mCtx.hasFlag(com.pokemon.data.MoveFlags.MoveFlag.EXPLOSION)
            && (attacker.getAbility().blocksExplosion(atkCtx)
                || defender.getAbility().blocksExplosion(new AbilityContext(battle, defender, attacker))))
        {
            System.out.println("  Damp prevents the use of explosive moves!");
            attacker.setActedThisTurn(true);
            return;
        }
        attacker.setActedThisTurn(true);

        Battler defenderBefore = battle.getDefender();
        move.execute(battle);
        if (battle.getDefender() != defenderBefore)
        {
            fireEntry(battle, battle.getDefender());
        }
        syncActives();
    }

    private void clearTurnFlinches()
    {
        for (Battler member : playerParty.getMembers())
        {
            member.clearFlinch();
        }
        for (Battler member : cpuParty.getMembers())
        {
            member.clearFlinch();
        }
    }

    // ── Forced replacement after a faint ──────────────────────────────────────
    private void resolveFaints()
    {
        if (playerParty.isDefeated() || cpuParty.isDefeated())
        {
            return;
        }

        List<Battler> entrants = new ArrayList<>(2);

        if (player.isFainted() && playerParty.hasHealthyBench())
        {
            System.out.println();
            System.out.println("  " + player.getName() + " fainted!");
            promptReplacement();
            System.out.println("  Go, " + player.getName() + "!");
            entrants.add(player);
        }

        if (cpu.isFainted() && cpuParty.hasHealthyBench())
        {
            System.out.println();
            System.out.println("  " + cpu.getName() + " fainted!");
            cpuParty.replaceFaintedActive();
            syncActives();
            System.out.println("  " + cpu.getName() + " was sent out!");
            entrants.add(cpu);
        }

        if (!entrants.isEmpty())
        {
            List<Battler> ordered = entrants.size() == 2
                ? inEntryOrder(entrants.get(0), entrants.get(1))
                : entrants;
            Battle replacementBattle = new Battle(playerParty, cpuParty, random);
            applyWeatherTo(replacementBattle);
            for (Battler entrant : ordered)
            {
                fireEntry(replacementBattle, entrant);
            }
            syncWeatherFrom(replacementBattle);
        }
    }

    private void fireEntry(Battle battle, Battler entrant)
    {
        boolean flipped = battle.getDefender() == entrant;
        if (flipped)
        {
            battle.flipTurn();
        }

        entrant.getAbility().onEntry(new AbilityContext(battle, entrant, battle.getDefender()));

        if (flipped)
        {
            battle.flipTurn();
        }
    }

    private List<Battler> inEntryOrder(Battler a, Battler b)
    {
        return inEntryOrder(a, b, currentEffectiveWeather());
    }

    private Weather currentEffectiveWeather()
    {
        return player.getAbility().negatesWeather() || cpu.getAbility().negatesWeather() ? Weather.NONE : weather;
    }

    private List<Battler> inEntryOrder(Battler a, Battler b, Weather effectiveWeather)
    {
        boolean aFirst = a.getEffectiveSpeed(effectiveWeather) != b.getEffectiveSpeed(effectiveWeather)
            ? a.getEffectiveSpeed(effectiveWeather) > b.getEffectiveSpeed(effectiveWeather)
            : random.nextBoolean();
        return aFirst ? List.of(a, b) : List.of(b, a);
    }

    private void promptReplacement()
    {
        List<Battler> members = playerParty.getMembers();
        System.out.println("  Choose your next Pokémon:");
        for (int i = 0; i < members.size(); i++)
        {
            Battler member = members.get(i);
            if (i != playerParty.getActiveIndex() && !member.isFainted())
            {
                System.out.printf("    [%d] %s%n", i + 1, member);
            }
        }
        System.out.print("  > ");

        while (true)
        {
            if (!scanner.hasNextLine())
            {
                throw new IllegalStateException("No replacement input available");
            }
            try
            {
                int choice = Integer.parseInt(scanner.nextLine().trim());
                if (choice >= 1 && choice <= members.size()
                    && choice - 1 != playerParty.getActiveIndex()
                    && !members.get(choice - 1).isFainted())
                {
                    playerParty.switchTo(choice - 1);
                    syncActives();
                    return;
                }
            }
            catch (NumberFormatException ignored)
            {
                // Nothing
            }
            System.out.print("  Choose a healthy bench Pokémon: ");
        }
    }

    // ── End-of-round weather chip, weather expiry, and status residual (ADR-0004 §3) ──
    private void applyEndOfRoundDamage(Battle battle)
    {
        // 1a. Weather residual chip (uses effective weather; suppressed by Cloud Nine / Air Lock)
        Weather effectiveWeather = battle.getEffectiveWeather();
        if (effectiveWeather != Weather.NONE)
        {
            List<Battler> weatherTickers = new ArrayList<>(2);
            for (Battler active : List.of(player, cpu))
            {
                if (!active.isFainted() && effectiveWeather.dealsChipDamage(active))
                {
                    weatherTickers.add(active);
                }
            }
            if (weatherTickers.size() == 2)
            {
                weatherTickers = inEntryOrder(weatherTickers.get(0), weatherTickers.get(1), effectiveWeather);
            }
            for (Battler ticker : weatherTickers)
            {
                if (playerParty.isDefeated() || cpuParty.isDefeated())
                {
                    return;
                }
                Battler opp = ticker == player ? cpu : player;
                if (ticker.getAbility().blocksIndirectDamage(new AbilityContext(battle, ticker, opp)))
                {
                    continue;
                }
                int dmg = Math.max(1, ticker.getMaxHp() / 16);
                ticker.takeDamage(dmg);
                System.out.println("  " + effectiveWeather.chipMessage(ticker, dmg));
            }
        }

        // 1b. Weather duration countdown & expiry (always ticks even if suppressed)
        Weather expired = battle.tickWeather();
        if (expired != Weather.NONE)
        {
            System.out.println("  " + expired.expiryMessage());
        }

        if (playerParty.isDefeated() || cpuParty.isDefeated())
        {
            return;
        }

        // 2. Major status residual (Burn, Poison, Toxic)
        List<Battler> statusTickers = new ArrayList<>(2);
        for (Battler active : List.of(player, cpu))
        {
            if (!active.isFainted()
                && (active.isBurned() || active.isPoisoned() || active.isBadlyPoisoned()))
            {
                statusTickers.add(active);
            }
        }
        if (statusTickers.size() == 2)
        {
            statusTickers = inEntryOrder(statusTickers.get(0), statusTickers.get(1), battle.getEffectiveWeather());
        }
        for (Battler ticker : statusTickers)
        {
            if (playerParty.isDefeated() || cpuParty.isDefeated())
            {
                return;
            }
            applyResidualDamage(battle, ticker);
        }

        if (!playerParty.isDefeated() && !cpuParty.isDefeated())
        {
            Weather eotWeather = battle.getEffectiveWeather();
            for (Battler b : inEntryOrder(player, cpu, eotWeather))
            {
                if (playerParty.isDefeated() || cpuParty.isDefeated())
                {
                    break;
                }
                if (!b.isFainted())
                {
                    Battler opponent = b == player ? cpu : player;
                    b.getAbility().onEndOfTurn(new AbilityContext(battle, b, opponent));
                }
            }
        }
        player.setSwitchedInThisTurn(false);
        cpu.setSwitchedInThisTurn(false);
        if (!player.isFainted()) { player.incrementTurnsOnField(); }
        if (!cpu.isFainted())    { cpu.incrementTurnsOnField(); }
    }

    private void applyResidualDamage(Battle battle, Battler battler)
    {
        if ((battler.isPoisoned() || battler.isBadlyPoisoned()) && battler.getAbility().invertsPoisonDamage())
        {
            battler.restoreHp(Math.max(1, battler.getMaxHp() / 8));
            System.out.println("  " + battler.getName() + " restored HP using its " + battler.getAbility().getName() + "!");
            return;
        }
        Battler opp = battler == player ? cpu : player;
        if (battler.getAbility().blocksIndirectDamage(new AbilityContext(battle, battler, opp)))
        {
            return;
        }
        if (battler.isBurned())
        {
            int dmg = Math.max(1, battler.getMaxHp() / 16);
            battler.takeDamage(dmg);
            System.out.println(battler.getName() + " is hurt by its burn! (-" + dmg + " HP)");
        }
        else if (battler.isPoisoned())
        {
            int dmg = Math.max(1, battler.getMaxHp() / 16);
            battler.takeDamage(dmg);
            System.out.println(battler.getName() + " is hurt by poison! (-" + dmg + " HP)");
        }
        else if (battler.isBadlyPoisoned())
        {
            int dmg = Math.max(1, battler.getMaxHp() * battler.getToxicCounter() / 16);
            battler.takeDamage(dmg);
            battler.incrementToxicCounter();
            System.out.println(battler.getName() + " is badly hurt by poison! (-" + dmg + " HP)");
        }
    }

    // ── CPU AI (random among moves that still have PP) ────────────────────────
    private IMove pickCpuMove()
    {
        List<IMove> moves = cpu.getMoves();
        List<IMove> usable = new ArrayList<>();
        for (int i = 0; i < moves.size(); i++)
        {
            if (cpu.hasPp(i))
            {
                usable.add(moves.get(i));
            }
        }
        if (usable.isEmpty())
        {
            return MoveRegistry.get("struggle");
        }
        return usable.get(random.nextInt(usable.size()));
    }

    // ── Player action prompt (move or voluntary switch) ───────────────────────
    private RoundAction promptPlayerAction()
    {
        List<IMove> moves = player.getMoves();
        boolean canSwitch = playerParty.hasHealthyBench();
        int switchChoice  = moves.size() + 1;

        System.out.println("\n  What will " + player.getName() + " do?");

        if (!player.hasAnyPp() && !canSwitch)
        {
            System.out.println("  " + player.getName() + " has no moves left!");
            return RoundAction.ofMove(MoveRegistry.get("struggle"));
        }

        Battle selectionView = new Battle(playerParty, cpuParty, random);

        for (int i = 0; i < moves.size(); i++)
        {
            System.out.printf("    [%d] %s (%d/%d)%n", i + 1, moveName(moves.get(i)),
                player.getCurrentPp(i), player.getMaxPp(i));
        }
        if (canSwitch)
        {
            System.out.printf("    [%d] Switch Pokémon%n", switchChoice);
        }

        System.out.print("  > ");

        while (true)
        {
            if (!scanner.hasNextLine())
            {
                throw new IllegalStateException("No action input available");
            }
            try
            {
                String line = scanner.nextLine().trim();
                int choice  = Integer.parseInt(line);

                if (choice >= 1 && choice <= moves.size())
                {
                    if (!new HasPP(new Attacker(), choice - 1).check(selectionView))
                    {
                        System.out.printf("  %s has no PP left!%n", moveName(moves.get(choice - 1)));
                        System.out.print("  > ");
                        continue;
                    }
                    return RoundAction.ofMove(moves.get(choice - 1));
                }
                if (canSwitch && choice == switchChoice)
                {
                    return promptSwitchTarget();
                }
            }
            catch (NumberFormatException ignored)
            {
                // Nothing
            }

            int max = canSwitch ? switchChoice : moves.size();
            System.out.print("  Invalid choice. Enter 1–" + max + ": ");
        }
    }

    private RoundAction promptSwitchTarget()
    {
        List<Battler> members = playerParty.getMembers();

        System.out.println("\n  Choose a Pokémon to switch in:");
        for (int i = 0; i < members.size(); i++)
        {
            Battler member = members.get(i);
            if (i != playerParty.getActiveIndex() && !member.isFainted())
            {
                System.out.printf("    [%d] %s%n", i + 1, member);
            }
        }
        System.out.print("  > ");

        while (true)
        {
            if (!scanner.hasNextLine())
            {
                throw new IllegalStateException("No switch input available");
            }
            try
            {
                int choice = Integer.parseInt(scanner.nextLine().trim());
                if (choice >= 1 && choice <= members.size()
                    && choice - 1 != playerParty.getActiveIndex()
                    && !members.get(choice - 1).isFainted())
                {
                    return RoundAction.ofSwitch(choice - 1);
                }
            }
            catch (NumberFormatException ignored)
            {
                // Nothing
            }
            System.out.print("  Choose a healthy bench Pokémon: ");
        }
    }

    private record RoundAction(IMove move, int switchIndex, boolean fromPending)
    {
        static RoundAction ofMove(IMove move)
        {
            return new RoundAction(Objects.requireNonNull(move, "move must not be null"), -1, false);
        }

        static RoundAction ofPending(IMove move)
        {
            return new RoundAction(Objects.requireNonNull(move, "move must not be null"), -1, true);
        }

        static RoundAction ofSwitch(int switchIndex)
        {
            return new RoundAction(null, switchIndex, false);
        }

        boolean isSwitch()
        {
            return move == null;
        }
    }

    // ── Display ───────────────────────────────────────────────────────────────
    private void printStatus()
    {
        System.out.println();
        System.out.printf("  %-20s %s%s%s%n",
                player.getName(), player.hpBar(), statusTag(player), abilityTag(player));
        System.out.printf("  %-20s %s%s%s%n",
                cpu.getName(), cpu.hpBar(), statusTag(cpu), abilityTag(cpu));
        if (weather != Weather.NONE)
        {
            System.out.println("  Weather: " + weather.name()
                + " (" + weatherTurnsRemaining + (weatherTurnsRemaining == 1 ? " turn" : " turns") + " left)");
        }
        if (playerParty.getMembers().size() > 1 || cpuParty.getMembers().size() > 1)
        {
            printBench(playerParty);
            printBench(cpuParty);
        }
    }

    private static void printBench(Party party)
    {
        for (int i = 0; i < party.getMembers().size(); i++)
        {
            if (i == party.getActiveIndex())
            {
                continue;
            }
            Battler member = party.getMembers().get(i);
            System.out.printf("  bench: %-14s %s%n", member.getName(), member.hpBar());
        }
    }

    private static String statusTag(Battler b)
    {
        if (b.isParalyzed())
        {
            return " [PAR]";
        }
        if (b.isBurned())
        {
            return " [BRN]";
        }
        if (b.isFrozen())
        {
            return " [FRZ]";
        }
        if (b.isPoisoned())
        {
            return " [PSN]";
        }
        if (b.isBadlyPoisoned())
        {
            return " [TOX]";
        }
        if (b.isAsleep())
        {
            return " [SLP]";
        }
        return "";
    }

    private static String abilityTag(Battler b)
    {
        return b.getAbility() == Ability.NONE ? "" : " | Ability: " + b.getAbility().getName();
    }

    private void printResult()
    {
        printDivider('=', 56);

        if (playerParty.isDefeated() && cpuParty.isDefeated())
        {
            System.out.println("  It's a draw!");
        }
        else if (playerParty.isDefeated())
        {
            System.out.println("  " + winningName(cpuParty, cpu) + " wins! You lost...");
        }
        else
        {
            System.out.println("  " + winningName(playerParty, player) + " wins! You won!");
        }
        printDivider('=', 56);
    }

    /** Names a surviving party member; the active is used only if every member fainted. */
    private static String winningName(Party party, Battler fallback)
    {
        for (Battler member : party.getMembers())
        {
            if (!member.isFainted())
            {
                return member.getName();
            }
        }
        return fallback.getName();
    }

    private static void printDivider(char ch, int len)
    {
        System.out.println("  " + String.valueOf(ch).repeat(len));
    }


    /** Best-effort: extract name from IMove regardless of wrapping decorators. */

    private static String moveName(IMove move)
    {
        if (move instanceof Move)
        {
            return ((Move) move).getName();
        }
        if (move instanceof WithPrecondition)
        {
            return moveName(((WithPrecondition) move).getWrapped());
        }
        if (move instanceof WithApplicability)
        {
            return moveName(((WithApplicability) move).getWrapped());
        }
        return move.getClass().getSimpleName();
    }
}
