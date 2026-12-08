package com.pokemon.effects;

import com.pokemon.battle.Battler;

/**
 * Classifies whether a move scales off physical (Attack / Defense),
 * special (Sp. Attack / Sp. Defense), or non-damaging status rules.
 */
public enum MoveCategory {
    PHYSICAL {
        @Override
        public int attackStat(Battler attacker) {
            return attacker.getAttack();
        }

        @Override
        public int defenseStat(Battler defender) {
            return defender.getDefense();
        }
    },
    SPECIAL {
        @Override
        public int attackStat(Battler attacker) {
            return attacker.getSpAttack();
        }

        @Override
        public int defenseStat(Battler defender) {
            return defender.getSpDefense();
        }
    },
    STATUS {
        @Override
        public int attackStat(Battler attacker) {
            throw new UnsupportedOperationException("Status moves do not use an attack stat");
        }

        @Override
        public int defenseStat(Battler defender) {
            throw new UnsupportedOperationException("Status moves do not use a defense stat");
        }
    };

    public abstract int attackStat(Battler attacker);

    public abstract int defenseStat(Battler defender);
}
