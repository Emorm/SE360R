package drpg.net;

import drpg.combat.Dice;
import drpg.combat.DuelAction;
import drpg.combat.Fighter;
import drpg.util.Leaderboard;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stand-alone TCP server for everything online: the shared leaderboard, the lobby chat, the shared
 * dungeon (players with the same seed see each other) and arena duels.
 *
 * <p>The accept loop hands every new socket to its own handler thread (a thread pool), so one slow
 * client never blocks the others. Everything that happens is logged in {@code server.db}.
 * Run it with: {@code java -cp "out/classes;lib/*" drpg.net.LeaderboardServer [port]}</p>
 *
 * <p>Like the ThreadMyServer example of the course, the main thread reads commands from the keyboard
 * ({@code help}, {@code players}, {@code say}, {@code top}, {@code stop}) while another thread accepts clients.</p>
 */
public class LeaderboardServer {

    public static final int MAX_ENTRIES = 10;
    /** Connection requests that may wait while the accept loop is busy (ServerSocket backlog). */
    public static final int BACKLOG = 50;

    private final int requestedPort;
    private final ServerDatabase db;
    private final long expeditionSeed;
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();
    private final Leaderboard<Protocol.ScoreEntry> leaderboard = new Leaderboard<>(MAX_ENTRIES);
    private final Map<String, int[]> duelRecords = new ConcurrentHashMap<>();
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final DuelManager duels;
    private volatile boolean running;
    private boolean stopped;
    private ServerSocket serverSocket;

    /** A server with an in-memory database (used by the tests). */
    public LeaderboardServer(int port) {
        this(port, inMemoryDatabase(), dailySeed());
    }

    public LeaderboardServer(int port, ServerDatabase db, long expeditionSeed) {
        this.requestedPort = port;
        this.db = db;
        this.expeditionSeed = expeditionSeed;
        this.duels = new DuelManager(db, new DuelManager.Listener() {
            @Override
            public void duelFinished(String winner, String loser) {
                duelRecords.computeIfAbsent(winner, n -> new int[2])[0]++;
                duelRecords.computeIfAbsent(loser, n -> new int[2])[1]++;
            }

            @Override
            public void playersChanged() {
                broadcastPlayers();
            }
        }, new Dice());
    }

    private static ServerDatabase inMemoryDatabase() {
        try {
            return ServerDatabase.inMemory();
        } catch (SQLException e) {
            throw new IllegalStateException("SQLite is not available: " + e.getMessage(), e);
        }
    }

    /** The expedition seed of the day: everyone who uses it on the same day explores the same dungeon. */
    public static long dailySeed() {
        LocalDate d = LocalDate.now();
        return d.getYear() * 10_000L + d.getMonthValue() * 100L + d.getDayOfMonth();
    }

