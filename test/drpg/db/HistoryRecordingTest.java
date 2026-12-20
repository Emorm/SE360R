package drpg.db;

import drpg.history.EventType;
import drpg.history.GameEvent;
import drpg.history.HistoryRecorder;
import drpg.history.RunInfo;
import drpg.model.CharacterClass;
import drpg.model.SaveGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The full history: runs, events with stats, character snapshots, views and the read-only console. */
class HistoryRecordingTest {

    private Database db;
    private HistoryDao dao;

    @BeforeEach
    void open() throws SQLException {
        db = Database.inMemory();
        dao = new HistoryDao(db);
    }

    @AfterEach
    void close() throws SQLException {
        db.close();
    }

    private static GameEvent event(EventType type, String subject, int x, SaveGame snapshot) {
        return new GameEvent("Ege", type, subject, type + " " + subject, "2026-12-20T12:00:0" + (x % 10),
                1, x, 5, "EAST", 2, 150, 18, 22, 4, 6, 40, snapshot);
    }

    private static SaveGame save() {
        // weapon 1 and armor 21 are default items; two potions (id 40) in the bag
        return new SaveGame("Ege", CharacterClass.THIEF, 10, 12, 16, 11, 2, 150, 18, 4, 40, 3,
                1, 21, List.of(40, 40), 7L, 1, 3, 5, "EAST", 12, "");
    }

    @Test
    void eventsAreStoredWithTheirRunAndStats() throws SQLException {
        long run = dao.startRun("Ege", "THIEF", 7L, "RUN_STARTED", "2026-12-20T12:00");
        dao.insertEvents(List.of(
                new HistoryDao.EventRow(run, event(EventType.MOVE, "EAST", 3, null)),
                new HistoryDao.EventRow(run, event(EventType.MOVE, "EAST", 4, null)),
                new HistoryDao.EventRow(run, event(EventType.VICTORY, "Goblin", 4, null))));

        HistoryDao.Table steps = dao.historyOfRun(run);
        assertEquals(3, steps.rows().size());
        int hp = steps.columns().indexOf("hp");
        assertEquals(18, ((Number) steps.rows().get(0)[hp]).intValue());

        HistoryDao.Table runs = dao.runs();
        assertEquals(2, ((Number) runs.rows().get(0)[runs.columns().indexOf("steps")]).intValue());
        assertEquals(1, ((Number) runs.rows().get(0)[runs.columns().indexOf("kills")]).intValue());
        assertEquals("playing", runs.rows().get(0)[runs.columns().indexOf("ending")]);

        dao.endRun(run, "DIED", 321, 1, 2, "2026-12-20T12:05");
        runs = dao.runs();
        assertEquals("DIED", runs.rows().get(0)[runs.columns().indexOf("ending")]);
    }

    @Test
    void snapshotsKeepEveryCharacterDetail() throws SQLException {
        long run = dao.startRun("Ege", "THIEF", 7L, "RUN_STARTED", "2026-12-20T12:00");
        dao.add(run, event(EventType.LEVEL_UP, "level 2", 3, save()));

        HistoryDao.Table snaps = dao.snapshotsOfRun(run);
        assertEquals(1, snaps.rows().size());
        Object[] row = snaps.rows().get(0);
        assertEquals("LEVEL_UP", row[snaps.columns().indexOf("reason")]);
        assertEquals(16, ((Number) row[snaps.columns().indexOf("dex")]).intValue());
        String inventory = (String) row[snaps.columns().indexOf("inventory")];
        assertTrue(inventory.contains(","), "both potions are listed: " + inventory);
        assertTrue(((String) row[snaps.columns().indexOf("weapon")]).length() > 0);
    }

    @Test
    void killsByEnemyViewGroupsVictories() throws SQLException {
        dao.insertEvents(List.of(
                new HistoryDao.EventRow(null, event(EventType.VICTORY, "Goblin", 1, null)),
                new HistoryDao.EventRow(null, event(EventType.VICTORY, "Goblin", 2, null)),
                new HistoryDao.EventRow(null, event(EventType.VICTORY, "Rat", 3, null))));
        HistoryDao.Table kills = dao.query("SELECT enemy, kills FROM v_kills_by_enemy");
        assertEquals("Goblin", kills.rows().get(0)[0]);
        assertEquals(2, ((Number) kills.rows().get(0)[1]).intValue());
    }

    @Test
    void consoleOnlyReads() throws SQLException {
        dao.add("Ege", "MOVE", 1, 1, 1, "NORTH", "x");
        assertEquals(1, dao.readOnlyQuery("SELECT * FROM game_history;").rows().size());
        assertThrows(SQLException.class, () -> dao.readOnlyQuery("DELETE FROM game_history"));
        assertThrows(SQLException.class, () -> dao.readOnlyQuery("SELECT 1; DELETE FROM game_history"));
        // a writing statement disguised as a query is stopped by PRAGMA query_only
        assertThrows(SQLException.class,
                () -> dao.readOnlyQuery("WITH x AS (SELECT 1) DELETE FROM game_history"));
        assertEquals(1, dao.count(), "nothing was deleted");
        dao.add("Ege", "MOVE", 1, 1, 2, "NORTH", "y"); // and writing works again afterwards
        assertEquals(2, dao.count());
    }

