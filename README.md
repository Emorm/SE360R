# Dungeon Delver: A Procedural Dungeon RPG in Java

SE 360 course project by Ege Gündoğdu and Emir Aydın.

Dungeon Delver is a single-player dungeon crawler in the style of *Wizardry* and *Might and Magic*. You create a character, explore a first-person, grid-based dungeon that is generated from a seed, and fight enemies in turn-based combat decided by stats and dice rolls. Every floor you go down is harder than the last.

Two things go beyond the single-player core:

- **Everything is logged in SQL.** Every step, turn, fight, level-up, item and save goes into `drpg.db` with the character's stats at that moment. Snapshots record the full character (attributes, equipment, bag). **History (SQL)** on the main menu, or the History button in the game, shows it all.
- **Online play.** Connect to a server and you share the dungeon of the day with other players. You see them walking around, read what they achieve, and can challenge them to arena duels.

## Requirements

- JDK 17 or newer on the `PATH` (`java` and `javac`)
- Windows: the scripts are `.bat` files. The libraries are already in `lib/`: the SQLite JDBC driver and the JUnit 5 console launcher.

## Download and play (no build needed)

Go to the [Releases](https://github.com/Emorm/SE360R/releases) page, download `DungeonDelver.zip` and unzip it. It needs Java 17 or newer.

- **Windows:** double-click `Start Game.bat` (server: `Start Server.bat`).
- **macOS:** double-click `Start Game.command` (server: `Start Server.command`). The first time, right-click it and choose **Open**.
- **Any system:** `java -jar DungeonDelver.jar`

The game keeps `drpg.db` and `chronicle.txt` next to the JAR.

To make a new package after changing the code, run `package.bat` (Windows) or `./package.sh` (macOS/Linux). It writes `dist/DungeonDelver.jar` (game, server and SQLite in one file) together with the launchers from `app/`.

## How to run

| Script | What it does |
|---|---|
| `build.bat` | Compiles `src/` into `out/classes` |
| `run.bat` | Builds if needed and starts the game |
| `server.bat [port]` | Starts the online server: leaderboard, lobby chat, shared expedition and arena duels (default port 5555) |
| `test.bat` | Builds and runs all JUnit tests |

The game creates `drpg.db` (SQLite) and `chronicle.txt` in the folder it is started from. The server creates `server.db`.

To try the online features:

1. Start `server.bat`. In its window you can type commands: `players`, `say <text>` (a message to everyone), `top` (the leaderboard), `help`, and `stop` (closes `server.db` properly).
2. In the game, open **Online Lobby**, keep `localhost:5555` and press Connect.
3. Run a second copy of the game and connect it the same way.

After that, the two players can:

- **Chat** in the lobby.
- **Share a dungeon.** Go to **New Game** and press **Expedition** to use the server's seed of the day. Every player on that seed is in the same dungeon. Other adventurers appear as cyan figures in the 3D view and on the map, and their victories and deaths show up in your log.
- **Duel.** Select a player in the lobby and press **Challenge to a duel**. Duels are turn-based: Attack, Ability or Defend (keys 1, 2, 3), with 30 seconds per turn. The server rolls all the dice. Each fighter starts with full HP, so a lost duel never kills your hero. The winner gets XP and gold, and the loser gets a little XP.

### Playing on two laptops

Two laptops on the same Wi-Fi or home network can play together. Laptop A runs the server, and both laptops run the game. Both need JDK 17 or newer and a copy of this project.

1. **Laptop A: start the server.** Run `server.bat`. When Windows Firewall asks about Java, click **Allow** with **Private networks** ticked.
2. **Laptop A: find its address.** Run `ipconfig` in a command prompt and note the **IPv4 Address** of the Wi-Fi adapter, for example `192.168.1.42`.
3. **Laptop A: join.** Run `run.bat`, open **Online Lobby**, keep `localhost` and press **Connect**.
4. **Laptop B: join.** Run `run.bat`, open **Online Lobby**, type laptop A's address (`192.168.1.42`) and press **Connect**.
5. **Play.** Both players appear in the lobby and can chat and duel. To share the dungeon, both press **Expedition** on the New Game screen.

If laptop B cannot connect:

- **Firewall:** on laptop A, open Windows Defender Firewall, choose *Allow an app through firewall*, and tick Java for private networks.
- **Wrong address:** laptop B must use laptop A's address. On laptop B, `localhost` means laptop B itself.
- **School or public Wi-Fi:** these networks often stop devices from reaching each other. Use a phone hotspot that both laptops join, or install [Tailscale](https://tailscale.com) on both and use laptop A's Tailscale address (`100.x.x.x`).

Players in different places can connect the same way through Tailscale, ZeroTier or Hamachi, or by forwarding port 5555 on the host's router.

## How to play

1. **New Game.** Enter a name, pick a class and spend 12 points on Strength, Intelligence, Dexterity and Constitution. The class bonuses are added on top. The dungeon seed is random, but you can type your own. The same seed always gives the same dungeon.
2. **Explore.** Find the stairs (gold tiles on the map) on each floor and go down. Walking can start a random encounter, and roaming enemies (red dots on the map) hunt you down once you get close.
3. **Fight.** Each turn you can Attack, use your class Ability, drink a Potion or Flee.
4. **Die gloriously.** Death is permanent: the save is deleted, and the run goes to the high scores and the chronicle.
5. **Read the history.** Open the **History (SQL)** window. It has three tabs:
   - **Runs:** pick a run to see every step it took and how the character changed over time. Double-click its **notes** cell to write about the run; the note is saved in the database.
   - **Statistics:** ready-made views such as kills by enemy, causes of death, action counts and duels.
   - **SQL:** type your own `SELECT` queries. This console is read-only.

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
  combat/   Dice expressions (e.g. 2d6+1), the turn-based combat engine, the duel engine
  game/     GameSession (game state), EnemyMover and AutoSaver threads
  history/  Game events and the HistoryRecorder writer thread
  db/       SQLite database and DAOs (items, enemies, saves, high scores, history)
  io/       Character files (object serialization) and the chronicle (text file)
  net/      Text protocol, server (leaderboard, chat, expedition, duels, server.db), client
  util/     Generic helpers: Leaderboard<E>, RandomTable<T>
  ui/       Swing screens and dialogs
test/drpg/  JUnit 5 tests, same package layout
```

## Course requirements

| Requirement | Where |
|---|---|
| **GUI (Swing)** | `ui/`: a `CardLayout` switches between main menu, character creation, game and combat screens. The first-person view and minimap are drawn in `paintComponent`. There are nested layouts (`BorderLayout`, `GridLayout`, `FlowLayout`, `BoxLayout`), a `JTabbedPane`, a `JTable` and `JOptionPane` message, input and confirm dialogs. |
| **Events** | Lambdas, anonymous classes, a dialog that is its own `ActionListener` using `getSource()` (`HighScoresDialog`), a `DocumentListener` inner class (`CharacterCreationPanel`), a `ChangeListener` on the stat spinners and a `WindowAdapter` that asks before quitting. |
| **SQLite** | `db/`: tables for items, enemies, characters, saves, inventory and high scores. All queries use `PreparedStatement`, and saving is one transaction. Game history: `game_history` (every event) belongs to a row in `runs`, and some events also have a `character_snapshots` row with its `snapshot_items`. Generated keys link these rows. Views (`v_runs`, `v_snapshots`, `v_kills_by_enemy`, `v_deaths`, ...) summarise the data with `JOIN` and `GROUP BY`. When an older `drpg.db` opens, `DatabaseMetaData` shows which columns are missing and `ALTER TABLE` adds them. The history window shows any query in a `JTable` through an `AbstractTableModel` built with `ResultSetMetaData`. Its runs table follows the course's BookStore example: the notes cell is editable (`isCellEditable`/`setValueAt`), the model calls `fireTableCellUpdated`, and a `TableModelListener` writes the note to the database with an `UPDATE`. The server keeps its own `server.db` with connections, chat, scores, duels with every turn, and the expedition log, so the leaderboard survives a restart. |
| **Threads** | `EnemyMover` (roaming enemies) and `AutoSaver` run on `ScheduledExecutorService`s. `SwingWorker` handles all database and file work, a listener thread reads network messages, and the server uses one handler thread per client. `HistoryRecorder` is a producer–consumer: the game puts events on a `BlockingQueue`, and a writer thread stores them in batches. On close it gets a poison pill and is `join()`ed. The duel clock `extends Thread` and loops on `sleep`, and `interrupt()` plus `join()` stop it. The server writes to its database through a single-thread executor. `GameSession` is `synchronized`, and every UI update goes through the Event Dispatch Thread. |
| **Sockets** | `net/`: `LeaderboardServer` (`new ServerSocket(port, backlog)`, one thread per client) runs the shared top-10 board, the lobby chat, the player list, the shared expedition (positions are relayed only to players on the same seed) and duels. The server decides every duel: it checks and clamps the fighter stats a client sends and rolls all the dice. `NetClient` sends and receives everything on a background thread. Like the course's ThreadMyServer example, the server's main thread reads operator commands from the keyboard while another thread accepts clients. A shutdown hook closes `server.db` properly on Ctrl+C. |
| **JUnit** | `test/`: dice and damage rules, dungeon generation (every tile reachable, same seed gives same map), movement and walls, DAOs on an in-memory SQLite database, protocol parsing, client and server together (shared dungeon, a full duel, server.db surviving a restart), the duel rules, history recording and the read-only SQL console, serialization and the generic collections. |
| **Exceptions** | `io/SaveFileException` is a custom checked exception with chaining. The code also uses multi-catch, try-with-resources, `finally`, and `IllegalArgumentException` for invalid input. |
| **Generics** | `Leaderboard<E extends Comparable<? super E>>` and `RandomTable<T>`, with `? extends` / `? super` wildcards and generic methods. |
| **Collections** | `Comparable` and `Comparator` classes for high scores, a `TreeMap` kill tally, `EnumMap` stats, a `LinkedList` with `ListIterator`, and an `ArrayDeque` for the newest chronicle lines. |
| **I/O and serialization** | `CharacterFile`: `ObjectOutputStream`/`ObjectInputStream` over buffered file streams. `CharacterArchive` has `serialVersionUID`, a `transient` field and custom `writeObject`/`readObject`. `Chronicle` uses `BufferedReader`/`BufferedWriter`. |

## Network protocol

One UTF-8 line per message, with fields separated by `|`:

```
client -> server   HELLO|name   CHAT|text   SCORE|name|score|floor|class   GET_SCORES   BYE
                   POS|seed|floor|x|y|facing|class|level   LEAVE   DEED|text
                   CHALLENGE|target|fighter...   ANSWER|challenger|ACCEPT|fighter...  (or DECLINE)
                   DUEL_ACT|duelId|ATTACK/ABILITY/DEFEND/YIELD
server -> client   INFO|text    CHAT|from|text   SCORES|name|score|floor|class|...
                   PLAYERS|name|status|wins|losses|...   EXPEDITION|seed|yourName
                   PEER|name|floor|x|y|facing|class|level   PEER_GONE|name   FEED|from|text
                   CHALLENGED|from|description   DUEL_START|duelId|yourIndex|fighterA...|fighterB...
                   DUEL_STATE|duelId|hpA|mpA|hpB|mpB|turn|secondsLeft|log   DUEL_END|duelId|WON/LOST/DRAW|opponent|reason|xp|gold
```

A fighter is 12 fields: name, class, level, max HP, max MP, AC, attack bonus, damage bonus, weapon die, weapon name, INT modifier and DEX modifier. The server gives out names: a second "Ege" becomes "Ege#2" and learns this from `EXPEDITION`.

Inside a field, `\` is written as `\\`, `|` as `\p`, and line breaks as `\n` or `\r`.
