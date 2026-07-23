package net.closecommand;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import net.minecraft.client.MinecraftClient;

/**
 * Owns the single pending close. Scheduling a new one cleanly replaces any
 * existing one, so timers can never stack. A {@code cancel}/{@code status} pair
 * lets the player inspect and abort the pending close.
 */
public final class CloseScheduler {

    private CloseScheduler() {}

    /** Snapshot of a pending close, returned by {@link #status()}. */
    public static final class Status {
        public final long remainingMs;
        public final boolean safe;

        Status(long remainingMs, boolean safe) {
            this.remainingMs = remainingMs;
            this.safe = safe;
        }
    }

    private static final ScheduledExecutorService EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "close-command-timer");
                t.setDaemon(true);
                return t;
            });

    // All mutable state below is guarded by CloseScheduler.class.
    private static ScheduledFuture<?> active;
    private static long targetEpochMs;
    private static boolean activeSafe;

    /**
     * Schedule a close after {@code delayMs}, replacing any pending close.
     *
     * @return the milliseconds that were left on the close this one replaced,
     *         or {@code -1} if nothing was pending.
     */
    public static synchronized long schedule(long delayMs, boolean safe) {
        long replacedRemaining = clearActive();

        targetEpochMs = System.currentTimeMillis() + Math.max(0, delayMs);
        activeSafe = safe;
        active = EXECUTOR.schedule(() -> fire(safe), Math.max(0, delayMs), TimeUnit.MILLISECONDS);

        return replacedRemaining;
    }

    /**
     * Cancel the pending close, if any.
     *
     * @return the milliseconds that were left, or {@code -1} if nothing was pending.
     */
    public static synchronized long cancel() {
        return clearActive();
    }

    /** @return the pending close, or {@code null} if nothing is scheduled. */
    public static synchronized Status status() {
        if (active == null) {
            return null;
        }
        long remaining = Math.max(0, targetEpochMs - System.currentTimeMillis());
        return new Status(remaining, activeSafe);
    }

    /** Cancel + forget the active future. Returns remaining ms, or -1 if none. */
    private static synchronized long clearActive() {
        if (active == null) {
            return -1;
        }
        long remaining = Math.max(0, targetEpochMs - System.currentTimeMillis());
        active.cancel(false);
        active = null;
        return remaining;
    }

    private static synchronized void fireDone() {
        // The task is running now, so it can't be cancelled; just forget it.
        active = null;
    }

    private static void fire(boolean safe) {
        fireDone();
        if (safe) {
            MinecraftClient client = MinecraftClient.getInstance();
            client.execute(client::scheduleStop);
        } else {
            // Immediate hard kill of the JVM: no shutdown hooks, no saving.
            Runtime.getRuntime().halt(0);
        }
    }
}
