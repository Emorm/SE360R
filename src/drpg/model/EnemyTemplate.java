package drpg.model;

/** An enemy definition as stored in the database. {@code damage} is a dice expression like "1d8+1". */
public record EnemyTemplate(int id, String name, int hp, int armorClass, int attackBonus, String damage,
                            int xp, int gold, int minFloor, int maxFloor, String color) {

    public boolean appearsOn(int floor) {
        return floor >= minFloor && floor <= maxFloor;
    }
}
