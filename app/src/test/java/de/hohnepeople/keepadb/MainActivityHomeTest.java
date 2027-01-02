package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;
import de.hohnepeople.keepadb.ui.KeepADBThemeMode;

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
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

/** #1443: what Home shows, in which order, in which state, and how much room it takes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real text widths, for the height budget
public class MainActivityHomeTest {
    private static final String HOST = "192.0.2.10";
    private static final int PORT = 40123;
    private static final String BSSID = "02:11:22:33:44:55";
    private static final String SSID = "CafeWifi";

    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    private final Application app = RuntimeEnvironment.getApplication();
    private final KeepADBForceTestSupport.TestClock clock = new KeepADBForceTestSupport.TestClock();
    private final List<ActivityController<MainActivity>> controllers = new ArrayList<>();
    private KeepADBFakeSettingsGateway gateway;

    @Before
    public void setUp() {
        KeepADBPreferences.prefs(app).edit().clear().commit();
        KeepADB.resetForTesting(app);
        KeepADBForceMode.resetForTesting();
        KeepADBForceMode.setClockForTesting(clock);
        KeepADBTimer.setClockForTesting(clock);
        KeepADBPreferences.setAppLanguage(app, "en");
        KeepADBPreferences.setAppPrivacyEnabled(app, false);
        shadowOf(app).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.ACCESS_BACKGROUND_LOCATION,
                android.Manifest.permission.ACCESS_FINE_LOCATION);
        battery(true);
        wifiAdb(false);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
        KeepADBEndpointCoordinator.setWorkerStarterForTesting(worker -> { });
    }

    @After
    public void tearDown() {
        for (ActivityController<MainActivity> controller : controllers) {
            if (!controller.get().isDestroyed()) controller.pause().stop().destroy();
        }
        KeepADBEndpointCoordinator.setWorkerStarterForTesting(null);
        KeepADBEndpointCoordinator.seedEndpointForTesting(null, 0, 0);
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADB.resetForTesting(app);
        KeepADBPreferences.prefs(app).edit().clear().commit();
    }

    // ---- Order (H-2 to H-6) ----

    @Test
    public void everythingFollowsTheSpecifiedOrderInOneColumn() {
        HomeShortcuts.remove(app, HomeShortcut.PAIR_PC);
        connect(false);
        onWithEndpoint();
        MainActivity home = open();
        int last = -1;
        for (int id : new int[] {R.id.warning_network, R.id.toggle, R.id.status, R.id.endpoint_row,
                R.id.home_network_row, R.id.keep_alive_toggle, R.id.keep_alive_subtext,
                R.id.home_webhook, R.id.home_shortcuts, R.id.connect_help, R.id.home_diagnostics}) {
            View view = home.findViewById(id);
            assertNotNull(app.getResources().getResourceEntryName(id), view);
            assertTrue(app.getResources().getResourceEntryName(id), view.isShown());
            int top = bounds(home, view).top;
            assertTrue(app.getResources().getResourceEntryName(id) + " at " + top + " after " + last,
                    top > last);
            last = top;
        }
        assertSame("the network belongs to the Wifi-ADB group",
                home.findViewById(R.id.toggle).getParent(),
                home.findViewById(R.id.home_network_row).getParent());
    }

    @Test
    public void everyLayoutVariantHasTheWholeHomeScreenAndWebhookSetup() {
        HomeShortcuts.remove(app, HomeShortcut.PAIR_PC);
        for (String size : new String[] {"w360dp-h800dp", "sw600dp-w600dp-h800dp", "w700dp-h400dp",
                "sw600dp-w900dp-h700dp", "w900dp-h400dp", "sw840dp-w1000dp-h900dp"}) {
            RuntimeEnvironment.setQualifiers("+" + size);
            MainActivity home = open();
            for (int id : new int[] {R.id.home_network_row, R.id.home_webhook, R.id.home_shortcuts, R.id.connect_help,
                    R.id.home_diagnostics}) {
                assertTrue(size, home.findViewById(id).isShown());
            }
            assertNull(size, home.findViewById(R.id.webhook_status_panel));
            android.view.ViewGroup header = home.findViewById(R.id.header_bar);
            assertEquals(size, 34, header.getChildAt(0).getLayoutParams().width);
        }
    }

    @Test
    public void pairingAppearsExactlyOnceAsShortcutsChange() {
        ActivityController<MainActivity> controller = start();
        MainActivity home = controller.get();
        View row = home.findViewById(R.id.connect_help);
        assertEquals(View.GONE, row.getVisibility());
        HomeShortcuts.move(app, HomeShortcut.PAIR_PC, -1);
        controller.pause().resume();
        assertEquals(View.GONE, row.getVisibility());
        HomeShortcuts.remove(app, HomeShortcut.PAIR_PC);
        controller.pause().resume();
        assertEquals(View.VISIBLE, row.getVisibility());
        HomeShortcuts.add(app, HomeShortcut.PAIR_PC);
        controller.pause().resume();
        assertEquals(View.GONE, row.getVisibility());
    }

    @Test
    public void closingThePairingHintReturnsFocusToTheMovedPairingTile() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        connect(true);
        onWithEndpoint();
        HomeShortcuts.move(app, HomeShortcut.PAIR_PC, -1);
        MainActivity home = open();
        List<View> tiles = new ArrayList<>();
        buttons(home.findViewById(R.id.home_shortcuts), tiles);
        View dismiss = home.findViewById(R.id.pairing_hint_dismiss);
        assertTrue(dismiss.isShown());
        View hint = home.findViewById(R.id.pairing_hint);
        assertFalse(hint.isClickable());
        assertFalse(hint.isFocusable());
        assertEquals(app.getString(R.string.pairing_timeout_status_after,
                KeepADBPairingTimeout.duration(home.getResources(), KeepADBPairingTimeout.read(home))),
                ((TextView) hint).getText().toString());
        assertTrue(dismiss.requestFocus());
        dismiss.performClick();
        assertTrue(tiles.get(1).hasFocus());
    }

    @Test
    public void closingThePairingHintTransfersAccessibilityFocusToTheMovedTile() {
        checkPairingHintFocus(true, true);
    }

    @Test
    public void closingThePairingHintTransfersAccessibilityFocusToTheFallbackRow() {
        checkPairingHintFocus(false, true);
    }

    @Test
    public void tappingThePairingHintCloseButtonDoesNotStealFocus() {
        checkPairingHintFocus(true, false);
    }

    private void checkPairingHintFocus(boolean shortcut, boolean focusDismiss) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        connect(true);
        onWithEndpoint();
        if (shortcut) HomeShortcuts.move(app, HomeShortcut.PAIR_PC, -1);
        else HomeShortcuts.remove(app, HomeShortcut.PAIR_PC);
        MainActivity home = open();
        View dismiss = home.findViewById(R.id.pairing_hint_dismiss);
        View target = shortcut ? home.findViewById(R.id.home_shortcuts).findViewWithTag(HomeShortcut.PAIR_PC)
                : home.findViewById(R.id.connect_help);
        assertTrue(dismiss.isShown());
        assertTrue(target.isShown());
        var manager = shadowOf(home.getSystemService(android.view.accessibility.AccessibilityManager.class));
        manager.setEnabled(true);
        manager.setTouchExplorationEnabled(true);
        View initial = focusDismiss ? dismiss : home.findViewById(R.id.toggle);
        initial.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,
                null);
        assertTrue(initial.isAccessibilityFocused());
        dismiss.performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(dismiss.isShown());
        assertTrue((focusDismiss ? target : initial).isAccessibilityFocused());
        assertFalse(target.hasFocus());
    }

    @Test
    public void lightHomeHasContinuousShadowsAndAnInsetStatus() {
        checkLighting(KeepADBThemeMode.LIGHT);
    }

    @Test
    public void darkHomeHasContinuousShadowsAndAnInsetStatus() {
        checkLighting(KeepADBThemeMode.DARK);
    }

    private void checkLighting(KeepADBThemeMode mode) {
        KeepADBPreferences.setThemeMode(app, mode);
        MainActivity home = open();
        ViewGroup content = (ViewGroup) ((ViewGroup) home.findViewById(R.id.content_scroll)).getChildAt(0);
        List<View> faces = new ArrayList<>();
        buttons(home.findViewById(R.id.home_shortcuts), faces);
        assertEquals(3, faces.size());
        faces.add(home.findViewById(R.id.main_task_areas_panel));
        faces.add(home.findViewById(R.id.home_webhook));
        Rect well = bounds(home, (View) home.findViewById(R.id.status_summary).getParent());
        Bitmap pixels = Bitmap.createBitmap(content.getWidth(), content.getHeight(), Bitmap.Config.ARGB_8888);
        int base = home.getColor(R.color.ui_base);
        pixels.eraseColor(base);
        content.draw(new Canvas(pixels));
        for (View face : faces) {
            Rect r = bounds(home, face);
            int x = r.centerX();
            int y = r.centerY();
            String where = mode + " " + r;
            // Relative channel levels survive small differences in Skia's blur kernel.
            assertTrue(where + " shadow fades below the face",
                    red(pixels, x, r.bottom) < red(pixels, x, r.bottom + 3));
            assertTrue(where + " left edge", red(pixels, r.left - 1, y) < Color.red(base));
            assertTrue(where + " right edge", red(pixels, r.right, y) < Color.red(base));
            assertTrue(where + " diagonal wash", red(pixels, r.left + 12, r.top + 4)
                    > red(pixels, r.right - 12, r.top + 4));
            assertTrue(where + " soft top lip", red(pixels, r.right - 16, r.top)
                    > red(pixels, r.right - 16, r.top + 1));
        }
        assertTrue("well casts inward", red(pixels, well.centerX(), well.top)
                < red(pixels, well.centerX(), well.top + 7));
        assertTrue("well catches light along its lower lip", red(pixels, well.centerX(), well.bottom - 1)
                > red(pixels, well.centerX(), well.bottom - 3));
    }

    private static int red(Bitmap image, int x, int y) {
        return Color.red(image.getPixel(x, y));
    }

    @Test
    public void homeShadowsFollowLargeTextAndTheRemainingShortcutAfterHidingSetup() {
        RuntimeEnvironment.setFontScale(2f);
        try {
            ActivityController<MainActivity> controller = start();
            MainActivity home = controller.get();
            ViewGroup content = (ViewGroup) ((ViewGroup) home.findViewById(R.id.content_scroll)).getChildAt(0);
            View shortcuts = home.findViewById(R.id.home_shortcuts);
            Rect first = bounds(home, shortcuts.findViewWithTag(HomeShortcut.TIMER));
            Rect second = bounds(home, shortcuts.findViewWithTag(HomeShortcut.PROTECTION));
            assertTrue(first.bottom < second.top);
            KeepADBPreferences.setHomeWebhookSetupDismissed(app, true);
            shortcuts("protection");
            controller.pause().resume();
            Rect tile = bounds(home, shortcuts.findViewWithTag(HomeShortcut.PROTECTION));
            assertTrue(tile.top < first.top);
            Bitmap pixels = Bitmap.createBitmap(content.getWidth(), content.getHeight(), Bitmap.Config.ARGB_8888);
            int base = home.getColor(R.color.ui_base);
            pixels.eraseColor(base);
            content.draw(new Canvas(pixels));
            assertTrue(red(pixels, tile.centerX(), tile.bottom) < Color.red(base));
            assertEquals("no leftover card below the new shadow", base,
                    pixels.getPixel(tile.centerX(), tile.bottom + 10));
        } finally {
            RuntimeEnvironment.setFontScale(1f);
        }
    }

    @Test
    public void focusedTileShowsItsOutlineWithoutObscuringTheFace() {
        MainActivity home = open();
        View tile = home.findViewById(R.id.home_shortcuts).findViewWithTag(HomeShortcut.TIMER);
        Drawable background = tile.getBackground();
        background.setBounds(0, 0, 100, 72);
        background.setState(new int[] {android.R.attr.state_enabled, android.R.attr.state_focused});
        background.jumpToCurrentState();
        Bitmap image = Bitmap.createBitmap(100, 72, Bitmap.Config.ARGB_8888);
        background.draw(new Canvas(image));
        assertEquals(255, Color.alpha(image.getPixel(1, 36)));
        assertTrue("the ripple may tint the face", Color.alpha(image.getPixel(50, 36)) < 100);
    }

    @Test
    public void homeSwitchHasASoftThumbShadowAndARecessedOnTrack() {
        android.widget.Switch control = open().findViewById(R.id.toggle);
        Drawable track = control.getTrackDrawable();
        track.setState(new int[] {android.R.attr.state_enabled, android.R.attr.state_checked});
        Bitmap pixels = Bitmap.createBitmap(56, 32, Bitmap.Config.ARGB_8888);
        track.setBounds(0, 0, 56, 32);
        track.draw(new Canvas(pixels));
        assertTrue("inside the rim", red(pixels, 28, 3) < red(pixels, 28, 15));
        pixels.eraseColor(Color.TRANSPARENT);
        Drawable thumb = control.getThumbDrawable();
        thumb.setBounds(0, 0, 28, 32);
        thumb.draw(new Canvas(pixels));
        assertTrue("shadow fades out below the thumb", Color.alpha(pixels.getPixel(14, 28))
                > Color.alpha(pixels.getPixel(14, 30)));
    }

    @Test
    public void quietHomeMatchesTheInlaySpacingAndSwitchProportions() {
        MainActivity home = open();
        View hook = home.findViewById(R.id.home_webhook);
        View shortcuts = home.findViewById(R.id.home_shortcuts);
        assertEquals(12, ((android.view.ViewGroup.MarginLayoutParams) hook.getLayoutParams()).topMargin);
        assertEquals(14, ((android.view.ViewGroup.MarginLayoutParams) shortcuts.getLayoutParams()).topMargin);
        assertTrue(bounds(home, shortcuts).height() >= 76);
        assertEquals(View.GONE, home.findViewById(R.id.endpoint_row).getVisibility());
        for (int id : new int[] {R.id.toggle, R.id.keep_alive_toggle, R.id.home_webhook_toggle}) {
            android.widget.Switch control = home.findViewById(id);
            assertEquals(56, control.getSwitchMinWidth());
            assertEquals(32, control.getTrackDrawable().getIntrinsicHeight());
        }
    }

    @Test
    public void hidingAndRestoringTheThirdWarningImmediatelyAdjustsSpacing() {
        connect(false);
        onWithEndpoint();
        KeepADBFixedPort.record(app, FixedPortResult.active(5555), false);
        KeepADBPreferences.setKeepAliveEnabled(app, true);
        battery(false);
        MainActivity home = open();
        View hook = home.findViewById(R.id.home_webhook);
        View warning = home.findViewById(R.id.warning_limited);
        assertTrue(warning.isShown());
        assertEquals(4, hook.getPaddingTop());
        warning.findViewById(R.id.warning_row).performClick();
        warning.findViewById(R.id.home_warning_dismiss).performClick();
        assertFalse(warning.isShown());
        assertEquals(6, hook.getPaddingTop());
        home.findViewById(R.id.warning_undo).performClick();
        assertTrue(warning.isShown());
        assertEquals(4, hook.getPaddingTop());
    }

    @Test
    @Config(qualifiers = "w411dp-h890dp-mdpi")
    public void widerPhoneKeepsTheDemoProportions() {
        MainActivity home = open();
        android.widget.Switch toggle = home.findViewById(R.id.toggle);
        assertEquals(64, toggle.getSwitchMinWidth());
        assertEquals(36, toggle.getTrackDrawable().getIntrinsicHeight());
        assertTrue(bounds(home, home.findViewById(R.id.home_shortcuts)).height() >= 86);
    }

    // ---- Height (H-1) ----

    @Test
    public void upToFourWarningsTheGroupAndTheShortcutsFitWithoutScrolling() {
        connect(false);
        onWithEndpoint();
        KeepADBTrustedNetwork.addBssid(app, BSSID, SSID);
        assertBudget(0);

        KeepADBFixedPort.record(app, FixedPortResult.active(5555), false);
        assertBudget(1);

        KeepADBPreferences.setKeepAliveEnabled(app, true);
        battery(false);
        assertBudget(2);

        KeepADBTrustedNetwork.remove(app, KeepADBTrustedNetwork.getEntries(app).get(0).id);
        KeepADBPreferences.setRegisterWebhookUrl(app, "http://localhost/register/test");
        KeepADBPreferences.setRegisterWebhookEnabled(app, true);
        assertBudget(4);
    }

    private void assertBudget(int warnings) {
        MainActivity home = open();
        int shown = 0;
        for (int id : new int[] {R.id.warning_system, R.id.force_warning_panel, R.id.warning_less_secure,
                R.id.warning_fixed_port, R.id.warning_fixed_port_active, R.id.warning_network,
                R.id.warning_paused, R.id.warning_limited}) {
            if (home.findViewById(id).getVisibility() == View.VISIBLE) shown++;
        }
        assertEquals("warnings", warnings, shown);
        assertEquals("the address is there", View.VISIBLE,
                home.findViewById(R.id.endpoint_copy_icon).getVisibility());
        // H-1 counts the whole screen, so the title bar above the scrolling content is part of it.
        View header = home.findViewById(R.id.header_bar);
        header.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int bottom = header.getMeasuredHeight()
                + bounds(home, home.findViewById(R.id.home_shortcuts)).bottom;
        assertTrue(warnings + " warnings end at " + bottom + " dp", bottom <= 700);
    }

    @Test
    public void webhookChangesKeepShortcutPositionInEnglishAndRtl() {
        for (String language : new String[] {"en", "ar"}) {
            RuntimeEnvironment.setQualifiers(language.equals("ar") ? "+ar-rEG-ldrtl" : "+en-rUS-ldltr");
            KeepADBPreferences.setAppLanguage(app, language);
            KeepADBPreferences.setRegisterWebhookUrl(app, "https://example.com/hook");
            KeepADBPreferences.setRegisterWebhookEnabled(app, false);
            KeepADBPreferences.prefs(app).edit().remove("register_webhook_last_status")
                    .remove("register_webhook_last_endpoint").remove("register_webhook_last_success_at")
                    .remove("register_webhook_last_url").commit();
            MainActivity home = open();
            if (language.equals("ar")) {
                assertEquals(View.LAYOUT_DIRECTION_RTL,
                        home.getResources().getConfiguration().getLayoutDirection());
            }
            View status = home.findViewById(R.id.home_webhook_status);
            if (language.equals("ar")) ((TextView) status).setTextSize(28);
            View below = home.findViewById(R.id.home_shortcuts);
            int initial = bounds(home, below).top;
            assertTrue(((TextView) status).getText().toString().contains(
                    home.getString(R.string.webhook_status_never)));
            KeepADBPreferences.setRegisterWebhookEnabled(app, true);
            RegisterStateNotifier.notifyChanged(app);
            ShadowLooper.idleMainLooper();
            assertEquals(home.getString(R.string.settings_webhook_header_status_on,
                    home.getString(R.string.webhook_status_never)), ((TextView) status).getText().toString());
            assertEquals(language, initial, bounds(home, below).top);
            WebhookReportPrefs.setWebhookLastReportStatus(app, WebhookReportPrefs.WEBHOOK_STATUS_FAILED);
            RegisterStateNotifier.notifyChanged(app);
            ShadowLooper.idleMainLooper();
            assertTrue(((TextView) status).getText().toString().contains(
                    home.getString(R.string.webhook_status_failed)));
            assertEquals(language, initial, bounds(home, below).top);
            KeepADBPreferences.setRegisterWebhookEnabled(app, false);
            RegisterStateNotifier.notifyChanged(app);
            ShadowLooper.idleMainLooper();
            assertEquals(home.getString(R.string.home_webhook_status_off,
                    home.getString(R.string.webhook_status_failed)), ((TextView) status).getText().toString());
            assertEquals(language, initial, bounds(home, below).top);
            for (long timestamp : new long[] {1735689660000L, 1798498680000L, 1804078740000L}) {
                WebhookReportPrefs.setWebhookReportSnapshot(app, "https://example.com/hook",
                        "192.0.2.2:1234", WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS, true);
                KeepADBPreferences.prefs(app).edit().putLong("register_webhook_last_success_at", timestamp).commit();
                RegisterStateNotifier.notifyChanged(app);
                ShadowLooper.idleMainLooper();
                TextView text = (TextView) status;
                String expected = java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.SHORT, java.text.DateFormat.SHORT,
                        home.getResources().getConfiguration().getLocales().get(0))
                        .format(new java.util.Date(timestamp));
                assertTrue("actual status must show " + expected + ": " + text.getText(),
                        text.getText().toString().contains(expected));
                assertEquals(language, initial, bounds(home, below).top);
                assertTrue(language, text.getLayout().getHeight() <= text.getHeight());
            }
            WebhookReportPrefs.recordWithdrawal(app, "https://example.com/hook");
            RegisterStateNotifier.notifyChanged(app);
            ShadowLooper.idleMainLooper();
            String withdrawnAt = java.text.DateFormat.getDateTimeInstance(
                    java.text.DateFormat.SHORT, java.text.DateFormat.SHORT,
                    home.getResources().getConfiguration().getLocales().get(0))
                    .format(new java.util.Date(WebhookReportPrefs.getWebhookLastReportedAt(app)));
            assertEquals(home.getString(R.string.home_webhook_withdrawn,
                    home.getString(R.string.onboarding_value_off), withdrawnAt),
                    ((TextView) status).getText().toString());
            assertEquals(language, initial, bounds(home, below).top);
        }
    }

    // ---- The network row (H-2) ----

    /** Some ROMs keep reporting the last SSID after Wi-Fi dropped. */
    @Test
    public void aStaleSsidWithoutWifiIsNotShown() {
        shadowOf((WifiManager) app.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(
                new WifiInfo.Builder().setSsid(SSID.getBytes(StandardCharsets.UTF_8)).build());

        assertEquals("No Wi-Fi connection", text(open(), R.id.home_network_row));
    }

    @Test
    public void theNetworkRowNamesTheNetworkItsTrustAndOpensProtection() {
        connect(true);
        MainActivity home = open();
        TextView row = home.findViewById(R.id.home_network_row);
        assertEquals(SSID + " · Trusted", row.getText().toString());
        assertEquals("Current network, " + SSID + " · Trusted", row.getContentDescription().toString());
        assertTrue(row.getMinHeight() >= 48);

        row.performClick();
        Intent opened = shadowOf(home).getNextStartedActivity();
        assertEquals(ProtectionActivity.class.getName(), opened.getComponent().getClassName());
    }

    @Test
    public void theNetworkRowFollowsTrustBlockAndAMissingWifi() {
        connect(false);
        ActivityController<MainActivity> controller = start();
        TextView row = controller.get().findViewById(R.id.home_network_row);
        assertEquals(SSID + " · Unknown", row.getText().toString());
        KeepADBNetworkBlocklist.blockBssid(app, BSSID);
        controller.pause().resume();
        assertEquals(SSID + " · Blocked", row.getText().toString());
        shadowOf((WifiManager) app.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(null);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
        controller.pause().resume();
        assertEquals("No Wi-Fi connection", row.getText().toString());
    }

    // ---- The states (section 4) ----

    @Test
    public void onWithAVerifiedAddressIsGreenAndCopies() {
        connect(true);
        onWithEndpoint();
        MainActivity home = open();
        assertState(home, "Wifi-ADB is on", R.color.ui_green, null);
        TextView endpoint = home.findViewById(R.id.endpoint);
        assertEquals(HOST + ":" + PORT, endpoint.getText().toString());
        assertEquals(View.TEXT_DIRECTION_LTR, endpoint.getTextDirection());
        assertEquals(18f, endpoint.getTextSize(), 0f);
        assertEquals("Copy adb connect command", clickLabel(home.findViewById(R.id.endpoint_row)));
        home.findViewById(R.id.endpoint_row).performClick();
        assertEquals("adb connect " + HOST + ":" + PORT, clip());
    }

    @Test
    public void onWithoutAnAddressIsNeutralAndOffersNoCopy() {
        connect(true);
        wifiAdb(true);
        MainActivity home = open();
        assertState(home, "Wifi-ADB is on", R.color.ui_ink, "Address not found");
        assertEquals("Searching for endpoint…", text(home, R.id.endpoint));
        assertFalse(home.findViewById(R.id.endpoint_row).isClickable());
        assertEquals(View.GONE, home.findViewById(R.id.endpoint_copy_icon).getVisibility());
    }

    @Test
    public void onWithForceModeWarns() {
        connect(false);
        onWithEndpoint();
        assertTrue(KeepADBForceMode.activate(app, KeepADBForceMode.Span.HOUR_1, false));
        MainActivity home = open();
        assertState(home, "On · protection paused", R.color.ui_warn, null);
        assertEquals("Force mode", text(home, R.id.keep_alive_subtext));
    }

    /** With and without Keep-Alive: the warning row alone asks for the decision (W-5). */
    @Test
    public void onInAnUntrustedNetworkWarnsOnce() {
        connect(false);
        onWithEndpoint();
        for (boolean keepAlive : new boolean[] {true, false}) {
            KeepADBPreferences.setKeepAliveEnabled(app, keepAlive);
            MainActivity home = open();
            assertState(home, "Wifi-ADB is on", R.color.ui_warn, null);
            assertEquals(View.VISIBLE, home.findViewById(R.id.warning_network).getVisibility());
            assertEquals(View.GONE, home.findViewById(R.id.status_action).getVisibility());
        }
    }

    @Test
    public void offByTheUserIsNeutralWithoutAReason() {
        KeepADBSessionEnd.record(app, KeepADBSessionEnd.Reason.MANUAL);
        assertState(open(), "Wifi-ADB is off", R.color.ui_mut, null);
    }

    @Test
    public void offByTimerAutomationOrProtectionSaysSo() {
        for (KeepADBSessionEnd.Reason reason : new KeepADBSessionEnd.Reason[] {
                KeepADBSessionEnd.Reason.TIMER, KeepADBSessionEnd.Reason.AUTOMATION,
                KeepADBSessionEnd.Reason.NETWORK_PROTECTION}) {
            KeepADBSessionEnd.record(app, reason);
            assertState(open(), "Wifi-ADB is off", R.color.ui_mut, app.getString(reason.textRes));
        }
    }

    @Test
    public void aCurrentBlockOfKeepAliveIsAStartBlockedWithItsReason() {
        connect(false);
        KeepADBPreferences.setKeepAliveEnabled(app, true);
        MainActivity home = open();
        assertState(home, "Start blocked", R.color.ui_ink, "Keep-Alive paused: Wi-Fi not trusted");
        assertEquals("the network warning has the button", View.GONE,
                home.findViewById(R.id.status_action).getVisibility());
        assertTrue(text(home, R.id.keep_alive_subtext),
                text(home, R.id.keep_alive_subtext).startsWith("On · "));
    }

    @Test
    public void hiddenConnectionDetailsOfferShowDetailsInsteadOfCopy() {
        connect(true);
        onWithEndpoint();
        KeepADBPreferences.setAppPrivacyEnabled(app, true);
        MainActivity home = open();
        View row = home.findViewById(R.id.endpoint_row);
        assertFalse(text(home, R.id.endpoint).contains(HOST));
        assertFalse(text(home, R.id.home_network_row).contains(SSID));
        assertFalse(home.findViewById(R.id.home_network_row).getContentDescription().toString()
                .contains(SSID));
        assertEquals("Show details", clickLabel(row));

        row.performClick();
        assertEquals("the first tap only shows", "", clip());
        assertEquals(HOST + ":" + PORT, text(home, R.id.endpoint));
        assertTrue(text(home, R.id.home_network_row).contains(SSID));
        assertEquals("Copy adb connect command", clickLabel(row));

        row.performClick();
        assertEquals("adb connect " + HOST + ":" + PORT, clip());
    }

    // ---- Timer and diagnostics in one place only (H-3, H-6) ----

    @Test
    public void aRunningTimerIsInTheGroupOnlyWhileItIsNoShortcut() {
        connect(true);
        onWithEndpoint();
        ActivityController<MainActivity> controller = start();
        View panel = controller.get().findViewById(R.id.timer_panel);
        assertEquals("no timer", View.GONE, panel.getVisibility());

        KeepADBTimer.start(app, KeepADBTimer.Duration.values()[0], KeepADB.SOURCE_APP);
        controller.pause().resume();
        assertEquals("the shortcut shows it", View.GONE, panel.getVisibility());

        shortcuts("protection");
        controller.pause().resume();
        assertEquals(View.VISIBLE, panel.getVisibility());
        assertEquals(View.VISIBLE, controller.get().findViewById(R.id.timer_status).getVisibility());

        KeepADBTimer.removeLimit(app, KeepADB.SOURCE_APP);
        controller.pause().resume();
        assertEquals("no start button without a timer", View.GONE, panel.getVisibility());
    }

    @Test
    public void diagnosticsIsARowOnlyWhileItIsNoShortcut() {
        ActivityController<MainActivity> controller = start();
        View row = controller.get().findViewById(R.id.home_diagnostics);
        assertTrue(row.isShown());
        row.performClick();
        Intent opened = shadowOf(controller.get()).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(), opened.getComponent().getClassName());

        shortcuts("diagnostics");
        controller.pause().resume();
        assertFalse(row.isShown());
    }

    @Test
    public void pairingAPcClaimsNoConnectionAndOpensTheHelp() {
        HomeShortcuts.remove(app, HomeShortcut.PAIR_PC);
        onWithEndpoint();
        MainActivity home = open();
        assertEquals("Pair a PC", text(home, R.id.connect_help));
        home.findViewById(R.id.connect_help).performClick();
        assertNotNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    // ---- The webhook returns to Home as its own row ----

    @Test
    public void aConfiguredWebhookOpensSettingsFromItsOwnRow() {
        KeepADBPreferences.setRegisterWebhookUrl(app, "https://example.com/register/test");
        KeepADBPreferences.setRegisterWebhookEnabled(app, true);
        shortcuts("webhook");
        MainActivity home = open();
        assertNull(home.findViewById(R.id.webhook_status_panel));
        List<View> tiles = new ArrayList<>();
        buttons(home.findViewById(R.id.home_shortcuts), tiles);
        assertEquals(1, tiles.size());
        assertEquals(app.getString(R.string.home_shortcuts_add),
                ((TextView) tiles.get(0)).getText().toString());
        assertTrue(home.findViewById(R.id.home_webhook).isShown());
        home.findViewById(R.id.home_webhook_open).performClick();
        Intent opened = shadowOf(home).getNextStartedActivity();
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class, opened).setup().get();
        assertTrue(settings.findViewById(R.id.webhook_url_copy).isShown());
        settings.finish();
    }

    // ---- The lifecycle of the shortcuts ----

    @Test
    public void theShortcutsFollowTheRunningTimerWithEveryTick() {
        connect(true);
        onWithEndpoint();
        MainActivity home = open();
        List<View> tiles = new ArrayList<>();
        buttons(home.findViewById(R.id.home_shortcuts), tiles);
        assertEquals(3, tiles.size());
        KeepADBTimer.start(app, KeepADBTimer.Duration.HOUR_1, KeepADB.SOURCE_APP);
        ShadowLooper.idleMainLooper();
        String full = ((TextView) tiles.get(0)).getText().toString();
        clock.advance(10 * 60_000L);
        ShadowLooper.idleMainLooper(30, java.util.concurrent.TimeUnit.SECONDS);
        String later = ((TextView) tiles.get(0)).getText().toString();
        assertFalse(full + " / " + later, full.equals(later));
        assertTrue(later, later.contains("50"));
    }

    /** The shortcut opens only one dialog: it survives a rotation once, masked and closed. */
    @Test
    public void theConnectHelpIsOneDialogThatSurvivesARotationAndMasksAgain() {
        connect(true);
        onWithEndpoint();
        ActivityController<MainActivity> controller = start();
        assertFalse(controller.get().findViewById(R.id.connect_help).isShown());
        List<View> tiles = new ArrayList<>();
        buttons(controller.get().findViewById(R.id.home_shortcuts), tiles);
        tiles.get(2).performClick();
        AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
        tiles.get(2).performClick();
        assertSame("no second help", first, ShadowAlertDialog.getLatestAlertDialog());
        assertTrue(all(first.getWindow().getDecorView()).contains(HOST));

        KeepADBPreferences.setAppPrivacyEnabled(app, true);
        controller.pause().resume();
        assertFalse("masked again", all(first.getWindow().getDecorView()).contains(HOST));

        Bundle state = new Bundle();
        controller.pause().saveInstanceState(state).stop().destroy();
        assertFalse("closed with the screen", first.isShowing());
        ShadowAlertDialog.reset();
        ActivityController<MainActivity> rotated =
                Robolectric.buildActivity(MainActivity.class).setup(state);
        controllers.add(rotated);
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        int open = 0;
        for (android.app.Dialog dialog : org.robolectric.shadows.ShadowDialog.getShownDialogs()) {
            if (dialog.isShowing()) open++;
        }
        assertEquals(1, open);
    }

    // ---- Helpers ----

    private ActivityController<MainActivity> start() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(controller);
        ShadowLooper.idleMainLooper();
        return controller;
    }

    private MainActivity open() {
        return start().get();
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    public void aNarrowScreenAtTwoHundredPercentFontFits() {
        RuntimeEnvironment.setFontScale(2.0f);
        try {
            OnboardingLayoutAssertions.assertFits(
                    Robolectric.buildActivity(MainActivity.class).setup().get(), 320, "home 320dp/200%");
        } finally {
            RuntimeEnvironment.setFontScale(1.0f);
        }
    }

    private void wifiAdb(boolean on) {
        gateway = new KeepADBFakeSettingsGateway(on);
        KeepADB.setGatewayForTesting(gateway);
    }

    private void onWithEndpoint() {
        wifiAdb(true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBEndpointCoordinator.seedEndpointForTesting(HOST, PORT, System.currentTimeMillis());
    }

    private void connect(boolean trusted) {
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        shadowOf((WifiManager) app.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(
                new WifiInfo.Builder().setSsid(SSID.getBytes(StandardCharsets.UTF_8)).setBssid(BSSID)
                        .setCurrentSecurityType(WifiInfo.SECURITY_TYPE_PSK).build());
        if (trusted) KeepADBTrustedNetwork.addBssid(app, BSSID, SSID);
    }

    private void battery(boolean exempt) {
        shadowOf((PowerManager) app.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(app.getPackageName(), exempt);
    }

    private void shortcuts(String ids) {
        KeepADBPreferences.prefs(app).edit().putString("home_shortcuts", ids).commit();
    }

    private void assertState(MainActivity home, String state, int color, String reason) {
        TextView status = home.findViewById(R.id.status);
        assertEquals(state, status.getText().toString());
        assertEquals("color", Integer.toHexString(app.getColor(color)),
                Integer.toHexString(status.getCurrentTextColor()));
        View row = home.findViewById(R.id.status_reason_row);
        assertEquals(reason != null, row.getVisibility() == View.VISIBLE);
        if (reason != null) assertEquals(reason, text(home, R.id.status_reason));
    }

    private static String text(MainActivity home, int id) {
        return ((TextView) home.findViewById(id)).getText().toString();
    }

    private String clip() {
        ClipData clip = app.getSystemService(ClipboardManager.class).getPrimaryClip();
        return clip == null ? "" : String.valueOf(clip.getItemAt(0).getText());
    }

    private static String clickLabel(View view) {
        for (AccessibilityNodeInfo.AccessibilityAction action
                : view.createAccessibilityNodeInfo().getActionList()) {
            if (action.getId() == AccessibilityNodeInfo.ACTION_CLICK) return String.valueOf(action.getLabel());
        }
        return null;
    }

    /** Where {@code view} sits in the scrolled content, laid out at the full width of the screen. */
    private static Rect bounds(MainActivity home, View view) {
        ViewGroup content = (ViewGroup) ((ViewGroup) home.findViewById(R.id.content_scroll)).getChildAt(0);
        content.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
        Rect rect = new Rect(0, 0, view.getWidth(), view.getHeight());
        content.offsetDescendantRectToMyCoords(view, rect);
        return rect;
    }

    private static void buttons(View view, List<View> out) {
        if (view instanceof android.widget.Button) out.add(view);
        if (!(view instanceof ViewGroup)) return;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) buttons(((ViewGroup) view).getChildAt(i), out);
    }

    private static String all(View view) {
        StringBuilder out = new StringBuilder();
        if (view instanceof TextView) out.append(((TextView) view).getText()).append('\n');
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) out.append(all(((ViewGroup) view).getChildAt(i)));
        }
        return out.toString();
    }

    @Test
    public void touchClosingFallbackPairingHelpLeavesNoKeyboardFrame() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        onWithEndpoint();
        HomeShortcuts.remove(app, HomeShortcut.PAIR_PC);
        View row = open().findViewById(R.id.connect_help);
        assertTrue(row.isShown());
        assertTrue(row.isInTouchMode());
        row.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(dialog.isShowing());
        assertTrue(row.isInTouchMode());
        assertFalse(row.hasFocus());
    }
    @Test
    public void touchClosingPairingShortcutHelpLeavesNoKeyboardFrame() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        onWithEndpoint();
        MainActivity home = open();
        View tile = home.findViewById(R.id.home_shortcuts).findViewWithTag(HomeShortcut.PAIR_PC);
        assertNotNull(tile);
        assertTrue(tile.isShown());
        assertEquals(View.GONE, home.findViewById(R.id.connect_help).getVisibility());
        tile.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(dialog.isShowing());
        assertTrue(tile.isInTouchMode());
        assertFalse(tile.hasFocus());
    }

    @Test
    public void touchReturnFromKeepAliveProtectionLeavesNoKeyboardFrame() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        ActivityController<MainActivity> controller = start();
        View target = controller.get().findViewById(R.id.keep_alive_subtext);
        assertTrue(target.isShown());
        target.performClick();
        Intent intent = shadowOf(controller.get()).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(ProtectionActivity.class.getName(), intent.getComponent().getClassName());
        assertTrue(intent.getBooleanExtra(ProtectionActivity.EXTRA_FOCUS_LEVEL, false));
        controller.windowFocusChanged(false).pause().stop();
        ActivityController<ProtectionActivity> protection = Robolectric.buildActivity(
                ProtectionActivity.class, intent).setup();
        protection.windowFocusChanged(false);
        ShadowLooper.idleMainLooper();
        protection.windowFocusChanged(true);
        ShadowLooper.idleMainLooper();
        ViewGroup options = protection.get().findViewById(R.id.protection_level_options);
        KeepADBTrustedNetwork.ProtectionLevel stored = KeepADBTrustedNetwork.getProtectionLevel(protection.get());
        int index = stored == KeepADBTrustedNetwork.ProtectionLevel.LEGACY_ALL_WIFI ? 0
                : stored == KeepADBTrustedNetwork.ProtectionLevel.LEGACY_NAME_LIST ? 1
                : stored == KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY ? 2 : 3;
        assertTrue("posted review target receives focus", options.getChildAt(index).hasFocus());
        protection.get().finish();
        protection.pause().stop().destroy();
        controller.restart().start().resume();
        Object root = org.robolectric.util.ReflectionHelpers.callInstanceMethod(target, "getViewRootImpl");
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(root, "dispatchAppVisibility",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class, true));
        controller.windowFocusChanged(true);
        ShadowLooper.idleMainLooper();
        assertTrue(target.isInTouchMode());
        assertFalse(target.hasFocus());
        View focused = controller.get().getWindow().getDecorView().findFocus();
        assertTrue("touch return must not focus another control", focused == null
                || (focused instanceof ViewGroup && !focused.isClickable()));
    }

}
