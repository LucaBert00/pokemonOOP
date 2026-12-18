package com.pokemon.battle;

import com.pokemon.api.IMove;
import java.util.Objects;

/**
 * Immutable per-battler declarative Move Queue entry (Okhravi TRANSCRIPT-02 31:49; ADR-0004 §5).
 * {@link #NONE} is the Null Object sentinel indicating no queued follow-up action.
 */
public final class PendingAction
{
    public enum Phase
    {
        NONE,
        CHARGE,
        RECHARGE,
        SEMI_INVULNERABLE
    }

    private static final IMove NO_OP_MOVE = battle -> { };

    public static final PendingAction NONE =
        new PendingAction(Phase.NONE, NO_OP_MOVE, InvulnerabilityState.NONE);

    private final Phase                phase;
    private final IMove                move;
    private final InvulnerabilityState invulnerabilityState;

    private PendingAction(Phase phase, IMove move, InvulnerabilityState invulnerabilityState)
    {
        this.phase                = Objects.requireNonNull(phase, "phase must not be null");
        this.move                 = Objects.requireNonNull(move, "move must not be null");
        this.invulnerabilityState = Objects.requireNonNull(invulnerabilityState, "invulnerabilityState must not be null");
    }

    /** Queues a Turn-2 release move for a Charge move (e.g. Solar Beam). */
    public static PendingAction charge(IMove releaseMove)
    {
        return new PendingAction(Phase.CHARGE, releaseMove, InvulnerabilityState.NONE);
    }

    /** Queues a mandatory Turn-2 recharge action (e.g. Hyper Beam, Giga Impact). */
    public static PendingAction recharge(IMove rechargeMove)
    {
        return new PendingAction(Phase.RECHARGE, rechargeMove, InvulnerabilityState.NONE);
    }

    /** Queues a Turn-2 strike with a semi-invulnerable Turn-1 state (Fly, Dig, Dive). */
    public static PendingAction semiInvulnerable(InvulnerabilityState state, IMove releaseMove)
    {
        Objects.requireNonNull(state, "state must not be null");
        if (state == InvulnerabilityState.NONE)
        {
            throw new IllegalArgumentException("semiInvulnerable requires a non-NONE InvulnerabilityState");
        }
        return new PendingAction(Phase.SEMI_INVULNERABLE, releaseMove, state);
    }

    public boolean isPresent()
    {
        return phase != Phase.NONE;
    }

    public Phase getPhase()
    {
        return phase;
    }

    public IMove getMove()
    {
        return move;
    }

    public InvulnerabilityState getInvulnerabilityState()
    {
        return invulnerabilityState;
    }
}
