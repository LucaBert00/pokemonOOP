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
            return attacker.getEffectiveAttack();
        }

        @Override
        public int attackStat(Battler attacker, boolean criticalHit) {
            return attacker.getEffectiveAttack(criticalHit);
        }

        @Override
        public int defenseStat(Battler defender) {
            return defender.getEffectiveDefense();
        }

        @Override
        public int defenseStat(Battler defender, boolean criticalHit) {
            return defender.getEffectiveDefense(criticalHit);
        }
    },
    SPECIAL {
        @Override
        public int attackStat(Battler attacker) {
            return attacker.getEffectiveSpAttack();
        }

        @Override
        public int attackStat(Battler attacker, boolean criticalHit) {
            return attacker.getEffectiveSpAttack(criticalHit);
        }

        @Override
        public int defenseStat(Battler defender) {
            return defender.getEffectiveSpDefense();
        }

        @Override
        public int defenseStat(Battler defender, boolean criticalHit) {
            return defender.getEffectiveSpDefense(criticalHit);
        }
    },
    STATUS {
        @Override
        public int attackStat(Battler attacker) {
            throw new UnsupportedOperationException("Status moves do not use an attack stat");
        }

        @Override
        public int attackStat(Battler attacker, boolean criticalHit) {
            throw new UnsupportedOperationException("Status moves do not use an attack stat");
        }

        @Override
        public int defenseStat(Battler defender) {
            throw new UnsupportedOperationException("Status moves do not use a defense stat");
        }

        @Override
        public int defenseStat(Battler defender, boolean criticalHit) {
            throw new UnsupportedOperationException("Status moves do not use a defense stat");
        }
    };

    public abstract int attackStat(Battler attacker);

    public abstract int attackStat(Battler attacker, boolean criticalHit);

    public abstract int defenseStat(Battler defender);

    public abstract int defenseStat(Battler defender, boolean criticalHit);

    public int offensiveStat(Battler attacker) {
        return offensiveStat(attacker, false);
    }

    public int offensiveStat(Battler attacker, boolean criticalHit) {
        return attackStat(attacker, criticalHit);
    }

    public int defensiveStat(Battler defender) {
        return defensiveStat(defender, false);
    }

    public int defensiveStat(Battler defender, boolean criticalHit) {
        return defenseStat(defender, criticalHit);
    }
}
