package com.pokemon.battle;

import com.pokemon.api.ITarget;
import com.pokemon.effects.MoveCategory;
import java.util.Objects;
import java.util.Random;

/**
 * Represents the state of a single turn.
 * Each side is a {@link Party}; the active member of each party is the
 * attacker or defender. Flipping the sides advances the turn.
 *
 * Extended with helper fields that let combinators communicate:
 *   - lastAttemptHit     : used by Cascade to decide whether to continue
 *   - lastDamageDealt    : opponent-inflicted damage, used by Drain / Counter / Recoil
 *   - lastDamageCategory : category of lastDamageDealt (MoveCategory.STATUS when none)
 *   - currentMoveElement : set by Move so FormulaDamage can apply STAB/type chart
 *   - random             : single seedable RNG shared by all battle randomness
 */
public class Battle
{
    private Party attackerParty;
    private Party defenderParty;
    private final Random random;

    // ── Communication slots (Cascade, Drain, Counter, type effectiveness) ──
    private boolean      lastAttemptHit;
    private double       lastDamageDealt;
    private MoveCategory lastDamageCategory = MoveCategory.STATUS;
    private Element      currentMoveElement;
    private String       currentMoveSlug;
    private boolean      lastHitWasCritical = false;
    private boolean      synchronizeActive = false;
    private boolean      mirrorArmorActive = false;

    // ── Battle-wide weather ──
    private Weather weather = Weather.NONE;
    private int weatherTurnsRemaining = 0;

    // ── Constructors ──
    public Battle(Battler attacker, Battler defender)
    {
        this(new Party(attacker), new Party(defender), new Random());
    }

    public Battle(Battler attacker, Battler defender, long seed)
    {
        this(new Party(attacker), new Party(defender), new Random(seed));
    }

    public Battle(Battler attacker, Battler defender, Random random)
    {
        this(new Party(attacker), new Party(defender), random);
    }

    public Battle(Party attackerParty, Party defenderParty)
    {
        this(attackerParty, defenderParty, new Random());
    }

    public Battle(Party attackerParty, Party defenderParty, long seed)
    {
        this(attackerParty, defenderParty, new Random(seed));
    }

    public Battle(Party attackerParty, Party defenderParty, Random random)
    {
        this.attackerParty = Objects.requireNonNull(attackerParty, "attackerParty must not be null");
        this.defenderParty = Objects.requireNonNull(defenderParty, "defenderParty must not be null");
        this.random        = Objects.requireNonNull(random, "random must not be null");
    }

    // ── Core access ──
    public Battler getAttacker()      { return attackerParty.getActive(); }
    public Battler getDefender()      { return defenderParty.getActive(); }
    public Party   getAttackerParty() { return attackerParty; }
    public Party   getDefenderParty() { return defenderParty; }

    /** Swap sides to begin the next combatant's turn. */
    public void flipTurn()
    {
        Party tmp     = attackerParty;
        attackerParty = defenderParty;
        defenderParty = tmp;
    }

    // ── Switching ──
    /** Sends out another member as the attacker, resolving before any move is executed. */
    public void switchAttacker(int index)
    {
        attackerParty.switchTo(index);
        resetVolatileState();
    }

    /** Sends out another member as the defender, resolving before any move is executed. */
    public void switchDefender(int index)
    {
        defenderParty.switchTo(index);
        resetVolatileState();
    }

    /** Switches the active Pokémon on the party matching {@code target}. */
    public void switchTarget(ITarget target, int index)
    {
        getParty(target).switchTo(index);
        resetVolatileState();
    }

    /** Returns the party whose active Pokémon matches {@code target}. */
    public Party getParty(ITarget target)
    {
        Objects.requireNonNull(target, "target must not be null");
        Battler resolved = target.resolve(this);
        if (resolved == getAttacker())
        {
            return attackerParty;
        }
        if (resolved == getDefender())
        {
            return defenderParty;
        }
        throw new IllegalArgumentException("Resolved battler is not active in this battle: " + resolved);
    }

    private void resetVolatileState()
    {
        lastAttemptHit     = false;
        lastDamageDealt    = 0.0;
        lastDamageCategory = MoveCategory.STATUS;
        currentMoveElement = null;
        currentMoveSlug    = null;
        lastHitWasCritical = false;
        synchronizeActive  = false;
        mirrorArmorActive  = false;
    }

    public boolean isSynchronizeActive() { return synchronizeActive; }

    public void setSynchronizeActive(boolean synchronizeActive)
    {
        this.synchronizeActive = synchronizeActive;
    }

