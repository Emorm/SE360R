package drpg.game;

import drpg.combat.CombatAction;
import drpg.combat.CombatEngine;
import drpg.combat.CombatOutcome;
import drpg.combat.Dice;
import drpg.db.HistoryDao;
import drpg.history.EventType;
import drpg.history.GameEvent;
import drpg.dungeon.Direction;
import drpg.dungeon.Dungeon;
import drpg.dungeon.DungeonGenerator;
import drpg.dungeon.Room;
import drpg.model.CharacterClass;
import drpg.model.Enemy;
import drpg.model.EnemyTemplate;
import drpg.model.Item;
import drpg.model.ItemType;
import drpg.model.Player;
import drpg.model.SaveGame;
import drpg.model.Stats;
import drpg.util.RandomTable;

import java.awt.Point;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The state of one running game: player, current floor, position, roaming enemies and combat.
 *
 * <p>Thread safety: the UI (Event Dispatch Thread), the enemy mover thread and the autosave
 * thread all use this object, so every public method is {@code synchronized}.</p>
 */
public class GameSession {

    public static final double DEFAULT_ENCOUNTER_CHANCE = 0.05;
    public static final int DEFAULT_ROAMERS = 3;
    private static final int VIEW_RANGE = 5;

    private final Player player;
    private final long seed;
    private final RandomTable<EnemyTemplate> enemyTemplates;
    private final List<Item> itemCatalog;
    private final Random random;
    private final Dice dice;
    private final DungeonGenerator generator = new DungeonGenerator();
    private final List<RoamingEnemy> roamers = new ArrayList<>();
    /** Enemies slain in this session by name, kept in alphabetical order. */
    private final Map<String, Integer> killTally = new TreeMap<>();

    private double encounterChance = DEFAULT_ENCOUNTER_CHANCE;
    private int roamerBase = DEFAULT_ROAMERS;

    private int floor;
    private Dungeon dungeon;
    private int x;
    private int y;
    private Direction facing = Direction.NORTH;
    private boolean[][] explored;
    private int steps;
    private CombatEngine combat;
    private Encounter encounter;
    private boolean gameOver;
    private Consumer<GameEvent> history;   // null = history is not recorded

    /** Creates a session without a floor. Call {@link #enterFloor(int)} before playing. */
    public GameSession(Player player, long seed, List<EnemyTemplate> enemyTemplates, List<Item> itemCatalog,
                       Random random) {
        this.player = player;
        this.seed = seed;
        this.enemyTemplates = RandomTable.of(enemyTemplates);
        this.itemCatalog = List.copyOf(itemCatalog);
        this.random = random;
        this.dice = new Dice(random);
    }

    public static GameSession newGame(Player player, long seed, List<EnemyTemplate> enemies, List<Item> items) {
        GameSession session = new GameSession(player, seed, enemies, items, new Random());
        session.enterFloor(1);
        return session;
    }

    /** Rebuilds a session (and its player) from a save game. */
    public static GameSession restore(SaveGame save, List<EnemyTemplate> enemies, List<Item> items) {
        Map<Integer, Item> byId = items.stream().collect(Collectors.toMap(Item::id, Function.identity()));
        Stats stats = new Stats(save.strength(), save.intelligence(), save.dexterity(), save.constitution());
        Player player = new Player(save.name(), save.characterClass(), stats);
        player.setLevel(save.level());
        player.setXp(save.xp());
        player.setGold(save.gold());
        player.setKills(save.kills());
        player.setWeapon(byId.getOrDefault(save.weaponId(), Item.FISTS));
        player.setArmor(byId.getOrDefault(save.armorId(), Item.CLOTHES));
        for (int id : save.inventoryItemIds()) {
            Item item = byId.get(id);
            if (item != null) {
                player.addItem(item);
            }
        }
        player.setHp(save.hp());
        player.setMp(save.mp());

        GameSession session = new GameSession(player, save.seed(), enemies, items, new Random());
        session.enterFloor(Math.max(1, save.floor()));
        synchronized (session) {
            if (session.dungeon.isWalkable(save.x(), save.y())) {
                session.x = save.x();
                session.y = save.y();
                session.roamers.removeIf(r -> Math.abs(r.x() - save.x()) + Math.abs(r.y() - save.y()) < 3);
            }
            try {
                session.facing = Direction.valueOf(save.facing());
            } catch (IllegalArgumentException ignored) {
                // keep the default facing
            }
            session.steps = save.steps();
            session.reveal();
        }
        return session;
    }

