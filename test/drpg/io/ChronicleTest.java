package drpg.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChronicleTest {

    @TempDir
    Path dir;

    private Chronicle chronicle;

    @BeforeEach
    void setUp() {
        chronicle = new Chronicle(dir.resolve("chronicle.txt").toFile());
    }

    @Test
    void missingFileIsAnEmptyChronicle() throws IOException {
        assertTrue(chronicle.readAll().isEmpty());
        assertTrue(chronicle.recent(5).isEmpty());
    }

    @Test
    void appendedLinesAreReadBackInOrder() throws IOException {
        chronicle.append("first");
        chronicle.append("second");
        chronicle.append("third");
        assertEquals(List.of("first", "second", "third"), chronicle.readAll());
    }

    @Test
    void lineBreaksCannotSplitAnEntry() throws IOException {
        chronicle.append("one\ntwo");
        assertEquals(List.of("one two"), chronicle.readAll());
    }

    @Test
    void recentGivesTheNewestLinesFirst() throws IOException {
        for (int i = 1; i <= 6; i++) {
            chronicle.append("run " + i);
        }
        assertEquals(List.of("run 6", "run 5", "run 4"), chronicle.recent(3));
    }

    @Test
    void entryDescribesTheRun() {
        Map<String, Integer> slain = new TreeMap<>();
        slain.put("Skeleton", 1);
        slain.put("Goblin", 3);
        String line = Chronicle.entry("2026-12-12T18:00", "Ege", "Thief", 4, 3, 812, slain);
        assertEquals("2026-12-12 18:00  Ege the Thief fell on floor 3 at level 4 (score 812)."
                + " Slew 3 Goblin, 1 Skeleton.", line);
        assertTrue(Chronicle.entry("2026-12-12T18:00", "Ege", "Thief", 1, 1, 0, Map.of()).endsWith("Slew nothing."));
    }
}