    public boolean isMirrorArmorActive() { return mirrorArmorActive; }

    public void setMirrorArmorActive(boolean mirrorArmorActive)
    {
        this.mirrorArmorActive = mirrorArmorActive;
    }

    public boolean canBypassDefenderAbility(Battler attacker, Battler defender)
    {
        return attacker != null
            && defender != null
            && attacker.getAbility().bypassesDefenderAbility()
            && defender.getAbility().isIgnorableByMoldBreaker();
    }

    // ── Randomness helpers ──
    public Random  getRandom()          { return random; }
    public double  nextDouble()         { return random.nextDouble(); }
    public int     nextInt(int bound)   { return random.nextInt(bound); }
    public boolean nextBoolean()        { return random.nextBoolean(); }

    // ── Communication getters/setters ──
    public boolean      isLastAttemptHit()                    { return lastAttemptHit; }
    public void         setLastAttemptHit(boolean v)          { lastAttemptHit = v; }
    public double       getLastDamageDealt()                  { return lastDamageDealt; }
    public void         setLastDamageDealt(double v)          { lastDamageDealt = v; }
    public MoveCategory getLastDamageCategory()               { return lastDamageCategory; }
    public void         setLastDamageCategory(MoveCategory c) { lastDamageCategory = Objects.requireNonNull(c, "category must not be null"); }
    public Element      getCurrentMoveElement()               { return currentMoveElement; }
    public void         setCurrentMoveElement(Element e)      { currentMoveElement = e; }
    public String       getCurrentMoveSlug()                  { return currentMoveSlug; }
    public void         setCurrentMoveSlug(String slug)       { currentMoveSlug = slug; }
    public boolean      isLastHitWasCritical()                 { return lastHitWasCritical; }
    public void         setLastHitWasCritical(boolean v)       { lastHitWasCritical = v; }

    /** Records opponent-inflicted offensive damage and its category. */
    public void recordAttackDamage(double damage, MoveCategory category)
    {
        this.lastDamageDealt    = Math.max(0.0, damage);
        this.lastDamageCategory = Objects.requireNonNull(category, "category must not be null");
    }

    /** Clears offensive damage attribution (e.g. immunity, blocked OHKO, or reset). */
    public void clearLastDamage()
    {
        this.lastDamageDealt    = 0.0;
        this.lastDamageCategory = MoveCategory.STATUS;
        this.lastHitWasCritical = false;
    }

    // ── Weather ──
    /** Raw active battlefield weather (preserved even when suppressed by Cloud Nine / Air Lock). */
    public Weather getWeather()
    {
        return weather;
    }

    /**
     * Effective weather seen by combat mechanics (ADR-0004).
     * Returns {@link Weather#NONE} while either active battler negates weather.
     */
    public Weather getEffectiveWeather()
    {
        if (weather == Weather.NONE)
        {
            return Weather.NONE;
        }
        if (getAttacker().getAbility().negatesWeather()
            || getDefender().getAbility().negatesWeather())
        {
            return Weather.NONE;
        }
        return weather;
    }

    public int getWeatherTurnsRemaining()
    {
        return weatherTurnsRemaining;
    }

    public void setWeather(Weather weather)
    {
        Objects.requireNonNull(weather, "weather must not be null");
        setWeather(weather, weather == Weather.NONE ? 0 : Weather.DEFAULT_DURATION);
    }

    public void setWeather(Weather weather, int turnsRemaining)
    {
        Objects.requireNonNull(weather, "weather must not be null");
        if (weather == Weather.NONE)
        {
            this.weather = Weather.NONE;
            this.weatherTurnsRemaining = 0;
            return;
        }
        if (turnsRemaining < 1)
        {
            throw new IllegalArgumentException("turnsRemaining must be >= 1 for active weather, got " + turnsRemaining);
        }
        this.weather = weather;
        this.weatherTurnsRemaining = turnsRemaining;
    }

    /**
     * Decrements active weather duration by one round (even if suppressed by Cloud Nine / Air Lock).
     *
     * @return the expired {@link Weather} when the timer hits 0, or {@link Weather#NONE} otherwise
     */
    public Weather tickWeather()
    {
        if (weather == Weather.NONE)
        {
            return Weather.NONE;
        }
        weatherTurnsRemaining--;
        if (weatherTurnsRemaining <= 0)
        {
            Weather expired = weather;
            weather = Weather.NONE;
            weatherTurnsRemaining = 0;
            return expired;
        }
        return Weather.NONE;
    }
}
