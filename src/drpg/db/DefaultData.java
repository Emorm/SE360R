package drpg.db;

import drpg.model.EnemyTemplate;
import drpg.model.Item;
import drpg.model.ItemType;

import java.util.List;

/** Built-in item and enemy definitions. They are copied into the database the first time it is created. */
public final class DefaultData {

    private DefaultData() {
    }

    public static final List<Item> ITEMS = List.of(
            new Item(1, "Dagger", ItemType.WEAPON, 4, 10, 1),
            new Item(2, "Staff", ItemType.WEAPON, 4, 5, 1),
            new Item(3, "Short Sword", ItemType.WEAPON, 6, 20, 1),
            new Item(4, "Mace", ItemType.WEAPON, 6, 25, 2),
            new Item(5, "Long Sword", ItemType.WEAPON, 8, 50, 3),
            new Item(6, "Battle Axe", ItemType.WEAPON, 10, 90, 5),
            new Item(7, "Rune Blade", ItemType.WEAPON, 12, 150, 7),
            new Item(20, "Mage Robe", ItemType.ARMOR, 1, 10, 1),
            new Item(21, "Leather Armor", ItemType.ARMOR, 2, 15, 1),
            new Item(22, "Studded Leather", ItemType.ARMOR, 3, 35, 2),
            new Item(23, "Chain Mail", ItemType.ARMOR, 4, 60, 3),
            new Item(24, "Plate Armor", ItemType.ARMOR, 6, 150, 6),
            new Item(40, "Minor Healing Potion", ItemType.POTION, 4, 10, 1),
            new Item(41, "Healing Potion", ItemType.POTION, 10, 30, 3),
            new Item(42, "Greater Healing Potion", ItemType.POTION, 20, 80, 6)
    );

    public static final List<EnemyTemplate> ENEMIES = List.of(
            new EnemyTemplate(1, "Giant Rat", 5, 11, 1, "1d3", 10, 2, 1, 3, "#8B7355"),
            new EnemyTemplate(2, "Kobold", 7, 12, 2, "1d4", 15, 5, 1, 3, "#C08040"),
            new EnemyTemplate(3, "Goblin", 9, 13, 3, "1d6", 22, 10, 1, 4, "#5FA040"),
            new EnemyTemplate(4, "Skeleton", 10, 13, 3, "1d6", 25, 8, 1, 5, "#E0E0D0"),
            new EnemyTemplate(5, "Orc", 16, 13, 4, "1d8+1", 45, 15, 2, 7, "#4F7F3F"),
            new EnemyTemplate(6, "Giant Spider", 14, 14, 5, "1d8", 50, 6, 3, 8, "#603060"),
            new EnemyTemplate(7, "Ghoul", 20, 14, 5, "1d8+2", 70, 20, 4, 10, "#7F9F7F"),
            new EnemyTemplate(8, "Ogre", 32, 13, 6, "2d6+2", 110, 40, 5, 99, "#A08050"),
            new EnemyTemplate(9, "Wraith", 26, 16, 7, "1d10+3", 140, 35, 6, 99, "#8080C0"),
            new EnemyTemplate(10, "Dragon Whelp", 45, 17, 8, "2d8+3", 250, 120, 8, 99, "#C03030")
    );
}
