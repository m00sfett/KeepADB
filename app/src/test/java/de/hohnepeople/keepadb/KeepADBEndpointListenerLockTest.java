package de.hohnepeople.keepadb;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.robolectric.Shadows.shadowOf;

/**
 * A recovery pulse holds the {@link KeepADB} monitor and then asks for the coordinator's. A screen
 * that redraws inside the coordinator's callback asks for them the other way round: a deadlock.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBEndpointListenerLockTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private final KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADB.resetForTesting();
        KeepADB.setGatewayForTesting(gateway);
    }

    @After
    public void tearDown() {
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADB.resetForTesting();
    }

    @Test
    public void homeDoesNotTakeTheToggleLockInsideTheEndpointCallback() throws Exception {
        Robolectric.buildActivity(MainActivity.class).setup();
        assertReturnsWhileTheToggleLockIsHeld(() -> {
            KeepADBEndpointCoordinator.seedEndpointForTesting("192.0.2.10", 40123, 1L);
            KeepADBEndpointCoordinator.refresh(context);
            KeepADBEndpointCoordinator.invalidateEndpoint(context);
        });
    }

    private static void assertReturnsWhileTheToggleLockIsHeld(Runnable onMain) throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch returned = new CountDownLatch(1);
        boolean[] inTime = new boolean[1];
        Thread pulse = new Thread(() -> {
            synchronized (KeepADB.class) {
                held.countDown();
                try {
                    inTime[0] = returned.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        pulse.start();
        assertTrue(held.await(3, TimeUnit.SECONDS));
        onMain.run();
        returned.countDown();
        pulse.join();
        assertTrue("the callback waited for the KeepADB monitor under the coordinator's", inTime[0]);
    }
}
