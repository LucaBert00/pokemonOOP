package com.pokemon.battle;

import com.pokemon.abilities.Ability;
import com.pokemon.api.IMove;
import com.pokemon.data.MoveFlags.MoveFlag;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Represents a Pokémon in battle.
 * Holds base stats, transient 7-stat stages (-6..+6), status conditions, and moves.
 */
public class Battler
{
    public static final int MIN_STAT_STAGE = -6;
    public static final int MAX_STAT_STAGE = 6;

    // ── Identity ──────────────────────────────────────────────────────────────
    private final String        name;
    private final List<Element> elements;

    // ── Stats ─────────────────────────────────────────────────────────────────
    private final int maxHp;
    private       int currentHp;
    private final int level;
    private final int attack;
    private final int defense;
    private final int spAttack;
    private final int spDefense;
    private final int speed;

    // ── Transient Stat Stages (-6..+6) ────────────────────────────────────────
    private final int[] statStages = new int[Stat.values().length];

    // ── Status ────────────────────────────────────────────────────────────────
    private MajorStatus majorStatus = MajorStatus.NONE;
    private int sleepTurnsRemaining = 0;
    private int toxicCounter = 0;
    private boolean flinched = false;
    private boolean flashFireBoosted = false;
    private boolean switchedInThisTurn = false;
    private int     turnsOnField             = 0;
    private boolean actedThisTurn            = false;
    private boolean oncePerBattleAbilityUsed = false;
    private PendingAction pendingAction = PendingAction.NONE;

    // ── Moves ─────────────────────────────────────────────────────────────────
    /** PP every move slot starts with unless a constructor supplies explicit values. */
    public static final int DEFAULT_MAX_PP = 2;

    private final List<IMove>   moves;
    private final List<Integer> maxPp;
    private final List<Integer> currentPp;
    private final Ability       ability;

    // ── Constructors ──────────────────────────────────────────────────────────
    public Battler(String name, List<Element> elements, int maxHp, int level,
                   int attack, int defense, int spAttack, int spDefense,
                   int speed, List<IMove> moves)
    {
        this(name, elements, maxHp, level, attack, defense, spAttack, spDefense,
             speed, moves, defaultPp(moves), Ability.NONE);
    }

    /** Builds a battler whose move slots start with the given max PP (one value per move). */
    public Battler(String name, List<Element> elements, int maxHp, int level,
                   int attack, int defense, int spAttack, int spDefense,
                   int speed, List<IMove> moves, List<Integer> maxPp)
    {
        this(name, elements, maxHp, level, attack, defense, spAttack, spDefense,
             speed, moves, maxPp, Ability.NONE);
    }

    /** Builds a battler with default PP and an explicit {@link Ability}. */
    public Battler(String name, List<Element> elements, int maxHp, int level,
                   int attack, int defense, int spAttack, int spDefense,
                   int speed, List<IMove> moves, Ability ability)
    {
        this(name, elements, maxHp, level, attack, defense, spAttack, spDefense,
             speed, moves, defaultPp(moves), ability);
    }

    /** Canonical constructor with explicit max PP per move and non-null {@link Ability}. */
    public Battler(String name, List<Element> elements, int maxHp, int level,
                   int attack, int defense, int spAttack, int spDefense,
                   int speed, List<IMove> moves, List<Integer> maxPp, Ability ability)
    {
        this.name           = name;
        this.elements       = new ArrayList<>(elements);
        this.maxHp          = maxHp;
        this.currentHp      = maxHp;
        this.level          = level;
        this.attack         = attack;
        this.defense        = defense;
        this.spAttack       = spAttack;
        this.spDefense      = spDefense;
        this.speed          = speed;
        this.moves          = new ArrayList<>(moves);
        this.maxPp          = new ArrayList<>(maxPp);
        if (this.maxPp.size() != this.moves.size())
        {
            throw new IllegalArgumentException("maxPp must hold one value per move: "
                + this.maxPp.size() + " vs " + this.moves.size());
        }
        for (Integer pp : this.maxPp)
        {
            if (pp == null || pp < 0)
            {
                throw new IllegalArgumentException("maxPp values must be non-negative, got " + pp);
            }
        }
        this.currentPp      = new ArrayList<>(this.maxPp);
        this.ability        = Objects.requireNonNull(ability, "ability must not be null");
    }

    private static List<Integer> defaultPp(List<IMove> moves)
    {
        return Collections.nCopies(moves.size(), DEFAULT_MAX_PP);
    }

