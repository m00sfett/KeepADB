package de.hohnepeople.keepadb;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * #1186: a total deadline per webhook request. {@link KeepADBHttpTransport}'s connect and read
 * timeouts apply per connect and per read, so a server trickling one byte at a time held the single
 * register executor indefinitely. The deadline disconnects the connection, which ends a blocked
 * read with an {@link java.io.IOException}. It lives here so the transport adapter stays a
 * stateless adapter (#700).
 *
 * <p>shortcut: a DNS lookup blocked inside the platform resolver is not interruptible by
 * {@code disconnect()}; bounding that too would need a resolver of our own. Upgrade if stalled
 * lookups show up in diagnostics.
 */
final class KeepADBHttpDeadline {
    static final int TIMEOUT_MS = 2_000;

    /** The connect plus one read, the per-request bound the callers already plan with. */
    static final long TOTAL_MS = 2L * TIMEOUT_MS;

    private static final ScheduledExecutorService WATCHDOG =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "KeepADBHttpDeadline");
                thread.setDaemon(true);
                return thread;
            });

    /** Cancels the deadline once the request is over; never throws. */
    interface Armed extends AutoCloseable {
        /**
         * Settles the race between the response and the deadline, once: true if the deadline won
         * (the watchdog disconnected, or the total time passed even if the watchdog ran late).
         * After this the watchdog no longer disconnects. A disconnect after the status line can
         * still leave a 2xx code readable, so the caller must not count such a request as done.
         */
        boolean fired();

        @Override
        void close();
    }

    private static final int RUNNING = 0;
    private static final int DONE = 1;
    private static final int EXPIRED = 2;

    private KeepADBHttpDeadline() {}

    /** {@code disconnect} is the request's own {@code disconnect()}; no connection is opened here. */
    static Armed arm(Runnable disconnect) {
        return arm(disconnect, TOTAL_MS);
    }

    static Armed arm(Runnable disconnect, long totalMs) {
        // RUNNING -> DONE (request finished first) or RUNNING -> EXPIRED (deadline first); the
        // single transition makes the watchdog the only one that disconnects on expiry. The
        // request thread's own final disconnect() may overlap it; a disconnect from another thread
        // is the platform's way to abort a blocked request, and a second call does nothing more.
        AtomicInteger state = new AtomicInteger(RUNNING);
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(totalMs);
        ScheduledFuture<?> deadline = WATCHDOG.schedule(() -> {
            if (state.compareAndSet(RUNNING, EXPIRED)) disconnect.run();
        }, totalMs, TimeUnit.MILLISECONDS);
        return new Armed() {
            @Override
            public boolean fired() {
                boolean late = System.nanoTime() - deadlineNanos >= 0;
                state.compareAndSet(RUNNING, late ? EXPIRED : DONE);
                return state.get() == EXPIRED;
            }

            @Override
            public void close() {
                state.compareAndSet(RUNNING, DONE);
                deadline.cancel(false);
            }
        };
    }
}
