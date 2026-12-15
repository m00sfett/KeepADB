package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

/**
 * #1186: the response and the deadline settle their race once, with one owner of disconnect.
 * Margins are seconds, not milliseconds, so a slow runner only makes the tests slower.
 */
public class KeepADBHttpDeadlineTest {

    @Test
    public void aRequestThatFinishesFirstIsNeverDisconnected() throws InterruptedException {
        AtomicInteger disconnects = new AtomicInteger();
        KeepADBHttpDeadline.Armed deadline = KeepADBHttpDeadline.arm(disconnects::incrementAndGet, 1_000);

        assertFalse(deadline.fired());
        Thread.sleep(1_500);

        assertFalse("settled as done, it stays done", deadline.fired());
        assertEquals(0, disconnects.get());
        deadline.close();
    }

    @Test
    public void aResponseAfterTheTotalTimeCountsAsExpiredEvenIfTheWatchdogIsLate()
            throws InterruptedException {
        AtomicInteger disconnects = new AtomicInteger();
        // A deadline that blocks the single watchdog thread, so the next one cannot run on time.
        KeepADBHttpDeadline.Armed blocker = KeepADBHttpDeadline.arm(() -> sleep(3_000), 0);
        KeepADBHttpDeadline.Armed deadline = KeepADBHttpDeadline.arm(disconnects::incrementAndGet, 50);
        Thread.sleep(200);

        assertTrue(deadline.fired());
        Thread.sleep(3_200);
        assertEquals("the late watchdog leaves it to the caller", 0, disconnects.get());
        deadline.close();
        blocker.close();
    }

    @Test
    public void theWatchdogDisconnectsAStalledRequestOnce() throws InterruptedException {
        AtomicInteger disconnects = new AtomicInteger();
        KeepADBHttpDeadline.Armed deadline = KeepADBHttpDeadline.arm(disconnects::incrementAndGet, 20);
        for (int i = 0; i < 100 && disconnects.get() == 0; i++) Thread.sleep(50);

        assertEquals(1, disconnects.get());
        assertTrue(deadline.fired());
        deadline.close();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
