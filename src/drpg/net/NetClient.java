package drpg.net;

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
    }

    private static final int CONNECT_TIMEOUT_MS = 3000;

    private final Executor callbackExecutor;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private Socket socket;
    private PrintWriter out;
    private String name;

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
        Thread reader = new Thread(() -> listen(s, in), "net-listener");
        reader.setDaemon(true);
        reader.start();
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
    }
}
