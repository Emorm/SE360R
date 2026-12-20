package drpg.history;

/** Every kind of thing that can happen to a character. Stored by name in the {@code action} column of {@code game_history}. */
public enum EventType {
    // run lifecycle
    RUN_STARTED("A new character entered the dungeon"),
    RUN_LOADED("A saved character was loaded"),
    RUN_IMPORTED("A character was imported from a file"),
    RUN_ENDED("The run ended (back to the menu or quit)"),

    // exploration (names match the first version of the game_history table)
    MOVE("Moved one tile"),
    BLOCKED("Walked into a wall"),
    TURN_LEFT("Turned left"),
    TURN_RIGHT("Turned right"),
    FLOOR_ENTERED("Arrived on a dungeon floor"),
    DESCEND("Went down the stairs"),
    STAIRS_FOUND("Stood on stairs"),

    // combat: one row per round, named after the action the player chose
    ENCOUNTER("A fight started"),
    ATTACK("Combat round: weapon attack"),
    ABILITY("Combat round: class ability"),
    POTION("Combat round: drank a potion"),
    FLEE("Combat round: tried to flee"),
    VICTORY("Won a fight"),
    FLED("Escaped from a fight"),
    DEFEAT("The character died"),
    LEVEL_UP("Gained a level"),
    LOOT("Found an item"),

    // items
    ITEM_USED("Drank a potion"),
    EQUIPPED("Equipped a weapon or armor"),

    // persistence
    SAVED("Saved by the player"),
    AUTOSAVED("Saved by the autosave thread"),
    EXPORTED("Exported to a character file"),

    // online
    ONLINE_CONNECTED("Connected to the online server"),
    ONLINE_DISCONNECTED("Disconnected from the online server"),
    CHAT_SENT("Sent a lobby chat message"),
    CHAT_RECEIVED("Received a lobby chat message"),
    PEER_SEEN("Another adventurer appeared in the same dungeon"),
    FEED("News from another adventurer"),
    DUEL_CHALLENGE("A duel challenge was sent or received"),
    DUEL_STARTED("An arena duel started"),
    DUEL_TURN("One arena duel turn"),
    DUEL_ENDED("An arena duel ended");

    private final String description;

    EventType(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }

    /** True for the events that are worth announcing to other players in the same dungeon. */
    public boolean isDeed() {
        return switch (this) {
            case VICTORY, DEFEAT, LEVEL_UP, DESCEND, LOOT, DUEL_ENDED -> true;
            default -> false;
        };
    }
}
