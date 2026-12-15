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
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.shadows.ShadowNetworkCapabilities;

/**
 * #1192: on Android 17 the system stops and restarts the Wifi-ADB listener with Wi-Fi while the
 * setting stays on. Without Keep-Alive the Wi-Fi transitions seen by {@link KeepADBNetwork}'s own
 * callback must clear the old endpoint and start a new search that closing a tile cannot cancel
 * and that never pulses. The events go through the real tracker callback and the main looper;
 * Robolectric has no API 37 runtime, so the Android 17 check is switched on through its override.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBWifiTransitionRobolectricTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private final Network wifiNetwork = ShadowNetwork.newInstance(100);
    private KeepADBFakeNsdProbe nsdProbe;
    private KeepADBEndpoint endpoint;

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBPreferences.setLastDesiredOn(context, true);
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        nsdProbe = new KeepADBFakeNsdProbe();
        endpoint = new KeepADBEndpoint(context, nsdProbe, new KeepADBFakeScheduler());
        KeepADBEndpointCoordinator.setEndpointForTesting(endpoint);
        // Make the tracker authoritative with no Wi-Fi yet, so nothing falls back to WifiInfo.
        callback().onLost(ShadowNetwork.newInstance(99));
        ShadowLooper.idleMainLooper();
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
        wifiUp();
        showEndpoint();

        wifiDown();

        assertFalse(KeepADBEndpointCoordinator.snapshot().hasEndpoint());
        assertNull("the old endpoint must not stay in the notification", notification());
    }

    @Test
    public void returningWifiSearchesWithoutPulseEvenWhenTheServiceLookedFirst() {
        wifiUp();
        showEndpoint();
        wifiDown();
        int before = nsdProbe.discoverServicesCallCount;

        // The service's onAvailable() refreshes before the tracker knows the new network: skipped.
        KeepADBEndpointCoordinator.refresh(context);
        assertEquals(before, nsdProbe.discoverServicesCallCount);

        wifiUp();

        assertEquals("the tracker's own transition starts the search", before + 1,
                nsdProbe.discoverServicesCallCount);
        assertFalse("no recovery pulse without Keep-Alive on Android 17",
                endpoint.isRecoveryPulseEnabledForTesting());

        // Opening Home promotes it to a global search: still no pulse.
        KeepADBEndpointCoordinator.refresh(context);
        assertFalse(endpoint.isRecoveryPulseEnabledForTesting());
    }

    @Test
    public void aTileCannotCancelTheSearchAfterAReturn() {
        wifiUp();
        showEndpoint();
        wifiDown();
        Object tile = new Object();
        // The tile binds after the tracker saw Wi-Fi but before the posted transition runs.
        deliverWifiUp();
        KeepADBEndpointCoordinator.refreshForTile(context, tile);
        int before = nsdProbe.discoverServicesCallCount;
        ShadowLooper.idleMainLooper();
        KeepADBEndpointCoordinator.cancelTileDiscovery(tile);

        assertTrue("the running search is adopted, not cancelled",
                KeepADBEndpointCoordinator.hasActiveDiscoveryAttemptForTesting());
        assertEquals("and not restarted", before, nsdProbe.discoverServicesCallCount);
    }

    @Test
    public void theFirstSnapshotDoesNotAdoptATileSearch() {
        Object tile = new Object();
        deliverWifiUp();
        KeepADBEndpointCoordinator.refreshForTile(context, tile);

        // No loss was seen: the first "connected" is the start state, not a return.
        ShadowLooper.idleMainLooper();
        KeepADBEndpointCoordinator.cancelTileDiscovery(tile);

        assertFalse(KeepADBEndpointCoordinator.hasActiveDiscoveryAttemptForTesting());
    }

    @Test
    public void returningWifiKeepsAKnownEndpoint() {
        KeepADBEndpointCoordinator.seedEndpointForTesting("10.0.2.16", 38069, 1L);

        wifiUp();

        assertEquals(0, nsdProbe.discoverServicesCallCount);
        assertTrue(KeepADBEndpointCoordinator.snapshot().hasEndpoint());
    }

    @Test
    public void belowAndroid17TheTransitionChangesNothing() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = false;
        wifiUp();
        KeepADBEndpointCoordinator.seedEndpointForTesting("10.0.2.16", 34211, 1L);

        wifiDown();

        assertTrue(KeepADBEndpointCoordinator.snapshot().hasEndpoint());
    }

    @Test
    public void belowAndroid17AGlobalSearchStillArmsThePulseWithoutKeepAlive() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = false;
        wifiUp();

        KeepADBEndpointCoordinator.refresh(context);

        assertEquals(1, nsdProbe.discoverServicesCallCount);
        assertTrue(endpoint.isRecoveryPulseEnabledForTesting());
    }

    private ConnectivityManager.NetworkCallback callback() {
        return KeepADBNetwork.get(context).wifiCallbackForTesting();
    }

    private void wifiUp() {
        deliverWifiUp();
        ShadowLooper.idleMainLooper();
    }

    /** The tracker records the network; its transition is posted, not yet run. */
    private void deliverWifiUp() {
        NetworkCapabilities capabilities = ShadowNetworkCapabilities.newInstance();
        shadowOf(capabilities).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        callback().onCapabilitiesChanged(wifiNetwork, capabilities);
    }

    private void wifiDown() {
        callback().onLost(wifiNetwork);
        ShadowLooper.idleMainLooper();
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
