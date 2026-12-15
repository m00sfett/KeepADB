package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * #1186: a screen pausing after another took a listener slot (endpoint, timer, Force mode) keeps
 * the newer listener, and the last screen to pause releases the slot.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBEndpointListenerOwnershipTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @After
    public void tearDown() {
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
    }

    @Test
    public void clearingAnOldListenerKeepsItsReplacementAndTheLastClearReleasesTheSlot() {
        Counting a = new Counting();
        Counting b = new Counting();
        KeepADBEndpointCoordinator.setEndpointListener(a);
        KeepADBEndpointCoordinator.setEndpointListener(b);
        int aBefore = a.unavailable;
        int bBefore = b.unavailable;

        KeepADBEndpointCoordinator.clearEndpointListener(a);
        KeepADBEndpointCoordinator.invalidateEndpoint(context);
        assertEquals(aBefore, a.unavailable);
        assertEquals("the replacement still hears about the lost endpoint", bBefore + 1, b.unavailable);

        KeepADBEndpointCoordinator.clearEndpointListener(b);
        KeepADBEndpointCoordinator.invalidateEndpoint(context);
        assertEquals("released: nothing reaches the paused screen", bBefore + 1, b.unavailable);
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void timerAndForceModeClearOnlyTheirOwnListener() {
        Runnable a = () -> {};
        Runnable b = () -> {};
        KeepADBTimer.setStateListener(a);
        KeepADBTimer.setStateListener(b);
        KeepADBForceMode.setStateListener(a);
        KeepADBForceMode.setStateListener(b);

        KeepADBTimer.clearStateListener(a);
        KeepADBForceMode.clearStateListener(a);
        assertTrue(KeepADBTimer.hasStateListenerForTesting());
        assertTrue(KeepADBForceMode.hasStateListenerForTesting());

        KeepADBTimer.clearStateListener(b);
        KeepADBForceMode.clearStateListener(b);
        assertFalse(KeepADBTimer.hasStateListenerForTesting());
        assertFalse(KeepADBForceMode.hasStateListenerForTesting());
    }

    private static final class Counting implements KeepADBEndpointCoordinator.EndpointListener {
        int unavailable;

        @Override
        public void onEndpoint(String host, int port) {}

        @Override
        public void onUnavailable() {
            unavailable++;
        }
    }
}
