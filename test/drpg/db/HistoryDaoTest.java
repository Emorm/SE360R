package drpg.db;

import drpg.game.GameSession;
import drpg.model.CharacterClass;
import drpg.model.Player;
import drpg.model.Stats;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HistoryDaoTest {

    private Database db;
    private HistoryDao history;

    @BeforeEach
    void open() throws SQLException {
        db = Database.inMemory();
        history = new HistoryDao(db);
    }

    @AfterEach
    void close() throws SQLException {
        db.close();
    }

    @Test
    void addedRowsComeBackInOrder() throws SQLException {
        history.add("Ege", "MOVE", 1, 5, 6, "NORTH", "Moved NORTH");
        history.add("Ege", "TURN_LEFT", 1, 5, 6, "WEST", "Now facing WEST");
        history.add("Emir", "MOVE", 2, 1, 1, "EAST", "Moved EAST");

        List<String> ege = history.findByCharacter("Ege");
        assertEquals(2, ege.size());
        assertTrue(ege.get(0).contains("MOVE"));
        assertTrue(ege.get(1).contains("TURN_LEFT"));
    }

    @Test
    void everyTurnOfTheGameIsRecorded() throws SQLException {
        Player player = Player.create("Ege", CharacterClass.FIGHTER, new Stats(12, 8, 12, 12));
        GameSession session = new GameSession(player, 42L, List.of(), List.of(), new Random(1));
        session.enterFloor(1);
        session.setHistory(history);

        session.turnLeft();
        session.turnRight();
        session.turnRight();

        List<String> rows = history.findByCharacter("Ege");
        assertEquals(3, rows.size());
        assertTrue(rows.get(0).contains("TURN_LEFT"));
        assertTrue(rows.get(2).contains("TURN_RIGHT"));
    }
}
