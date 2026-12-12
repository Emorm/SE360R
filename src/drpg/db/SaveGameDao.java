package drpg.db;

import drpg.model.CharacterClass;
import drpg.model.SaveGame;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Saves and loads games. A save is spread over three tables: the character row, the save row
 * (seed and position) and the inventory rows. One save slot per character name.
 */
public class SaveGameDao {

    private final Database db;

    public SaveGameDao(Database db) {
        this.db = db;
    }

    /** Inserts or replaces the save for this character, in one transaction. */
    public void save(SaveGame s) throws SQLException {
        synchronized (db) {
            Connection c = db.connection();
            String now = LocalDateTime.now().withNano(0).toString();
            boolean oldAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement("""
                        INSERT INTO characters (name, class, str, intel, dex, con, level, xp, hp, mp, gold, kills,
                                                weapon_id, armor_id, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT(name) DO UPDATE SET
                            class = excluded.class, str = excluded.str, intel = excluded.intel,
                            dex = excluded.dex, con = excluded.con, level = excluded.level, xp = excluded.xp,
                            hp = excluded.hp, mp = excluded.mp, gold = excluded.gold, kills = excluded.kills,
                            weapon_id = excluded.weapon_id, armor_id = excluded.armor_id,
                            updated_at = excluded.updated_at""")) {
                    ps.setString(1, s.name());
                    ps.setString(2, s.characterClass().name());
                    ps.setInt(3, s.strength());
                    ps.setInt(4, s.intelligence());
                    ps.setInt(5, s.dexterity());
                    ps.setInt(6, s.constitution());
                    ps.setInt(7, s.level());
                    ps.setInt(8, s.xp());
                    ps.setInt(9, s.hp());
                    ps.setInt(10, s.mp());
                    ps.setInt(11, s.gold());
                    ps.setInt(12, s.kills());
                    ps.setInt(13, s.weaponId());
                    ps.setInt(14, s.armorId());
                    ps.setString(15, now);
                    ps.executeUpdate();
                }
                long characterId = characterId(c, s.name()).orElseThrow(() -> new SQLException("Character not saved"));

                try (PreparedStatement ps = c.prepareStatement("""
                        INSERT INTO saves (character_id, seed, floor, x, y, facing, steps, saved_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT(character_id) DO UPDATE SET
                            seed = excluded.seed, floor = excluded.floor, x = excluded.x, y = excluded.y,
                            facing = excluded.facing, steps = excluded.steps, saved_at = excluded.saved_at""")) {
                    ps.setLong(1, characterId);
                    ps.setLong(2, s.seed());
                    ps.setInt(3, s.floor());
                    ps.setInt(4, s.x());
                    ps.setInt(5, s.y());
                    ps.setString(6, s.facing());
                    ps.setInt(7, s.steps());
                    ps.setString(8, now);
                    ps.executeUpdate();
                }

                try (PreparedStatement delete = c.prepareStatement("DELETE FROM inventory WHERE character_id = ?")) {
                    delete.setLong(1, characterId);
                    delete.executeUpdate();
                }
                try (PreparedStatement insert = c.prepareStatement(
                        "INSERT INTO inventory (character_id, slot, item_id) VALUES (?, ?, ?)")) {
                    int slot = 0;
                    for (int itemId : s.inventoryItemIds()) {
                        insert.setLong(1, characterId);
                        insert.setInt(2, slot++);
                        insert.setInt(3, itemId);
                        insert.addBatch();
                    }
                    insert.executeBatch();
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

    public Optional<SaveGame> load(String name) throws SQLException {
        synchronized (db) {
            Connection c = db.connection();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT c.id, c.name, c.class, c.str, c.intel, c.dex, c.con, c.level, c.xp, c.hp, c.mp, c.gold,
                           c.kills, c.weapon_id, c.armor_id, s.seed, s.floor, s.x, s.y, s.facing, s.steps, s.saved_at
                    FROM characters c JOIN saves s ON s.character_id = c.id
                    WHERE c.name = ?""")) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    List<Integer> inventory = inventory(c, rs.getLong("id"));
                    return Optional.of(new SaveGame(rs.getString("name"),
                            CharacterClass.valueOf(rs.getString("class")),
                            rs.getInt("str"), rs.getInt("intel"), rs.getInt("dex"), rs.getInt("con"),
                            rs.getInt("level"), rs.getInt("xp"), rs.getInt("hp"), rs.getInt("mp"),
                            rs.getInt("gold"), rs.getInt("kills"), rs.getInt("weapon_id"), rs.getInt("armor_id"),
                            inventory, rs.getLong("seed"), rs.getInt("floor"), rs.getInt("x"), rs.getInt("y"),
                            rs.getString("facing"), rs.getInt("steps"), rs.getString("saved_at")));
                }
            }
        }
    }

    /** All saved games, newest first. */
    public List<SaveGame.Summary> listSaves() throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement("""
                    SELECT c.name, c.class, c.level, s.floor, s.saved_at
                    FROM characters c JOIN saves s ON s.character_id = c.id
                    ORDER BY s.saved_at DESC, c.name""");
                 ResultSet rs = ps.executeQuery()) {
                List<SaveGame.Summary> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new SaveGame.Summary(rs.getString("name"), CharacterClass.valueOf(rs.getString("class")),
                            rs.getInt("level"), rs.getInt("floor"), rs.getString("saved_at")));
                }
                return result;
            }
        }
    }

    /** Deletes a character and its save (used for permadeath). Returns true if something was deleted. */
    public boolean delete(String name) throws SQLException {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement("DELETE FROM characters WHERE name = ?")) {
                ps.setString(1, name);
                return ps.executeUpdate() > 0;
            }
        }
    }

    private static Optional<Long> characterId(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM characters WHERE name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    private static List<Integer> inventory(Connection c, long characterId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT item_id FROM inventory WHERE character_id = ? ORDER BY slot")) {
            ps.setLong(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Integer> ids = new ArrayList<>();
                while (rs.next()) {
                    ids.add(rs.getInt(1));
                }
                return ids;
            }
        }
    }
}
