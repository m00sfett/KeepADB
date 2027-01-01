package de.hohnepeople.keepadb;

import static org.junit.Assert.*;

import android.content.Context;
import android.widget.TextView;
import android.view.View;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsPrivacyPreviewTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Before public void setup() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBPreferencesMigrations.migratePrivacySplit(context);
        KeepADBPreferences.setAppLanguage(context, "en");
    }

    private String text(SettingsActivity activity, String name) {
        int id = activity.getResources().getIdentifier(name, "id", activity.getPackageName());
        assertNotEquals("Missing preview " + name, 0, id);
        return ((TextView) activity.findViewById(id)).getText().toString();
    }

    @Test public void previewTracksSwitchesAndRecreation() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        assertTrue(text(activity, "privacy_preview_app").contains("192.0.2.42"));
        assertTrue(text(activity, "privacy_preview_notifications").contains("192.0.2.42"));
        activity.findViewById(R.id.privacy_switch_app).performClick();
        activity.findViewById(R.id.privacy_switch_notifications).performClick();
        assertFalse(text(activity, "privacy_preview_app").contains("192.0.2.42"));
        assertFalse(text(activity, "privacy_preview_notifications").contains("192.0.2.42"));
        assertTrue(text(activity, "privacy_preview_lockscreen").contains("state"));
        activity.findViewById(R.id.privacy_switch_lockscreen).performClick();
        assertTrue(text(activity, "privacy_preview_lockscreen").contains("hidden"));
        activity.findViewById(R.id.privacy_switch_widgets).performClick();
        assertFalse(text(activity, "privacy_preview_widgets").contains("192.0.2.42"));
        controller.recreate();
        assertFalse(text(controller.get(), "privacy_preview_app").contains("192.0.2.42"));
        assertTrue(text(controller.get(), "privacy_preview_lockscreen").contains("hidden"));
    }
    @Test public void lockScreenFollowsNotificationUntilItsOwnSwitchHidesIt() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertTrue(text(activity, "privacy_preview_lockscreen").contains("192.0.2.42"));
        activity.findViewById(R.id.privacy_switch_notifications).performClick();
        assertTrue(text(activity, "privacy_preview_lockscreen").contains("state only"));
        activity.findViewById(R.id.privacy_switch_lockscreen).performClick();
        activity.findViewById(R.id.privacy_switch_notifications).performClick();
        assertTrue(text(activity, "privacy_preview_notifications").contains("192.0.2.42"));
        assertTrue(text(activity, "privacy_preview_lockscreen").contains("hidden"));
        activity.findViewById(R.id.privacy_switch_lockscreen).performClick();
        assertTrue(text(activity, "privacy_preview_lockscreen").contains("192.0.2.42"));
    }

    @Test public void screenOverrideOnlyChangesAppExample() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        KeepADBPrivacy.setScreenMasked(activity, true);
        activity.refresh();
        assertFalse(text(activity, "privacy_preview_app").contains("192.0.2.42"));
        assertTrue(text(activity, "privacy_preview_notifications").contains("192.0.2.42"));
        KeepADBPrivacy.concealAll(activity);
        activity.refresh();
        assertTrue(text(activity, "privacy_preview_app").contains("192.0.2.42"));
    }

    @Test @Config(qualifiers = "w960dp-h540dp-television")
    public void televisionOmitsUnsupportedSurfaces() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        int lock = activity.getResources().getIdentifier("privacy_preview_lockscreen", "id", activity.getPackageName());
        int widgets = activity.getResources().getIdentifier("privacy_preview_widgets", "id", activity.getPackageName());
        assertNotEquals(0, lock);
        assertNotEquals(0, widgets);
        assertEquals(View.GONE, activity.findViewById(lock).getVisibility());
        assertEquals(View.GONE, activity.findViewById(widgets).getVisibility());
    }

}
