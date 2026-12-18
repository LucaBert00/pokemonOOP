package com.pokemon.battle;

import com.pokemon.effects.MoveCategory;
import java.util.Objects;

/**
 * Canonical Gen IX battle-wide weather condition (ADR-0004).
 * Encapsulates announcements, expiry text, damage/stat multipliers, and chip rules
 * so callers stay branch-free.
 */
public enum Weather
{
    NONE(
        "The weather returned to normal!",
        ""
    ),
    SUN(
        "The sunlight turned harsh!",
        "The harsh sunlight faded."
    )
    {
        @Override
        public double damageMultiplier(Element moveElement)
        {
            if (moveElement == Element.FIRE)
            {
                return 1.5;
            }
            if (moveElement == Element.WATER)
            {
                return 0.5;
            }
            return 1.0;
        }
    },
    RAIN(
        "It started to rain!",
        "The rain stopped."
    )
    {
        @Override
        public double damageMultiplier(Element moveElement)
        {
            if (moveElement == Element.WATER)
            {
                return 1.5;
            }
            if (moveElement == Element.FIRE)
            {
                return 0.5;
            }
            return 1.0;
        }
    },
    SANDSTORM(
        "A sandstorm kicked up!",
        "The sandstorm subsided."
    )
    {
        @Override
        public double defenseMultiplier(Battler defender, MoveCategory category)
        {
            if (category == MoveCategory.SPECIAL && defender.hasElement(Element.ROCK))
            {
                return 1.5;
            }
            return 1.0;
        }

        @Override
        public boolean dealsChipDamage(Battler battler)
        {
            if (battler.getAbility().blocksWeatherChip(battler, SANDSTORM))
            {
                return false;
            }
            return !battler.hasElement(Element.ROCK)
                && !battler.hasElement(Element.GROUND)
                && !battler.hasElement(Element.STEEL);
        }

        @Override
        public String chipMessage(Battler battler, int dmg)
        {
            return battler.getName() + " is buffeted by the sandstorm! (-" + dmg + " HP)";
        }
    },
    SNOW(
        "It started to snow!",
        "The snow stopped."
    )
    {
        @Override
        public double defenseMultiplier(Battler defender, MoveCategory category)
        {
            if (category == MoveCategory.PHYSICAL && defender.hasElement(Element.ICE))
            {
                return 1.5;
            }
            return 1.0;
        }
    };

    /** Canonical finite weather lifespan in rounds (ADR-0004). */
    public static final int DEFAULT_DURATION = 5;

    private final String announcement;
    private final String expiryMessage;

    Weather(String announcement, String expiryMessage)
    {
        this.announcement  = Objects.requireNonNull(announcement,  "announcement must not be null");
        this.expiryMessage = Objects.requireNonNull(expiryMessage, "expiryMessage must not be null");
    }

    public String announcement()
    {
        return announcement;
    }

    public String expiryMessage()
    {
        return expiryMessage;
    }

    /** Offensive move-element damage multiplier (SUN: Fire 1.5x / Water 0.5x; RAIN: Water 1.5x / Fire 0.5x). */
    public double damageMultiplier(Element moveElement)
    {
        return 1.0;
    }

    /** Defensive stat multiplier (SANDSTORM: Rock 1.5x Sp. Def; SNOW: Ice 1.5x Def). */
    public double defenseMultiplier(Battler defender, MoveCategory category)
    {
        return 1.0;
    }

    /** True when this weather deals 1/16 max-HP end-of-round chip to the given battler. */
    public boolean dealsChipDamage(Battler battler)
    {
        return false;
    }

    /** Canonical end-of-round chip log message. */
    public String chipMessage(Battler battler, int dmg)
    {
        return "";
    }
}
