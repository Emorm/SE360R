package drpg.dungeon;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayDeque;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DungeonGeneratorTest {

    private final DungeonGenerator generator = new DungeonGenerator();

    @Test
    void sameSeedGivesSameMap() {
        Dungeon a = generator.generate(12345L, 1);
        Dungeon b = generator.generate(12345L, 1);
        assertEquals(a.toAscii(), b.toAscii());
        assertEquals(a.startX(), b.startX());
        assertEquals(a.stairsY(), b.stairsY());
    }

    @Test
    void differentSeedsOrFloorsGiveDifferentMaps() {
        String base = generator.generate(1L, 1).toAscii();
        assertNotEquals(base, generator.generate(2L, 1).toAscii());
        assertNotEquals(base, generator.generate(1L, 2).toAscii());
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, 1L, 42L, 2024L, 99999L, -7L, Long.MAX_VALUE})
    void everyFloorTileIsReachableFromTheStart(long seed) {
        for (int floor = 1; floor <= 10; floor++) {
            Dungeon d = generator.generate(seed, floor);
            boolean[][] reached = flood(d);
            for (int y = 0; y < d.height(); y++) {
                for (int x = 0; x < d.width(); x++) {
                    if (d.isWalkable(x, y)) {
                        assertTrue(reached[y][x], "tile " + x + "," + y + " unreachable, seed " + seed
                                + " floor " + floor + "\n" + d.toAscii());
                    }
                }
            }
            assertTrue(reached[d.stairsY()][d.stairsX()], "stairs unreachable");
        }
    }

    @Test
    void mapHasSolidBorderAndValidStartAndStairs() {
        for (long seed = 0; seed < 50; seed++) {
            Dungeon d = generator.generate(seed, 1);
            for (int x = 0; x < d.width(); x++) {
                assertEquals(Tile.WALL, d.get(x, 0));
                assertEquals(Tile.WALL, d.get(x, d.height() - 1));
            }
            for (int y = 0; y < d.height(); y++) {
                assertEquals(Tile.WALL, d.get(0, y));
                assertEquals(Tile.WALL, d.get(d.width() - 1, y));
            }
            assertTrue(d.isWalkable(d.startX(), d.startY()));
            assertTrue(d.isStairs(d.stairsX(), d.stairsY()));
            assertTrue(d.startX() != d.stairsX() || d.startY() != d.stairsY(), "start must not be the stairs");
            assertTrue(d.rooms().size() >= 2, "expected several rooms");
        }
    }

    @Test
    void roomsDoNotOverlap() {
        Dungeon d = generator.generate(777L, 3);
        for (int i = 0; i < d.rooms().size(); i++) {
            for (int j = i + 1; j < d.rooms().size(); j++) {
                assertTrue(!d.rooms().get(i).intersects(d.rooms().get(j), 0));
            }
        }
    }

    @Test
    void outsideTheMapIsWall() {
        Dungeon d = generator.generate(5L, 1);
        assertEquals(Tile.WALL, d.get(-1, 0));
        assertEquals(Tile.WALL, d.get(0, -1));
        assertEquals(Tile.WALL, d.get(d.width(), 0));
        assertEquals(Tile.WALL, d.get(0, d.height()));
    }

    @Test
    void directionsTurnCorrectly() {
        assertEquals(Direction.EAST, Direction.NORTH.right());
        assertEquals(Direction.WEST, Direction.NORTH.left());
        assertEquals(Direction.SOUTH, Direction.NORTH.opposite());
        for (Direction d : Direction.values()) {
            assertEquals(d, d.left().right());
            assertEquals(d, d.right().right().right().right());
        }
    }

    /** Breadth-first search from the start tile. */
    private static boolean[][] flood(Dungeon d) {
        boolean[][] seen = new boolean[d.height()][d.width()];
        Deque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{d.startX(), d.startY()});
        seen[d.startY()][d.startX()] = true;
        while (!queue.isEmpty()) {
            int[] p = queue.poll();
            for (Direction dir : Direction.values()) {
                int nx = p[0] + dir.dx;
                int ny = p[1] + dir.dy;
                if (d.isWalkable(nx, ny) && !seen[ny][nx]) {
                    seen[ny][nx] = true;
                    queue.add(new int[]{nx, ny});
                }
            }
        }
        return seen;
    }
}
