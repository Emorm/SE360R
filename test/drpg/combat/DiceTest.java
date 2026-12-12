package drpg.combat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiceTest {

    @Test
    void parsesFullExpression() {
        Dice.DiceExpression e = Dice.parse("2d6+3");
        assertEquals(2, e.count());
        assertEquals(6, e.sides());
        assertEquals(3, e.modifier());
        assertEquals(5, e.min());
        assertEquals(15, e.max());
    }

    @Test
    void parsesShortAndNegativeForms() {
        assertEquals(new Dice.DiceExpression(1, 8, 0), Dice.parse("d8"));
        assertEquals(new Dice.DiceExpression(1, 4, -1), Dice.parse("1d4-1"));
        assertEquals(new Dice.DiceExpression(3, 10, 2), Dice.parse(" 3D10 + 2 "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "2x6", "0d6", "2d0", "d", "2d6+"})
    void rejectsInvalidExpressions(String expression) {
        assertThrows(IllegalArgumentException.class, () -> Dice.parse(expression));
    }

    @Test
    void rollsStayInsideBounds() {
        Dice dice = new Dice(42L);
        for (int i = 0; i < 2000; i++) {
            int d20 = dice.d20();
            assertTrue(d20 >= 1 && d20 <= 20, "d20 out of range: " + d20);
            int sum = dice.roll("2d6+1");
            assertTrue(sum >= 3 && sum <= 13, "2d6+1 out of range: " + sum);
        }
    }

    @Test
    void everyFaceCanAppear() {
        Dice dice = new Dice(7L);
        boolean[] seen = new boolean[7];
        for (int i = 0; i < 1000; i++) {
            seen[dice.die(6)] = true;
        }
        for (int face = 1; face <= 6; face++) {
            assertTrue(seen[face], "never rolled " + face);
        }
    }

    @Test
    void sameSeedGivesSameRolls() {
        Dice a = new Dice(123L);
        Dice b = new Dice(123L);
        for (int i = 0; i < 100; i++) {
            assertEquals(a.roll(3, 6), b.roll(3, 6));
        }
    }

    @Test
    void zeroDiceSumToZero() {
        assertEquals(0, new Dice(1L).roll(0, 6));
    }

    @Test
    void rejectsBadDice() {
        Dice dice = new Dice(1L);
        assertThrows(IllegalArgumentException.class, () -> dice.die(0));
        assertThrows(IllegalArgumentException.class, () -> dice.roll(-1, 6));
    }
}
