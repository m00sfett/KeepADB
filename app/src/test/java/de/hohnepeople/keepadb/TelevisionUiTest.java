package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Switch;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-television")
public class TelevisionUiTest {
    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    @Test public void mainActivityIsInBothLaunchers() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        for (String category : List.of(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)) {
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category)
                    .setPackage(activity.getPackageName());
            assertTrue(category, activity.getPackageManager().queryIntentActivities(intent, 0)
                    .stream().anyMatch(result -> result.activityInfo.name.equals(MainActivity.class.getName())));
        }
    }

    @Test public void settingsHideUnsupportedTopicsAndPrivacyControls() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertNull(activity.topicRow("profiles"));
        activity.openTopic("profiles");
        assertEquals("", activity.currentTopic());
        activity.openTopic("privacy");
        assertEquals(View.GONE, activity.findViewById(R.id.privacy_switch_widgets).getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.privacy_switch_lockscreen).getVisibility());
        activity.onBackPressed();
        EditText search = activity.findViewById(R.id.settings_search_field);
        search.setText(activity.getString(R.string.profile_add_tile));
        assertNull(activity.findViewById(R.id.settings_overview).findViewWithTag("search:profiles.tile"));
    }

    @Test @Config(qualifiers = "w960dp-h540dp-normal")
    public void mobileRetainsTopicsAndPrivacyControls() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertNotNull(activity.topicRow("profiles"));
        activity.openTopic("privacy");
        assertTrue(activity.findViewById(R.id.privacy_switch_widgets).isShown());
        assertTrue(activity.findViewById(R.id.privacy_switch_lockscreen).isShown());
        assertGoals(SetupGoal.PC, SetupGoal.DEVELOP, SetupGoal.REACHABLE,
                SetupGoal.LOCAL_APP, SetupGoal.AUTOMATE);
    }

    @Test public void tvSetupOrdersGoals() {
        assertGoals(SetupGoal.REACHABLE, SetupGoal.AUTOMATE, SetupGoal.LOCAL_APP,
                SetupGoal.PC, SetupGoal.DEVELOP);
    }

    private static void assertGoals(SetupGoal... expected) {
        OnboardingActivity activity = Robolectric.buildActivity(OnboardingActivity.class).setup().get();
        View root = activity.findViewById(android.R.id.content);
        List<SetupGoal> goals = new ArrayList<>();
        collectGoals(root, goals);
        goals.remove(SetupGoal.ONLY);
        assertEquals(List.of(expected), goals);
        assertNotNull(root.findViewWithTag(SetupGoal.ONLY));
    }

    private static void collectGoals(View view, List<SetupGoal> goals) {
        if (view.getTag() instanceof SetupGoal) goals.add((SetupGoal) view.getTag());
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectGoals(group.getChildAt(i), goals);
        }
    }

    @Test public void linkedTopicGoesBackToOverviewBeforeLeavingSettings() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class,
                new Intent(Intent.ACTION_MAIN).putExtra(SettingsActivity.EXTRA_FOCUS_AUTOMATION, true))
                .setup().get();
        ShadowLooper.idleMainLooper();
        assertEquals("automation", activity.currentTopic());
        activity.onBackPressed();
        ShadowLooper.idleMainLooper();
        assertFalse(activity.isFinishing());
        assertEquals("", activity.currentTopic());
        assertTrue(activity.topicRow("automation").isFocused());
        activity.onBackPressed();
        assertTrue(activity.isFinishing());
    }

    @Test public void repeatedTopicVisitsRestoreTheSelectedRowAndOnlySelectChangesAccess() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View row = activity.topicRow("automation");
        Switch access = activity.findViewById(R.id.settings_automation_toggle);
        for (boolean before : new boolean[]{false, true, false}) {
            KeepADBPreferences.setAutomationEnabled(activity, before);
            activity.refresh();
            assertTrue(row.requestFocusFromTouch());
            assertEquals("", activity.currentTopic());
            select(row);
            ShadowLooper.idleMainLooper();
            assertEquals("automation", activity.currentTopic());
            assertNotNull(activity.findViewById(R.id.settings_automation_panel).findFocus());
            assertTrue(access.requestFocusFromTouch());
            assertEquals(before, access.isChecked());
            assertEquals(before, KeepADBPreferences.isAutomationEnabled(activity));
            activity.onBackPressed();
            ShadowLooper.idleMainLooper();
            assertEquals("", activity.currentTopic());
            assertTrue(row.isFocused());
        }
    }

    @Test public void externalProtectionLinkKeepsSettingsOverviewUnderneath() {
        Intent link = new Intent().putExtra(SettingsActivity.EXTRA_FOCUS_NETWORK, true);
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class, link).setup().get();
        ShadowLooper.idleMainLooper();
        Intent opened = shadowOf(activity).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(ProtectionActivity.class.getName(), opened.getComponent().getClassName());
        assertFalse(activity.isFinishing());
        assertEquals("", activity.currentTopic());
        assertTrue(activity.topicRow("protection").isFocused());
    }

    @Test @Config(qualifiers = "w480dp-h320dp-television")
    public void compactHomeNetworkBackOpensFocusedTopicList() {
        MainActivity home = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertTrue(home.findViewById(R.id.home_network_row).performClick());
        Intent link = shadowOf(home).getNextStartedActivity();
        assertEquals(ProtectionActivity.class.getName(), link.getComponent().getClassName());
        assertDirectProtectionBack(link, false);
    }

    @Test public void wideDirectProtectionHeaderBackOpensFocusedTopicList() {
        SettingsActivity context = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertDirectProtectionBack(ProtectionActivity.levelIntent(context), true);
    }

    private static void assertDirectProtectionBack(Intent link, boolean header) {
        ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class, link).setup().get();
        if (header) {
            assertTrue(protection.findViewById(R.id.btn_back).performClick());
        } else {
            protection.onBackPressed();
        }
        Intent overview = shadowOf(protection).getNextStartedActivity();
        assertNotNull(overview);
        assertEquals(SettingsActivity.class.getName(), overview.getComponent().getClassName());
        assertTrue(protection.isFinishing());
        assertNull(shadowOf(protection).getNextStartedActivity());
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class, overview).setup().get();
        ShadowLooper.idleMainLooper();
        assertEquals("", settings.currentTopic());
        assertTrue(settings.topicRow("protection").isFocused());
        settings.onBackPressed();
        assertTrue(settings.isFinishing());
        assertNull(shadowOf(settings).getNextStartedActivity());
    }

    @Test public void protectionBackReusesItsSettingsOrigin() {
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        for (boolean header : new boolean[]{true, false}) {
            settings.topicRow("protection").performClick();
            ShadowLooper.idleMainLooper();
            ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class,
                    shadowOf(settings).getNextStartedActivity()).setup().get();
            if (header) {
                assertTrue(protection.findViewById(R.id.btn_back).performClick());
            } else {
                protection.onBackPressed();
            }
            assertTrue(protection.isFinishing());
            assertNull(shadowOf(protection).getNextStartedActivity());
            assertTrue(settings.topicRow("protection").isFocused());
        }
    }

    @Test public void returningFromWideProtectionSearchFocusesEachSelectedResult() {
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        KeepADBPreferences.setAutomationEnabled(settings, false);
        String[] resultIds = {"timer.default_duration", "automation.token", "automation.new_token"};
        int[] queries = {R.string.settings_timer_default_title, R.string.settings_automation_token_label,
                R.string.settings_automation_token_regenerate};
        String[] destinations = {"timer.default_duration", "automation.access", "automation.access"};
        for (int i = 0; i < resultIds.length; i++) {
            settings.openTopic("protection");
            ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class,
                    shadowOf(settings).getNextStartedActivity()).setup().get();
            String query = protection.getString(queries[i]);
            ((EditText) protection.findViewById(R.id.settings_search_field)).setText(query);
            String tag = "search:" + resultIds[i];
            View result = protection.findViewById(R.id.settings_overview).findViewWithTag(tag);
            assertNotNull(tag, result);
            assertTrue(result.performClick());
            Intent destination = shadowOf(protection).getNextStartedActivity();
            assertEquals(destinations[i], SettingsNavigation.destination(destination));
            assertTrue(protection.isFinishing());
            assertEquals(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_PREVIOUS_IS_TOP,
                    destination.getFlags());
            settings.onNewIntent(destination);
            ShadowLooper.idleMainLooper();
            settings.onBackPressed();
            ShadowLooper.idleMainLooper();
            assertEquals("", settings.currentTopic());
            assertEquals(query, ((EditText) settings.findViewById(R.id.settings_search_field)).getText().toString());
            View restored = settings.findViewById(R.id.settings_overview).findViewWithTag(tag);
            assertNotNull(tag, restored);
            assertTrue(tag, restored.isFocused());
            assertFalse(KeepADBPreferences.isAutomationEnabled(settings));
        }
    }

    @Test public void directProtectionSearchReturnsToItsResultFromAnExternalPrerequisite() {
        ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class).setup().get();
        EditText search = protection.findViewById(R.id.settings_search_field);
        search.setText(protection.getString(R.string.untrusted_shutdown_title));
        String tag = "search:protection.untrusted_shutdown";
        View result = protection.findViewById(R.id.settings_overview).findViewWithTag(tag);
        assertNotNull(result);
        assertTrue(result.performClick());
        Intent settingsIntent = shadowOf(protection).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(), settingsIntent.getComponent().getClassName());
        assertEquals("connection.grant", SettingsNavigation.destination(settingsIntent));
        assertTrue(protection.isFinishing());

        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class, settingsIntent).setup().get();
        ShadowLooper.idleMainLooper();
        Intent permission = shadowOf(settings).getNextStartedActivity();
        assertEquals(OnboardingActivity.class.getName(), permission.getComponent().getClassName());
        assertEquals("", settings.currentTopic());
        assertTrue(settings.findViewById(R.id.settings_overview).findViewWithTag(tag).isFocused());
    }

    @Test public void connectHelpDisplaysCommandsWithoutCopyControls() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View help = KeepADBConnectHelp.buildContent(activity);
        ArrayList<View> found = new ArrayList<>();
        help.findViewsWithText(found, "adb pair", View.FIND_VIEWS_WITH_TEXT);
        assertFalse(found.isEmpty());
        found.clear();
        help.findViewsWithText(found, activity.getString(R.string.connect_help_copy_pair),
                View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertTrue(found.isEmpty());
    }

    @Test public void platformControlsHaveDistinctTvFocusFeedback() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        TypedValue value = new TypedValue();
        assertTrue(activity.getTheme().resolveAttribute(android.R.attr.colorControlHighlight, value, true));
        ColorStateList colors = activity.getColorStateList(value.resourceId);
        assertTrue(colors.getColorForState(new int[]{android.R.attr.state_focused},
                colors.getDefaultColor()) != colors.getDefaultColor());
    }

    @Test public void setupBackRestoresTheGoalAcrossRepeatedVisits() {
        OnboardingActivity activity = Robolectric.buildActivity(OnboardingActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        for (SetupGoal goal : List.of(SetupGoal.PC, SetupGoal.AUTOMATE, SetupGoal.DEVELOP)) {
            View row = activity.findViewById(android.R.id.content).findViewWithTag(goal);
            assertTrue(row.requestFocusFromTouch());
            select(row);
            ShadowLooper.idleMainLooper();
            assertFalse(row.isAttachedToWindow());
            activity.onBackPressed();
            ShadowLooper.idleMainLooper();
            View restored = activity.findViewById(android.R.id.content).findViewWithTag(goal);
            assertNotNull(restored);
            assertTrue(goal.name(), restored.isFocused());
        }
    }

    @Test public void expandingAndCollapsingPermissionHelpKeepsFocus() {
        Intent link = new Intent().putExtra(OnboardingActivity.EXTRA_STEP,
                KeepADBOnboarding.Step.PERMISSIONS.id);
        OnboardingActivity activity = Robolectric.buildActivity(OnboardingActivity.class, link).setup().get();
        View root = activity.findViewById(android.R.id.content);
        String label = activity.getString(R.string.selfpair_computer_toggle);
        for (int visit = 0; visit < 2; visit++) {
            View fold = viewWithText(root, label);
            assertTrue(fold.requestFocusFromTouch());
            select(fold);
            ShadowLooper.idleMainLooper();
            assertTrue(viewWithText(root, label).isFocused());
        }
    }

    private static View viewWithText(View root, String text) {
        ArrayList<View> found = new ArrayList<>();
        root.findViewsWithText(found, text, View.FIND_VIEWS_WITH_TEXT);
        assertEquals(text, 1, found.size());
        return found.get(0);
    }

    @Test public void automationConfirmationFocusDoesNotGrantAccessAndSelectCanRevoke() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        KeepADBPreferences.setAutomationEnabled(activity, false);
        activity.openTopic("automation");
        ShadowLooper.idleMainLooper();
        Switch access = activity.findViewById(R.id.settings_automation_toggle);
        select(access);
        ShadowLooper.idleMainLooper();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        View cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        View confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        assertTrue(cancel.isFocused());
        assertTrue(confirm.requestFocus());
        assertFalse(KeepADBPreferences.isAutomationEnabled(activity));
        select(confirm);
        ShadowLooper.idleMainLooper();
        assertTrue(KeepADBPreferences.isAutomationEnabled(activity));
        select(access);
        ShadowLooper.idleMainLooper();
        assertFalse(KeepADBPreferences.isAutomationEnabled(activity));
    }

    private static void select(View view) {
        int key = KeyEvent.KEYCODE_DPAD_CENTER;
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
    }
}
