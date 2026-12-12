package drpg.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** The player character: class, stats, progression, equipment and inventory. */
public class Player {

    public static final int MAX_NAME_LENGTH = 16;

    private final String name;
    private final CharacterClass characterClass;
    private final Stats stats;
    private final List<Item> inventory = new ArrayList<>();
    private int level = 1;
    private int xp;
    private int hp;
    private int mp;
    private int gold;
    private int kills;
    private Item weapon = Item.FISTS;
    private Item armor = Item.CLOTHES;

    /** Creates a player with exactly the given stats and full HP/MP. Used when loading a save. */
    public Player(String name, CharacterClass characterClass, Stats stats) {
        this.name = name;
        this.characterClass = characterClass;
        this.stats = stats.copy();
        restore();
    }

    /** Creates a new level 1 character: the chosen stats plus the class bonuses. */
    public static Player create(String name, CharacterClass characterClass, Stats chosen) {
        Stats withBonus = chosen.copy();
        for (StatType type : StatType.values()) {
            withBonus.add(type, characterClass.bonus(type));
        }
        return new Player(name, characterClass, withBonus);
    }

    // ---- derived values -------------------------------------------------

    public int maxHp() {
        int perLevel = Math.max(1, characterClass.hpPerLevel() + stats.modifier(StatType.CON));
        return characterClass.baseHp() + stats.get(StatType.CON) + (level - 1) * perLevel;
    }

    public int maxMp() {
        return characterClass.baseMp() + 2 * Math.max(0, stats.modifier(StatType.INT)) + (level - 1) * 2;
    }

    public int armorClass() {
        return 10 + stats.modifier(StatType.DEX) + armor.power();
    }

    public int attackBonus() {
        return stats.modifier(characterClass.attackStat()) + level / 2;
    }

    public int damageBonus() {
        return stats.modifier(characterClass.attackStat());
    }

    /** Total experience needed to reach the next level: 100, 300, 600, 1000, ... */
    public int xpForNextLevel() {
        return 50 * level * (level + 1);
    }

    // ---- state changes ---------------------------------------------------

    /** Adds experience and applies level ups. Returns one message per level gained. */
    public List<String> gainXp(int amount) {
        List<String> messages = new ArrayList<>();
        xp += Math.max(0, amount);
        while (xp >= xpForNextLevel()) {
            level++;
            stats.add(characterClass.primaryStat(), 1);
            restore();
            messages.add("*** " + name + " reached level " + level + "! "
                    + characterClass.primaryStat().fullName() + " +1, HP and MP restored. ***");
        }
        return messages;
    }

    public void takeDamage(int amount) {
        hp = Math.max(0, hp - Math.max(0, amount));
    }

    /** Heals up to max HP and returns the amount actually healed. */
    public int heal(int amount) {
        int before = hp;
        hp = Math.min(maxHp(), hp + Math.max(0, amount));
        return hp - before;
    }

    public void restoreMp(int amount) {
        mp = Math.min(maxMp(), mp + Math.max(0, amount));
    }

    public boolean spendMp(int amount) {
        if (mp < amount) {
            return false;
        }
        mp -= amount;
        return true;
    }

    public void restore() {
        hp = maxHp();
        mp = maxMp();
    }

    public boolean isAlive() {
        return hp > 0;
    }

    public void addGold(int amount) {
        gold += amount;
    }

    public void addKill() {
        kills++;
    }

    /** Equips a weapon or armor. The old piece goes back into the inventory. */
    public void equip(Item item) {
        if (item.type() == ItemType.POTION) {
            throw new IllegalArgumentException("Potions cannot be equipped");
        }
        inventory.remove(item);
        Item old = item.type() == ItemType.WEAPON ? weapon : armor;
        if (item.type() == ItemType.WEAPON) {
            weapon = item;
        } else {
            armor = item;
        }
        if (!old.isBuiltIn()) {
            inventory.add(old);
        }
    }

    /** True if the item is a weapon or armor that is stronger than what is equipped now. */
    public boolean isUpgrade(Item item) {
        return switch (item.type()) {
            case WEAPON -> item.power() > weapon.power();
            case ARMOR -> item.power() > armor.power();
            case POTION -> false;
        };
    }

    public void addItem(Item item) {
        inventory.add(item);
    }

    public boolean removeItem(Item item) {
        return inventory.remove(item);
    }

    public Optional<Item> firstPotion() {
        return inventory.stream().filter(i -> i.type() == ItemType.POTION).findFirst();
    }

    public int potionCount() {
        return (int) inventory.stream().filter(i -> i.type() == ItemType.POTION).count();
    }

    // ---- getters and setters used by loading -----------------------------

    public String name() {
        return name;
    }

    public CharacterClass characterClass() {
        return characterClass;
    }

    public Stats stats() {
        return stats;
    }

    public List<Item> inventory() {
        return Collections.unmodifiableList(inventory);
    }

    public int level() {
        return level;
    }

    public void setLevel(int level) {
        this.level = Math.max(1, level);
    }

    public int xp() {
        return xp;
    }

    public void setXp(int xp) {
        this.xp = Math.max(0, xp);
    }

    public int hp() {
        return hp;
    }

    public void setHp(int hp) {
        this.hp = Math.max(0, Math.min(maxHp(), hp));
    }

    public int mp() {
        return mp;
    }

    public void setMp(int mp) {
        this.mp = Math.max(0, Math.min(maxMp(), mp));
    }

    public int gold() {
        return gold;
    }

    public void setGold(int gold) {
        this.gold = gold;
    }

    public int kills() {
        return kills;
    }

    public void setKills(int kills) {
        this.kills = kills;
    }

    public Item weapon() {
        return weapon;
    }

    public Item armor() {
        return armor;
    }

    public void setWeapon(Item weapon) {
        this.weapon = weapon;
    }

    public void setArmor(Item armor) {
        this.armor = armor;
    }
}
