package com.pokemon.abilities;

import com.pokemon.api.ICondition;
import com.pokemon.api.IEffect;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Element;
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
public final class Ability
{
    // ── Typed Holder-Aware Functional Interfaces (ADR-0005) ───────────────────

    @FunctionalInterface
    public interface EntryHook
    {
        void onEntry(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface SwitchOutHook
    {
        void onSwitchOut(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface EndOfTurnHook
    {
        void onEndOfTurn(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface InterceptHook
    {
        /** Returns true when the incoming move is blocked or absorbed. */
        boolean onIncomingMoveIntercept(AbilityContext ctx, MoveContext move);
    }

    @FunctionalInterface
    public interface PriorityModifier
    {
        int modify(AbilityContext ctx, MoveContext move, int priority);
    }

    @FunctionalInterface
    public interface PriorityGuard
    {
        boolean blocks(AbilityContext ctx, MoveContext move, int priority);
    }

    @FunctionalInterface
    public interface ElementModifier
    {
        Element modify(AbilityContext ctx, MoveContext move);
    }

    @FunctionalInterface
    public interface StatModifier
    {
        double modify(Battler holder, Stat stat, Weather effectiveWeather, double value);
    }

    @FunctionalInterface
    public interface PowerModifier
    {
        double modify(AbilityContext ctx, MoveContext move, double basePower);
    }

    @FunctionalInterface
    public interface DamageModifier
    {
        double modify(AbilityContext ctx, MoveContext move, double damage);
    }

    @FunctionalInterface
    public interface CritStageModifier
    {
        int modify(AbilityContext ctx, MoveContext move, int critStage);
    }

    @FunctionalInterface
    public interface AccuracyModifier
    {
        double modify(AbilityContext ctx, MoveContext move, double accuracyMultiplier);
    }

    @FunctionalInterface
    public interface HolderGuard
    {
        boolean test(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface MoveGuard
    {
        boolean test(AbilityContext ctx, MoveContext move);
    }

    @FunctionalInterface
    public interface StatusGuard
    {
        boolean blocks(AbilityContext ctx, MajorStatus status);
    }

    @FunctionalInterface
    public interface StatusReaction
    {
        void onStatusInflicted(AbilityContext ctx, MajorStatus status, Battler source);
    }

    @FunctionalInterface
    public interface StatDropGuard
    {
        boolean blocks(AbilityContext ctx, StatChangeContext statChange);
    }

    @FunctionalInterface
    public interface StatStageDeltaModifier
    {
        int modify(AbilityContext ctx, StatChangeContext statChange, int delta);
    }

    @FunctionalInterface
    public interface StatDropReaction
    {
        void onStatDrop(AbilityContext ctx, StatChangeContext statChange);
    }

    @FunctionalInterface
    public interface FlinchReaction
    {
        void onFlinch(AbilityContext ctx);
    }

    @FunctionalInterface
    public interface ContactHook
    {
        void onContactTaken(AbilityContext ctx, MoveContext move);
    }

    @FunctionalInterface
    public interface ContactDealtHook
    {
        void onContactDealt(AbilityContext ctx, MoveContext move);
    }

    @FunctionalInterface
    public interface HitDealtHook
    {
        void onHitDealt(AbilityContext ctx, MoveContext move, int damageDealt);
    }

    @FunctionalInterface
    public interface HitTakenHook
    {
        void onHitTaken(AbilityContext ctx, MoveContext move, int damageDealt,
                        boolean criticalHit, int hpBeforeHit);
    }

    @FunctionalInterface
    public interface KoDealtHook
    {
        void onKoDealt(AbilityContext ctx, MoveContext move);
    }

    @FunctionalInterface
    public interface FaintFromHitHook
    {
        void onFaintFromHit(AbilityContext ctx, MoveContext move, int hpBeforeHit);
    }

    @FunctionalInterface
    public interface WeatherChipGuard
    {
        boolean blocksChip(Battler holder, Weather weather);
    }

    @FunctionalInterface
    public interface TypeImmunityBypass
    {
        boolean bypasses(AbilityContext ctx, Element moveElement, Element defenderElement);
    }

    @FunctionalInterface
    public interface StatusTypeImmunityBypass
    {
        boolean bypasses(AbilityContext ctx, MajorStatus status);
    }

    @FunctionalInterface
    public interface ActionGate
    {
        boolean canAct(AbilityContext ctx);
    }

    // ── Shared Null-Object Sentinels ──────────────────────────────────────────

    /** Shared always-false legacy passive guard predicate. */
    public static final ICondition<Battle> NEVER = battle -> false;

    public static final EntryHook                NO_ENTRY               = ctx -> { };
    public static final SwitchOutHook            NO_SWITCH_OUT          = ctx -> { };
    public static final EndOfTurnHook            NO_END_OF_TURN         = ctx -> { };
    public static final InterceptHook            NO_INTERCEPT           = (ctx, move) -> false;
    public static final PriorityModifier         IDENTITY_PRIORITY      = (ctx, move, p) -> p;
    public static final PriorityGuard            NO_PRIORITY_GUARD      = (ctx, move, p) -> false;
    public static final ElementModifier          IDENTITY_ELEMENT       = (ctx, move) -> move.moveElement();
    public static final StatModifier             IDENTITY_STAT          = (h, s, w, v) -> v;
    public static final PowerModifier            IDENTITY_POWER         = (ctx, move, p) -> p;
    public static final DamageModifier           IDENTITY_DAMAGE        = (ctx, move, d) -> d;
    public static final CritStageModifier        IDENTITY_CRIT_STAGE    = (ctx, move, c) -> c;
    public static final AccuracyModifier         IDENTITY_ACCURACY      = (ctx, move, a) -> a;
    public static final HolderGuard              NEVER_GUARD            = ctx -> false;
    public static final MoveGuard                NEVER_MOVE_GUARD       = (ctx, move) -> false;
    public static final StatusGuard              NO_STATUS_GUARD        = (ctx, status) -> false;
    public static final StatusReaction           NO_STATUS_REACT        = (ctx, status, source) -> { };
    public static final StatDropGuard            NO_STAT_GUARD          = (ctx, sc) -> false;
    public static final StatStageDeltaModifier   IDENTITY_STAGE_DELTA   = (ctx, sc, d) -> d;
    public static final StatDropReaction         NO_STAT_DROP_REACT     = (ctx, sc) -> { };
    public static final FlinchReaction           NO_FLINCH_REACT        = ctx -> { };
    public static final ContactHook              NO_CONTACT             = (ctx, move) -> { };
    public static final ContactDealtHook         NO_CONTACT_DEALT       = (ctx, move) -> { };
    public static final HitDealtHook             NO_HIT_DEALT           = (ctx, move, dmg) -> { };
    public static final HitTakenHook             NO_HIT_TAKEN           = (ctx, move, dmg, crit, hp) -> { };
    public static final KoDealtHook              NO_KO_DEALT            = (ctx, move) -> { };
    public static final FaintFromHitHook         NO_FAINT_FROM_HIT      = (ctx, move, hp) -> { };
    public static final WeatherChipGuard         NO_CHIP_GUARD          = (h, w) -> false;
    public static final TypeImmunityBypass       NO_TYPE_BYPASS         = (ctx, m, d) -> false;
    public static final StatusTypeImmunityBypass NO_STATUS_TYPE_BYPASS  = (ctx, s) -> false;
    public static final ActionGate               ALWAYS_CAN_ACT         = ctx -> true;

    public static final Ability NONE = builder("none", "None", "").active(false).build();

    // ── Fields ────────────────────────────────────────────────────────────────

    private final String             slug;
    private final String             name;
    private final String             shortEffect;
    private final boolean            active;

    // Legacy Fase 4/5 adapters (delegating to holder-aware hooks when set)
    private final IEffect            legacyOnEntry;
    private final ICondition<Battle> legacyBlocksOhko;
    private final ICondition<Battle> legacySurvivesLethalHit;

    // Holder-aware hooks (ADR-0005 Families 1–10)
    private final EntryHook                onEntryHook;
    private final SwitchOutHook            onSwitchOutHook;
    private final EndOfTurnHook            onEndOfTurnHook;
    private final InterceptHook            onIncomingMoveInterceptHook;
    private final PriorityModifier         priorityModifier;
    private final PriorityGuard            blocksIncomingPriorityGuard;
    private final ActionGate               canActThisTurnGate;
    private final MoveGuard                actsLastInBracketGuard;
    private final ElementModifier          moveElementModifier;
    private final StatModifier             effectiveStatModifier;
    private final PowerModifier            outgoingPowerModifier;
    private final DamageModifier           outgoingDamageModifier;
    private final DamageModifier           incomingDamageModifier;
    private final DamageModifier           stabModifier;
    private final CritStageModifier        critStageModifier;
    private final DamageModifier           critMultiplierModifier;
    private final HolderGuard              blocksCritGuard;
    private final AccuracyModifier         accuracyModifier;
    private final MoveGuard                bypassesAccuracyGuard;
    private final HolderGuard              ignoresEvasionGuard;
    private final TypeImmunityBypass       typeImmunityBypass;
    private final StatusTypeImmunityBypass statusTypeImmunityBypass;
    private final HolderGuard              ignoresTargetStatStagesGuard;
    private final HolderGuard              ignoresAttackerStatStagesGuard;
    private final HolderGuard              blocksOhkoGuard;
    private final HolderGuard              survivesLethalHitGuard;
    private final HolderGuard              blocksIndirectDamageGuard;
    private final HolderGuard              blocksRecoilGuard;
    private final HolderGuard              invertsDrainGuard;
    private final HolderGuard              blocksExplosionGuard;
    private final double                   secondaryChanceMultiplier;
    private final HolderGuard              blocksSecondaryEffectsGuard;
    private final HolderGuard              suppressesSecondaryEffectsGuard;
    private final StatusGuard              blocksStatusGuard;
    private final StatusReaction           onStatusInflictedHook;
    private final HolderGuard              blocksFlinchGuard;
    private final FlinchReaction           onFlinchHook;
    private final StatDropGuard            blocksStatDropGuard;
    private final StatStageDeltaModifier   statStageDeltaModifier;
    private final StatDropReaction         onStatDropHook;
    private final ContactHook              onContactTakenHook;
    private final ContactDealtHook         onContactDealtHook;
    private final HitDealtHook             onHitDealtHook;
    private final HitTakenHook             onHitTakenHook;
    private final KoDealtHook              onKoDealtHook;
    private final FaintFromHitHook         onFaintFromHitHook;
    private final WeatherChipGuard         blocksWeatherChipGuard;

    private final int     extraPpCost;
    private final boolean negatesWeather;
    private final boolean ignoresBurnAttackPenalty;
    private final boolean invertsPoisonDamage;
    private final boolean bypassesDefenderAbility;
    private final boolean ignorableByMoldBreaker;
    private final boolean overridesContactFalse;
    private final boolean forcesMaxMultiHits;
    private final double  extraHitMultiplier;
    private final boolean halvesSleepDuration;
    private final boolean alwaysCountsAsAsleep;

    private Ability(Builder b)
    {
        this.slug                            = b.slug;
        this.name                            = b.name;
        this.shortEffect                     = b.shortEffect;
        this.active                          = b.active;
        this.legacyOnEntry                   = b.legacyOnEntry;
        this.legacyBlocksOhko                = b.legacyBlocksOhko;
        this.legacySurvivesLethalHit         = b.legacySurvivesLethalHit;
        this.onEntryHook                     = b.onEntryHook;
        this.onSwitchOutHook                 = b.onSwitchOutHook;
        this.onEndOfTurnHook                 = b.onEndOfTurnHook;
        this.onIncomingMoveInterceptHook     = b.onIncomingMoveInterceptHook;
        this.priorityModifier                = b.priorityModifier;
        this.blocksIncomingPriorityGuard     = b.blocksIncomingPriorityGuard;
        this.canActThisTurnGate              = b.canActThisTurnGate;
        this.actsLastInBracketGuard          = b.actsLastInBracketGuard;
        this.moveElementModifier             = b.moveElementModifier;
        this.effectiveStatModifier           = b.effectiveStatModifier;
        this.outgoingPowerModifier           = b.outgoingPowerModifier;
        this.outgoingDamageModifier          = b.outgoingDamageModifier;
        this.incomingDamageModifier          = b.incomingDamageModifier;
        this.stabModifier                    = b.stabModifier;
        this.critStageModifier               = b.critStageModifier;
        this.critMultiplierModifier          = b.critMultiplierModifier;
        this.blocksCritGuard                 = b.blocksCritGuard;
        this.accuracyModifier                = b.accuracyModifier;
        this.bypassesAccuracyGuard           = b.bypassesAccuracyGuard;
        this.ignoresEvasionGuard             = b.ignoresEvasionGuard;
        this.typeImmunityBypass              = b.typeImmunityBypass;
        this.statusTypeImmunityBypass        = b.statusTypeImmunityBypass;
        this.ignoresTargetStatStagesGuard    = b.ignoresTargetStatStagesGuard;
        this.ignoresAttackerStatStagesGuard  = b.ignoresAttackerStatStagesGuard;
        this.blocksOhkoGuard                 = b.blocksOhkoGuard;
        this.survivesLethalHitGuard          = b.survivesLethalHitGuard;
        this.blocksIndirectDamageGuard       = b.blocksIndirectDamageGuard;
        this.blocksRecoilGuard               = b.blocksRecoilGuard;
        this.invertsDrainGuard               = b.invertsDrainGuard;
        this.blocksExplosionGuard            = b.blocksExplosionGuard;
        this.secondaryChanceMultiplier       = b.secondaryChanceMultiplier;
        this.blocksSecondaryEffectsGuard     = b.blocksSecondaryEffectsGuard;
        this.suppressesSecondaryEffectsGuard = b.suppressesSecondaryEffectsGuard;
        this.blocksStatusGuard               = b.blocksStatusGuard;
        this.onStatusInflictedHook           = b.onStatusInflictedHook;
        this.blocksFlinchGuard               = b.blocksFlinchGuard;
        this.onFlinchHook                    = b.onFlinchHook;
        this.blocksStatDropGuard             = b.blocksStatDropGuard;
        this.statStageDeltaModifier          = b.statStageDeltaModifier;
        this.onStatDropHook                  = b.onStatDropHook;
        this.onContactTakenHook              = b.onContactTakenHook;
        this.onContactDealtHook              = b.onContactDealtHook;
        this.onHitDealtHook                  = b.onHitDealtHook;
        this.onHitTakenHook                  = b.onHitTakenHook;
        this.onKoDealtHook                   = b.onKoDealtHook;
        this.onFaintFromHitHook              = b.onFaintFromHitHook;
        this.blocksWeatherChipGuard          = b.blocksWeatherChipGuard;
        this.extraPpCost                     = b.extraPpCost;
        this.negatesWeather                  = b.negatesWeather;
        this.ignoresBurnAttackPenalty        = b.ignoresBurnAttackPenalty;
        this.invertsPoisonDamage             = b.invertsPoisonDamage;
        this.bypassesDefenderAbility         = b.bypassesDefenderAbility;
        this.ignorableByMoldBreaker          = b.ignorableByMoldBreaker;
        this.overridesContactFalse           = b.overridesContactFalse;
        this.forcesMaxMultiHits              = b.forcesMaxMultiHits;
        this.extraHitMultiplier              = b.extraHitMultiplier;
        this.halvesSleepDuration             = b.halvesSleepDuration;
        this.alwaysCountsAsAsleep            = b.alwaysCountsAsAsleep;
    }

    // ── Legacy Constructors & Factories ───────────────────────────────────────

    public Ability(String name, IEffect onEntry)
    {
        this(name, onEntry, NEVER, NEVER);
    }

    public Ability(String name, IEffect onEntry,
                   ICondition<Battle> blocksOhko,
                   ICondition<Battle> survivesLethalHit)
    {
        this(builder(toSlug(name), name, "")
            .active(true)
            .legacyHooks(onEntry, blocksOhko, survivesLethalHit));
    }

    public static Ability active(String slug, String name, String shortEffect,
                                 IEffect onEntry,
                                 ICondition<Battle> blocksOhko,
                                 ICondition<Battle> survivesLethalHit)
    {
        return builder(slug, name, shortEffect)
            .active(true)
            .legacyHooks(onEntry, blocksOhko, survivesLethalHit)
            .build();
    }

    public static Ability passive(String slug, String name, String shortEffect)
    {
        return builder(slug, name, shortEffect).active(false).build();
    }

    public static Ability weatherSuppressing(String slug, String name, String shortEffect)
    {
        return builder(slug, name, shortEffect).active(true).negatesWeather(true).build();
    }

    public static Builder builder(String slug, String name, String shortEffect)
    {
        return new Builder(slug, name, shortEffect);
    }

    private static String toSlug(String displayName)
    {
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

    // ── Holder-Aware Hook Invocations (Families 1–10) ─────────────────────────

    public void onEntry(AbilityContext ctx) { onEntryHook.onEntry(ctx); }
    public void onSwitchOut(AbilityContext ctx) { onSwitchOutHook.onSwitchOut(ctx); }
    public void onEndOfTurn(AbilityContext ctx) { onEndOfTurnHook.onEndOfTurn(ctx); }
    public boolean onIncomingMoveIntercept(AbilityContext ctx, MoveContext move) { return onIncomingMoveInterceptHook.onIncomingMoveIntercept(ctx, move); }
    public int modifyPriority(AbilityContext ctx, MoveContext move, int priority) { return priorityModifier.modify(ctx, move, priority); }
    public boolean blocksIncomingPriority(AbilityContext ctx, MoveContext move, int priority) { return blocksIncomingPriorityGuard.blocks(ctx, move, priority); }
    public boolean canActThisTurn(AbilityContext ctx) { return canActThisTurnGate.canAct(ctx); }
    public boolean actsLastInBracket(AbilityContext ctx, MoveContext move) { return actsLastInBracketGuard.test(ctx, move); }
    public Element modifyMoveElement(AbilityContext ctx, MoveContext move) { return moveElementModifier.modify(ctx, move); }
    public double modifyEffectiveStat(Battler holder, Stat stat, Weather effectiveWeather, double value) { return effectiveStatModifier.modify(holder, stat, effectiveWeather, value); }
    public double modifyOutgoingPower(AbilityContext ctx, MoveContext move, double basePower) { return outgoingPowerModifier.modify(ctx, move, basePower); }
    public double modifyOutgoingDamage(AbilityContext ctx, MoveContext move, double damage) { return outgoingDamageModifier.modify(ctx, move, damage); }
    public double modifyIncomingDamage(AbilityContext ctx, MoveContext move, double damage) { return incomingDamageModifier.modify(ctx, move, damage); }
    public double modifyStab(AbilityContext ctx, MoveContext move, double stab) { return stabModifier.modify(ctx, move, stab); }
    public int modifyCritStage(AbilityContext ctx, MoveContext move, int critStage) { return critStageModifier.modify(ctx, move, critStage); }
    public double modifyCritMultiplier(AbilityContext ctx, MoveContext move, double critMultiplier) { return critMultiplierModifier.modify(ctx, move, critMultiplier); }
    public boolean blocksCrit(AbilityContext ctx) { return blocksCritGuard.test(ctx); }
    public double modifyAccuracy(AbilityContext ctx, MoveContext move, double accuracyMultiplier) { return accuracyModifier.modify(ctx, move, accuracyMultiplier); }
    public boolean bypassesAccuracy(AbilityContext ctx, MoveContext move) { return bypassesAccuracyGuard.test(ctx, move); }
    public boolean ignoresEvasion(AbilityContext ctx) { return ignoresEvasionGuard.test(ctx); }
    public boolean ignoresTypeImmunity(AbilityContext ctx, Element moveElement, Element defenderElement) { return typeImmunityBypass.bypasses(ctx, moveElement, defenderElement); }
    public boolean ignoresStatusTypeImmunity(AbilityContext ctx, MajorStatus status) { return statusTypeImmunityBypass.bypasses(ctx, status); }
    public boolean ignoresTargetStatStages(AbilityContext ctx) { return ignoresTargetStatStagesGuard.test(ctx); }
    public boolean ignoresAttackerStatStages(AbilityContext ctx) { return ignoresAttackerStatStagesGuard.test(ctx); }
    public boolean blocksOhko(AbilityContext ctx) { return blocksOhkoGuard.test(ctx); }
    public boolean survivesLethalHit(AbilityContext ctx) { return survivesLethalHitGuard.test(ctx); }
    public boolean blocksIndirectDamage(AbilityContext ctx) { return blocksIndirectDamageGuard.test(ctx); }
    public boolean blocksRecoil(AbilityContext ctx) { return blocksRecoilGuard.test(ctx); }
    public boolean invertsDrain(AbilityContext ctx) { return invertsDrainGuard.test(ctx); }
    public boolean blocksExplosion(AbilityContext ctx) { return blocksExplosionGuard.test(ctx); }
    public double getSecondaryChanceMultiplier() { return secondaryChanceMultiplier; }
    public boolean blocksSecondaryEffects(AbilityContext ctx) { return blocksSecondaryEffectsGuard.test(ctx); }
    public boolean suppressesSecondaryEffects(AbilityContext ctx) { return suppressesSecondaryEffectsGuard.test(ctx); }
    public boolean blocksStatus(AbilityContext ctx, MajorStatus status) { return blocksStatusGuard.blocks(ctx, status); }
    public void onStatusInflicted(AbilityContext ctx, MajorStatus status, Battler source) { onStatusInflictedHook.onStatusInflicted(ctx, status, source); }
    public boolean blocksFlinch(AbilityContext ctx) { return blocksFlinchGuard.test(ctx); }
    public void onFlinch(AbilityContext ctx) { onFlinchHook.onFlinch(ctx); }
    public boolean blocksStatDrop(AbilityContext ctx, StatChangeContext statChange) { return blocksStatDropGuard.blocks(ctx, statChange); }
    public int modifyStatStageDelta(AbilityContext ctx, StatChangeContext statChange, int delta) { return statStageDeltaModifier.modify(ctx, statChange, delta); }
    public void onStatDrop(AbilityContext ctx, StatChangeContext statChange) { onStatDropHook.onStatDrop(ctx, statChange); }
    public void onContactTaken(AbilityContext ctx, MoveContext move) { onContactTakenHook.onContactTaken(ctx, move); }
    public void onContactDealt(AbilityContext ctx, MoveContext move) { onContactDealtHook.onContactDealt(ctx, move); }
    public void onHitDealt(AbilityContext ctx, MoveContext move, int damageDealt) { onHitDealtHook.onHitDealt(ctx, move, damageDealt); }
    public void onHitTaken(AbilityContext ctx, MoveContext move, int damageDealt, boolean criticalHit, int hpBeforeHit) { onHitTakenHook.onHitTaken(ctx, move, damageDealt, criticalHit, hpBeforeHit); }
    public void onKoDealt(AbilityContext ctx, MoveContext move) { onKoDealtHook.onKoDealt(ctx, move); }
    public void onFaintFromHit(AbilityContext ctx, MoveContext move, int hpBeforeHit) { onFaintFromHitHook.onFaintFromHit(ctx, move, hpBeforeHit); }
    public boolean blocksWeatherChip(Battler holder, Weather weather) { return blocksWeatherChipGuard.blocksChip(holder, weather); }

    public int     getExtraPpCost()           { return extraPpCost; }
    public boolean negatesWeather()           { return negatesWeather; }
    public boolean ignoresBurnAttackPenalty() { return ignoresBurnAttackPenalty; }
    public boolean invertsPoisonDamage()      { return invertsPoisonDamage; }
    public boolean bypassesDefenderAbility()  { return bypassesDefenderAbility; }
    public boolean isIgnorableByMoldBreaker() { return ignorableByMoldBreaker; }
    public boolean overridesContactFalse()    { return overridesContactFalse; }
    public boolean forcesMaxMultiHits()       { return forcesMaxMultiHits; }
    public double  getExtraHitMultiplier()    { return extraHitMultiplier; }
    public boolean halvesSleepDuration()      { return halvesSleepDuration; }
    public boolean alwaysCountsAsAsleep()     { return alwaysCountsAsAsleep; }

    // ── Immutable Builder ─────────────────────────────────────────────────────

    public static final class Builder
    {
        private final String             slug;
        private final String             name;
        private final String             shortEffect;
        private boolean                  active                          = true;
        private IEffect                  legacyOnEntry                   = NoEffect.INSTANCE;
        private ICondition<Battle>       legacyBlocksOhko                = NEVER;
        private ICondition<Battle>       legacySurvivesLethalHit         = NEVER;
        private EntryHook                onEntryHook                     = NO_ENTRY;
        private SwitchOutHook            onSwitchOutHook                 = NO_SWITCH_OUT;
        private EndOfTurnHook            onEndOfTurnHook                 = NO_END_OF_TURN;
        private InterceptHook            onIncomingMoveInterceptHook     = NO_INTERCEPT;
        private PriorityModifier         priorityModifier                = IDENTITY_PRIORITY;
        private PriorityGuard            blocksIncomingPriorityGuard     = NO_PRIORITY_GUARD;
        private ActionGate               canActThisTurnGate              = ALWAYS_CAN_ACT;
        private MoveGuard                actsLastInBracketGuard          = NEVER_MOVE_GUARD;
        private ElementModifier          moveElementModifier             = IDENTITY_ELEMENT;
        private StatModifier             effectiveStatModifier           = IDENTITY_STAT;
        private PowerModifier            outgoingPowerModifier           = IDENTITY_POWER;
        private DamageModifier           outgoingDamageModifier          = IDENTITY_DAMAGE;
        private DamageModifier           incomingDamageModifier          = IDENTITY_DAMAGE;
        private DamageModifier           stabModifier                    = IDENTITY_DAMAGE;
        private CritStageModifier        critStageModifier               = IDENTITY_CRIT_STAGE;
        private DamageModifier           critMultiplierModifier          = IDENTITY_DAMAGE;
        private HolderGuard              blocksCritGuard                 = NEVER_GUARD;
        private AccuracyModifier         accuracyModifier                = IDENTITY_ACCURACY;
        private MoveGuard                bypassesAccuracyGuard           = NEVER_MOVE_GUARD;
        private HolderGuard              ignoresEvasionGuard             = NEVER_GUARD;
        private TypeImmunityBypass       typeImmunityBypass              = NO_TYPE_BYPASS;
        private StatusTypeImmunityBypass statusTypeImmunityBypass        = NO_STATUS_TYPE_BYPASS;
        private HolderGuard              ignoresTargetStatStagesGuard    = NEVER_GUARD;
        private HolderGuard              ignoresAttackerStatStagesGuard  = NEVER_GUARD;
        private HolderGuard              blocksOhkoGuard                 = NEVER_GUARD;
        private HolderGuard              survivesLethalHitGuard          = NEVER_GUARD;
        private HolderGuard              blocksIndirectDamageGuard       = NEVER_GUARD;
        private HolderGuard              blocksRecoilGuard               = NEVER_GUARD;
        private HolderGuard              invertsDrainGuard               = NEVER_GUARD;
        private HolderGuard              blocksExplosionGuard            = NEVER_GUARD;
        private double                   secondaryChanceMultiplier       = 1.0;
        private HolderGuard              blocksSecondaryEffectsGuard     = NEVER_GUARD;
        private HolderGuard              suppressesSecondaryEffectsGuard = NEVER_GUARD;
        private StatusGuard              blocksStatusGuard               = NO_STATUS_GUARD;
        private StatusReaction           onStatusInflictedHook           = NO_STATUS_REACT;
        private HolderGuard              blocksFlinchGuard               = NEVER_GUARD;
        private FlinchReaction           onFlinchHook                    = NO_FLINCH_REACT;
        private StatDropGuard            blocksStatDropGuard             = NO_STAT_GUARD;
        private StatStageDeltaModifier   statStageDeltaModifier          = IDENTITY_STAGE_DELTA;
        private StatDropReaction         onStatDropHook                  = NO_STAT_DROP_REACT;
        private ContactHook              onContactTakenHook              = NO_CONTACT;
        private ContactDealtHook         onContactDealtHook              = NO_CONTACT_DEALT;
        private HitDealtHook             onHitDealtHook                  = NO_HIT_DEALT;
        private HitTakenHook             onHitTakenHook                  = NO_HIT_TAKEN;
        private KoDealtHook              onKoDealtHook                   = NO_KO_DEALT;
        private FaintFromHitHook         onFaintFromHitHook              = NO_FAINT_FROM_HIT;
        private WeatherChipGuard         blocksWeatherChipGuard          = NO_CHIP_GUARD;
        private int                      extraPpCost                     = 0;
        private boolean                  negatesWeather                  = false;
        private boolean                  ignoresBurnAttackPenalty        = false;
        private boolean                  invertsPoisonDamage             = false;
        private boolean                  bypassesDefenderAbility         = false;
        private boolean                  ignorableByMoldBreaker          = false;
        private boolean                  overridesContactFalse           = false;
        private boolean                  forcesMaxMultiHits              = false;
        private double                   extraHitMultiplier              = 0.0;
        private boolean                  halvesSleepDuration             = false;
        private boolean                  alwaysCountsAsAsleep            = false;

        private Builder(String slug, String name, String shortEffect)
        {
            this.slug        = Objects.requireNonNull(slug, "slug must not be null");
            this.name        = Objects.requireNonNull(name, "name must not be null");
            this.shortEffect = shortEffect == null ? "" : shortEffect;
        }

        private Builder legacyHooks(IEffect onEntry, ICondition<Battle> blocksOhko, ICondition<Battle> survivesLethalHit)
        {
            Objects.requireNonNull(onEntry, "onEntry must not be null");
            Objects.requireNonNull(blocksOhko, "blocksOhko must not be null");
            Objects.requireNonNull(survivesLethalHit, "survivesLethalHit must not be null");
            this.legacyOnEntry           = onEntry;
            this.legacyBlocksOhko        = blocksOhko;
            this.legacySurvivesLethalHit = survivesLethalHit;
            this.onEntryHook             = ctx -> onEntry.apply(ctx.battle());
            this.blocksOhkoGuard         = ctx -> blocksOhko.check(ctx.battle());
            this.survivesLethalHitGuard  = ctx -> survivesLethalHit.check(ctx.battle());
            return this;
        }

        public Builder active(boolean active) { this.active = active; return this; }

        public Builder onEntry(EntryHook hook)
        {
            this.onEntryHook = Objects.requireNonNull(hook);
            this.legacyOnEntry = battle -> hook.onEntry(
                new AbilityContext(battle, battle.getAttacker(), battle.getDefender()));
            return this;
        }

        public Builder onSwitchOut(SwitchOutHook hook) { this.onSwitchOutHook = Objects.requireNonNull(hook); return this; }
        public Builder onEndOfTurn(EndOfTurnHook hook) { this.onEndOfTurnHook = Objects.requireNonNull(hook); return this; }

        public Builder onIncomingMoveIntercept(InterceptHook hook)
        {
            this.onIncomingMoveInterceptHook = Objects.requireNonNull(hook);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder modifyPriority(PriorityModifier mod) { this.priorityModifier = Objects.requireNonNull(mod); return this; }

        public Builder blocksIncomingPriority(PriorityGuard guard)
        {
            this.blocksIncomingPriorityGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder canActThisTurn(ActionGate gate) { this.canActThisTurnGate = Objects.requireNonNull(gate); return this; }
        public Builder actsLastInBracket(MoveGuard guard) { this.actsLastInBracketGuard = Objects.requireNonNull(guard); return this; }
        public Builder modifyMoveElement(ElementModifier mod) { this.moveElementModifier = Objects.requireNonNull(mod); return this; }
        public Builder modifyEffectiveStat(StatModifier mod) { this.effectiveStatModifier = Objects.requireNonNull(mod); return this; }
        public Builder modifyOutgoingPower(PowerModifier mod) { this.outgoingPowerModifier = Objects.requireNonNull(mod); return this; }
        public Builder modifyOutgoingDamage(DamageModifier mod) { this.outgoingDamageModifier = Objects.requireNonNull(mod); return this; }

        public Builder modifyIncomingDamage(DamageModifier mod)
        {
            this.incomingDamageModifier = Objects.requireNonNull(mod);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder modifyStab(DamageModifier mod) { this.stabModifier = Objects.requireNonNull(mod); return this; }
        public Builder modifyCritStage(CritStageModifier mod) { this.critStageModifier = Objects.requireNonNull(mod); return this; }
        public Builder modifyCritMultiplier(DamageModifier mod) { this.critMultiplierModifier = Objects.requireNonNull(mod); return this; }

        public Builder blocksCrit(HolderGuard guard)
        {
            this.blocksCritGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder modifyAccuracy(AccuracyModifier mod) { this.accuracyModifier = Objects.requireNonNull(mod); return this; }
        public Builder bypassesAccuracy(MoveGuard guard) { this.bypassesAccuracyGuard = Objects.requireNonNull(guard); return this; }
        public Builder ignoresEvasion(HolderGuard guard) { this.ignoresEvasionGuard = Objects.requireNonNull(guard); return this; }
        public Builder ignoresTypeImmunity(TypeImmunityBypass bypass) { this.typeImmunityBypass = Objects.requireNonNull(bypass); return this; }
        public Builder ignoresStatusTypeImmunity(StatusTypeImmunityBypass bypass) { this.statusTypeImmunityBypass = Objects.requireNonNull(bypass); return this; }
        public Builder ignoresTargetStatStages(HolderGuard guard) { this.ignoresTargetStatStagesGuard = Objects.requireNonNull(guard); return this; }

        public Builder ignoresAttackerStatStages(HolderGuard guard)
        {
            this.ignoresAttackerStatStagesGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder blocksOhko(HolderGuard guard)
        {
            this.blocksOhkoGuard = Objects.requireNonNull(guard);
            this.legacyBlocksOhko = battle -> guard.test(
                new AbilityContext(battle, battle.getDefender(), battle.getAttacker()));
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder survivesLethalHit(HolderGuard guard)
        {
            this.survivesLethalHitGuard = Objects.requireNonNull(guard);
            this.legacySurvivesLethalHit = battle -> guard.test(
                new AbilityContext(battle, battle.getDefender(), battle.getAttacker()));
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder blocksIndirectDamage(HolderGuard guard) { this.blocksIndirectDamageGuard = Objects.requireNonNull(guard); return this; }
        public Builder blocksRecoil(HolderGuard guard) { this.blocksRecoilGuard = Objects.requireNonNull(guard); return this; }
        public Builder invertsDrain(HolderGuard guard) { this.invertsDrainGuard = Objects.requireNonNull(guard); return this; }
        public Builder blocksExplosion(HolderGuard guard) { this.blocksExplosionGuard = Objects.requireNonNull(guard); return this; }
        public Builder secondaryChanceMultiplier(double mult) { this.secondaryChanceMultiplier = mult; return this; }

        public Builder blocksSecondaryEffects(HolderGuard guard)
        {
            this.blocksSecondaryEffectsGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder suppressesSecondaryEffects(HolderGuard guard) { this.suppressesSecondaryEffectsGuard = Objects.requireNonNull(guard); return this; }

        public Builder blocksStatus(StatusGuard guard)
        {
            this.blocksStatusGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder onStatusInflicted(StatusReaction reaction) { this.onStatusInflictedHook = Objects.requireNonNull(reaction); return this; }

        public Builder blocksFlinch(HolderGuard guard)
        {
            this.blocksFlinchGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder onFlinch(FlinchReaction reaction) { this.onFlinchHook = Objects.requireNonNull(reaction); return this; }

        public Builder blocksStatDrop(StatDropGuard guard)
        {
            this.blocksStatDropGuard = Objects.requireNonNull(guard);
            this.ignorableByMoldBreaker = true;
            return this;
        }

        public Builder modifyStatStageDelta(StatStageDeltaModifier mod) { this.statStageDeltaModifier = Objects.requireNonNull(mod); return this; }
        public Builder onStatDrop(StatDropReaction reaction) { this.onStatDropHook = Objects.requireNonNull(reaction); return this; }
        public Builder onContactTaken(ContactHook hook) { this.onContactTakenHook = Objects.requireNonNull(hook); return this; }
        public Builder onContactDealt(ContactDealtHook hook) { this.onContactDealtHook = Objects.requireNonNull(hook); return this; }
        public Builder onHitDealt(HitDealtHook hook) { this.onHitDealtHook = Objects.requireNonNull(hook); return this; }
        public Builder onHitTaken(HitTakenHook hook) { this.onHitTakenHook = Objects.requireNonNull(hook); return this; }
        public Builder onKoDealt(KoDealtHook hook) { this.onKoDealtHook = Objects.requireNonNull(hook); return this; }
        public Builder onFaintFromHit(FaintFromHitHook hook) { this.onFaintFromHitHook = Objects.requireNonNull(hook); return this; }
        public Builder blocksWeatherChip(WeatherChipGuard guard) { this.blocksWeatherChipGuard = Objects.requireNonNull(guard); return this; }
        public Builder extraPpCost(int extraPpCost) { this.extraPpCost = extraPpCost; return this; }
        public Builder negatesWeather(boolean negatesWeather) { this.negatesWeather = negatesWeather; return this; }
        public Builder ignoresBurnAttackPenalty(boolean ignores) { this.ignoresBurnAttackPenalty = ignores; return this; }
        public Builder invertsPoisonDamage(boolean inverts) { this.invertsPoisonDamage = inverts; return this; }
        public Builder bypassesDefenderAbility(boolean bypasses) { this.bypassesDefenderAbility = bypasses; return this; }
        public Builder ignorableByMoldBreaker(boolean ignorable) { this.ignorableByMoldBreaker = ignorable; return this; }
        public Builder overridesContactFalse(boolean overrides) { this.overridesContactFalse = overrides; return this; }
        public Builder forcesMaxMultiHits(boolean forces) { this.forcesMaxMultiHits = forces; return this; }
        public Builder extraHitMultiplier(double mult) { this.extraHitMultiplier = mult; return this; }
        public Builder halvesSleepDuration(boolean halves) { this.halvesSleepDuration = halves; return this; }
        public Builder alwaysCountsAsAsleep(boolean asleep) { this.alwaysCountsAsAsleep = asleep; return this; }

        public Ability build()
        {
            return new Ability(this);
        }
    }
}
