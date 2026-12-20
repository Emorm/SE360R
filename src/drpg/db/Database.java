package drpg.db;

import drpg.model.EnemyTemplate;
import drpg.model.Item;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

/**
 * Owns the single SQLite connection. DAOs lock on this object while they use the connection,
 * so the UI worker threads and the autosave thread never use it at the same time.
 */
public class Database implements AutoCloseable {

    public static final String DEFAULT_FILE = "drpg.db";

    private static final String[] SCHEMA = {
            """
            CREATE TABLE IF NOT EXISTS items (
                id INTEGER PRIMARY KEY,
                name TEXT NOT NULL UNIQUE,
                type TEXT NOT NULL,
                power INTEGER NOT NULL,
                value INTEGER NOT NULL,
                min_floor INTEGER NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS enemies (
                id INTEGER PRIMARY KEY,
                name TEXT NOT NULL UNIQUE,
                hp INTEGER NOT NULL,
                armor_class INTEGER NOT NULL,
                attack_bonus INTEGER NOT NULL,
                damage TEXT NOT NULL,
                xp INTEGER NOT NULL,
                gold INTEGER NOT NULL,
                min_floor INTEGER NOT NULL,
                max_floor INTEGER NOT NULL,
                color TEXT NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS characters (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE,
                class TEXT NOT NULL,
                str INTEGER NOT NULL,
                intel INTEGER NOT NULL,
                dex INTEGER NOT NULL,
                con INTEGER NOT NULL,
                level INTEGER NOT NULL,
                xp INTEGER NOT NULL,
                hp INTEGER NOT NULL,
                mp INTEGER NOT NULL,
                gold INTEGER NOT NULL,
                kills INTEGER NOT NULL,
                weapon_id INTEGER NOT NULL,
                armor_id INTEGER NOT NULL,
                updated_at TEXT NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS saves (
                character_id INTEGER PRIMARY KEY REFERENCES characters(id) ON DELETE CASCADE,
                seed INTEGER NOT NULL,
                floor INTEGER NOT NULL,
                x INTEGER NOT NULL,
                y INTEGER NOT NULL,
                facing TEXT NOT NULL,
                steps INTEGER NOT NULL,
                saved_at TEXT NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS inventory (
                character_id INTEGER NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
                slot INTEGER NOT NULL,
                item_id INTEGER NOT NULL REFERENCES items(id),
                PRIMARY KEY (character_id, slot)
            )""",
            """
            CREATE TABLE IF NOT EXISTS high_scores (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                class TEXT NOT NULL,
                level INTEGER NOT NULL,
                floor INTEGER NOT NULL,
                score INTEGER NOT NULL,
                achieved_at TEXT NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS game_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                character_name TEXT NOT NULL,
                action TEXT NOT NULL,
                floor INTEGER NOT NULL,
                x INTEGER NOT NULL,
                y INTEGER NOT NULL,
                facing TEXT NOT NULL,
                detail TEXT,
                created_at TEXT NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS runs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                character_name TEXT NOT NULL,
                class TEXT NOT NULL,
                seed INTEGER NOT NULL,
                start_reason TEXT NOT NULL,
                started_at TEXT NOT NULL,
                ended_at TEXT,
                end_reason TEXT,
                final_score INTEGER,
                final_floor INTEGER,
                final_level INTEGER
            )""",
            """
            CREATE TABLE IF NOT EXISTS character_snapshots (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                history_id INTEGER NOT NULL UNIQUE REFERENCES game_history(id) ON DELETE CASCADE,
                name TEXT NOT NULL,
                class TEXT NOT NULL,
                str INTEGER NOT NULL,
                intel INTEGER NOT NULL,
                dex INTEGER NOT NULL,
                con INTEGER NOT NULL,
                level INTEGER NOT NULL,
                xp INTEGER NOT NULL,
                hp INTEGER NOT NULL,
                mp INTEGER NOT NULL,
                gold INTEGER NOT NULL,
                kills INTEGER NOT NULL,
                weapon_id INTEGER NOT NULL,
                armor_id INTEGER NOT NULL,
                steps INTEGER NOT NULL
            )""",
            """
            CREATE TABLE IF NOT EXISTS snapshot_items (
                snapshot_id INTEGER NOT NULL REFERENCES character_snapshots(id) ON DELETE CASCADE,
                slot INTEGER NOT NULL,
                item_id INTEGER NOT NULL,
                PRIMARY KEY (snapshot_id, slot)
            )"""
    };

