# Dungeon Delver: A Procedural Dungeon RPG in Java

SE 360 course project by Ege Gündoğdu and Emir Aydın.

Dungeon Delver is a single-player dungeon crawler in the style of *Wizardry* and *Might and Magic*. You create a character, explore a first-person, grid-based dungeon that is generated from a seed, and fight enemies in turn-based combat decided by stats and dice rolls. Every floor you go down is harder than the last.

## Requirements

- JDK 17 or newer on the `PATH` (`java` and `javac`)
- Windows: the scripts are `.bat` files. The libraries are already in `lib/`: the SQLite JDBC driver and the JUnit 5 console launcher.

## How to run

| Script | What it does |
|---|---|
| `build.bat` | Compiles `src/` into `out/classes` |
| `run.bat` | Builds if needed and starts the game |
| `server.bat [port]` | Starts the online leaderboard and lobby chat server (default port 5555) |
| `test.bat` | Builds and runs all JUnit tests |

The game creates `drpg.db` (SQLite) and `chronicle.txt` in the folder it is started from.

To try the online features, start `server.bat`, open **Online Lobby** in the game, keep `localhost:5555` and press Connect. Run a second copy of the game to chat between two players.

## How to play

1. **New Game.** Enter a name, pick a class and spend 12 points on Strength, Intelligence, Dexterity and Constitution. The class bonuses are added on top. The dungeon seed is random, but you can type your own. The same seed always gives the same dungeon.
2. **Explore.** Find the stairs (gold tiles on the map) on each floor and go down. Walking can start a random encounter, and roaming enemies (red dots on the map) hunt you down once you get close.
3. **Fight.** Each turn you can Attack, use your class Ability, drink a Potion or Flee.
4. **Die gloriously.** Death is permanent: the save is deleted, and the run goes to the high scores and the chronicle.

| Key | Action |
|---|---|
| W / ↑, S / ↓ | Move forward / back |
| A / ←, D / → | Turn left / right |
| Q, E | Strafe left / right |
| F | Descend stairs |
| I | Inventory |

| Class | Attacks with | Ability |
|---|---|---|
| Fighter | Strength | Power Attack: -2 to hit, +1d8 damage |
| Mage | Strength (weak) | Fireball: never misses, 3d6 + INT modifier |
| Thief | Dexterity | Sneak Attack: +2 to hit, +2d6 damage |

The game autosaves every 60 seconds. **Export / Import Character** writes a character to a `.dchar` file so it can be backed up or moved to another computer.

## Project structure

```
src/drpg/
  model/    Player, Stats, Item, Enemy, CharacterClass, HighScore, SaveGame
  dungeon/  Seeded dungeon generator, tiles, rooms, directions
  combat/   Dice expressions (e.g. 2d6+1) and the turn-based combat engine
  game/     GameSession (game state), EnemyMover and AutoSaver threads
  db/       SQLite database and DAOs (items, enemies, saves, high scores)
  io/       Character files (object serialization) and the chronicle (text file)
  net/      Text protocol, leaderboard/chat server, client
  util/     Generic helpers: Leaderboard<E>, RandomTable<T>
  ui/       Swing screens and dialogs
test/drpg/  JUnit 5 tests, same package layout
```

## Course requirements

| Requirement | Where |
|---|---|
| **GUI (Swing)** | `ui/`: a `CardLayout` switches between main menu, character creation, game and combat screens. The first-person view and minimap are drawn in `paintComponent`. There are nested layouts (`BorderLayout`, `GridLayout`, `FlowLayout`, `BoxLayout`), a `JTabbedPane`, a `JTable` and `JOptionPane` message, input and confirm dialogs. |
| **Events** | Lambdas, anonymous classes, a dialog that is its own `ActionListener` using `getSource()` (`HighScoresDialog`), a `DocumentListener` inner class (`CharacterCreationPanel`), a `ChangeListener` on the stat spinners and a `WindowAdapter` that asks before quitting. |
| **SQLite** | `db/`: tables for items, enemies, characters, saves, inventory and high scores. All queries use `PreparedStatement`, and saving is one transaction. |
| **Threads** | `EnemyMover` (roaming enemies) and `AutoSaver` run on `ScheduledExecutorService`s. `SwingWorker` handles all database and file work, a listener thread reads network messages, and the server uses one handler thread per client. `GameSession` is `synchronized`, and every UI update goes through the Event Dispatch Thread. |
| **Sockets** | `net/`: `LeaderboardServer` (`ServerSocket`) keeps the shared top-10 board and the lobby chat. `NetClient` sends scores and chat messages. |
| **JUnit** | `test/`: dice and damage rules, dungeon generation (every tile reachable, same seed gives same map), movement and walls, DAOs on an in-memory SQLite database, protocol parsing, client and server together, serialization and the generic collections. |
| **Exceptions** | `io/SaveFileException` is a custom checked exception with chaining. The code also uses multi-catch, try-with-resources, `finally`, and `IllegalArgumentException` for invalid input. |
| **Generics** | `Leaderboard<E extends Comparable<? super E>>` and `RandomTable<T>`, with `? extends` / `? super` wildcards and generic methods. |
| **Collections** | `Comparable` and `Comparator` classes for high scores, a `TreeMap` kill tally, `EnumMap` stats, a `LinkedList` with `ListIterator`, and an `ArrayDeque` for the newest chronicle lines. |
| **I/O and serialization** | `CharacterFile`: `ObjectOutputStream`/`ObjectInputStream` over buffered file streams. `CharacterArchive` has `serialVersionUID`, a `transient` field and custom `writeObject`/`readObject`. `Chronicle` uses `BufferedReader`/`BufferedWriter`. |

## Network protocol

One UTF-8 line per message, with fields separated by `|`:

```
client -> server   HELLO|name   CHAT|text   SCORE|name|score|floor|class   GET_SCORES   BYE
server -> client   INFO|text    CHAT|from|text   SCORES|name|score|floor|class|...
```

Inside a field, `\` is written as `\\`, `|` as `\p`, and line breaks as `\n` or `\r`.
