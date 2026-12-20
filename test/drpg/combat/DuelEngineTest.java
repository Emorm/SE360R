package drpg.combat;

import drpg.model.CharacterClass;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DuelEngineTest {

    // 20 HP, AC 12, +3 to hit, +2 damage, d8 weapon
    private static Fighter fighter(String name, CharacterClass cls, int hp, int mp) {
        return new Fighter(name, cls, 3, hp, mp, 12, 3, 2, 8, "Sword", 1, 0);
    }

    @Test
    void higherInitiativeStarts() {
        DuelEngine duel = new DuelEngine(fighter("A", CharacterClass.FIGHTER, 20, 4),
                fighter("B", CharacterClass.THIEF, 20, 4), new ScriptedDice(5, 15));
        duel.start();
        assertEquals(1, duel.turn());
    }

    @Test
    void hitsDealWeaponDamageAndTurnsAlternate() {
        // initiative 15 vs 5, then A hits with d20=10 (+3 = 13 vs AC 12) for d8=6 +2 = 8
        DuelEngine duel = new DuelEngine(fighter("A", CharacterClass.FIGHTER, 20, 4),
                fighter("B", CharacterClass.THIEF, 20, 4), new ScriptedDice(15, 5, 10, 6));
        duel.start();
        List<String> log = duel.act(0, DuelAction.ATTACK);
        assertEquals(12, duel.hp(1));
        assertEquals(1, duel.turn());
        assertTrue(log.get(0).contains("8 damage"));
        assertThrows(IllegalStateException.class, () -> duel.act(0, DuelAction.ATTACK), "not A's turn");
    }

    @Test
    void defendingRaisesArmorUntilTheNextTurn() {
        // A defends; B rolls 12 (+3 = 15) which would hit AC 12 but misses AC 16
        DuelEngine duel = new DuelEngine(fighter("A", CharacterClass.FIGHTER, 20, 4),
                fighter("B", CharacterClass.THIEF, 20, 4), new ScriptedDice(15, 5, 12));
        duel.start();
        duel.act(0, DuelAction.DEFEND);
        assertTrue(duel.isDefending(0));
        duel.act(1, DuelAction.ATTACK);
        assertEquals(20, duel.hp(0));
        duel.forfeit(1, "test over");
    }

    @Test
    void knockoutEndsTheDuel() {
        // natural 20: double dice 2d8 = 8+8, +2 = 18 >= 15 HP
        DuelEngine duel = new DuelEngine(fighter("A", CharacterClass.FIGHTER, 20, 4),
                fighter("B", CharacterClass.THIEF, 15, 4), new ScriptedDice(15, 5, 20, 8, 8));
        duel.start();
        duel.act(0, DuelAction.ATTACK);
        assertTrue(duel.isOver());
        assertEquals(0, duel.winner());
        assertEquals(0, duel.hp(1));
        assertThrows(IllegalStateException.class, () -> duel.act(1, DuelAction.ATTACK));
    }

    @Test
    void fireballNeedsManaAndNeverMisses() {
        Fighter mage = new Fighter("M", CharacterClass.MAGE, 3, 12, 4, 10, 0, -1, 6, "Staff", 3, 0);
        DuelEngine duel = new DuelEngine(mage, fighter("B", CharacterClass.FIGHTER, 30, 0),
                new ScriptedDice(15, 5, 4, 4, 4));
        duel.start();
        duel.act(0, DuelAction.ABILITY); // 3d6 = 12, +3 INT
        assertEquals(30 - 15, duel.hp(1));
        assertEquals(0, duel.mp(0));
        duel.act(1, DuelAction.DEFEND);
        List<String> log = duel.act(0, DuelAction.ABILITY);
        assertTrue(log.get(0).contains("not have enough MP"));
        assertEquals(0, duel.turn(), "a failed ability does not use the turn");
    }

    @Test
    void yieldingAndTimeoutsAndForfeits() {
        DuelEngine duel = new DuelEngine(fighter("A", CharacterClass.FIGHTER, 20, 4),
                fighter("B", CharacterClass.THIEF, 20, 4), new ScriptedDice(15, 5));
        duel.start();
        duel.timeout(); // A hesitates and defends
        assertTrue(duel.isDefending(0));
        assertEquals(1, duel.turn());
        duel.act(1, DuelAction.YIELD);
        assertEquals(0, duel.winner());

        DuelEngine other = new DuelEngine(fighter("A", CharacterClass.FIGHTER, 20, 4),
                fighter("B", CharacterClass.THIEF, 20, 4), new ScriptedDice(15, 5));
        other.start();
        other.forfeit(0, "A left");
        assertEquals(1, other.winner());
        assertEquals("A left", other.endReason());
    }

    @Test
    void afterTheTurnLimitTheLessHurtFighterWins() {
        // initiative 15 vs 5; A's first attack hits (10 + 3 vs AC 12) for d8=1 + 2 = 3; then only defending
        DuelEngine duel = new DuelEngine(fighter("A", CharacterClass.FIGHTER, 20, 4),
                fighter("B", CharacterClass.THIEF, 20, 4), new ScriptedDice(15, 5, 10, 1));
        duel.start();
        duel.act(0, DuelAction.ATTACK);
        for (int i = 1; i < DuelEngine.MAX_TURNS; i++) {
            assertFalse(duel.isOver());
            duel.act(duel.turn(), DuelAction.DEFEND);
        }
        assertTrue(duel.isOver());
        assertEquals(0, duel.winner());
    }

    @Test
    void sanitizedFightersStayInRange() {
        Fighter cheat = new Fighter("Cheater", CharacterClass.FIGHTER, 500, 99999, 999, 99, 99, 99, 100, "Nuke", 50, 50);
        Fighter clean = cheat.sanitized();
        assertEquals(99, clean.level());
        assertEquals(600, clean.maxHp());
        assertEquals(12, clean.weaponSides());
        assertEquals(35, clean.armorClass());
    }
}
