package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.Switch;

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
        grant();
        idle(30_000L);
        assertAccessShown(true);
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
