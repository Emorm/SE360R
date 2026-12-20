package drpg.game;

import drpg.db.SaveGameDao;
import drpg.history.EventType;
import drpg.model.SaveGame;

import javax.swing.SwingUtilities;
import java.sql.SQLException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Periodically saves the running game to the database on a background thread. */
public class AutoSaver {

    private final GameSession session;
    private final SaveGameDao dao;
    private final long periodSeconds;
    private final Consumer<String> status;
    private ScheduledExecutorService executor;

    /** @param status receives a short message on the EDT after each autosave */
    public AutoSaver(GameSession session, SaveGameDao dao, long periodSeconds, Consumer<String> status) {
        this.session = session;
        this.dao = dao;
        this.periodSeconds = periodSeconds;
        this.status = status;
    }

    public synchronized void start() {
        if (executor != null) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(Threads.daemon("autosave"));
        executor.scheduleAtFixedRate(this::saveNow, periodSeconds, periodSeconds, TimeUnit.SECONDS);
    }

    void saveNow() {
        if (session.isGameOver() || session.inCombat()) {
            return;
        }
        SaveGame snapshot = session.snapshot();
        try {
            dao.save(snapshot);
            session.recordEvent(EventType.AUTOSAVED, "", "Autosaved", false);
            SwingUtilities.invokeLater(() -> status.accept("[Autosaved]"));
        } catch (SQLException e) {
            SwingUtilities.invokeLater(() -> status.accept("[Autosave failed: " + e.getMessage() + "]"));
        }
    }

    public synchronized void stop() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }
}