    // ---- settings (mainly for tests) -------------------------------------

    public synchronized void setEncounterChance(double chance) {
        this.encounterChance = chance;
    }

    /** Number of roaming enemies on floor 1 (one more per deeper floor). 0 disables them. */
    public synchronized void setRoamerBase(int roamerBase) {
        this.roamerBase = roamerBase;
    }

    // ---- floors -------------------------------------------------------------

    /** Generates the given floor from the run seed and puts the player at its start. */
    public synchronized void enterFloor(int newFloor) {
        floor = newFloor;
        dungeon = generator.generate(seed, newFloor);
        x = dungeon.startX();
        y = dungeon.startY();
        facing = Direction.NORTH;
        for (Direction d : Direction.values()) {
            if (dungeon.isWalkable(x + d.dx, y + d.dy)) {
                facing = d;
                break;
            }
        }
        explored = new boolean[dungeon.height()][dungeon.width()];
        roamers.clear();
        spawnRoamers();
        reveal();
    }

    /** Goes down the stairs if the player stands on them. */
    public synchronized boolean descend() {
        if (combat != null || gameOver || !dungeon.isStairs(x, y)) {
            return false;
        }
        enterFloor(floor + 1);
        player.heal(player.maxHp() / 4);
        player.restoreMp(player.maxMp());
        record(EventType.DESCEND, "floor " + floor, "Went down to floor " + floor);
        recordWithSnapshot(EventType.FLOOR_ENTERED, "floor " + floor, "Arrived on floor " + floor);
        return true;
    }

    // ---- history ---------------------------------------------------------------

    /**
     * Writes every event straight into the game_history table, on the thread that caused it.
     * Simple, but every step waits for the disk; the game itself uses {@link #setHistory(Consumer)}
     * with a background writer instead.
     */
    public synchronized void setHistory(HistoryDao dao) {
        setHistory(dao == null ? null : event -> {
            try {
                dao.add(null, event);
            } catch (SQLException e) {
                System.err.println("Could not record history: " + e.getMessage());
            }
        });
    }

    /** Sends every event of this session to the given consumer (null switches recording off). */
    public synchronized void setHistory(Consumer<GameEvent> sink) {
        this.history = sink;
    }

    /** Records one event with the current position and the character's vital numbers. */
    private void record(EventType type, String subject, String detail) {
        emit(type, subject, detail, false);
    }

    /** Records one event plus a full copy of the character (stats, equipment, inventory). */
    private void recordWithSnapshot(EventType type, String subject, String detail) {
        emit(type, subject, detail, true);
    }

    private void emit(EventType type, String subject, String detail, boolean withSnapshot) {
        if (history == null) {
            return;
        }
        history.accept(new GameEvent(player.name(), type, subject, detail,
                LocalDateTime.now().withNano(0).toString(), floor, x, y, facing.name(),
                player.level(), player.xp(), player.hp(), player.maxHp(), player.mp(), player.maxMp(),
                player.gold(), withSnapshot ? snapshot() : null));
    }

    /**
     * Records an event that happened outside the game rules, such as saving, exporting or a duel
     * message. Safe to call from any thread.
     */
    public synchronized void recordEvent(EventType type, String subject, String detail, boolean withSnapshot) {
        emit(type, subject, detail, withSnapshot);
    }

    private void spawnRoamers() {
        if (roamerBase <= 0 || enemyTemplates.isEmpty()) {
            return;
        }
        int count = Math.min(10, roamerBase + floor - 1);
        List<Room> rooms = dungeon.rooms();
        for (int i = 0; i < count; i++) {
            for (int attempt = 0; attempt < 50; attempt++) {
                Room room = rooms.get(rooms.size() > 1 ? 1 + random.nextInt(rooms.size() - 1) : 0);
                int rx = room.x() + random.nextInt(room.width());
                int ry = room.y() + random.nextInt(room.height());
                boolean farFromStart = Math.abs(rx - x) + Math.abs(ry - y) >= 5;
                if (farFromStart && dungeon.isWalkable(rx, ry) && !dungeon.isStairs(rx, ry) && roamerAt(rx, ry) == null) {
                    roamers.add(new RoamingEnemy(randomTemplate(), rx, ry));
                    break;
                }
            }
        }
    }

    private EnemyTemplate randomTemplate() {
        return enemyTemplates.filter(t -> t.appearsOn(floor)).orElse(enemyTemplates).pick(random);
    }

