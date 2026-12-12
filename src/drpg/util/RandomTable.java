package drpg.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.function.Predicate;

/**
 * A generic table of things to pick from at random, such as enemy templates or loot.
 * Immutable: {@link #filter} returns a new table.
 *
 * @param <T> the type of the entries
 */
public final class RandomTable<T> {

    private final List<T> entries;

    /** Accepts a collection of any subtype of T, e.g. a {@code List<Potion>} for a {@code RandomTable<Item>}. */
    public RandomTable(Collection<? extends T> entries) {
        this.entries = new ArrayList<>(entries);
    }

    /** Generic factory method; the type argument is inferred from the argument. */
    public static <T> RandomTable<T> of(Collection<? extends T> entries) {
        return new RandomTable<>(entries);
    }

    /** A new table with only the entries that pass the test. */
    public RandomTable<T> filter(Predicate<? super T> test) {
        List<T> kept = new ArrayList<>();
        for (T entry : entries) {
            if (test.test(entry)) {
                kept.add(entry);
            }
        }
        return new RandomTable<>(kept);
    }

    /** This table, or {@code fallback} when this one is empty. */
    public RandomTable<T> orElse(RandomTable<T> fallback) {
        return entries.isEmpty() ? fallback : this;
    }

    /** One entry, every entry with the same chance. */
    public T pick(Random random) {
        if (entries.isEmpty()) {
            throw new NoSuchElementException("Cannot pick from an empty table");
        }
        return entries.get(random.nextInt(entries.size()));
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public List<T> entries() {
        return List.copyOf(entries);
    }
}
