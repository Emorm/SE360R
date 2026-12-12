package drpg.game;

import javax.swing.SwingUtilities;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Background thread that moves the roaming enemies at a fixed rate. The game state is changed on
 * this thread (under the session lock), but every UI update is handed to the Event Dispatch Thread.
 */
public class EnemyMover {

    public static final long TICK_MILLIS = 900;

    private final GameSession session;
    private final Runnable onTick;
    private final Consumer<Encounter> onEncounter;
    private ScheduledExecutorService executor;

    /**
     * @param onTick      called on the EDT after every move (repaint the map)
     * @param onEncounter called on the EDT when an enemy reaches the player
     */
    public EnemyMover(GameSession session, Runnable onTick, Consumer<Encounter> onEncounter) {
        this.session = session;
        this.onTick = onTick;
        this.onEncounter = onEncounter;
    }

    public synchronized void start() {
        if (executor != null) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(Threads.daemon("enemy-mover"));
        executor.scheduleAtFixedRate(this::tick, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS);
    }

    private void tick() {
        try {
            Encounter encounter = session.tickEnemies();
            SwingUtilities.invokeLater(() -> {
                onTick.run();
                if (encounter != null) {
                    onEncounter.accept(encounter);
                }
            });
        } catch (RuntimeException e) {
            // an exception would silently cancel the scheduled task, so log it and keep going
            e.printStackTrace();
        }
    }

    public synchronized void stop() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }
}
