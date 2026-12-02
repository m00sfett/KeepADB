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
import android.content.SharedPreferences;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * #1069 Phase 2a: the fixed-port coordinator. Confirmation gating, the activation policy, every
 * teardown trigger, the state rules ("may be open" cleared only by TEARDOWN_OK or a reboot), no
 * automatic activation after a reboot, and that neither the confirmations nor any other fixed-port
 * key travels in the settings backup.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBFixedPortTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = ApplicationProvider.getApplicationContext();
    private SharedPreferences prefs;
    private KeepADBFakeSettingsGateway gateway;
    private FakeEngine engine;

    /** Answers with queued results and records every call; runs synchronously. */
    static final class FakeEngine implements KeepADBFixedPort.Engine {
        final Deque<FixedPortResult> activations = new ArrayDeque<>();
        final Deque<FixedPortResult> teardowns = new ArrayDeque<>();
        final List<String> calls = new ArrayList<>();
        boolean keyDeleted;

        @Override
        public FixedPortResult activate(Context app, int port) {
            calls.add("activate:" + port);
            return activations.isEmpty() ? FixedPortResult.active(port) : activations.poll();
        }

        @Override
        public FixedPortResult teardown(Context app, int port) {
            calls.add("teardown:" + port);
            return teardowns.isEmpty() ? FixedPortResult.teardownOk(port) : teardowns.poll();
        }

        @Override
        public void deleteKey() {
            calls.add("deleteKey");
            keyDeleted = true;
        }
    }

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        prefs = context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        KeepADB.resetForTesting();
        gateway = new KeepADBFakeSettingsGateway(true);
        KeepADB.setGatewayForTesting(gateway);
        engine = new FakeEngine();
        KeepADBFixedPort.setForTesting(engine, Runnable::run);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBOpenNetwork.setProbeForTesting(new KeepADBOpenNetwork.Probe() {
            @Override
            public Integer securityTier(Context c) {
                return null;
            }

            @Override
            public boolean captivePortal(Context c) {
                return false;
            }
        });
        // "All Wi-Fi networks" needs no readable identity, which Robolectric cannot provide.
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 3);
    }

    @After
    public void tearDown() {
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBOpenNetwork.setProbeForTesting(null);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        KeepADB.resetForTesting();
        prefs.edit().clear().commit();
    }

    /** Enabled, paired and confirmed, including the separate "All Wi-Fi networks" answer. */
    private void setUpReady() {
        KeepADBPreferences.setFixedPortEnabled(context, true);
        KeepADBPreferences.setFixedPortPaired(context, true);
        KeepADBPreferences.setFixedPortConfirmations(context, true, true);
    }

    private void activate() {
        setUpReady();
        KeepADBFixedPort.requestActivation(context);
        assertTrue(KeepADBFixedPort.isActive(context));
        engine.calls.clear();
    }

    // ---- Confirmation gating and activation policy ------------------------------------------

    @Test
    public void offByDefault_nothingIsActivatedOrStored() {
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertFalse(KeepADBPreferences.isFixedPortEnabled(context));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        assertFalse(KeepADBService.shouldRun(context));
    }

    @Test
    public void withoutTheRiskConfirmation_noTcpipIsSent() {
        KeepADBPreferences.setFixedPortEnabled(context, true);
        KeepADBPreferences.setFixedPortPaired(context, true);
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }

    @Test
    public void withoutAPairedKey_noTcpipIsSent() {
        KeepADBPreferences.setFixedPortEnabled(context, true);
        KeepADBPreferences.setFixedPortConfirmations(context, true, true);
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
    }

    @Test
    public void allWifiNetworks_needsItsOwnConfirmation() {
        KeepADBPreferences.setFixedPortEnabled(context, true);
        KeepADBPreferences.setFixedPortPaired(context, true);
        KeepADBPreferences.setFixedPortConfirmations(context, true, false);
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertEquals(KeepADBFixedPort.REASON_NETWORK, KeepADBFixedPort.lastReason(context));
    }

    @Test
    public void anUnreadableNetworkInAllowlistMode_failsClosed() {
        setUpReady();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertEquals(KeepADBFixedPort.REASON_NETWORK, KeepADBFixedPort.lastReason(context));
    }

    @Test
    public void anOpenWifi_blocksTheFixedPortEvenWithTheOpenNetworkRuleOff() {
        setUpReady();
        KeepADBOpenNetwork.setProbeForTesting(new KeepADBOpenNetwork.Probe() {
            @Override
            public Integer securityTier(Context c) {
                return null;
            }

            @Override
            public boolean captivePortal(Context c) {
                return true;
            }
        });
        assertFalse(KeepADBPreferences.isOpenNetworkShutdownEnabled(context));
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
    }

    @Test
    public void wifiAdbOff_blocksActivation() {
        setUpReady();
        gateway.write(context, false);
        gateway.writes.clear();
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertEquals(KeepADBFixedPort.REASON_WIFI_ADB_OFF, KeepADBFixedPort.lastReason(context));
    }

    @Test
    public void activation_opensTheConfiguredPortAndTheServiceWatches() {
        setUpReady();
        KeepADBPreferences.setFixedPort(context, "6000");
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.singletonList("activate:6000"), engine.calls);
        assertTrue(KeepADBFixedPort.isActive(context));
        assertEquals(6000, KeepADBFixedPort.activePort(context));
        assertTrue("the service watches the network while the port may be open",
                KeepADBService.shouldRun(context));
        assertEquals("Wifi-ADB itself is never written", Collections.emptyList(), gateway.writes);
    }

    @Test
    public void failedActivation_keepsWifiAdbOnAndRecordsTheReason() {
        setUpReady();
        engine.activations.add(FixedPortResult.activationFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR));
        KeepADBFixedPort.requestActivation(context);
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        assertEquals("NEEDS_REPAIR", KeepADBFixedPort.lastReason(context));
        assertEquals(Collections.emptyList(), gateway.writes);
        assertTrue(gateway.isEnabled(context));
        assertEquals(R.string.fixed_port_reason_repair,
                KeepADBFixedPortSection.reasonText(KeepADBFixedPort.lastReason(context)));
    }

    @Test
    public void unverifiedActivation_leavesThePortPossiblyOpen() {
        setUpReady();
        engine.activations.add(FixedPortResult.activationFailed(5555,
                FixedPortResult.Reason.NOT_VERIFIED));
        KeepADBFixedPort.requestActivation(context);
        assertTrue(KeepADBFixedPort.portMayBeOpen(context));
        assertFalse(KeepADBFixedPort.isActive(context));
    }

    // ---- Teardown triggers ------------------------------------------------------------------

    @Test
    public void manualOff_fromAnySurface_tearsDown() {
        for (String source : new String[] {KeepADB.SOURCE_APP, KeepADB.SOURCE_TILE,
                KeepADB.SOURCE_WIDGET, KeepADB.SOURCE_NOTIFICATION, KeepADB.SOURCE_SHORTCUT,
                KeepADB.SOURCE_AUTOMATION}) {
            KeepADB.resetForTesting();
            gateway = new KeepADBFakeSettingsGateway(true);
            KeepADB.setGatewayForTesting(gateway);
            activate();
            KeepADB.setEnabled(context, false, source);
            assertEquals(source, Collections.singletonList("teardown:5555"), engine.calls);
            assertFalse(source, KeepADBFixedPort.portMayBeOpen(context));
        }
    }

    @Test
    public void networkPolicyOff_tearsDown() {
        activate();
        KeepADB.applyPolicyOff(context, KeepADBUntrustedShutdown.SOURCE, null);
        assertEquals(Collections.singletonList("teardown:5555"), engine.calls);
    }

    @Test
    public void leavingTheAllowedNetwork_tearsDown() {
        activate();
        KeepADBFixedPort.evaluate(context, "test");
        assertEquals("still allowed: nothing to do", Collections.emptyList(), engine.calls);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBFixedPort.evaluate(context, "test");
        assertEquals(Collections.singletonList("teardown:5555"), engine.calls);
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        assertFalse(KeepADBService.shouldRun(context));
    }

    @Test
    public void wifiLost_tearsDown() {
        activate();
        KeepADBFixedPort.requestTeardown(context, "wifi_lost");
        assertEquals(Collections.singletonList("teardown:5555"), engine.calls);
    }

    @Test
    public void disablingTheFeature_tearsDown() {
        activate();
        KeepADBFixedPort.disable(context);
        assertEquals(Collections.singletonList("teardown:5555"), engine.calls);
        assertFalse(KeepADBPreferences.isFixedPortEnabled(context));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }

    @Test
    public void failedTeardown_keepsMayBeOpen_warns_andIsNotRetriedAutomatically() {
        activate();
        engine.teardowns.add(FixedPortResult.teardownFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR));
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
        assertTrue(KeepADBFixedPort.portMayBeOpen(context));
        assertTrue(KeepADBFixedPort.isTeardownFailed(context));
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        assertNotNull("the teardown failure posts a warning",
                shadowOf(manager).getNotification(KeepADBFixedPort.NOTIFICATION_ID));

        KeepADBFixedPort.requestTeardown(context, "wifi_lost");
        KeepADBFixedPort.evaluate(context, "service_heartbeat");
        assertEquals("no blind retries", Collections.singletonList("teardown:5555"), engine.calls);

        // A user decision may try again; a success clears the state and the warning.
        KeepADBFixedPort.disable(context);
        assertEquals(2, engine.calls.size());
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        assertNull(shadowOf(manager).getNotification(KeepADBFixedPort.NOTIFICATION_ID));
    }

    @Test
    public void deleteKeyAndDisable_tearsDownDeletesTheKeyAndForgetsTheConfirmations() {
        activate();
        KeepADBFixedPort.deleteKeyAndDisable(context, null);
        assertEquals(java.util.Arrays.asList("teardown:5555", "deleteKey"), engine.calls);
        assertTrue(engine.keyDeleted);
        assertFalse(KeepADBPreferences.isFixedPortEnabled(context));
        assertFalse(KeepADBPreferences.isFixedPortPaired(context));
        assertFalse(KeepADBPreferences.isFixedPortRiskConfirmed(context));
        assertFalse(KeepADBPreferences.isFixedPortAllWifiConfirmed(context));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }

    // ---- State rules ------------------------------------------------------------------------

    @Test
    public void mayBeOpen_isClearedOnlyByTeardownOk() {
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
        assertTrue(KeepADBFixedPort.portMayBeOpen(context));
        KeepADBFixedPort.record(context, FixedPortResult.activationFailed(5555,
                FixedPortResult.Reason.NO_TLS_PORT), true);
        assertTrue("a failed activation says nothing about an earlier open port",
                KeepADBFixedPort.portMayBeOpen(context));
        for (FixedPortResult.Reason reason : new FixedPortResult.Reason[] {
                FixedPortResult.Reason.NEEDS_REPAIR, FixedPortResult.Reason.STILL_OPEN,
                FixedPortResult.Reason.NOT_REACHABLE, FixedPortResult.Reason.REFUSED}) {
            KeepADBFixedPort.record(context, FixedPortResult.teardownFailed(5555, reason), true);
            assertTrue(reason.name(), KeepADBFixedPort.portMayBeOpen(context));
        }
        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        assertFalse(KeepADBFixedPort.isTeardownFailed(context));
    }

    @Test
    public void afterAReboot_theFixedPortStaysOffUntilTheUserActivatesIt() {
        activate();
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 4);

        assertFalse("a reboot closes the plain port", KeepADBFixedPort.portMayBeOpen(context));
        assertFalse(KeepADBFixedPort.isActive(context));
        assertTrue("the user's choice is kept", KeepADBPreferences.isFixedPortEnabled(context));
        KeepADBFixedPort.evaluate(context, "service_heartbeat");
        KeepADBService.sync(context);
        assertEquals("nothing sends tcpip: by itself", Collections.emptyList(), engine.calls);
        assertFalse(KeepADBService.shouldRun(context));
    }

    // ---- Settings backup --------------------------------------------------------------------

    @Test
    public void theBackupNeverCarriesOrRestoresFixedPortState() throws Exception {
        activate();
        String file = KeepADBSettingsBackup.export(context, true, 1_000L, "test");
        assertFalse(file, file.contains("fixed_port"));

        prefs.edit().clear().commit(); // the reinstall
        JSONObject root = new JSONObject(file);
        JSONObject settings = root.getJSONObject("settings");
        settings.put(KeepADBPreferences.KEY_FIXED_PORT_RISK_CONFIRMED, true);
        settings.put(KeepADBPreferences.KEY_FIXED_PORT_ALL_WIFI_CONFIRMED, true);
        settings.put(KeepADBPreferences.KEY_FIXED_PORT_ENABLED, true);
        KeepADBSettingsBackup.apply(context, KeepADBSettingsBackup.parse(root.toString()));

        assertFalse(KeepADBPreferences.isFixedPortRiskConfirmed(context));
        assertFalse(KeepADBPreferences.isFixedPortAllWifiConfirmed(context));
        assertFalse(KeepADBPreferences.isFixedPortEnabled(context));
        for (String key : prefs.getAll().keySet()) {
            assertFalse(key, key.startsWith("fixed_port"));
        }
    }

    @Test
    public void portInput_isValidatedStrictly() {
        assertFalse(KeepADBPreferences.setFixedPort(context, "1023"));
        assertFalse(KeepADBPreferences.setFixedPort(context, "65536"));
        assertFalse(KeepADBPreferences.setFixedPort(context, "05555"));
        assertFalse(KeepADBPreferences.setFixedPort(context, ""));
        assertEquals(5555, KeepADBPreferences.getFixedPort(context));
        assertTrue(KeepADBPreferences.setFixedPort(context, "1024"));
        assertEquals(1024, KeepADBPreferences.getFixedPort(context));
    }
}
