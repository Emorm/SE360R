package drpg.model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HighScoreTest {

    private HighScore ada;
    private HighScore bob;
    private HighScore cid;
    private List<HighScore> scores;

    @BeforeEach
    void setUp() {
        ada = new HighScore("Ada", "Mage", 5, 3, 900, "2026-12-01T10:00");
        bob = new HighScore("bob", "Thief", 7, 6, 700, "2026-12-03T10:00");
        cid = new HighScore("Cid", "Fighter", 2, 1, 900, "2026-11-20T10:00");
        scores = new ArrayList<>(List.of(bob, ada, cid));
    }

    private static List<String> names(List<HighScore> list) {
        return list.stream().map(HighScore::name).toList();
    }

    @Test
    void naturalOrderIsScoreThenOlderFirst() {
        Collections.sort(scores);
        assertEquals(List.of("Cid", "Ada", "bob"), names(scores));
    }

    @Test
    void comparatorsGiveTheOtherOrders() {
        Collections.sort(scores, new HighScore.ByFloor());
        assertEquals(List.of("bob", "Ada", "Cid"), names(scores));

        Collections.sort(scores, new HighScore.ByLevel());
        assertEquals(List.of("bob", "Ada", "Cid"), names(scores));

        Collections.sort(scores, new HighScore.ByName());
        assertEquals(List.of("Ada", "bob", "Cid"), names(scores));

        Collections.sort(scores, new HighScore.ByDate());
        assertEquals(List.of("bob", "Ada", "Cid"), names(scores));
    }

    @Test
    void reverseOrderAndTreeSetUseTheNaturalOrder() {
        Collections.sort(scores, Collections.reverseOrder());
        assertEquals(List.of("bob", "Ada", "Cid"), names(scores));

        TreeSet<HighScore> set = new TreeSet<>(scores);
        set.add(new HighScore("Ada", "Mage", 5, 3, 900, "2026-12-01T10:00")); // equal: not added again
        assertEquals(3, set.size());
        assertEquals(cid, set.first());
    }
}
