package drpg.model;

/** Playable character classes. Bonuses are listed in {@link StatType} order: STR, INT, DEX, CON. */
public enum CharacterClass {
    FIGHTER("Fighter", 14, 6, 4, StatType.STR, StatType.STR, Ability.POWER_ATTACK,
            new int[]{2, 0, 0, 1},
            "A sturdy melee warrior with the most hit points. Attacks with Strength."),
    MAGE("Mage", 6, 3, 10, StatType.INT, StatType.STR, Ability.FIREBALL,
            new int[]{0, 2, 1, 0},
            "A fragile spellcaster. Weak with a staff, but Fireball never misses."),
    THIEF("Thief", 9, 4, 6, StatType.DEX, StatType.DEX, Ability.SNEAK_ATTACK,
            new int[]{0, 1, 2, 0},
            "Quick and precise. Attacks with Dexterity and strikes from the shadows.");

    private final String displayName;
    private final int baseHp;
    private final int hpPerLevel;
    private final int baseMp;
    private final StatType primaryStat;
    private final StatType attackStat;
    private final Ability ability;
    private final int[] bonuses;
    private final String description;

    CharacterClass(String displayName, int baseHp, int hpPerLevel, int baseMp, StatType primaryStat,
                   StatType attackStat, Ability ability, int[] bonuses, String description) {
        this.displayName = displayName;
        this.baseHp = baseHp;
        this.hpPerLevel = hpPerLevel;
        this.baseMp = baseMp;
        this.primaryStat = primaryStat;
        this.attackStat = attackStat;
        this.ability = ability;
        this.bonuses = bonuses;
        this.description = description;
    }

    public String displayName() {
        return displayName;
    }

    public int baseHp() {
        return baseHp;
    }

    public int hpPerLevel() {
        return hpPerLevel;
    }

    public int baseMp() {
        return baseMp;
    }

    /** Stat that grows by one on every level up. */
    public StatType primaryStat() {
        return primaryStat;
    }

    /** Stat used for weapon attack and damage rolls. */
    public StatType attackStat() {
        return attackStat;
    }

    public Ability ability() {
        return ability;
    }

    public int bonus(StatType type) {
        return bonuses[type.ordinal()];
    }

    public String description() {
        return description;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
