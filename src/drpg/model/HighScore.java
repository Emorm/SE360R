package drpg.model;

import java.util.Comparator;

/**
 * One finished run in the local high score table.
 *
 * <p>The natural order ({@link Comparable}) is the ranking: higher score first, then the older entry.
 * Other orders for the high score window are separate {@link Comparator} classes below.</p>
 */
public record HighScore(String name, String characterClass, int level, int floor, int score, String achievedAt)
        implements Comparable<HighScore> {

    @Override
    public int compareTo(HighScore other) {
        if (score != other.score) {
            return Integer.compare(other.score, score); // descending
        }
        return achievedAt.compareTo(other.achievedAt); // ISO dates sort as text, older first
    }

    /** Deepest floor first, ties ranked by score. */
    public static class ByFloor implements Comparator<HighScore> {
        @Override
        public int compare(HighScore a, HighScore b) {
            int result = Integer.compare(b.floor, a.floor);
            return result != 0 ? result : a.compareTo(b);
        }
    }

    /** Highest level first, ties ranked by score. */
    public static class ByLevel implements Comparator<HighScore> {
        @Override
        public int compare(HighScore a, HighScore b) {
            int result = Integer.compare(b.level, a.level);
            return result != 0 ? result : a.compareTo(b);
        }
    }

    /** Alphabetical by name (ignoring case), ties ranked by score. */
    public static class ByName implements Comparator<HighScore> {
        @Override
        public int compare(HighScore a, HighScore b) {
            int result = a.name.compareToIgnoreCase(b.name);
            return result != 0 ? result : a.compareTo(b);
        }
    }

    /** Newest first. */
    public static class ByDate implements Comparator<HighScore> {
        @Override
        public int compare(HighScore a, HighScore b) {
            return b.achievedAt.compareTo(a.achievedAt);
        }
    }
}
