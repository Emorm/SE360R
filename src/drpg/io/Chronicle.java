package drpg.io;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The chronicle: a plain text file with one line for every finished run ("Hall of the Fallen").
 * Written and read with buffered character streams, so it can also be opened in any text editor.
 */
public class Chronicle {

    public static final String DEFAULT_FILE = "chronicle.txt";

    private final File file;

    public Chronicle(File file) {
        this.file = file;
    }

    public File file() {
        return file;
    }

    /** Appends one line to the end of the file (the file is created if needed). */
    public synchronized void append(String line) throws IOException {
        String oneLine = line.replace('\n', ' ').replace('\r', ' ');
        try (BufferedWriter out = new BufferedWriter(new FileWriter(file, StandardCharsets.UTF_8, true))) {
            out.write(oneLine);
            out.newLine();
        }
    }

    /** All lines, oldest first. A missing file is an empty chronicle. */
    public synchronized List<String> readAll() throws IOException {
        List<String> lines = new ArrayList<>();
        if (!file.exists()) {
            return lines;
        }
        try (BufferedReader in = new BufferedReader(new FileReader(file, StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (!line.isBlank()) {
                    lines.add(line);
                }
            }
        }
        return lines;
    }

    /**
     * The newest {@code count} lines, newest first. Reads the file once, keeping only the last lines in a
     * queue, then walks the queue backwards.
     */
    public synchronized List<String> recent(int count) throws IOException {
        Deque<String> window = new ArrayDeque<>();
        for (String line : readAll()) {
            window.offerLast(line);
            if (window.size() > count) {
                window.pollFirst();
            }
        }
        List<String> newestFirst = new ArrayList<>();
        Iterator<String> it = window.descendingIterator();
        while (it.hasNext()) {
            newestFirst.add(it.next());
        }
        return newestFirst;
    }

    /** Builds the chronicle line for a finished run. */
    public static String entry(String date, String name, String className, int level, int floor, int score,
                               Map<String, Integer> slain) {
        StringBuilder sb = new StringBuilder();
        sb.append(date.replace('T', ' ')).append("  ")
                .append(name).append(" the ").append(className)
                .append(" fell on floor ").append(floor)
                .append(" at level ").append(level)
                .append(" (score ").append(score).append(").");
        sb.append(slain.isEmpty() ? " Slew nothing." : " Slew " + describeKills(slain) + ".");
        return sb.toString();
    }

    /** "3 Goblin, 1 Skeleton" in the map's order. */
    public static String describeKills(Map<String, Integer> slain) {
        StringBuilder sb = new StringBuilder();
        for (String enemy : slain.keySet()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(slain.get(enemy)).append(' ').append(enemy);
        }
        return sb.toString();
    }
}
