package drpg.net;

import drpg.combat.DuelAction;
import drpg.combat.Fighter;
import drpg.dungeon.Direction;
import drpg.model.CharacterClass;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The text protocol between game clients and the leaderboard server. One message per line:
 * {@code TYPE|field1|field2|...}. Inside fields, '\' is written as "\\", '|' as "\p" and
 * line breaks as "\n" / "\r", so a raw '|' always separates fields.
 *
 * <pre>
 * lobby
 *   client -> server: HELLO|name   CHAT|text   SCORE|name|score|floor|class   GET_SCORES   BYE
 *   server -> client: INFO|text    CHAT|from|text   SCORES|name|score|floor|class|...
 *                     PLAYERS|name|status|wins|losses|...   EXPEDITION|seed|yourName
 * shared dungeon (only players with the same seed hear each other)
 *   client -> server: POS|seed|floor|x|y|facing|class|level   LEAVE   DEED|text
 *   server -> client: PEER|name|floor|x|y|facing|class|level  PEER_GONE|name   FEED|from|text
 * arena duels (the server rolls every die)
 *   client -> server: CHALLENGE|target|fighter...   ANSWER|from|ACCEPT or DECLINE|fighter...
 *                     DUEL_ACT|duelId|ATTACK, ABILITY, DEFEND or YIELD
 *   server -> client: CHALLENGED|from|description
 *                     DUEL_START|duelId|yourIndex|fighter A...|fighter B...
 *                     DUEL_STATE|duelId|hpA|mpA|hpB|mpB|turn|secondsLeft|log
 *                     DUEL_END|duelId|WON, LOST or DRAW|opponent|reason|xp|gold
 * </pre>
 * A fighter is 12 fields: name|class|level|maxHp|maxMp|ac|attack|damage|weaponSides|weapon|int|dex.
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
    public static final String PLAYERS = "PLAYERS";
    public static final String EXPEDITION = "EXPEDITION";
    public static final String POS = "POS";
    public static final String LEAVE = "LEAVE";
    public static final String DEED = "DEED";
    public static final String PEER = "PEER";
    public static final String PEER_GONE = "PEER_GONE";
    public static final String FEED = "FEED";
    public static final String CHALLENGE = "CHALLENGE";
    public static final String CHALLENGED = "CHALLENGED";
    public static final String ANSWER = "ANSWER";
    public static final String DUEL_START = "DUEL_START";
    public static final String DUEL_ACT = "DUEL_ACT";
    public static final String DUEL_STATE = "DUEL_STATE";
    public static final String DUEL_END = "DUEL_END";

    public static final String ACCEPT = "ACCEPT";
    public static final String DECLINE = "DECLINE";
    static final int FIGHTER_FIELDS = 12;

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

    /** One line of the lobby's player list. */
    public record PlayerInfo(String name, String status, int wins, int losses) {
        @Override
        public String toString() {
            return name + "  (" + status + ")  " + wins + "W/" + losses + "L";
        }
    }

    /** Where another adventurer in the same dungeon is. */
    public record Peer(String name, int floor, int x, int y, Direction facing, CharacterClass characterClass,
                       int level) {
    }

    /** A position report of this client. */
    public record Position(long seed, int floor, int x, int y, Direction facing, CharacterClass characterClass,
                           int level) {
    }

    public record DuelStart(String duelId, int yourIndex, Fighter a, Fighter b) {
        public Fighter you() {
            return yourIndex == 0 ? a : b;
        }

        public Fighter opponent() {
            return yourIndex == 0 ? b : a;
        }
    }

    public record DuelState(String duelId, int hpA, int mpA, int hpB, int mpB, int turn, int secondsLeft,
                            String log) {
    }

    public enum DuelResult { WON, LOST, DRAW }

    public record DuelEnd(String duelId, DuelResult result, String opponent, String reason, int xp, int gold) {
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

    // ---- lobby players ----------------------------------------------------------------------

    public static String encodePlayers(List<PlayerInfo> players) {
        List<String> fields = new ArrayList<>();
        for (PlayerInfo p : players) {
            fields.add(p.name());
            fields.add(p.status());
            fields.add(String.valueOf(p.wins()));
            fields.add(String.valueOf(p.losses()));
        }
        return encode(PLAYERS, fields.toArray(new String[0]));
    }

    public static List<PlayerInfo> decodePlayers(Message m) {
        if (m.fields().size() % 4 != 0) {
            throw new IllegalArgumentException("PLAYERS needs groups of 4 fields");
        }
        List<PlayerInfo> result = new ArrayList<>();
        for (int i = 0; i < m.fields().size(); i += 4) {
            result.add(new PlayerInfo(m.field(i), m.field(i + 1), number(m, i + 2), number(m, i + 3)));
        }
        return result;
    }

    // ---- shared dungeon -----------------------------------------------------------------------

    public static String encodePosition(Position p) {
        return encode(POS, String.valueOf(p.seed()), String.valueOf(p.floor()), String.valueOf(p.x()),
                String.valueOf(p.y()), p.facing().name(), p.characterClass().name(), String.valueOf(p.level()));
    }

    public static Position decodePosition(Message m) {
        return new Position(longNumber(m, 0), number(m, 1), number(m, 2), number(m, 3),
                enumValue(Direction.class, m.field(4)), enumValue(CharacterClass.class, m.field(5)), number(m, 6));
    }

    public static String encodePeer(String name, Position p) {
        return encode(PEER, name, String.valueOf(p.floor()), String.valueOf(p.x()), String.valueOf(p.y()),
                p.facing().name(), p.characterClass().name(), String.valueOf(p.level()));
    }

    public static Peer decodePeer(Message m) {
        return new Peer(m.field(0), number(m, 1), number(m, 2), number(m, 3),
                enumValue(Direction.class, m.field(4)), enumValue(CharacterClass.class, m.field(5)), number(m, 6));
    }

    // ---- duels ---------------------------------------------------------------------------------

    static List<String> fighterFields(Fighter f) {
        return List.of(f.name(), f.characterClass().name(), String.valueOf(f.level()), String.valueOf(f.maxHp()),
                String.valueOf(f.maxMp()), String.valueOf(f.armorClass()), String.valueOf(f.attackBonus()),
                String.valueOf(f.damageBonus()), String.valueOf(f.weaponSides()), f.weaponName(),
                String.valueOf(f.intModifier()), String.valueOf(f.dexModifier()));
    }

    static Fighter fighterAt(Message m, int start) {
        return new Fighter(m.field(start), enumValue(CharacterClass.class, m.field(start + 1)),
                number(m, start + 2), number(m, start + 3), number(m, start + 4), number(m, start + 5),
                number(m, start + 6), number(m, start + 7), number(m, start + 8), m.field(start + 9),
                number(m, start + 10), number(m, start + 11));
    }

    public static String encodeChallenge(String target, Fighter me) {
        List<String> fields = new ArrayList<>();
        fields.add(target);
        fields.addAll(fighterFields(me));
        return encode(CHALLENGE, fields.toArray(new String[0]));
    }

    /** Decodes the fighter part of a CHALLENGE (fields 1..12) or an ANSWER (fields 2..13). */
    public static Fighter decodeFighter(Message m, int start) {
        return fighterAt(m, start);
    }

    public static String encodeAnswer(String challenger, boolean accept, Fighter me) {
        List<String> fields = new ArrayList<>();
        fields.add(challenger);
        fields.add(accept ? ACCEPT : DECLINE);
        if (accept) {
            fields.addAll(fighterFields(me));
        }
        return encode(ANSWER, fields.toArray(new String[0]));
    }

    public static String encodeDuelStart(String duelId, int yourIndex, Fighter a, Fighter b) {
        List<String> fields = new ArrayList<>();
        fields.add(duelId);
        fields.add(String.valueOf(yourIndex));
        fields.addAll(fighterFields(a));
        fields.addAll(fighterFields(b));
        return encode(DUEL_START, fields.toArray(new String[0]));
    }

    public static DuelStart decodeDuelStart(Message m) {
        return new DuelStart(m.field(0), number(m, 1), fighterAt(m, 2), fighterAt(m, 2 + FIGHTER_FIELDS));
    }

    public static String encodeDuelAct(String duelId, DuelAction action) {
        return encode(DUEL_ACT, duelId, action.name());
    }

    public static DuelAction decodeDuelAction(Message m) {
        return enumValue(DuelAction.class, m.field(1));
    }

    public static String encodeDuelState(DuelState s) {
        return encode(DUEL_STATE, s.duelId(), String.valueOf(s.hpA()), String.valueOf(s.mpA()),
                String.valueOf(s.hpB()), String.valueOf(s.mpB()), String.valueOf(s.turn()),
                String.valueOf(s.secondsLeft()), s.log());
    }

    public static DuelState decodeDuelState(Message m) {
        return new DuelState(m.field(0), number(m, 1), number(m, 2), number(m, 3), number(m, 4), number(m, 5),
                number(m, 6), m.field(7));
    }

    public static String encodeDuelEnd(DuelEnd e) {
        return encode(DUEL_END, e.duelId(), e.result().name(), e.opponent(), e.reason(), String.valueOf(e.xp()),
                String.valueOf(e.gold()));
    }

    public static DuelEnd decodeDuelEnd(Message m) {
        return new DuelEnd(m.field(0), enumValue(DuelResult.class, m.field(1)), m.field(2), m.field(3),
                number(m, 4), number(m, 5));
    }

    // ---- field helpers ---------------------------------------------------------------------------

    static int number(Message m, int index) {
        try {
            return Integer.parseInt(m.field(index));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(m.type() + " field " + index + " must be a number", e);
        }
    }

    static long longNumber(Message m, int index) {
        try {
            return Long.parseLong(m.field(index));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(m.type() + " field " + index + " must be a number", e);
        }
    }

    /** Generic helper: parses any enum constant by name, with a protocol error instead of a crash. */
    static <E extends Enum<E>> E enumValue(Class<E> type, String name) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown " + type.getSimpleName() + ": " + name, e);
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
