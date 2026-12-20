package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/**
 * Framework-free tests for #496's automatic-enable backoff, mirroring {@link
 * KeepADBToggleStateTest}'s style: every transition of the policy ("exactly one controlled
 * automatic attempt per unchanged-state cycle, then wait for an explicit trigger or the fallback
 * interval") is exercised here with plain JUnit and no Android side effects at all. The
 * Android-facing wiring (call-site gating, applyNow() bookkeeping, the reset triggers) is covered
 * separately by {@link KeepADBRecoveryBackoffSchedulingTest} and
 * {@link KeepADBServiceLifecycleRobolectricTest}.
 */
public class KeepADBRecoveryBackoffTest {

    private KeepADBRecoveryBackoff backoff;

    @Before
    public void setUp() {
        backoff = new KeepADBRecoveryBackoff();
    }

    @Test
    public void freshInstanceIsNeverBlocked() {
        assertFalse(backoff.isBlocked(0));
        assertFalse(backoff.isBlocked(Long.MAX_VALUE));
        assertEquals(0, backoff.attemptsInCycleForTesting());
    }

    @Test
    public void theFirstAttemptBlocksImmediatelyForTheFirstRetryDelay() {
        backoff.recordAttempt(100_000, null);

        assertEquals(1, backoff.attemptsInCycleForTesting());
        assertTrue("a single mismatch must already block further attempts",
                backoff.isBlocked(100_000));
        assertTrue(backoff.isBlocked(
                100_000 + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS - 1));
    }

    @Test
    public void theBlockExpiresExactlyAtTheFirstRetryDelayBoundary() {
        backoff.recordAttempt(100_000, null);

        assertFalse("the first retry delay must open a fresh attempt once it has fully elapsed",
                backoff.isBlocked(100_000 + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS));
    }

    /**
     * #536 acceptance criterion: "schedule the next attempt after about 2 minutes; later attempts
     * no more than 5 minutes apart." The first retry after an unconfirmed attempt
     * is the short (~2 minute) delay; every attempt after that re-anchors at the longer, capped
     * 5-minute interval instead.
     */
    @Test
    public void aSecondAttemptBlocksForTheCappedRetryIntervalNotTheFirstDelay() {
        backoff.recordAttempt(100_000, null);
        long secondAttemptAt = 100_000 + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS;

        backoff.recordAttempt(secondAttemptAt, null);

        assertEquals(secondAttemptAt + KeepADBRecoveryBackoff.RETRY_INTERVAL_MS,
                backoff.blockedUntilElapsedMsForTesting());
        assertTrue(backoff.isBlocked(
                secondAttemptAt + KeepADBRecoveryBackoff.RETRY_INTERVAL_MS - 1));
        assertFalse(backoff.isBlocked(
                secondAttemptAt + KeepADBRecoveryBackoff.RETRY_INTERVAL_MS));
    }

    /** The cadence caps at {@link KeepADBRecoveryBackoff#RETRY_INTERVAL_MS}; it never grows past it. */
    @Test
    public void aThirdConsecutiveAttemptStaysAtTheSameCappedRetryInterval() {
        backoff.recordAttempt(100_000, null);
        long secondAttemptAt = 100_000 + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS;
        backoff.recordAttempt(secondAttemptAt, null);
        long thirdAttemptAt = secondAttemptAt + KeepADBRecoveryBackoff.RETRY_INTERVAL_MS;

        backoff.recordAttempt(thirdAttemptAt, null);

        assertEquals("the interval must not keep growing past the 5-minute cap",
                thirdAttemptAt + KeepADBRecoveryBackoff.RETRY_INTERVAL_MS,
                backoff.blockedUntilElapsedMsForTesting());
    }

    @Test
    public void confirmSuccessEndsTheCycle() {
        backoff.recordAttempt(100_000, null);
        assertTrue(backoff.isBlocked(100_000));

        backoff.confirmSuccess();

        assertFalse("a successful readback must end the cycle immediately",
                backoff.isBlocked(100_000));
        assertEquals(0, backoff.attemptsInCycleForTesting());
    }

    @Test
    public void resetReopensTheCycleAheadOfTheFallbackTimer() {
        backoff.recordAttempt(100_000, null);
        assertTrue(backoff.isBlocked(100_001));

        // An explicit trigger (network change, manual action, restart, observed success)
        // reopens the cycle immediately -- it must not have to wait for the fallback timer.
        backoff.reset();

        assertFalse(backoff.isBlocked(100_001));
        assertEquals(0, backoff.attemptsInCycleForTesting());
        assertEquals(0, backoff.blockedUntilElapsedMsForTesting());
    }

