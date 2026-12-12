package drpg.combat;

import drpg.model.CharacterClass;
import drpg.model.Enemy;
import drpg.model.EnemyTemplate;
import drpg.model.Item;
import drpg.model.ItemType;
import drpg.model.Player;
import drpg.model.Stats;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatEngineTest {

    /** Enemy: 20 HP, AC 12, +2 to hit, 1d4 damage. */
    private static final EnemyTemplate DUMMY =
            new EnemyTemplate(99, "Training Dummy", 20, 12, 2, "1d4", 30, 5, 1, 99, "#888888");
    private static final Item SWORD = new Item(3, "Short Sword", ItemType.WEAPON, 6, 20, 1);
    private static final Item POTION = new Item(40, "Minor Healing Potion", ItemType.POTION, 4, 10, 1);

    /** Fighter with STR 14 (+2 attack and damage), DEX 10, a d6 sword and no armor: AC 10. */
    private static Player fighter() {
        Player p = new Player("Tester", CharacterClass.FIGHTER, new Stats(14, 10, 10, 10));
        p.equip(SWORD);
        return p;
    }

    @Test
    void hitRules() {
        assertTrue(CombatEngine.isHit(20, -10, 30), "natural 20 always hits");
        assertFalse(CombatEngine.isHit(1, 50, 5), "natural 1 always misses");
        assertTrue(CombatEngine.isHit(10, 2, 12), "10 + 2 meets AC 12");
        assertFalse(CombatEngine.isHit(9, 2, 12), "9 + 2 is below AC 12");
    }

    @Test
    void normalHitDealsWeaponDiePlusModifier() {
        // player d20=15 (hit), d6=4 -> 4 + 2 = 6 damage; enemy d20=1 misses
        ScriptedDice dice = new ScriptedDice(15, 4, 1);
        Enemy enemy = new Enemy(DUMMY, 1);
        CombatEngine combat = new CombatEngine(fighter(), enemy, dice);

        combat.perform(CombatAction.ATTACK);

        assertEquals(14, enemy.hp());
        assertEquals(CombatOutcome.ONGOING, combat.outcome());
        assertEquals(0, dice.remaining());
    }

    @Test
    void criticalHitDoublesTheDice() {
        // natural 20, two d6 (3 + 5) + 2 = 10 damage; enemy misses
        ScriptedDice dice = new ScriptedDice(20, 3, 5, 1);
        Enemy enemy = new Enemy(DUMMY, 1);
        new CombatEngine(fighter(), enemy, dice).perform(CombatAction.ATTACK);
        assertEquals(10, enemy.hp());
    }

    @Test
    void missDealsNoDamage() {
        ScriptedDice dice = new ScriptedDice(5, 1); // 5 + 2 < 12, then enemy misses
        Enemy enemy = new Enemy(DUMMY, 1);
        new CombatEngine(fighter(), enemy, dice).perform(CombatAction.ATTACK);
        assertEquals(enemy.maxHp(), enemy.hp());
    }

    @Test
    void enemyHitDamagesPlayer() {
        Player player = fighter();
        int before = player.hp();
        // player misses (d20=2), enemy rolls 15 (+2 vs AC 10: hit) for 1d4 = 3
        new CombatEngine(player, new Enemy(DUMMY, 1), new ScriptedDice(2, 15, 3)).perform(CombatAction.ATTACK);
        assertEquals(before - 3, player.hp());
    }

    @Test
    void killingTheEnemyEndsCombatWithoutCounterAttack() {
        Enemy enemy = new Enemy(DUMMY, 1);
        enemy.takeDamage(enemy.maxHp() - 1); // 1 HP left
        ScriptedDice dice = new ScriptedDice(15, 1); // hit for 1 + 2: no enemy roll should follow
        CombatEngine combat = new CombatEngine(fighter(), enemy, dice);

        List<String> log = combat.perform(CombatAction.ATTACK);

        assertEquals(CombatOutcome.VICTORY, combat.outcome());
        assertFalse(enemy.isAlive());
        assertEquals(0, dice.remaining());
        assertTrue(log.get(log.size() - 1).contains("defeated"));
        assertThrows(IllegalStateException.class, () -> combat.perform(CombatAction.ATTACK));
    }

    @Test
    void playerDeathIsDefeat() {
        Player player = fighter();
        player.takeDamage(player.hp() - 1); // 1 HP left
        CombatEngine combat = new CombatEngine(player, new Enemy(DUMMY, 1), new ScriptedDice(2, 15, 4));
        combat.perform(CombatAction.ATTACK);
        assertEquals(CombatOutcome.DEFEAT, combat.outcome());
        assertFalse(player.isAlive());
    }

    @Test
    void fireballAlwaysHitsAndCostsMp() {
        // INT 16 -> +3. Fireball 3d6 = 2+3+4 = 9, +3 = 12. Enemy misses.
        Player mage = new Player("Merlin", CharacterClass.MAGE, new Stats(8, 16, 10, 10));
        int mpBefore = mage.mp();
        Enemy enemy = new Enemy(DUMMY, 1);
        new CombatEngine(mage, enemy, new ScriptedDice(2, 3, 4, 1)).perform(CombatAction.ABILITY);
        assertEquals(8, enemy.hp());
        assertEquals(mpBefore - CharacterClass.MAGE.ability().mpCost(), mage.mp());
    }

    @Test
    void abilityWithoutMpDoesNotUseTheTurn() {
        Player mage = new Player("Merlin", CharacterClass.MAGE, new Stats(8, 16, 10, 10));
        mage.spendMp(mage.mp());
        ScriptedDice dice = new ScriptedDice(); // no rolls at all may happen
        CombatEngine combat = new CombatEngine(mage, new Enemy(DUMMY, 1), dice);
        List<String> log = combat.perform(CombatAction.ABILITY);
        assertTrue(log.get(0).startsWith("Not enough MP"));
        assertEquals(CombatOutcome.ONGOING, combat.outcome());
    }

    @Test
    void sneakAttackAddsBonusDice() {
        // Thief DEX 14 (+2). d20=10, +2 attack +2 sneak = 14 vs AC 12: hit.
        // d4 dagger = 3, +2 mod, +2d6 (4+5) = 14 damage. Enemy misses.
        Player thief = new Player("Shade", CharacterClass.THIEF, new Stats(10, 10, 14, 10));
        thief.equip(new Item(1, "Dagger", ItemType.WEAPON, 4, 10, 1));
        Enemy enemy = new Enemy(DUMMY, 1);
        new CombatEngine(thief, enemy, new ScriptedDice(10, 3, 4, 5, 1)).perform(CombatAction.ABILITY);
        assertEquals(6, enemy.hp());
    }

    @Test
    void potionHealsAndIsConsumed() {
        Player player = fighter();
        player.addItem(POTION);
        player.takeDamage(10);
        int before = player.hp();
        // potion: 4 + 2d4 (1+2) = 7; enemy misses
        new CombatEngine(player, new Enemy(DUMMY, 1), new ScriptedDice(1, 2, 1)).perform(CombatAction.POTION);
        assertEquals(before + 7, player.hp());
        assertEquals(0, player.potionCount());
    }

    @Test
    void successfulFleeEndsCombat() {
        CombatEngine combat = new CombatEngine(fighter(), new Enemy(DUMMY, 1), new ScriptedDice(12));
        combat.perform(CombatAction.FLEE);
        assertEquals(CombatOutcome.FLED, combat.outcome());
    }

    @Test
    void failedFleeGivesEnemyATurn() {
        ScriptedDice dice = new ScriptedDice(3, 1); // flee fails, enemy rolls a 1
        CombatEngine combat = new CombatEngine(fighter(), new Enemy(DUMMY, 1), dice);
        combat.perform(CombatAction.FLEE);
        assertEquals(CombatOutcome.ONGOING, combat.outcome());
        assertEquals(0, dice.remaining());
    }

    @Test
    void deeperEnemiesAreTougher() {
        Enemy shallow = new Enemy(DUMMY, 1);
        Enemy deep = new Enemy(DUMMY, 5);
        assertTrue(deep.maxHp() > shallow.maxHp());
        assertTrue(deep.armorClass() > shallow.armorClass());
        assertTrue(deep.xpReward() > shallow.xpReward());
    }
}
