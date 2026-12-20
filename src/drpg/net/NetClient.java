package drpg.net;

import drpg.combat.DuelAction;
import drpg.combat.Fighter;

import javax.swing.SwingUtilities;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

/**
 * Game-side connection to the leaderboard server. A listener thread reads incoming lines and
 * hands them to the registered listeners through {@code callbackExecutor} (the Swing EDT by default).
 */
public class NetClient {

    public interface Listener {
        default void onScores(List<Protocol.ScoreEntry> scores) {
        }

        default void onChat(String from, String text) {
        }

        default void onInfo(String text) {
        }

        default void onDisconnected() {
        }

        default void onPlayers(List<Protocol.PlayerInfo> players) {
        }

        /** The server's expedition seed of the day. */
        default void onExpedition(long seed) {
        }

        /** Another adventurer in the same dungeon moved. */
        default void onPeer(Protocol.Peer peer) {
        }

        default void onPeerGone(String name) {
        }

        /** News from another adventurer in the same dungeon. */
        default void onFeed(String from, String text) {
        }

        default void onChallenged(String from, String description) {
        }

        default void onDuelStart(Protocol.DuelStart start) {
        }

        default void onDuelState(Protocol.DuelState state) {
        }

        default void onDuelEnd(Protocol.DuelEnd end) {
        }
    }

    private static final int CONNECT_TIMEOUT_MS = 3000;

    private final Executor callbackExecutor;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private Socket socket;
    private PrintWriter out;
    private String name;
    private Thread reader;
    private volatile Long expeditionSeed;

    public NetClient() {
        this(SwingUtilities::invokeLater);
    }

    public NetClient(Executor callbackExecutor) {
        this.callbackExecutor = callbackExecutor;
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /** Connects and says hello. Blocking: call it from a worker thread, not the EDT. */
    public void connect(String host, int port, String playerName) throws IOException {
        disconnect();
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        synchronized (this) {
            socket = s;
            out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
            name = playerName;
        }
        Thread listener = new Thread(() -> listen(s, in), "net-listener");
        listener.setDaemon(true);
        synchronized (this) {
            reader = listener;
        }
        listener.start();
        send(Protocol.encode(Protocol.HELLO, playerName));
        send(Protocol.encode(Protocol.GET_SCORES));
    }

    private void listen(Socket s, BufferedReader in) {
        try (in) {
            String line;
            while ((line = in.readLine()) != null) {
                dispatch(line);
            }
        } catch (IOException ignored) {
            // socket closed
        } finally {
            boolean wasCurrent;
            synchronized (this) {
                wasCurrent = socket == s;
                if (wasCurrent) {
                    socket = null;
                    out = null;
                }
            }
            if (wasCurrent) {
                callbackExecutor.execute(() -> listeners.forEach(Listener::onDisconnected));
            }
        }
    }

    private void dispatch(String line) {
        Protocol.Message m;
        try {
            m = Protocol.decode(line);
        } catch (IllegalArgumentException e) {
            return; // ignore garbage
        }
        try {
            switch (m.type()) {
                case Protocol.SCORES -> {
                    List<Protocol.ScoreEntry> scores = Protocol.decodeScores(m);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onScores(scores)));
                }
                case Protocol.CHAT -> {
                    String from = m.field(0);
                    String text = m.field(1);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onChat(from, text)));
                }
                case Protocol.INFO -> {
                    String text = m.field(0);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onInfo(text)));
                }
                case Protocol.PLAYERS -> {
                    List<Protocol.PlayerInfo> players = Protocol.decodePlayers(m);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onPlayers(players)));
                }
                case Protocol.EXPEDITION -> {
                    long seed = Protocol.longNumber(m, 0);
                    expeditionSeed = seed;
                    if (m.fields().size() > 1) {
                        synchronized (this) {
                            name = m.field(1); // the server may have renamed us, e.g. Ege#2
                        }
                    }
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onExpedition(seed)));
                }
                case Protocol.PEER -> {
                    Protocol.Peer peer = Protocol.decodePeer(m);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onPeer(peer)));
                }
                case Protocol.PEER_GONE -> {
                    String who = m.field(0);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onPeerGone(who)));
                }
                case Protocol.FEED -> {
                    String from = m.field(0);
                    String text = m.field(1);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onFeed(from, text)));
                }
                case Protocol.CHALLENGED -> {
                    String from = m.field(0);
                    String description = m.field(1);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onChallenged(from, description)));
                }
                case Protocol.DUEL_START -> {
                    Protocol.DuelStart start = Protocol.decodeDuelStart(m);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onDuelStart(start)));
                }
                case Protocol.DUEL_STATE -> {
                    Protocol.DuelState state = Protocol.decodeDuelState(m);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onDuelState(state)));
                }
                case Protocol.DUEL_END -> {
                    Protocol.DuelEnd end = Protocol.decodeDuelEnd(m);
                    callbackExecutor.execute(() -> listeners.forEach(l -> l.onDuelEnd(end)));
                }
                default -> {
                    // unknown messages are ignored, so old clients keep working with newer servers
                }
            }
        } catch (IllegalArgumentException ignored) {
            // malformed message
        }
    }

    private synchronized void send(String line) {
        if (out != null) {
            out.println(line);
        }
    }

    public void sendChat(String text) {
        String trimmed = text.trim();
        if (!trimmed.isEmpty()) {
            send(Protocol.encode(Protocol.CHAT, trimmed));
        }
    }

    public void sendScore(Protocol.ScoreEntry entry) {
        send(Protocol.encodeScore(entry));
    }

    public void requestScores() {
        send(Protocol.encode(Protocol.GET_SCORES));
    }

    /** Tells the server where this player is (only players with the same seed get it). */
    public void sendPosition(Protocol.Position position) {
        send(Protocol.encodePosition(position));
    }

    /** This player left the dungeon (back to the menu, or the hero died). */
    public void sendLeave() {
        send(Protocol.encode(Protocol.LEAVE));
    }

    /** Announces a deed (a kill, a level up...) to the other players in the same dungeon. */
    public void sendDeed(String text) {
        send(Protocol.encode(Protocol.DEED, text));
    }

    public void challenge(String target, Fighter me) {
        send(Protocol.encodeChallenge(target, me));
    }

    public void answerChallenge(String challenger, boolean accept, Fighter me) {
        send(Protocol.encodeAnswer(challenger, accept, me));
    }

    public void duelAction(String duelId, DuelAction action) {
        send(Protocol.encodeDuelAct(duelId, action));
    }

    /** The expedition seed the server announced, or null before connecting. */
    public Long expeditionSeed() {
        return expeditionSeed;
    }

    public synchronized boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    public synchronized String name() {
        return name;
    }

    public void disconnect() {
        Socket s;
        synchronized (this) {
            if (socket == null) {
                return;
            }
            if (out != null) {
                out.println(Protocol.encode(Protocol.BYE));
            }
            s = socket;
        }
        try {
            s.close();
        } catch (IOException ignored) {
            // closing anyway
        }
        // wait (briefly) for the listener thread to notice the closed socket and finish
        Thread listener;
        synchronized (this) {
            listener = reader;
        }
        if (listener != null && listener != Thread.currentThread()) {
            try {
                listener.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
