package drpg.util;

import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.Optional;

/**
 * A generic "top N" table that keeps its entries sorted by their natural order (best first).
 *
 * <p>The type parameter is bounded: {@code E extends Comparable<? super E>} means the entries must be
 * comparable with themselves or with one of their super types. Used by the leaderboard server for
 * {@link drpg.net.Protocol.ScoreEntry} values.</p>
 *
 * <p>Entries live in a {@link LinkedList}: a new entry is inserted in place with a {@link ListIterator}
 * (no full re-sort) and the worst entry is dropped with {@code removeLast()}. Not thread safe.</p>
 *
 * @param <E> the entry type
 */
public class Leaderboard<E extends Comparable<? super E>> implements Iterable<E> {

    private final LinkedList<E> entries = new LinkedList<>();
    private final int capacity;

    public Leaderboard(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Capacity must be positive: " + capacity);
        }
        this.capacity = capacity;
    }

    /**
     * Adds an entry at its sorted position. Equal entries keep their arrival order, so on a tie the
     * older entry stays ahead. Returns true if the entry made it onto the board.
     */
    public boolean add(E entry) {
        if (entry == null) {
            throw new IllegalArgumentException("Entry must not be null");
        }
        ListIterator<E> it = entries.listIterator();
        while (it.hasNext()) {
            if (entry.compareTo(it.next()) < 0) {
                it.previous(); // step back so the new entry goes in front of the worse one
                break;
            }
        }
        it.add(entry);
        int position = it.previousIndex();
        while (entries.size() > capacity) {
            entries.removeLast();
        }
        return position < capacity;
    }

    /** Adds every entry. Accepts a collection of any subtype of E (a "producer": {@code ? extends E}). */
    public void addAll(Collection<? extends E> more) {
        for (E e : more) {
            add(e);
        }
    }

    /** Copies the entries, best first, into any list that can hold an E (a "consumer": {@code ? super E}). */
    public void copyTo(List<? super E> target) {
        target.addAll(entries);
    }

    /** The entries, best first, as an unmodifiable list. */
    public List<E> entries() {
        return List.copyOf(entries);
    }

    public Optional<E> best() {
        return entries.isEmpty() ? Optional.empty() : Optional.of(entries.getFirst());
    }

    public int size() {
        return entries.size();
    }

    public int capacity() {
        return capacity;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public void clear() {
        entries.clear();
    }

    /** Iterates best first. The iterator is read-only. */
    @Override
    public Iterator<E> iterator() {
        return entries().iterator();
    }
}
