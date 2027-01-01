package de.hohnepeople.keepadb;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Switch;
import de.hohnepeople.keepadb.selfpair.FixedPortResult;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainActivityWarningInteractionTest {
    @Rule public final KeepADBNetworkResetRule networkReset = new KeepADBNetworkResetRule();
    private final Context context = RuntimeEnvironment.getApplication();
    @Before public void setUp() {
        context.getSharedPreferences("keepadb_prefs", 0).edit().clear().commit();
        KeepADBRegisterClient.setHttpTransport(new KeepADBFakeHttpTransport(true));
        KeepADB.resetForTesting(context);
        KeepADBForceMode.resetForTesting();
        KeepADBForceMode.setClockForTesting(new KeepADBForceTestSupport.TestClock());
        KeepADBOnboarding.setAutoStartEnabledForTesting(false);
        KeepADBPreferences.setAppLanguage(context, "en");
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS, android.Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), true);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
    }
    @After public void tearDown() {
        KeepADBRegisterClient.resetHttpTransport();
        KeepADBOnboarding.setAutoStartEnabledForTesting(true);
        KeepADBForceMode.resetForTesting();
        KeepADB.resetForTesting();
        context.getSharedPreferences("keepadb_prefs", 0).edit().clear().commit();
    }
    private ActivityController<MainActivity> open() {
        return Robolectric.buildActivity(MainActivity.class).setup();
    }
    private void close(MainActivity activity, int card) {
        View warning = activity.findViewById(card);
        View hide = warning.findViewById(R.id.home_warning_dismiss);
        assertFalse("not in the collapsed row", hide.isShown());
        warning.findViewById(R.id.warning_row).performClick();
        assertEquals(View.VISIBLE, warning.findViewById(R.id.warning_details).getVisibility());
        assertEquals(View.VISIBLE, hide.getVisibility());
        assertEquals("Hide", ((Button) hide).getText().toString());
        hide.performClick();
    }
    @Test public void failedPortWarningOffersContextualReport() {
        context.getSharedPreferences("keepadb_prefs", 0).edit()
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED, true).commit();
        MainActivity activity = open().get();
        View card = activity.findViewById(R.id.warning_fixed_port);
        assertEquals(View.VISIBLE, card.getVisibility());
        card.findViewById(R.id.warning_row).performClick();
        View report = card.findViewWithTag("context_report");
        assertNotNull(report);
        report.performClick();
        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertEquals(KeepADBContextReport.PORT, intent.getStringExtra(KeepADBContextReport.EXTRA));
    }

    private boolean visible(MainActivity activity, int id) {
        return activity.findViewById(id).getVisibility() == View.VISIBLE;
    }
    @Test public void closeKeepsTriangleUndoRestoresAndRotationKeepsAcknowledgment() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        ActivityController<MainActivity> controller = open();
        MainActivity activity = controller.get();
        assertEquals(1, KeepADBWarningState.observe(context).security().size());
        assertEquals("Security warnings: 1 active reason",
                activity.findViewById(R.id.btn_security_warnings).getContentDescription());
        assertTrue(visible(activity, R.id.warning_less_secure));
        close(activity, R.id.warning_less_secure);
        assertFalse(visible(activity, R.id.warning_less_secure));
        assertTrue(visible(activity, R.id.btn_security_warnings));
        assertTrue(visible(activity, R.id.warning_feedback));
        assertTrue(activity.findViewById(R.id.warning_feedback_text).hasFocus());
        Bundle state = new Bundle();
        controller.saveInstanceState(state).pause().stop().destroy();
        activity = Robolectric.buildActivity(MainActivity.class).create(state).start().resume().visible().get();
        assertFalse(visible(activity, R.id.warning_less_secure));
        assertTrue(visible(activity, R.id.warning_feedback));
        activity.findViewById(R.id.warning_undo).performClick();
        assertTrue(visible(activity, R.id.warning_less_secure));
        assertEquals("restored collapsed", View.GONE, activity.findViewById(R.id.warning_less_secure)
                .findViewById(R.id.warning_details).getVisibility());
        assertFalse(visible(activity, R.id.warning_feedback));
    }
    /** #1466 (W-3, O-1): the details of a critical warning offer no way to hide it. */
    @Test public void criticalWarningsOfferNoHide() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        context.getSharedPreferences("keepadb_prefs", 0).edit()
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED, true).commit();
        MainActivity activity = open().get();
        for (int card : new int[] {R.id.warning_system, R.id.warning_fixed_port}) {
            activity.findViewById(card).findViewById(R.id.warning_row).performClick();
            assertEquals(View.GONE, activity.findViewById(card)
                    .findViewById(R.id.home_warning_dismiss).getVisibility());
        }
    }
    /** #889 (s20 beta test): the bar after closing a card goes away by itself. */
    @Test public void feedbackBarExpiresAfterItsTimeoutAndTheCardStaysClosed() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        MainActivity activity = open().get();
        close(activity, R.id.warning_less_secure);
        assertTrue(visible(activity, R.id.warning_feedback));

        org.robolectric.shadows.ShadowLooper.idleMainLooper(
                MainActivity.WARNING_FEEDBACK_TIMEOUT_MS - 1_000, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertTrue("still there before the timeout", visible(activity, R.id.warning_feedback));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
                1_000, java.util.concurrent.TimeUnit.MILLISECONDS);

        assertFalse(visible(activity, R.id.warning_feedback));
        assertFalse("the card stays closed", visible(activity, R.id.warning_less_secure));
        assertTrue(visible(activity, R.id.btn_security_warnings));
    }
    private static void drag(View view, float dx, float dy, long stepMs) {
        long t = android.os.SystemClock.uptimeMillis();
        float x = 10f, y = 10f;
        view.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
        for (int step = 1; step <= 5; step++) {
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + step * stepMs,
                    android.view.MotionEvent.ACTION_MOVE, x + dx * step / 5f, y + dy * step / 5f, 0));
        }
        view.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 6 * stepMs,
                android.view.MotionEvent.ACTION_UP, x + dx, y + dy, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
    }
    /** #906: swiping the bar sideways removes it before its timeout; the card stays closed. */
    @Test public void swipingTheFeedbackBarAwayDismissesItEarlyAndKeepsTheCardClosed() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        MainActivity activity = open().get();
        close(activity, R.id.warning_less_secure);
        View bar = activity.findViewById(R.id.warning_feedback);
        bar.layout(0, 0, 400, 200);
        drag(bar, 300f, 0f, 40L);
        assertFalse(visible(activity, R.id.warning_feedback));
        assertFalse("the card stays closed", visible(activity, R.id.warning_less_secure));
        assertTrue("no mute was recorded", KeepADBWarningState.observe(context).security()
                .contains(KeepADBWarningState.Reason.PROTECTION_ALL_WIFI));
        // Hidden again, the bar is back in place for the next closed card.
        assertEquals(0f, bar.getTranslationX(), 0f);
        assertEquals(1f, bar.getAlpha(), 0f);
    }
    /** #906 counterexamples: a vertical scroll or a short drag leaves the bar in place. */
    @Test public void verticalOrShortDragsDoNotDismissTheFeedbackBar() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        MainActivity activity = open().get();
        close(activity, R.id.warning_less_secure);
        View bar = activity.findViewById(R.id.warning_feedback);
        bar.layout(0, 0, 400, 200);
        drag(bar, 0f, 300f, 40L);
        assertTrue("vertical", visible(activity, R.id.warning_feedback));
        drag(bar, 60f, 0f, 200L);
        assertTrue("short sideways drag", visible(activity, R.id.warning_feedback));
        assertEquals(0f, bar.getTranslationX(), 0.5f);
    }
    private static void touch(View view, int action, float x, long t) {
        view.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, action, x, 10f, 0));
    }
    /** Two closable cards: "less secure" (all Wi-Fi networks) and "limited" (battery). */
    private MainActivity openWithTwoClosableCards() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), false);
        MainActivity activity = open().get();
        assertTrue(visible(activity, R.id.warning_less_secure));
        assertTrue(visible(activity, R.id.warning_limited));
        return activity;
    }
    /** #906 review: a swipe-out still animating must not dismiss the bar of a card closed meanwhile. */
    @Test public void runningSwipeOutDoesNotDismissTheBarOfANewlyClosedCard() {
        MainActivity activity = openWithTwoClosableCards();
        close(activity, R.id.warning_less_secure);
        View bar = activity.findViewById(R.id.warning_feedback);
        bar.layout(0, 0, 400, 200);
        long t = android.os.SystemClock.uptimeMillis();
        touch(bar, android.view.MotionEvent.ACTION_DOWN, 10f, t);
        touch(bar, android.view.MotionEvent.ACTION_MOVE, 160f, t + 40);
        touch(bar, android.view.MotionEvent.ACTION_MOVE, 310f, t + 80);
        touch(bar, android.view.MotionEvent.ACTION_UP, 310f, t + 120);
        close(activity, R.id.warning_limited);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertTrue("the new card's bar stays", visible(activity, R.id.warning_feedback));
        assertEquals(activity.getString(R.string.warnings_closed,
                        activity.getString(R.string.home_warning_limited_title)),
                ((android.widget.TextView) activity.findViewById(R.id.warning_feedback_text)).getText().toString());
        assertEquals(0f, bar.getTranslationX(), 0f);
        assertEquals(1f, bar.getAlpha(), 0f);
    }
    /** #906 review: when the timeout hides the bar mid-drag, the rest of the gesture leaves no offset. */
    @Test public void timeoutDuringADragLeavesNoOffsetForTheNextBar() {
        MainActivity activity = openWithTwoClosableCards();
        close(activity, R.id.warning_less_secure);
        View bar = activity.findViewById(R.id.warning_feedback);
        bar.layout(0, 0, 400, 200);
        long t = android.os.SystemClock.uptimeMillis();
        touch(bar, android.view.MotionEvent.ACTION_DOWN, 10f, t);
        touch(bar, android.view.MotionEvent.ACTION_MOVE, 80f, t + 40);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
                MainActivity.WARNING_FEEDBACK_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertFalse(visible(activity, R.id.warning_feedback));
        touch(bar, android.view.MotionEvent.ACTION_MOVE, 200f, t + 80);
        touch(bar, android.view.MotionEvent.ACTION_UP, 200f, t + 120);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(0f, bar.getTranslationX(), 0f);
        close(activity, R.id.warning_limited);
        assertTrue(visible(activity, R.id.warning_feedback));
        assertEquals(0f, bar.getTranslationX(), 0f);
        assertEquals(1f, bar.getAlpha(), 0f);
    }
    /** #906: screen-reader users get an equivalent "Dismiss" action. */
    @Test public void feedbackBarOffersAnAccessibleDismissAction() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        MainActivity activity = open().get();
        close(activity, R.id.warning_less_secure);
        View bar = activity.findViewById(R.id.warning_feedback);
        android.view.accessibility.AccessibilityNodeInfo info = bar.createAccessibilityNodeInfo();
        assertTrue(info.isDismissable());
        assertTrue(info.getActionList().contains(
                android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS));
        assertTrue(bar.performAccessibilityAction(
                android.view.accessibility.AccessibilityNodeInfo.ACTION_DISMISS, null));
        assertFalse(visible(activity, R.id.warning_feedback));
        assertFalse(visible(activity, R.id.warning_less_secure));
    }
    @Test public void triangleActivatesOnFirstTouchAfterReturningFocusAndClosingAnotherCard() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        ActivityController<MainActivity> controller = open();
        MainActivity activity = controller.get();
        View triangle = activity.findViewById(R.id.btn_security_warnings);
        triangle.performClick();
        assertEquals(WarningsActivity.class.getName(), shadowOf(activity)
                .getNextStartedActivity().getComponent().getClassName());
        controller.pause().stop().start().resume();
        shadowOf(android.os.Looper.getMainLooper()).idle();
        close(activity, R.id.warning_less_secure);
        assertFalse("the feedback owns focus before the next triangle touch", triangle.hasFocus());
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
                android.view.MotionEvent.ACTION_DOWN, triangle.getWidth() / 2f,
                triangle.getHeight() / 2f, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 10,
                android.view.MotionEvent.ACTION_UP, triangle.getWidth() / 2f,
                triangle.getHeight() / 2f, 0);
        try {
            triangle.dispatchTouchEvent(down);
            triangle.dispatchTouchEvent(up);
            shadowOf(android.os.Looper.getMainLooper()).idle();
            Intent opened = shadowOf(activity).getNextStartedActivity();
            assertNotNull("one touch must activate, rather than only take focus", opened);
            assertEquals(WarningsActivity.class.getName(), opened.getComponent().getClassName());
        } finally {
            down.recycle();
            up.recycle();
            controller.pause().stop().destroy();
        }
    }

    @Test public void forceCannotBeHiddenAndItsSettingsPathRemainsAccessible() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        MainActivity activity = open().get();
        activity.findViewById(R.id.force_warning_panel).findViewById(R.id.warning_row).performClick();
        assertNull(findButton(activity.findViewById(R.id.force_warning_panel), "Hide"));
        assertTrue(visible(activity, R.id.btn_security_warnings));
        activity.findViewById(R.id.btn_security_warnings).performClick();
        Intent listIntent = shadowOf(activity).getNextStartedActivity();
        assertEquals(WarningsActivity.class.getName(), listIntent.getComponent().getClassName());
        WarningsActivity list = Robolectric.buildActivity(WarningsActivity.class, listIntent).setup().get();
        Button review = findButton((ViewGroup) list.findViewById(android.R.id.content),
                list.getString(R.string.home_warning_action_review));
        assertNotNull(review);
        // #897 (Codex review): the reused card hides its close button here; forward focus must
        // not point at it.
        assertEquals(View.NO_ID, review.getNextFocusForwardId());
        review.performClick();
        Intent target = shadowOf(list).getNextStartedActivity();
        assertEquals(ProtectionActivity.class.getName(), target.getComponent().getClassName());
        assertTrue(target.getBooleanExtra(ProtectionActivity.EXTRA_FOCUS_FORCE, false));
    }
    @Test public void singleReasonMuteRemovesTriangleAndCanBeRestoredViaSettings() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        MainActivity activity = open().get();
        close(activity, R.id.warning_less_secure);
        activity.findViewById(R.id.warning_mute).performClick();
        assertFalse(visible(activity, R.id.btn_security_warnings));
        assertFalse(visible(activity, R.id.warning_less_secure));
        Intent intent = new Intent(context, WarningsActivity.class).putExtra(WarningsActivity.EXTRA_MUTES, true);
        WarningsActivity settings = Robolectric.buildActivity(WarningsActivity.class, intent).setup().get();
        Switch details = findSwitch((ViewGroup) settings.findViewById(android.R.id.content),
                settings.getString(R.string.network_mode_option_all_wifi));
        assertNotNull(details);
        assertTrue(details.isChecked());
        details.performClick();
        assertTrue(KeepADBWarningState.observe(context).visible.contains(KeepADBWarningState.Card.LESS_SECURE));
        assertTrue(KeepADBWarningState.observe(context).security().contains(KeepADBWarningState.Reason.PROTECTION_ALL_WIFI));
    }
    /** #905: the multi-reason mute dialog keeps the dialog inset for its list and primary button. */
    @Test public void muteDialogKeepsTheDialogInsetOnBothSides() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://localhost/register/test");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        MainActivity activity = open().get();
        close(activity, R.id.warning_less_secure);
        activity.findViewById(R.id.warning_mute).performClick();
        android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull("two reasons open the choice dialog", dialog);
        Button apply = findButton((ViewGroup) dialog.getWindow().getDecorView(),
                activity.getString(R.string.warnings_mute_selected));
        assertNotNull(apply);
        View content = (View) apply.getParent();
        int inset = (int) (24 * activity.getResources().getDisplayMetrics().density);
        assertEquals(inset, content.getPaddingLeft());
        assertEquals(inset, content.getPaddingRight());
    }
    /** #1047: the mute choice is tracked and dismissed with the activity (no WindowLeaked). */
    @Test public void muteDialogIsDismissedWhenTheActivityIsDestroyed() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://localhost/register/test");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        ActivityController<MainActivity> controller = open();
        MainActivity activity = controller.get();
        close(activity, R.id.warning_less_secure);
        activity.findViewById(R.id.warning_mute).performClick();
        android.app.AlertDialog dialog = activity.getActiveWarningMuteDialog();
        assertNotNull("two reasons open the tracked choice dialog", dialog);
        assertTrue(dialog.isShowing());

        controller.pause().stop().destroy();

        assertFalse("destroying the activity dismisses the dialog", dialog.isShowing());
        assertNull(activity.getActiveWarningMuteDialog());
    }
    @Test public void headerCountAndListContainEverySecurityReason() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        // Enable the warning without triggering register traffic from an activity resume.
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://localhost/register/test");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        KeepADBWarningState.Snapshot snapshot = KeepADBWarningState.observe(context);
        assertEquals(4, snapshot.security().size());
        assertEquals(3, snapshot.visible.size());
        MainActivity activity = open().get();
        assertEquals("Security warnings: 4 active reasons",
                activity.findViewById(R.id.btn_security_warnings).getContentDescription());
        activity.findViewById(R.id.btn_security_warnings).performClick();
        Intent listIntent = shadowOf(activity).getNextStartedActivity();
        WarningsActivity list = Robolectric.buildActivity(WarningsActivity.class, listIntent).setup().get();
        assertEquals(4, countButtons((ViewGroup) list.findViewById(android.R.id.content),
                list.getString(R.string.home_warning_action_review)));
        assertNull(findButton((ViewGroup) list.findViewById(android.R.id.content),
                list.getString(R.string.force_action_end)));
        // The triangle's reason set is independent of dismissal.
        assertTrue(KeepADBWarningState.dismiss(context, KeepADBWarningState.Card.LESS_SECURE, snapshot));
        assertEquals(4, KeepADBWarningState.observe(context).security().size());
    }
    /** #1466 (W-1): the screen follows the order, also when "all Wi-Fi networks" comes and goes. */
    @Test public void everyWarningIsOnTheScreenInItsOrder() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), false);
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://localhost/register/test");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        context.getSharedPreferences("keepadb_prefs", 0).edit()
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED, true).commit();
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        ActivityController<MainActivity> controller = open();
        java.util.List<Integer> ordinary = java.util.List.of(R.id.force_warning_panel,
                R.id.warning_fixed_port, R.id.warning_less_secure, R.id.warning_limited);
        assertEquals(ordinary, visibleWarnings(controller.get()));

        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        controller.pause().resume();
        assertEquals(java.util.List.of(R.id.force_warning_panel, R.id.warning_less_secure,
                R.id.warning_fixed_port, R.id.warning_limited), visibleWarnings(controller.get()));

        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        controller.pause().resume();
        assertEquals(ordinary, visibleWarnings(controller.get()));
    }
    private static java.util.List<Integer> visibleWarnings(MainActivity activity) {
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        View feedback = activity.findViewById(R.id.warning_feedback);
        ViewGroup parent = (ViewGroup) feedback.getParent();
        for (int i = 0; i < parent.indexOfChild(feedback); i++) {
            if (parent.getChildAt(i).getVisibility() == View.VISIBLE) ids.add(parent.getChildAt(i).getId());
        }
        return ids;
    }
    // ---- #1466 (W-5): the open fixed port and the current network ----

    private static final String BSSID = "02:11:22:33:44:55";
    private void connectToCafe() {
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        shadowOf((android.net.wifi.WifiManager) context.getSystemService(Context.WIFI_SERVICE))
                .setConnectionInfo(new android.net.wifi.WifiInfo.Builder()
                        .setSsid("CafeWifi".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .setBssid(BSSID).build());
        KeepADBPreferences.setKeepAliveEnabled(context, true);
    }
    private String title(MainActivity activity, int card) {
        return ((android.widget.TextView) activity.findViewById(card)
                .findViewById(R.id.home_warning_title)).getText().toString();
    }
    private Intent act(MainActivity activity, int card) {
        activity.findViewById(card).findViewById(R.id.home_warning_action).performClick();
        return shadowOf(activity).getNextStartedActivity();
    }
    private static String texts(View view) {
        StringBuilder text = new StringBuilder().append(view.getContentDescription()).append('\n');
        if (view instanceof android.widget.TextView) text.append(((android.widget.TextView) view).getText());
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                text.append(texts(((ViewGroup) view).getChildAt(i)));
            }
        }
        return text.toString();
    }
    @Test public void theOpenFixedPortLeadsToItsSettingsAndOffersNoHide() {
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
        ActivityController<MainActivity> controller = open();
        MainActivity activity = controller.get();
        assertTrue(visible(activity, R.id.warning_fixed_port_active));
        assertEquals("Unencrypted fixed port is open", title(activity, R.id.warning_fixed_port_active));
        Intent settings = act(activity, R.id.warning_fixed_port_active);
        assertEquals(SettingsActivity.class.getName(), settings.getComponent().getClassName());
        assertTrue(settings.getBooleanExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, false));

        View card = activity.findViewById(R.id.warning_fixed_port_active);
        card.findViewById(R.id.warning_info).performClick();
        assertTrue(texts(card).contains("runs without encryption"));
        assertEquals(View.GONE, card.findViewById(R.id.home_warning_dismiss).getVisibility());

        KeepADBFixedPort.record(context, FixedPortResult.teardownFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR), true);
        controller.pause().resume();
        assertTrue(visible(activity, R.id.warning_fixed_port));
        assertFalse(visible(activity, R.id.warning_fixed_port_active));
    }
    @Test public void theUnknownNetworkLeadsToTheDecisionOrTheProtectionPage() {
        connectToCafe();
        MainActivity activity = open().get();
        assertEquals("Current network is unknown", title(activity, R.id.warning_network));
        assertEquals("never asked: the dialog would say expired", ProtectionActivity.class.getName(),
                act(activity, R.id.warning_network).getComponent().getClassName());

        KeepADBBlockedNetworkHistory.record(context, KeepADBNetworkIdentity.current(context),
                System.currentTimeMillis());
        assertEquals(NetworkDecisionActivity.class.getName(),
                act(activity, R.id.warning_network).getComponent().getClassName());
    }
    @Test public void theBlockedNetworkLeadsToTheProtectionPageAndOffersNoHide() {
        connectToCafe();
        assertTrue(KeepADBNetworkBlocklist.blockBssid(context, BSSID));
        MainActivity activity = open().get();
        assertEquals("Current network is blocked", title(activity, R.id.warning_network));
        assertEquals(ProtectionActivity.class.getName(),
                act(activity, R.id.warning_network).getComponent().getClassName());
        activity.findViewById(R.id.warning_network).findViewById(R.id.warning_row).performClick();
        assertEquals(View.GONE, activity.findViewById(R.id.warning_network)
                .findViewById(R.id.home_warning_dismiss).getVisibility());
    }
    @Test public void theNetworkRowNamesNoNetworkInPrivacyMode() {
        context.getSharedPreferences("keepadb_prefs", 0).edit()
                .putBoolean(KeepADBPreferences.KEY_PRIVACY_MODE_ENABLED, true).commit();
        connectToCafe();
        for (boolean blocked : new boolean[] {false, true}) {
            if (blocked) assertTrue(KeepADBNetworkBlocklist.blockBssid(context, BSSID));
            MainActivity activity = open().get();
            assertTrue(KeepADBPrivacy.isAppMasked(activity));
            View card = activity.findViewById(R.id.warning_network);
            assertEquals(View.VISIBLE, card.getVisibility());
            card.findViewById(R.id.warning_row).performClick();
            String texts = texts(card);
            assertFalse(texts, texts.contains("CafeWifi") || texts.toLowerCase().contains(BSSID));
        }
    }
    @Test public void operationalWarningsHaveNoTriangleAndMuteControlsHaveEightReasons() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), false);
        MainActivity activity = open().get();
        assertTrue(visible(activity, R.id.warning_limited));
        assertFalse(visible(activity, R.id.btn_security_warnings));
        close(activity, R.id.warning_limited);
        assertTrue(visible(activity, R.id.warning_mute));
        WarningsActivity settings = Robolectric.buildActivity(WarningsActivity.class,
                new Intent(context, WarningsActivity.class).putExtra(WarningsActivity.EXTRA_MUTES, true)).setup().get();
        // #1120 added pairing_timeout_off to the mutable reasons, #1268 reset_key_stored.
        assertEquals(8, countSwitches((ViewGroup) settings.findViewById(android.R.id.content)));
        assertNull(findSwitch((ViewGroup) settings.findViewById(android.R.id.content),
                settings.getString(R.string.force_card_title)));
    }
    @Test public void reviewTargetsUseSpecificSettingsRowsAndSystemGuide() {
        assertTrue(KeepADBWarningState.reviewIntent(context, KeepADBWarningState.Reason.PROTECTION_ALL_WIFI)
                .getBooleanExtra(ProtectionActivity.EXTRA_FOCUS_LEVEL, false));
        // #904: the retired reason is never active, but a stored link to it still lands on the
        // notification privacy switch.
        assertTrue(KeepADBWarningState.reviewIntent(context, KeepADBWarningState.Reason.NOTIFICATION_DETAILS)
                .getBooleanExtra(SettingsActivity.EXTRA_FOCUS_DETAILS, false));
        assertTrue(KeepADBWarningState.reviewIntent(context, KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT)
                .getBooleanExtra(SettingsActivity.EXTRA_FOCUS_WEBHOOK, false));
        assertEquals("connection.reset_key", KeepADBWarningState.reviewIntent(context,
                KeepADBWarningState.Reason.RESET_KEY_STORED)
                .getStringExtra(SettingsNavigation.EXTRA_DESTINATION));
        Intent system = KeepADBWarningState.reviewIntent(context, KeepADBWarningState.Reason.SYSTEM_PERMISSION);
        assertEquals(OnboardingActivity.class.getName(), system.getComponent().getClassName());
        assertEquals("system",
                system.getStringExtra(OnboardingActivity.EXTRA_FOCUS_ITEM));
    }
    @Test public void settingsReviewOpensAndFocusesTheExactRow() {
        for (String extra : new String[]{SettingsActivity.EXTRA_FOCUS_DETAILS, SettingsActivity.EXTRA_FOCUS_WEBHOOK}) {
            ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class,
                    new Intent(context, SettingsActivity.class).putExtra(extra, true)).setup();
            SettingsActivity activity = controller.get();
            shadowOf(android.os.Looper.getMainLooper()).idle();
            boolean details = extra.equals(SettingsActivity.EXTRA_FOCUS_DETAILS);
            assertEquals(details ? "privacy" : "webhook", activity.currentTopic());
            // #966: the URL field is never the target, so the keyboard stays down.
            if (details) assertTrue(activity.findViewById(R.id.privacy_switch_notifications).hasFocus());
            else assertFalse(activity.getCurrentFocus() instanceof android.widget.EditText);
            controller.pause().stop().destroy();
        }
    }
    @Test public void settingsReviewRestoresItsExactRowAfterWindowFocusArrives() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class,
                new Intent(context, SettingsActivity.class)
                        .putExtra(SettingsActivity.EXTRA_FOCUS_DETAILS, true)).setup();
        SettingsActivity activity = controller.get();
        controller.windowFocusChanged(false);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        View target = activity.findViewById(R.id.privacy_switch_notifications);
        // clearFocus() alone hands the focus straight back to this row.
        View other = activity.findViewById(R.id.btn_back);
        other.setFocusableInTouchMode(true);
        assertTrue(other.requestFocusFromTouch());
        assertFalse(target.hasFocus());
        controller.windowFocusChanged(true);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue("a late window-focus event must restore the exact review row", target.hasFocus());

        assertTrue(other.requestFocusFromTouch());
        controller.windowFocusChanged(false);
        controller.windowFocusChanged(true);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue("a later window focus must not pull the user back", other.hasFocus());
        controller.pause().stop().destroy();
    }

    private int countButtons(ViewGroup parent, String text) {
        int count = 0;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof Button && text.contentEquals(((Button) child).getText())) count++;
            if (child instanceof ViewGroup) count += countButtons((ViewGroup) child, text);
        }
        return count;
    }

    private Button findButton(ViewGroup parent, String text) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof Button && text.contentEquals(((Button) child).getText())) return (Button) child;
            if (child instanceof ViewGroup) {
                Button found = findButton((ViewGroup) child, text);
                if (found != null) return found;
            }
        }
        return null;
    }
    private Switch findSwitch(ViewGroup parent, String text) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof Switch && text.contentEquals(((Switch) child).getText())) return (Switch) child;
            if (child instanceof ViewGroup) {
                Switch found = findSwitch((ViewGroup) child, text);
                if (found != null) return found;
            }
        }
        return null;
    }
    private int countSwitches(ViewGroup parent) {
        int count = 0;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof Switch) count++;
            if (child instanceof ViewGroup) count += countSwitches((ViewGroup) child);
        }
        return count;
    }

    @Test public void touchReturnFromWarningsKeepsOnlyScreenReaderFocus() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        ActivityController<MainActivity> controller = open();
        MainActivity activity = controller.get();
        org.robolectric.shadows.ShadowAccessibilityManager manager = shadowOf(
                activity.getSystemService(android.view.accessibility.AccessibilityManager.class));
        manager.setEnabled(true);
        manager.setTouchExplorationEnabled(true);
        View triangle = activity.findViewById(R.id.btn_security_warnings);
        assertTrue(triangle.isInTouchMode());
        triangle.performClick();
        controller.windowFocusChanged(false).pause().stop().restart().start().resume();
        // Robolectric leaves the calling window hidden after startActivity.
        Object root = org.robolectric.util.ReflectionHelpers.callInstanceMethod(triangle, "getViewRootImpl");
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(root, "dispatchAppVisibility",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class, true));
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(View.VISIBLE, triangle.getWindowVisibility());
        controller.windowFocusChanged(true);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse("keyboard focus", triangle.hasFocus());
        assertTrue("screen reader focus", triangle.isAccessibilityFocused());
        assertTrue(triangle.isInTouchMode());
    }

    @Test public void detachedWarningDoesNotTakeFocusOnALaterWindowReturn() {
        ActivityController<MainActivity> controller = open();
        MainActivity activity = controller.get();
        org.robolectric.shadows.ShadowAccessibilityManager manager = shadowOf(
                activity.getSystemService(android.view.accessibility.AccessibilityManager.class));
        manager.setEnabled(true);
        manager.setTouchExplorationEnabled(true);
        ViewGroup parent = activity.findViewById(android.R.id.content);
        Button row = new Button(activity);
        row.setText("Review");
        parent.addView(row);
        controller.windowFocusChanged(false);
        ReviewTargetFocus.restoreAccessibility(row);
        parent.removeView(row);
        controller.windowFocusChanged(true);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        parent.addView(row);
        controller.windowFocusChanged(false).windowFocusChanged(true);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(row.isShown());
        assertFalse(row.isAccessibilityFocused());
    }
}
