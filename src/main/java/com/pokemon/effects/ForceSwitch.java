package com.pokemon.effects;

import com.pokemon.api.IEffect;
import com.pokemon.api.ITarget;
import com.pokemon.battle.Battle;
import com.pokemon.battle.Battler;
import com.pokemon.battle.Party;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Forces the target side to switch its active Pokémon to a conscious bench
 * teammate, choosing via {@link Battle}'s seeded RNG when multiple teammates
 * are available.
 */
public class ForceSwitch implements IEffect
{
    private final ITarget target;

    public ForceSwitch(ITarget target)
    {
        this.target = Objects.requireNonNull(target, "target must not be null");
    }

    @Override
    public void apply(Battle battle)
    {
        Objects.requireNonNull(battle, "battle must not be null");
        Party party = battle.getParty(target);
        List<Battler> members = party.getMembers();
        int activeIndex = party.getActiveIndex();

        List<Integer> healthyIndices = new ArrayList<>();
        for (int i = 0; i < members.size(); i++)
        {
            if (i != activeIndex && !members.get(i).isFainted())
            {
                healthyIndices.add(i);
            }
        }

        if (healthyIndices.isEmpty())
        {
            System.out.println("  But it failed!");
            return;
        }

        int chosenIndex = healthyIndices.size() == 1
            ? healthyIndices.get(0)
            : healthyIndices.get(battle.nextInt(healthyIndices.size()));
        battle.switchTarget(target, chosenIndex);
        Battler draggedOut = party.getActive();
        System.out.println("  " + draggedOut.getName() + " was dragged out!");
    }
}