    private RoamingEnemy roamerAt(int px, int py) {
        for (RoamingEnemy r : roamers) {
            if (r.x() == px && r.y() == py) {
                return r;
            }
        }
        return null;
    }

    // ---- movement -------------------------------------------------------------

    public synchronized MoveResult moveForward() {
        return move(facing);
    }

    public synchronized MoveResult moveBackward() {
        return move(facing.opposite());
    }

    public synchronized MoveResult strafeLeft() {
        return move(facing.left());
    }

    public synchronized MoveResult strafeRight() {
        return move(facing.right());
    }

    public synchronized void turnLeft() {
        if (canAct()) {
            facing = facing.left();
            reveal();
            record(EventType.TURN_LEFT, facing.name(), "Now facing " + facing);
        }
    }

    public synchronized void turnRight() {
        if (canAct()) {
            facing = facing.right();
            reveal();
            record(EventType.TURN_RIGHT, facing.name(), "Now facing " + facing);
        }
    }

    private boolean canAct() {
        return combat == null && !gameOver;
    }

    private MoveResult move(Direction direction) {
        if (!canAct()) {
            return new MoveResult(MoveResult.Status.UNAVAILABLE, null, List.of());
        }
        int nx = x + direction.dx;
        int ny = y + direction.dy;
        if (!dungeon.isWalkable(nx, ny)) {
            record(EventType.BLOCKED, direction.name(), "Bumped into a wall going " + direction);
            return new MoveResult(MoveResult.Status.BLOCKED, null, List.of("You bump into a wall."));
        }
        x = nx;
        y = ny;
        steps++;
        if (steps % 8 == 0) {
            player.restoreMp(1);
        }
        if (steps % 12 == 0) {
            player.heal(1);
        }
        reveal();
        record(EventType.MOVE, direction.name(), "Moved " + direction);

        List<String> messages = new ArrayList<>();
        if (dungeon.isStairs(x, y)) {
            messages.add("You find stairs leading down. Press F (Descend) to go deeper.");
            record(EventType.STAIRS_FOUND, "floor " + floor, "Found the stairs down");
        }
        RoamingEnemy roamer = roamerAt(x, y);
        if (roamer != null) {
            return new MoveResult(MoveResult.Status.MOVED, startCombat(roamer), messages);
        }
        double chance = encounterChance > 0 ? encounterChance + 0.01 * (floor - 1) : 0;
        if (!enemyTemplates.isEmpty() && random.nextDouble() < chance) {
            return new MoveResult(MoveResult.Status.MOVED, startCombat(null), messages);
        }
        return new MoveResult(MoveResult.Status.MOVED, null, messages);
    }

