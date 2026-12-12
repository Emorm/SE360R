package drpg.model;

/**
 * An item definition. The meaning of {@code power} depends on the type:
 * weapon = damage die sides, armor = armor class bonus, potion = flat healing (plus 2d4).
 */
public record Item(int id, String name, ItemType type, int power, int value, int minFloor) {

    /** Used when no weapon is equipped. Never stored in the inventory. */
    public static final Item FISTS = new Item(0, "Fists", ItemType.WEAPON, 3, 0, 1);
    /** Used when no armor is equipped. Never stored in the inventory. */
    public static final Item CLOTHES = new Item(-1, "Clothes", ItemType.ARMOR, 0, 0, 1);

    public boolean isBuiltIn() {
        return id <= 0;
    }

    public String describe() {
        return switch (type) {
            case WEAPON -> name + " (1d" + power + " damage)";
            case ARMOR -> name + " (+" + power + " AC)";
            case POTION -> name + " (heals " + power + "+2d4)";
        };
    }

    @Override
    public String toString() {
        return describe();
    }
}
