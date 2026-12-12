package drpg.db;

import drpg.model.EnemyTemplate;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Reads enemy definitions. */
public class EnemyDao {

    private final Database db;

    public EnemyDao(Database db) {
        this.db = db;
    }

    public List<EnemyTemplate> findAll() throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT id, name, hp, armor_class, attack_bonus, damage, xp, gold, min_floor, max_floor, color"
                            + " FROM enemies ORDER BY id");
                 ResultSet rs = ps.executeQuery()) {
                List<EnemyTemplate> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new EnemyTemplate(rs.getInt("id"), rs.getString("name"), rs.getInt("hp"),
                            rs.getInt("armor_class"), rs.getInt("attack_bonus"), rs.getString("damage"),
                            rs.getInt("xp"), rs.getInt("gold"), rs.getInt("min_floor"), rs.getInt("max_floor"),
                            rs.getString("color")));
                }
                return result;
            }
        }
    }
}
