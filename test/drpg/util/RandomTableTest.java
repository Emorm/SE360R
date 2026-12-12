package drpg.util;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomTableTest {

    @Test
    void picksOnlyEntriesOfTheTableAndEveryEntryCanAppear() {
        RandomTable<String> table = RandomTable.of(List.of("rat", "bat", "goblin"));
        Random random = new Random(7);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            seen.add(table.pick(random));
        }
        assertEquals(Set.of("rat", "bat", "goblin"), seen);
    }

    @Test
    void filterKeepsMatchingEntries() {
        RandomTable<Integer> numbers = RandomTable.of(List.of(1, 2, 3, 4, 5, 6));
        RandomTable<Integer> even = numbers.filter(n -> n % 2 == 0);
        assertEquals(List.of(2, 4, 6), even.entries());
        assertEquals(6, numbers.size(), "the original table is unchanged");
    }

    @Test
    void orElseFallsBackOnlyWhenEmpty() {
        RandomTable<Integer> numbers = RandomTable.of(List.of(1, 2, 3));
        RandomTable<Integer> none = numbers.filter(n -> n > 10);
        assertTrue(none.isEmpty());
        assertSame(numbers, none.orElse(numbers));
        assertSame(numbers, numbers.orElse(none));
    }

    @Test
    void subtypeCollectionsAreAccepted() {
        List<Integer> ints = List.of(1, 2);
        RandomTable<Number> table = new RandomTable<>(ints); // Collection<? extends Number>
        assertEquals(2, table.size());
    }

    @Test
    void emptyTableCannotPick() {
        RandomTable<String> empty = RandomTable.of(List.of());
        assertThrows(NoSuchElementException.class, () -> empty.pick(new Random()));
    }
}
