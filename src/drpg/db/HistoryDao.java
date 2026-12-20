package drpg.db;

import drpg.history.GameEvent;
import drpg.model.SaveGame;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Saves every move of the game into the {@code game_history} table, plus one {@code runs} row per
 * play session and full character copies ({@code character_snapshots}) for the important moments.
 * Also reads the history back for the history window.
 */
public class HistoryDao {

    /** One event to insert, with the id of the run it belongs to (null for events outside a run). */
    public record EventRow(Long runId, GameEvent event) {
    }

    /** A query result: column names from {@link ResultSetMetaData} and the rows as objects. */
    public record Table(List<String> columns, List<Object[]> rows) {
        public Table {
            columns = List.copyOf(columns);
            rows = List.copyOf(rows);
        }
    }

    /** Most rows a query from the history window may return. */
    public static final int MAX_ROWS = 5000;

    private static final String INSERT_HISTORY = """
            INSERT INTO game_history (character_name, action, floor, x, y, facing, detail, created_at,
                                      run_id, subject, level, xp, hp, max_hp, mp, max_mp, gold)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""";

    private static final String INSERT_SNAPSHOT = """
            INSERT INTO character_snapshots (history_id, name, class, str, intel, dex, con, level, xp, hp, mp,
                                             gold, kills, weapon_id, armor_id, steps)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""";

    private final Database db;

    public HistoryDao(Database db) {
        this.db = db;
    }

    // ---- writing -------------------------------------------------------------------------

