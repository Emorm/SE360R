package drpg.combat;

/** What a player can do on their turn in an arena duel. */
public enum DuelAction {
    ATTACK,
    ABILITY,
    /** Raise your guard: +4 armor class until your next turn, and catch your breath (+1 MP). */
    DEFEND,
    /** Give up: the other player wins. */
    YIELD
}
