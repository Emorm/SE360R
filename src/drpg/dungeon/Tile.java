package drpg.dungeon;

public enum Tile {
    WALL('#'), FLOOR('.'), STAIRS_DOWN('>');

    private final char symbol;

    Tile(char symbol) {
        this.symbol = symbol;
    }

    public char symbol() {
        return symbol;
    }
}
