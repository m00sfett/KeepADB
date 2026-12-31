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

    @Test public void webhookIntentExpandsOnlyItsCardAndConsumesTheExtra() {
        assertEntry(SettingsActivity.EXTRA_FOCUS_WEBHOOK, R.id.settings_webhook_header,
                R.id.settings_webhook_body, R.id.settings_webhook_arrow, R.id.settings_misc_body);
    }

    /**
     * #966: the webhook entry (gear menu earlier, now the cleartext warning and the webhook
     * notification actions) puts the focus, the highlight and TalkBack on the card header and
     * leaves the URL field alone, because focusing an EditText raises the keyboard.
     */
    @Test public void webhookIntentFocusesTheCardHeaderAndNotTheUrlField() {
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_FOCUS_WEBHOOK, true);
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, intent).setup();
        SettingsActivity activity = controller.get();
        ShadowLooper.idleMainLooper();
        View header = activity.findViewById(R.id.settings_webhook_header);
        View url = activity.findViewById(R.id.settings_webhook_url);
        assertEquals(View.VISIBLE, activity.findViewById(R.id.settings_webhook_body).getVisibility());
        assertTrue("the card header takes the focus", header.hasFocus());
        assertFalse("the URL field must not take the focus", url.hasFocus());
        assertFalse("no input field may hold the focus", activity.getCurrentFocus() instanceof
                android.widget.EditText);
        controller.pause().stop().destroy();
    }

    @Test public void otherIntentExpandsOnlyItsCardAndConsumesTheExtra() {
        assertEntry(SettingsActivity.EXTRA_FOCUS_MISC, R.id.settings_misc_header,
                R.id.settings_misc_body, R.id.settings_misc_arrow, R.id.settings_webhook_body);
    }

    @Test public void privacyIntentExpandsOnlyThePrivacyCard() {
        // #941: home menu "Privacy" and the eye menu's link.
        assertEntry(SettingsActivity.EXTRA_FOCUS_PRIVACY, R.id.settings_privacy_header,
                R.id.settings_privacy_body, R.id.settings_privacy_arrow, R.id.settings_misc_body);
    }

    @Test public void diagnosticsIntentExpandsOnlyTheDiagnosticsCard() {
        // #940: home menu "Diagnostics & Maintenance".
        assertEntry(SettingsActivity.EXTRA_FOCUS_DIAGNOSTICS, R.id.settings_diagnostics_header,
                R.id.settings_diagnostics_body, R.id.settings_diagnostics_arrow,
                R.id.settings_privacy_body);
    }

    /** #941: the Privacy card sits between Webhook and Other and holds the four switches. */
    @Test public void privacyCardSitsBetweenWebhookAndOtherAndHoldsTheSwitches() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View webhook = activity.findViewById(R.id.settings_webhook_panel);
        View privacy = activity.findViewById(R.id.settings_privacy_panel);
        View misc = activity.findViewById(R.id.settings_misc_panel);
        android.view.ViewGroup column = (android.view.ViewGroup) privacy.getParent();
        assertEquals(column, misc.getParent());
        int privacyIndex = column.indexOfChild(privacy);
        assertEquals(privacyIndex + 1, column.indexOfChild(misc));
        assertEquals(column.indexOfChild(webhook) + 1, privacyIndex);
        View body = activity.findViewById(R.id.settings_privacy_body);
        for (int id : new int[]{R.id.privacy_switch_app, R.id.privacy_switch_notifications,
                R.id.privacy_switch_lockscreen, R.id.privacy_switch_widgets}) {
            View view = activity.findViewById(id);
            boolean inBody = false;
            for (android.view.ViewParent p = view.getParent(); p != null; p = p.getParent()) {
                if (p == body) inBody = true;
                if (p == misc) throw new AssertionError("switch still under Other: " + id);
            }
            assertEquals("switch in the Privacy card: " + id, true, inBody);
        }
    }

    private void assertEntry(String extra, int header, int body, int arrow, int otherBody) {
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class)
                .putExtra(extra, true);
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, intent).setup();
        SettingsActivity activity = controller.get();
        View decor = activity.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, 360, 800);
        ShadowLooper.idleMainLooper();
        assertEquals(View.VISIBLE, activity.findViewById(body).getVisibility());
        assertEquals(View.GONE, activity.findViewById(otherBody).getVisibility());
        assertEquals("−", ((TextView) activity.findViewById(arrow)).getText().toString());
        assertEquals(activity.getString(R.string.card_state_expanded),
                activity.findViewById(header).getStateDescription());
        assertFalse(activity.getIntent().hasExtra(extra));
        controller.pause().stop().destroy();
    }

    @Test public void defaultEntryLeavesEveryTargetCollapsed() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        for (int body : new int[]{R.id.settings_webhook_body, R.id.settings_misc_body}) {
            assertEquals(View.GONE, controller.get().findViewById(body).getVisibility());
        }
        controller.pause().stop().destroy();
    }

    @Test public void restoredOriginalLaunchIntentDoesNotRepeatTheFocusAction() {
        Context context = RuntimeEnvironment.getApplication();
        Intent intent = new Intent(context, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_FOCUS_MISC, true);
        ActivityController<SettingsActivity> first = Robolectric.buildActivity(SettingsActivity.class, intent).setup();
        ShadowLooper.idleMainLooper();
        // #1336 restores the user's last choice. Closing the section distinguishes restoration
        // from replaying the original shortcut, which would open it again.
        View misc = first.get().findViewById(R.id.settings_misc_body);
        assertEquals(View.VISIBLE, misc.getVisibility());
        first.get().findViewById(R.id.settings_misc_header).performClick();
        assertEquals(View.GONE, misc.getVisibility());
        Bundle state = new Bundle();
        first.pause().saveInstanceState(state).stop().destroy();
        // The OS can restore the original launch intent rather than the mutated local copy.
        Intent original = new Intent(context, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_FOCUS_MISC, true);
        ActivityController<SettingsActivity> second = Robolectric.buildActivity(SettingsActivity.class, original)
                .create(state).start().restoreInstanceState(state).resume().visible();
        ShadowLooper.idleMainLooper();
        assertEquals(View.GONE, second.get().findViewById(R.id.settings_misc_body).getVisibility());
        assertFalse(second.get().getIntent().hasExtra(SettingsActivity.EXTRA_FOCUS_MISC));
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
