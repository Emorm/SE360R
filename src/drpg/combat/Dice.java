package drpg.combat;

import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dice roller. Every random number in combat goes through {@link #die(int)}, so tests can
 * subclass this and return scripted rolls.
 */
public class Dice {

    private static final Pattern EXPRESSION = Pattern.compile("(\\d*)d(\\d+)([+-]\\d+)?");

    private final Random random;

    public Dice() {
        this(new Random());
    }

    public Dice(long seed) {
        this(new Random(seed));
    }

    public Dice(Random random) {
        this.random = random;
    }

    /** Rolls one die with the given number of sides: a value from 1 to sides. */
    public int die(int sides) {
        if (sides < 1) {
            throw new IllegalArgumentException("A die needs at least one side: " + sides);
        }
        return 1 + random.nextInt(sides);
    }

    /** Rolls {@code count} dice and returns the sum. */
    public int roll(int count, int sides) {
        if (count < 0) {
            throw new IllegalArgumentException("Negative dice count: " + count);
        }
        int total = 0;
        for (int i = 0; i < count; i++) {
            total += die(sides);
        }
        return total;
    }

    public int d20() {
        return die(20);
    }

    /** Rolls a dice expression such as "2d6+1", "d8" or "1d4-1". */
    public int roll(String expression) {
        DiceExpression e = parse(expression);
        return roll(e.count(), e.sides()) + e.modifier();
    }

    public static DiceExpression parse(String expression) {
        if (expression == null) {
            throw new IllegalArgumentException("Dice expression is null");
        }
        String cleaned = expression.replace(" ", "").toLowerCase(Locale.ROOT);
        Matcher m = EXPRESSION.matcher(cleaned);
        if (!m.matches()) {
            throw new IllegalArgumentException("Not a dice expression: " + expression);
        }
        int count = m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1));
        int sides = Integer.parseInt(m.group(2));
        int modifier = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
        if (count < 1 || sides < 1) {
            throw new IllegalArgumentException("Dice count and sides must be positive: " + expression);
        }
        return new DiceExpression(count, sides, modifier);
    }

    public record DiceExpression(int count, int sides, int modifier) {
        public int min() {
            return count + modifier;
        }

        public int max() {
            return count * sides + modifier;
        }

        @Override
        public String toString() {
            String mod = modifier == 0 ? "" : (modifier > 0 ? "+" + modifier : String.valueOf(modifier));
            return count + "d" + sides + mod;
        }
    }
}