    public static void main(String[] args) throws IOException, SQLException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : Protocol.DEFAULT_PORT;
        LeaderboardServer server = new LeaderboardServer(port, ServerDatabase.openFile(ServerDatabase.DEFAULT_FILE),
                dailySeed());
        server.open();
        // Ctrl+C or closing the window still closes server.db properly
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "server-shutdown"));
        Thread acceptor = new Thread(server::acceptLoop, "server-accept");
        acceptor.start();
        System.out.println("Dungeon Delver server listening on port " + server.port() + ". Today's expedition seed: "
                + server.expeditionSeed() + ". Log: " + ServerDatabase.DEFAULT_FILE + ".");
        System.out.println("Type 'help' for commands, 'stop' to shut down.");

        BufferedReader keyboard = new BufferedReader(new InputStreamReader(System.in));
        String line;
        while ((line = keyboard.readLine()) != null) {
            String reply = server.command(line);
            if (!reply.isEmpty()) {
                System.out.println(reply);
            }
            if (!server.running) {
                break;
            }
        }
        // no keyboard (input closed): keep serving until the process is stopped
        try {
            acceptor.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Runs one console command typed by the server operator and returns the answer to print. */
    String command(String line) {
        String text = line.strip();
        String word = text.split("\\s+", 2)[0].toLowerCase();
        String rest = text.length() > word.length() ? text.substring(word.length()).strip() : "";
        switch (word) {
            case "" -> {
                return "";
            }
            case "help" -> {
                return """
                        help          this list
                        players       who is online and what they are doing
                        say <text>    send a message from the server to everyone
                        top           the leaderboard
                        stop          disconnect everyone, close server.db and quit""";
            }
            case "players" -> {
                StringBuilder sb = new StringBuilder(clients.size() + " connection(s)");
                for (ClientHandler c : clients) {
                    sb.append("\n  ").append(c.name == null ? "(no name yet)" : c.name + " - " + c.status());
                }
                return sb.toString();
            }
            case "say" -> {
                if (rest.isEmpty()) {
                    return "Usage: say <text>";
                }
                String message = clean(rest, Protocol.MAX_CHAT_LENGTH);
                broadcast(Protocol.encode(Protocol.INFO, "[Server] " + message));
                db.chat("[Server]", message);
                return "Sent to " + clients.size() + " player(s).";
            }
            case "top" -> {
                List<Protocol.ScoreEntry> board = leaderboard();
                StringBuilder sb = new StringBuilder(board.isEmpty() ? "No scores yet." : "");
                for (int i = 0; i < board.size(); i++) {
                    Protocol.ScoreEntry e = board.get(i);
                    sb.append(i == 0 ? "" : "\n").append(i + 1).append(". ").append(e.name()).append("  ")
                            .append(e.score()).append(" points, floor ").append(e.floor()).append(", ")
                            .append(e.characterClass());
                }
                return sb.toString();
            }
            case "stop" -> {
                stop();
                return "Server stopped.";
            }
            default -> {
                return "Unknown command '" + word + "'. Type 'help'.";
            }
        }
    }

    /** Binds the server socket and loads the leaderboard. Port 0 picks any free port (useful in tests). */
    public void open() throws IOException {
        try {
            leaderboard.addAll(db.topScores(MAX_ENTRIES));
            duelRecords.putAll(db.duelRecords());
        } catch (SQLException e) {
            System.err.println("Could not read server.db: " + e.getMessage());
        }
        serverSocket = new ServerSocket(requestedPort, BACKLOG);
        running = true;
        duels.start();
    }

    /** Opens the socket and accepts clients on a background thread. */
    public void startInBackground() throws IOException {
        open();
        Thread acceptor = new Thread(this::acceptLoop, "server-accept");
        acceptor.setDaemon(true);
        acceptor.start();
    }

    public int port() {
        return serverSocket.getLocalPort();
    }

    public long expeditionSeed() {
        return expeditionSeed;
    }

    public ServerDatabase database() {
        return db;
    }

    /** Waits for a client, gives it a handler thread, and repeats. */
    void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                ClientHandler handler = new ClientHandler(socket);
                clients.add(handler);
                pool.execute(handler);
            } catch (IOException e) {
                if (running) {
                    System.err.println("Accept failed: " + e.getMessage());
                }
            }
        }
    }

    /** Disconnects everyone and closes server.db. Safe to call twice (console and shutdown hook). */
    public void stop() {
        synchronized (this) {
            if (stopped) {
                return;
            }
            stopped = true;
        }
        running = false;
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
            // closing anyway
        }
        for (ClientHandler client : clients) {
            client.close();
        }
        pool.shutdownNow();
        duels.stop();
        try {
            db.close();
        } catch (SQLException e) {
            System.err.println("Could not close server.db: " + e.getMessage());
        }
    }

    // ---- shared state --------------------------------------------------------------------------

    public synchronized List<Protocol.ScoreEntry> leaderboard() {
        return leaderboard.entries();
    }

    synchronized void submitScore(Protocol.ScoreEntry entry) {
        leaderboard.add(entry);
        db.score(entry);
    }

    void broadcast(String line) {
        for (ClientHandler client : clients) {
            client.send(line);
        }
    }

    /** Sends a line to every other client in the same dungeon (same seed) as {@code from}. */
    private void sendToExpedition(ClientHandler from, long seed, String line) {
        for (ClientHandler client : clients) {
            Protocol.Position p = client.position;
            if (client != from && p != null && p.seed() == seed) {
                client.send(line);
            }
        }
    }

    private void broadcastPlayers() {
        List<Protocol.PlayerInfo> players = new ArrayList<>();
        for (ClientHandler c : clients) {
            if (c.name != null) {
                int[] record = duelRecords.getOrDefault(c.name, new int[2]);
                players.add(new Protocol.PlayerInfo(c.name, c.status(), record[0], record[1]));
            }
        }
        players.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        broadcast(Protocol.encodePlayers(players));
    }

    private ClientHandler byName(String name) {
        for (ClientHandler c : clients) {
            if (name.equals(c.name)) {
                return c;
            }
        }
        return null;
    }

    /** A name nobody online uses yet: "Ege", "Ege#2", "Ege#3", ... */
    private synchronized String uniqueName(String wanted) {
        String name = wanted;
        for (int n = 2; byName(name) != null; n++) {
            name = wanted + "#" + n;
        }
        return name;
    }

    public int clientCount() {
        return clients.size();
    }

    private static String clean(String text, int max) {
        String t = text.replace('\n', ' ').replace('\r', ' ').trim();
        if (t.isEmpty()) {
            t = "?";
        }
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** One connected client. Its run() method is the body of the client's handler thread. */
    private class ClientHandler implements Runnable, Participant {
        private final Socket socket;
        private final String sessionKey = UUID.randomUUID().toString();
        private PrintWriter out;
        private volatile String name;
        private volatile Protocol.Position position; // null while not in the dungeon

        ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void run() {
            db.connected(sessionKey, socket.getRemoteSocketAddress().toString());
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
                synchronized (this) {
                    out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
                }
                String line;
                while ((line = in.readLine()) != null) {
                    if (!handle(line)) {
                        break;
                    }
                }
            } catch (SocketException ignored) {
                // client went away
            } catch (IOException e) {
                System.err.println("Client error: " + e.getMessage());
            } finally {
                clients.remove(this);
                close();
                leaveDungeon();
                duels.left(this);
                db.disconnected(sessionKey);
                if (name != null) {
                    broadcast(Protocol.encode(Protocol.INFO, name + " left the lobby."));
                    broadcastPlayers();
                }
            }
        }

        String status() {
            if (duels.isDueling(this)) {
                return "in a duel";
            }
            Protocol.Position p = position;
            return p == null ? "in the lobby"
                    : "Lv " + p.level() + " " + p.characterClass().displayName() + ", floor " + p.floor();
        }

        /** Handles one line. Returns false when the client said goodbye. */
        private boolean handle(String line) {
            Protocol.Message m;
            try {
                m = Protocol.decode(line);
            } catch (IllegalArgumentException e) {
                send(Protocol.encode(Protocol.INFO, "Bad message: " + e.getMessage()));
                return true;
            }
            if (name == null && !m.type().equals(Protocol.HELLO) && !m.type().equals(Protocol.BYE)
                    && !m.type().equals(Protocol.GET_SCORES)) {
                send(Protocol.encode(Protocol.INFO, "Say HELLO first."));
                return true;
            }
            try {
                switch (m.type()) {
                    case Protocol.HELLO -> hello(m);
                    case Protocol.CHAT -> {
                        String text = clean(m.field(0), Protocol.MAX_CHAT_LENGTH);
                        db.chat(name, text);
                        broadcast(Protocol.encode(Protocol.CHAT, name, text));
                    }
                    case Protocol.SCORE -> {
                        Protocol.ScoreEntry e = Protocol.decodeScore(m);
                        submitScore(new Protocol.ScoreEntry(clean(e.name(), 16), e.score(), e.floor(),
                                clean(e.characterClass(), 16)));
                        broadcast(Protocol.encode(Protocol.INFO, e.name() + " scored " + e.score()
                                + " points on floor " + e.floor() + "!"));
                        broadcast(Protocol.encodeScores(leaderboard()));
                    }
                    case Protocol.GET_SCORES -> send(Protocol.encodeScores(leaderboard()));
                    case Protocol.POS -> moved(Protocol.decodePosition(m));
                    case Protocol.LEAVE -> {
                        leaveDungeon();
                        broadcastPlayers();
                    }
                    case Protocol.DEED -> deed(clean(m.field(0), Protocol.MAX_CHAT_LENGTH));
                    case Protocol.CHALLENGE -> {
                        Fighter f = Protocol.decodeFighter(m, 1);
                        duels.challenge(this, byName(m.field(0)), f);
                    }
                    case Protocol.ANSWER -> {
                        boolean accept = Protocol.ACCEPT.equals(m.field(1));
                        Fighter f = accept ? Protocol.decodeFighter(m, 2) : null;
                        duels.answer(this, byName(m.field(0)), accept, f);
                    }
                    case Protocol.DUEL_ACT -> {
                        DuelAction action = Protocol.decodeDuelAction(m);
                        duels.act(this, m.field(0), action);
                    }
                    case Protocol.BYE -> {
                        return false;
                    }
                    default -> send(Protocol.encode(Protocol.INFO, "Unknown command: " + m.type()));
                }
            } catch (IllegalArgumentException e) {
                send(Protocol.encode(Protocol.INFO, "Bad message: " + e.getMessage()));
            }
            return true;
        }

        private void hello(Protocol.Message m) {
            if (name != null) {
                return; // one name per connection
            }
            String wanted = clean(m.field(0), 16);
            synchronized (LeaderboardServer.this) { // two players saying HELLO as "Ege" at once get different names
                name = uniqueName(wanted);
            }
            db.named(sessionKey, name);
            if (!name.equals(wanted)) {
                send(Protocol.encode(Protocol.INFO, "The name " + wanted + " is taken; you are " + name + "."));
            }
            send(Protocol.encode(Protocol.INFO, "Welcome to the lobby, " + name + "! "
                    + clients.size() + " player(s) online."));
            send(Protocol.encode(Protocol.EXPEDITION, String.valueOf(expeditionSeed), name)); // the seed and your name
            broadcast(Protocol.encode(Protocol.INFO, name + " joined the lobby."));
            broadcastPlayers();
        }

        private void moved(Protocol.Position p) {
            Protocol.Position old = position;
            position = p;
            boolean joined = old == null || old.seed() != p.seed();
            if (joined) {
                if (old != null) {
                    sendToExpedition(this, old.seed(), Protocol.encode(Protocol.PEER_GONE, name));
                }
                // show the newcomer where everybody already is
                for (ClientHandler c : clients) {
                    Protocol.Position cp = c.position;
                    if (c != this && cp != null && cp.seed() == p.seed()) {
                        send(Protocol.encodePeer(c.name, cp));
                    }
                }
                db.expedition(name, p.seed(), "JOIN", p.floor(), p.x(), p.y(), p.facing().name(), null);
            } else {
                db.expedition(name, p.seed(), "STEP", p.floor(), p.x(), p.y(), p.facing().name(), null);
            }
            sendToExpedition(this, p.seed(), Protocol.encodePeer(name, p));
            if (joined || old.floor() != p.floor() || old.level() != p.level()) {
                broadcastPlayers();
            }
        }

        private void leaveDungeon() {
            Protocol.Position p = position;
            if (p != null && name != null) {
                position = null;
                sendToExpedition(this, p.seed(), Protocol.encode(Protocol.PEER_GONE, name));
                db.expedition(name, p.seed(), "LEAVE", p.floor(), p.x(), p.y(), p.facing().name(), null);
            }
        }

        private void deed(String text) {
            Protocol.Position p = position;
            db.expedition(name, p == null ? null : p.seed(), "DEED", p == null ? 0 : p.floor(),
                    p == null ? -1 : p.x(), p == null ? -1 : p.y(), p == null ? "" : p.facing().name(), text);
            if (p != null) {
                sendToExpedition(this, p.seed(), Protocol.encode(Protocol.FEED, name, text));
            }
        }

        @Override
        public synchronized void send(String line) {
            if (out != null) {
                out.println(line);
            }
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
                // already closed
            }
        }
    }
}
