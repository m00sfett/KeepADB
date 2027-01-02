package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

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
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/** #1441: the overview with its three groups, the topic pages and the way between them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsOverviewTest {
    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    private Application app;
    private ActivityController<SettingsActivity> controller;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        Settings.Global.putInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, 5);
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS,
                Manifest.permission.POST_NOTIFICATIONS);
    }

    @After
    public void tearDown() {
        if (controller != null) controller.pause().stop().destroy();
        KeepADBTimer.resetForTesting();
        KeepADB.resetForTesting(app);
    }

    private SharedPreferences prefs() {
        return app.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    private SettingsActivity open(Intent intent) {
        controller = Robolectric.buildActivity(SettingsActivity.class, intent).setup();
        ShadowLooper.idleMainLooper();
        return controller.get();
    }

    private SettingsActivity open() {
        return open(new Intent(app, SettingsActivity.class));
    }

    private static List<Catalog.Topic> topics() {
        List<Catalog.Topic> topics = new ArrayList<>();
        for (Catalog.Group group : KeepADBSettingsCatalog.CATALOG.groups) topics.addAll(group.topics);
        return topics;
    }

    private static String title(SettingsActivity activity) {
        return ((TextView) activity.findViewById(R.id.settings_title)).getText().toString();
    }

    private static boolean overviewShown(SettingsActivity activity) {
        return activity.findViewById(R.id.settings_overview).isShown();
    }

    private static String spoken(SettingsActivity activity, String topic) {
        return activity.topicRow(topic).getContentDescription().toString();
    }

    @Test
    public void theOverviewShowsThreeNamedGroupsWithOneRowPerTopicBelowTheSearchSlot() {
        SettingsActivity activity = open();
        ViewGroup overview = activity.findViewById(R.id.settings_overview);
        assertTrue(overviewShown(activity));
        assertEquals("S-1: the search is first and scrolls with the list",
                R.id.settings_search_container, overview.getChildAt(0).getId());
        List<String> shown = new ArrayList<>();
        ViewGroup groups = activity.findViewById(R.id.settings_groups);
        for (int i = 0; i < groups.getChildCount(); i++) {
            View child = groups.getChildAt(i);
            if (child instanceof TextView) {
                assertTrue("a heading for TalkBack", child.isAccessibilityHeading());
                shown.add("# " + ((TextView) child).getText());
            } else {
                ViewGroup panel = (ViewGroup) child;
                for (int j = 0; j < panel.getChildCount(); j++) {
                    KeepADBValueRow row = (KeepADBValueRow) panel.getChildAt(j);
                    shown.add(((TextView) row.getChildAt(0)).getText().toString());
                    assertFalse("a current value", ((TextView) row.getChildAt(1)).getText()
                            .toString().isEmpty() && !shown.contains("Help & feedback"));
                }
            }
        }
        assertEquals(List.of("# Connection & protection", "Connection", "Keep-Alive", "Protection",
                "# Automation & integrations", "Timer", "Profile switches", "Automation", "Webhook",
                "# App & help", "Home screen", "Notifications", "Privacy", "Appearance",
                "Diagnostics & Maintenance", "Help & feedback"), shown);
    }

    @Test
    public void everyRowShowsTheCurrentValueAndFollowsAChange() {
        SettingsActivity activity = open();
        assertEquals("Connection, Allowed", spoken(activity, "connection"));
        assertEquals("Keep-Alive, Off", spoken(activity, "keep_alive"));
        assertEquals("Timer, Default: 1 h", spoken(activity, "timer"));
        assertEquals("Profile switches, 0 of 3 set up", spoken(activity, "profiles"));
        assertEquals("Automation, Off", spoken(activity, "automation"));
        assertEquals("Webhook, Not set up", spoken(activity, "webhook"));
        assertEquals("Home screen, Timer · Protection · Pair a PC", spoken(activity, "home"));
        assertEquals("Notifications, On", spoken(activity, "notifications"));
        assertEquals("Privacy, 0 of 4 on", spoken(activity, "privacy"));
        assertEquals("Diagnostics & Maintenance, Wifi-ADB is off", spoken(activity, "diagnostics"));
        assertTrue(spoken(activity, "appearance").contains(" · "));

        prefs().edit().putBoolean("keep_alive_enabled", true)
                .putBoolean("automation_enabled", true)
                .putBoolean("privacy_mode_enabled", true)
                .putString("register_webhook_url", "https://secret-host.example/x").commit();
        controller.pause().resume();
        assertEquals("Keep-Alive waits and says why", "Keep-Alive, On · no Wi-Fi",
                spoken(activity, "keep_alive"));
        assertEquals("Automation, On", spoken(activity, "automation"));
        assertEquals("Privacy, 1 of 4 on", spoken(activity, "privacy"));
        assertEquals("a saved target that is not used", "Webhook, Off", spoken(activity, "webhook"));
        KeepADBTimer.start(app, KeepADBTimer.Duration.MINUTES_30, "test");
        controller.pause().resume();
        assertTrue(spoken(activity, "timer"), spoken(activity, "timer").contains("left"));

        shadowOf(app).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        controller.pause().resume();
        assertEquals("Connection, System permission not granted", spoken(activity, "connection"));
        assertTrue(activity.findViewById(R.id.settings_permission_panel).isShown());
    }

    /** P-2: walking through every page and back writes no setting. */
    @Test
    public void everyRowOpensItsPageAndBackReturnsWithoutChangingASetting() {
        SettingsActivity activity = open();
        Map<String, ?> before = new HashMap<>(prefs().getAll());
        for (Catalog.Topic topic : topics()) {
            activity.topicRow(topic.id).performClick();
            ShadowLooper.idleMainLooper();
            if (activity.page(topic.id) == null) {
                assertEquals("protection", topic.id);
                assertEquals(ProtectionActivity.class.getName(), shadowOf(activity)
                        .getNextStartedActivity().getComponent().getClassName());
                assertTrue(overviewShown(activity));
                continue;
            }
            assertEquals(topic.id, activity.currentTopic());
            assertEquals(activity.getString(topic.titleRes), title(activity));
            assertFalse("only the page is visible", overviewShown(activity));
            assertNull(shadowOf(activity).getNextStartedActivity());
            activity.onBackPressed();
            ShadowLooper.idleMainLooper();
            assertTrue(topic.id, overviewShown(activity));
            assertEquals("Settings", title(activity));
        }
        assertFalse(activity.isFinishing());
        assertEquals(before, prefs().getAll());
        activity.findViewById(R.id.btn_back).performClick();
        assertTrue(activity.isFinishing());
    }

    /** S-4: Back returns to the page the user came from, not always to the overview. */
    @Test
    public void backRetracesThePagesTheUserCameThrough() {
        SettingsActivity activity = open();
        activity.topicRow("keep_alive").performClick();
        activity.openEntry("notifications.persistent");
        assertEquals("notifications", activity.currentTopic());
        activity.findViewById(R.id.btn_back).performClick();
        assertEquals("keep_alive", activity.currentTopic());
        activity.findViewById(R.id.btn_back).performClick();
        assertTrue(overviewShown(activity));
    }

    @Test
    public void anEntryLinkOpensItsPageAtItsControlAndBackLeavesTheSettings() {
        SettingsActivity activity = open(
                SettingsActivity.entryIntent(app, "privacy.lockscreen"));
        assertEquals("privacy", activity.currentTopic());
        assertTrue(activity.findViewById(R.id.privacy_switch_lockscreen).isFocused());
        activity.onBackPressed();
        assertTrue("back to where the link was", activity.isFinishing());
    }

    @Test
    public void anUnknownEntryLeavesTheOverviewOpen() {
        SettingsActivity activity = open(SettingsActivity.entryIntent(app, "gone.after_an_update"));
        assertTrue(overviewShown(activity));
        activity.openEntry("gone.after_an_update");
        assertTrue(overviewShown(activity));
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    /** A result that lives on another screen opens that screen. */
    @Test
    public void openingAnEntryOfAnotherScreenStartsThatScreen() {
        SettingsActivity activity = open();
        activity.openEntry("protection.level");
        assertEquals(ProtectionActivity.class.getName(), shadowOf(activity)
                .getNextStartedActivity().getComponent().getClassName());
        assertTrue(overviewShown(activity));
    }

    /** S-5: page, way back, input and focus survive a rotation. */
    @Test
    public void aRotationKeepsThePageTheInputAndTheWayBack() {
        SettingsActivity activity = open();
        activity.topicRow("keep_alive").performClick();
        activity.openTopic("webhook");
        EditText url = activity.findViewById(R.id.settings_webhook_url);
        url.setText("https://draft.example/x");
        url.requestFocus();
        controller.recreate();
        SettingsActivity again = controller.get();
        assertEquals("webhook", again.currentTopic());
        assertEquals("Webhook", title(again));
        EditText restored = again.findViewById(R.id.settings_webhook_url);
        assertEquals("https://draft.example/x", restored.getText().toString());
        assertTrue(restored.isFocused());
        again.onBackPressed();
        assertEquals("keep_alive", again.currentTopic());
        again.onBackPressed();
        assertTrue(overviewShown(again));
        assertFalse(again.isFinishing());
    }

    @Test
    public void aSavedPageThatNoLongerExistsIsDropped() {
        SettingsActivity activity = open();
        activity.openTopic("webhook");
        Bundle state = new Bundle();
        controller.pause().saveInstanceState(state).stop().destroy();
        ArrayList<Bundle> places = state.getParcelableArrayList("settings_places");
        assertEquals(2, places.size());
        places.get(1).putString("topic", "removed");
        controller = Robolectric.buildActivity(SettingsActivity.class)
                .create(state).start().restoreInstanceState(state).resume().visible();
        assertTrue(overviewShown(controller.get()));
    }

    /** The key is only readable while its page is open. */
    @Test
    public void leavingTheAutomationPageHidesTheKeyAgain() {
        KeepADBAutomation.enable(app);
        String key = KeepADBPreferences.getAutomationToken(app);
        assertNotNull(key);
        SettingsActivity activity = open();
        activity.openTopic("automation");
        TextView token = activity.findViewById(R.id.settings_automation_token);
        activity.findViewById(R.id.settings_automation_token_reveal).performClick();
        assertEquals(key, token.getText().toString());
        activity.onBackPressed();
        assertFalse(key.equals(token.getText().toString()));
        ShadowLooper.idleMainLooper();
        activity.openTopic("automation");
        assertFalse(key.equals(token.getText().toString()));
    }

    /** #904: a shown webhook target is masked again once its page is left. */
    @Test
    public void leavingTheWebhookPageMasksTheTargetAgain() {
        prefs().edit().putBoolean("privacy_mode_enabled", true)
                .putString("register_webhook_url", "https://secret-host.example/x").commit();
        SettingsActivity activity = open();
        activity.openTopic("webhook");
        View field = activity.findViewById(R.id.settings_webhook_url);
        assertFalse(field.isShown());
        activity.findViewById(R.id.settings_webhook_url_show).performClick();
        assertTrue(field.isShown());
        activity.onBackPressed();
        activity.openTopic("webhook");
        assertFalse(field.isShown());
    }

    /** Feedback and the reset no longer share a page. */
    @Test
    public void feedbackAndResetAreOnDifferentPages() {
        SettingsActivity activity = open();
        activity.openTopic("help");
        assertTrue(activity.findViewById(R.id.settings_issue_report).isShown());
        assertTrue(activity.findViewById(R.id.settings_general_feedback).isShown());
        assertTrue(activity.findViewById(R.id.settings_version_name).isShown());
        assertFalse(activity.findViewById(R.id.settings_reset_app).isShown());
        activity.openTopic("diagnostics");
        assertTrue(activity.findViewById(R.id.settings_reset_app).isShown());
        assertFalse(activity.findViewById(R.id.settings_issue_report).isShown());
    }

    /** The Keep-Alive page changes the same state as Home, not one of its own. */
    @Test
    public void theKeepAlivePageSwitchesKeepAliveAndNamesTheReason() {
        SettingsActivity activity = open();
        activity.openTopic("keep_alive");
        Switch toggle = activity.findViewById(R.id.settings_keep_alive_switch);
        assertTrue(toggle.isEnabled());
        assertFalse(toggle.isChecked());
        toggle.performClick();
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(app));
        assertEquals("Keep-Alive waits for Wi-Fi", ((TextView) activity.findViewById(
                R.id.settings_keep_alive_reason)).getText().toString());
        toggle.performClick();
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(app));
        shadowOf(app).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        activity.refresh();
        assertFalse("locked without the grant", toggle.isEnabled());
    }

    @Test
    public void theTimerPageShowsAndEndsTheRunningSession() {
        KeepADBTimer.start(app, KeepADBTimer.Duration.MINUTES_30, "test");
        SettingsActivity activity = open();
        activity.openTopic("timer");
        assertTrue(activity.findViewById(R.id.timer_status).isShown());
        assertTrue(activity.findViewById(R.id.timer_extend).isShown());
        activity.findViewById(R.id.timer_no_limit).performClick();
        assertNull(KeepADBTimer.status(app));
        assertTrue(activity.findViewById(R.id.timer_start).isShown());
        assertFalse(activity.findViewById(R.id.timer_status).isShown());
    }

    @Test
    public void theThreeProfilesOpenTheirOwnScreen() {
        SettingsActivity activity = open();
        activity.openTopic("profiles");
        ViewGroup rows = activity.findViewById(R.id.settings_profiles_rows);
        assertEquals(KeepADBProfiles.SLOTS, rows.getChildCount());
        for (int i = 0; i < rows.getChildCount(); i++) {
            rows.getChildAt(i).performClick();
            Intent expected = ProfileActivity.intent(app, i + 1, false);
            Intent started = shadowOf(activity).getNextStartedActivity();
            assertTrue(expected.filterEquals(started));
            assertEquals(String.valueOf(expected.getExtras()), String.valueOf(started.getExtras()));
        }
    }

    /** S-1: whatever #1442 puts into the search slot is part of the overview. */
    @Test
    public void theSearchSlotIsPartOfTheScrollingOverview() {
        SettingsActivity activity = open();
        View slot = activity.findViewById(R.id.settings_search_container);
        assertSame(activity.findViewById(R.id.settings_overview), slot.getParent());
        activity.openTopic("help");
        assertFalse(slot.isShown());
    }

    // #1442 and #1444 in the real screen: the search, the way back and links into an open page

    /** A keyboard or a remote: rows take the focus. */
    private SettingsActivity openWithKeyboard() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        return open();
    }

    private static EditText searchField(SettingsActivity activity) {
        return activity.findViewById(R.id.settings_search_field);
    }

    private static void type(SettingsActivity activity, String query) {
        searchField(activity).setText(query);
        ShadowLooper.idleMainLooper();
    }

    private static ScrollView scroller(SettingsActivity activity) {
        return activity.findViewById(R.id.settings_scroll_view);
    }

    private static KeepADBValueRow result(SettingsActivity activity, String entryId) {
        return scroller(activity).findViewWithTag("search:" + entryId);
    }

    private static void click(View view) {
        assertTrue(view.isShown());
        view.performClick();
        ShadowLooper.idleMainLooper();
    }

    private static void back(SettingsActivity activity) {
        activity.onBackPressed();
        ShadowLooper.idleMainLooper();
    }

    /** Puts {@code row} into the middle of the window, and proves that the page scrolls. */
    private static int scrollTo(SettingsActivity activity, View row) {
        android.graphics.Rect rect = new android.graphics.Rect();
        row.getDrawingRect(rect);
        scroller(activity).offsetDescendantRectToMyCoords(row, rect);
        scroller(activity).scrollTo(0, rect.top - 100);
        int scrolled = scroller(activity).getScrollY();
        assertTrue("the page has to scroll for this test", scrolled > 0);
        return scrolled;
    }

    /** S-1, S-4, P-2. */
    @Test
    public void aSearchResultOpensItsControlAndBackRestoresQueryScrollAndFocus() {
        SettingsActivity activity = openWithKeyboard();
        Map<String, ?> before = new HashMap<>(prefs().getAll());
        type(activity, "o");
        assertFalse("results replace the overview",
                activity.findViewById(R.id.settings_groups).isShown());
        KeepADBValueRow row = result(activity, "privacy.lockscreen");
        int scrolled = scrollTo(activity, row);
        click(row);
        assertEquals("privacy", activity.currentTopic());
        assertTrue(activity.findViewById(R.id.privacy_switch_lockscreen).isFocused());
        assertFalse(searchField(activity).isShown());

        back(activity);
        assertTrue(overviewShown(activity));
        assertEquals("o", searchField(activity).getText().toString());
        assertEquals(scrolled, scroller(activity).getScrollY());
        assertSame(row, result(activity, "privacy.lockscreen"));
        assertTrue(row.isFocused());
        assertEquals(before, prefs().getAll());
        assertFalse(activity.isFinishing());
    }

    /** S-2, S-4: the prerequisite opens, and Back returns to the result that led there. */
    @Test
    public void aResultWithAnUnmetPrerequisiteLeadsThereAndBackReturnsToTheResult() {
        SettingsActivity activity = openWithKeyboard();
        Map<String, ?> before = new HashMap<>(prefs().getAll());
        String query = activity.getString(R.string.settings_automation_token_label);
        type(activity, query);
        KeepADBValueRow row = result(activity, "automation.token");
        assertTrue(row.getContentDescription().toString(), row.getContentDescription().toString()
                .contains("Required first: " + activity.getString(R.string.settings_automation_toggle)));
        click(row);
        assertEquals("automation", activity.currentTopic());
        Switch automation = activity.findViewById(R.id.settings_automation_toggle);
        assertTrue(automation.isFocused());
        assertFalse("nothing is switched on", automation.isChecked());

        back(activity);
        assertEquals(query, searchField(activity).getText().toString());
        assertTrue(result(activity, "automation.token").isFocused());
        assertEquals(before, prefs().getAll());
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    /** The overview and the results show what was changed on the page the user returns from. */
    @Test
    public void backShowsWhatChangedOnThePage() {
        SettingsActivity activity = open();
        type(activity, activity.getString(R.string.settings_automation_token_label));
        assertTrue(result(activity, "automation.token").getContentDescription().toString()
                .contains("Required first"));
        click(result(activity, "automation.token"));
        click(activity.findViewById(R.id.settings_automation_toggle));
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE)
                .performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(KeepADBPreferences.isAutomationEnabled(app));
        back(activity);
        assertFalse(result(activity, "automation.token").getContentDescription().toString()
                .contains("Required first"));
        assertEquals("Automation, On", spoken(activity, "automation"));
    }

    /** S-4: Back first ends the search, only then it leaves the settings. */
    @Test
    public void backOnTheOverviewEndsTheSearchBeforeItLeaves() {
        SettingsActivity activity = open();
        type(activity, "webhook");
        activity.findViewById(R.id.btn_back).performClick();
        assertFalse(activity.isFinishing());
        assertEquals("", searchField(activity).getText().toString());
        assertTrue(activity.findViewById(R.id.settings_groups).isShown());
        type(activity, "webhook");
        back(activity);
        assertFalse(activity.isFinishing());
        back(activity);
        assertTrue(activity.isFinishing());
    }

    @Test
    public void backFocusesTheRowThatOpenedThePage() {
        SettingsActivity activity = openWithKeyboard();
        KeepADBValueRow row = activity.topicRow("appearance");
        int scrolled = scrollTo(activity, row);
        click(row);
        assertEquals("a page opens at its top", 0, scroller(activity).getScrollY());
        back(activity);
        assertEquals(scrolled, scroller(activity).getScrollY());
        assertTrue(row.isFocused());

        // The same for a row on a page that leads to another page.
        click(activity.topicRow("keep_alive"));
        ViewGroup rows = activity.findViewById(R.id.settings_keep_alive_rows);
        View notification = rows.getChildAt(rows.getChildCount() - 1);
        click(notification);
        assertEquals("notifications", activity.currentTopic());
        back(activity);
        assertEquals("keep_alive", activity.currentTopic());
        assertTrue(notification.isFocused());
    }

    /** S-5. */
    @Test
    public void aRotationKeepsTheFocusedRowAndTheSearch() {
        SettingsActivity activity = openWithKeyboard();
        scrollTo(activity, activity.topicRow("appearance"));
        assertTrue(activity.topicRow("appearance").requestFocus());
        int scrolled = scroller(activity).getScrollY();
        controller.recreate();
        ShadowLooper.idleMainLooper();
        activity = controller.get();
        assertTrue(activity.topicRow("appearance").isFocused());
        assertEquals(scrolled, scroller(activity).getScrollY());

        type(activity, "o");
        scrollTo(activity, result(activity, "privacy.lockscreen"));
        assertTrue(result(activity, "privacy.lockscreen").requestFocus());
        scrolled = scroller(activity).getScrollY();
        controller.recreate();
        ShadowLooper.idleMainLooper();
        activity = controller.get();
        assertEquals("o", searchField(activity).getText().toString());
        assertFalse(activity.findViewById(R.id.settings_groups).isShown());
        assertTrue(result(activity, "privacy.lockscreen").isFocused());
        assertEquals(scrolled, scroller(activity).getScrollY());
    }

    /** S-4 and S-5 together: a rotation on the page does not cost the way back to the result. */
    @Test
    public void aRotationOnThePageOfAResultKeepsTheDraftAndTheWayBackToTheResult() {
        SettingsActivity activity = openWithKeyboard();
        type(activity, "o");
        int scrolled = scrollTo(activity, result(activity, "webhook.url"));
        click(result(activity, "webhook.url"));
        EditText url = activity.findViewById(R.id.settings_webhook_url);
        assertTrue(url.isFocused());
        url.setText("https://draft.example/x");
        controller.recreate();
        ShadowLooper.idleMainLooper();
        activity = controller.get();
        assertEquals("webhook", activity.currentTopic());
        url = activity.findViewById(R.id.settings_webhook_url);
        assertEquals("https://draft.example/x", url.getText().toString());
        assertTrue(url.isFocused());
        back(activity);
        assertEquals("o", searchField(activity).getText().toString());
        assertTrue(result(activity, "webhook.url").isFocused());
        assertEquals(scrolled, scroller(activity).getScrollY());
    }

    /** #1444: a notification reuses the open page, which stays the way back with its input. */
    @Test
    public void aLinkIntoOpenSettingsOpensItsPageAndBackReturnsToTheOneBefore() {
        SettingsActivity activity = open(new Intent(app, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_FOCUS_WEBHOOK, true));
        EditText url = activity.findViewById(R.id.settings_webhook_url);
        url.setText("https://draft.example/x");
        Intent link = new Intent(app, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, true);
        controller.pause().newIntent(link).resume();
        ShadowLooper.idleMainLooper();
        assertEquals("connection", activity.currentTopic());
        Switch toggle = activity.findViewById(R.id.settings_fixed_port_toggle);
        assertTrue(toggle.isFocused());
        assertFalse(toggle.isChecked());
        assertSame("the page belongs to the new link", link, activity.getIntent());
        assertFalse(link.hasExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT));

        back(activity);
        assertEquals("webhook", activity.currentTopic());
        assertEquals("https://draft.example/x", url.getText().toString());
        back(activity);
        assertTrue("back to where the first link was", activity.isFinishing());
    }

    /** #959: a link that leads elsewhere leaves an open page alone. */
    @Test
    public void aForwardedLinkIntoOpenSettingsKeepsThePage() {
        SettingsActivity activity = open();
        activity.openTopic("webhook");
        controller.newIntent(new Intent(app, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_FOCUS_NETWORK, true));
        ShadowLooper.idleMainLooper();
        assertTrue(shadowOf(activity).getNextStartedActivity()
                .hasExtra(ProtectionActivity.EXTRA_FOCUS_LEVEL));
        assertFalse(activity.isFinishing());
        assertEquals("webhook", activity.currentTopic());
    }

    // Links to a topic, and what they may leave open

    private void deliver(Intent link) {
        controller.pause().newIntent(link).resume();
        ShadowLooper.idleMainLooper();
    }

    private static void assertStartedProtection(SettingsActivity activity) {
        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull("the screen of the topic opens", started);
        assertEquals(ProtectionActivity.class.getName(), started.getComponent().getClassName());
        assertNull("once", shadowOf(activity).getNextStartedActivity());
    }

    /** #1444: a topic with a screen of its own has no page here that could be shown. */
    @Test
    public void aLinkToATopicWithItsOwnScreenOpensThatScreenAndLeavesNoEmptyPage() {
        SettingsActivity activity = open(SettingsActivity.entryIntent(app, "protection"));
        assertStartedProtection(activity);
        assertTrue(activity.isFinishing());
    }

    @Test
    public void aLinkToATopicWithItsOwnScreenKeepsTheOpenPage() {
        SettingsActivity activity = open();
        activity.openTopic("webhook");
        ShadowLooper.idleMainLooper();
        deliver(SettingsActivity.entryIntent(app, "protection"));
        assertStartedProtection(activity);
        assertFalse(activity.isFinishing());
        assertEquals("webhook", activity.currentTopic());
        assertTrue(activity.findViewById(R.id.settings_webhook_header_toggle).isShown());
        assertEquals("Webhook", title(activity));
    }

    /** #904: with the app privacy the field is hidden; its "Show" button stands in, unused. */
    @Test
    public void aLinkToAMaskedWebhookTargetFocusesShowAndRevealsNothing() {
        prefs().edit().putBoolean("privacy_mode_enabled", true)
                .putString("register_webhook_url", "https://secret-host.example/x").commit();
        SettingsActivity activity = openWithKeyboard();
        activity.openEntry("webhook.url");
        ShadowLooper.idleMainLooper();
        assertEquals("webhook", activity.currentTopic());
        assertEquals(View.GONE, activity.findViewById(R.id.settings_webhook_url).getVisibility());
        TextView masked = activity.findViewById(R.id.settings_webhook_url_masked);
        assertTrue(masked.isShown());
        assertFalse(masked.getText().toString().contains("secret-host"));
        assertTrue(activity.findViewById(R.id.settings_webhook_url_show).isFocused());
        assertTrue("scrolled to it", scroller(activity).getScrollY() > 0);
    }

    /** #763: the notice of an ended force mode reuses the open Settings. */
    @Test
    public void theForceNoticeLeadsAnOpenPageToTheButtonThatFitsTheState() {
        SettingsActivity activity = open();
        activity.openTopic("webhook");
        ShadowLooper.idleMainLooper();
        deliver(KeepADBForceNotice.focusForceIntent(app));
        assertNull("no second screen", shadowOf(activity).getNextStartedActivity());
        assertEquals("keep_alive", activity.currentTopic());
        assertTrue(activity.findViewById(R.id.settings_force_activate).isFocused());
        back(activity);
        assertEquals("webhook", activity.currentTopic());

        assertTrue(KeepADBForceMode.activate(app, KeepADBForceMode.Span.HOUR_1, false));
        deliver(KeepADBForceNotice.focusForceIntent(app));
        assertTrue(activity.findViewById(R.id.settings_force_end).isFocused());
    }

    /** A link must not leave the dialog of the page before on top of the page it opens. */
    @Test
    public void aLinkToAnotherPageClosesTheDialogOfThePageBefore() {
        Object[][] dialogs = {
                {null, R.id.btn_settings_language}, // the header offers it on every page
                {"timer", R.id.btn_settings_language},
                {"appearance", R.id.settings_language_row},
                {"connection", R.id.settings_connect_help},
                {"connection", R.id.settings_fixed_port_toggle},
                {"connection", R.id.settings_pairing_toggle},
                {"keep_alive", R.id.settings_force_activate},
                {"timer", R.id.timer_start},
                {"timer", R.id.settings_timer_default_row},
                {"automation", R.id.settings_automation_toggle},
                {"diagnostics", R.id.settings_reset_app},
                {"diagnostics", R.id.settings_backup_export},
                {"help", R.id.settings_issue_report},
                {"help", R.id.settings_general_feedback},
        };
        List<String> stillOpen = new ArrayList<>();
        for (Object[] row : dialogs) {
            SettingsActivity activity = open();
            if (row[0] != null) activity.openTopic((String) row[0]);
            ShadowLooper.idleMainLooper();
            String name = row[0] + "/" + app.getResources().getResourceEntryName((int) row[1]);
            ShadowAlertDialog.reset();
            activity.findViewById((int) row[1]).performClick();
            ShadowLooper.idleMainLooper();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(name, dialog);
            assertTrue(name, dialog.isShowing());

            deliver(new Intent(app, SettingsActivity.class)
                    .putExtra(SettingsActivity.EXTRA_FOCUS_WEBHOOK, true));
            assertEquals("webhook", activity.currentTopic());
            if (dialog.isShowing()) stillOpen.add(name);

            // A dismissed dialog does not come back with a rotation either.
            ShadowAlertDialog.reset();
            controller.recreate();
            ShadowLooper.idleMainLooper();
            if (ShadowAlertDialog.getLatestAlertDialog() != null) stillOpen.add(name + " again");
            controller.pause().stop().destroy();
            controller = null;
        }
        assertEquals(List.of(), stillOpen);
    }

    /** #1469: a link to the open page must not stay under a dialog of that page. */
    @Test
    public void aLinkToTheOpenPageClosesItsForeignDialogs() {
        Object[][] dialogs = {
                {"diagnostics", R.id.settings_reset_app, SettingsActivity.EXTRA_FOCUS_DIAGNOSTICS},
                {"diagnostics", R.id.settings_backup_export, SettingsActivity.EXTRA_SHOW_RESET},
                {"diagnostics", R.id.btn_settings_language, SettingsActivity.EXTRA_SHOW_RESET},
                {"connection", R.id.btn_settings_language, SettingsActivity.EXTRA_FOCUS_FIXED_PORT},
                {"connection", R.id.settings_connect_help, SettingsActivity.EXTRA_FOCUS_FIXED_PORT},
                {"connection", R.id.settings_pairing_toggle,
                        SettingsActivity.EXTRA_FOCUS_FIXED_PORT},
        };
        List<String> stillOpen = new ArrayList<>();
        for (Object[] row : dialogs) {
            SettingsActivity activity = open();
            activity.openTopic((String) row[0]);
            ShadowLooper.idleMainLooper();
            String name = row[0] + "/" + app.getResources().getResourceEntryName((int) row[1]);
            ShadowAlertDialog.reset();
            activity.findViewById((int) row[1]).performClick();
            ShadowLooper.idleMainLooper();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(name, dialog.isShowing());

            deliver(new Intent(app, SettingsActivity.class).putExtra((String) row[2], true));
            assertEquals(name, row[0], activity.currentTopic());
            if (dialog.isShowing()) stillOpen.add(name);
            if (row[2].equals(SettingsActivity.EXTRA_SHOW_RESET)) {
                assertTrue(name, activity.getActiveResetAppDialog().isShowing());
            }
            controller.pause().stop().destroy();
            controller = null;
        }
        assertEquals(List.of(), stillOpen);
    }

    /** #1268: the link of a running reset: from another page, again on its page, and later on. */
    @Test
    public void theResetLinkReplacesAForeignDialogAndKeepsItsOwn() {
        SettingsActivity activity = open();
        activity.openTopic("help");
        activity.findViewById(R.id.settings_issue_report).performClick();
        AlertDialog report = activity.getActiveIssueReportDialog();
        assertTrue(report.isShowing());
        Intent link = new Intent(app, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_SHOW_RESET, true);
        deliver(new Intent(link));
        assertFalse(report.isShowing());
        assertEquals("diagnostics", activity.currentTopic());
        AlertDialog reset = activity.getActiveResetAppDialog();
        assertTrue(reset.isShowing());

        deliver(new Intent(link));
        assertSame(reset, activity.getActiveResetAppDialog());
        assertTrue(reset.isShowing());

        deliver(SettingsActivity.entryIntent(app, "timer"));
        assertFalse(reset.isShowing());
        assertNull(activity.getActiveResetAppDialog());
        deliver(new Intent(link));
        assertTrue(activity.getActiveResetAppDialog().isShowing());
    }

    /** Back means the row that was tapped, not the control the page was opened for. */
    @Test
    public void aRowTappedBeforeTheTargetWasShownIsTheOneBackFocuses() {
        SettingsActivity activity = openWithKeyboard();
        activity.openEntry("keep_alive.force");
        View row = scroller(activity).findViewWithTag("entry:notifications.persistent");
        click(row);
        assertEquals("notifications", activity.currentTopic());
        back(activity);
        assertEquals("keep_alive", activity.currentTopic());
        assertTrue(row.isFocused());
    }

    /** Once the user is back, the row that led to the other screen no longer counts. */
    @Test
    public void afterTheReturnFromAnotherScreenARotationKeepsTheNewFocus() {
        SettingsActivity activity = openWithKeyboard();
        click(activity.topicRow("protection"));
        controller.pause().stop().restart().start().resume();
        assertTrue(activity.topicRow("appearance").requestFocus());
        controller.recreate();
        ShadowLooper.idleMainLooper();
        assertTrue(controller.get().topicRow("appearance").isFocused());
    }

    /** S-5. */
    @Test
    public void aRotationKeepsTheFocusedProfile() {
        SettingsActivity activity = openWithKeyboard();
        activity.openTopic("profiles");
        ShadowLooper.idleMainLooper();
        for (int slot = 0; slot < KeepADBProfiles.SLOTS; slot++) {
            ViewGroup rows = controller.get().findViewById(R.id.settings_profiles_rows);
            assertTrue(rows.getChildAt(slot).requestFocus());
            controller.recreate();
            ShadowLooper.idleMainLooper();
            rows = controller.get().findViewById(R.id.settings_profiles_rows);
            assertTrue("profile " + (slot + 1), rows.getChildAt(slot).isFocused());
        }
    }

    /** S-4: spaces or a hyphen are no search, so there is nothing to end first. */
    @Test
    public void backLeavesRightAwayWhenTheSearchIsBlank() {
        SettingsActivity activity = open();
        type(activity, " - ");
        back(activity);
        assertTrue(activity.isFinishing());
    }

    /** #1120: a change that no observer reported yet, e.g. after an import or the eye. */
    @Test
    public void refreshingTheConnectionPageAlsoUpdatesThePairings() {
        SettingsActivity activity = open();
        activity.openTopic("connection");
        ShadowLooper.idleMainLooper();
        Switch toggle = activity.findViewById(R.id.settings_pairing_toggle);
        assertFalse(toggle.isChecked());
        Settings.Global.putLong(app.getContentResolver(), KeepADBPairingTimeout.SETTING, 0);
        activity.refresh();
        assertTrue(toggle.isChecked());
        assertEquals(KeepADBPairingTimeout.status(app), ((TextView) activity.findViewById(
                R.id.settings_pairing_status)).getText().toString());
    }

    @Test
    public void touchBackFromKeepAliveLeavesNoKeyboardFrame() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        SettingsActivity activity = open();
        for (int attempt = 0; attempt < 2; attempt++) {
            View row = activity.topicRow("keep_alive");
            assertTrue(row.isInTouchMode());
            click(row);
            back(activity);
            assertTrue(row.isShown());
            assertFalse(row.hasFocus());
            assertTrue(row.isInTouchMode());
        }
    }
}
