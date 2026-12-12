package drpg.model;

/** Class-specific special abilities usable in combat. */
public enum Ability {
    POWER_ATTACK("Power Attack", 3, "A mighty swing: -2 to hit, +1d8 damage."),
    FIREBALL("Fireball", 4, "Never misses: 3d6 + INT modifier fire damage."),
    SNEAK_ATTACK("Sneak Attack", 3, "A precise strike: +2 to hit, +2d6 damage.");

    private final String displayName;
    private final int mpCost;
    private final String description;

    Ability(String displayName, int mpCost, String description) {
        this.displayName = displayName;
        this.mpCost = mpCost;
        this.description = description;
    }

    public String displayName() {
        return displayName;
    }

    public int mpCost() {
        return mpCost;
    }

    public String description() {
        return description;
    }
}
