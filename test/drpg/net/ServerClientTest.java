package drpg.net;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Starts a real server on a free port and talks to it with two clients over TCP. */
@Timeout(10)
class ServerClientTest {

    private LeaderboardServer server;
    private NetClient alice;
    private NetClient bob;
    private final BlockingQueue<String> aliceChat = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> bobChat = new LinkedBlockingQueue<>();
    private final BlockingQueue<List<Protocol.ScoreEntry>> bobScores = new LinkedBlockingQueue<>();

    @BeforeEach
    void start() throws Exception {
        server = new LeaderboardServer(0);
        server.startInBackground();

        // callbacks run directly on the listener thread instead of the Swing EDT
        alice = new NetClient(Runnable::run);
        bob = new NetClient(Runnable::run);
        alice.addListener(new NetClient.Listener() {
            @Override
            public void onChat(String from, String text) {
                aliceChat.add(from + ": " + text);
            }
        });
        bob.addListener(new NetClient.Listener() {
            @Override
            public void onChat(String from, String text) {
                bobChat.add(from + ": " + text);
            }

            @Override
            public void onScores(List<Protocol.ScoreEntry> scores) {
                bobScores.add(scores);
            }
        });
        alice.connect("localhost", server.port(), "Alice");
        bob.connect("localhost", server.port(), "Bob");
        assertNotNull(bobScores.poll(5, TimeUnit.SECONDS), "Bob gets the leaderboard after connecting");
        waitFor(() -> server.clientCount() == 2);
    }

    @AfterEach
    void stop() {
        alice.disconnect();
        bob.disconnect();
        server.stop();
    }

    @Test
    void chatIsBroadcastToEveryone() throws InterruptedException {
        alice.sendChat("Hello | dungeon");
        assertEquals("Alice: Hello | dungeon", bobChat.poll(5, TimeUnit.SECONDS));
        assertEquals("Alice: Hello | dungeon", aliceChat.poll(5, TimeUnit.SECONDS));
    }

    @Test
    void scoresUpdateTheSharedLeaderboard() throws InterruptedException {
        alice.sendScore(new Protocol.ScoreEntry("Alice", 500, 3, "Mage"));
        List<Protocol.ScoreEntry> first = bobScores.poll(5, TimeUnit.SECONDS);
        assertEquals(List.of(new Protocol.ScoreEntry("Alice", 500, 3, "Mage")), first);

        bob.sendScore(new Protocol.ScoreEntry("Bob", 800, 4, "Fighter"));
        List<Protocol.ScoreEntry> second = bobScores.poll(5, TimeUnit.SECONDS);
        assertNotNull(second);
        assertEquals("Bob", second.get(0).name(), "highest score first");
        assertEquals("Alice", second.get(1).name());
    }

    @Test
    void leaderboardKeepsOnlyTheBestEntries() {
        for (int i = 1; i <= 15; i++) {
            server.submitScore(new Protocol.ScoreEntry("P" + i, i * 10, 1, "Thief"));
        }
        List<Protocol.ScoreEntry> board = server.leaderboard();
        assertEquals(LeaderboardServer.MAX_ENTRIES, board.size());
        assertEquals(150, board.get(0).score());
        assertEquals(60, board.get(board.size() - 1).score());
    }

    @Test
    void disconnectIsNoticedByTheServer() throws InterruptedException {
        alice.disconnect();
        waitFor(() -> server.clientCount() == 1);
        assertTrue(bob.isConnected());
    }

    private static void waitFor(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("condition not met in time");
            }
            Thread.sleep(20);
        }
    }
}
