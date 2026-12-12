package drpg.game;

import java.util.concurrent.ThreadFactory;

/** Helpers for creating named background threads. */
public final class Threads {

    private Threads() {
    }

    /** A thread factory for daemon threads, so they never keep the program alive after the window closes. */
    public static ThreadFactory daemon(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }
}
