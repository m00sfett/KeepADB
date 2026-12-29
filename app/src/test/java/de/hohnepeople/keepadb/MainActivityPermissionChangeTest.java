package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Looper;
import android.view.View;
import android.widget.Switch;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAppWidgetManager;

import java.time.Duration;

/**
 * #1342: an external {@code pm grant} or {@code pm revoke} of WRITE_SECURE_SETTINGS reaches the
 * home screen that stays visible, and neither changes Wifi-ADB nor the Keep-Alive preference.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainActivityPermissionChangeTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private final KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(false);
    private ActivityController<MainActivity> controller;

    @Before
    public void setUp() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting(context);
        KeepADBPreferences.setAppLanguage(context, "en");
        KeepADB.setGatewayForTesting(gateway);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
        revoke();
    }

    @After
    public void tearDown() {
        if (controller != null) controller.close();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
    }

    @Test
    public void grantAndRevocationReachTheSameVisibleScreen() {
        open();
        assertAccessShown(false);

        grant();
        idle(MainActivity.PERMISSION_CHECK_INTERVAL_MS);
        assertAccessShown(true);

        revoke();
        idle(MainActivity.PERMISSION_CHECK_INTERVAL_MS);
        assertAccessShown(false);
        assertNothingSwitched(false);
    }

    @Test
    public void grantWithKeepAliveOnWritesNothing() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        open();

        grant();
        idle(MainActivity.PERMISSION_CHECK_INTERVAL_MS);

        assertAccessShown(true);
        assertNothingSwitched(true);
    }

    @Test
    public void missingPermissionStaysShownWithoutAGrant() {
        open();
        idle(MainActivity.PERMISSION_CHECK_WINDOW_MS);
        assertAccessShown(false);
        assertNothingSwitched(false);
    }

    @Test
    public void pausedScreenDoesNotCheckAndResumeShowsTheGrant() {
        open();
        controller.pause();
        // Touches delivered late must not restart the checks either.
        controller.get().onUserInteraction();
        grant();
        idle(MainActivity.PERMISSION_CHECK_INTERVAL_MS * 2);
        assertAccessShown(false);

        controller.resume();
        assertAccessShown(true);

        revoke();
        idle(MainActivity.PERMISSION_CHECK_INTERVAL_MS);
        assertAccessShown(false);
    }

    @Test
    public void relaunchShowsTheRealPermission() {
        open();
        controller.close();
        grant();
        open();
        assertAccessShown(true);
    }

    @Test
    public void checksEndWithTheWindowAndATouchStartsThemAgain() {
        open();
        // Past the window, and between two of the timer section's 30-second redraws.
        idle(MainActivity.PERMISSION_CHECK_WINDOW_MS + 5_000L);
        grant();
        idle(MainActivity.PERMISSION_CHECK_INTERVAL_MS * 2);
        assertAccessShown(false);

        controller.get().onUserInteraction();
        assertAccessShown(false); // not in the middle of the touch
        idle(0);
        assertAccessShown(true);
    }

    @Test
    public void untouchedScreenStillFollowsAfterTheWindow() {
        open();
        idle(MainActivity.PERMISSION_CHECK_WINDOW_MS + 5_000L);
        ShadowAppWidgetManager widgets = shadowOf(AppWidgetManager.getInstance(context));
        widgets.setAlwaysRecreateViewsDuringUpdate(true);
        int id = widgets.createWidget(KeepADBWidget.class, R.layout.widget_keepadb);
        idle(0);
        View before = widgets.getViewFor(id);
        grant();
        idle(30_000L);
        assertAccessShown(true);
        View after = widgets.getViewFor(id);
        assertNotSame(before, after);
        idle(30_000L);
        assertSame("unchanged permission must not refresh widgets on every tick",
                after, widgets.getViewFor(id));
    }

    @Test
    @Config(sdk = 31)
    public void pilot1351TrustedWifiAfterGrantDoesNotClaimWifiIsMissing() {
        String reason = waitingReasonAfterExternalGrant(true);
        assertFalse("Expected a visible, non-empty reason", reason.trim().isEmpty());
        assertFalse("Connected to trusted Wi-Fi, actual reason: " + reason,
                context.getString(R.string.home_reason_waiting).equals(reason));
        assertEquals(context.getString(R.string.notification_text_disabled_keepalive_waiting), reason);
        TextView action = controller.get().findViewById(R.id.status_action);
        assertEquals(View.VISIBLE, action.getVisibility());
        assertEquals(context.getString(R.string.plugin_request_wifi_adb_on), action.getText().toString());
        assertTrue(action.hasOnClickListeners());
    }

    @Test
    @Config(sdk = 31)
    public void pilot1351OfflineAfterGrantKeepsWifiExplanation() {
        assertEquals(context.getString(R.string.home_reason_waiting),
                waitingReasonAfterExternalGrant(false));
        assertEquals(View.GONE, controller.get().findViewById(R.id.status_action).getVisibility());
    }

    @Test
    @Config(sdk = 31)
    public void trustedWifiActionEnablesOnlyOnExplicitClick() {
        waitingReasonAfterExternalGrant(true);
        assertTrue(controller.get().findViewById(R.id.status_action).performClick());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(java.util.List.of(Boolean.TRUE), gateway.writes);
    }

    private String waitingReasonAfterExternalGrant(boolean connected) {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADB.recordExplicitIntent(context, true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> connected);
        if (connected) {
            String bssid = "aa:bb:cc:dd:ee:ff";
            KeepADBTrustedNetwork.addBssid(context, bssid, "Home");
            WifiManager wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
            shadowOf(wifi).setConnectionInfo(new WifiInfo.Builder().setBssid(bssid).build());
        }
        open();
        assertAccessShown(false);
        grant();
        idle(MainActivity.PERMISSION_CHECK_INTERVAL_MS);
        assertAccessShown(true);
        assertNothingSwitched(true);
        assertEquals(connected, KeepADBService.isWifiConnected(context));
        if (connected) {
            assertEquals(KeepADBTrustedNetwork.Decision.TRUSTED_ACCESS_POINT,
                    KeepADBTrustedNetwork.evaluateCurrent(context));
        }
        assertEquals(KeepADB.State.OFF_KEEP_ALIVE_WAITING, KeepADB.getState(context));
        assertEquals(View.VISIBLE, controller.get().findViewById(R.id.status_reason_row).getVisibility());
        TextView reason = controller.get().findViewById(R.id.status_reason);
        return reason.getText().toString();
    }

    private void open() {
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        assertFalse("the home screen must not hand over to the assistant",
                controller.get().isFinishing());
    }

    private void grant() {
        shadowOf((Application) context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
    }

    private void revoke() {
        shadowOf((Application) context).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
    }

    private static void idle(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    private void assertAccessShown(boolean granted) {
        MainActivity activity = controller.get();
        assertEquals(granted ? View.GONE : View.VISIBLE,
                activity.findViewById(R.id.warning_system).getVisibility());
        assertEquals(granted, activity.findViewById(R.id.toggle).isEnabled());
        assertEquals(granted, activity.findViewById(R.id.keep_alive_toggle).isEnabled());
        assertFalse(((Switch) activity.findViewById(R.id.toggle)).isChecked());
    }

    private void assertNothingSwitched(boolean keepAlive) {
        assertTrue("no Wifi-ADB write: " + gateway.writes, gateway.writes.isEmpty());
        assertEquals(keepAlive, KeepADBPreferences.isKeepAliveEnabled(context));
    }
}