    @Test
    void oldDatabasesGetTheNewColumns(@TempDir Path dir) throws SQLException {
        String url = "jdbc:sqlite:" + dir.resolve("old.db");
        try (Connection c = DriverManager.getConnection(url); Statement st = c.createStatement()) {
            // the table exactly as the first version of the history created it
            st.execute("""
                    CREATE TABLE game_history (id INTEGER PRIMARY KEY AUTOINCREMENT, character_name TEXT NOT NULL,
                    action TEXT NOT NULL, floor INTEGER NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL,
                    facing TEXT NOT NULL, detail TEXT, created_at TEXT NOT NULL)""");
            st.execute("INSERT INTO game_history (character_name, action, floor, x, y, facing, detail, created_at)"
                    + " VALUES ('Old', 'MOVE', 1, 2, 3, 'NORTH', 'old row', '2026-12-01T10:00')");
        }
        try (Database upgraded = new Database(url)) {
            HistoryDao h = new HistoryDao(upgraded);
            h.add(null, event(EventType.MOVE, "EAST", 1, null));
            assertEquals(2, h.count());
            assertEquals(1, h.findByCharacter("Old").size(), "the old row is still there");
        }
    }

    @Test
    void recorderWritesEverythingOnItsOwnThread() throws Exception {
        HistoryRecorder recorder = new HistoryRecorder(dao);
        HistoryRecorder.Run run = recorder.beginRun(new RunInfo("Ege", "THIEF", 7L, EventType.RUN_STARTED),
                "2026-12-20T12:00");
        for (int i = 0; i < 500; i++) {
            recorder.log(run, event(EventType.MOVE, "EAST", i, null));
        }
        recorder.log(null, GameEvent.outside("Ege", EventType.CHAT_SENT, "Ege", "hello", "2026-12-20T12:01"));
        recorder.endRun(run, "QUIT", 10, 1, 2, "2026-12-20T12:02");
        recorder.close(); // join()s the writer thread

        assertTrue(run.id() > 0);
        assertEquals(500, dao.historyOfRun(run.id()).rows().size());
        assertEquals(1, dao.outsideEvents().rows().size());
        HistoryDao.Table runs = dao.runs();
        assertEquals("QUIT", runs.rows().get(0)[runs.columns().indexOf("ending")]);
    }

    @Test
    void playersCanWriteNotesAboutARun() throws SQLException {
        long run = dao.startRun("Ege", "THIEF", 7L, "RUN_STARTED", "2026-12-20T12:00");
        dao.setRunNotes(run, "  Died to the rat king. Bring more potions!  ");
        HistoryDao.Table runs = dao.runs();
        assertEquals("Died to the rat king. Bring more potions!", runs.rows().get(0)[runs.columns().indexOf("notes")]);

        dao.setRunNotes(run, "x".repeat(500));
        runs = dao.runs();
        assertEquals(HistoryDao.MAX_NOTES, ((String) runs.rows().get(0)[runs.columns().indexOf("notes")]).length());
        assertThrows(SQLException.class, () -> dao.setRunNotes(9999, "no such run"));
    }

    @Test
    void oldRunsTablesAndViewsAreUpgraded(@TempDir Path dir) throws SQLException {
        String url = "jdbc:sqlite:" + dir.resolve("runs.db");
        try (Connection c = DriverManager.getConnection(url); Statement st = c.createStatement()) {
            // runs and v_runs as the version before notes created them
            st.execute("""
                    CREATE TABLE runs (id INTEGER PRIMARY KEY AUTOINCREMENT, character_name TEXT NOT NULL,
                    class TEXT NOT NULL, seed INTEGER NOT NULL, start_reason TEXT NOT NULL, started_at TEXT NOT NULL,
                    ended_at TEXT, end_reason TEXT, final_score INTEGER, final_floor INTEGER, final_level INTEGER)""");
            st.execute("INSERT INTO runs (character_name, class, seed, start_reason, started_at)"
                    + " VALUES ('Old', 'MAGE', 1, 'RUN_STARTED', '2026-12-01T10:00')");
            st.execute("CREATE VIEW v_runs AS SELECT id, character_name AS name FROM runs");
        }
        try (Database upgraded = new Database(url)) {
            HistoryDao h = new HistoryDao(upgraded);
            HistoryDao.Table runs = h.runs();
            assertTrue(runs.columns().contains("notes"), "the view was rebuilt: " + runs.columns());
            assertEquals("", runs.rows().get(0)[runs.columns().indexOf("notes")]);
            assertEquals("Old", runs.rows().get(0)[runs.columns().indexOf("name")]);
        }
    }
}