    /** Marks the area around the player and the corridor ahead as explored (for the minimap). */
    private void reveal() {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                mark(x + dx, y + dy);
            }
        }
        Direction left = facing.left();
        for (int d = 1; d <= VIEW_RANGE; d++) {
            int cx = x + facing.dx * d;
            int cy = y + facing.dy * d;
            mark(cx, cy);
            mark(cx + left.dx, cy + left.dy);
            mark(cx - left.dx, cy - left.dy);
            if (!dungeon.isWalkable(cx, cy)) {
                break;
            }
        }
    }

    private void mark(int px, int py) {
        if (px >= 0 && py >= 0 && px < dungeon.width() && py < dungeon.height()) {
            explored[py][px] = true;
        }
    }

    // ---- roaming enemies (called from the enemy mover thread) -----------------

    /**
     * Moves every roaming enemy one step. Enemies close to the player chase them, the others
     * wander. Returns an encounter if an enemy reached the player, otherwise null.
     */
    public synchronized Encounter tickEnemies() {
        if (!canAct()) {
            return null;
        }
        for (RoamingEnemy r : roamers) {
            if (r.cooldown() > 0) {
                r.setCooldown(r.cooldown() - 1);
                continue;
            }
            int distance = Math.abs(r.x() - x) + Math.abs(r.y() - y);
            Direction step = null;
            if (distance <= 6) {
                step = stepToward(r);
            } else if (random.nextInt(3) == 0) {
                step = Direction.values()[random.nextInt(4)];
            }
            if (step != null) {
                int nx = r.x() + step.dx;
                int ny = r.y() + step.dy;
                if (dungeon.isWalkable(nx, ny) && roamerAt(nx, ny) == null) {
                    r.moveTo(nx, ny);
                }
            }
            if (r.x() == x && r.y() == y) {
                return startCombat(r);
            }
        }
        return null;
    }

    private Direction stepToward(RoamingEnemy r) {
        int dx = Integer.signum(x - r.x());
        int dy = Integer.signum(y - r.y());
        Direction horizontal = dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : null;
        Direction vertical = dy > 0 ? Direction.SOUTH : dy < 0 ? Direction.NORTH : null;
        boolean horizontalFirst = Math.abs(x - r.x()) >= Math.abs(y - r.y());
        Direction[] options = horizontalFirst
                ? new Direction[]{horizontal, vertical}
                : new Direction[]{vertical, horizontal};
        for (Direction d : options) {
            if (d != null && dungeon.isWalkable(r.x() + d.dx, r.y() + d.dy)
                    && roamerAt(r.x() + d.dx, r.y() + d.dy) == null) {
                return d;
            }
        }
        return null;
    }

    // ---- combat ---------------------------------------------------------------------

    private Encounter startCombat(RoamingEnemy source) {
        EnemyTemplate template = source != null ? source.template() : randomTemplate();
        Enemy enemy = new Enemy(template, floor);
        encounter = new Encounter(enemy, source);
        combat = new CombatEngine(player, enemy, dice);
        record(EventType.ENCOUNTER, enemy.name(), (source != null ? "Caught by a roaming " : "Met a ")
                + enemy.name() + " (" + enemy.hp() + " HP, AC " + enemy.armorClass() + ")");
        return encounter;
    }

    public synchronized List<String> combatAction(CombatAction action) {
        if (combat == null) {
            throw new IllegalStateException("Not in combat");
        }
        List<String> messages = combat.perform(action);
        record(EventType.valueOf(action.name()), combat.enemy().name(), String.join(" ", messages));
        return messages;
    }

    public synchronized CombatOutcome combatOutcome() {
        return combat == null ? null : combat.outcome();
    }

    /** Applies the result of a finished fight (rewards, loot, escape or death). */
    public synchronized List<String> finishCombat() {
        if (combat == null || combat.outcome() == CombatOutcome.ONGOING) {
            throw new IllegalStateException("No finished combat");
        }
        List<String> messages = new ArrayList<>();
        Enemy enemy = encounter.enemy();
        switch (combat.outcome()) {
            case VICTORY -> {
                int gold = enemy.goldReward() + random.nextInt(enemy.goldReward() + 1);
                messages.add("You gain " + enemy.xpReward() + " XP and " + gold + " gold.");
                player.addGold(gold);
                player.addKill();
                countKill(enemy.name());
                record(EventType.VICTORY, enemy.name(), "Defeated the " + enemy.name() + ": +"
                        + enemy.xpReward() + " XP, +" + gold + " gold");
                messages.addAll(gainXp(enemy.xpReward()));
                if (encounter.source() != null) {
                    roamers.remove(encounter.source());
                }
                messages.addAll(rollLoot());
            }
            case FLED -> {
                if (encounter.source() != null) {
                    encounter.source().setCooldown(6);
                }
                record(EventType.FLED, enemy.name(), "Escaped from the " + enemy.name());
                messages.add("You catch your breath.");
            }
            case DEFEAT -> {
                gameOver = true;
                recordWithSnapshot(EventType.DEFEAT, enemy.name(), "Slain by the " + enemy.name()
                        + " on floor " + floor);
            }
            default -> throw new IllegalStateException();
        }
        combat = null;
        encounter = null;
        return messages;
    }

    private List<String> rollLoot() {
        if (itemCatalog.isEmpty() || random.nextDouble() >= 0.4) {
            return List.of();
        }
        boolean potion = random.nextBoolean();
        RandomTable<Item> eligible = RandomTable.of(itemCatalog)
                .filter(i -> i.minFloor() <= floor && i.minFloor() >= floor - 3)
                .filter(i -> (i.type() == ItemType.POTION) == potion);
        if (eligible.isEmpty()) {
            return List.of();
        }
        Item item = eligible.pick(random);
        if (player.isUpgrade(item)) {
            player.equip(item);
            recordWithSnapshot(EventType.LOOT, item.name(), "Found and equipped " + item.describe());
            return List.of("You found " + item.describe() + " and equip it!");
        }
        player.addItem(item);
        record(EventType.LOOT, item.name(), "Found " + item.describe());
        return List.of("You found " + item.describe() + ".");
    }

    /** Adds experience and records every level gained with a full character copy. */
    private List<String> gainXp(int amount) {
        int before = player.level();
        List<String> messages = player.gainXp(amount);
        for (int level = before + 1; level <= player.level(); level++) {
            recordWithSnapshot(EventType.LEVEL_UP, "level " + level, "Reached level " + level);
        }
        return messages;
    }

    /**
     * Applies the reward of a finished arena duel. Duels are fought by a copy of the character at
     * full health, so only experience and gold change here.
     */
    public synchronized List<String> applyDuelResult(String opponent, boolean won, int xp, int gold) {
        List<String> messages = new ArrayList<>();
        player.addGold(Math.max(0, gold));
        recordWithSnapshot(EventType.DUEL_ENDED, opponent, (won ? "Won" : "Lost") + " the duel against "
                + opponent + ": +" + Math.max(0, xp) + " XP, +" + Math.max(0, gold) + " gold");
        messages.addAll(gainXp(Math.max(0, xp)));
        return messages;
    }

    private void countKill(String enemyName) {
        if (killTally.containsKey(enemyName)) {
            killTally.put(enemyName, killTally.get(enemyName) + 1);
        } else {
            killTally.put(enemyName, 1);
        }
    }

    /** Enemies slain in this session (since the game was started or loaded), alphabetical. A copy. */
    public synchronized Map<String, Integer> killTally() {
        return new TreeMap<>(killTally);
    }

    // ---- inventory --------------------------------------------------------------

    /** Drinks a potion or equips a weapon/armor from the inventory. Returns a message for the log. */
    public synchronized String useItem(Item item) {
        if (!canAct()) {
            return "You can't do that now.";
        }
        if (!player.inventory().contains(item)) {
            return "You don't have " + item.name() + ".";
        }
        if (item.type() == ItemType.POTION) {
            player.removeItem(item);
            int healed = player.heal(item.power() + dice.roll(2, 4));
            record(EventType.ITEM_USED, item.name(), "Drank " + item.name() + ", recovered " + healed + " HP");
            return "You drink the " + item.name() + " and recover " + healed + " HP.";
        }
        player.equip(item);
        recordWithSnapshot(EventType.EQUIPPED, item.name(), "Equipped " + item.describe());
        return "You equip the " + item.name() + ".";
    }

    // ---- snapshots ------------------------------------------------------------------

    public synchronized ViewSnapshot view() {
        List<Point> enemies = new ArrayList<>();
        for (RoamingEnemy r : roamers) {
            enemies.add(new Point(r.x(), r.y()));
        }
        boolean[][] copy = new boolean[explored.length][];
        for (int i = 0; i < explored.length; i++) {
            copy[i] = explored[i].clone();
        }
        return new ViewSnapshot(dungeon, x, y, facing, floor, enemies, copy);
    }

    public synchronized SaveGame snapshot() {
        List<Integer> inventoryIds = player.inventory().stream().map(Item::id).toList();
        Stats s = player.stats();
        return new SaveGame(player.name(), player.characterClass(),
                s.get(drpg.model.StatType.STR), s.get(drpg.model.StatType.INT),
                s.get(drpg.model.StatType.DEX), s.get(drpg.model.StatType.CON),
                player.level(), player.xp(), player.hp(), player.mp(), player.gold(), player.kills(),
                player.weapon().id(), player.armor().id(), inventoryIds,
                seed, floor, x, y, facing.name(), steps, "");
    }

    /** Final score: experience, gold, depth and kills. */
    public synchronized int score() {
        return player.xp() + player.gold() + 100 * (floor - 1) + 10 * player.kills();
    }

    // ---- simple getters ----------------------------------------------------------------

    public synchronized boolean inCombat() {
        return combat != null;
    }

    public synchronized boolean isGameOver() {
        return gameOver;
    }

    public synchronized Encounter currentEncounter() {
        return encounter;
    }

    public synchronized int floor() {
        return floor;
    }

    public synchronized int x() {
        return x;
    }

    public synchronized int y() {
        return y;
    }

    public synchronized Direction facing() {
        return facing;
    }

    public synchronized Dungeon dungeon() {
        return dungeon;
    }

    public synchronized int roamerCount() {
        return roamers.size();
    }

    public synchronized boolean onStairs() {
        return dungeon.isStairs(x, y);
    }

    public long seed() {
        return seed;
    }

    /** The player object. Read it on the EDT only; changes go through this session. */
    public Player player() {
        return player;
    }

    public CharacterClass characterClass() {
        return player.characterClass();
    }
}
