package drpg.history;

/** How a run began: who plays, with which seed, and why (new, loaded or imported). */
public record RunInfo(String characterName, String characterClass, long seed, EventType startReason) {
}
