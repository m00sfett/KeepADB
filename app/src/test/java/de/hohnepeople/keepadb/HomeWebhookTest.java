package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;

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
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h800dp-mdpi")
public class HomeWebhookTest {
    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();
    @Rule public final KeepADBRegisterClientResetRule register = new KeepADBRegisterClientResetRule();

    private static final String URL = "https://example.com/secret";
    private final Application app = RuntimeEnvironment.getApplication();
    private ActivityController<MainActivity> home;

    @Before
    public void setUp() {
        KeepADBPreferences.setAppLanguage(app, "en");
        KeepADBEndpointCoordinator.setWorkerStarterForTesting(worker -> { });
    }

    @After
    public void tearDown() {
        if (home != null) home.pause().stop().destroy();
        KeepADBEndpointCoordinator.setWorkerStarterForTesting(null);
        KeepADBEndpointCoordinator.setReachabilityProbeForTesting(null);
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADB.resetForTesting(app);
    }

    @Test
    public void configuredStatusReservesAtLeastTwoLines() {
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        open();
        TextView status = (TextView) view(R.id.home_webhook_status);
        status.measure(View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertTrue("configured status reserves at least two lines",
                status.getMeasuredHeight() >= 2 * status.getLineHeight());
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void statusHeightStaysStableAcrossOutcomesAtDifferentWidthsAndTextSizes() {
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        open();
        TextView status = (TextView) view(R.id.home_webhook_status);
        for (int width : new int[] {120, 200}) {
            for (float size : new float[] {14, 28}) {
                status.setTextSize(size);
                int height = -1;
                for (String text : new String[] {
                        "Off · last reported: never", "On · last reported: failed",
                        "On · last reported: 12/31/26, 11:59 PM",
                        "Off · last reported: 1/1/27, 1:01 AM",
                        KeepADBWebhookStatusText.homeStatus(home.get(), false,
                                WebhookReportPrefs.WEBHOOK_STATUS_DEREGISTERED, "12/31/26, 11:59 PM")}) {
                    status.setText(text);
                    status.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    if (height < 0) height = status.getMeasuredHeight();
                    assertEquals("width=" + width + " size=" + size + " text=" + text,
                            height, status.getMeasuredHeight());
                    assertTrue(status.getLayout().getHeight() <= status.getMeasuredHeight());
                }
            }
        }
    }

    @Test
    public void configuredStatusShowsOffAndLastOutcomeWithoutAddresses() {
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        KeepADBPreferences.setAppPrivacyEnabled(app, false);
        open();
        assertStatus("Off · last reported: never");
        WebhookReportPrefs.setWebhookReportSnapshot(app, URL, "192.0.2.2:1234",
                WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS, true);
        RegisterStateNotifier.notifyChanged(app);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(status().startsWith("Off · last reported: "));
        assertFalse(status().endsWith("never"));
        assertFalse(status().contains("192.0.2.2"));
        assertFalse(status().contains(URL));

        WebhookReportPrefs.setWebhookLastReportStatus(app, WebhookReportPrefs.WEBHOOK_STATUS_FAILED);
        RegisterStateNotifier.notifyChanged(app);
        shadowOf(Looper.getMainLooper()).idle();
        assertStatus("Off · last reported: failed");
    }

    @Test
    public void dismissedSetupStaysHiddenAcrossRecreationButAConfiguredTargetStillShows() {
        KeepADBPreferences.setRegisterWebhookUrl(app, "invalid");
        open();
        assertTrue(view(R.id.home_webhook_dismiss).isShown());
        view(R.id.home_webhook_dismiss).performClick();
        assertFalse(view(R.id.home_webhook).isShown());
        home.recreate();
        assertFalse(view(R.id.home_webhook).isShown());

        home.pause().stop();
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        home.restart().start().resume().visible();
        assertStatus("Off · last reported: never");
        assertFalse(view(R.id.home_webhook_dismiss).isShown());

        home.pause().stop();
        KeepADBPreferences.setRegisterWebhookUrl(app, null);
        home.restart().start().resume().visible();
        assertFalse(view(R.id.home_webhook).isShown());

        Intent intent = SettingsActivity.entryIntent(app, "webhook");
        ActivityController<SettingsActivity> settings =
                Robolectric.buildActivity(SettingsActivity.class, intent).setup();
        ((Switch) settings.get().findViewById(R.id.settings_webhook_show_home_setup)).performClick();
        settings.pause().stop().destroy();
        home.pause().stop().restart().start().resume().visible();
        assertTrue(view(R.id.home_webhook_dismiss).isShown());
    }

    @Test
    public void oldWebhookShortcutStaysStoredUntilThreeOtherActionsAreChosen() {
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        KeepADBPreferences.setHomeShortcuts(app, "timer,webhook,diagnostics");
        assertEquals(List.of(HomeShortcut.TIMER, HomeShortcut.DIAGNOSTICS), HomeShortcuts.selected(app));
        assertFalse(HomeShortcuts.offered(app).contains(HomeShortcut.WEBHOOK));
        HomeShortcuts.move(app, HomeShortcut.DIAGNOSTICS, -1);
        assertEquals("diagnostics,webhook,timer", KeepADBPreferences.getHomeShortcuts(app));
        HomeShortcuts.remove(app, HomeShortcut.TIMER);
        assertTrue(HomeShortcuts.add(app, HomeShortcut.PROTECTION));
        assertEquals("diagnostics,webhook,protection", KeepADBPreferences.getHomeShortcuts(app));
        assertTrue(HomeShortcuts.add(app, HomeShortcut.PAIR_PC));
        assertEquals("diagnostics,protection,pair_pc", KeepADBPreferences.getHomeShortcuts(app));
    }

    @Test
    public void cleartextEnableCancelsCleanlyAndRequiresConfirmationAgain() {
        KeepADBPreferences.setRegisterWebhookUrl(app, "http://example.com/secret");
        open();
        Switch toggle = (Switch) view(R.id.home_webhook_toggle);
        toggle.performClick();
        assertFalse(toggle.isChecked());
        ShadowAlertDialog.getLatestAlertDialog().cancel();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(app));
        toggle.performClick();
        assertFalse(toggle.isChecked());
        ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                .performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(KeepADBPreferences.isRegisterWebhookEnabled(app));
        assertTrue(toggle.isChecked());
        assertStatus("On · last reported: never");
        toggle.performClick();
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(app));
        assertFalse(toggle.isChecked());
    }

