package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import de.hohnepeople.keepadb.ui.KeepADBTabs;

/** #1470: the setup steps for the chosen automation app on the Automation page. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class KeepADBAutomationGuidesTest {
    private static final int TASKER = 0;
    private static final int MACRODROID = 1;
    private static final int AUTOMATE = 2;

    private final Context context = ApplicationProvider.getApplicationContext();
    private ActivityController<SettingsActivity> controller;

    @Before
    public void setUp() {
        clearPrefs();
    }

    @After
    public void tearDown() {
        if (controller != null) controller.pause().stop().destroy();
        clearPrefs();
    }

    private void clearPrefs() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private SettingsActivity open() {
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        activity.openTopic("automation");
        shadowOf(Looper.getMainLooper()).idle();
        return activity;
    }

    private static View view(SettingsActivity activity, String name) {
        View view = activity.findViewById(activity.getResources()
                .getIdentifier(name, "id", activity.getPackageName()));
        assertNotNull(name, view);
        return view;
    }

    private static KeepADBTabs tabs(SettingsActivity activity) {
        ViewGroup container = (ViewGroup) view(activity, "settings_automation_guide_tabs");
        assertEquals(1, container.getChildCount());
        return (KeepADBTabs) container.getChildAt(0);
    }

    private static TextView tab(SettingsActivity activity, int index) {
        return (TextView) ((ViewGroup) tabs(activity).getChildAt(0)).getChildAt(index);
    }

    private static String guide(SettingsActivity activity) {
        StringBuilder text = new StringBuilder();
        append(view(activity, "settings_automation_guide"), text);
        return text.toString();
    }

    private static void append(View view, StringBuilder out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView) out.append(((TextView) view).getText()).append('\n');
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) append(group.getChildAt(i), out);
        }
    }

    private static void has(String text, String... parts) {
        for (String part : parts) assertTrue("missing \"" + part + "\" in:\n" + text,
                text.contains(part));
    }

    private static void hasNot(String text, String... parts) {
        for (String part : parts) assertFalse("unexpected \"" + part + "\" in:\n" + text,
                text.contains(part));
    }

    @Test
    public void eachTabShowsTheStepsOfItsApp() {
        SettingsActivity activity = open();
        assertEquals("Tasker", tab(activity, TASKER).getText().toString());
        assertEquals("MacroDroid", tab(activity, MACRODROID).getText().toString());
        assertEquals("Automate", tab(activity, AUTOMATE).getText().toString());
        assertEquals(TASKER, tabs(activity).getSelected());
        String action = activity.getString(R.string.plugin_action_label);
        String state = activity.getString(R.string.plugin_condition_label);
        String broadcast = KeepADBAutomation.ACTION_WIFI_ADB_ON;
        String pkg = activity.getPackageName();

        has(guide(activity), "Add action → Plugin → " + action, "Add state → Plugin → " + state,
                activity.getString(R.string.plugin_request_wifi_adb_on), "timeout", "None",
                "Send Intent", "Broadcast Receiver", "token:TOKEN", broadcast, pkg);

        tab(activity, MACRODROID).performClick();
        assertTrue(tab(activity, MACRODROID).isSelected());
        has(guide(activity), action, "Locale/Tasker", "no plugin conditions",
                "Connectivity → Send Intent", broadcast, pkg);
        hasNot(guide(activity), "Add state", "token:TOKEN", "Broadcast send");

        tab(activity, AUTOMATE).performClick();
        has(guide(activity), action, "Plug-in decision?", state, "Broadcast send",
                "{\"token\": \"TOKEN\"}", broadcast, pkg);
        hasNot(guide(activity), "Add state", "Connectivity");
    }

    @Test
    public void everyGuideNamesAppAccessAndNetworkProtection() {
        SettingsActivity activity = open();
        for (int i = TASKER; i <= AUTOMATE; i++) {
            tab(activity, i).performClick();
            has(guide(activity), "App access",
                    activity.getString(R.string.settings_automation_toggle), "is off",
                    "Network protection still applies", "rejected_network", "open Wi-Fi");
        }
    }

    @Test
    public void theAccessLinkFocusesTheSwitchAndChangesNothing() {
        SettingsActivity activity = open();
        view(activity, "settings_automation_guide_access_link").performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertTrue(activity.findViewById(R.id.settings_automation_toggle).isFocused());
        assertFalse(KeepADBPreferences.isAutomationEnabled(context));
        assertEquals("automation", activity.currentTopic());
    }

    @Test
    public void theGuideShowsThatAppAccessIsOn() {
        KeepADBAutomation.enable(context);
        String token = KeepADBPreferences.getAutomationToken(context);
        SettingsActivity activity = open();
        has(guide(activity), "App access is on");
        view(activity, "settings_automation_guide_access_link").performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(KeepADBPreferences.isAutomationEnabled(context));
        assertEquals(token, KeepADBPreferences.getAutomationToken(context));
    }

    @Test
    public void theAccessLineFollowsTheSwitchOnTheSamePage() {
        SettingsActivity activity = open();
        TextView access = (TextView) view(activity, "settings_automation_guide_access");
        View toggle = view(activity, "settings_automation_toggle");
        String name = activity.getString(R.string.settings_automation_toggle);
        String off = activity.getString(R.string.automation_guide_access_off, name);
        String on = activity.getString(R.string.automation_guide_access_on, name);
        assertEquals(off, access.getText().toString());

        toggle.performClick();
        ShadowAlertDialog.getLatestAlertDialog()
                .getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(on, access.getText().toString());

        toggle.performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(off, access.getText().toString());
    }

    /** D-5 and T-3: the guide's texts follow the language and use the ink/muted tokens. */
    @Test
    public void guideTextsFollowTheLanguageAndUseSemanticColors() {
        SettingsActivity activity = open();
        ViewGroup guide = (ViewGroup) view(activity, "settings_automation_guide");
        View title = view(activity, "settings_automation_guide_title");
        View steps = view(activity, "settings_automation_guide_steps");
        int texts = 0;
        for (int i = 0; i < guide.getChildCount(); i++) {
            View child = guide.getChildAt(i);
            if (!(child instanceof TextView) || child instanceof Button) continue;
            texts++;
            assertEquals("child " + i, View.TEXT_DIRECTION_LOCALE, child.getTextDirection());
            assertEquals("child " + i, activity.getColor(child == title || child == steps
                            ? R.color.ui_ink : R.color.ui_mut),
                    ((TextView) child).getCurrentTextColor());
        }
        assertEquals(6, texts);
        assertEquals(View.TEXT_DIRECTION_LOCALE,
                view(activity, "settings_automation_guide_access_link").getTextDirection());
    }

    @Test
    public void rotationKeepsTheTabAndStoresNoToken() {
        KeepADBAutomation.enable(context);
        String token = KeepADBPreferences.getAutomationToken(context);
        SettingsActivity activity = open();
        activity.findViewById(R.id.settings_automation_token_reveal).performClick();
        tab(activity, AUTOMATE).performClick();

        Bundle state = new Bundle();
        controller.saveInstanceState(state);
        assertFalse(state.toString().contains(token));
        controller.recreate();
        SettingsActivity again = controller.get();

        assertEquals(AUTOMATE, tabs(again).getSelected());
        has(guide(again), "Broadcast send");
        hasNot(guide(again), token);
        assertFalse(((TextView) again.findViewById(R.id.settings_automation_token))
                .getText().toString().contains(token));
    }

    @Test
    public void searchingTheGuideStillFocusesIt() {
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        activity.openEntry("automation.guide");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("automation", activity.currentTopic());
        assertTrue(activity.findViewById(R.id.settings_automation_docs).isFocused());
    }

    @Test
    public void tabsAndTextsAreLargeEnough() {
        SettingsActivity activity = open();
        float density = activity.getResources().getDisplayMetrics().density;
        float scaled = activity.getResources().getDisplayMetrics().scaledDensity;
        assertTrue(tab(activity, TASKER).getMinHeight() >= 48 * density);
        assertSmallestText(view(activity, "settings_automation_guide"), 14 * scaled);
    }

    private static void assertSmallestText(View view, float minPx) {
        if (view instanceof TextView) assertTrue(((TextView) view).getTextSize() >= minPx);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                assertSmallestText(group.getChildAt(i), minPx);
            }
        }
    }
}
