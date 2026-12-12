package drpg.db;

import drpg.model.Item;
import drpg.model.ItemType;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reads item definitions. */
public class ItemDao {

    private final Database db;

    public ItemDao(Database db) {
        this.db = db;
    }

    public List<Item> findAll() throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT id, name, type, power, value, min_floor FROM items ORDER BY id");
                 ResultSet rs = ps.executeQuery()) {
                List<Item> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(read(rs));
                }
                return result;
            }
        }
    }

    public Optional<Item> findById(int id) throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT id, name, type, power, value, min_floor FROM items WHERE id = ?")) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(read(rs)) : Optional.empty();
                }
            }
        }
    }

    private static Item read(ResultSet rs) throws SQLException {
        return new Item(rs.getInt("id"), rs.getString("name"), ItemType.valueOf(rs.getString("type")),
                rs.getInt("power"), rs.getInt("value"), rs.getInt("min_floor"));
    }
}