    @Test
    public void httpsSwitchReportsAndWithdrawsThroughTheExistingTransport() {
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBEndpointCoordinator.setReachabilityProbeForTesting((host, port, timeout) -> true);
        open();
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.0.2.2", 1234, 1L);

        Switch toggle = (Switch) view(R.id.home_webhook_toggle);
        toggle.performClick();
        KeepADBRegisterClientResetRule.awaitIdle();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(toggle.isChecked());
        assertEquals(1, transport.getRequestCount());
        assertEquals("POST", transport.getLastRequest().method);
        assertEquals(URL, transport.getLastRequest().url);
        assertTrue(status().startsWith("On · last reported: "));
        assertFalse(status().endsWith("never"));

        toggle.performClick();
        KeepADBRegisterClientResetRule.awaitIdle();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(toggle.isChecked());
        assertEquals(2, transport.getRequestCount());
        assertEquals("DELETE", transport.getLastRequest().method);
        assertEquals(URL, transport.getLastRequest().url);
        assertTrue(status().startsWith("Off · registration withdrawn: "));
    }

    @Test
    public void anObscuredTapCannotChangeSyncOrOpenAConfirmation() {
        KeepADBPreferences.setRegisterWebhookUrl(app, "http://example.com/secret");
        open();
        Switch toggle = (Switch) view(R.id.home_webhook_toggle);
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(now, now, action, 1,
                    new MotionEvent.PointerProperties[] {new MotionEvent.PointerProperties()},
                    new MotionEvent.PointerCoords[] {new MotionEvent.PointerCoords()},
                    0, 0, 1f, 1f, 0, 0, 0, MotionEvent.FLAG_WINDOW_IS_OBSCURED);
            toggle.dispatchTouchEvent(event);
            event.recycle();
        }
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(toggle.isChecked());
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(app));
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    @Test
    public void replacingTheTargetWhileConfirmingDoesNotEnableTheReplacement() {
        KeepADBPreferences.setRegisterWebhookUrl(app, "http://example.com/secret");
        open();
        Switch toggle = (Switch) view(R.id.home_webhook_toggle);
        toggle.performClick();
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                .performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(toggle.isChecked());
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(app));
        assertEquals(URL, KeepADBPreferences.getRegisterWebhookUrl(app));
    }

    @Test
    public void changingTargetDoesNotAttributePreviousSuccessToNewAddress() {
        WebhookReportPrefs.setWebhookReportSnapshot(app, URL, "192.0.2.2:1234",
                WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS, true);
        KeepADBPreferences.setRegisterWebhookUrl(app, "https://example.com/new");
        open();
        assertStatus("Off · last reported: never");
    }

    @Test
    public void changingTargetDoesNotCarryOverFailure() {
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        WebhookReportPrefs.setWebhookLastReportStatus(app, WebhookReportPrefs.WEBHOOK_STATUS_FAILED);
        KeepADBPreferences.setRegisterWebhookUrl(app, "https://example.com/new");
        open();
        assertStatus("Off · last reported: never");
    }

    @Test
    public void changingTargetDoesNotCarryOverWithdrawal() {
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        WebhookReportPrefs.recordWithdrawal(app, URL);
        KeepADBPreferences.setRegisterWebhookUrl(app, "https://example.com/new");
        open();
        assertStatus("Off · last reported: never");
    }

    @Test
    public void withdrawalArrivingDuringReadCannotMakeAnOldFailureBelongToANewTarget() {
        String next = "https://example.com/new";
        KeepADBPreferences.setRegisterWebhookUrl(app, next);
        WebhookReportPrefs.setWebhookLastReportStatus(app, WebhookReportPrefs.WEBHOOK_STATUS_FAILED, URL);
        java.util.concurrent.atomic.AtomicBoolean delivered = new java.util.concurrent.atomic.AtomicBoolean();
        ContextWrapper racing = new ContextWrapper(app) {
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                SharedPreferences prefs = super.getSharedPreferences(name, mode);
                return (SharedPreferences) java.lang.reflect.Proxy.newProxyInstance(
                        SharedPreferences.class.getClassLoader(), new Class<?>[]{SharedPreferences.class},
                        (proxy, method, args) -> {
                            Object result = method.invoke(prefs, args);
                            // Commit exactly between the first read and any subsequent read.
                            if (delivered.compareAndSet(false, true)) {
                                WebhookReportPrefs.recordWithdrawal(app, next);
                            }
                            return result;
                        });
            }
        };
        assertEquals("Off · last reported: never", KeepADBWebhookStatusText.homeStatus(racing, false));
        assertTrue(delivered.get());
        assertTrue(KeepADBWebhookStatusText.homeStatus(app, false)
                .startsWith("Off · registration withdrawn: "));
    }

    @Test
    public void legacyFailureWithoutTargetIsNotAttributedToTheSavedAddress() {
        KeepADBPreferences.setRegisterWebhookUrl(app, URL);
        KeepADBPreferences.prefs(app).edit().putString("register_webhook_last_status", "failed")
                .remove("register_webhook_last_status_target").apply();
        assertEquals("Off · last reported: never", KeepADBWebhookStatusText.homeStatus(app, false));
    }

    @Test
    public void draggingSwitchOffStopsSyncAndDraggingOnRequiresHttpConsent() {
        KeepADBPreferences.setRegisterWebhookUrl(app, "http://example.com/hook");
        KeepADBPreferences.setRegisterWebhookEnabled(app, true);
        open();
        Switch toggle = (Switch) view(R.id.home_webhook_toggle);
        assertTrue(toggle.isChecked());
        drag(toggle);
        assertFalse(toggle.isChecked());
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(app));
        drag(toggle);
        assertFalse(toggle.isChecked());
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(app));
    }

    @Test
    public void draggingSetupVisibilityPersistsTheChoice() {
        ActivityController<SettingsActivity> settings = Robolectric.buildActivity(
                SettingsActivity.class, SettingsActivity.entryIntent(app, "webhook")).setup();
        shadowOf(Looper.getMainLooper()).idle();
        Switch hint = settings.get().findViewById(R.id.settings_webhook_show_home_setup);
        assertTrue(hint.isChecked());
        drag(hint);
        assertFalse(hint.isChecked());
        assertTrue(KeepADBPreferences.isHomeWebhookSetupDismissed(app));
        settings.pause().stop().destroy();
    }

    private static void drag(Switch toggle) {
        toggle.jumpDrawablesToCurrentState();
        toggle.draw(new android.graphics.Canvas());
        android.graphics.Rect thumb = toggle.getThumbDrawable().getBounds();
        assertFalse(thumb.isEmpty());
        long start = SystemClock.uptimeMillis();
        int direction = toggle.isChecked() ? -1 : 1;
        int[] actions = {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP};
        for (int i = 0; i < actions.length; i++) {
            MotionEvent event = MotionEvent.obtain(start, start + i * 30L, actions[i],
                    thumb.centerX() + direction * i * 20, thumb.centerY(), 0);
            toggle.dispatchTouchEvent(event);
            event.recycle();
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void open() {
        home = Robolectric.buildActivity(MainActivity.class).setup();
    }

    private View view(int id) {
        View view = home.get().findViewById(id);
        assertNotNull(app.getResources().getResourceEntryName(id), view);
        return view;
    }

    private String status() {
        return ((TextView) view(R.id.home_webhook_status)).getText().toString();
    }

    private void assertStatus(String value) {
        assertTrue(view(R.id.home_webhook).isShown());
        assertEquals(value, status());
    }
}
