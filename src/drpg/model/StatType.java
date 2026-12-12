package drpg.model;

/** The four character statistics. */
public enum StatType {
    STR("Strength"),
    INT("Intelligence"),
    DEX("Dexterity"),
    CON("Constitution");

    private final String fullName;

    StatType(String fullName) {
        this.fullName = fullName;
    }

    public String fullName() {
        return fullName;
    }
}
