package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.NotificationManager;
import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #1192: on Android 17 the system stops and restarts the Wifi-ADB listener with Wi-Fi while the
 * setting stays on. Without Keep-Alive the Wi-Fi transition alone must clear the old endpoint and
 * start a new search that closing a tile cannot cancel. Robolectric has no API 37 runtime, so the
 * Android 17 behaviour is switched on through the test override.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBWifiTransitionRobolectricTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private boolean wifi;
    private KeepADBFakeNsdProbe nsdProbe;

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBPreferences.setLastDesiredOn(context, true);
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> wifi);
        nsdProbe = new KeepADBFakeNsdProbe();
        KeepADBEndpointCoordinator.setEndpointForTesting(
                new KeepADBEndpoint(context, nsdProbe, new KeepADBFakeScheduler()));
    }

    @After
    public void tearDown() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        KeepADBEndpointCoordinator.resetForTesting();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
    }

    @Test
    public void lostWifiClearsTheEndpointAndItsNotification() {
        showEndpoint();
        wifi = false;

        KeepADBEndpointCoordinator.onWifiTransition(context, false);

        assertFalse(KeepADBEndpointCoordinator.snapshot().hasEndpoint());
        assertNull("the old endpoint must not stay in the notification", notification());
    }

    @Test
    public void lostWifiClearsTheNotificationEvenIfWifiIsAlreadyBack() {
        showEndpoint();
        wifi = true;

        KeepADBEndpointCoordinator.onWifiTransition(context, false);

        assertFalse(KeepADBEndpointCoordinator.snapshot().hasEndpoint());
        assertNull(notification());
        assertTrue("the refresh searches again at once", KeepADBEndpointCoordinator.hasActiveDiscoveryAttemptForTesting());
    }

    @Test
    public void returningWifiStartsADiscoveryATileCannotCancel() {
        wifi = true;
        Object tile = new Object();

        KeepADBEndpointCoordinator.onWifiTransition(context, true);
        assertEquals(1, nsdProbe.discoverServicesCallCount);

        KeepADBEndpointCoordinator.refreshForTile(context, tile);
        KeepADBEndpointCoordinator.cancelTileDiscovery(tile);

        assertTrue(KeepADBEndpointCoordinator.hasActiveDiscoveryAttemptForTesting());
        assertEquals("a tile must not restart the process-wide search", 1, nsdProbe.discoverServicesCallCount);
    }

    @Test
    public void returningWifiAdoptsARunningTileDiscovery() {
        wifi = true;
        Object tile = new Object();
        KeepADBEndpointCoordinator.refreshForTile(context, tile);
        assertEquals(1, nsdProbe.discoverServicesCallCount);

        KeepADBEndpointCoordinator.onWifiTransition(context, true);
        KeepADBEndpointCoordinator.cancelTileDiscovery(tile);

        assertEquals("the running search is kept, not restarted", 1, nsdProbe.discoverServicesCallCount);
        assertTrue(KeepADBEndpointCoordinator.hasActiveDiscoveryAttemptForTesting());
    }

    @Test
    public void returningWifiKeepsAKnownEndpoint() {
        KeepADBEndpointCoordinator.seedEndpointForTesting("10.0.2.16", 38069, 1L);
        wifi = true;

        KeepADBEndpointCoordinator.onWifiTransition(context, true);

        assertEquals(0, nsdProbe.discoverServicesCallCount);
        assertTrue(KeepADBEndpointCoordinator.snapshot().hasEndpoint());
    }

    @Test
    public void belowAndroid17TheTransitionChangesNothing() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = false;
        KeepADBEndpointCoordinator.seedEndpointForTesting("10.0.2.16", 34211, 1L);
        wifi = false;

        KeepADBEndpointCoordinator.onWifiTransition(context, false);

        assertTrue(KeepADBEndpointCoordinator.snapshot().hasEndpoint());
    }

    private void showEndpoint() {
        KeepADBEndpointCoordinator.seedEndpointForTesting("10.0.2.16", 34211, 1L);
        assertTrue(KeepADBNotification.prepareChannel(context));
        KeepADBNotification.renderEndpoint(context, "10.0.2.16", 34211);
        assertNotNull(notification());
    }

    private android.app.Notification notification() {
        return shadowOf(context.getSystemService(NotificationManager.class))
                .getNotification(KeepADBNotification.NOTIFICATION_ID);
    }
}
