package drpg.combat;

import java.util.ArrayDeque;
import java.util.Deque;

/** Dice that return pre-written values, so combat tests are fully predictable. */
public class ScriptedDice extends Dice {

    private final Deque<Integer> rolls = new ArrayDeque<>();

    public ScriptedDice(int... values) {
        super(0L);
        for (int v : values) {
            rolls.add(v);
        }
    }

    @Override
    public int die(int sides) {
        if (rolls.isEmpty()) {
            throw new IllegalStateException("Test ran out of scripted rolls (asked for d" + sides + ")");
        }
        int value = rolls.removeFirst();
        if (value < 1 || value > sides) {
            throw new IllegalStateException("Scripted roll " + value + " is not possible on a d" + sides);
        }
        return value;
    }

    public int remaining() {
        return rolls.size();
    }
}
