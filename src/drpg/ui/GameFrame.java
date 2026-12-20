package drpg.ui;

import drpg.combat.DuelAction;
import drpg.combat.Fighter;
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
import drpg.history.EventType;
import drpg.history.GameEvent;
import drpg.history.HistoryRecorder;
import drpg.history.RunInfo;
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
import drpg.net.Peers;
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
import java.util.function.Consumer;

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
    private final Peers peers = new Peers();
    private DuelWindow duelWindow;
    private String lastPosition; // the last POS sent, so unchanged positions are not sent again
    private HistoryWindow historyWindow;

    private Database database;
    private ItemDao itemDao;
    private EnemyDao enemyDao;
    private SaveGameDao saveDao;
    private HighScoreDao scoreDao;
    private HistoryDao historyDao;
    private HistoryRecorder recorder;
    private HistoryRecorder.Run currentRun;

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
        gamePanel.setPeers(peers);
        netClient.addListener(new OnlineHandler());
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
                    recorder = new HistoryRecorder(historyDao);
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
                    beginSession(get(), EventType.RUN_STARTED);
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
                    beginSession(s, EventType.RUN_LOADED);
                    gamePanel.log("Welcome back, " + s.player().name() + ". You are on floor " + s.floor() + ".");
                } catch (InterruptedException | ExecutionException e) {
                    showError("Could not load the game: " + rootMessage(e));
                }
            }
        }.execute();
    }

    private void beginSession(GameSession newSession, EventType reason) {
        stopBackgroundThreads();
        endRun("REPLACED");
        session = newSession;
        startRun(newSession, reason);
        gamePanel.setSession(session);
        enemyMover = new EnemyMover(session, gamePanel::refresh, this::startCombat);
        enemyMover.start();
        if (saveDao != null) {
            autoSaver = new AutoSaver(session, saveDao, AUTOSAVE_SECONDS, gamePanel::log);
            autoSaver.start();
        }
        cards.show(root, GAME);
    }

    // ---- history -----------------------------------------------------------------------

    /**
     * Opens a new run in the history and sends every event of the session to the history writer.
     * Deeds (kills, level ups, descents...) also go to the other players in the same dungeon.
     */
    private void startRun(GameSession s, EventType reason) {
        HistoryRecorder rec = recorder;
        HistoryRecorder.Run run = rec == null ? null : rec.beginRun(new RunInfo(s.player().name(),
                s.characterClass().name(), s.seed(), reason), now());
        currentRun = run;
        s.setHistory(event -> { // runs on the EDT or on the enemy mover thread
            if (run != null) {
                rec.log(run, event);
            }
            if (event.type().isDeed() && netClient.isConnected()) {
                netClient.sendDeed(event.detail());
            }
        });
        s.recordEvent(reason, s.characterClass().displayName(), reason.description() + " (seed " + s.seed()
                + ", floor " + s.floor() + ")", true);
        lastPosition = null; // announce the new position online
    }

    /** Closes the current run in the history and leaves the shared dungeon (no-op without a session). */
    private void endRun(String reason) {
        if (session == null) {
            return;
        }
        session.recordEvent(EventType.RUN_ENDED, reason, "Run ended: " + reason, true);
        session.setHistory((Consumer<GameEvent>) null);
        if (recorder != null && currentRun != null) {
            Player p = session.player();
            recorder.endRun(currentRun, reason, session.score(), session.floor(), p.level(), now());
        }
        currentRun = null;
        if (netClient.isConnected()) {
            netClient.sendLeave();
        }
        peers.clear();
        lastPosition = null;
    }

    /** Records an event that is not part of a run (lobby, chat...). */
    void recordOutside(EventType type, String subject, String detail) {
        if (recorder == null) {
            return;
        }
        if (session != null && currentRun != null) {
            session.recordEvent(type, subject, detail, false);
        } else {
            String who = netClient.name() != null ? netClient.name() : "-";
            recorder.log(null, GameEvent.outside(who, type, subject, detail, now()));
        }
    }

    // ---- online: shared dungeon and arena --------------------------------------------------

    /** Sends the player's position to the server if it changed. Called after every refresh. */
    void reportPosition() {
        if (session == null || session.isGameOver() || !netClient.isConnected()) {
            return;
        }
        Protocol.Position p = new Protocol.Position(session.seed(), session.floor(), session.x(), session.y(),
                session.facing(), session.characterClass(), session.player().level());
        String key = p.toString();
        if (!key.equals(lastPosition)) {
            lastPosition = key;
            netClient.sendPosition(p);
        }
    }

    /** The expedition seed announced by the server, or null when offline. */
    public Long expeditionSeed() {
        return netClient.isConnected() ? netClient.expeditionSeed() : null;
    }

    /** Challenges another online player to an arena duel with the current hero. */
    public void challenge(String target) {
        if (!netClient.isConnected()) {
            return;
        }
        if (session == null || session.isGameOver() || session.inCombat()) {
            JOptionPane.showMessageDialog(lobby != null && lobby.isShowing() ? lobby : this,
                    "You need a hero in the dungeon (not in a fight) to enter the arena.", "Arena",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        netClient.challenge(target, Fighter.of(session.player()));
        recordOutside(EventType.DUEL_CHALLENGE, target, "Challenged " + target + " to a duel");
    }

    /**
     * Receives everything the server sends (on the EDT). A member inner class, so it can use the
     * frame's private fields directly.
     */
    private class OnlineHandler implements NetClient.Listener {

        @Override
        public void onExpedition(long seed) {
            recordOutside(EventType.ONLINE_CONNECTED, String.valueOf(seed),
                    "Connected as " + netClient.name() + "; today's expedition seed is " + seed);
            lastPosition = null;
            reportPosition();
        }

        @Override
        public void onChat(String from, String text) {
            boolean mine = from.equals(netClient.name());
            recordOutside(mine ? EventType.CHAT_SENT : EventType.CHAT_RECEIVED, from, text);
        }

        @Override
        public void onPeer(Protocol.Peer peer) {
            if (peers.update(peer)) {
                String who = peer.name() + " (level " + peer.level() + " " + peer.characterClass().displayName() + ")";
                gamePanel.log("[online] " + who + " is exploring this dungeon too.");
                recordOutside(EventType.PEER_SEEN, peer.name(), who + " seen on floor " + peer.floor());
            }
            gamePanel.repaint();
        }

        @Override
        public void onPeerGone(String name) {
            peers.remove(name);
            gamePanel.repaint();
        }

        @Override
        public void onFeed(String from, String text) {
            gamePanel.log("[" + from + "] " + text);
            recordOutside(EventType.FEED, from, text);
        }

        @Override
        public void onChallenged(String from, String description) {
            recordOutside(EventType.DUEL_CHALLENGE, from, "Challenged by " + description);
            if (session == null || session.isGameOver() || session.inCombat() || duelWindow != null) {
                netClient.answerChallenge(from, false, null);
                return;
            }
            int answer = JOptionPane.showConfirmDialog(GameFrame.this,
                    description + " challenges you to an arena duel!\n\n"
                            + "Both heroes fight at full health and nobody can die. The winner earns XP and gold.\n"
                            + "Accept?", "Arena challenge", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            boolean accept = answer == JOptionPane.YES_OPTION && session != null && !session.inCombat();
            netClient.answerChallenge(from, accept, accept ? Fighter.of(session.player()) : null);
        }

        @Override
        public void onDuelStart(Protocol.DuelStart start) {
            if (session == null || session.isGameOver() || session.inCombat() || duelWindow != null) {
                netClient.duelAction(start.duelId(), DuelAction.YIELD); // busy: give the duel away
                return;
            }
            if (enemyMover != null) {
                enemyMover.stop(); // the dungeon waits while we are in the arena
            }
            recordOutside(EventType.DUEL_STARTED, start.opponent().name(), "Duel against " + start.opponent().describe());
            duelWindow = new DuelWindow(GameFrame.this, start, action -> netClient.duelAction(start.duelId(), action));
            duelWindow.setVisible(true); // modal: returns when the window is closed
            duelWindow = null;
            if (session != null && enemyMover != null) {
                enemyMover.start();
            }
            gamePanel.refresh();
        }

        @Override
        public void onDuelState(Protocol.DuelState state) {
            if (duelWindow != null && duelWindow.duelId().equals(state.duelId())) {
                duelWindow.update(state);
                recordOutside(EventType.DUEL_TURN, state.duelId(), state.log().replace('\n', ' '));
            }
        }

        @Override
        public void onDuelEnd(Protocol.DuelEnd end) {
            if (duelWindow != null && duelWindow.duelId().equals(end.duelId())) {
                duelWindow.end(end);
            }
            boolean won = end.result() == Protocol.DuelResult.WON;
            String summary = end.result() + " against " + end.opponent() + " (" + end.reason() + ")";
            if (session != null && !session.isGameOver()) {
                gamePanel.log("Arena: " + summary + ". +" + end.xp() + " XP"
                        + (end.gold() > 0 ? ", +" + end.gold() + " gold." : "."));
                gamePanel.log(session.applyDuelResult(end.opponent(), won, end.xp(), end.gold()));
                gamePanel.refresh();
            } else {
                recordOutside(EventType.DUEL_ENDED, end.opponent(), summary);
            }
        }

        @Override
        public void onDisconnected() {
            peers.clear();
            recordOutside(EventType.ONLINE_DISCONNECTED, "", "Disconnected from the server");
            gamePanel.repaint();
        }
    }

    private static String now() {
        return LocalDateTime.now().withNano(0).toString();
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
        endRun("DIED");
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
        session.recordEvent(EventType.SAVED, "", "Saved the game", true);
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
        endRun("MENU");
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
                    if (session != null) {
                        session.recordEvent(EventType.EXPORTED, target.getName(), "Exported to " + target, true);
                    }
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
                    beginSession(s, EventType.RUN_IMPORTED);
                    gamePanel.log("Welcome, " + s.player().name() + ". Your journey continues on floor "
                            + s.floor() + ".");
                } catch (InterruptedException | ExecutionException e) {
                    showError("Could not start the imported character: " + rootMessage(e));
                }
            }
        }.execute();
    }

    /** Opens the history browser (everything recorded in SQLite). */
    public void showHistory() {
        if (historyDao == null) {
            showError("The history needs the database, which could not be opened.");
            return;
        }
        if (historyWindow == null) {
            historyWindow = new HistoryWindow(this, historyDao, recorder);
        }
        historyWindow.open();
    }

    public void openLobby() {
        if (lobby == null) {
            lobby = new LobbyWindow(this, netClient, () -> session != null ? session.player().name() : "",
                    this::challenge);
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
            endRun("QUIT");
            if (recorder != null) {
                recorder.close(); // writes what is still queued and join()s the writer thread
            }
            if (database != null) {
                database.close();
            }
        } catch (SQLException e) {
            System.err.println("Error while closing: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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
