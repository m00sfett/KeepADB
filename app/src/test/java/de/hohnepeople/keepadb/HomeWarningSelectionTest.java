package de.hohnepeople.keepadb;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.os.PowerManager;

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

    private String order() {
        List<String> names = new ArrayList<>();
        for (HomeWarningSelection.Item item
                : HomeWarningSelection.of(context, KeepADBWarningState.observe(context))) {
            names.add(item.card.name());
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
        shadowOf((android.net.wifi.WifiManager) context.getSystemService(Context.WIFI_SERVICE))
                .setConnectionInfo(new android.net.wifi.WifiInfo.Builder().setBssid("").build());
        cleartextWebhook();
        portMayBeOpen();
        assertEquals("FIXED_PORT PAUSED LESS_SECURE", order());
    }
}
