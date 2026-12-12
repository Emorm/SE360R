package drpg.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerTest {

    @Test
    void modifiers() {
        assertEquals(-1, Stats.modifier(8));
        assertEquals(-1, Stats.modifier(9));
        assertEquals(0, Stats.modifier(10));
        assertEquals(0, Stats.modifier(11));
        assertEquals(2, Stats.modifier(14));
        assertEquals(4, Stats.modifier(18));
    }

    @Test
    void createAddsClassBonuses() {
        Player p = Player.create("Bob", CharacterClass.FIGHTER, new Stats(10, 10, 10, 10));
        assertEquals(12, p.stats().get(StatType.STR));
        assertEquals(11, p.stats().get(StatType.CON));
        assertEquals(10, p.stats().get(StatType.INT));
        assertEquals(p.maxHp(), p.hp());
        assertEquals(p.maxMp(), p.mp());
    }

    @Test
    void levelUpAtThreshold() {
        Player p = new Player("Bob", CharacterClass.FIGHTER, new Stats(14, 10, 10, 10));
        int hpBefore = p.maxHp();
        assertEquals(100, p.xpForNextLevel());
        assertTrue(p.gainXp(99).isEmpty());
        assertEquals(1, p.level());

        List<String> messages = p.gainXp(1);
        assertEquals(1, messages.size());
        assertEquals(2, p.level());
        assertEquals(15, p.stats().get(StatType.STR));
        assertTrue(p.maxHp() > hpBefore);
        assertEquals(p.maxHp(), p.hp(), "level up heals fully");
        assertEquals(300, p.xpForNextLevel());
    }

    @Test
    void bigXpGainCanGiveSeveralLevels() {
        Player p = new Player("Bob", CharacterClass.MAGE, new Stats(10, 14, 10, 10));
        assertEquals(2, p.gainXp(300).size());
        assertEquals(3, p.level());
    }

    @Test
    void damageAndHealingAreClamped() {
        Player p = new Player("Bob", CharacterClass.THIEF, new Stats(10, 10, 10, 10));
        p.takeDamage(1000);
        assertEquals(0, p.hp());
        assertFalse(p.isAlive());
        assertEquals(p.maxHp(), p.heal(1000));
        assertEquals(p.maxHp(), p.hp());
    }

    @Test
    void equipSwapsIntoInventory() {
        Player p = new Player("Bob", CharacterClass.FIGHTER, new Stats(10, 10, 10, 10));
        Item dagger = new Item(1, "Dagger", ItemType.WEAPON, 4, 10, 1);
        Item sword = new Item(5, "Long Sword", ItemType.WEAPON, 8, 50, 3);
        Item mail = new Item(23, "Chain Mail", ItemType.ARMOR, 4, 60, 3);

        p.equip(dagger);
        assertEquals(dagger, p.weapon());
        assertTrue(p.inventory().isEmpty(), "fists never go to the inventory");

        p.addItem(sword);
        assertTrue(p.isUpgrade(sword));
        p.equip(sword);
        assertEquals(sword, p.weapon());
        assertEquals(List.of(dagger), p.inventory());

        int acBefore = p.armorClass();
        p.equip(mail);
        assertEquals(acBefore + 4, p.armorClass());

        assertThrows(IllegalArgumentException.class,
                () -> p.equip(new Item(40, "Potion", ItemType.POTION, 4, 10, 1)));
    }

    @Test
    void spendMp() {
        Player p = new Player("Bob", CharacterClass.MAGE, new Stats(10, 10, 10, 10));
        int mp = p.mp();
        assertTrue(p.spendMp(mp));
        assertEquals(0, p.mp());
        assertFalse(p.spendMp(1));
    }
}
