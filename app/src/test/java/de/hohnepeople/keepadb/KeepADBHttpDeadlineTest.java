package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

/** #1186: the response and the deadline settle their race once, with one owner of disconnect. */
public class KeepADBHttpDeadlineTest {

    @Test
    public void aRequestThatFinishesFirstIsNeverDisconnected() throws InterruptedException {
        AtomicInteger disconnects = new AtomicInteger();
        KeepADBHttpDeadline.Armed deadline = KeepADBHttpDeadline.arm(disconnects::incrementAndGet, 100);

        assertFalse(deadline.fired());
        Thread.sleep(300);

        assertFalse("settled as done, it stays done", deadline.fired());
        assertEquals(0, disconnects.get());
        deadline.close();
    }

    @Test
    public void aResponseAfterTheTotalTimeCountsAsExpiredEvenIfTheWatchdogIsLate()
            throws InterruptedException {
        AtomicInteger disconnects = new AtomicInteger();
        // The watchdog is busy with a deadline that blocks it, so this one cannot run on time.
        KeepADBHttpDeadline.Armed blocker = KeepADBHttpDeadline.arm(() -> sleep(500), 0);
        KeepADBHttpDeadline.Armed deadline = KeepADBHttpDeadline.arm(disconnects::incrementAndGet, 50);
        Thread.sleep(150);

        assertTrue(deadline.fired());
        Thread.sleep(500);
        assertEquals("the late watchdog leaves it to the caller", 0, disconnects.get());
        deadline.close();
        blocker.close();
    }

    @Test
    public void theWatchdogDisconnectsAStalledRequestOnce() throws InterruptedException {
        AtomicInteger disconnects = new AtomicInteger();
        KeepADBHttpDeadline.Armed deadline = KeepADBHttpDeadline.arm(disconnects::incrementAndGet, 20);
        Thread.sleep(200);

        assertTrue(deadline.fired());
        assertEquals(1, disconnects.get());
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
