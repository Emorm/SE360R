package drpg.net;

import drpg.combat.Dice;
import drpg.combat.DuelAction;
import drpg.combat.DuelEngine;
import drpg.combat.Fighter;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The server's arena referee: keeps open challenges and running duels, rolls every die (through a
 * {@link DuelEngine}) and tells both players what happened. All public methods are synchronized,
 * because the client handler threads and the {@link DuelClock} thread call them.
 */
class DuelManager {

    public static final int TURN_SECONDS = 30;
    public static final int CHALLENGE_SECONDS = 30;

    /** Told about finished duels, so the server can update records and the player list. */
    interface Listener {
        void duelFinished(String winner, String loser);

        void playersChanged();
    }

    private record Challenge(Participant from, Participant to, Fighter fighter, long expiresAt) {
    }

    private static final class Duel {
        final String id;
        final Participant[] seats;
        final DuelEngine engine;
        long deadline;

        Duel(String id, Participant a, Participant b, DuelEngine engine) {
            this.id = id;
            this.seats = new Participant[]{a, b};
            this.engine = engine;
        }

        int seatOf(Participant p) {
            return seats[0] == p ? 0 : seats[1] == p ? 1 : -1;
        }
    }

    private final ServerDatabase db;
    private final Listener listener;
    private final Dice dice;
    private final Map<String, Challenge> challenges = new HashMap<>(); // key: "from->to"
    private final Map<Participant, Duel> duels = new HashMap<>();
    private final DuelClock clock = new DuelClock();
    private int nextId = 1;

    DuelManager(ServerDatabase db, Listener listener, Dice dice) {
        this.db = db;
        this.listener = listener;
        this.dice = dice;
    }

    void start() {
        clock.start();
    }

