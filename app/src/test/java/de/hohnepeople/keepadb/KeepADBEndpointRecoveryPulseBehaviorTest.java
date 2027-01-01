package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.shadows.ShadowWifiInfo;

/**
 * End-to-end behavior coverage for the endpoint-owned recovery guard (#347). #596 added the
 * {@code pulseIs*} entry-gate tests below, replacing the equivalent source-content assertions
 * formerly in {@link KeepADBWifiGatedDiscoveryContractTest}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBEndpointRecoveryPulseBehaviorTest {

    private static final String HOME = "aa:bb:cc:00:00:01";
    private static final String CAFE = "aa:bb:cc:00:00:02";
    private static final String OFFICE = "aa:bb:cc:00:00:03";

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();
    private final Context context = org.robolectric.RuntimeEnvironment.getApplication();

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        KeepADB.resetForTesting();
        KeepADBNetwork.resetForTesting();
        KeepADBEndpoint.resetForTesting();
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
    }

    @After
    public void tearDown() {
        KeepADBNetwork.resetForTesting();
        KeepADB.resetForTesting();
        KeepADBEndpoint.resetForTesting();
        KeepADBEndpointCoordinator.resetForTesting();
    }

    /**
     * Reproduces the real device coupling from #572's device comment (s20, Keep-Alive OFF, app
     * foregrounded): the pulse's own AUS write is observed by MainActivity's/KeepADBService's
     * ContentObserver, which runs {@link KeepADBEndpointCoordinator#refresh}. With Keep-Alive off that
     * tears the endpoint down via {@code stop() -> endpoint.stop()} on this very instance,
     * bumping {@code discoveryGeneration} before the pulse reaches its EIN stage. This test wires
     * that exact call ({@code KeepADBEndpointCoordinator.refresh}, not a raw {@code endpoint.stop()})
     * into the fake gateway's disable write, matching the ~14ms real-device gap synchronously.
     *
     * <p>Before the #572 fix (guard included {@code isCurrent(generation)}): red -- the EIN write
     * never happens, {@code gateway.writes} stays {@code [false]}, and the diagnostics show
     * {@code stage=enable reason=preconditions_changed}, exactly like the device logcat. After the
     * fix: green -- the EIN write completes and Wireless Debugging ends up back on.
     */
    @Test
    public void ownDisableWriteMustNotAbortTheEnableStageViaTheNotificationObserverCoupling() {
        ObservingGateway gateway = new ObservingGateway(context);
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.setSchedulerForTesting(scheduler);

        KeepADBEndpoint endpoint = new KeepADBEndpoint(context, new KeepADBFakeNsdProbe(), scheduler);
        KeepADBEndpointCoordinator.setEndpointForTesting(endpoint);

        endpoint.maybeSendRecoveryPulse(0L);
        // The notification's postSurfaceRefresh() queues a MAIN_HANDLER runnable this test does
        // not otherwise drain; idling avoids an unrelated "queued unexecuted runnables" warning
        // (see KeepADBNotificationRobolectricTest for the same pattern).
        ShadowLooper.idleMainLooper();

        assertEquals("the pulse must complete both stages despite its own AUS write tearing "
                + "discovery down through the real notification-observer coupling (#572)",
                Arrays.asList(false, true), gateway.writes);
        assertTrue("Wireless Debugging must end up back on", gateway.isEnabled(context));
        String diagnostics = KeepADBDiagnostics.export(context);
        assertFalse("must not report a stale discovery-generation abort: " + diagnostics,
                diagnostics.contains("stage=enable reason=preconditions_changed"));
    }

    /**
     * The invariant's other side (Gegenprobe): a *real* network change during the pause -- not a
     * side effect of the pulse's own write -- must still abort the EIN stage. This is exactly
     * {@link #endpointGuardCancelsRestoreWhenNetworkChangesDuringPulse()} et al. above, which stay
     * green after #572: they cancel via {@code KeepADB.currentNetworkGeneration()}/{@code
     * isWifiConnected}/{@code isCurrentNetworkTrusted}, none of which the pulse's own AUS write
     * can flip, unlike the endpoint's own {@code discoveryGeneration}.
     *
     * <p>Answer to "which violation would let a red-green test pass for the wrong reason": a fix
     * that simply deleted every EIN-stage guard check (instead of only dropping the
     * self-triggered {@code isCurrent(generation)} term) would also make this test green, but it
     * would let a genuine network/trust change during the pause slip through undetected -- which
     * is exactly what {@link #endpointGuardCancelsRestoreWhenNetworkChangesDuringPulse()},
     * {@link #endpointGuardCancelsRestoreWhenWifiDisconnectsDuringPulse()} and
     * {@link #endpointGuardCancelsRestoreWhenTrustIsWithdrawnDuringPulse()} independently pin.
     */
    @Test
    public void aRealNetworkChangeDuringThePauseStillAbortsTheEnableStage() {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        NetworkChangingScheduler scheduler = new NetworkChangingScheduler(() -> KeepADB.noteNetworkChanged());
        assertRecoveryRestoreIsCancelled(gateway, scheduler);
    }

    /**
     * #296/#596: "trusted network" is an allowlist policy decision and says nothing about whether
     * the device is actually on a Wi-Fi transport at all right now -- so the pulse's *entry* gate
     * (before it ever attempts the AUS write) must require an active Wi-Fi connection in addition
     * to the trusted-network check, not instead of it. Asserted on the observable outcome (no AUS
     * write attempted at all), not on which check appears first in the source.
     *
     * <p>{@link KeepADB#performRecoveryPulse}'s own {@code guard} closure independently re-checks
     * {@code KeepADBService.isWifiConnected()} at both pulse stages (#309/#572) -- a real, useful
     * defense-in-depth layer, but one that would silently mask a defeated entry-gate check in this
     * test if Wi-Fi stayed disconnected throughout: the guard closure would then block the write
     * for its own, unrelated reason, and this test would stay green regardless of whether the entry
     * gate under test still exists at all (mutation-tested: it did). {@link
     * WifiReconnectingScheduler} makes the two independently observable by reconnecting Wi-Fi at
     * the exact point control would reach the guard closure, but only if the entry gate under test
     * failed to stop it from getting there first.
     */
    @Test
    public void pulseIsNeverSentWithoutAnActiveWifiConnectionEvenOnATrustedNetwork() {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        WifiReconnectingScheduler scheduler = new WifiReconnectingScheduler();
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.setSchedulerForTesting(scheduler);
        // setUp() already trusts MODE_ALL_WIFI; only Wi-Fi connectivity itself is withdrawn here.
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);

        KeepADBEndpoint endpoint = new KeepADBEndpoint(context, new KeepADBFakeNsdProbe(), scheduler);
        endpoint.maybeSendRecoveryPulse(0L);

        assertTrue("a trusted network alone must not be enough to send a recovery pulse without "
                        + "an active Wi-Fi transport for adbd to ever listen on",
                gateway.writes.isEmpty());
    }

    /**
     * #1192: a search armed with Keep-Alive on must not pulse on Android 17 once Keep-Alive is
     * off; a Wi-Fi drop between the two writes would leave the setting off with nothing to restore
     * it. Below Android 17 the same state still pulses.
     */
    @Test
    public void pulseIsSkippedOnAndroid17OnceKeepAliveIsOff() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            assertEquals(Collections.emptyList(), pulseWritesWithKeepAliveOff());
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
    }

    @Test
    public void pulseIsStillSentBelowAndroid17WithKeepAliveOff() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = false;
        try {
            assertEquals(Arrays.asList(false, true), pulseWritesWithKeepAliveOff());
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
    }

    /** The pulse passed every check with Keep-Alive on; Keep-Alive goes off before it runs. */
    @Test
    public void aQueuedPulseDoesNotWriteOffOnAndroid17OnceKeepAliveIsOff() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
            KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler() {
                @Override
                public void runAsync(Runnable runnable) {
                    KeepADBPreferences.setKeepAliveEnabled(context, false);
                    super.runAsync(runnable);
                }
            };
            KeepADB.setGatewayForTesting(gateway);
            KeepADB.setSchedulerForTesting(scheduler);
            KeepADBPreferences.setKeepAliveEnabled(context, true);

            new KeepADBEndpoint(context, new KeepADBFakeNsdProbe(), scheduler).maybeSendRecoveryPulse(0L);
            ShadowLooper.idleMainLooper();

            assertEquals(Collections.emptyList(), gateway.writes);
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
    }

    private List<Boolean> pulseWritesWithKeepAliveOff() {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADBPreferences.setKeepAliveEnabled(context, false);

        new KeepADBEndpoint(context, new KeepADBFakeNsdProbe(), scheduler).maybeSendRecoveryPulse(0L);
        ShadowLooper.idleMainLooper();
        return gateway.writes;
    }

    /** See {@link #pulseIsNeverSentWithoutAnActiveWifiConnectionEvenOnATrustedNetwork()}'s javadoc. */
    private static final class WifiReconnectingScheduler extends KeepADBFakeScheduler {
        @Override
        public void runAsync(Runnable runnable) {
            KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
            super.runAsync(runnable);
        }
    }

    /**
     * Gegenprobe to the test above (AGENTS.md: guard both sides of a two-sided invariant): an
     * active Wi-Fi transport alone must not bypass the existing trusted-network allowlist either
     * -- the #296 fix must add a check, not replace one.
     *
     * <p>Mirrors the previous test's masking concern: {@code guardStillApplies}'s closure also
     * independently re-checks {@link KeepADBTrustedNetwork#isCurrentNetworkTrusted}, so {@link
     * TrustGrantingScheduler} restores trust only once control would reach that closure.
     */
    @Test
    public void pulseIsStillBlockedOnAnUntrustedNetworkEvenWithAnActiveWifiConnection() {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        TrustGrantingScheduler scheduler = new TrustGrantingScheduler(context);
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);

        KeepADBEndpoint endpoint = new KeepADBEndpoint(context, new KeepADBFakeNsdProbe(), scheduler);
        endpoint.maybeSendRecoveryPulse(0L);

        assertTrue("an active Wi-Fi transport alone must not bypass the trusted-network allowlist",
                gateway.writes.isEmpty());
    }

    /** See {@link #pulseIsStillBlockedOnAnUntrustedNetworkEvenWithAnActiveWifiConnection()}'s javadoc. */
    private static final class TrustGrantingScheduler extends KeepADBFakeScheduler {
        private final Context context;

        TrustGrantingScheduler(Context context) {
            this.context = context;
        }

        @Override
        public void runAsync(Runnable runnable) {
            KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
            super.runAsync(runnable);
        }
    }

    /**
     * {@link KeepADBSettingsGateway} fake that mirrors the real ContentObserver coupling: turning
     * Wireless Debugging off through this gateway synchronously runs the same
     * {@link KeepADBEndpointCoordinator#refresh} the real observer would, without needing a real
     * {@code Settings.Global} ContentObserver registration in a unit test.
     */
    private static final class ObservingGateway implements KeepADBSettingsGateway {
        private final Context context;
        final List<Boolean> writes = new ArrayList<>();
        private boolean enabled = true;

        ObservingGateway(Context context) {
            this.context = context;
        }

        @Override
        public boolean isEnabled(Context ctx) {
            return enabled;
        }

        @Override
        public boolean write(Context appContext, boolean on) {
            writes.add(on);
            enabled = on;
            if (!on) {
                KeepADBEndpointCoordinator.refresh(context);
            }
            return true;
        }
    }

    @Test
    public void endpointGuardCancelsRestoreWhenNetworkChangesDuringPulse() {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        NetworkChangingScheduler scheduler = new NetworkChangingScheduler(() -> KeepADB.noteNetworkChanged());
        assertRecoveryRestoreIsCancelled(gateway, scheduler);
    }

    @Test
    public void endpointGuardCancelsRestoreWhenWifiDisconnectsDuringPulse() {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        NetworkChangingScheduler scheduler = new NetworkChangingScheduler(
                () -> KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false));
        assertRecoveryRestoreIsCancelled(gateway, scheduler);
    }

    @Test
    public void endpointGuardCancelsRestoreWhenTrustIsWithdrawnDuringPulse() {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        NetworkChangingScheduler scheduler = new NetworkChangingScheduler(
                () -> KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST));
        assertRecoveryRestoreIsCancelled(gateway, scheduler);
    }

    /**
     * #1197: on Android 17 the system restarts Wifi-ADB on the next Wi-Fi while the setting is
     * on, so a pulse interrupted after its off write restores on instead of leaving Wifi-ADB off
     * until a manual toggle, unless the phone is now in an untrusted network (#1458).
     */
    @Test
    public void onAndroid17ANetworkChangeDuringThePulseStillRestores() {
        assertRestoredOnAndroid17(KeepADB::noteNetworkChanged);
    }

    @Test
    public void onAndroid17AWifiDropDuringThePulseStillRestores() {
        assertRestoredOnAndroid17(() -> KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false));
    }

    /** #1458: the production guard fails for the trust itself; the restore must not skip it. */
    @Test
    public void onAndroid17WithdrawnTrustDuringThePulseStaysOff() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            assertEquals(Collections.singletonList(false), interruptedPulseWrites(
                    () -> KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST)));
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
    }

    /**
     * #1458 review: in a handover {@code onLost} of the old Wi-Fi comes first, and the tracker knows
     * no Wi-Fi until the new one reports its capabilities, while {@link WifiManager} already names
     * it. That gap is no lost Wi-Fi.
     */
    @Test
    public void onAndroid17AHandoverToAnUntrustedWifiStaysOffBeforeItsCallback() {
        List<Boolean> writes = handoverPulseWrites(wifiInfo("Cafe", CAFE, 7, SupplicantState.COMPLETED));

        assertEquals(Collections.singletonList(false), writes);

        // The pending callback arrives: still off, also with the shutdown setting off.
        deliverWifi(ShadowNetwork.newInstance(101));
        KeepADBUntrustedShutdown.evaluate(context, "network_callback");
        ShadowLooper.idleMainLooper();
        assertFalse(KeepADB.isEnabled(context));
    }

    /** Without location access Android masks the names and the network id, not the association. */
    @Test
    public void onAndroid17AHandoverToAMaskedWifiStaysOffBeforeItsCallback() {
        assertEquals(Collections.singletonList(false),
                handoverPulseWrites(maskedWifi(SupplicantState.COMPLETED)));
    }

    @Test
    public void onAndroid17AHandoverToAMaskedAssociatedWifiStaysOff() {
        assertEquals(Collections.singletonList(false),
                handoverPulseWrites(maskedWifi(SupplicantState.ASSOCIATED)));
    }

    @Test
    public void onAndroid17AHandoverDuringTheMaskedHandshakeStaysOff() {
        assertEquals(Collections.singletonList(false),
                handoverPulseWrites(maskedWifi(SupplicantState.FOUR_WAY_HANDSHAKE)));
    }

    /** Every state of a masked connection, so that a state added to neither side shows. */
    @Test
    public void aMaskedWifiCountsAsAssociatedFromTheAuthenticationOn() {
        EnumSet<SupplicantState> associated = EnumSet.noneOf(SupplicantState.class);
        for (SupplicantState state : SupplicantState.values()) {
            shadowOf(context.getSystemService(WifiManager.class)).setConnectionInfo(maskedWifi(state));
            if (KeepADBNetworkIdentity.isAssociated(context)) associated.add(state);
        }
        assertEquals(EnumSet.of(SupplicantState.AUTHENTICATING, SupplicantState.ASSOCIATING,
                SupplicantState.ASSOCIATED, SupplicantState.FOUR_WAY_HANDSHAKE,
                SupplicantState.GROUP_HANDSHAKE, SupplicantState.COMPLETED), associated);
    }

    @Test
    public void onAndroid17AHandoverToATrustedWifiStillRestoresBeforeItsCallback() {
        KeepADBTrustedNetwork.addBssid(context, OFFICE, "Office");
        assertEquals(Arrays.asList(false, true),
                handoverPulseWrites(wifiInfo("Office", OFFICE, 7, SupplicantState.COMPLETED)));
    }

    /** #1197: with no association either, the Wi-Fi is really gone and "on" is put back. */
    @Test
    public void onAndroid17AWifiLossWithoutAnAssociationStillRestoresWithTheAllowlist() {
        assertEquals(Arrays.asList(false, true),
                handoverPulseWrites(maskedWifi(SupplicantState.DISCONNECTED)));
    }

    /** Looking for a Wi-Fi is not joining one. */
    @Test
    public void onAndroid17AWifiLossFollowedByAScanStillRestoresWithTheAllowlist() {
        assertEquals(Arrays.asList(false, true),
                handoverPulseWrites(maskedWifi(SupplicantState.SCANNING)));
    }

    /** A pulse on the trusted Home Wi-Fi, whose real loss callback arrives during the pause. */
    private List<Boolean> handoverPulseWrites(WifiInfo next) {
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(context, HOME, "Home");
        WifiManager wifiManager = context.getSystemService(WifiManager.class);
        shadowOf(wifiManager).setConnectionInfo(wifiInfo("Home", HOME, 5, SupplicantState.COMPLETED));
        Network home = ShadowNetwork.newInstance(100);
        deliverWifi(home);
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            return interruptedPulseWrites(() -> {
                shadowOf(wifiManager).setConnectionInfo(next);
                KeepADBNetwork.get(context).wifiCallbackForTesting().onLost(home);
                KeepADB.noteNetworkChanged();
                assertFalse("the tracker knows no Wi-Fi in the gap",
                        KeepADBService.isWifiConnected(context));
            });
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
    }

    private void deliverWifi(Network network) {
        NetworkCapabilities capabilities = ShadowNetworkCapabilities.newInstance();
        shadowOf(capabilities).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        KeepADBNetwork.get(context).wifiCallbackForTesting().onCapabilitiesChanged(network, capabilities);
    }

    /** What Android reports without location access. */
    private static WifiInfo maskedWifi(SupplicantState state) {
        return wifiInfo(null, KeepADBNetworkIdentity.REDACTED_BSSID, -1, state);
    }

    /** A null SSID reads as {@link WifiManager#UNKNOWN_SSID}, as on a device. */
    private static WifiInfo wifiInfo(String ssid, String bssid, int networkId, SupplicantState state) {
        WifiInfo info = ShadowWifiInfo.newInstance();
        if (ssid != null) shadowOf(info).setSSID(ssid);
        shadowOf(info).setBSSID(bssid);
        shadowOf(info).setNetworkId(networkId);
        shadowOf(info).setSupplicantState(state);
        return info;
    }

    private void assertRestoredOnAndroid17(Runnable change) {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            assertEquals(Arrays.asList(false, true), interruptedPulseWrites(change));
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
    }

    /** #1197 Gegenprobe: an explicit "off" during the pause still wins on Android 17. */
    @Test
    public void onAndroid17AnExplicitOffDuringThePulseIsNotUndone() {
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            List<Boolean> writes = interruptedPulseWrites(() -> {
                KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
                KeepADB.setEnabled(context, false, "app");
            });
            assertFalse("the explicit off must not be followed by a restore: " + writes,
                    writes.get(writes.size() - 1));
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
    }

    /**
     * #1255: a timer whose deadline passes during the pulse pause blocks the enable stage, before
     * its end has run. On Android 17 the restore path must not write on past the deadline either.
     */
    @Test
    public void aTimerExpiringDuringThePulseBlocksTheEnableStage() {
        assertTimedPulse(false, 30 * 60_000L, false);
    }

    @Test
    public void onAndroid17ATimerExpiringDuringThePulseBlocksTheRestore() {
        assertTimedPulse(true, 30 * 60_000L, false);
    }

    @Test
    public void beforeAndroid17AValidTimerAllowsRestoreJustBeforeExpiry() {
        assertTimedPulse(false, 30 * 60_000L - 1, false);
    }

    @Test
    public void onAndroid17AValidTimerStillAllowsRestoreJustBeforeExpiry() {
        assertTimedPulse(true, 30 * 60_000L - 1, false);
    }

    @Test
    public void onAndroid17ManualOffWinsEvenWithOneMillisecondOfTimerLeft() {
        assertTimedPulse(true, 30 * 60_000L - 1, true);
    }

    private void assertTimedPulse(boolean android17, long elapsedMs, boolean manualOff) {
        KeepADBForceTestSupport.TestClock clock = new KeepADBForceTestSupport.TestClock();
        KeepADBTimer.setClockForTesting(clock);
        KeepADB.systemRestartsWifiAdbOverrideForTesting = android17;
        try {
            KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
            KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
            ShadowLooper.idleMainLooper();
            assertTrue("timer must be running before the pulse", KeepADBTimer.isActive(context));

            // On Android 17 the network also changes, so the restore path (guard failed) is taken.
            List<Boolean> writes = interruptedPulseWrites(() -> {
                clock.advance(elapsedMs);
                if (manualOff) KeepADB.setEnabled(context, false, "app");
                if (android17) KeepADB.noteNetworkChanged();
            });

            if (manualOff) {
                assertFalse("the pulse must have started", writes.isEmpty());
                assertFalse("no transient restore after manual off: " + writes, writes.contains(true));
                assertFalse(KeepADBTimer.isActive(context));
            } else if (elapsedMs < 30 * 60_000L) {
                assertEquals(Arrays.asList(false, true), writes);
            } else {
                assertEquals("no enable write at the deadline", Collections.singletonList(false), writes);
                assertTrue(KeepADBDiagnostics.export(context).contains("stage=enable reason=timer_expired"));
            }
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
            KeepADBTimer.resetForTesting();
            context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private List<Boolean> interruptedPulseWrites(Runnable change) {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        NetworkChangingScheduler scheduler = new NetworkChangingScheduler(() -> {
            assertEquals("pulse must switch off before the interruption",
                    Collections.singletonList(false), gateway.writes);
            change.run();
        });
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADBPreferences.setKeepAliveEnabled(context, true);

        new KeepADBEndpoint(context, new KeepADBFakeNsdProbe(), scheduler).maybeSendRecoveryPulse(0L);
        ShadowLooper.idleMainLooper();
        return new ArrayList<>(gateway.writes);
    }

    @Test
    public void networkGenerationChangeCannotInterleaveWithRestoreWrite() throws Exception {
        AtomicGenerationGateway gateway = new AtomicGenerationGateway();
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.setSchedulerForTesting(scheduler);

        long plannedGeneration = KeepADB.currentNetworkGeneration();
        KeepADBEndpoint endpoint = new KeepADBEndpoint(context, new KeepADBFakeNsdProbe(), scheduler);
        try {
            endpoint.maybeSendRecoveryPulse(0L);
        } finally {
            gateway.awaitNetworkChange();
        }

        assertEquals("the restore write must still be covered by KeepADB.class",
                plannedGeneration, gateway.generationDuringRestore);
        assertEquals("the competing network change must run after the write lock is released",
                plannedGeneration + 1, KeepADB.currentNetworkGeneration());
    }

    private void assertRecoveryRestoreIsCancelled(KeepADBFakeSettingsGateway gateway,
            NetworkChangingScheduler scheduler) {
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.setSchedulerForTesting(scheduler);

        KeepADBEndpoint endpoint = new KeepADBEndpoint(context, new KeepADBFakeNsdProbe(), scheduler);
        endpoint.maybeSendRecoveryPulse(0L);

        assertEquals("a network change during the pause must prevent the stale restore write",
                Arrays.asList(false), gateway.writes);
        String diagnostics = KeepADBDiagnostics.export(context);
        assertTrue("a guard cancellation must identify changed preconditions: " + diagnostics,
                diagnostics.contains("stage=enable reason=preconditions_changed"));
        assertFalse("a guard cancellation must not claim a newer user intent: " + diagnostics,
                diagnostics.contains("stage=enable reason=newer_user_intent"));
    }

    private static final class NetworkChangingScheduler extends KeepADBFakeScheduler {
        private final Runnable change;
        private boolean changed;

        NetworkChangingScheduler(Runnable change) {
            this.change = change;
        }

        @Override
        public void sleep(long delayMs) {
            super.sleep(delayMs);
            if (!changed) {
                changed = true;
                change.run();
            }
        }

        @Override
        public long elapsedRealtimeMs() {
            return 10 * KeepADB.TOGGLE_COOLDOWN_MS;
        }
    }

    private static final class AtomicGenerationGateway implements KeepADBSettingsGateway {
        private final CountDownLatch networkChangeStarted = new CountDownLatch(1);
        private final CountDownLatch networkChangeFinished = new CountDownLatch(1);
        private volatile long generationDuringRestore = -1;
        private boolean enabled = true;

        @Override
        public boolean isEnabled(Context context) {
            return enabled;
        }

        @Override
        public boolean write(Context context, boolean on) {
            if (on) {
                Thread networkChange = new Thread(() -> {
                    networkChangeStarted.countDown();
                    KeepADB.noteNetworkChanged();
                    networkChangeFinished.countDown();
                });
                networkChange.start();
                try {
                    if (!networkChangeStarted.await(5, TimeUnit.SECONDS)) {
                        throw new AssertionError("network change thread did not start");
                    }
                    if (networkChangeFinished.await(1, TimeUnit.SECONDS)) {
                        throw new AssertionError(
                                "network change completed while the restore write was in progress");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("interrupted while checking network change ordering",
                            interrupted);
                }
                generationDuringRestore = KeepADB.currentNetworkGeneration();
                enabled = true;
                return true;
            }
            enabled = false;
            return true;
        }

        void awaitNetworkChange() throws InterruptedException {
            if (!networkChangeFinished.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("network change thread did not finish");
            }
        }
    }
}
