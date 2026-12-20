package drpg.db;

import drpg.model.EnemyTemplate;
import drpg.model.Item;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;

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
            )"""
    };

    private final Connection connection;

    public Database(String jdbcUrl) throws SQLException {
        connection = DriverManager.getConnection(jdbcUrl);
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
        }
        createSchema();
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
