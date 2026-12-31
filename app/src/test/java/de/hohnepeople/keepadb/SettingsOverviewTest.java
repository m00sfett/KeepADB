package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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
        state.putStringArrayList("settings_trail", new ArrayList<>(List.of("", "removed")));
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
}
