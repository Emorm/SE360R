package drpg.util;

import drpg.net.Protocol.ScoreEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeaderboardTest {

    private Leaderboard<ScoreEntry> board;

    @BeforeEach
    void setUp() {
        board = new Leaderboard<>(3);
    }

    private static ScoreEntry entry(String name, int score) {
        return new ScoreEntry(name, score, 1, "Fighter");
    }

    @Test
    void entriesAreKeptBestFirst() {
        board.add(entry("B", 200));
        board.add(entry("A", 300));
        board.add(entry("C", 100));
        assertEquals(List.of(entry("A", 300), entry("B", 200), entry("C", 100)), board.entries());
        assertEquals(entry("A", 300), board.best().orElseThrow());
    }

    @Test
    void worstEntryFallsOffWhenFull() {
        board.addAll(List.of(entry("A", 300), entry("B", 200), entry("C", 100)));
        assertTrue(board.add(entry("D", 250)), "D beats C");
        assertFalse(board.add(entry("E", 50)), "E is too low");
        assertEquals(3, board.size());
        assertEquals(List.of("A", "D", "B"), board.entries().stream().map(ScoreEntry::name).toList());
    }

    @Test
    void tiesKeepTheOlderEntryAhead() {
        board.add(entry("Old", 100));
        board.add(entry("New", 100));
        assertEquals("Old", board.entries().get(0).name());
    }

    @Test
    void copyToAcceptsAListOfASuperType() {
        board.add(entry("A", 1));
        List<Object> sink = new ArrayList<>();
        board.copyTo(sink);
        assertEquals(1, sink.size());
    }

    @Test
    void worksWithAnyComparableType() {
        Leaderboard<String> words = new Leaderboard<>(2);
        words.addAll(List.of("pear", "apple", "fig"));
        assertEquals(List.of("apple", "fig"), words.entries());
    }

    @Test
    void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> new Leaderboard<String>(0));
        assertThrows(IllegalArgumentException.class, () -> board.add(null));
    }
}