    // ── Combat helpers ────────────────────────────────────────────────────────
    public void takeDamage(int amount)
    {
        currentHp = Math.max(0, currentHp - amount);
        if (isFainted())
        {
            clearPendingAction();
        }
    }

    public void restoreHp(int amount)
    {
        currentHp = Math.min(maxHp, currentHp + amount);
    }

    public boolean isFainted()
    {
        return currentHp <= 0;
    }

    public boolean hasElement(Element e)
    {
        return elements.contains(e);
    }

    // ── Stat stages (-6..+6) & canonical multipliers ──────────────────────────
    public int getStatStage(Stat stat)
    {
        Objects.requireNonNull(stat, "stat must not be null");
        return statStages[stat.ordinal()];
    }

    /**
     * Adjusts {@code stat}'s stage by {@code delta}, clamped to {@code [-6, +6]}.
     *
     * @return the actual applied delta ({@code 0} when already at the boundary)
     */
    public int modifyStatStage(Stat stat, int delta)
    {
        Objects.requireNonNull(stat, "stat must not be null");
        int current = statStages[stat.ordinal()];
        int updated = Math.clamp(current + delta, MIN_STAT_STAGE, MAX_STAT_STAGE);
        statStages[stat.ordinal()] = updated;
        return updated - current;
    }

    public void resetStatStages()
    {
        Arrays.fill(statStages, 0);
    }

    /** Canonical combat/speed stage multiplier: (2 + s) / 2 for s >= 0, else 2 / (2 - s). */
    public static double statStageMultiplier(int stage)
    {
        int clamped = Math.clamp(stage, MIN_STAT_STAGE, MAX_STAT_STAGE);
        return clamped >= 0 ? (2.0 + clamped) / 2.0 : 2.0 / (2.0 - clamped);
    }

    /** Canonical net ACC - EVA multiplier: (3 + n) / 3 for n >= 0, else 3 / (3 - n), n clamped to [-6, +6]. */
    public static double accuracyStageMultiplier(int accuracyStage, int evasionStage)
    {
        int net = Math.clamp(accuracyStage - evasionStage, MIN_STAT_STAGE, MAX_STAT_STAGE);
        return net >= 0 ? (3.0 + net) / 3.0 : 3.0 / (3.0 - net);
    }

    public double getAccuracyMultiplierAgainst(Battler defender)
    {
        Objects.requireNonNull(defender, "defender must not be null");
        return accuracyStageMultiplier(getStatStage(Stat.ACCURACY), defender.getStatStage(Stat.EVASION));
    }

    private static int applyStage(int baseStat, int stage)
    {
        return Math.max(1, (int) Math.floor(baseStat * statStageMultiplier(stage)));
    }

    // ── Getters / setters ─────────────────────────────────────────────────────
    public String        getName()      { return name; }
    public List<Element> getElements()  { return elements; }
    public int           getMaxHp()     { return maxHp; }
    public int           getCurrentHp() { return currentHp; }

    public void setCurrentHp(int hp)
    {
        this.currentHp = Math.max(0, Math.min(maxHp, hp));
        if (isFainted())
        {
            clearPendingAction();
        }
    }

    public int getLevel()     { return level; }
    public int getAttack()    { return attack; }
    public int getDefense()   { return defense; }
    public int getSpAttack()  { return spAttack; }
    public int getSpDefense() { return spDefense; }
    public int getSpeed()     { return speed; }

    public int getEffectiveAttack()    { return getEffectiveAttack(false); }
    public int getEffectiveDefense()   { return getEffectiveDefense(false); }
    public int getEffectiveSpAttack()  { return getEffectiveSpAttack(false); }
    public int getEffectiveSpDefense() { return getEffectiveSpDefense(false); }

    public int getEffectiveAttack(boolean criticalHit)
    {
        int stage = getStatStage(Stat.ATTACK);
        double scaled = attack * statStageMultiplier(criticalHit ? Math.max(0, stage) : stage);
        double modified = ability.modifyEffectiveStat(this, Stat.ATTACK, Weather.NONE, scaled);
        return Math.max(1, (int) Math.floor(modified));
    }

    public int getEffectiveDefense(boolean criticalHit)
    {
        int stage = getStatStage(Stat.DEFENSE);
        double scaled = defense * statStageMultiplier(criticalHit ? Math.min(0, stage) : stage);
        double modified = ability.modifyEffectiveStat(this, Stat.DEFENSE, Weather.NONE, scaled);
        return Math.max(1, (int) Math.floor(modified));
    }