    /** Stops the clock thread and waits for it to end. */
    void stop() {
        clock.interrupt();
        try {
            clock.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    synchronized boolean isDueling(Participant p) {
        return duels.containsKey(p);
    }

    // ---- challenges ---------------------------------------------------------------------------

    synchronized void challenge(Participant from, Participant to, Fighter fighter) {
        if (to == null) {
            from.send(Protocol.encode(Protocol.INFO, "That player is not online."));
            return;
        }
        if (to == from) {
            from.send(Protocol.encode(Protocol.INFO, "You cannot challenge yourself."));
            return;
        }
        if (duels.containsKey(from) || duels.containsKey(to)) {
            from.send(Protocol.encode(Protocol.INFO, to.name() + " is busy with a duel."));
            return;
        }
        Fighter clean = rename(fighter.sanitized(), from.name());
        long expires = System.currentTimeMillis() + CHALLENGE_SECONDS * 1000L;
        challenges.put(key(from, to), new Challenge(from, to, clean, expires));
        to.send(Protocol.encode(Protocol.CHALLENGED, from.name(), clean.describe()));
        from.send(Protocol.encode(Protocol.INFO, "You challenged " + to.name() + ". Waiting for an answer..."));
    }

    synchronized void answer(Participant to, Participant from, boolean accept, Fighter fighter) {
        Challenge c = from == null ? null : challenges.remove(key(from, to));
        if (c == null || c.expiresAt() < System.currentTimeMillis()) {
            to.send(Protocol.encode(Protocol.INFO, "That challenge is no longer open."));
            return;
        }
        if (!accept) {
            from.send(Protocol.encode(Protocol.INFO, to.name() + " declined your challenge."));
            return;
        }
        if (duels.containsKey(from) || duels.containsKey(to)) {
            to.send(Protocol.encode(Protocol.INFO, "One of you is already in a duel."));
            return;
        }
        Fighter b = rename(fighter.sanitized(), to.name());
        String id = "D" + System.currentTimeMillis() % 1_000_000 + "-" + nextId++;
        Duel duel = new Duel(id, from, to, new DuelEngine(c.fighter(), b, dice));
        duels.put(from, duel);
        duels.put(to, duel);
        // every other challenge of these two players is cancelled
        challenges.values().removeIf(other -> other.from() == from || other.to() == from
                || other.from() == to || other.to() == to);
        db.duelStarted(id, from.name(), to.name());
        from.send(Protocol.encodeDuelStart(id, 0, c.fighter(), b));
        to.send(Protocol.encodeDuelStart(id, 1, c.fighter(), b));
        List<String> opening = duel.engine.start();
        db.duelTurn(id, 0, "-", "INITIATIVE", duel.engine.hp(0), duel.engine.hp(1), String.join(" ", opening));
        broadcastState(duel, opening);
        listener.playersChanged();
    }

    // ---- turns --------------------------------------------------------------------------------

    synchronized void act(Participant p, String duelId, DuelAction action) {
        Duel duel = duels.get(p);
        if (duel == null || !duel.id.equals(duelId)) {
            p.send(Protocol.encode(Protocol.INFO, "You are not in that duel."));
            return;
        }
        int seat = duel.seatOf(p);
        if (action != DuelAction.YIELD && duel.engine.turn() != seat) {
            p.send(Protocol.encode(Protocol.INFO, "Wait for your turn."));
            return;
        }
        List<String> log;
        if (action == DuelAction.YIELD && duel.engine.turn() != seat) {
            duel.engine.forfeit(seat, p.name() + " yields");
            log = List.of(p.name() + " yields.");
        } else {
            log = duel.engine.act(seat, action);
        }
        afterTurn(duel, p.name(), action.name(), log);
    }

    /** Called by the clock thread about twice a second. */
    synchronized void tick(long now) {
        challenges.values().removeIf(c -> {
            if (c.expiresAt() < now) {
                c.from().send(Protocol.encode(Protocol.INFO, "Your challenge to " + c.to().name() + " expired."));
                return true;
            }
            return false;
        });
        for (Duel duel : List.copyOf(new java.util.LinkedHashSet<>(duels.values()))) {
            if (!duel.engine.isOver() && duel.deadline < now) {
                String actor = duel.seats[duel.engine.turn()].name();
                afterTurn(duel, actor, "TIMEOUT", duel.engine.timeout());
            }
        }
    }

    /** A player disconnected: they lose their duel and their challenges are dropped. */
    synchronized void left(Participant p) {
        Iterator<Challenge> it = challenges.values().iterator();
        while (it.hasNext()) {
            Challenge c = it.next();
            if (c.from() == p || c.to() == p) {
                it.remove();
            }
        }
        Duel duel = duels.get(p);
        if (duel != null) {
            duel.engine.forfeit(duel.seatOf(p), p.name() + " left the arena");
            afterTurn(duel, p.name(), "LEFT", List.of(p.name() + " has left the arena."));
        }
    }

    private void afterTurn(Duel duel, String actor, String action, List<String> log) {
        db.duelTurn(duel.id, duel.engine.turnsTaken(), actor, action, duel.engine.hp(0), duel.engine.hp(1),
                String.join(" ", log));
        broadcastState(duel, log);
        if (duel.engine.isOver()) {
            finish(duel);
        }
    }

    private void broadcastState(Duel duel, List<String> log) {
        duel.deadline = System.currentTimeMillis() + TURN_SECONDS * 1000L;
        DuelEngine e = duel.engine;
        String line = Protocol.encodeDuelState(new Protocol.DuelState(duel.id, e.hp(0), e.mp(0), e.hp(1), e.mp(1),
                e.turn(), TURN_SECONDS, String.join("\n", log)));
        for (Participant seat : duel.seats) {
            seat.send(line);
        }
    }

    private void finish(Duel duel) {
        DuelEngine e = duel.engine;
        int winner = e.winner();
        int levelA = e.fighter(0).level();
        int levelB = e.fighter(1).level();
        for (int seat = 0; seat < 2; seat++) {
            int opponentLevel = seat == 0 ? levelB : levelA;
            Protocol.DuelResult result;
            int xp;
            int gold;
            if (winner == DuelEngine.DRAW) {
                result = Protocol.DuelResult.DRAW;
                xp = 5 * opponentLevel;
                gold = 0;
            } else if (winner == seat) {
                result = Protocol.DuelResult.WON;
                xp = 15 * opponentLevel + 10;
                gold = 10 * opponentLevel;
            } else {
                result = Protocol.DuelResult.LOST;
                xp = 5 * opponentLevel;
                gold = 0;
            }
            duel.seats[seat].send(Protocol.encodeDuelEnd(new Protocol.DuelEnd(duel.id, result,
                    duel.seats[1 - seat].name(), e.endReason(), xp, gold)));
        }
        String winnerName = winner >= 0 ? duel.seats[winner].name() : null;
        db.duelEnded(duel.id, winnerName, e.endReason(), e.turnsTaken());
        duels.remove(duel.seats[0]);
        duels.remove(duel.seats[1]);
        if (winner >= 0) {
            listener.duelFinished(winnerName, duel.seats[1 - winner].name());
        }
        listener.playersChanged();
    }

    private static String key(Participant from, Participant to) {
        return from.name() + "->" + to.name();
    }

    /** The server decides the names: a client cannot fight under someone else's name. */
    private static Fighter rename(Fighter f, String name) {
        return new Fighter(name, f.characterClass(), f.level(), f.maxHp(), f.maxMp(), f.armorClass(),
                f.attackBonus(), f.damageBonus(), f.weaponSides(), f.weaponName(), f.intModifier(), f.dexModifier());
    }

    /**
     * The referee's clock: a thread of its own that wakes up twice a second to end turns that took
     * too long and to drop challenges nobody answered. Stopped with {@code interrupt()}.
     */
    private class DuelClock extends Thread {
        DuelClock() {
            super("duel-clock");
            setDaemon(true);
        }

        @Override
        public void run() {
            try {
                while (!isInterrupted()) {
                    Thread.sleep(500);
                    tick(System.currentTimeMillis());
                }
            } catch (InterruptedException e) {
                // stop() was called: leave the loop
            }
        }
    }
}
