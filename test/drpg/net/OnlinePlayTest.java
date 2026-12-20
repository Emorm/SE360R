package drpg.net;

import drpg.combat.DuelAction;
import drpg.combat.Fighter;
import drpg.dungeon.Direction;
import drpg.model.CharacterClass;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Shared dungeon and arena duels over real sockets, plus what the server writes to server.db. */
@Timeout(20)
class OnlinePlayTest {

    private static final long SEED = 4242L;

    @TempDir
    Path dir;

    private LeaderboardServer server;
    private final List<NetClient> clients = new ArrayList<>();

    @BeforeEach
    void start() throws Exception {
        server = new LeaderboardServer(0, ServerDatabase.openFile(dir.resolve("server.db").toString()), SEED);
        server.startInBackground();
    }

    @AfterEach
    void stop() {
        clients.forEach(NetClient::disconnect);
        server.stop();
    }

    /** A connected client whose callbacks all land in one queue as text. */
    private BlockingQueue<String> connect(String name) throws Exception {
        BlockingQueue<String> events = new LinkedBlockingQueue<>();
        NetClient client = new NetClient(Runnable::run);
        client.addListener(new NetClient.Listener() {
            @Override
            public void onInfo(String text) {
                events.add("INFO " + text);
            }

            @Override
            public void onExpedition(long seed) {
                events.add("EXPEDITION " + seed);
            }

            @Override
            public void onPeer(Protocol.Peer peer) {
                events.add("PEER " + peer.name() + " " + peer.floor() + "," + peer.x() + "," + peer.y());
            }

            @Override
            public void onPeerGone(String who) {
                events.add("GONE " + who);
            }

            @Override
            public void onFeed(String from, String text) {
                events.add("FEED " + from + ": " + text);
            }

            @Override
            public void onChallenged(String from, String description) {
                events.add("CHALLENGED " + from);
            }

            @Override
            public void onDuelStart(Protocol.DuelStart s) {
                events.add("START " + s.duelId() + " " + s.you().name() + " vs " + s.opponent().name());
            }

            @Override
            public void onDuelState(Protocol.DuelState s) {
                events.add("STATE " + s.turn());
            }

            @Override
            public void onDuelEnd(Protocol.DuelEnd e) {
                events.add("END " + e.result() + " " + e.xp() + " " + e.gold());
            }

            @Override
            public void onPlayers(List<Protocol.PlayerInfo> players) {
                events.add("PLAYERS " + players);
            }
        });
        client.connect("localhost", server.port(), name);
        clients.add(client);
        assertEquals("EXPEDITION " + SEED, next(events, "EXPEDITION"));
        return events;
    }

    private NetClient client(int index) {
        return clients.get(index);
    }

