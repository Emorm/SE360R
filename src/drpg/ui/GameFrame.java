package drpg.ui;

import drpg.db.Database;
import drpg.db.DefaultData;
import drpg.db.EnemyDao;
import drpg.db.HighScoreDao;
import drpg.db.HistoryDao;
import drpg.db.ItemDao;
import drpg.db.SaveGameDao;
import drpg.game.AutoSaver;
import drpg.game.Encounter;
import drpg.game.EnemyMover;
import drpg.game.GameSession;
import drpg.game.StartingKit;
import drpg.io.CharacterArchive;
import drpg.io.CharacterFile;
import drpg.io.Chronicle;
import drpg.io.SaveFileException;
import drpg.model.EnemyTemplate;
import drpg.model.HighScore;
import drpg.model.Item;
import drpg.model.Player;
import drpg.model.SaveGame;
import drpg.net.NetClient;
import drpg.net.Protocol;

import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Main window. Switches between the screens with a CardLayout and owns the database, the network
 * client and the background threads of the running game. Database work always runs in a
 * SwingWorker so the window never freezes.
 */
public class GameFrame extends JFrame {

    private static final String MENU = "menu";
    private static final String CREATE = "create";
    private static final String GAME = "game";
    private static final String COMBAT = "combat";
    private static final long AUTOSAVE_SECONDS = 60;

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final MainMenuPanel menuPanel;
    private final CharacterCreationPanel creationPanel;
    private final GamePanel gamePanel;
    private final CombatPanel combatPanel;
    private final NetClient netClient = new NetClient();
    private final Chronicle chronicle = new Chronicle(new File(Chronicle.DEFAULT_FILE));
    private final JFileChooser fileChooser = new JFileChooser(new File("."));
    private LobbyWindow lobby;

    private Database database;
    private ItemDao itemDao;
    private EnemyDao enemyDao;
    private SaveGameDao saveDao;
    private HighScoreDao scoreDao;
    private HistoryDao historyDao;

    private GameSession session;
    private EnemyMover enemyMover;
    private AutoSaver autoSaver;

    /** Item and enemy definitions used to start a game. */
    private record Catalog(List<EnemyTemplate> enemies, List<Item> items) {
    }

