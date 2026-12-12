package drpg.dungeon;

import java.util.List;

/** One generated dungeon floor. Immutable after generation, so it can be shared between threads. */
public final class Dungeon {

    private final long seed;
    private final int floor;
    private final Tile[][] tiles; // [y][x]
    private final List<Room> rooms;
    private final int startX;
    private final int startY;
    private final int stairsX;
    private final int stairsY;

    Dungeon(long seed, int floor, Tile[][] tiles, List<Room> rooms, int startX, int startY, int stairsX, int stairsY) {
        this.seed = seed;
        this.floor = floor;
        this.tiles = tiles;
        this.rooms = List.copyOf(rooms);
        this.startX = startX;
        this.startY = startY;
        this.stairsX = stairsX;
        this.stairsY = stairsY;
    }

    public int width() {
        return tiles[0].length;
    }

    public int height() {
        return tiles.length;
    }

    /** Tile at (x, y). Everything outside the map counts as wall. */
    public Tile get(int x, int y) {
        if (x < 0 || y < 0 || x >= width() || y >= height()) {
            return Tile.WALL;
        }
        return tiles[y][x];
    }

    public boolean isWalkable(int x, int y) {
        return get(x, y) != Tile.WALL;
    }

    public boolean isStairs(int x, int y) {
        return get(x, y) == Tile.STAIRS_DOWN;
    }

    public long seed() {
        return seed;
    }

    public int floor() {
        return floor;
    }

    public List<Room> rooms() {
        return rooms;
    }

    public int startX() {
        return startX;
    }

    public int startY() {
        return startY;
    }

    public int stairsX() {
        return stairsX;
    }

    public int stairsY() {
        return stairsY;
    }

    /** Text version of the map, handy for debugging and tests. */
    public String toAscii() {
        StringBuilder sb = new StringBuilder();
        for (int y = 0; y < height(); y++) {
            for (int x = 0; x < width(); x++) {
                sb.append(x == startX && y == startY ? '@' : tiles[y][x].symbol());
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
