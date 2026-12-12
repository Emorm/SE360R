package drpg.net;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The text protocol between game clients and the leaderboard server. One message per line:
 * {@code TYPE|field1|field2|...}. Inside fields, '\' is written as "\\", '|' as "\p" and
 * line breaks as "\n" / "\r", so a raw '|' always separates fields.
 *
 * <pre>
 * client -> server: HELLO|name   CHAT|text   SCORE|name|score|floor|class   GET_SCORES   BYE
 * server -> client: INFO|text    CHAT|from|text   SCORES|name|score|floor|class|name|score|...
 * </pre>
 */
public final class Protocol {

    public static final int DEFAULT_PORT = 5555;
    public static final int MAX_CHAT_LENGTH = 200;

    public static final String HELLO = "HELLO";
    public static final String CHAT = "CHAT";
    public static final String SCORE = "SCORE";
    public static final String GET_SCORES = "GET_SCORES";
    public static final String SCORES = "SCORES";
    public static final String INFO = "INFO";
    public static final String BYE = "BYE";

    private static final Pattern TYPE = Pattern.compile("[A-Z_]+");

    private Protocol() {
    }

    public record Message(String type, List<String> fields) {
        public Message {
            fields = List.copyOf(fields);
        }

        public String field(int index) {
            if (index >= fields.size()) {
                throw new IllegalArgumentException(type + " needs at least " + (index + 1) + " field(s)");
            }
            return fields.get(index);
        }
    }

    /** One leaderboard row. The natural order is best first: higher score, then deeper floor. */
    public record ScoreEntry(String name, int score, int floor, String characterClass)
            implements Comparable<ScoreEntry> {

        @Override
        public int compareTo(ScoreEntry other) {
            if (score != other.score) {
                return Integer.compare(other.score, score);
            }
            return Integer.compare(other.floor, floor);
        }
    }

    public static String encode(String type, String... fields) {
        if (!TYPE.matcher(type).matches()) {
            throw new IllegalArgumentException("Bad message type: " + type);
        }
        StringBuilder sb = new StringBuilder(type);
        for (String field : fields) {
            sb.append('|').append(escape(field));
        }
        return sb.toString();
    }

    public static Message decode(String line) {
        if (line == null || line.isBlank()) {
            throw new IllegalArgumentException("Empty message");
        }
        String[] parts = line.split("\\|", -1);
        if (!TYPE.matcher(parts[0]).matches()) {
            throw new IllegalArgumentException("Bad message type: " + parts[0]);
        }
        List<String> fields = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            fields.add(unescape(parts[i]));
        }
        return new Message(parts[0], fields);
    }

    public static String encodeScore(ScoreEntry e) {
        return encode(SCORE, e.name(), String.valueOf(e.score()), String.valueOf(e.floor()), e.characterClass());
    }

    public static ScoreEntry decodeScore(Message m) {
        return scoreAt(m, 0);
    }

    public static String encodeScores(List<ScoreEntry> entries) {
        List<String> fields = new ArrayList<>();
        for (ScoreEntry e : entries) {
            fields.add(e.name());
            fields.add(String.valueOf(e.score()));
            fields.add(String.valueOf(e.floor()));
            fields.add(e.characterClass());
        }
        return encode(SCORES, fields.toArray(new String[0]));
    }

    public static List<ScoreEntry> decodeScores(Message m) {
        if (m.fields().size() % 4 != 0) {
            throw new IllegalArgumentException("SCORES needs groups of 4 fields");
        }
        List<ScoreEntry> result = new ArrayList<>();
        for (int i = 0; i < m.fields().size(); i += 4) {
            result.add(scoreAt(m, i));
        }
        return result;
    }

    private static ScoreEntry scoreAt(Message m, int start) {
        try {
            return new ScoreEntry(m.field(start), Integer.parseInt(m.field(start + 1)),
                    Integer.parseInt(m.field(start + 2)), m.field(start + 3));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Score and floor must be numbers", e);
        }
    }

    static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '|' -> sb.append("\\p");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    static String unescape(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            if (i + 1 >= s.length()) {
                throw new IllegalArgumentException("Dangling escape character");
            }
            char next = s.charAt(++i);
            switch (next) {
                case '\\' -> sb.append('\\');
                case 'p' -> sb.append('|');
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                default -> throw new IllegalArgumentException("Unknown escape: \\" + next);
            }
        }
        return sb.toString();
    }
}
