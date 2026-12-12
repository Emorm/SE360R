package drpg.net;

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
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stand-alone TCP server for the shared online leaderboard and lobby chat.
 * Every connected client gets its own handler thread. Run it with:
 * {@code java -cp out/classes drpg.net.LeaderboardServer [port]}
 */
public class LeaderboardServer {

    public static final int MAX_ENTRIES = 10;

    private final int requestedPort;
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();
    private final Leaderboard<Protocol.ScoreEntry> leaderboard = new Leaderboard<>(MAX_ENTRIES);
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private volatile boolean running;
    private ServerSocket serverSocket;

    public LeaderboardServer(int port) {
        this.requestedPort = port;
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : Protocol.DEFAULT_PORT;
        LeaderboardServer server = new LeaderboardServer(port);
        server.open();
        System.out.println("Leaderboard server listening on port " + server.port() + ". Press Ctrl+C to stop.");
        server.acceptLoop();
    }

    /** Binds the server socket. Port 0 picks any free port (useful in tests). */
    public void open() throws IOException {
        serverSocket = new ServerSocket(requestedPort);
        running = true;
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

    public void stop() {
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
    }

    public synchronized List<Protocol.ScoreEntry> leaderboard() {
        return leaderboard.entries();
    }

    synchronized void submitScore(Protocol.ScoreEntry entry) {
        leaderboard.add(entry);
    }

    void broadcast(String line) {
        for (ClientHandler client : clients) {
            client.send(line);
        }
    }

    public int clientCount() {
        return clients.size();
    }

    private class ClientHandler implements Runnable {
        private final Socket socket;
        private PrintWriter out;
        private String name;

        ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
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
                if (name != null) {
                    broadcast(Protocol.encode(Protocol.INFO, name + " left the lobby."));
                }
            }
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
            try {
                switch (m.type()) {
                    case Protocol.HELLO -> {
                        name = clean(m.field(0), 16);
                        send(Protocol.encode(Protocol.INFO, "Welcome to the lobby, " + name + "! "
                                + clients.size() + " player(s) online."));
                        broadcast(Protocol.encode(Protocol.INFO, name + " joined the lobby."));
                    }
                    case Protocol.CHAT -> {
                        String from = name == null ? "anonymous" : name;
                        broadcast(Protocol.encode(Protocol.CHAT, from, clean(m.field(0), Protocol.MAX_CHAT_LENGTH)));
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

        private String clean(String text, int max) {
            String t = text.replace('\n', ' ').replace('\r', ' ').trim();
            if (t.isEmpty()) {
                t = "?";
            }
            return t.length() > max ? t.substring(0, max) : t;
        }

        synchronized void send(String line) {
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
