package drpg.game;

import drpg.combat.CombatAction;
import drpg.combat.CombatOutcome;
import drpg.db.DefaultData;
import drpg.dungeon.Direction;
import drpg.dungeon.Dungeon;
import drpg.model.CharacterClass;
import drpg.model.Player;
import drpg.model.SaveGame;
import drpg.model.Stats;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameSessionTest {

    private static Player player() {
        Player p = Player.create("Tester", CharacterClass.FIGHTER, new Stats(14, 10, 12, 12));
        StartingKit.equip(p, DefaultData.ITEMS);
        return p;
    }

    /** A session with no random encounters and no roaming enemies, so movement is predictable. */
    private static GameSession quietSession(long seed) {
        GameSession s = new GameSession(player(), seed, DefaultData.ENEMIES, DefaultData.ITEMS, new Random(1));
        s.setEncounterChance(0);
        s.setRoamerBase(0);
        s.enterFloor(1);
        return s;
    }

    @Test
    void startsOnAWalkableTileAtTheFloorStart() {
        GameSession s = quietSession(10L);
        Dungeon d = s.dungeon();
        assertEquals(d.startX(), s.x());
        assertEquals(d.startY(), s.y());
        assertTrue(d.isWalkable(s.x(), s.y()));
        assertTrue(d.isWalkable(s.x() + s.facing().dx, s.y() + s.facing().dy), "starts facing an open tile");
    }

    @Test
    void wallsBlockMovement() {
        GameSession s = quietSession(10L);
        int moves = 0;
        MoveResult result;
        do {
            result = s.moveForward();
            moves++;
        } while (result.status() == MoveResult.Status.MOVED && moves < 100);

        assertEquals(MoveResult.Status.BLOCKED, result.status());
        assertTrue(moves > 1, "should have moved at least once");
        Direction f = s.facing();
        assertFalse(s.dungeon().isWalkable(s.x() + f.dx, s.y() + f.dy), "a wall is in front now");
        assertTrue(s.dungeon().isWalkable(s.x(), s.y()), "never stands inside a wall");
    }

    @Test
    void turningChangesFacingButNotPosition() {
        GameSession s = quietSession(3L);
        Direction start = s.facing();
        int x = s.x();
        int y = s.y();
        s.turnRight();
        assertEquals(start.right(), s.facing());
        s.turnLeft();
        s.turnLeft();
        assertEquals(start.left(), s.facing());
        assertEquals(x, s.x());
        assertEquals(y, s.y());
    }

    @Test
    void forwardThenBackReturnsToStart() {
        GameSession s = quietSession(4L);
        int x = s.x();
        int y = s.y();
        assertEquals(MoveResult.Status.MOVED, s.moveForward().status());
        assertEquals(MoveResult.Status.MOVED, s.moveBackward().status());
        assertEquals(x, s.x());
        assertEquals(y, s.y());
    }

    @Test
    void canOnlyDescendOnStairs() {
        GameSession s = quietSession(8L);
        assertFalse(s.onStairs());
        assertFalse(s.descend());
        assertEquals(1, s.floor());
    }

    @Test
    void descendingFromStairsGeneratesTheNextFloor() {
        GameSession s = quietSession(8L);
        walkTo(s, s.dungeon().stairsX(), s.dungeon().stairsY());
        assertTrue(s.onStairs());
        assertTrue(s.descend());
        assertEquals(2, s.floor());
        assertEquals(s.dungeon().startX(), s.x());
        assertEquals(2, s.dungeon().floor());
    }

    @Test
    void certainEncounterStartsCombat() {
        GameSession s = quietSession(5L);
        s.setEncounterChance(1.0);
        MoveResult r = s.moveForward();
        assertNotNull(r.encounter());
        assertTrue(s.inCombat());
        assertEquals(MoveResult.Status.UNAVAILABLE, s.moveForward().status(), "no walking during combat");
        assertNull(s.tickEnemies(), "enemies pause during combat");
    }

    @Test
    void fleeingEndsCombat() {
        GameSession s = quietSession(5L);
        s.setEncounterChance(1.0);
        s.moveForward();
        CombatOutcome outcome = CombatOutcome.ONGOING;
        for (int i = 0; i < 200 && outcome == CombatOutcome.ONGOING; i++) {
            s.player().heal(1000); // keep the tester alive
            s.combatAction(CombatAction.FLEE);
            outcome = s.combatOutcome();
        }
        assertTrue(outcome == CombatOutcome.FLED || outcome == CombatOutcome.VICTORY);
        s.finishCombat();
        assertFalse(s.inCombat());
    }

    @Test
    void roamingEnemiesStayOnWalkableTiles() {
        GameSession s = new GameSession(player(), 21L, DefaultData.ENEMIES, DefaultData.ITEMS, new Random(2));
        s.setEncounterChance(0);
        s.enterFloor(1);
        assertTrue(s.roamerCount() > 0);
        for (int tick = 0; tick < 200; tick++) {
            if (s.tickEnemies() != null) {
                break; // an enemy reached the player, which is allowed
            }
            ViewSnapshot v = s.view();
            v.enemies().forEach(p -> assertTrue(v.dungeon().isWalkable(p.x, p.y)));
        }
    }

    @Test
    void snapshotAndRestoreKeepTheRun() {
        GameSession s = quietSession(77L);
        s.moveForward();
        s.turnRight();
        s.player().addGold(42);
        SaveGame save = s.snapshot();

        GameSession restored = GameSession.restore(save, DefaultData.ENEMIES, DefaultData.ITEMS);
        assertEquals(s.x(), restored.x());
        assertEquals(s.y(), restored.y());
        assertEquals(s.facing(), restored.facing());
        assertEquals(s.dungeon().toAscii(), restored.dungeon().toAscii());
        assertEquals(42, restored.player().gold());
        assertEquals(s.player().weapon(), restored.player().weapon());
        assertEquals(s.player().inventory(), restored.player().inventory());
    }

    /** Walks to a tile with a breadth-first path (works because every floor is connected). */
    private static void walkTo(GameSession s, int tx, int ty) {
        Dungeon d = s.dungeon();
        int w = d.width();
        int[] previous = new int[w * d.height()];
        java.util.Arrays.fill(previous, -1);
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        int start = s.y() * w + s.x();
        previous[start] = start;
        queue.add(start);
        while (!queue.isEmpty()) {
            int cur = queue.poll();
            for (Direction dir : Direction.values()) {
                int nx = cur % w + dir.dx;
                int ny = cur / w + dir.dy;
                int next = ny * w + nx;
                if (d.isWalkable(nx, ny) && previous[next] == -1) {
                    previous[next] = cur;
                    queue.add(next);
                }
            }
        }
        java.util.List<Integer> path = new java.util.ArrayList<>();
        for (int cur = ty * w + tx; cur != start; cur = previous[cur]) {
            path.add(0, cur);
        }
        for (int cell : path) {
            int dx = cell % w - s.x();
            int dy = cell / w - s.y();
            while (s.facing().dx != dx || s.facing().dy != dy) {
                s.turnRight();
            }
            assertEquals(MoveResult.Status.MOVED, s.moveForward().status());
        }
    }
}
