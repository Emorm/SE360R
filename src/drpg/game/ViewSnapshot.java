package drpg.game;

import drpg.dungeon.Direction;
import drpg.dungeon.Dungeon;

import java.awt.Point;
import java.util.List;

/**
 * A consistent copy of everything the renderer needs. It is taken under the session lock, so
 * painting on the EDT never sees a half-finished update from the enemy mover thread.
 */
public record ViewSnapshot(Dungeon dungeon, int x, int y, Direction facing, int floor,
                           List<Point> enemies, boolean[][] explored) {

    public boolean hasEnemyAt(int px, int py) {
        for (Point p : enemies) {
            if (p.x == px && p.y == py) {
                return true;
            }
        }
        return false;
    }

    public boolean isExplored(int px, int py) {
        return py >= 0 && py < explored.length && px >= 0 && px < explored[py].length && explored[py][px];
    }
}
