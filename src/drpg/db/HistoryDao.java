package drpg.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Saves every move of the game into the game_history table. */
public class HistoryDao {

    private final Database db;

    public HistoryDao(Database db) {
        this.db = db;
    }

    /** Adds one row: who did what, where and when. */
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
}
