package com.pokemon.abilities;

import com.pokemon.api.ICondition;
import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.MajorStatus;
import com.pokemon.battle.Stat;
import com.pokemon.battle.Weather;
import com.pokemon.effects.NoEffect;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable holder-aware declarative hook bundle representing a Pokémon Ability (ADR-0001 / ADR-0005).
 * Every hook receives explicit holder/opponent context so mirrored matchups never collide.
 * Unimplemented catalog abilities load as Passive Catalog Abilities with neutral Null-Object hooks.
 */
public final class Ability {

    // ── Typed Holder-Aware Functional Interfaces (ADR-0005) ───────────────────

    @FunctionalInterface
    public interface EntryHook {
        void onEntry(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface SwitchOutHook {
        void onSwitchOut(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface EndOfTurnHook {
        void onEndOfTurn(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface InterceptHook {
        /** Returns true when the incoming move is blocked or absorbed. */
        boolean onIncomingMoveIntercept(AbilityContext ctx, MoveContext move);
    }

    @FunctionalInterface
    public interface StatModifier {
        double modify(Battler holder, Stat stat, Weather effectiveWeather, double value);
    }

    @FunctionalInterface
    public interface PowerModifier {
        double modify(AbilityContext ctx, MoveContext move, double basePower);
    }

    @FunctionalInterface
    public interface DamageModifier {
        double modify(AbilityContext ctx, MoveContext move, double damage);
    }

    @FunctionalInterface
    public interface AccuracyModifier {
        double modify(AbilityContext ctx, MoveContext move, double accuracyMultiplier);
    }

    @FunctionalInterface
    public interface HolderGuard {
        boolean test(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface StatusGuard {
        boolean blocks(AbilityContext ctx, MajorStatus status);
    }

    @FunctionalInterface
    public interface StatusReaction {
        void onStatusInflicted(AbilityContext ctx, MajorStatus status, Battler source);
    }

    @FunctionalInterface
    public interface StatDropGuard {
        boolean blocks(AbilityContext ctx, StatChangeContext statChange);
    }

    @FunctionalInterface
    public interface ContactHook {
        void onContactTaken(AbilityContext ctx, MoveContext move);
    }

    @FunctionalInterface
    public interface HitDealtHook {
        void onHitDealt(AbilityContext ctx, MoveContext move, int damageDealt);
    }

    @FunctionalInterface
    public interface WeatherChipGuard {
        boolean blocksChip(Battler holder, Weather weather);
    }

    // ── Shared Null-Object Sentinels ──────────────────────────────────────────

    /** Shared always-false legacy passive guard predicate. */
    public static final ICondition<Battle> NEVER = battle -> false;

    public static final EntryHook        NO_ENTRY          = ctx -> { };
    public static final SwitchOutHook    NO_SWITCH_OUT     = ctx -> { };
    public static final EndOfTurnHook    NO_END_OF_TURN    = ctx -> { };
    public static final InterceptHook    NO_INTERCEPT      = (ctx, move) -> false;
    public static final StatModifier     IDENTITY_STAT     = (h, s, w, v) -> v;
    public static final PowerModifier    IDENTITY_POWER    = (ctx, move, p) -> p;
    public static final DamageModifier   IDENTITY_DAMAGE   = (ctx, move, d) -> d;
    public static final AccuracyModifier IDENTITY_ACCURACY = (ctx, move, a) -> a;
    public static final HolderGuard      NEVER_GUARD       = ctx -> false;
    public static final StatusGuard      NO_STATUS_GUARD   = (ctx, status) -> false;
    public static final StatusReaction   NO_STATUS_REACT   = (ctx, status, source) -> { };
    public static final StatDropGuard    NO_STAT_GUARD     = (ctx, sc) -> false;
    public static final ContactHook      NO_CONTACT        = (ctx, move) -> { };
    public static final HitDealtHook     NO_HIT_DEALT      = (ctx, move, dmg) -> { };
    public static final WeatherChipGuard NO_CHIP_GUARD     = (h, w) -> false;

    public static final Ability NONE = builder("none", "None", "").active(false).build();

    // ── Fields ────────────────────────────────────────────────────────────────

    private final String             slug;
    private final String             name;
    private final String             shortEffect;
    private final boolean            active;

    // Legacy compatibility views
    private final IEffect            legacyOnEntry;
    private final ICondition<Battle> legacyBlocksOhko;
    private final ICondition<Battle> legacySurvivesLethalHit;

    // Holder-aware hooks (ADR-0005)
    private final EntryHook          onEntryHook;
    private final SwitchOutHook      onSwitchOutHook;
    private final EndOfTurnHook      onEndOfTurnHook;
    private final InterceptHook      onIncomingMoveInterceptHook;
    private final StatModifier       effectiveStatModifier;
    private final PowerModifier      outgoingPowerModifier;
    private final DamageModifier     outgoingDamageModifier;
    private final DamageModifier     incomingDamageModifier;
    private final DamageModifier     stabModifier;
    private final DamageModifier     critMultiplierModifier;
    private final AccuracyModifier   accuracyModifier;
    private final HolderGuard        blocksOhkoGuard;
    private final HolderGuard        survivesLethalHitGuard;
    private final StatusGuard        blocksStatusGuard;
    private final StatusReaction     onStatusInflictedHook;
    private final HolderGuard        blocksFlinchGuard;
    private final StatDropGuard      blocksStatDropGuard;
    private final ContactHook        onContactTakenHook;
    private final HitDealtHook       onHitDealtHook;
    private final WeatherChipGuard   blocksWeatherChipGuard;

    private final boolean            negatesWeather;
    private final boolean            ignoresBurnAttackPenalty;
    private final boolean            invertsPoisonDamage;
    private final boolean            bypassesDefenderAbility;
    private final boolean            ignorableByMoldBreaker;
    private final boolean            overridesContactFalse;

    private Ability(Builder b) {
        this.slug                        = b.slug;
        this.name                        = b.name;
        this.shortEffect                 = b.shortEffect;
        this.active                      = b.active;
        this.legacyOnEntry               = b.legacyOnEntry;
        this.legacyBlocksOhko            = b.legacyBlocksOhko;
        this.legacySurvivesLethalHit     = b.legacySurvivesLethalHit;
        this.onEntryHook                 = b.onEntryHook;
        this.onSwitchOutHook             = b.onSwitchOutHook;
        this.onEndOfTurnHook             = b.onEndOfTurnHook;
        this.onIncomingMoveInterceptHook = b.onIncomingMoveInterceptHook;
        this.effectiveStatModifier       = b.effectiveStatModifier;
        this.outgoingPowerModifier       = b.outgoingPowerModifier;
        this.outgoingDamageModifier      = b.outgoingDamageModifier;
        this.incomingDamageModifier      = b.incomingDamageModifier;
        this.stabModifier                = b.stabModifier;
        this.critMultiplierModifier      = b.critMultiplierModifier;
        this.accuracyModifier            = b.accuracyModifier;
        this.blocksOhkoGuard             = b.blocksOhkoGuard;
        this.survivesLethalHitGuard      = b.survivesLethalHitGuard;
        this.blocksStatusGuard           = b.blocksStatusGuard;
        this.onStatusInflictedHook       = b.onStatusInflictedHook;
        this.blocksFlinchGuard           = b.blocksFlinchGuard;
        this.blocksStatDropGuard         = b.blocksStatDropGuard;
        this.onContactTakenHook          = b.onContactTakenHook;
        this.onHitDealtHook              = b.onHitDealtHook;
        this.blocksWeatherChipGuard      = b.blocksWeatherChipGuard;
        this.negatesWeather              = b.negatesWeather;
        this.ignoresBurnAttackPenalty    = b.ignoresBurnAttackPenalty;
        this.invertsPoisonDamage         = b.invertsPoisonDamage;
        this.bypassesDefenderAbility     = b.bypassesDefenderAbility;
        this.ignorableByMoldBreaker      = b.ignorableByMoldBreaker;
        this.overridesContactFalse       = b.overridesContactFalse;
    }

    // ── Legacy Constructors & Factories (Backward Compatible) ─────────────────

    public Ability(String name, IEffect onEntry) {
        this(name, onEntry, NEVER, NEVER);
    }

    public Ability(String name, IEffect onEntry,
                   ICondition<Battle> blocksOhko,
                   ICondition<Battle> survivesLethalHit) {
        this(legacyBuilder(toSlug(name), name, "", onEntry, blocksOhko, survivesLethalHit,
            onEntry != NoEffect.INSTANCE || blocksOhko != NEVER || survivesLethalHit != NEVER));
    }

    public static Ability active(String slug, String name, String shortEffect,
                                 IEffect onEntry,
                                 ICondition<Battle> blocksOhko,
                                 ICondition<Battle> survivesLethalHit) {
        return legacyBuilder(slug, name, shortEffect, onEntry, blocksOhko, survivesLethalHit, true).build();
    }

    public static Ability passive(String slug, String name, String shortEffect) {
        return builder(slug, name, shortEffect).active(false).build();
    }

    public static Ability weatherSuppressing(String slug, String name, String shortEffect) {
        return builder(slug, name, shortEffect).active(true).negatesWeather(true).build();
    }

    public static Builder builder(String slug, String name, String shortEffect) {
        return new Builder(slug, name, shortEffect);
    }

    private static Builder legacyBuilder(String slug, String name, String shortEffect,
                                         IEffect onEntry,
                                         ICondition<Battle> blocksOhko,
                                         ICondition<Battle> survivesLethalHit,
                                         boolean active) {
        Objects.requireNonNull(onEntry, "onEntry must not be null");
        Objects.requireNonNull(blocksOhko, "blocksOhko must not be null");
        Objects.requireNonNull(survivesLethalHit, "survivesLethalHit must not be null");
        Builder b = builder(slug, name, shortEffect).active(active);
        b.legacyOnEntry = onEntry;
        b.legacyBlocksOhko = blocksOhko;
        b.legacySurvivesLethalHit = survivesLethalHit;
        if (onEntry != NoEffect.INSTANCE) {
            b.onEntryHook = ctx -> onEntry.apply(ctx.battle());
        }
        if (blocksOhko != NEVER) {
            b.blocksOhkoGuard = ctx -> blocksOhko.check(ctx.battle());
        }
        if (survivesLethalHit != NEVER) {
            b.survivesLethalHitGuard = ctx -> survivesLethalHit.check(ctx.battle());
        }
        return b;
    }

    private static String toSlug(String displayName) {
        Objects.requireNonNull(displayName, "name must not be null");
        return displayName.trim().toLowerCase(Locale.ROOT).replace(' ', '-');
    }

    // ── Metadata & Legacy Accessors ───────────────────────────────────────────

    public String             getSlug()              { return slug; }
    public String             getName()              { return name; }
    public String             getShortEffect()       { return shortEffect; }
    public boolean            isActive()             { return active; }
    public boolean            isPassive()            { return !active; }
    public IEffect            getOnEntry()           { return legacyOnEntry; }
    public ICondition<Battle> getBlocksOhko()        { return legacyBlocksOhko; }
    public ICondition<Battle> getSurvivesLethalHit() { return legacySurvivesLethalHit; }

    // ── Holder-Aware Hook Invocations ─────────────────────────────────────────

    public void onEntry(AbilityContext ctx) {
        onEntryHook.onEntry(ctx);
    }

    public void onSwitchOut(AbilityContext ctx) {
        onSwitchOutHook.onSwitchOut(ctx);
    }

    public void onEndOfTurn(AbilityContext ctx) {
        onEndOfTurnHook.onEndOfTurn(ctx);
    }

    public boolean onIncomingMoveIntercept(AbilityContext ctx, MoveContext move) {
        return onIncomingMoveInterceptHook.onIncomingMoveIntercept(ctx, move);
    }

    public double modifyEffectiveStat(Battler holder, Stat stat, Weather effectiveWeather, double value) {
        return effectiveStatModifier.modify(holder, stat, effectiveWeather, value);
    }

    public double modifyOutgoingPower(AbilityContext ctx, MoveContext move, double basePower) {
        return outgoingPowerModifier.modify(ctx, move, basePower);
    }

    public double modifyOutgoingDamage(AbilityContext ctx, MoveContext move, double damage) {
        return outgoingDamageModifier.modify(ctx, move, damage);
    }

    public double modifyIncomingDamage(AbilityContext ctx, MoveContext move, double damage) {
        return incomingDamageModifier.modify(ctx, move, damage);
    }

    public double modifyStab(AbilityContext ctx, MoveContext move, double stab) {
        return stabModifier.modify(ctx, move, stab);
    }

    public double modifyCritMultiplier(AbilityContext ctx, MoveContext move, double critMultiplier) {
        return critMultiplierModifier.modify(ctx, move, critMultiplier);
    }

    public double modifyAccuracy(AbilityContext ctx, MoveContext move, double accuracyMultiplier) {
        return accuracyModifier.modify(ctx, move, accuracyMultiplier);
    }

    public boolean blocksOhko(AbilityContext ctx) {
        return blocksOhkoGuard.test(ctx);
    }

    public boolean survivesLethalHit(AbilityContext ctx) {
        return survivesLethalHitGuard.test(ctx);
    }

    public boolean blocksStatus(AbilityContext ctx, MajorStatus status) {
        return blocksStatusGuard.blocks(ctx, status);
    }

    public void onStatusInflicted(AbilityContext ctx, MajorStatus status, Battler source) {
        onStatusInflictedHook.onStatusInflicted(ctx, status, source);
    }

    public boolean blocksFlinch(AbilityContext ctx) {
        return blocksFlinchGuard.test(ctx);
    }

    public boolean blocksStatDrop(AbilityContext ctx, StatChangeContext statChange) {
        return blocksStatDropGuard.blocks(ctx, statChange);
    }

    public void onContactTaken(AbilityContext ctx, MoveContext move) {
        onContactTakenHook.onContactTaken(ctx, move);
    }

    public void onHitDealt(AbilityContext ctx, MoveContext move, int damageDealt) {
        onHitDealtHook.onHitDealt(ctx, move, damageDealt);
    }

    public boolean blocksWeatherChip(Battler holder, Weather weather) {
        return blocksWeatherChipGuard.blocksChip(holder, weather);
    }

    public boolean negatesWeather()               { return negatesWeather; }
    public boolean ignoresBurnAttackPenalty()     { return ignoresBurnAttackPenalty; }
    public boolean invertsPoisonDamage()          { return invertsPoisonDamage; }
    public boolean bypassesDefenderAbility()      { return bypassesDefenderAbility; }
    public boolean isIgnorableByMoldBreaker()     { return ignorableByMoldBreaker; }
    public boolean overridesContactFalse()        { return overridesContactFalse; }

    // ── Immutable Builder ─────────────────────────────────────────────────────

    public static final class Builder {
        private final String       slug;
        private final String       name;
        private final String       shortEffect;
        private boolean            active                      = true;
        private IEffect            legacyOnEntry               = NoEffect.INSTANCE;
        private ICondition<Battle> legacyBlocksOhko            = NEVER;
        private ICondition<Battle> legacySurvivesLethalHit     = NEVER;
        private EntryHook          onEntryHook                 = NO_ENTRY;
        private SwitchOutHook      onSwitchOutHook             = NO_SWITCH_OUT;
        private EndOfTurnHook      onEndOfTurnHook             = NO_END_OF_TURN;
        private InterceptHook      onIncomingMoveInterceptHook = NO_INTERCEPT;
        private StatModifier       effectiveStatModifier       = IDENTITY_STAT;
        private PowerModifier      outgoingPowerModifier       = IDENTITY_POWER;
        private DamageModifier     outgoingDamageModifier      = IDENTITY_DAMAGE;
        private DamageModifier     incomingDamageModifier      = IDENTITY_DAMAGE;
        private DamageModifier     stabModifier                = IDENTITY_DAMAGE;
        private DamageModifier     critMultiplierModifier      = IDENTITY_DAMAGE;
        private AccuracyModifier   accuracyModifier            = IDENTITY_ACCURACY;
        private HolderGuard        blocksOhkoGuard             = NEVER_GUARD;
        private HolderGuard        survivesLethalHitGuard      = NEVER_GUARD;
        private StatusGuard        blocksStatusGuard           = NO_STATUS_GUARD;
        private StatusReaction     onStatusInflictedHook       = NO_STATUS_REACT;
        private HolderGuard        blocksFlinchGuard           = NEVER_GUARD;
        private StatDropGuard      blocksStatDropGuard         = NO_STAT_GUARD;
        private ContactHook        onContactTakenHook          = NO_CONTACT;
        private HitDealtHook       onHitDealtHook              = NO_HIT_DEALT;
        private WeatherChipGuard   blocksWeatherChipGuard      = NO_CHIP_GUARD;
        private boolean            negatesWeather              = false;
        private boolean            ignoresBurnAttackPenalty    = false;
        private boolean            invertsPoisonDamage         = false;
        private boolean            bypassesDefenderAbility     = false;
        private boolean            ignorableByMoldBreaker      = false;
        private boolean            overridesContactFalse       = false;

        private Builder(String slug, String name, String shortEffect) {
            this.slug        = Objects.requireNonNull(slug, "slug must not be null");
            this.name        = Objects.requireNonNull(name, "name must not be null");
            this.shortEffect = shortEffect == null ? "" : shortEffect;
        }

        public Builder active(boolean active) {
            this.active = active;
            return this;
        }

        public Builder onEntry(EntryHook hook) {
            this.onEntryHook = Objects.requireNonNull(hook);
            this.legacyOnEntry = battle -> hook.onEntry(
                new AbilityContext(battle, battle.getAttacker(), battle.getDefender()));
            return this;
        }

        public Builder onSwitchOut(SwitchOutHook hook) {
            this.onSwitchOutHook = Objects.requireNonNull(hook);
            return this;
        }

        public Builder onEndOfTurn(EndOfTurnHook hook) {
            this.onEndOfTurnHook = Objects.requireNonNull(hook);
            return this;
        }

        public Builder onIncomingMoveIntercept(InterceptHook hook) {
            this.onIncomingMoveInterceptHook = Objects.requireNonNull(hook);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder modifyEffectiveStat(StatModifier mod) {
            this.effectiveStatModifier = Objects.requireNonNull(mod);
            return this;
        }

        public Builder modifyOutgoingPower(PowerModifier mod) {
            this.outgoingPowerModifier = Objects.requireNonNull(mod);
            return this;
        }

        public Builder modifyOutgoingDamage(DamageModifier mod) {
            this.outgoingDamageModifier = Objects.requireNonNull(mod);
            return this;
        }

        public Builder modifyIncomingDamage(DamageModifier mod) {
            this.incomingDamageModifier = Objects.requireNonNull(mod);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder modifyStab(DamageModifier mod) {
            this.stabModifier = Objects.requireNonNull(mod);
            return this;
        }

        public Builder modifyCritMultiplier(DamageModifier mod) {
            this.critMultiplierModifier = Objects.requireNonNull(mod);
            return this;
        }

        public Builder modifyAccuracy(AccuracyModifier mod) {
            this.accuracyModifier = Objects.requireNonNull(mod);
            return this;
        }

        public Builder blocksOhko(HolderGuard guard) {
            this.blocksOhkoGuard = Objects.requireNonNull(guard);
            this.legacyBlocksOhko = battle -> guard.test(
                new AbilityContext(battle, battle.getDefender(), battle.getAttacker()));
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder survivesLethalHit(HolderGuard guard) {
            this.survivesLethalHitGuard = Objects.requireNonNull(guard);
            this.legacySurvivesLethalHit = battle -> guard.test(
                new AbilityContext(battle, battle.getDefender(), battle.getAttacker()));
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder blocksStatus(StatusGuard guard) {
            this.blocksStatusGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder onStatusInflicted(StatusReaction reaction) {
            this.onStatusInflictedHook = Objects.requireNonNull(reaction);
            return this;
        }

        public Builder blocksFlinch(HolderGuard guard) {
            this.blocksFlinchGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder blocksStatDrop(StatDropGuard guard) {
            this.blocksStatDropGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder onContactTaken(ContactHook hook) {
            this.onContactTakenHook = Objects.requireNonNull(hook);
            return this;
        }

        public Builder onHitDealt(HitDealtHook hook) {
            this.onHitDealtHook = Objects.requireNonNull(hook);
            return this;
        }

        public Builder blocksWeatherChip(WeatherChipGuard guard) {
            this.blocksWeatherChipGuard = Objects.requireNonNull(guard);
            return this;
        }

        public Builder negatesWeather(boolean negatesWeather) {
            this.negatesWeather = negatesWeather;
            return this;
        }

        public Builder ignoresBurnAttackPenalty(boolean ignores) {
            this.ignoresBurnAttackPenalty = ignores;
            return this;
        }

        public Builder invertsPoisonDamage(boolean inverts) {
            this.invertsPoisonDamage = inverts;
            return this;
        }

        public Builder bypassesDefenderAbility(boolean bypasses) {
            this.bypassesDefenderAbility = bypasses;
            return this;
        }

        public Builder ignorableByMoldBreaker(boolean ignorable) {
            this.ignorableByMoldBreaker = ignorable;
            return this;
        }

        public Builder overridesContactFalse(boolean overrides) {
            this.overridesContactFalse = overrides;
            return this;
        }

        public Ability build() {
            return new Ability(this);
        }
    }
}