    public GameFrame() {
        super("Dungeon Delver - SE 360");
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                confirmQuit();
            }
        });
        fileChooser.setFileFilter(new FileNameExtensionFilter(
                "Dungeon Delver characters (*." + CharacterFile.EXTENSION + ")", CharacterFile.EXTENSION));

        menuPanel = new MainMenuPanel(this);
        creationPanel = new CharacterCreationPanel(this);
        gamePanel = new GamePanel(this);
        combatPanel = new CombatPanel(this);
        root.add(menuPanel, MENU);
        root.add(creationPanel, CREATE);
        root.add(gamePanel, GAME);
        root.add(combatPanel, COMBAT);
        root.setBackground(Theme.BACKGROUND);
        setContentPane(root);
        setMinimumSize(new Dimension(1000, 700));
        setSize(1200, 800);
        setLocationRelativeTo(null);

        openDatabase();
    }

    // ---- database -------------------------------------------------------------------

    private void openDatabase() {
        menuPanel.setReady(false, false, "Opening database...");
        new SwingWorker<Database, Void>() {
            @Override
            protected Database doInBackground() throws SQLException {
                return Database.openFile(Database.DEFAULT_FILE);
            }

            @Override
            protected void done() {
                try {
                    database = get();
                    itemDao = new ItemDao(database);
                    enemyDao = new EnemyDao(database);
                    saveDao = new SaveGameDao(database);
                    scoreDao = new HighScoreDao(database);
                    historyDao = new HistoryDao(database);
                    menuPanel.setReady(true, true, "Database: " + Database.DEFAULT_FILE);
                } catch (InterruptedException | ExecutionException e) {
                    menuPanel.setReady(true, false, "No database - saving disabled");
                    showError("Could not open the SQLite database. You can still play, but saves and high "
                            + "scores are disabled.\n\n" + rootMessage(e));
                }
            }
        }.execute();
    }

    private Catalog loadCatalog() throws SQLException {
        if (database == null) {
            return new Catalog(DefaultData.ENEMIES, DefaultData.ITEMS);
        }
        return new Catalog(enemyDao.findAll(), itemDao.findAll());
    }

    // ---- navigation -----------------------------------------------------------------

    public void showMenu() {
        cards.show(root, MENU);
    }

    public void showCharacterCreation() {
        creationPanel.reset();
        cards.show(root, CREATE);
    }

    public void startNewGame(Player player, long seed) {
        new SwingWorker<GameSession, Void>() {
            @Override
            protected GameSession doInBackground() throws SQLException {
                Catalog catalog = loadCatalog();
                StartingKit.equip(player, catalog.items());
                GameSession s = GameSession.newGame(player, seed, catalog.enemies(), catalog.items());
                if (saveDao != null) {
                    saveDao.save(s.snapshot());
                }
                return s;
            }

            @Override
            protected void done() {
                try {
                    beginSession(get());
                    gamePanel.log("Welcome, " + player.name() + " the " + player.characterClass().displayName()
                            + ". Dungeon seed: " + seed + ".");
                    gamePanel.log("Find the stairs (>) on each floor and go as deep as you dare.");
                    gamePanel.log("Keys: W/S move, A/D turn, Q/E strafe, F descend, I items.");
                } catch (InterruptedException | ExecutionException e) {
                    showError("Could not start the game: " + rootMessage(e));
                }
            }
        }.execute();
    }

    public void chooseSaveToLoad() {
        if (saveDao == null) {
            return;
        }
        new SwingWorker<List<SaveGame.Summary>, Void>() {
            @Override
            protected List<SaveGame.Summary> doInBackground() throws SQLException {
                return saveDao.listSaves();
            }

            @Override
            protected void done() {
                try {
                    List<SaveGame.Summary> saves = get();
                    if (saves.isEmpty()) {
                        JOptionPane.showMessageDialog(GameFrame.this, "There are no saved games yet.");
                        return;
                    }
                    Object choice = JOptionPane.showInputDialog(GameFrame.this, "Choose a character:", "Load Game",
                            JOptionPane.PLAIN_MESSAGE, null, saves.toArray(), saves.get(0));
                    if (choice instanceof SaveGame.Summary summary) {
                        loadGame(summary.name());
                    }
                } catch (InterruptedException | ExecutionException e) {
                    showError("Could not list saves: " + rootMessage(e));
                }
            }
        }.execute();
    }

    private void loadGame(String name) {
        new SwingWorker<GameSession, Void>() {
            @Override
            protected GameSession doInBackground() throws SQLException {
                SaveGame save = saveDao.load(name).orElseThrow(() -> new SQLException("Save not found: " + name));
                Catalog catalog = loadCatalog();
                return GameSession.restore(save, catalog.enemies(), catalog.items());
            }

            @Override
            protected void done() {
                try {
                    GameSession s = get();
                    beginSession(s);
                    gamePanel.log("Welcome back, " + s.player().name() + ". You are on floor " + s.floor() + ".");
                } catch (InterruptedException | ExecutionException e) {
                    showError("Could not load the game: " + rootMessage(e));
                }
            }
        }.execute();
    }

    private void beginSession(GameSession newSession) {
        stopBackgroundThreads();
        session = newSession;
        session.setHistory(historyDao);
        gamePanel.setSession(session);
        enemyMover = new EnemyMover(session, gamePanel::refresh, this::startCombat);
        enemyMover.start();
        if (saveDao != null) {
            autoSaver = new AutoSaver(session, saveDao, AUTOSAVE_SECONDS, gamePanel::log);
            autoSaver.start();
        }
        cards.show(root, GAME);
    }

    private void stopBackgroundThreads() {
        if (enemyMover != null) {
            enemyMover.stop();
            enemyMover = null;
        }
        if (autoSaver != null) {
            autoSaver.stop();
            autoSaver = null;
        }
    }

    // ---- combat ---------------------------------------------------------------------

    /** Called on the EDT when the player walks into an enemy or an enemy reaches the player. */
    public void startCombat(Encounter encounter) {
        if (session == null || session.currentEncounter() != encounter) {
            return; // stale event from a previous game
        }
        combatPanel.begin(session, encounter);
        cards.show(root, COMBAT);
    }

    public void combatFinished(GameSession finished) {
        List<String> messages = finished.finishCombat();
        if (finished.isGameOver()) {
            gameOver(finished);
            return;
        }
        gamePanel.log(messages);
        gamePanel.refresh();
        cards.show(root, GAME);
    }

    private void gameOver(GameSession finished) {
        stopBackgroundThreads();
        Player p = finished.player();
        int score = finished.score();
        Map<String, Integer> slain = finished.killTally();
        String now = LocalDateTime.now().withNano(0).toString();
        HighScore highScore = new HighScore(p.name(), p.characterClass().displayName(), p.level(), finished.floor(),
                score, now);
        String chronicleEntry = Chronicle.entry(now, p.name(), p.characterClass().displayName(), p.level(),
                finished.floor(), score, slain);
        if (netClient.isConnected()) {
            netClient.sendScore(new Protocol.ScoreEntry(p.name(), score, finished.floor(),
                    p.characterClass().displayName()));
        }
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws SQLException, IOException {
                try {
                    if (scoreDao != null) {
                        scoreDao.add(highScore);
                        saveDao.delete(p.name()); // permadeath: the save is gone
                    }
                } finally {
                    chronicle.append(chronicleEntry); // written even if the database failed
                }
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                } catch (InterruptedException | ExecutionException e) {
                    showError("Could not record the fallen hero: " + rootMessage(e));
                }
            }
        }.execute();
        session = null;
        JOptionPane.showMessageDialog(this,
                p.name() + " has fallen on floor " + finished.floor() + ".\n\n"
                        + "Level " + p.level() + "   Kills " + p.kills() + "   Gold " + p.gold() + "\n"
                        + (slain.isEmpty() ? "" : "Slain this session: " + Chronicle.describeKills(slain) + "\n")
                        + "Final score: " + score,
                "Game Over", JOptionPane.INFORMATION_MESSAGE);
        showMenu();
    }

    // ---- saving ---------------------------------------------------------------------

    public void saveGame() {
        if (session == null || saveDao == null) {
            gamePanel.log("Saving is not available.");
            return;
        }
        SaveGame snapshot = session.snapshot();
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws SQLException {
                saveDao.save(snapshot);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    gamePanel.log("Game saved.");
                } catch (InterruptedException | ExecutionException e) {
                    gamePanel.log("Save failed: " + rootMessage(e));
                }
            }
        }.execute();
    }

    public void saveAndExitToMenu() {
        if (session != null && !session.isGameOver()) {
            saveGame();
        }
        stopBackgroundThreads();
        session = null;
        showMenu();
    }

    // ---- other screens ---------------------------------------------------------------

    /** Scores and chronicle lines loaded together for the Hall of Fame window. */
    private record HallOfFame(List<HighScore> scores, List<String> chronicle) {
    }

    public void showHighScores() {
        new SwingWorker<HallOfFame, Void>() {
            @Override
            protected HallOfFame doInBackground() throws SQLException, IOException {
                List<HighScore> scores = scoreDao != null ? scoreDao.top(20) : List.of();
                return new HallOfFame(scores, chronicle.recent(50));
            }

            @Override
            protected void done() {
                try {
                    HallOfFame hall = get();
                    HighScoresDialog.show(GameFrame.this, hall.scores(), hall.chronicle());
                } catch (InterruptedException | ExecutionException e) {
                    showError("Could not load high scores: " + rootMessage(e));
                }
            }
        }.execute();
    }

    // ---- character files (export / import) -------------------------------------------

    /** Writes the running character to a file chosen by the player. */
    public void exportCharacter() {
        if (session == null || session.isGameOver()) {
            return;
        }
        SaveGame snapshot = session.snapshot();
        fileChooser.setDialogTitle("Export Character");
        fileChooser.setSelectedFile(new File(snapshot.name() + "." + CharacterFile.EXTENSION));
        if (fileChooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File target = CharacterFile.withExtension(fileChooser.getSelectedFile());
        if (target.exists() && JOptionPane.showConfirmDialog(this, target.getName() + " already exists. Replace it?",
                "Export Character", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws IOException {
                CharacterFile.write(snapshot, target);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    gamePanel.log("Character exported to " + target.getName() + ".");
                } catch (InterruptedException | ExecutionException e) {
                    showError("Export failed: " + rootMessage(e));
                }
            }
        }.execute();
    }

    /** Reads a character file and continues that character's run. */
    public void importCharacter() {
        fileChooser.setDialogTitle("Import Character");
        fileChooser.setSelectedFile(null);
        if (fileChooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File source = fileChooser.getSelectedFile();
        new SwingWorker<CharacterArchive, Void>() {
            @Override
            protected CharacterArchive doInBackground() throws SaveFileException {
                return CharacterFile.read(source);
            }

            @Override
            protected void done() {
                try {
                    CharacterArchive archive = get();
                    SaveGame save = archive.save();
                    int answer = JOptionPane.showConfirmDialog(GameFrame.this,
                            "Import " + save.name() + ", level " + save.level() + " "
                                    + save.characterClass().displayName() + " on floor " + save.floor()
                                    + "?\n(exported " + archive.exportedAt().replace('T', ' ') + ")\n\n"
                                    + "A saved game with the same name will be replaced.",
                            "Import Character", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
                    if (answer == JOptionPane.YES_OPTION) {
                        startFromSave(save);
                    }
                } catch (ExecutionException e) {
                    // the cause is our SaveFileException with a message meant for the player
                    showError(e.getCause() instanceof SaveFileException bad
                            ? bad.getMessage()
                            : "Import failed: " + rootMessage(e));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    /** Stores an imported save in the database (if there is one) and starts playing it. */
    private void startFromSave(SaveGame save) {
        new SwingWorker<GameSession, Void>() {
            @Override
            protected GameSession doInBackground() throws SQLException {
                if (saveDao != null) {
                    saveDao.save(save);
                }
                Catalog catalog = loadCatalog();
                return GameSession.restore(save, catalog.enemies(), catalog.items());
            }

            @Override
            protected void done() {
                try {
                    GameSession s = get();
                    beginSession(s);
                    gamePanel.log("Welcome, " + s.player().name() + ". Your journey continues on floor "
                            + s.floor() + ".");
                } catch (InterruptedException | ExecutionException e) {
                    showError("Could not start the imported character: " + rootMessage(e));
                }
            }
        }.execute();
    }

    public void openLobby() {
        if (lobby == null) {
            lobby = new LobbyWindow(this, netClient, () -> session != null ? session.player().name() : "");
        }
        lobby.open();
    }

    /** Asks before closing the window while a game is running (its progress is saved either way). */
    public void confirmQuit() {
        if (session != null && !session.isGameOver()) {
            int answer = JOptionPane.showConfirmDialog(this,
                    "Your game will be saved. Are you sure you want to quit?", "Quit",
                    JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (answer != JOptionPane.YES_OPTION) {
                return;
            }
        }
        quit();
    }

    /** Saves the running game (if any), closes everything and exits. */
    public void quit() {
        stopBackgroundThreads();
        try {
            if (session != null && saveDao != null && !session.isGameOver()) {
                saveDao.save(session.snapshot()); // closing anyway, a short block is fine here
            }
            if (database != null) {
                database.close();
            }
        } catch (SQLException e) {
            System.err.println("Error while closing: " + e.getMessage());
        }
        netClient.disconnect();
        dispose();
        System.exit(0);
    }

    // ---- helpers --------------------------------------------------------------------

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Error", JOptionPane.ERROR_MESSAGE);
    }

    private static String rootMessage(Throwable t) {
        Throwable cause = t;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() != null ? cause.getMessage() : cause.toString();
    }
}
