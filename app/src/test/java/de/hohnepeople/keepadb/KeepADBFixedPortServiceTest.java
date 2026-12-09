package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowConnectivityManager;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNetwork;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * #1069 review: the watcher's real paths. With Keep-Alive off, the service runs only for the fixed
 * port; Wifi-ADB switched off in Android's settings (seen by the content observer) and a lost
 * Wi-Fi (seen by the network callback) must each close the port, and the service must not stop
 * before that teardown settled.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBFixedPortServiceTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = ApplicationProvider.getApplicationContext();
    private KeepADBFakeSettingsGateway gateway;
    private KeepADBFixedPortTest.FakeEngine engine;
    private final List<Runnable> queued = new ArrayList<>();

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
        gateway = new KeepADBFakeSettingsGateway(true);
        KeepADB.setGatewayForTesting(gateway);
        engine = new KeepADBFixedPortTest.FakeEngine();
        // Queued, not run inline: the teardown must still be pending while the observer goes on.
        KeepADBFixedPort.setForTesting(engine, queued::add);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBOpenNetwork.setProbeForTesting(KeepADBFixedPortTest.PROTECTED);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 3);
        KeepADBPreferences.setFixedPortEnabled(context, true);
        KeepADBPreferences.setFixedPortPaired(context, true);
        KeepADBPreferences.setFixedPortConfirmations(context, true, true);
        // The port is open (an earlier activation), Keep-Alive is off.
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertTrue(KeepADBService.shouldRun(context));
    }

    @After
    public void tearDown() {
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBOpenNetwork.setProbeForTesting(null);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        KeepADB.resetForTesting();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private void drain() {
        while (!queued.isEmpty()) queued.remove(0).run();
    }

    @Test
    public void wifiAdbOffInAndroidSettings_tearsDownBeforeTheServiceStops() {
        ServiceController<KeepADBService> controller = Robolectric.buildService(KeepADBService.class);
        try {
            controller.create();
            controller.get().onStartCommand(new Intent(context, KeepADBService.class), 0, 1);
            ShadowLooper.idleMainLooper();

            gateway.write(context, false); // Android's own switch, not a KeepADB toggle
            controller.get().getAdbContentObserverForTesting().onChange(false, null);

            assertEquals("the teardown is queued", 1, queued.size());
            assertTrue("the watcher stays while the teardown is pending",
                    KeepADBService.shouldRun(context));
            assertTrue(KeepADBFixedPort.needsWatch(context));
            drain();
            assertEquals(Collections.singletonList("teardown:5555"), engine.calls);
            assertFalse(KeepADBFixedPort.portMayBeOpen(context));
            assertFalse("then the watcher may go", KeepADBService.shouldRun(context));
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void lostWifi_inTheNetworkCallback_tearsDown() {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        ShadowConnectivityManager shadow = shadowOf(cm);
        Set<ConnectivityManager.NetworkCallback> before =
                new HashSet<>(shadow.getNetworkCallbacks());
        ServiceController<KeepADBService> controller = Robolectric.buildService(KeepADBService.class);
        try {
            controller.create();
            controller.get().onStartCommand(new Intent(context, KeepADBService.class), 0, 1);
            ShadowLooper.idleMainLooper();
            drain();
            engine.calls.clear();

            Network wifi = ShadowNetwork.newInstance(7);
            for (ConnectivityManager.NetworkCallback callback : shadow.getNetworkCallbacks()) {
                if (!before.contains(callback)) callback.onLost(wifi);
            }
            drain();

            assertEquals(Collections.singletonList("teardown:5555"), engine.calls);
            assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void packageReplacedWithKeepAliveOff_restartsWatcherWhenFixedPortIsActive() {
        shadowOf((Application) context).clearStartedServices();
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertTrue(KeepADBFixedPort.needsWatch(context));

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));

        Intent started = shadowOf((Application) context).getNextStartedService();
        assertTrue("MY_PACKAGE_REPLACED must restart KeepADBService for an active fixed port (#1153)",
                started != null && KeepADBService.class.getName().equals(
                        started.getComponent().getClassName()));
    }

    @Test
    public void bootCompletedAfterReboot_doesNotRestartWatcherWhenKeepAliveOff() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_BOOT, 3).commit();
        shadowOf((Application) context).clearStartedServices();
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 4);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertEquals("After a reboot the fixed port is closed and Keep-Alive is off",
                null, shadowOf((Application) context).getNextStartedService());
    }

    @Test
    public void onStartCommandWhenShouldNotRun_leavesForegroundRunningFalse() {
        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        assertFalse(KeepADBService.shouldRun(context));
        KeepADBService.setForegroundRunningForTests(false);

        ServiceController<KeepADBService> controller = Robolectric.buildService(KeepADBService.class);
        try {
            controller.create();
            controller.get().onStartCommand(new Intent(context, KeepADBService.class), 0, 1);

            assertFalse("Self-stopping on !shouldRun must never leave foregroundRunning true (#1154)",
                    KeepADBService.isForegroundRunning());
        } finally {
            controller.destroy();
        }
    }
}