    /** Adds one row: who did what, where and when. (The first, simple version of the history.) */
    public void add(String characterName, String action, int floor, int x, int y, String facing, String detail)
            throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "INSERT INTO game_history (character_name, action, floor, x, y, facing, detail, created_at)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, characterName);
                ps.setString(2, action);
                ps.setInt(3, floor);
                ps.setInt(4, x);
                ps.setInt(5, y);
                ps.setString(6, facing);
                ps.setString(7, detail);
                ps.setString(8, LocalDateTime.now().withNano(0).toString());
                ps.executeUpdate();
            }
        }
    }

    /** Adds one full event right away (used when the game records without the background writer). */
    public void add(Long runId, GameEvent event) throws SQLException {
        insertEvents(List.of(new EventRow(runId, event)));
    }

    /**
     * Inserts many events in one transaction: much faster than one commit per row, and either all of
     * them are stored or none. Events with a snapshot also get a {@code character_snapshots} row
     * (and its {@code snapshot_items}), linked through the generated key of the history row.
     */
    public void insertEvents(List<EventRow> events) throws SQLException {
        if (events.isEmpty()) {
            return;
        }
        synchronized (db) {
            Connection c = db.connection();
            boolean oldAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try (PreparedStatement history = c.prepareStatement(INSERT_HISTORY, Statement.RETURN_GENERATED_KEYS);
                 PreparedStatement snapshot = c.prepareStatement(INSERT_SNAPSHOT, Statement.RETURN_GENERATED_KEYS);
                 PreparedStatement item = c.prepareStatement(
                         "INSERT INTO snapshot_items (snapshot_id, slot, item_id) VALUES (?, ?, ?)")) {
                for (EventRow row : events) {
                    GameEvent e = row.event();
                    history.setString(1, e.character());
                    history.setString(2, e.type().name());
                    history.setInt(3, e.floor());
                    history.setInt(4, e.x());
                    history.setInt(5, e.y());
                    history.setString(6, e.facing());
                    history.setString(7, e.detail());
                    history.setString(8, e.at());
                    history.setObject(9, row.runId()); // null is allowed: events outside a run
                    history.setString(10, e.subject());
                    history.setInt(11, e.level());
                    history.setInt(12, e.xp());
                    history.setInt(13, e.hp());
                    history.setInt(14, e.maxHp());
                    history.setInt(15, e.mp());
                    history.setInt(16, e.maxMp());
                    history.setInt(17, e.gold());
                    history.executeUpdate();
                    if (e.snapshot() != null) {
                        insertSnapshot(snapshot, item, generatedKey(history), e.snapshot());
                    }
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(oldAutoCommit);
            }
        }
    }

    private static void insertSnapshot(PreparedStatement ps, PreparedStatement item, long historyId, SaveGame s)
            throws SQLException {
        ps.setLong(1, historyId);
        ps.setString(2, s.name());
        ps.setString(3, s.characterClass().name());
        ps.setInt(4, s.strength());
        ps.setInt(5, s.intelligence());
        ps.setInt(6, s.dexterity());
        ps.setInt(7, s.constitution());
        ps.setInt(8, s.level());
        ps.setInt(9, s.xp());
        ps.setInt(10, s.hp());
        ps.setInt(11, s.mp());
        ps.setInt(12, s.gold());
        ps.setInt(13, s.kills());
        ps.setInt(14, s.weaponId());
        ps.setInt(15, s.armorId());
        ps.setInt(16, s.steps());
        ps.executeUpdate();
        long snapshotId = generatedKey(ps);
        int slot = 0;
        for (int itemId : s.inventoryItemIds()) {
            item.setLong(1, snapshotId);
            item.setInt(2, slot++);
            item.setInt(3, itemId);
            item.addBatch();
        }
        item.executeBatch();
    }

    private static long generatedKey(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (!keys.next()) {
                throw new SQLException("No generated key");
            }
            return keys.getLong(1);
        }
    }

    /** Creates the row for a new run and returns its id. */
    public long startRun(String name, String characterClass, long seed, String startReason, String at)
            throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "INSERT INTO runs (character_name, class, seed, start_reason, started_at) VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name);
                ps.setString(2, characterClass);
                ps.setLong(3, seed);
                ps.setString(4, startReason);
                ps.setString(5, at);
                ps.executeUpdate();
                return generatedKey(ps);
            }
        }
    }

    /** Fills in how a run ended. Only the first ending counts. */
    public void endRun(long runId, String reason, int score, int floor, int level, String at) throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement("""
                    UPDATE runs SET ended_at = ?, end_reason = ?, final_score = ?, final_floor = ?, final_level = ?
                    WHERE id = ? AND ended_at IS NULL""")) {
                ps.setString(1, at);
                ps.setString(2, reason);
                ps.setInt(3, score);
                ps.setInt(4, floor);
                ps.setInt(5, level);
                ps.setLong(6, runId);
                ps.executeUpdate();
            }
        }
    }

    // ---- reading -----------------------------------------------------------------------------

    /** Returns the whole history of one character, oldest first. */
    public List<String> findByCharacter(String characterName) throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT action, floor, x, y, facing, detail, created_at FROM game_history"
                            + " WHERE character_name = ? ORDER BY id")) {
                ps.setString(1, characterName);
                try (ResultSet rs = ps.executeQuery()) {
                    List<String> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(rs.getString("created_at") + " " + rs.getString("action")
                                + " floor " + rs.getInt("floor")
                                + " (" + rs.getInt("x") + "," + rs.getInt("y") + ") " + rs.getString("facing")
                                + " " + rs.getString("detail"));
                    }
                    return result;
                }
            }
        }
    }

    /** Every run, newest first (from the {@code v_runs} view). */
    /** Longest note a player can write about a run. */
    public static final int MAX_NOTES = 200;

    /** Stores the player's note about a run (edited in the Runs table of the history window). */
    public void setRunNotes(long runId, String notes) throws SQLException {
        String text = notes == null ? "" : notes.strip();
        if (text.length() > MAX_NOTES) {
            text = text.substring(0, MAX_NOTES);
        }
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement("UPDATE runs SET notes = ? WHERE id = ?")) {
                ps.setString(1, text);
                ps.setLong(2, runId);
                if (ps.executeUpdate() != 1) {
                    throw new SQLException("No run with id " + runId);
                }
            }
        }
    }

    public Table runs() throws SQLException {
        return query("SELECT * FROM v_runs ORDER BY id DESC");
    }

    /** The history of one run, oldest first. */
    public Table historyOfRun(long runId) throws SQLException {
        return query("""
                SELECT id, created_at AS at, action, subject, detail, floor, x, y, facing,
                       level, xp, hp, max_hp, mp, max_mp, gold
                FROM game_history WHERE run_id = ? ORDER BY id""", runId);
    }

    /** The full character copies of one run, oldest first. */
    public Table snapshotsOfRun(long runId) throws SQLException {
        return query("SELECT * FROM v_snapshots WHERE run_id = ? ORDER BY history_id", runId);
    }

    /** Events that happened outside a run (lobby, chat, duels without a character...). */
    public Table outsideEvents() throws SQLException {
        return query("""
                SELECT id, created_at AS at, character_name AS name, action, subject, detail
                FROM game_history WHERE run_id IS NULL AND floor = 0 ORDER BY id DESC""");
    }

    /** Number of rows in game_history. */
    public int count() throws SQLException {
        Table t = query("SELECT COUNT(*) FROM game_history");
        return ((Number) t.rows().get(0)[0]).intValue();
    }

    /**
     * Runs a SELECT with parameters and returns the result as a {@link Table}. The column names come
     * from {@link ResultSetMetaData}, so any query (or view) can be shown in a JTable.
     */
    public Table query(String sql, Object... params) throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(sql)) {
                for (int i = 0; i < params.length; i++) {
                    ps.setObject(i + 1, params[i]);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    return toTable(rs);
                }
            }
        }
    }

    /**
     * Runs a query typed by the player in the history window. Only reading statements are accepted,
     * and SQLite's {@code query_only} mode is switched on while it runs, so even a clever statement
     * cannot change or delete anything.
     */
    public Table readOnlyQuery(String sql) throws SQLException {
        String trimmed = sql.strip();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).strip();
        }
        String first = trimmed.split("\\s+", 2)[0].toUpperCase(Locale.ROOT);
        if (!first.equals("SELECT") && !first.equals("WITH") && !first.equals("EXPLAIN")) {
            throw new SQLException("Only SELECT queries are allowed here.");
        }
        if (trimmed.contains(";")) {
            throw new SQLException("Please run one statement at a time.");
        }
        synchronized (db) {
            Connection c = db.connection();
            try (Statement st = c.createStatement()) {
                st.execute("PRAGMA query_only = ON");
                st.setMaxRows(MAX_ROWS);
                try (ResultSet rs = st.executeQuery(trimmed)) {
                    return toTable(rs);
                }
            } finally {
                try (Statement st = c.createStatement()) {
                    st.execute("PRAGMA query_only = OFF");
                }
            }
        }
    }

    private static Table toTable(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        List<String> columns = new ArrayList<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            columns.add(meta.getColumnLabel(i));
        }
        List<Object[]> rows = new ArrayList<>();
        while (rs.next() && rows.size() < MAX_ROWS) {
            Object[] row = new Object[columns.size()];
            for (int i = 0; i < row.length; i++) {
                row[i] = rs.getObject(i + 1);
            }
            rows.add(row);
        }
        return new Table(columns, rows);
    }
}
