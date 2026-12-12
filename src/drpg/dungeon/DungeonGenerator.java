package drpg.dungeon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Generates dungeon floors with the "rooms and corridors" method: random non-overlapping rooms
 * are placed one by one, and each new room is joined to the previous one with an L-shaped corridor.
 * Because every room is linked to the one before it, the whole floor is always connected.
 * The same (seed, floor) pair always produces the same map.
 */
public class DungeonGenerator {

    public static final int WIDTH = 32;
    public static final int HEIGHT = 24;
    static final int MAX_ROOMS = 9;
    static final int MIN_ROOM_SIZE = 4;
    static final int MAX_ROOM_SIZE = 7;
    static final int PLACEMENT_ATTEMPTS = 300;

    /** Mixes the run seed and floor number into the seed for one floor. */
    public static long floorSeed(long seed, int floor) {
        return seed * 6364136223846793005L + floor * 1442695040888963407L;
    }

    public Dungeon generate(long seed, int floor) {
        Random rng = new Random(floorSeed(seed, floor));
        Tile[][] tiles = new Tile[HEIGHT][WIDTH];
        for (Tile[] row : tiles) {
            Arrays.fill(row, Tile.WALL);
        }

        List<Room> rooms = new ArrayList<>();
        for (int attempt = 0; attempt < PLACEMENT_ATTEMPTS && rooms.size() < MAX_ROOMS; attempt++) {
            int w = MIN_ROOM_SIZE + rng.nextInt(MAX_ROOM_SIZE - MIN_ROOM_SIZE + 1);
            int h = MIN_ROOM_SIZE + rng.nextInt(MAX_ROOM_SIZE - MIN_ROOM_SIZE + 1);
            // keep a one tile wall border around the whole map
            int x = 1 + rng.nextInt(WIDTH - w - 1);
            int y = 1 + rng.nextInt(HEIGHT - h - 1);
            Room room = new Room(x, y, w, h);
            if (rooms.stream().anyMatch(other -> other.intersects(room, 1))) {
                continue;
            }
            carveRoom(tiles, room);
            if (!rooms.isEmpty()) {
                Room previous = rooms.get(rooms.size() - 1);
                carveCorridor(tiles, previous.centerX(), previous.centerY(), room.centerX(), room.centerY(),
                        rng.nextBoolean());
            }
            rooms.add(room);
        }

        Room first = rooms.get(0);
        Room last = rooms.get(rooms.size() - 1);
        int stairsX = last.centerX();
        int stairsY = last.centerY();
        if (rooms.size() == 1) {
            stairsX = first.x() + first.width() - 1;
            stairsY = first.y() + first.height() - 1;
        }
        tiles[stairsY][stairsX] = Tile.STAIRS_DOWN;
        return new Dungeon(seed, floor, tiles, rooms, first.centerX(), first.centerY(), stairsX, stairsY);
    }

    private static void carveRoom(Tile[][] tiles, Room room) {
        for (int y = room.y(); y < room.y() + room.height(); y++) {
            for (int x = room.x(); x < room.x() + room.width(); x++) {
                tiles[y][x] = Tile.FLOOR;
            }
        }
    }

    private static void carveCorridor(Tile[][] tiles, int x1, int y1, int x2, int y2, boolean horizontalFirst) {
        if (horizontalFirst) {
            carveHorizontal(tiles, x1, x2, y1);
            carveVertical(tiles, y1, y2, x2);
        } else {
            carveVertical(tiles, y1, y2, x1);
            carveHorizontal(tiles, x1, x2, y2);
        }
    }

    private static void carveHorizontal(Tile[][] tiles, int x1, int x2, int y) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            tiles[y][x] = Tile.FLOOR;
        }
    }

    private static void carveVertical(Tile[][] tiles, int y1, int y2, int x) {
        for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
            tiles[y][x] = Tile.FLOOR;
        }
    }
}