    public int getEffectiveSpAttack(boolean criticalHit)
    {
        int stage = getStatStage(Stat.SP_ATTACK);
        double scaled = spAttack * statStageMultiplier(criticalHit ? Math.max(0, stage) : stage);
        double modified = ability.modifyEffectiveStat(this, Stat.SP_ATTACK, Weather.NONE, scaled);
        return Math.max(1, (int) Math.floor(modified));
    }

    public int getEffectiveSpDefense(boolean criticalHit)
    {
        int stage = getStatStage(Stat.SP_DEFENSE);
        double scaled = spDefense * statStageMultiplier(criticalHit ? Math.min(0, stage) : stage);
        double modified = ability.modifyEffectiveStat(this, Stat.SP_DEFENSE, Weather.NONE, scaled);
        return Math.max(1, (int) Math.floor(modified));
    }

    /**
     * Returns the battler's effective speed for round ordering:
     * applies {@link Stat#SPEED} stage, then halves while {@link MajorStatus#PARALYZED} (minimum 1).
     */
    public int getEffectiveSpeed()
    {
        return getEffectiveSpeed(Weather.NONE);
    }

    public int getEffectiveSpeed(Weather effectiveWeather)
    {
        Weather w = effectiveWeather == null ? Weather.NONE : effectiveWeather;
        double scaled = speed * statStageMultiplier(getStatStage(Stat.SPEED));
        scaled = ability.modifyEffectiveStat(this, Stat.SPEED, w, scaled);
        if (majorStatus == MajorStatus.PARALYZED)
        {
            scaled *= 0.5;
        }
        return Math.max(1, (int) Math.floor(scaled));
    }

    public int getEffectiveStat(Stat stat)
    {
        Objects.requireNonNull(stat, "stat must not be null");
        return switch (stat)
        {
            case ATTACK     -> getEffectiveAttack();
            case DEFENSE    -> getEffectiveDefense();
            case SP_ATTACK  -> getEffectiveSpAttack();
            case SP_DEFENSE -> getEffectiveSpDefense();
            case SPEED      -> getEffectiveSpeed();
            case ACCURACY, EVASION ->
                throw new IllegalArgumentException(stat + " has no flat effective stat; use accuracyStageMultiplier");
        };
    }

    // ── Major status (mutually exclusive) ─────────────────────────────────────
    public MajorStatus getMajorStatus()
    {
        return majorStatus;
    }

    public boolean hasMajorStatus()
    {
        return majorStatus.isActive();
    }

    /**
     * Applies {@code status} only if this battler has no active major status.
     * Refuses to overwrite an existing status (no-op, returns {@code false}).
     */
    public boolean applyMajorStatus(MajorStatus status)
    {
        Objects.requireNonNull(status, "status must not be null");
        if (status == MajorStatus.NONE || hasMajorStatus())
        {
            return false;
        }
        this.majorStatus = status;
        if (status == MajorStatus.BADLY_POISONED)
        {
            this.toxicCounter = 1;
        }
        return true;
    }

    /** Clears any active major status (e.g. on wake or thaw) and resets sleep turns. */
    public void clearMajorStatus()
    {
        this.majorStatus = MajorStatus.NONE;
        this.sleepTurnsRemaining = 0;
        this.toxicCounter = 0;
    }

    public void clearStatus() { clearMajorStatus(); }
    public boolean isFlashFireBoosted() { return flashFireBoosted; }
    public void setFlashFireBoosted(boolean boosted) { this.flashFireBoosted = boosted; }
    public boolean isSwitchedInThisTurn() { return switchedInThisTurn; }
    public void setSwitchedInThisTurn(boolean switched) { this.switchedInThisTurn = switched; }

    public int     getTurnsOnField()                { return turnsOnField; }
    public void    incrementTurnsOnField()          { this.turnsOnField++; }
    public boolean hasActedThisTurn()               { return actedThisTurn; }
    public void    setActedThisTurn(boolean acted)  { this.actedThisTurn = acted; }
    public boolean isOncePerBattleAbilityUsed()     { return oncePerBattleAbilityUsed; }
    public void    markOncePerBattleAbilityUsed()   { this.oncePerBattleAbilityUsed = true; }

    public int getEffectiveStatIgnoringStages(Stat stat, Weather weather)
    {
        int base = switch (stat)
        {
            case ATTACK     -> attack;
            case DEFENSE    -> defense;
            case SP_ATTACK  -> spAttack;
            case SP_DEFENSE -> spDefense;
            case SPEED      -> speed;
            default         -> throw new IllegalArgumentException("Not a numeric battle stat: " + stat);
        };
        double modified = ability.modifyEffectiveStat(this, stat, weather, base);
        return Math.max(1, (int) Math.floor(modified));
    }

