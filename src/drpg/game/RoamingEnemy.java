package drpg.game;

import drpg.model.EnemyTemplate;

/** An enemy that walks around the map by itself. Only touched while holding the GameSession lock. */
public class RoamingEnemy {

    private final EnemyTemplate template;
    private int x;
    private int y;
    private int cooldown;

    public RoamingEnemy(EnemyTemplate template, int x, int y) {
        this.template = template;
        this.x = x;
        this.y = y;
    }

    public EnemyTemplate template() {
        return template;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    void moveTo(int newX, int newY) {
        x = newX;
        y = newY;
    }

    /** Ticks left before this enemy moves or attacks again (set after the player flees). */
    public int cooldown() {
        return cooldown;
    }

    void setCooldown(int cooldown) {
        this.cooldown = cooldown;
    }
}
