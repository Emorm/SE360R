package drpg.history;

import drpg.db.HistoryDao;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Writes the game history to the database on its own thread (producer-consumer).
 *
 * <p>The game threads (the Event Dispatch Thread, the enemy mover, the network listener) are the
 * producers: they only put a small command object into a {@link BlockingQueue}, which never waits for
 * the disk. The single consumer thread takes commands out of the queue and writes them in batches,
 * one transaction per batch, so even "one row per step" stays fast.</p>
 *
 * <p>{@link #close()} puts a "poison pill" command into the queue and {@code join()}s the writer
 * thread, so everything recorded before closing is in the database afterwards.</p>
 */
public class HistoryRecorder implements AutoCloseable {

    /** A handle for one run. The database id is filled in by the writer thread once the row exists. */
    public static final class Run {
        private final RunInfo info;
        private volatile long id = -1;

        private Run(RunInfo info) {
            this.info = info;
        }

        public RunInfo info() {
            return info;
        }

        /** The {@code runs.id} of this run, or -1 while it has not been written yet. */
        public long id() {
            return id;
        }
    }

    // the commands that travel through the queue
    private sealed interface Command permits BeginRun, LogEvent, EndRun, Stop {
    }

    private record BeginRun(Run run, String at) implements Command {
    }

    private record LogEvent(Run run, GameEvent event) implements Command {
    }

    private record EndRun(Run run, String reason, int score, int floor, int level, String at) implements Command {
    }

    private record Stop() implements Command {
    }

    private static final int MAX_BATCH = 200;

    private final HistoryDao dao;
    private final BlockingQueue<Command> queue = new LinkedBlockingQueue<>();
    private final Thread writer;
    private volatile boolean closed;
    private volatile String lastError;

    public HistoryRecorder(HistoryDao dao) {
        this.dao = dao;
        this.writer = new Thread(new Writer(), "history-writer");
        writer.setDaemon(true); // never keeps the program alive; close() still waits for it
        writer.start();
    }

    // ---- producer side (any thread) -------------------------------------------------

    public Run beginRun(RunInfo info, String at) {
        Run run = new Run(info);
        put(new BeginRun(run, at));
        return run;
    }

    /** Records an event of a run, or an event outside any run when {@code run} is null. */
    public void log(Run run, GameEvent event) {
        put(new LogEvent(run, event));
    }

    public void endRun(Run run, String reason, int score, int floor, int level, String at) {
        if (run != null) {
            put(new EndRun(run, reason, score, floor, level, at));
        }
    }

    private void put(Command command) {
        if (!closed) {
            queue.add(command); // unbounded queue: add() never blocks
        }
    }

    /** The last database error of the writer thread, or null. Shown in the history window. */
    public String lastError() {
        return lastError;
    }

    /** Commands still waiting to be written. */
    public int pending() {
        return queue.size();
    }

    /**
     * Waits until everything recorded so far has been written (used before reading the history).
     * Returns false if that took longer than the timeout.
     */
    public boolean flush(long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        synchronized (this) {
            while (!queue.isEmpty() || busy) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) {
                    return false;
                }
                wait(left);
            }
        }
        return true;
    }

    /** Stops accepting commands, writes what is left and waits for the writer thread to finish. */
    @Override
    public void close() throws InterruptedException {
        if (closed) {
            return;
        }
        queue.add(new Stop());
        closed = true;
        writer.join(5000);
    }

    // ---- consumer side (the writer thread) -----------------------------------------------

    private boolean busy; // guarded by "this"; true while a batch is being written

    private class Writer implements Runnable {
        @Override
        public void run() {
            List<Command> batch = new ArrayList<>();
            boolean running = true;
            while (running) {
                try {
                    Command first = queue.poll(1, TimeUnit.SECONDS);
                    if (first == null) {
                        continue;
                    }
                    synchronized (HistoryRecorder.this) {
                        busy = true;
                    }
                    batch.add(first);
                    queue.drainTo(batch, MAX_BATCH - 1);
                    running = write(batch);
                } catch (InterruptedException e) {
                    running = false;
                } finally {
                    batch.clear();
                    synchronized (HistoryRecorder.this) {
                        busy = false;
                        HistoryRecorder.this.notifyAll();
                    }
                }
            }
        }

        /** Writes one batch. Returns false when the Stop command was in it. */
        private boolean write(List<Command> batch) {
            boolean keepRunning = true;
            List<HistoryDao.EventRow> events = new ArrayList<>();
            for (Command c : batch) {
                if (c instanceof LogEvent log) {
                    events.add(new HistoryDao.EventRow(runId(log.run()), log.event()));
                    continue;
                }
                // run rows must exist before their events, so write the waiting events first
                flushEvents(events);
                if (c instanceof BeginRun begin) {
                    try {
                        RunInfo i = begin.run().info();
                        begin.run().id = dao.startRun(i.characterName(), i.characterClass(), i.seed(),
                                i.startReason().name(), begin.at());
                    } catch (SQLException e) {
                        lastError = e.getMessage();
                    }
                } else if (c instanceof EndRun end) {
                    try {
                        if (end.run().id >= 0) {
                            dao.endRun(end.run().id, end.reason(), end.score(), end.floor(), end.level(), end.at());
                        }
                    } catch (SQLException e) {
                        lastError = e.getMessage();
                    }
                } else if (c instanceof Stop) {
                    keepRunning = false;
                }
            }
            flushEvents(events);
            return keepRunning;
        }

        private void flushEvents(List<HistoryDao.EventRow> events) {
            if (events.isEmpty()) {
                return;
            }
            try {
                dao.insertEvents(events);
            } catch (SQLException e) {
                lastError = e.getMessage();
            }
            events.clear();
        }

        private Long runId(Run run) {
            return run == null || run.id < 0 ? null : run.id;
        }
    }
}