    /**
     * Columns added to {@code game_history} after its first version. Databases created by the first
     * version get them with ALTER TABLE (see {@link #addMissingColumns}).
     */
    private static final String[][] HISTORY_COLUMNS = {
            {"run_id", "INTEGER REFERENCES runs(id)"},
            {"subject", "TEXT NOT NULL DEFAULT ''"},
            {"level", "INTEGER NOT NULL DEFAULT 0"},
            {"xp", "INTEGER NOT NULL DEFAULT 0"},
            {"hp", "INTEGER NOT NULL DEFAULT 0"},
            {"max_hp", "INTEGER NOT NULL DEFAULT 0"},
            {"mp", "INTEGER NOT NULL DEFAULT 0"},
            {"max_mp", "INTEGER NOT NULL DEFAULT 0"},
            {"gold", "INTEGER NOT NULL DEFAULT 0"}
    };

    /** Columns added to {@code runs} after its first version. */
    private static final String[][] RUNS_COLUMNS = {
            {"notes", "TEXT NOT NULL DEFAULT ''"} // the player's own words about a run, edited in the history window
    };

    /** Indexes and views, created after the tables are complete. Also handy in DB Browser for SQLite. */
    private static final String[] VIEWS = {
            "CREATE INDEX IF NOT EXISTS history_by_run ON game_history (run_id, id)",
            "CREATE INDEX IF NOT EXISTS history_by_character ON game_history (character_name, id)",
            "CREATE INDEX IF NOT EXISTS history_by_action ON game_history (action)",
            """
            CREATE VIEW IF NOT EXISTS v_runs AS
            SELECT r.id, r.character_name AS name, r.class, r.seed, r.start_reason AS started_as,
                   r.started_at, r.ended_at, COALESCE(r.end_reason, 'playing') AS ending,
                   r.final_score AS score, r.final_floor AS floor, r.final_level AS level,
                   COALESCE(SUM(h.action = 'MOVE'), 0) AS steps,
                   COALESCE(SUM(h.action = 'VICTORY'), 0) AS kills,
                   COALESCE(SUM(h.action IN ('ATTACK', 'ABILITY', 'POTION', 'FLEE')), 0) AS combat_rounds,
                   COUNT(h.id) AS events, r.notes
            FROM runs r LEFT JOIN game_history h ON h.run_id = r.id
            GROUP BY r.id""",
            """
            CREATE VIEW IF NOT EXISTS v_snapshots AS
            SELECT h.run_id, h.id AS history_id, h.created_at AS at, h.action AS reason, s.name, s.class,
                   s.level, s.xp, s.hp, h.max_hp, s.mp, h.max_mp, s.str, s.intel, s.dex, s.con,
                   s.gold, s.kills, s.steps,
                   CASE WHEN s.weapon_id <= 0 THEN 'Fists' ELSE COALESCE(w.name, '?') END AS weapon,
                   CASE WHEN s.armor_id <= 0 THEN 'Clothes' ELSE COALESCE(a.name, '?') END AS armor,
                   (SELECT GROUP_CONCAT(i.name, ', ') FROM snapshot_items si JOIN items i ON i.id = si.item_id
                    WHERE si.snapshot_id = s.id) AS inventory
            FROM character_snapshots s
            JOIN game_history h ON h.id = s.history_id
            LEFT JOIN items w ON w.id = s.weapon_id
            LEFT JOIN items a ON a.id = s.armor_id""",
            """
            CREATE VIEW IF NOT EXISTS v_kills_by_enemy AS
            SELECT subject AS enemy, COUNT(*) AS kills, MIN(floor) AS first_floor, MAX(floor) AS deepest_floor
            FROM game_history WHERE action = 'VICTORY'
            GROUP BY subject ORDER BY kills DESC, enemy""",
            """
            CREATE VIEW IF NOT EXISTS v_deaths AS
            SELECT created_at AS at, character_name AS name, floor, level, subject AS killed_by
            FROM game_history WHERE action = 'DEFEAT' ORDER BY id DESC""",
            """
            CREATE VIEW IF NOT EXISTS v_action_counts AS
            SELECT action, COUNT(*) AS times, MIN(created_at) AS first_time, MAX(created_at) AS last_time
            FROM game_history GROUP BY action ORDER BY times DESC""",
            """
            CREATE VIEW IF NOT EXISTS v_duels AS
            SELECT created_at AS at, character_name AS name, subject AS opponent, detail AS result
            FROM game_history WHERE action = 'DUEL_ENDED' ORDER BY id DESC"""
    };

