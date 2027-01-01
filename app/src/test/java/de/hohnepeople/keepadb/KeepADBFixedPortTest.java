package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;
import de.hohnepeople.keepadb.selfpair.SelfPairSession;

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
        /** Runs where discovery would run, before the engine asks for its last go-ahead. */
        Runnable duringDiscovery;
        RuntimeException deleteFailure;
        boolean keyDeleted;
        /** What the key-less re-check answers; {@code null} = a key exists. */
        FixedPortResult recheck;
        volatile Thread recheckThread;
        final java.util.concurrent.CountDownLatch rechecked = new java.util.concurrent.CountDownLatch(1);

        @Override
        public FixedPortResult activate(Context app, int port, java.util.function.BooleanSupplier allowed) {
            calls.add("activate:" + port);
            if (duringDiscovery != null) duringDiscovery.run();
            // As the real engine: the go-ahead is asked right before tcpip: goes out.
            if (!allowed.getAsBoolean()) {
                return FixedPortResult.activationFailed(port, FixedPortResult.Reason.NOT_ALLOWED);
            }
            calls.add("tcpip:" + port);
            return activations.isEmpty() ? FixedPortResult.active(port) : activations.poll();
        }

        @Override
        public FixedPortResult teardown(Context app, int port) {
            calls.add("teardown:" + port);
            return teardowns.isEmpty() ? FixedPortResult.teardownOk(port) : teardowns.poll();
        }

        @Override
        public FixedPortResult recheckWithoutKey(Context app, int port) {
            calls.add("recheck:" + port);
            recheckThread = Thread.currentThread();
            rechecked.countDown();
            return recheck;
        }

        @Override
        public void deleteKey() {
            calls.add("deleteKey");
            if (deleteFailure != null) throw deleteFailure;
            keyDeleted = true;
        }
    }

    /** A watcher that starts and runs unless told otherwise. */
    static final class FakeWatcher implements KeepADBFixedPort.Watcher {
        boolean startAccepted = true;
        boolean running = true;
        int starts;

        @Override
        public boolean start(Context app) {
            starts++;
            return startAccepted;
        }

        @Override
        public boolean awaitRunning(long timeoutMs) {
            return running;
        }
    }

    /** A Wi-Fi with WPA2/3 personal security and no captive portal. */
    static final KeepADBOpenNetwork.Probe PROTECTED = probe(KeepADBNetworkSecurity.TIER_PERSONAL, false);

    static KeepADBOpenNetwork.Probe probe(Integer tier, boolean captive) {
        return new KeepADBOpenNetwork.Probe() {
            @Override
            public Integer securityTier(Context c) {
                return tier;
            }

            @Override
            public boolean captivePortal(Context c) {
                return captive;
            }
        };
    }

    private FakeWatcher watcher;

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
        watcher = new FakeWatcher();
        KeepADBFixedPort.setWatcherForTesting(watcher);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBOpenNetwork.setProbeForTesting(PROTECTED);
        // "All Wi-Fi networks" needs no readable identity, which Robolectric cannot provide.
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 3);
    }

    @After
    public void tearDown() {
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBFixedPort.setWatcherForTesting(null);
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
        assertTrue(engine.calls.contains("tcpip:5555"));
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
        assertEquals(KeepADBFixedPort.REASON_IDENTITY, KeepADBFixedPort.lastReason(context));
    }

    @Test
    public void anOpenSecurityTier_blocksTheFixedPortEvenWithTheOpenNetworkRuleOff() {
        setUpReady();
        KeepADBOpenNetwork.setProbeForTesting(probe(KeepADBNetworkSecurity.TIER_OPEN, false));
        assertFalse(KeepADBPreferences.isOpenNetworkShutdownEnabled(context));
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertEquals(KeepADBFixedPort.REASON_OPEN, KeepADBFixedPort.lastReason(context));
    }

    @Test
    public void aCaptivePortal_blocksTheFixedPort() {
        setUpReady();
        KeepADBOpenNetwork.setProbeForTesting(probe(KeepADBNetworkSecurity.TIER_PERSONAL, true));
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
    }

    @Test
    public void unknownSecurity_blocksAllWifiNetworks() {
        setUpReady();
        for (Integer tier : new Integer[] {null, KeepADBNetworkSecurity.TIER_UNKNOWN}) {
            KeepADBOpenNetwork.setProbeForTesting(probe(tier, false));
            KeepADBFixedPort.requestActivation(context);
            assertEquals(String.valueOf(tier), Collections.emptyList(), engine.calls);
            assertEquals(KeepADBFixedPort.REASON_NETWORK, KeepADBFixedPort.lastReason(context));
        }
    }

    /** #1257: a second, open Wi-Fi association (STA/STA) blocks and tears down the port. */
    @Test
    public void aSecondOpenWifiAssociation_blocksActivationAndTearsDown() {
        android.net.ConnectivityManager cm =
                context.getSystemService(android.net.ConnectivityManager.class);
        shadowOf(cm).clearAllNetworks();
        activate();
        android.net.Network primary = org.robolectric.shadows.ShadowNetwork.newInstance(9201);
        android.net.Network second = org.robolectric.shadows.ShadowNetwork.newInstance(9202);
        android.net.NetworkInfo info = org.robolectric.shadows.ShadowNetworkInfo.newInstance(
                android.net.NetworkInfo.DetailedState.CONNECTED,
                android.net.ConnectivityManager.TYPE_WIFI, 0, true,
                android.net.NetworkInfo.State.CONNECTED);
        shadowOf(cm).addNetwork(primary, info);
        shadowOf(cm).addNetwork(second, info);
        shadowOf(cm).setNetworkCapabilities(primary, wifiCaps(4)); // SAE
        shadowOf(cm).setNetworkCapabilities(second, wifiCaps(0)); // open
        KeepADBFixedPort.evaluate(context, "test");
        assertEquals(Collections.singletonList("teardown:5555"), engine.calls);
        engine.calls.clear();
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertEquals(KeepADBFixedPort.REASON_NETWORK, KeepADBFixedPort.lastReason(context));
    }

    private static android.net.NetworkCapabilities wifiCaps(int securityType) {
        android.net.NetworkCapabilities caps =
                org.robolectric.shadows.ShadowNetworkCapabilities.newInstance();
        shadowOf(caps).addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI);
        shadowOf(caps).setTransportInfo(KeepADBConcurrentWifiTest.wifiInfo(securityType));
        return caps;
    }

    // ---- Watcher, persistence and the last go-ahead -----------------------------------------

    @Test
    public void aRefusedWatcherStart_abortsBeforeAnythingIsSent() {
        setUpReady();
        watcher.startAccepted = false;
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertEquals(KeepADBFixedPort.REASON_NO_WATCHER, KeepADBFixedPort.lastReason(context));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        assertFalse(KeepADBFixedPort.needsWatch(context));
    }

    @Test
    public void aWatcherThatNeverRuns_abortsBeforeAnythingIsSent() {
        setUpReady();
        watcher.running = false;
        KeepADBFixedPort.requestActivation(context);
        assertEquals(1, watcher.starts);
        assertEquals(Collections.emptyList(), engine.calls);
        assertEquals(KeepADBFixedPort.REASON_NO_WATCHER, KeepADBFixedPort.lastReason(context));
    }

    @Test
    public void aFailedMarkerCommit_abortsWithAPersistenceError() {
        setUpReady();
        KeepADBFixedPort.failMarkerCommitForTesting = true;
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.emptyList(), engine.calls);
        assertEquals(KeepADBFixedPort.REASON_PERSISTENCE, KeepADBFixedPort.lastReason(context));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }

    @Test
    public void lockingDuringDiscovery_sendsNoTcpip() {
        setUpReady();
        engine.duringDiscovery = () -> shadowOf(context.getSystemService(KeyguardManager.class))
                .setIsDeviceLocked(true);
        KeepADBFixedPort.requestActivation(context);
        assertEquals(Collections.singletonList("activate:5555"), engine.calls);
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        assertEquals(KeepADBFixedPort.REASON_LOCKED, KeepADBFixedPort.lastReason(context));
    }

    @Test
    public void wifiAdbOffDuringDiscovery_sendsNoTcpip() {
        setUpReady();
        engine.duringDiscovery = () -> gateway.write(context, false);
        KeepADBFixedPort.requestActivation(context);
        assertFalse(engine.calls.contains("tcpip:5555"));
        assertEquals(KeepADBFixedPort.REASON_WIFI_ADB_OFF, KeepADBFixedPort.lastReason(context));
    }

    @Test
    public void disablingDuringDiscovery_sendsNoTcpip() {
        setUpReady();
        engine.duringDiscovery = () -> KeepADBPreferences.setFixedPortEnabled(context, false);
        KeepADBFixedPort.requestActivation(context);
        assertFalse(engine.calls.contains("tcpip:5555"));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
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
        assertEquals(java.util.Arrays.asList("activate:6000", "tcpip:6000"), engine.calls);
        assertEquals("the watcher was started during the user action", 1, watcher.starts);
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

    /** #1458: the pulse's own off becomes the protection's off, so it closes the port as well. */
    @Test
    public void aPulseKeptOffInAnUntrustedNetwork_tearsDown() {
        activate();
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBPreferences.setLastDesiredOn(context, true);
        KeepADB.setSchedulerForTesting(new KeepADBFakeScheduler() {
            @Override
            public void sleep(long delayMs) {
                KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
            }
        });
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            KeepADB.performRecoveryPulse(context, KeepADBTrustedNetwork::isCurrentNetworkTrusted);
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
        assertFalse(gateway.isEnabled(context));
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

    private void failTeardown() {
        activate();
        engine.teardowns.add(FixedPortResult.teardownFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR));
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
        assertTrue(KeepADBFixedPort.isTeardownFailed(context));
        engine.calls.clear();
    }

    @Test
    public void keylessRecheck_clearsStateAndWarningOnceThePortRefusesEverywhere() {
        failTeardown();
        engine.recheck = FixedPortResult.teardownOk(5555);
        KeepADBFixedPort.recheckWithoutKey(context, "service_heartbeat");
        assertEquals(Collections.singletonList("recheck:5555"), engine.calls);
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
        assertFalse(KeepADBFixedPort.isTeardownFailed(context));
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        assertNull(shadowOf(manager).getNotification(KeepADBFixedPort.NOTIFICATION_ID));
    }

    @Test
    public void keylessRecheck_keepsEverythingWhileThePortIsOpenOrUnknown() {
        failTeardown();
        for (FixedPortResult.Reason reason : new FixedPortResult.Reason[] {
                FixedPortResult.Reason.NEEDS_REPAIR, FixedPortResult.Reason.NOT_REACHABLE}) {
            engine.recheck = FixedPortResult.teardownFailed(5555, reason);
            KeepADBFixedPort.recheckWithoutKey(context, "service_heartbeat");
            assertTrue(KeepADBFixedPort.portMayBeOpen(context));
            assertTrue(KeepADBFixedPort.isTeardownFailed(context));
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        assertNotNull(shadowOf(manager).getNotification(KeepADBFixedPort.NOTIFICATION_ID));
    }

    @Test
    public void keylessRecheck_doesNothingWithAKey_andNeverTearsDown() {
        failTeardown();
        engine.recheck = null; // a key exists
        KeepADBFixedPort.recheckWithoutKey(context, "service_heartbeat");
        assertTrue(KeepADBFixedPort.isTeardownFailed(context));
        assertEquals("only the probe seam, never teardown or activate",
                Collections.singletonList("recheck:5555"), engine.calls);
    }

    @Test
    public void keylessRecheck_runsTheEngineOffTheMainThread() throws Exception {
        failTeardown();
        KeepADBFixedPort.setForTesting(engine, null); // the real single-thread executor
        engine.recheck = FixedPortResult.teardownFailed(5555, FixedPortResult.Reason.NEEDS_REPAIR);
        KeepADBFixedPort.recheckWithoutKey(context, "service_heartbeat");
        assertTrue(engine.rechecked.await(5, java.util.concurrent.TimeUnit.SECONDS));
        assertNotNull(engine.recheckThread);
        assertFalse("not on the caller (main) thread",
                engine.recheckThread == Thread.currentThread());
        assertFalse(engine.recheckThread == android.os.Looper.getMainLooper().getThread());
    }

    @Test
    public void keylessRecheck_isSkippedWhenNoTeardownFailed() {
        activate();
        KeepADBFixedPort.recheckWithoutKey(context, "service_heartbeat");
        assertEquals(Collections.emptyList(), engine.calls);
    }

    @Test
    public void aFailedKeyDeletion_keepsACleanupStateUntilARetrySucceeds() {
        activate();
        engine.deleteFailure = new IllegalStateException("keystore busy");
        KeepADBFixedPort.deleteKeyAndDisable(context, null);
        assertTrue(KeepADBFixedPort.isCleanupRequired(context));
        assertTrue("the metadata stays until the key is gone",
                KeepADBPreferences.isFixedPortPaired(context));
        assertFalse(KeepADBPreferences.isFixedPortEnabled(context));

        engine.deleteFailure = null;
        KeepADBFixedPort.deleteKeyAndDisable(context, null);
        assertFalse(KeepADBFixedPort.isCleanupRequired(context));
        assertFalse(KeepADBPreferences.isFixedPortPaired(context));
    }

    @Test
    public void aPairingFromBeforeTheDelete_isNotEvenStarted() {
        setUpReady();
        long generation = KeepADBFixedPort.pairingGeneration();
        KeepADBFixedPort.deleteKeyAndDisable(context, null);
        engine.calls.clear();
        boolean[] ran = {false};
        boolean[] accepted = {true};
        KeepADBFixedPort.pair(context, generation, () -> {
            ran[0] = true;
            return new SelfPairSession.Result(null, "AA:BB");
        }, (result, ok) -> accepted[0] = ok);
        assertFalse(ran[0]);
        assertFalse(accepted[0]);
        assertFalse(KeepADBPreferences.isFixedPortPaired(context));
        assertEquals(Collections.emptyList(), engine.calls);
    }

    @Test
    public void aPairingThatEndsAfterADeleteDuringIt_isRejectedAndLeavesNoKey() {
        setUpReady();
        KeepADBPreferences.setFixedPortPaired(context, false);
        boolean[] accepted = {true};
        KeepADBFixedPort.pair(context, KeepADBFixedPort.pairingGeneration(), () -> {
            // The user deletes while the attempt runs; it still ends "paired".
            KeepADBFixedPort.deleteKeyAndDisable(context, null);
            return new SelfPairSession.Result(null, "AA:BB");
        }, (result, ok) -> accepted[0] = ok);
        assertFalse(accepted[0]);
        assertFalse("a stale result never restores the paired marker",
                KeepADBPreferences.isFixedPortPaired(context));
        assertEquals("the deletion, then the stale attempt's own key",
                java.util.Arrays.asList("deleteKey", "deleteKey"), engine.calls);
    }

    /**
     * #1069 review round 2: the deletion barrier goes up with the request. A re-pair asked for
     * while the teardown before the deletion is still queued neither starts nor completes, and the
     * deletion never removes a key paired after it.
     */
    @Test
    public void aRePairDuringAPendingDeletion_waitsAndIsNeverDeletedByIt() {
        activate();
        List<Runnable> coordinator = new ArrayList<>();
        KeepADBFixedPort.setForTesting(engine, coordinator::add, Runnable::run);

        KeepADBFixedPort.deleteKeyAndDisable(context, null);
        assertTrue(KeepADBFixedPort.isDeletionPending());
        assertEquals("teardown and deletion are still queued", Collections.emptyList(), engine.calls);

        KeepADBPreferences.setFixedPortEnabled(context, true); // the user switches on again
        boolean[] ran = {false};
        boolean[] accepted = {true};
        KeepADBFixedPort.pair(context, KeepADBFixedPort.pairingGeneration(), () -> {
            ran[0] = true;
            return new SelfPairSession.Result(null, "AA:BB");
        }, (result, ok) -> accepted[0] = ok);
        assertFalse("no pairing passes a pending deletion", ran[0]);
        assertFalse(accepted[0]);
        assertEquals(KeepADBFixedPort.REASON_NOT_ENABLED, KeepADBFixedPort.notAllowedReason(context));

        while (!coordinator.isEmpty()) coordinator.remove(0).run();
        assertFalse(KeepADBFixedPort.isDeletionPending());
        assertEquals(java.util.Arrays.asList("teardown:5555", "deleteKey"), engine.calls);

        // After the deletion, a new pairing goes through, and nothing deletes its key.
        KeepADBPreferences.setFixedPortEnabled(context, true);
        KeepADBFixedPort.pair(context, KeepADBFixedPort.pairingGeneration(),
                () -> new SelfPairSession.Result(null, "CC:DD"), (result, ok) -> accepted[0] = ok);
        while (!coordinator.isEmpty()) coordinator.remove(0).run();
        assertTrue(accepted[0]);
        assertTrue(KeepADBPreferences.isFixedPortPaired(context));
        assertEquals(java.util.Arrays.asList("teardown:5555", "deleteKey"), engine.calls);
    }

    @Test
    public void aCurrentPairing_isAccepted() {
        KeepADBPreferences.setFixedPortEnabled(context, true);
        boolean[] accepted = {false};
        KeepADBFixedPort.pair(context, KeepADBFixedPort.pairingGeneration(),
                () -> new SelfPairSession.Result(null, "AA:BB"), (result, ok) -> accepted[0] = ok);
        assertTrue(accepted[0]);
        assertTrue(KeepADBPreferences.isFixedPortPaired(context));
        assertFalse(engine.calls.contains("deleteKey"));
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

    @Test
    public void overlappingActivations_keepWatcherAliveUntilLastTaskFinishes() {
        List<Runnable> queued = new ArrayList<>();
        KeepADBFixedPort.setForTesting(engine, queued::add);
        setUpReady();
        engine.activations.add(FixedPortResult.activationFailed(
                5555, FixedPortResult.Reason.NOT_REACHABLE));
        engine.activations.add(FixedPortResult.active(5555));

        KeepADBFixedPort.requestActivation(context);
        KeepADBFixedPort.requestActivation(context);
        assertEquals(2, queued.size());
        assertTrue(KeepADBFixedPort.isActivating());

        // First task fails without opening the port; watcher must still stay needed for task 2 (#1154).
        queued.remove(0).run();
        assertTrue("second queued activation still requires the watcher",
                KeepADBFixedPort.isActivating());
        assertTrue(KeepADBFixedPort.needsWatch(context));

        queued.remove(0).run();
        assertFalse(KeepADBFixedPort.isActivating());
        assertTrue(KeepADBFixedPort.isActive(context));
    }

    @Test
    public void teardownWarningNotification_hidesPortUnderNotificationPrivacyAndRerenders() {
        activate();
        KeepADBPreferences.setNotificationPrivacyEnabled(context, true);
        engine.teardowns.add(FixedPortResult.teardownFailed(
                5555, FixedPortResult.Reason.NEEDS_REPAIR));
        KeepADBFixedPort.requestTeardown(context, "test");

        NotificationManager nm = context.getSystemService(NotificationManager.class);
        android.app.Notification n = shadowOf(nm).getNotification(KeepADBFixedPort.NOTIFICATION_ID);
        assertNotNull(n);
        assertTrue("reuses an open Settings page", (shadowOf(n.contentIntent).getSavedIntent()
                .getFlags() & android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0);
        String text = String.valueOf(n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT));
        assertFalse("port must be omitted when notification privacy is on (#1155): " + text,
                text.contains("5555"));
        assertNotNull("publicVersion must be set", n.publicVersion);
        String pubText = String.valueOf(
                n.publicVersion.extras.getCharSequence(android.app.Notification.EXTRA_TEXT));
        assertFalse("publicVersion must omit the port (#1155): " + pubText,
                pubText.contains("5555"));

        // Turning notification privacy off and refreshing shows the port again.
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        KeepADBFixedPort.refreshWarningNotification(context);
        n = shadowOf(nm).getNotification(KeepADBFixedPort.NOTIFICATION_ID);
        assertNotNull(n);
        text = String.valueOf(n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT));
        assertTrue("port shown when notification privacy is off: " + text, text.contains("5555"));
        pubText = String.valueOf(
                n.publicVersion.extras.getCharSequence(android.app.Notification.EXTRA_TEXT));
        assertFalse("publicVersion stays port-free even with notification privacy off: " + pubText,
                pubText.contains("5555"));
    }

    @Test
    public void tlsPorts_keepsSnapshotPortWhenLoopbackIsBlocked() {
        KeepADBEndpointCoordinator.Snapshot snap =
                new KeepADBEndpointCoordinator.Snapshot("192.168.1.50", 39876, 1_000L);

        assertEquals("loopback probe succeeds -> fast path",
                Collections.singletonList(39876),
                KeepADBFixedPort.tlsPorts(snap, port -> true, () -> {
                    throw new AssertionError("scan should not run");
                }));

        assertEquals("loopback blocked (empty scan) -> snapshot port still tried for LAN fallback (#1158)",
                Collections.singletonList(39876),
                KeepADBFixedPort.tlsPorts(snap, port -> false, Collections::emptyList));

        assertEquals("loopback found another port -> both candidates kept",
                java.util.Arrays.asList(41234, 39876),
                KeepADBFixedPort.tlsPorts(snap, port -> false,
                        () -> Collections.singletonList(41234)));
    }

    @Test
    public void notVerifiedActivation_stillEvaluatesNetworkAfterActivation() {
        setUpReady();
        engine.activations.add(FixedPortResult.activationFailed(
                5555, FixedPortResult.Reason.NOT_VERIFIED));
        // Switch network to open right as the activation finishes: NOT_VERIFIED still leaves
        // portMayBeOpen == true, so evaluate() must queue immediate teardown (#1159).
        KeepADBOpenNetwork.Probe openAfterActivate = new KeepADBOpenNetwork.Probe() {
            @Override
            public Integer securityTier(Context c) {
                return engine.calls.contains("tcpip:5555")
                        ? KeepADBNetworkSecurity.TIER_OPEN
                        : KeepADBNetworkSecurity.TIER_PERSONAL;
            }

            @Override
            public boolean captivePortal(Context c) {
                return false;
            }
        };
        KeepADBOpenNetwork.setProbeForTesting(openAfterActivate);

        KeepADBFixedPort.requestActivation(context);

        assertTrue("teardown must run immediately after NOT_VERIFIED on open Wi-Fi (#1159)",
                engine.calls.contains("teardown:5555"));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }

    @Test
    public void blockingCurrentNetwork_evaluatesFixedPortTeardownImmediately() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:10", "Office");
        android.net.wifi.WifiManager wifiManager =
                (android.net.wifi.WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        android.net.wifi.WifiInfo info = org.robolectric.shadows.ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID("Office");
        shadowOf(info).setBSSID("aa:bb:cc:dd:ee:10");
        shadowOf(wifiManager).setConnectionInfo(info);

        activate();
        KeepADBNetworkDecision.blockAccessPoint(context, "aa:bb:cc:dd:ee:10", "Office");
        assertTrue("blocking the current AP must tear down the fixed port immediately (#1159)",
                engine.calls.contains("teardown:5555"));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }
}
