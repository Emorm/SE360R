package drpg.db;

import drpg.model.CharacterClass;
import drpg.model.EnemyTemplate;
import drpg.model.HighScore;
import drpg.model.Item;
import drpg.model.ItemType;
import drpg.model.SaveGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** DAO tests on a fresh in-memory SQLite database for every test. */
class DaoTest {

    private Database db;

    @BeforeEach
    void open() throws SQLException {
        db = Database.inMemory();
    }

    @AfterEach
    void close() throws SQLException {
        db.close();
    }

    private static SaveGame sampleSave(String name, int floor, List<Integer> inventory) {
        return new SaveGame(name, CharacterClass.THIEF, 10, 12, 16, 11, 3, 420, 17, 5, 99, 7,
                1, 21, inventory, 123456789L, floor, 5, 6, "EAST", 250, "");
    }

    @Test
    void defaultItemsAreSeeded() throws SQLException {
        ItemDao dao = new ItemDao(db);
        List<Item> items = dao.findAll();
        assertEquals(DefaultData.ITEMS.size(), items.size());
        Optional<Item> sword = dao.findById(3);
        assertTrue(sword.isPresent());
        assertEquals("Short Sword", sword.get().name());
        assertEquals(ItemType.WEAPON, sword.get().type());
        assertFalse(dao.findById(12345).isPresent());
    }

    @Test
    void defaultEnemiesAreSeeded() throws SQLException {
        List<EnemyTemplate> enemies = new EnemyDao(db).findAll();
        assertEquals(DefaultData.ENEMIES, enemies);
    }

    @Test
    void reopeningAFileDatabaseKeepsDataWithoutDuplicates(@TempDir Path dir) throws SQLException {
        String file = dir.resolve("test.db").toString();
        try (Database first = Database.openFile(file)) {
            new SaveGameDao(first).save(sampleSave("Keeper", 2, List.of(40)));
        }
        try (Database second = Database.openFile(file)) {
            assertEquals(DefaultData.ITEMS.size(), new ItemDao(second).findAll().size());
            assertEquals(DefaultData.ENEMIES.size(), new EnemyDao(second).findAll().size());
            assertTrue(new SaveGameDao(second).load("Keeper").isPresent());
        }
    }

    @Test
    void saveAndLoadRoundTrip() throws SQLException {
        SaveGameDao dao = new SaveGameDao(db);
        SaveGame save = sampleSave("Shade", 4, List.of(40, 40, 5));
        dao.save(save);

        SaveGame loaded = dao.load("Shade").orElseThrow();
        assertEquals(save.characterClass(), loaded.characterClass());
        assertEquals(save.dexterity(), loaded.dexterity());
        assertEquals(save.level(), loaded.level());
        assertEquals(save.xp(), loaded.xp());
        assertEquals(save.hp(), loaded.hp());
        assertEquals(save.gold(), loaded.gold());
        assertEquals(save.kills(), loaded.kills());
        assertEquals(save.weaponId(), loaded.weaponId());
        assertEquals(save.armorId(), loaded.armorId());
        assertEquals(List.of(40, 40, 5), loaded.inventoryItemIds());
        assertEquals(save.seed(), loaded.seed());
        assertEquals(4, loaded.floor());
        assertEquals(5, loaded.x());
        assertEquals(6, loaded.y());
        assertEquals("EAST", loaded.facing());
        assertEquals(250, loaded.steps());
        assertFalse(loaded.savedAt().isEmpty());
    }

    @Test
    void savingAgainOverwritesTheSlot() throws SQLException {
        SaveGameDao dao = new SaveGameDao(db);
        dao.save(sampleSave("Shade", 1, List.of(40, 40)));
        dao.save(sampleSave("Shade", 6, List.of(41)));

        assertEquals(1, dao.listSaves().size());
        SaveGame loaded = dao.load("Shade").orElseThrow();
        assertEquals(6, loaded.floor());
        assertEquals(List.of(41), loaded.inventoryItemIds());
    }

    @Test
    void listAndDelete() throws SQLException {
        SaveGameDao dao = new SaveGameDao(db);
        dao.save(sampleSave("Alice", 2, List.of()));
        dao.save(sampleSave("Bob", 3, List.of(40)));
        assertEquals(2, dao.listSaves().size());

        assertTrue(dao.delete("Alice"));
        assertFalse(dao.delete("Alice"));
        assertTrue(dao.load("Alice").isEmpty());
        assertEquals(1, dao.listSaves().size());
        assertEquals("Bob", dao.listSaves().get(0).name());
    }

    @Test
    void loadingAMissingSaveIsEmpty() throws SQLException {
        assertTrue(new SaveGameDao(db).load("Nobody").isEmpty());
    }

    @Test
    void highScoresAreSortedAndLimited() throws SQLException {
        HighScoreDao dao = new HighScoreDao(db);
        dao.add(new HighScore("A", "Fighter", 2, 2, 300, "2026-01-01T10:00"));
        dao.add(new HighScore("B", "Mage", 5, 4, 900, "2026-01-02T10:00"));
        dao.add(new HighScore("C", "Thief", 1, 1, 50, "2026-01-03T10:00"));
        dao.add(new HighScore("D", "Thief", 3, 3, 900, "2026-01-04T10:00"));

        List<HighScore> top = dao.top(3);
        assertEquals(3, top.size());
        assertEquals("B", top.get(0).name(), "ties go to the older score");
        assertEquals("D", top.get(1).name());
        assertEquals("A", top.get(2).name());
    }
}
