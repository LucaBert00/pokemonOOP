package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.PendingAction;
import com.pokemon.targets.Attacker;
import java.util.Objects;

/**
 * Declaratively enqueues a {@link PendingAction} on the resolved target (defaulting to Attacker)
 * and optionally announces the Turn-1 preparation message (e.g. Charge or Semi-Invulnerable lift-off).
 */
public class QueuePendingAction implements IEffect
{
    private final ITarget       target;
    private final PendingAction action;
    private final String        announcementSuffix;

    public QueuePendingAction(PendingAction action)
    {
        this(new Attacker(), action, "");
    }

    public QueuePendingAction(PendingAction action, String announcementSuffix)
    {
        this(new Attacker(), action, announcementSuffix);
    }

    public QueuePendingAction(ITarget target, PendingAction action, String announcementSuffix)
    {
        this.target             = Objects.requireNonNull(target, "target must not be null");
        this.action             = Objects.requireNonNull(action, "action must not be null");
        this.announcementSuffix = announcementSuffix == null ? "" : announcementSuffix;
    }

    @Override
    public void apply(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        Battler resolved = target.resolve(battle);
        if (resolved.isFainted())
        {
            return;
        }
        resolved.setPendingAction(action);
        if (!announcementSuffix.isBlank())
        {
            System.out.println("  " + resolved.getName() + " " + announcementSuffix);
        }
    }
}
