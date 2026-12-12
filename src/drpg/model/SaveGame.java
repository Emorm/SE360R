package drpg.model;

import java.io.Serializable;
import java.util.List;

/**
 * Everything needed to restore a run: the character plus the dungeon seed and position.
 * Serializable so a character can be exported to a file (see {@code drpg.io.CharacterFile}).
 * A record is serialized through its canonical constructor, so the checks below also run on
 * every loaded file.
 */
public record SaveGame(String name, CharacterClass characterClass,
                       int strength, int intelligence, int dexterity, int constitution,
                       int level, int xp, int hp, int mp, int gold, int kills,
                       int weaponId, int armorId, List<Integer> inventoryItemIds,
                       long seed, int floor, int x, int y, String facing, int steps,
                       String savedAt) implements Serializable {

    private static final long serialVersionUID = 1L;

    public SaveGame {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A save needs a character name");
        }
        if (characterClass == null) {
            throw new IllegalArgumentException("A save needs a character class");
        }
        inventoryItemIds = List.copyOf(inventoryItemIds);
    }

    /** Short summary used in the "Load Game" list. */
    public record Summary(String name, CharacterClass characterClass, int level, int floor, String savedAt) {
        @Override
        public String toString() {
            return name + " - Level " + level + " " + characterClass.displayName()
                    + ", floor " + floor + "  (" + savedAt.replace('T', ' ') + ")";
        }
    }
}