    @Test
    public void aFreshCycleAfterResetCanBlockAgainOnItsOwnAttempt() {
        backoff.recordAttempt(100_000, null);
        backoff.reset();

        backoff.recordAttempt(200_000, null);

        assertTrue("the reopened cycle must be able to block again on its own mismatch",
                backoff.isBlocked(200_000));
        assertFalse(backoff.isBlocked(200_000 + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS));
    }

    /**
     * #500's core regression: a momentary "on" observed while our own attempt is still awaiting
     * its verdict is exactly what an accepted-but-reverted write produces, and must not reopen
     * the cycle. Before the fix this reset ran on every such transition, which is why the device
     * test never saw a single blocked attempt.
     */
    @Test
    public void anObservedEnabledWhileAwaitingConfirmationDoesNotReopenTheCycle() {
        backoff.recordAttempt(100_000, null);
        assertTrue(backoff.isAwaitingConfirmation());

        backoff.noteObservedEnabled();

        assertTrue("the transient 'on' of our own reverted write must not clear the block",
                backoff.isBlocked(100_001));
        assertEquals(1, backoff.attemptsInCycleForTesting());
    }

    @Test
    public void anObservedEnabledOutsideAnAttemptReopensTheCycle() {
        backoff.recordAttempt(100_000, null);
        backoff.recordUnconfirmed();

        // Later: the user confirms Android's pairing dialog, so the value goes on by itself.
        backoff.noteObservedEnabled();

        assertFalse(backoff.isBlocked(100_001));
        assertEquals(0, backoff.attemptsInCycleForTesting());
    }

    @Test
    public void anUnconfirmedAttemptStaysBlockedUntilTheFirstRetryDelay() {
        backoff.recordAttempt(100_000, null);

        backoff.recordUnconfirmed();

        assertFalse("the verdict is in; nothing is awaiting confirmation any more",
                backoff.isAwaitingConfirmation());
        assertTrue("a reverted attempt must keep the block", backoff.isBlocked(100_001));
        assertFalse(backoff.isBlocked(
                100_000 + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS));
    }

    @Test
    public void resetClearsAPendingConfirmationToo() {
        backoff.recordAttempt(100_000, null);

        backoff.reset();

        assertFalse(backoff.isAwaitingConfirmation());
        assertFalse(backoff.isBlocked(100_001));
    }

    @Test
    public void confirmationWindowIsShorterThanTheDebounceLoopButLongerThanOneReadback() {
        assertTrue("the confirmation window must outlast the OS revert that follows an accepted "
                        + "write, i.e. at least a full debounce cycle",
                KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS > KeepADBToggleState.TOGGLE_COOLDOWN_MS);
        assertTrue("and must stay far below even the shorter of the two retry delays it is "
                        + "nested in",
                KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS
                        < KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS);
    }

    @Test
    public void maxAttemptsPerCycleIsExactlyOnePerTheIssue496Decision() {
        assertEquals("the repo owner's explicit decision on #496 is exactly one controlled "
                        + "automatic attempt per retry window before backing off again",
                1, KeepADBRecoveryBackoff.MAX_ATTEMPTS_PER_CYCLE);
    }

    /**
     * #536 acceptance criterion: "schedule the next attempt after about 2 minutes; later attempts
     * no more than 5 minutes apart."
     */
    @Test
    public void retryDelaysMatchTheIssue536AcceptanceCriterionAndAreFarLongerThanTheToggleCooldown() {
        assertEquals(2 * 60 * 1000L, KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS);
        assertEquals(5 * 60 * 1000L, KeepADBRecoveryBackoff.RETRY_INTERVAL_MS);
        assertTrue("the capped interval must be longer than the first retry's delay",
                KeepADBRecoveryBackoff.RETRY_INTERVAL_MS > KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS);
        assertTrue("even the shorter first retry delay must never be mistaken for the 1500ms "
                        + "debounce loop it replaces",
                KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS > KeepADBToggleState.TOGGLE_COOLDOWN_MS * 50);
    }

    @Test
    public void onlyAKnownDifferentAccessPointRestartsTheRetryWindow() {
        assertFalse(backoff.hasAttemptedBssid());
        assertFalse(backoff.recordAttempt(100, "aa:bb:cc:dd:ee:01"));
        assertTrue(backoff.hasAttemptedBssid());
        assertFalse(backoff.isDifferentAccessPoint(null));
        assertFalse(backoff.isDifferentAccessPoint("AA:BB:CC:DD:EE:01"));
        long retry = 100 + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS;
        assertFalse(backoff.recordAttempt(retry, "AA:BB:CC:DD:EE:01"));
        assertTrue(backoff.isBlocked(retry + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS));
        long roam = retry + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS + 1;
        assertTrue(backoff.recordAttempt(roam, "aa:bb:cc:dd:ee:02"));
        assertTrue(backoff.isBlocked(roam + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS - 1));
        assertFalse(backoff.isBlocked(roam + KeepADBRecoveryBackoff.FIRST_RETRY_DELAY_MS));
    }
}
