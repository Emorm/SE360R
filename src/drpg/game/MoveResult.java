package drpg.game;

import java.util.List;

/** Result of one movement step. {@code encounter} is non-null when the step started a fight. */
public record MoveResult(Status status, Encounter encounter, List<String> messages) {

    public enum Status { MOVED, BLOCKED, UNAVAILABLE }

    public MoveResult {
        messages = List.copyOf(messages);
    }
}
