package drpg.history;

import drpg.model.SaveGame;

/**
 * One row of the {@code game_history} table: who did what, where, when, and the character's vital
 * numbers at that moment. {@code subject} is what the event is about (an enemy, an item, another
 * player) so the history can be grouped with SQL. {@code snapshot} is a full copy of the character
 * (stats, equipment, inventory) for the important events, otherwise null.
 *
 * <p>Immutable, so it can be handed safely from the game threads to the history writer thread.</p>
 */
public record GameEvent(String character, EventType type, String subject, String detail, String at,
                        int floor, int x, int y, String facing,
                        int level, int xp, int hp, int maxHp, int mp, int maxMp, int gold,
                        SaveGame snapshot) {

    public GameEvent {
        if (type == null) {
            throw new IllegalArgumentException("Event type is required");
        }
        character = character == null || character.isBlank() ? "?" : character;
        subject = subject == null ? "" : subject;
        detail = detail == null ? "" : detail;
        facing = facing == null ? "" : facing;
    }

    /** An event that happened outside the dungeon (for example in the lobby): no position, no stats. */
    public static GameEvent outside(String character, EventType type, String subject, String detail, String at) {
        return new GameEvent(character, type, subject, detail, at, 0, -1, -1, "", 0, 0, 0, 0, 0, 0, 0, null);
    }
}