    /** Skips unrelated events until one starting with the prefix arrives; null after 5 s. */
    private static String next(BlockingQueue<String> events, String prefix) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (true) {
            long left = deadline - System.currentTimeMillis();
            String e = left > 0 ? events.poll(left, TimeUnit.MILLISECONDS) : null;
            if (e == null || e.startsWith(prefix)) {
                return e;
            }
        }
    }

    private static Fighter fighter(String name) {
        return new Fighter(name, CharacterClass.FIGHTER, 3, 30, 0, 14, 4, 2, 8, "Sword", 0, 1);
    }

    @Test
    void adventurersOnTheSameSeedSeeEachOther() throws Exception {
        BlockingQueue<String> ege = connect("Ege");
        BlockingQueue<String> emir = connect("Emir");
        BlockingQueue<String> other = connect("Other");

        client(0).sendPosition(new Protocol.Position(SEED, 1, 2, 3, Direction.NORTH, CharacterClass.THIEF, 2));
        client(1).sendPosition(new Protocol.Position(SEED, 1, 5, 5, Direction.EAST, CharacterClass.MAGE, 1));
        client(2).sendPosition(new Protocol.Position(999L, 1, 2, 3, Direction.NORTH, CharacterClass.FIGHTER, 1));

        assertEquals("PEER Emir 1,5,5", next(ege, "PEER"));
        assertEquals("PEER Ege 1,2,3", next(emir, "PEER"), "a newcomer is told who is already there");

        client(0).sendDeed("Ege slew a Goblin");
        assertEquals("FEED Ege: Ege slew a Goblin", next(emir, "FEED"));

        client(0).sendLeave();
        assertEquals("GONE Ege", next(emir, "GONE"));
        assertNull(next(other, "PEER"), "a different seed is a different dungeon");

        server.database().flush();
        assertTrue(server.database().count("expedition_log") >= 4, "joins, steps and deeds are logged");
    }

    @Test
    void duelFromChallengeToResult() throws Exception {
        BlockingQueue<String> ege = connect("Ege");
        BlockingQueue<String> emir = connect("Emir");

        client(0).challenge("Emir", fighter("Ege"));
        assertEquals("CHALLENGED Ege", next(emir, "CHALLENGED"));
        client(1).answerChallenge("Ege", true, fighter("Emir"));

        String start = next(ege, "START");
        assertNotNull(start);
        assertTrue(start.endsWith("Ege vs Emir"), start);
        String duelId = start.split(" ")[1];
        assertNotNull(next(emir, "START"));
        assertNotNull(next(ege, "STATE"));

        client(1).duelAction(duelId, DuelAction.YIELD);
        String egeEnd = next(ege, "END");
        String emirEnd = next(emir, "END");
        assertEquals("END WON 55 30", egeEnd, "winner earns 15*3+10 xp and 10*3 gold");
        assertEquals("END LOST 15 0", emirEnd);

        String players = next(ege, "PLAYERS");
        while (players != null && !players.contains("Ege  (in the lobby)  1W/0L")) {
            players = next(ege, "PLAYERS");
        }
        assertNotNull(players, "the lobby shows the new duel record");

        ServerDatabase db = server.database();
        db.flush();
        assertEquals(1, db.count("duels"));
        assertTrue(db.count("duel_turns") >= 1);
        assertEquals(1, db.duelRecords().get("Ege")[0]);
        assertEquals(1, db.duelRecords().get("Emir")[1]);
    }

    @Test
    void sameNameGetsASuffixAndUnknownTargetsAreIgnored() throws Exception {
        connect("Ege");
        BlockingQueue<String> second = connect("Ege");
        assertEquals("Ege#2", client(1).name());

        client(1).challenge("Nobody", fighter("x"));
        assertNull(next(second, "START"));
        server.database().flush();
        assertEquals(2, server.database().count("connections"));
    }

    @Test
    void scoresAndChatSurviveARestart() throws Exception {
        connect("Ege");
        client(0).sendScore(new Protocol.ScoreEntry("Ege", 700, 4, "Thief"));
        client(0).sendChat("hello");
        long deadline = System.currentTimeMillis() + 5000;
        while (server.leaderboard().isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        clients.forEach(NetClient::disconnect);
        clients.clear();
        server.stop();

        server = new LeaderboardServer(0, ServerDatabase.openFile(dir.resolve("server.db").toString()), SEED);
        server.startInBackground();
        assertEquals(List.of(new Protocol.ScoreEntry("Ege", 700, 4, "Thief")), server.leaderboard());
        assertEquals(1, server.database().count("chat_messages"));
    }

    @Test
    void operatorConsoleCommands() throws Exception {
        BlockingQueue<String> ege = connect("Ege");
        assertTrue(server.command("players").contains("Ege - in the lobby"));
        assertEquals("No scores yet.", server.command("top"));
        assertEquals("Usage: say <text>", server.command("say"));
        assertTrue(server.command("dance").startsWith("Unknown command"));

        server.command("say The arena closes at midnight");
        assertEquals("INFO [Server] The arena closes at midnight", next(ege, "INFO [Server]"));
        server.database().flush();
        assertEquals(1, server.database().count("chat_messages"));

        assertEquals("Server stopped.", server.command("STOP"));
        server.stop(); // a second stop (e.g. from the shutdown hook) does nothing
        long deadline = System.currentTimeMillis() + 5000;
        while (client(0).isConnected() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertFalse(client(0).isConnected(), "stop disconnects everyone");
    }
}
