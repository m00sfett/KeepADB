package de.hohnepeople.keepadb;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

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
    /** The connect plus one read, the per-request bound the callers already plan with. */
    static final long TOTAL_MS = 2L * KeepADBHttpTransport.TIMEOUT_MS;

    private static final ScheduledExecutorService WATCHDOG =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "KeepADBHttpDeadline");
                thread.setDaemon(true);
                return thread;
            });

    /** Cancels the deadline once the request is over; never throws. */
    interface Armed extends AutoCloseable {
        /**
         * Whether the deadline cut the request. A disconnect after the status line can still
         * leave a 2xx code readable, so the caller must not count such a request as done.
         */
        boolean fired();

        @Override
        void close();
    }

    private KeepADBHttpDeadline() {}

    /** {@code disconnect} is the request's own {@code disconnect()}; no connection is opened here. */
    static Armed arm(Runnable disconnect) {
        return arm(disconnect, TOTAL_MS);
    }

    static Armed arm(Runnable disconnect, long totalMs) {
        AtomicBoolean fired = new AtomicBoolean();
        ScheduledFuture<?> deadline = WATCHDOG.schedule(() -> {
            fired.set(true);
            disconnect.run();
        }, totalMs, TimeUnit.MILLISECONDS);
        return new Armed() {
            @Override
            public boolean fired() {
                return fired.get();
            }

            @Override
            public void close() {
                deadline.cancel(false);
            }
        };
    }
}
