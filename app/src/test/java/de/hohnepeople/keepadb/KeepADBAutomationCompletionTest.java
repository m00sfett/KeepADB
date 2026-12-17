package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #1218: {@code ok} means "accepted", not "done". An ON right after an OFF waits in the
 * re-enable gap, so its reply says {@code ok} with {@code wifi_adb=false}; STATUS reports the
 * outcome, including a newer OFF that cancels the waiting ON and a guard that rejects it later.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBAutomationCompletionTest {
    private Context context;
    private KeepADBFakeScheduler scheduler;
    private KeepADBFakeSettingsGateway gateway;
    private boolean networkAllowed = true;
    private String token;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        org.robolectric.Shadows.shadowOf((android.app.Application) context)
                .grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        KeepADB.resetForTesting();
        scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(100_000);
        gateway = new KeepADBFakeSettingsGateway(true);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.setSurfaceRefresherForTesting(new KeepADBFakeSurfaceRefresher());
        KeepADBAutomation.setActionsForTesting(new RealToggle());
        KeepADBAutomation.resetFloodStateForTesting();
        KeepADBAutomation.enable(context);
        token = KeepADBPreferences.getAutomationToken(context);
    }

    @After
    public void tearDown() {
        KeepADBAutomation.setActionsForTesting(null);
        KeepADBAutomation.resetFloodStateForTesting();
        KeepADB.resetForTesting();
    }

    @Test
    public void anOnRightAfterAnOffIsAcceptedBeforeItIsDone() {
        assertOk(request(KeepADBAutomation.ACTION_WIFI_ADB_OFF), false);

        KeepADBAutomation.Response on = request(KeepADBAutomation.ACTION_WIFI_ADB_ON);
        assertOk(on, false); // accepted, still waiting in the re-enable gap
        assertTrue(KeepADB.isManualEnablePending());

        scheduler.advanceBy(KeepADB.MANUAL_REENABLE_GAP_MS);
        assertOk(request(KeepADBAutomation.ACTION_STATUS), true);
    }

    @Test
    public void aNewerOffCancelsTheWaitingOn() {
        request(KeepADBAutomation.ACTION_WIFI_ADB_OFF);
        assertOk(request(KeepADBAutomation.ACTION_WIFI_ADB_ON), false);
        assertOk(request(KeepADBAutomation.ACTION_WIFI_ADB_OFF), false);
        assertFalse("the off dropped the waiting on", KeepADB.isManualEnablePending());

        scheduler.advanceBy(KeepADB.MANUAL_REENABLE_GAP_MS);
        assertFalse(gateway.isEnabled(context));
        assertOk(request(KeepADBAutomation.ACTION_STATUS), false);
    }

    @Test
    public void aWaitingOnThatFailsLaterShowsOnlyInStatus() {
        request(KeepADBAutomation.ACTION_WIFI_ADB_OFF);
        assertOk(request(KeepADBAutomation.ACTION_WIFI_ADB_ON), false);

        networkAllowed = false; // the network changes during the gap; the guard re-checks it
        scheduler.advanceBy(KeepADB.MANUAL_REENABLE_GAP_MS);
        assertFalse(gateway.isEnabled(context));
        assertOk(request(KeepADBAutomation.ACTION_STATUS), false);
    }

    private KeepADBAutomation.Response request(String action) {
        return KeepADBAutomation.process(context, action, token);
    }

    private static void assertOk(KeepADBAutomation.Response response, boolean wifiAdb) {
        assertEquals(KeepADBAutomation.Result.OK, response.result);
        assertEquals("wifi_adb", wifiAdb, response.wifiAdb);
    }

    /** The real toggle path; only the network check and the surfaces are test seams. */
    private final class RealToggle implements KeepADBAutomation.Actions {
        @Override
        public boolean networkAllowsEnable(Context app) {
            return networkAllowed;
        }

        @Override
        public KeepADB.ToggleResult setWifiAdb(Context app, boolean on, KeepADB.EnableGuard guard) {
            return KeepADB.setEnabled(app, on, KeepADB.SOURCE_AUTOMATION, guard);
        }

        @Override
        public boolean isWifiAdbOn(Context app) {
            return gateway.isEnabled(app);
        }

        @Override
        public boolean isEnablePending() {
            return KeepADB.isManualEnablePending();
        }

        @Override
        public void setKeepAlive(Context app, boolean on) {
            KeepADBPreferences.setKeepAliveEnabled(app, on);
        }

        @Override
        public KeepADBEndpointCoordinator.Snapshot endpoint() {
            return null;
        }

        @Override
        public void refreshSurfaces(Context app) {
        }
    }
}
