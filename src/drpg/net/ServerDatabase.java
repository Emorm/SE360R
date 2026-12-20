package drpg.net;

import drpg.game.Threads;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * The online server's own SQLite database ({@code server.db}): every connection, chat message,
 * submitted score, duel (with every turn) and every step and deed in the shared dungeon.
 *
 * <p>Writes are handed to one background thread (a single-thread executor), so the client handler
 * threads never wait for the disk and the rows keep their order. Reads happen only at start-up.</p>
 */
public class ServerDatabase implements AutoCloseable {

    public static final String DEFAULT_FILE = "server.db";

    private static final String[] SCHEMA = {
            """
            CREATE TABLE IF NOT EXISTS connections (
                session_key TEXT PRIMARY KEY,
                name TEXT,
                address TEXT NOT NULL,
                connected_at TEXT NOT NULL,
                disconnected_at TEXT
            )""",
            """
            CREATE TABLE IF NOT EXISTS chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                sender TEXT NOT NULL,
                text TEXT NOT NULL,
                sent_at TEXT NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS scores (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                score INTEGER NOT NULL,
                floor INTEGER NOT NULL,
                class TEXT NOT NULL,
                submitted_at TEXT NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS duels (
                duel_id TEXT PRIMARY KEY,
                fighter_a TEXT NOT NULL,
                fighter_b TEXT NOT NULL,
                winner TEXT,
                reason TEXT,
                turns INTEGER,
                started_at TEXT NOT NULL,
                ended_at TEXT
            )""",
            """
            CREATE TABLE IF NOT EXISTS duel_turns (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                duel_id TEXT NOT NULL REFERENCES duels(duel_id),
                turn INTEGER NOT NULL,
                actor TEXT NOT NULL,
                action TEXT NOT NULL,
                hp_a INTEGER NOT NULL,
                hp_b INTEGER NOT NULL,
                log TEXT NOT NULL,
                at TEXT NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS expedition_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                seed INTEGER,
                kind TEXT NOT NULL,
                floor INTEGER,
                x INTEGER,
                y INTEGER,
                facing TEXT,
                text TEXT,
                at TEXT NOT NULL
            )""",
            """
            CREATE VIEW IF NOT EXISTS v_duel_records AS
            SELECT name, SUM(won) AS wins, SUM(lost) AS losses FROM (
                SELECT fighter_a AS name, winner = fighter_a AS won, winner = fighter_b AS lost FROM duels
                WHERE winner IS NOT NULL
                UNION ALL
                SELECT fighter_b, winner = fighter_b, winner = fighter_a FROM duels WHERE winner IS NOT NULL
            ) GROUP BY name"""
    };

    private final Connection connection;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(Threads.daemon("server-db"));

    public ServerDatabase(String jdbcUrl) throws SQLException {
        connection = DriverManager.getConnection(jdbcUrl);
        try (Statement st = connection.createStatement()) {
            for (String sql : SCHEMA) {
                st.execute(sql);
            }
        }
    }

    public static ServerDatabase openFile(String path) throws SQLException {
        return new ServerDatabase("jdbc:sqlite:" + path);
    }

    public static ServerDatabase inMemory() throws SQLException {
        return new ServerDatabase("jdbc:sqlite::memory:");
    }

    private static String now() {
        return LocalDateTime.now().withNano(0).toString();
    }

    // ---- writes (queued) -------------------------------------------------------------------

    /** A database write; runs on the writer thread. */
    @FunctionalInterface
    private interface Write {
        void run(Connection c) throws SQLException;
    }

    private void submit(Write write) {
        if (writer.isShutdown()) {
            return;
        }
        writer.execute(() -> {
            synchronized (connection) {
                try {
                    write.run(connection);
                } catch (SQLException e) {
                    System.err.println("server.db write failed: " + e.getMessage());
                }
            }
        });
    }

    /** Runs an INSERT/UPDATE with the given parameters on the writer thread. */
    private void update(String sql, Object... params) {
        submit(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                for (int i = 0; i < params.length; i++) {
                    ps.setObject(i + 1, params[i]);
                }
                ps.executeUpdate();
            }
        });
    }

    public void connected(String sessionKey, String address) {
        update("INSERT INTO connections (session_key, address, connected_at) VALUES (?, ?, ?)",
                sessionKey, address, now());
    }

    public void named(String sessionKey, String name) {
        update("UPDATE connections SET name = ? WHERE session_key = ?", name, sessionKey);
    }

    public void disconnected(String sessionKey) {
        update("UPDATE connections SET disconnected_at = ? WHERE session_key = ?", now(), sessionKey);
    }

    public void chat(String sender, String text) {
        update("INSERT INTO chat_messages (sender, text, sent_at) VALUES (?, ?, ?)", sender, text, now());
    }

    public void score(Protocol.ScoreEntry e) {
        update("INSERT INTO scores (name, score, floor, class, submitted_at) VALUES (?, ?, ?, ?, ?)",
                e.name(), e.score(), e.floor(), e.characterClass(), now());
    }

    public void duelStarted(String duelId, String a, String b) {
        update("INSERT INTO duels (duel_id, fighter_a, fighter_b, started_at) VALUES (?, ?, ?, ?)", duelId, a, b, now());
    }

    public void duelTurn(String duelId, int turn, String actor, String action, int hpA, int hpB, String log) {
        update("INSERT INTO duel_turns (duel_id, turn, actor, action, hp_a, hp_b, log, at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)", duelId, turn, actor, action, hpA, hpB, log, now());
    }

    public void duelEnded(String duelId, String winner, String reason, int turns) {
        update("UPDATE duels SET winner = ?, reason = ?, turns = ?, ended_at = ? WHERE duel_id = ?",
                winner, reason, turns, now(), duelId);
    }

    public void expedition(String name, Long seed, String kind, int floor, int x, int y, String facing, String text) {
        update("INSERT INTO expedition_log (name, seed, kind, floor, x, y, facing, text, at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", name, seed, kind, floor, x, y, facing, text, now());
    }

    // ---- reads (start-up and tests) -----------------------------------------------------------

    /** The best scores ever submitted, highest first. */
    public List<Protocol.ScoreEntry> topScores(int limit) throws SQLException {
        synchronized (connection) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT name, score, floor, class FROM scores ORDER BY score DESC, id ASC LIMIT ?")) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    List<Protocol.ScoreEntry> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(new Protocol.ScoreEntry(rs.getString("name"), rs.getInt("score"),
                                rs.getInt("floor"), rs.getString("class")));
                    }
                    return result;
                }
            }
        }
    }

    /** Wins and losses of every duelist: name -> {wins, losses}. */
    public Map<String, int[]> duelRecords() throws SQLException {
        synchronized (connection) {
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT name, wins, losses FROM v_duel_records")) {
                Map<String, int[]> result = new HashMap<>();
                while (rs.next()) {
                    result.put(rs.getString("name"), new int[]{rs.getInt("wins"), rs.getInt("losses")});
                }
                return result;
            }
        }
    }

    /** Number of rows in a table (for tests and the server console). */
    public int count(String table) throws SQLException {
        if (!table.matches("[a-z_]+")) {
            throw new IllegalArgumentException("Bad table name: " + table);
        }
        synchronized (connection) {
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** Waits until every queued write is done. */
    public void flush() throws InterruptedException {
        try {
            writer.submit(() -> { }).get(5, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException("server.db writer is stuck", e);
        }
    }

    @Override
    public void close() throws SQLException {
        writer.shutdown();
        try {
            writer.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (connection) {
            connection.close();
        }
    }
}
