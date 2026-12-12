package drpg.model;

import java.util.EnumMap;

/** A set of the four character statistics (STR, INT, DEX, CON). */
public final class Stats {

    private final EnumMap<StatType, Integer> values = new EnumMap<>(StatType.class);

    public Stats(int strength, int intelligence, int dexterity, int constitution) {
        values.put(StatType.STR, strength);
        values.put(StatType.INT, intelligence);
        values.put(StatType.DEX, dexterity);
        values.put(StatType.CON, constitution);
    }

    public int get(StatType type) {
        return values.get(type);
    }

    public void set(StatType type, int value) {
        values.put(type, value);
    }

    public void add(StatType type, int delta) {
        set(type, get(type) + delta);
    }

    /** Modifier of one of these stats, see {@link #modifier(int)}. */
    public int modifier(StatType type) {
        return modifier(get(type));
    }

    /** Classic d20 modifier: 10-11 gives 0, 12-13 gives +1, 8-9 gives -1 and so on. */
    public static int modifier(int score) {
        return Math.floorDiv(score - 10, 2);
    }

    public Stats copy() {
        return new Stats(get(StatType.STR), get(StatType.INT), get(StatType.DEX), get(StatType.CON));
    }

    @Override
    public String toString() {
        return "STR " + get(StatType.STR) + ", INT " + get(StatType.INT)
                + ", DEX " + get(StatType.DEX) + ", CON " + get(StatType.CON);
    }
}
