package drpg.db;

import drpg.model.HighScore;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Local high score table. */
public class HighScoreDao {

    private final Database db;

    public HighScoreDao(Database db) {
        this.db = db;
    }

    public void add(HighScore score) throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "INSERT INTO high_scores (name, class, level, floor, score, achieved_at) VALUES (?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, score.name());
                ps.setString(2, score.characterClass());
                ps.setInt(3, score.level());
                ps.setInt(4, score.floor());
                ps.setInt(5, score.score());
                ps.setString(6, score.achievedAt());
                ps.executeUpdate();
            }
        }
    }

    /** The best scores, highest first. Ties go to the older entry. */
    public List<HighScore> top(int limit) throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT name, class, level, floor, score, achieved_at FROM high_scores"
                            + " ORDER BY score DESC, id ASC LIMIT ?")) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    List<HighScore> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(new HighScore(rs.getString("name"), rs.getString("class"), rs.getInt("level"),
                                rs.getInt("floor"), rs.getInt("score"), rs.getString("achieved_at")));
                    }
                    return result;
                }
            }
        }
    }
}
