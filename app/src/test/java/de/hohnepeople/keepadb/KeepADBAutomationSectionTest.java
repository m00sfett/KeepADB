package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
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

import java.util.concurrent.atomic.AtomicLong;

/** #1146: the rejection counter of the Automation card follows rejections while it is open. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBAutomationSectionTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private final AtomicLong clock = new AtomicLong(1_000_000L);
    private ActivityController<SettingsActivity> controller;

    @Before
    public void setUp() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBAutomation.setClockForTesting(clock::get);
        KeepADBAutomation.resetFloodStateForTesting();
        KeepADBAutomation.enable(context);
    }

    @After
    public void tearDown() {
        if (controller != null) controller.pause().stop().destroy();
        KeepADBAutomation.setClockForTesting(null);
        KeepADBAutomation.resetFloodStateForTesting();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static String rejected(SettingsActivity activity) {
        return String.valueOf(((TextView) activity.findViewById(R.id.settings_automation_rejected))
                .getText());
    }

    @Test
    public void rejectionsWhileThePageIsOpen_updateTheCounter() {
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        assertEquals(context.getString(R.string.settings_automation_rejected_none), rejected(activity));

        KeepADBAutomation.process(context, KeepADBAutomation.ACTION_WIFI_ADB_ON, null);
        KeepADBAutomation.process(context, KeepADBAutomation.ACTION_WIFI_ADB_ON, null);
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(true, rejected(activity).startsWith(
                context.getString(R.string.settings_automation_rejected, 2, "").split("\\(")[0]));
        assertEquals("the second rejection is still pending: the page wrote nothing", 1,
                KeepADBPreferences.getAutomationRejectedCount(context));
    }

    @Test
    public void afterLeavingThePage_rejectionsNoLongerReachIt() {
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        controller.pause();

        KeepADBAutomation.process(context, KeepADBAutomation.ACTION_WIFI_ADB_ON, null);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(context.getString(R.string.settings_automation_rejected_none), rejected(activity));

        controller.resume();
        assertEquals(true, rejected(activity).startsWith(
                context.getString(R.string.settings_automation_rejected, 1, "").split("\\(")[0]));
    }

    @Test
    public void revealingTokenProtectsRecentsAndDoesNotLeakTokenIntoContentDescription() {
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        String token = KeepADBPreferences.getAutomationToken(context);
        TextView tokenText = activity.findViewById(R.id.settings_automation_token);
        String expectedLabel = activity.getString(R.string.settings_automation_token_label);

        org.junit.Assert.assertFalse(KeepADBPrivacy.isRecentsProtected(activity));
        assertEquals(expectedLabel, String.valueOf(tokenText.getContentDescription()));

        activity.findViewById(R.id.settings_automation_token_reveal).performClick();
        assertEquals(token, String.valueOf(tokenText.getText()));
        assertEquals("raw automation token must not appear in contentDescription (#1183)",
                expectedLabel, String.valueOf(tokenText.getContentDescription()));
        org.junit.Assert.assertTrue("revealing automation token must enable Recents protection (#1183)",
                KeepADBPrivacy.isRecentsProtected(activity));

        controller.pause();
        org.junit.Assert.assertFalse("leaving screen clears Recents protection (#1183)",
                KeepADBPrivacy.isRecentsProtected(activity));
        assertEquals("leaving the screen masks the token at once", "••••••••••••••••",
                String.valueOf(tokenText.getText()));
        org.junit.Assert.assertTrue("#1222: still applied until a masked frame was committed",
                KeepADBPrivacy.isRecentsProtectionApplied(activity));
        controller.resume();
        KeepADBPrivacy.onFrameCommitted(activity);
        org.junit.Assert.assertFalse(KeepADBPrivacy.isRecentsProtectionApplied(activity));
    }

    @Test
    public void destroyingARevealedScreenReleasesItsProtection() {
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        activity.findViewById(R.id.settings_automation_token_reveal).performClick();
        org.junit.Assert.assertTrue(KeepADBPrivacy.isRecentsProtectionApplied(activity));

        controller.pause().stop().destroy();
        controller = null;
        org.junit.Assert.assertFalse(KeepADBPrivacy.isRecentsProtectionApplied(activity));
    }
}
