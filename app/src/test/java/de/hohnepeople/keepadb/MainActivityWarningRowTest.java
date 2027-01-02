package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import de.hohnepeople.keepadb.ui.KeepADBWarningRow;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;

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

/**
 * #963: a home warning is one compact row; a tap on the row (not on its buttons) opens the
 * explanation below it. Collapsed is the default, the state belongs to the warning and survives
 * the periodic refresh and a rotation, a warning that goes away and returns starts collapsed, and
 * the action and close buttons work while the row is collapsed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainActivityWarningRowTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private final java.util.List<ActivityController<MainActivity>> controllers = new java.util.ArrayList<>();
    private KeepADBForceTestSupport.TestClock clock;

    @Before
    public void setUp() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting(context);
        KeepADBForceMode.resetForTesting();
        clock = new KeepADBForceTestSupport.TestClock();
        KeepADBForceMode.setClockForTesting(clock);
        KeepADBPreferences.setAppLanguage(context, "en");
        // All is fine: every permission is there, nothing is marked.
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        setBatteryExempt(true);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
    }

    @After
    public void tearDown() {
        for (ActivityController<MainActivity> controller : controllers) {
            try {
                controller.pause().stop().destroy();
            } catch (RuntimeException ignored) {
                // Already destroyed.
            }
        }
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBForceMode.resetForTesting();
        KeepADB.resetForTesting();
    }

    private ActivityController<MainActivity> start() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(controller);
        return controller;
    }

    private void setBatteryExempt(boolean exempt) {
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), exempt);
    }

    /** Keep-Alive is on and the battery exemption is missing: the "Keep-Alive is limited" card. */
    private void makeKeepAliveLimited() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        setBatteryExempt(false);
    }

    private static KeepADBWarningRow row(MainActivity activity, int cardId) {
        return activity.findViewById(cardId).findViewById(R.id.warning_row);
    }

    private static View info(MainActivity activity, int cardId) {
        return activity.findViewById(cardId).findViewById(R.id.warning_info);
    }

    private static View details(MainActivity activity, int cardId) {
        return activity.findViewById(cardId).findViewById(R.id.warning_details);
    }

    private static TextView text(MainActivity activity, int cardId) {
        return activity.findViewById(cardId).findViewById(R.id.home_warning_text);
    }

    // ---- Default and toggling ---------------------------------------------------------------------------

    @Test
    public void aWarningStartsCollapsedWithTheExplanationHidden() {
        makeKeepAliveLimited();
        MainActivity activity = start().get();

        assertEquals(View.VISIBLE, activity.findViewById(R.id.warning_limited).getVisibility());
        assertFalse(row(activity, R.id.warning_limited).isExpanded());
        assertEquals(View.GONE, details(activity, R.id.warning_limited).getVisibility());
        assertEquals(context.getString(R.string.card_state_collapsed),
                info(activity, R.id.warning_limited).getStateDescription());
    }

    @Test
    public void aTapOnTheRowOpensAndClosesTheExplanationWithTheListOfMissingItems() {
        makeKeepAliveLimited();
        MainActivity activity = start().get();
        KeepADBWarningRow row = row(activity, R.id.warning_limited);

        row.performClick();

        assertTrue(row.isExpanded());
        assertEquals(View.VISIBLE, details(activity, R.id.warning_limited).getVisibility());
        assertEquals(context.getString(R.string.card_state_expanded),
                info(activity, R.id.warning_limited).getStateDescription());
        assertEquals(context.getString(R.string.home_warning_limited_text) + "\n"
                        + context.getString(R.string.onboarding_perm_battery_title),
                text(activity, R.id.warning_limited).getText().toString());

        row.performClick();

        assertFalse(row.isExpanded());
        assertEquals(View.GONE, details(activity, R.id.warning_limited).getVisibility());
        assertEquals(context.getString(R.string.card_state_collapsed),
                info(activity, R.id.warning_limited).getStateDescription());
    }

    /** #1466: the title is read as text; only the info control opens and closes the explanation. */
    @Test
    public void theInfoControlIsTheOnlyExpandButtonOfARow() {
        makeKeepAliveLimited();
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        MainActivity activity = start().get();
        for (int card : new int[] {R.id.warning_limited, R.id.force_warning_panel}) {
            KeepADBWarningRow row = row(activity, card);
            assertFalse("no keyboard stop", row.isFocusable());
            assertNull(row.getStateDescription());
            AccessibilityNodeInfo node = row.createAccessibilityNodeInfo();
            assertFalse(node.isFocusable());
            assertFalse("no button for TalkBack", node.isClickable());
            assertFalse(node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK));
            assertFalse(android.widget.Button.class.getName().contentEquals(node.getClassName()));
            assertTrue("the title and the icon are one text stop", node.isScreenReaderFocusable());
            assertTrue(row.getContentDescription().toString().startsWith(context.getString(
                    card == R.id.warning_limited ? R.string.home_warning_limited_title
                            : R.string.force_card_title)));

            AccessibilityNodeInfo info = info(activity, card).createAccessibilityNodeInfo();
            assertTrue(info.isFocusable() && info.isClickable());
            assertTrue(info.getContentDescription().toString().startsWith("Details about "));
            assertEquals(context.getString(R.string.card_state_collapsed), info.getStateDescription());
        }
        // The two buttons stay separate focus targets of at least 48dp.
        float density = activity.getResources().getDisplayMetrics().density;
        View action = activity.findViewById(R.id.warning_limited).findViewById(R.id.home_warning_action);
        View info = activity.findViewById(R.id.warning_limited).findViewById(R.id.warning_info);
        assertTrue(action.isFocusable() && info.isFocusable());
        assertTrue(((android.widget.Button) action).getMinHeight() >= Math.round(48 * density));
        assertEquals(Math.round(48 * density), info.getLayoutParams().width);
        assertEquals(Math.round(48 * density), info.getLayoutParams().height);
    }

    // ---- The buttons work while collapsed ---------------------------------------------------------------

    @Test
    public void theActionFiresWhileCollapsedAndDoesNotOpenTheRow() {
        makeKeepAliveLimited();
        MainActivity activity = start().get();

        activity.findViewById(R.id.warning_limited).findViewById(R.id.home_warning_action).performClick();

        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull("the action opens the matching step", intent);
        assertEquals(OnboardingActivity.class.getName(), intent.getComponent().getClassName());
        assertFalse("a tap on a button is not a tap on the row", row(activity, R.id.warning_limited).isExpanded());
        assertEquals(View.GONE, details(activity, R.id.warning_limited).getVisibility());
    }

    @Test
    public void theInfoControlOpensAndClosesTheExplanation() {
        makeKeepAliveLimited();
        MainActivity activity = start().get();
        View info = activity.findViewById(R.id.warning_limited).findViewById(R.id.warning_info);
        assertEquals("Details about Keep-Alive is limited", info.getContentDescription().toString());
        assertEquals(context.getString(R.string.card_state_collapsed), info.getStateDescription());

        info.performClick();

        assertTrue(row(activity, R.id.warning_limited).isExpanded());
        assertEquals(View.VISIBLE, details(activity, R.id.warning_limited).getVisibility());
        assertEquals(context.getString(R.string.card_state_expanded), info.getStateDescription());

        info.performClick();

        assertFalse(row(activity, R.id.warning_limited).isExpanded());
        assertEquals(View.GONE, details(activity, R.id.warning_limited).getVisibility());
    }

    /** #1466: one open explanation at a time, so several warnings never push the switch away. */
    @Test
    public void openingAnExplanationClosesTheOneBefore() {
        makeKeepAliveLimited();
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        MainActivity activity = start().get();

        row(activity, R.id.force_warning_panel).performClick();
        activity.findViewById(R.id.warning_limited).findViewById(R.id.warning_info).performClick();

        assertFalse(row(activity, R.id.force_warning_panel).isExpanded());
        assertEquals(View.GONE, details(activity, R.id.force_warning_panel).getVisibility());
        assertTrue(row(activity, R.id.warning_limited).isExpanded());
    }

    /** #1466 (H-1): four collapsed warnings leave the room the prototype gives the controls. */
    @Test
    @Config(sdk = 34, qualifiers = "w360dp-h800dp-xhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void fourCollapsedWarningsStayCompact() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED, true).commit();
        for (String language : new String[] {"en", "de"}) {
            assertCompact(language, R.id.warning_system, R.id.force_warning_panel,
                    R.id.warning_less_secure, R.id.warning_fixed_port);
        }
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertTrue(KeepADBForceMode.endNow(context));
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
        makeKeepAliveLimited();
        connectToUnknownNetwork();
        assertCompact("en", R.id.warning_fixed_port_active, R.id.warning_network, R.id.warning_limited);
    }

    private void connectToUnknownNetwork() {
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        shadowOf((android.net.wifi.WifiManager) context.getSystemService(Context.WIFI_SERVICE))
                .setConnectionInfo(new android.net.wifi.WifiInfo.Builder()
                        .setBssid("02:11:22:33:44:55").build());
    }

    private void assertCompact(String language, int... cards) {
        org.robolectric.RuntimeEnvironment.setQualifiers("+" + language);
        MainActivity activity = start().get();
        assertEquals(language, activity.getResources().getConfiguration().getLocales().get(0).getLanguage());
        float density = activity.getResources().getDisplayMetrics().density;
        StringBuilder heights = new StringBuilder(language).append(' ');
        boolean compact = true;
        for (int id : cards) {
            View card = activity.findViewById(id);
            float height = card.getHeight() / density;
            heights.append(activity.getResources().getResourceEntryName(id)).append(' ').append(height)
                    .append(row(activity, id).isActionStacked() ? " stacked, " : ", ");
            compact &= card.isShown() && height <= 56;
            compact &= ((android.view.ViewGroup.MarginLayoutParams) card.getLayoutParams()).bottomMargin
                    == Math.round(4 * density);
        }
        assertTrue(heights.toString(), compact);
    }

    // ---- State: refresh, rotation, a warning that returns ------------------------------------------------

    @Test
    public void anOpenRowStaysOpenAcrossTheRefreshAndFollowsTheNewText() {
        makeKeepAliveLimited();
        ActivityController<MainActivity> controller = start();
        MainActivity activity = controller.get();
        row(activity, R.id.warning_limited).performClick();

        // The periodic refresh: the screen is drawn again, and what is missing changed meanwhile.
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        controller.pause().resume();

        assertTrue(row(activity, R.id.warning_limited).isExpanded());
        assertEquals(View.VISIBLE, details(activity, R.id.warning_limited).getVisibility());
        assertTrue(text(activity, R.id.warning_limited).getText().toString()
                .contains(context.getString(R.string.notification_permission_panel_title)));
        assertEquals(context.getString(R.string.card_state_expanded),
                info(activity, R.id.warning_limited).getStateDescription());
    }

    @Test
    public void aCollapsedRowStaysCollapsedAcrossTheRefresh() {
        makeKeepAliveLimited();
        ActivityController<MainActivity> controller = start();
        MainActivity activity = controller.get();

        controller.pause().resume();

        assertFalse(row(activity, R.id.warning_limited).isExpanded());
        assertEquals(View.GONE, details(activity, R.id.warning_limited).getVisibility());
    }

    @Test
    public void everyWarningKeepsItsOwnState() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        MainActivity activity = start().get();
        assertEquals(View.VISIBLE, activity.findViewById(R.id.warning_system).getVisibility());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.warning_less_secure).getVisibility());

        row(activity, R.id.warning_system).performClick();

        assertTrue(row(activity, R.id.warning_system).isExpanded());
        assertFalse(row(activity, R.id.warning_less_secure).isExpanded());
        assertEquals(View.GONE, details(activity, R.id.warning_less_secure).getVisibility());
    }

    @Test
    public void anOpenRowStaysOpenAcrossARotation() {
        makeKeepAliveLimited();
        ActivityController<MainActivity> first = start();
        row(first.get(), R.id.warning_limited).performClick();
        Bundle state = new Bundle();
        first.saveInstanceState(state).pause().stop().destroy();

        ActivityController<MainActivity> second = Robolectric.buildActivity(MainActivity.class)
                .create(state).start().restoreInstanceState(state).resume().visible();
        controllers.add(second);

        MainActivity activity = second.get();
        assertTrue(row(activity, R.id.warning_limited).isExpanded());
        assertEquals(View.VISIBLE, details(activity, R.id.warning_limited).getVisibility());
    }

    @Test
    public void aWarningThatGoesAwayAndReturnsStartsCollapsed() {
        makeKeepAliveLimited();
        ActivityController<MainActivity> controller = start();
        MainActivity activity = controller.get();
        row(activity, R.id.warning_limited).performClick();
        assertTrue(row(activity, R.id.warning_limited).isExpanded());

        controller.pause();
        setBatteryExempt(true);
        controller.resume();
        assertEquals(View.GONE, activity.findViewById(R.id.warning_limited).getVisibility());

        controller.pause();
        setBatteryExempt(false);
        controller.resume();
        assertEquals(View.VISIBLE, activity.findViewById(R.id.warning_limited).getVisibility());
        assertFalse("it returned: collapsed again", row(activity, R.id.warning_limited).isExpanded());
        assertEquals(View.GONE, details(activity, R.id.warning_limited).getVisibility());
    }

    // ---- The force panel -----------------------------------------------------------------------------

    @Test
    public void theForcePanelKeepsTheRemainingTimeInTheCollapsedRowAndOpensTheExplanation() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOURS_24, false));
        MainActivity activity = start().get();
        KeepADBWarningRow row = row(activity, R.id.force_warning_panel);
        View panel = activity.findViewById(R.id.force_warning_panel);

        assertEquals(View.VISIBLE, panel.getVisibility());
        assertFalse(row.isExpanded());
        String title = ((TextView) panel.findViewById(R.id.force_warning_title)).getText().toString();
        TextView label = panel.findViewById(R.id.force_warning_title);
        android.text.Spanned styled = (android.text.Spanned) label.getText();
        for (android.text.style.RelativeSizeSpan span : styled.getSpans(
                0, styled.length(), android.text.style.RelativeSizeSpan.class)) {
            assertTrue("the duration is at least 14 sp", label.getTextSize() * span.getSizeChange()
                    >= 14 * context.getResources().getDisplayMetrics().scaledDensity);
        }
        assertTrue(title, title.startsWith(context.getString(R.string.force_card_title)));
        assertTrue("the end time is state and stays in the row: " + title, title.contains("Active until "));
        assertEquals(View.GONE, panel.findViewById(R.id.warning_details).getVisibility());
        assertFalse("the way to Settings is part of the explanation",
                panel.findViewById(R.id.btn_force_settings).isShown());

        row.performClick();

        assertTrue(row.isExpanded());
        assertEquals(View.VISIBLE, panel.findViewById(R.id.warning_details).getVisibility());
        assertTrue(((TextView) panel.findViewById(R.id.force_warning_text)).getText().toString()
                .startsWith("Wifi-ADB is turned back on in every network."));
        assertEquals("Settings", ((TextView) panel.findViewById(R.id.btn_force_settings)).getText().toString());
    }

    @Test
    public void theForcePanelSaysNoEndTimeInItsRowWhenUnlimited() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.UNLIMITED, true));
        MainActivity activity = start().get();

        String title = ((TextView) activity.findViewById(R.id.force_warning_title)).getText().toString();

        assertTrue(title, title.contains(context.getString(R.string.force_status_unlimited)));
        assertEquals(context.getString(R.string.force_card_title) + ", "
                        + context.getString(R.string.force_status_unlimited),
                row(activity, R.id.force_warning_panel).getContentDescription().toString());
    }

    @Test
    public void theEndActionOfTheForcePanelFiresWhileCollapsed() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        MainActivity activity = start().get();

        activity.findViewById(R.id.btn_force_end).performClick();

        assertFalse(KeepADBForceMode.isActive(context));
        assertEquals(View.GONE, activity.findViewById(R.id.force_warning_panel).getVisibility());
    }

    @Test
    public void theForcePanelStartsCollapsedAgainAfterTheModeEndedAndCameBack() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        ActivityController<MainActivity> controller = start();
        MainActivity activity = controller.get();
        row(activity, R.id.force_warning_panel).performClick();
        assertTrue(row(activity, R.id.force_warning_panel).isExpanded());

        activity.findViewById(R.id.btn_force_end).performClick();
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        controller.pause().resume();

        assertEquals(View.VISIBLE, activity.findViewById(R.id.force_warning_panel).getVisibility());
        assertFalse(row(activity, R.id.force_warning_panel).isExpanded());
    }

    // ---- The list of security reasons reuses the card but opens nothing -------------------------------------

    @Test
    public void theWarningsListShowsRowsThatAreNoTapTargetAndHaveNoChevron() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        WarningsActivity list = Robolectric.buildActivity(WarningsActivity.class).setup().get();

        KeepADBWarningRow row = list.findViewById(R.id.warning_row);

        assertNotNull(row);
        assertFalse(row.isClickable());
        assertFalse(row.isFocusable());
        assertNull(row.getStateDescription());
        assertNull(((TextView) list.findViewById(R.id.home_warning_title))
                .getCompoundDrawablesRelative()[2]);
    }

    /** #1464: Home speaks a new warning once; returning, redrawing and recreating stay silent. */
    @Test
    public void homeAnnouncesAWarningOncePerEpisode() {
        makeKeepAliveLimited();
        ActivityController<MainActivity> controller = start();
        controller.windowFocusChanged(true);
        assertEquals("no screen reader yet", 0, limitedAnnouncements(controller.get()));

        // The user turns TalkBack on while the warning is active and comes back.
        controller.windowFocusChanged(false).pause();
        turnScreenReaderOn();
        controller.resume();
        assertEquals("not active yet", 0, limitedAnnouncements(controller.get()));
        controller.windowFocusChanged(true);
        assertEquals(1, limitedAnnouncements(controller.get()));

        controller.pause().resume();
        assertEquals(1, limitedAnnouncements(controller.get()));
        controller.recreate();
        controller.windowFocusChanged(true);
        assertEquals(1, limitedAnnouncements(controller.get()));

        setBatteryExempt(true);
        controller.pause().resume();
        setBatteryExempt(false);
        controller.pause().resume();
        assertEquals("the cause ended and came back", 2, limitedAnnouncements(controller.get()));
    }

    /** #1464: the volume keys turn TalkBack on; Home keeps the focus and draws nothing anew. */
    @Test
    public void homeSpeaksAWaitingWarningAsSoonAsAReaderIsTurnedOn() {
        android.view.accessibility.AccessibilityManager manager =
                context.getSystemService(android.view.accessibility.AccessibilityManager.class);
        shadowOf(manager).setEnabled(true); // a password manager, no reader
        makeKeepAliveLimited();
        ActivityController<MainActivity> controller = start();
        controller.windowFocusChanged(true);
        assertEquals(0, limitedAnnouncements(controller.get()));

        bindScreenReader();
        assertEquals("connected, but Android has not said so", 0, limitedAnnouncements(controller.get()));
        shadowOf(manager).setTouchExplorationEnabled(true);
        assertEquals(1, limitedAnnouncements(controller.get()));
    }

    /** #1464: opening tells the new state once; the text inside is read on its own focus stop. */
    @Test
    public void openingAnExplanationReportsTheStateOnlyOnce() {
        turnScreenReaderOn();
        makeKeepAliveLimited();
        ActivityController<MainActivity> controller = start();
        controller.windowFocusChanged(true);
        MainActivity activity = controller.get();
        assertEquals(1, limitedAnnouncements(activity));
        View info = info(activity, R.id.warning_limited);

        for (int state : new int[] {R.string.card_state_expanded, R.string.card_state_collapsed}) {
            int before = contentChanges().size();
            info.performClick();

            java.util.List<AccessibilityEvent> events = contentChanges();
            assertEquals("on the whole screen", java.util.List.of(info),
                    events.subList(before, events.size()).stream()
                    .filter(e -> (e.getContentChangeTypes()
                            & AccessibilityEvent.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION) != 0)
                    .map(MainActivityWarningRowTest::source).collect(java.util.stream.Collectors.toList()));
            assertEquals(activity.getString(state), String.valueOf(info.getStateDescription()));
            assertEquals("no news in it", 1, limitedAnnouncements(activity));
        }
        assertTrue("the text stays a stop of its own",
                text(activity, R.id.warning_limited).isFocusable());
    }

    /** #1464: the open explanation changes with the new reason, but only one update is spoken. */
    @Test
    public void aReasonThatJoinsAnOpenWarningIsSpokenOnceAndByName() {
        turnScreenReaderOn();
        makeKeepAliveLimited();
        ActivityController<MainActivity> controller = start();
        controller.windowFocusChanged(true);
        MainActivity activity = controller.get();
        row(activity, R.id.warning_limited).performClick();
        assertEquals(java.util.List.of("Keep-Alive is limited, Battery optimization"),
                spoken(activity, R.id.warning_limited));

        shadowOf((Application) context).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        controller.pause().resume();

        assertTrue(text(activity, R.id.warning_limited).getText().toString().contains("Notifications"));
        assertTrue(row(activity, R.id.warning_limited).isExpanded());
        assertEquals(java.util.List.of("Keep-Alive is limited, Battery optimization",
                "Keep-Alive is limited, Notifications"), spoken(activity, R.id.warning_limited));

        // One of the causes ends: the open text gets shorter, which is no new warning.
        setBatteryExempt(true);
        controller.pause().resume();
        assertEquals(2, spoken(activity, R.id.warning_limited).size());
    }

    /** #1464: the same for the force card, whose own layout repeats the explanation. */
    @Test
    public void aForceModeStartedAgainWhileItsWarningIsOpenIsSpokenOnce() {
        turnScreenReaderOn();
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        ActivityController<MainActivity> controller = start();
        controller.windowFocusChanged(true);
        MainActivity activity = controller.get();
        row(activity, R.id.force_warning_panel).performClick();
        assertEquals(1, spoken(activity, R.id.force_warning_panel).size());
        CharSequence before = ((TextView) activity.findViewById(R.id.force_warning_text)).getText();

        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.UNLIMITED, true));
        controller.pause().resume();

        assertFalse(android.text.TextUtils.equals(before,
                ((TextView) activity.findViewById(R.id.force_warning_text)).getText()));
        java.util.List<String> spoken = spoken(activity, R.id.force_warning_panel);
        assertEquals(2, spoken.size());
        assertEquals("Force mode on, Active, no end time", spoken.get(1));
    }

    // ---- #1464: what was spoken survives the end of the process ---------------------------------

    private static final String LIMITED_BATTERY = "Keep-Alive is limited, Battery optimization";

    /** Android ended the process: static memory is gone and the preferences come from the disk. */
    private void startNewProcess() {
        for (ActivityController<MainActivity> controller : controllers) controller.pause().stop().destroy();
        controllers.clear();
        try {
            org.robolectric.util.ReflectionHelpers.callStaticMethod(
                    Class.forName("android.app.QueuedWork"), "waitToFinish"); // apply() reached the disk
            org.robolectric.util.ReflectionHelpers.setStaticField(
                    Class.forName("android.app.ContextImpl"), "sSharedPrefsCache", null);
            for (Class<?> owner : new Class<?>[] {KeepADBWarningRow.class, KeepADBWarningState.class}) {
                for (java.lang.reflect.Field field : owner.getDeclaredFields()) {
                    if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())
                            || !java.util.Collection.class.isAssignableFrom(field.getType())) continue;
                    field.setAccessible(true);
                    ((java.util.Collection<?>) field.get(null)).clear();
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** Opens Home with the focus and returns what the card then speaks. */
    private java.util.List<String> openHome(int cardId) {
        ActivityController<MainActivity> controller = start();
        controller.windowFocusChanged(true);
        return spoken(controller.get(), cardId);
    }

    @Test
    public void anUnchangedWarningStaysSilentInANewProcess() {
        turnScreenReaderOn();
        makeKeepAliveLimited();
        assertEquals(java.util.List.of(LIMITED_BATTERY), openHome(R.id.warning_limited));

        startNewProcess();
        assertEquals(java.util.List.of(), openHome(R.id.warning_limited));
        startNewProcess();
        assertEquals(java.util.List.of(), openHome(R.id.warning_limited));
    }

    @Test
    public void aNewProcessNamesOnlyTheReasonThatJoined() {
        turnScreenReaderOn();
        makeKeepAliveLimited();
        assertEquals(1, openHome(R.id.warning_limited).size());

        startNewProcess();
        shadowOf((Application) context).denyPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        assertEquals(java.util.List.of(
                "Keep-Alive is limited, Notifications, Detection in the background"),
                openHome(R.id.warning_limited));

        startNewProcess();
        assertEquals("all three are known", java.util.List.of(), openHome(R.id.warning_limited));
    }

    @Test
    public void aWarningThatEndedAndReturnedIsSpokenAgainInANewProcess() {
        turnScreenReaderOn();
        makeKeepAliveLimited();
        assertEquals(1, openHome(R.id.warning_limited).size());

        startNewProcess();
        setBatteryExempt(true);
        assertEquals(java.util.List.of(), openHome(R.id.warning_limited));
        startNewProcess();
        setBatteryExempt(false);
        assertEquals(java.util.List.of(LIMITED_BATTERY), openHome(R.id.warning_limited));
        startNewProcess();
        assertEquals(java.util.List.of(), openHome(R.id.warning_limited));
    }

    @Test
    public void whatNobodyCouldHearIsStillSpokenInALaterProcess() {
        makeKeepAliveLimited();
        assertEquals("no reader", java.util.List.of(), openHome(R.id.warning_limited));

        startNewProcess();
        turnScreenReaderOn();
        assertEquals(java.util.List.of(LIMITED_BATTERY), openHome(R.id.warning_limited));

        // The reader goes off and on again around a process end.
        shadowOf(context.getSystemService(android.view.accessibility.AccessibilityManager.class))
                .setEnabled(false);
        startNewProcess();
        assertEquals(java.util.List.of(), openHome(R.id.warning_limited));
        turnScreenReaderOn();
        assertEquals(java.util.List.of(), spoken(controllers.get(0).get(), R.id.warning_limited));
    }

    @Test
    public void theForceCardIsSpokenOncePerActivationAcrossProcesses() {
        turnScreenReaderOn();
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.UNLIMITED, true));
        assertEquals(1, openHome(R.id.force_warning_panel).size());
        startNewProcess();
        assertEquals(java.util.List.of(), openHome(R.id.force_warning_panel));

        startNewProcess();
        assertTrue(KeepADBForceMode.endNow(context));
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.UNLIMITED, true));
        assertEquals(1, openHome(R.id.force_warning_panel).size());
    }

    /** #1466 (W-5): the open fixed port and the current network follow the same rule. */
    @Test
    public void theLiveWarningsAreSpokenOncePerEpisodeAcrossProcesses() {
        turnScreenReaderOn();
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        connectToUnknownNetwork();
        ActivityController<MainActivity> controller = start();
        controller.windowFocusChanged(true);
        assertEquals(java.util.List.of("Unencrypted fixed port is open"),
                spoken(controller.get(), R.id.warning_fixed_port_active));
        assertEquals(java.util.List.of("Current network is unknown"),
                spoken(controller.get(), R.id.warning_network));
        controller.pause().resume();
        assertEquals(1, spoken(controller.get(), R.id.warning_fixed_port_active).size());
        assertEquals(1, spoken(controller.get(), R.id.warning_network).size());

        startNewProcess();
        assertEquals(java.util.List.of(), openHome(R.id.warning_fixed_port_active));
        assertEquals(java.util.List.of(), spoken(controllers.get(0).get(), R.id.warning_network));

        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        KeepADBWarningState.observe(context); // as after every change of the port
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
        startNewProcess();
        assertEquals(1, openHome(R.id.warning_fixed_port_active).size());
    }

    /** "Reset App" clears the stored data and ends the process. */
    @Test
    public void aResetAppStartsWithoutSpokenWarnings() {
        turnScreenReaderOn();
        makeKeepAliveLimited();
        assertEquals(1, openHome(R.id.warning_limited).size());

        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        startNewProcess();
        KeepADBPreferences.setAppLanguage(context, "en");
        makeKeepAliveLimited();
        assertEquals(java.util.List.of(LIMITED_BATTERY), openHome(R.id.warning_limited));
    }

    private void turnScreenReaderOn() {
        bindScreenReader();
        shadowOf(context.getSystemService(android.view.accessibility.AccessibilityManager.class))
                .setEnabled(true);
    }

    private void bindScreenReader() {
        android.accessibilityservice.AccessibilityServiceInfo reader =
                new android.accessibilityservice.AccessibilityServiceInfo();
        reader.feedbackType = android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_SPOKEN;
        shadowOf(context.getSystemService(android.view.accessibility.AccessibilityManager.class))
                .setEnabledAccessibilityServiceList(java.util.List.of(reader));
    }

    private java.util.List<AccessibilityEvent> contentChanges() {
        // Android holds state and content updates back for 100 ms to merge them.
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));
        return shadowOf(context.getSystemService(android.view.accessibility.AccessibilityManager.class))
                .getSentAccessibilityEvents().stream()
                .filter(e -> e.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
                .collect(java.util.stream.Collectors.toList());
    }

    private static View source(AccessibilityEvent event) {
        return shadowOf((android.view.accessibility.AccessibilityRecord) event).getSourceRoot();
    }

    /** What TalkBack speaks unasked: every update sent by any live region inside the card. */
    private java.util.List<String> spoken(MainActivity activity, int cardId) {
        View card = activity.findViewById(cardId);
        java.util.List<String> spoken = new java.util.ArrayList<>();
        for (AccessibilityEvent event : contentChanges()) {
            View source = source(event);
            if (source == null || source.getAccessibilityLiveRegion() == View.ACCESSIBILITY_LIVE_REGION_NONE) {
                continue;
            }
            for (Object at = source; at instanceof View; at = ((View) at).getParent()) {
                if (at != card) continue;
                assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, source.getAccessibilityLiveRegion());
                spoken.add(event.getContentDescription() != null
                        ? event.getContentDescription().toString() : event.getText().toString());
            }
        }
        return spoken;
    }

    private long limitedAnnouncements(MainActivity activity) {
        String title = activity.getString(R.string.home_warning_limited_title);
        return contentChanges().stream().filter(e -> source(e) != null
                && source(e).getAccessibilityLiveRegion() == View.ACCESSIBILITY_LIVE_REGION_POLITE
                && String.valueOf(e.getContentDescription()).startsWith(title)).count();
    }
}
