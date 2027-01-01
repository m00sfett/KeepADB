package de.hohnepeople.keepadb;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.os.PowerManager;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** #1466: every active warning is chosen, in the order of section 4 of the UI specification. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class HomeWarningSelectionTest {
    @Rule public final KeepADBNetworkResetRule networkReset = new KeepADBNetworkResetRule();
    private final Context context = RuntimeEnvironment.getApplication();

    @Before public void setUp() {
        KeepADBPreferences.prefs(context).edit().clear().commit();
        KeepADBRegisterClient.setHttpTransport(new KeepADBFakeHttpTransport(true));
        KeepADB.resetForTesting(context);
        KeepADBForceMode.resetForTesting();
        KeepADBForceMode.setClockForTesting(new KeepADBForceTestSupport.TestClock());
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS, android.Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        battery(true);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
    }

    @After public void tearDown() {
        KeepADBRegisterClient.resetHttpTransport();
        KeepADBForceMode.resetForTesting();
        KeepADB.resetForTesting();
        KeepADBPreferences.prefs(context).edit().clear().commit();
    }

    private void battery(boolean exempt) {
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), exempt);
    }

    private void force() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
    }

    private void allWifi() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
    }

    private void cleartextWebhook() {
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://localhost/register/test");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
    }

    private void portMayBeOpen() {
        KeepADBPreferences.prefs(context).edit()
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, 5555)
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED, true).commit();
    }

    private void limited() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        battery(false);
    }

    private void portActive() {
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
        assertTrue(KeepADBFixedPort.isActive(context));
    }

    private void connectTo(String bssid) {
        connectTo(bssid, android.net.wifi.WifiInfo.SECURITY_TYPE_PSK);
    }

    private void connectTo(String bssid, int security) {
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        shadowOf((android.net.wifi.WifiManager) context.getSystemService(Context.WIFI_SERVICE))
                .setConnectionInfo(new android.net.wifi.WifiInfo.Builder()
                        .setSsid("CafeWifi".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .setBssid(bssid).setCurrentSecurityType(security).build());
    }

    private String order() {
        List<String> names = new ArrayList<>();
        for (HomeWarningSelection.Item item
                : HomeWarningSelection.of(context, KeepADBWarningState.observe(context))) {
            names.add(item.live == null ? item.row.name() : item.live.name());
        }
        return String.join(" ", names);
    }

    @Test public void moreThanThreeWarningsAreAllChosenInTheSpecifiedOrder() {
        limited();
        cleartextWebhook();
        portMayBeOpen();
        allWifi();
        force();
        assertEquals("FORCE LESS_SECURE FIXED_PORT LIMITED", order());

        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertEquals("the missing grant comes first and still silences what depends on it",
                "SYSTEM FORCE LESS_SECURE FIXED_PORT", order());
    }

    @Test public void onlyAllWifiNetworksLiftsTheLessSecureCardAboveTheFixedPort() {
        limited();
        cleartextWebhook();
        portMayBeOpen();
        assertEquals("FIXED_PORT LESS_SECURE LIMITED", order());

        allWifi();
        assertEquals("LESS_SECURE FIXED_PORT LIMITED", order());

        assertTrue(KeepADBWarningState.mute(context, KeepADBWarningState.Reason.PROTECTION_ALL_WIFI, true));
        assertEquals("a muted reason lifts nothing", "FIXED_PORT LESS_SECURE LIMITED", order());
    }

    @Test public void anUnreadableNetworkComesBeforeTheRemainingReasons() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        connectTo("");
        cleartextWebhook();
        portMayBeOpen();
        assertEquals("FIXED_PORT PAUSED LESS_SECURE", order());
    }

    // ---- W-5: the two live rows ----

    private static final String BSSID = "02:11:22:33:44:55";

    @Test public void anOpenFixedPortIsShownUntilItClosesOrItsTeardownFails() {
        portActive();
        assertEquals("FIXED_PORT_ACTIVE", order());

        KeepADBFixedPort.record(context, FixedPortResult.teardownFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR), true);
        assertEquals("one row about the port", "FIXED_PORT", order());

        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        assertEquals("", order());
    }

    @Test public void anUnknownNetworkIsShownWhileKeepAliveOrWifiAdbIsOn() {
        connectTo(BSSID);
        assertEquals("nothing is on, nothing to warn about", "", order());

        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        assertEquals("NETWORK_UNKNOWN", order());

        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        assertEquals("NETWORK_UNKNOWN", order());

        KeepADBTrustedNetwork.addBssid(context, BSSID, "Cafe");
        assertEquals("", order());
    }

    @Test public void aBlockedNetworkIsShownAsBlockedAlsoUnderAllWifi() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        connectTo(BSSID);
        assertTrue(KeepADBNetworkBlocklist.blockBssid(context, BSSID));
        assertEquals("NETWORK_BLOCKED", order());
        allWifi();
        assertEquals("LESS_SECURE NETWORK_BLOCKED", order());
    }

    @Test public void theNetworkRowNeverContradictsAnotherRow() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        connectTo(BSSID);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
        assertEquals("no Wi-Fi", "", order());

        connectTo("");
        assertEquals("only the unreadable network", "PAUSED", order());

        connectTo(BSSID);
        allWifi();
        assertEquals("trusted by policy", "LESS_SECURE", order());
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);

        force();
        assertEquals("Force mode overrides trust", "FORCE", order());
        assertTrue(KeepADBForceMode.endNow(context));

        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertEquals("SYSTEM", order());
    }

    @Test public void theLiveRowsStandBetweenTheCriticalAndTheRemainingWarnings() {
        limited();
        cleartextWebhook();
        portActive();
        connectTo(BSSID);
        assertEquals("FIXED_PORT_ACTIVE NETWORK_UNKNOWN LESS_SECURE LIMITED", order());
    }

    private HomeWarningSelection.Item onlyItem() {
        List<HomeWarningSelection.Item> items =
                HomeWarningSelection.of(context, KeepADBWarningState.observe(context));
        assertEquals(1, items.size());
        return items.get(0);
    }

    @Test public void aWeakerWifiSecurityIsNamedInsteadOfTheTrustQuestion() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        connectTo(BSSID);
        assertEquals(context.getString(R.string.network_decision_text), onlyItem().text);

        KeepADBReceiver.allowBssidOnly(context, BSSID, "Cafe");
        KeepADBTrustedNetwork.setSecurityCheckEnabled(context, true);
        connectTo(BSSID, android.net.wifi.WifiInfo.SECURITY_TYPE_OPEN);
        assertEquals(KeepADBTrustedNetwork.Decision.SECURITY_MISMATCH,
                KeepADBTrustedNetwork.evaluateCurrentWithoutOpenRule(context));
        HomeWarningSelection.Item item = onlyItem();
        assertEquals(KeepADBWarningState.Live.NETWORK_UNKNOWN, item.live);
        assertEquals(context.getString(R.string.network_cause_security_mismatch), item.text);
    }

    /** The access point was asked about before its name could be read; then the name was blocked. */
    @Test public void aNetworkBlockedByNameNeverOpensTheOldQuestion() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBBlockedNetworkHistory.record(context, new KeepADBNetworkIdentity(null, BSSID), 1L);
        assertTrue(KeepADBNetworkBlocklist.blockSsid(context, "CafeWifi"));
        connectTo(BSSID);
        assertEquals(KeepADBNetworkDecision.Status.PENDING,
                KeepADBNetworkDecision.resolve(context, BSSID).status);
        HomeWarningSelection.Item item = onlyItem();
        assertEquals(KeepADBWarningState.Live.NETWORK_BLOCKED, item.live);
        assertEquals(ProtectionActivity.class.getName(),
                item.target.get().getComponent().getClassName());
    }

    // ---- W-5: spoken once per episode ----

    private boolean claim(KeepADBWarningState.Live warning) {
        KeepADBWarningState.observe(context);
        return KeepADBWarningState.claimAnnouncement(context, warning);
    }

    @Test public void aLiveWarningIsClaimedOncePerEpisode() {
        KeepADBWarningState.Live port = KeepADBWarningState.Live.FIXED_PORT_ACTIVE;
        assertFalse("not active", claim(port));
        portActive();
        assertTrue(claim(port));
        assertFalse(claim(port));
        // Closed and opened again while Home is closed; the app observes after every change.
        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        KeepADBWarningState.observe(context);
        portActive();
        assertTrue(claim(port));
        assertFalse(claim(port));
    }

    @Test public void aQueuedLiveAnnouncementIsDroppedWhenTheCauseEnded() {
        portActive();
        KeepADBWarningState.observe(context);
        KeepADBPreferences.prefs(context).edit()
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, false).commit();
        assertFalse(KeepADBWarningState.claimAnnouncement(context,
                KeepADBWarningState.Live.FIXED_PORT_ACTIVE));
    }

    @Test public void blockingTheUnknownNetworkIsNews() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        connectTo(BSSID);
        assertTrue(claim(KeepADBWarningState.Live.NETWORK_UNKNOWN));
        assertTrue(KeepADBNetworkBlocklist.blockBssid(context, BSSID));
        assertTrue(claim(KeepADBWarningState.Live.NETWORK_BLOCKED));
        assertFalse(claim(KeepADBWarningState.Live.NETWORK_BLOCKED));
    }

    @Test public void claimingNeverCreatesOrRepairsTheStoredState() {
        KeepADBWarningState.Live port = KeepADBWarningState.Live.FIXED_PORT_ACTIVE;
        portActive();
        android.content.SharedPreferences prefs = KeepADBPreferences.prefs(context);
        prefs.edit().remove(KeepADBWarningState.KEY).commit();
        assertFalse("after a reset", KeepADBWarningState.claimAnnouncement(context, port));
        assertFalse(prefs.contains(KeepADBWarningState.KEY));

        prefs.edit().putString(KeepADBWarningState.KEY, "{\"schema\":2}").commit();
        assertTrue("unusable state: once per process", claim(port));
        assertFalse(claim(port));
        assertEquals("{\"schema\":2}", prefs.getString(KeepADBWarningState.KEY, ""));
    }

    /** 1.18.0 reads the state after a downgrade only while it knows every stored reason. */
    @Test public void theStoredStateNamesNoNewReason() throws Exception {
        portActive();
        assertTrue(claim(KeepADBWarningState.Live.FIXED_PORT_ACTIVE));
        org.json.JSONObject state = new org.json.JSONObject(
                KeepADBPreferences.prefs(context).getString(KeepADBWarningState.KEY, ""));
        assertEquals(1, state.getInt("schema"));
        assertFalse(state.getString("live_announced_fixed_port_active").isEmpty());
        assertEquals(12, KeepADBWarningState.Reason.values().length);
    }
}
