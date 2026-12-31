package de.hohnepeople.keepadb;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import java.util.List;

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

/** Actual intent-to-Activity and current-page dialog contracts for #821. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class SettingsEntryPointsTest {
    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    /** Every shipped shortcut opens its topic page; "Other" is split up and leads to the overview. */
    @Test public void everyShortcutOpensItsPageAndConsumesTheExtra() {
        assertEntry(SettingsActivity.EXTRA_FOCUS_WEBHOOK, "webhook", R.id.settings_webhook_url);
        assertEntry(SettingsActivity.EXTRA_FOCUS_PRIVACY, "privacy", R.id.privacy_switch_app);
        assertEntry(SettingsActivity.EXTRA_FOCUS_DETAILS, "privacy", R.id.privacy_switch_notifications);
        assertEntry(SettingsActivity.EXTRA_FOCUS_DIAGNOSTICS, "diagnostics", R.id.settings_diagnostics_export);
        assertEntry(SettingsActivity.EXTRA_FOCUS_AUTOMATION, "automation", R.id.settings_automation_toggle);
        assertEntry(SettingsActivity.EXTRA_FOCUS_PAIRING_TIMEOUT, "connection", R.id.settings_pairing_toggle);
        assertEntry(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, "connection", R.id.settings_fixed_port_header);
        assertEntry(SettingsActivity.EXTRA_FOCUS_MISC, "", R.id.settings_groups);
    }

    /**
     * #966: the webhook entry (the cleartext warning and the webhook notification actions) leaves
     * the URL field alone, because focusing an EditText raises the keyboard.
     */
    @Test public void webhookIntentDoesNotFocusTheUrlField() {
        ActivityController<SettingsActivity> controller = start(SettingsActivity.EXTRA_FOCUS_WEBHOOK);
        SettingsActivity activity = controller.get();
        assertTrue(activity.findViewById(R.id.settings_webhook_url).isShown());
        assertFalse("no input field may hold the focus", activity.getCurrentFocus() instanceof
                android.widget.EditText);
        controller.pause().stop().destroy();
    }

    private static ActivityController<SettingsActivity> start(String extra) {
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class)
                .putExtra(extra, true);
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, intent).setup();
        ShadowLooper.idleMainLooper();
        return controller;
    }

    private static void assertEntry(String extra, String topic, int shown) {
        ActivityController<SettingsActivity> controller = start(extra);
        SettingsActivity activity = controller.get();
        assertEquals(extra, topic, activity.currentTopic());
        assertTrue(extra, activity.findViewById(shown).isShown());
        assertFalse(activity.getIntent().hasExtra(extra));
        activity.onBackPressed();
        assertTrue("Back leaves to where the shortcut was: " + extra, activity.isFinishing());
        controller.pause().stop().destroy();
    }

    @Test public void restoredOriginalLaunchIntentDoesNotRepeatTheFocusAction() {
        ActivityController<SettingsActivity> first = start(SettingsActivity.EXTRA_FOCUS_PRIVACY);
        // #1336: moving on distinguishes restoration from replaying the original shortcut.
        first.get().openTopic("webhook");
        Bundle state = new Bundle();
        first.pause().saveInstanceState(state).stop().destroy();
        // The OS can restore the original launch intent rather than the mutated local copy.
        Intent original = new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_FOCUS_PRIVACY, true);
        ActivityController<SettingsActivity> second = Robolectric.buildActivity(SettingsActivity.class, original)
                .create(state).start().restoreInstanceState(state).resume().visible();
        ShadowLooper.idleMainLooper();
        assertEquals("webhook", second.get().currentTopic());
        assertFalse(second.get().getIntent().hasExtra(SettingsActivity.EXTRA_FOCUS_PRIVACY));
        second.pause().stop().destroy();
    }

    @Test public void languageDialogStaysOnSettingsAndSelectionRequestsItsReload() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity settings = controller.get();
        settings.findViewById(R.id.btn_settings_language).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull("Home must show its own picker", dialog);
        assertTrue(dialog.isShowing());
        assertSame(settings, dialog.getOwnerActivity());
        assertNull(shadowOf(settings).getNextStartedActivity());
        List<KeepADBLocaleHelper.LanguageItem> ordered = KeepADBLocaleHelper.getOrderedLanguages();
        int german = -1;
        for (int i = 0; i < ordered.size(); i++) {
            if ("de".equals(ordered.get(i).tag)) {
                german = i;
                break;
            }
        }
        assertTrue("German must be present in ordered languages", german >= 0);
        ListView listView = dialog.findViewById(R.id.language_list);
        assertNotNull("Picker must expose language_list", listView);
        listView.performItemClick(null, german, german);
        assertEquals("de", KeepADBLocaleHelper.getSelectedLanguageTag(settings));
        ShadowLooper.idleMainLooper();
        assertNotSame("Selecting a language must reload the current page", settings, controller.get());
        assertEquals("de", controller.get().getResources().getConfiguration().getLocales().get(0).getLanguage());
        assertFalse(dialog.isShowing());
        controller.pause().stop().destroy();
    }

    @Test public void languageDialogRestoresOnceAfterRotation() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        controller.get().findViewById(R.id.btn_settings_language).performClick();
        AlertDialog old = ShadowAlertDialog.getLatestAlertDialog();
        controller.recreate();
        AlertDialog restored = ShadowAlertDialog.getLatestAlertDialog();
        assertFalse(old.isShowing());
        assertNotSame(old, restored);
        assertTrue(restored.isShowing());
        controller.get().findViewById(R.id.btn_settings_language).performClick();
        assertSame(restored, ShadowAlertDialog.getLatestAlertDialog());
        controller.pause().stop().destroy();
        assertFalse(restored.isShowing());
    }

    @Test public void theGearOpensTheOverviewDirectly() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity main = controller.get();
        main.findViewById(R.id.btn_open_settings).performClick();
        Intent intent = shadowOf(main).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(SettingsActivity.class.getName(), intent.getComponent().getClassName());
        assertNull("No section is preselected", intent.getExtras());
        controller.pause().stop().destroy();
    }
}