    private final Connection connection;

    public Database(String jdbcUrl) throws SQLException {
        connection = DriverManager.getConnection(jdbcUrl);
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
        }
        createSchema();
        addMissingColumns("game_history", HISTORY_COLUMNS);
        addMissingColumns("runs", RUNS_COLUMNS);
        createViews();
        seedDefaults();
    }

    /** Opens (or creates) a database file next to the program. */
    public static Database openFile(String path) throws SQLException {
        return new Database("jdbc:sqlite:" + path);
    }

    /** A fresh database that lives only in memory. Used by the unit tests. */
    public static Database inMemory() throws SQLException {
        return new Database("jdbc:sqlite::memory:");
    }

    Connection connection() {
        return connection;
    }

    private synchronized void createSchema() throws SQLException {
        try (Statement st = connection.createStatement()) {
            for (String sql : SCHEMA) {
                st.execute(sql);
            }
        }
    }

    /**
     * Adds newer columns to a table made by an older version of the game. {@link DatabaseMetaData}
     * tells which columns the table already has; ALTER TABLE adds the rest and keeps every old row.
     */
    private synchronized void addMissingColumns(String table, String[][] columns) throws SQLException {
        Set<String> existing = new HashSet<>();
        DatabaseMetaData meta = connection.getMetaData();
        try (ResultSet rs = meta.getColumns(null, null, table, null)) {
            while (rs.next()) {
                existing.add(rs.getString("COLUMN_NAME").toLowerCase());
            }
        }
        try (Statement st = connection.createStatement()) {
            for (String[] column : columns) {
                if (!existing.contains(column[0])) {
                    st.execute("ALTER TABLE " + table + " ADD COLUMN " + column[0] + " " + column[1]);
                }
            }
        }
    }

    /** Views store no data, so they are rebuilt on every start: an older version of a view is replaced. */
    private synchronized void createViews() throws SQLException {
        try (Statement st = connection.createStatement()) {
            for (String sql : VIEWS) {
                String prefix = "CREATE VIEW IF NOT EXISTS ";
                if (sql.startsWith(prefix)) {
                    String name = sql.substring(prefix.length()).split("\\s+")[0];
                    st.execute("DROP VIEW IF EXISTS " + name);
                }
                st.execute(sql);
            }
        }
    }

    /** Inserts the default items and enemies. Existing rows (same id) are left alone. */
    private synchronized void seedDefaults() throws SQLException {
        try (PreparedStatement items = connection.prepareStatement(
                "INSERT OR IGNORE INTO items (id, name, type, power, value, min_floor) VALUES (?, ?, ?, ?, ?, ?)");
             PreparedStatement enemies = connection.prepareStatement(
                     "INSERT OR IGNORE INTO enemies (id, name, hp, armor_class, attack_bonus, damage, xp, gold,"
                             + " min_floor, max_floor, color) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            for (Item i : DefaultData.ITEMS) {
                items.setInt(1, i.id());
                items.setString(2, i.name());
                items.setString(3, i.type().name());
                items.setInt(4, i.power());
                items.setInt(5, i.value());
                items.setInt(6, i.minFloor());
                items.addBatch();
            }
            items.executeBatch();
            for (EnemyTemplate e : DefaultData.ENEMIES) {
                enemies.setInt(1, e.id());
                enemies.setString(2, e.name());
                enemies.setInt(3, e.hp());
                enemies.setInt(4, e.armorClass());
                enemies.setInt(5, e.attackBonus());
                enemies.setString(6, e.damage());
                enemies.setInt(7, e.xp());
                enemies.setInt(8, e.gold());
                enemies.setInt(9, e.minFloor());
                enemies.setInt(10, e.maxFloor());
                enemies.setString(11, e.color());
                enemies.addBatch();
            }
            enemies.executeBatch();
        }
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}
