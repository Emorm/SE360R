package drpg.dungeon;

/** A rectangular room. (x, y) is the top-left floor tile. */
public record Room(int x, int y, int width, int height) {

    public int centerX() {
        return x + width / 2;
    }

    public int centerY() {
        return y + height / 2;
    }

    public boolean contains(int px, int py) {
        return px >= x && px < x + width && py >= y && py < y + height;
    }

    /** True if the rooms overlap or are closer than {@code margin} tiles. */
    public boolean intersects(Room other, int margin) {
        return x - margin < other.x + other.width
                && x + width + margin > other.x
                && y - margin < other.y + other.height
                && y + height + margin > other.y;
    }
}