    public boolean isParalyzed()     { return majorStatus == MajorStatus.PARALYZED; }
    public boolean isBurned()        { return majorStatus == MajorStatus.BURNED; }
    public boolean isFrozen()        { return majorStatus == MajorStatus.FROZEN; }
    public boolean isPoisoned()      { return majorStatus == MajorStatus.POISONED; }
    public boolean isBadlyPoisoned() { return majorStatus == MajorStatus.BADLY_POISONED; }
    public boolean isAsleep()        { return majorStatus == MajorStatus.ASLEEP; }

    // ── Sleep duration tracking ───────────────────────────────────────────────
    public int getSleepTurnsRemaining()
    {
        return sleepTurnsRemaining;
    }

    public void setSleepTurnsRemaining(int turns)
    {
        if (turns < 0)
        {
            throw new IllegalArgumentException("sleepTurnsRemaining must be >= 0, got " + turns);
        }
        this.sleepTurnsRemaining = turns;
    }

    public void decrementSleepTurns()
    {
        if (sleepTurnsRemaining > 0)
        {
            sleepTurnsRemaining--;
        }
    }

    // ── Toxic ramp counter & switch-out reset ─────────────────────────────────
    public int getToxicCounter()
    {
        return toxicCounter;
    }

    public void incrementToxicCounter()
    {
        toxicCounter++;
    }

    public boolean isFlinched()
    {
        return flinched;
    }

    public void setFlinched(boolean flinched)
    {
        this.flinched = flinched;
    }

    public void clearFlinch()
    {
        this.flinched = false;
    }

    // ── PendingAction Move Queue (ADR-0004 §5) ───────────────────────────────
    public PendingAction getPendingAction()
    {
        return pendingAction;
    }

    public boolean hasPendingAction()
    {
        return pendingAction.isPresent();
    }

    public void setPendingAction(PendingAction action)
    {
        this.pendingAction = Objects.requireNonNull(action, "action must not be null");
    }

    public void clearPendingAction()
    {
        this.pendingAction = PendingAction.NONE;
    }

    public InvulnerabilityState getInvulnerabilityState()
    {
        return pendingAction.getInvulnerabilityState();
    }

    public boolean canBeTargetedBy(Set<MoveFlag> moveFlags)
    {
        return getInvulnerabilityState().isBypassedBy(moveFlags);
    }

    /** Resets transient stages, flinch state, pending move queue, and ramp counters on switch-out. */
    public void resetTransientStateOnSwitchOut()
    {
        this.turnsOnField  = 0;
        this.actedThisTurn = false;
        this.flashFireBoosted = false;
        this.switchedInThisTurn = false;
        this.toxicCounter = isBadlyPoisoned() ? 1 : 0;
        clearFlinch();
        clearPendingAction();
        resetStatStages();
    }

    public List<IMove> getMoves()   { return moves; }
    public Ability     getAbility() { return ability; }

    // ── Power Points ──────────────────────────────────────────────────────────
    public int     getMaxPp(int slot)     { return maxPp.get(slot); }
    public int     getCurrentPp(int slot) { return currentPp.get(slot); }
    public boolean hasPp(int slot)        { return currentPp.get(slot) > 0; }

    /** True while at least one move slot still has PP. */
    public boolean hasAnyPp()
    {
        for (int pp : currentPp)
        {
            if (pp > 0)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Spends one PP from the slot holding {@code move}; a no-op for moves outside
     * this battler's moveset (e.g. {@code Struggle}).
     */
    public void spendPp(IMove move)
    {
        spendPp(move, 1);
    }

    public void spendPp(IMove move, int amount)
    {
        if (amount <= 0)
        {
            return;
        }
        int slot = moves.indexOf(move);
        if (slot >= 0)
        {
            currentPp.set(slot, Math.max(0, currentPp.get(slot) - amount));
        }
    }

    /** Visual HP bar for terminal display. */
    public String hpBar()
    {
        int total = 20;
        int filled = (int) Math.round((double) currentHp / maxHp * total);
        String bar = "█".repeat(filled) + "░".repeat(total - filled);

        double pct = (double) currentHp / maxHp * 100;
        String color = pct > 50 ? "" : pct > 20 ? "(LOW) " : "(CRIT) ";

        return String.format("[%s] %s%d/%d HP", bar, color, currentHp, maxHp);
    }

    @Override
    public String toString()
    {
        String typeStr = elements
            .stream()
            .map(Element::display)
            .reduce((a, b) -> a + "/" + b).orElse("???");

        return String.format("%s [%s] Lv.%d | %s", name, typeStr, level, hpBar());
    }
}
