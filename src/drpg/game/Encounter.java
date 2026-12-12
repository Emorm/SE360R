package drpg.game;

import drpg.model.Enemy;

/** A started fight. {@code source} is the roaming enemy that caused it, or null for a random encounter. */
public record Encounter(Enemy enemy, RoamingEnemy source) {

    public boolean isRandom() {
        return source == null;
    }
}
