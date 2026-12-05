package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.widget.CheckBox;
import android.widget.Switch;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

/**
 * #1119/#1120: Android's ADB authorization timeout. The system value is the only truth; KeepADB
 * writes only after an explicit, confirmed tap, remembers what it replaced, and drops that memory
 * when someone else changes the value.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBPairingTimeoutTest {
    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24 * HOUR;
    private final Context context = RuntimeEnvironment.getApplication();

    @Before
    public void setUp() {
        prefs().edit().clear().commit();
        KeepADBPreferences.setAppLanguage(context, "en");
        Settings.Global.putString(context.getContentResolver(), KeepADBPairingTimeout.SETTING, null);
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        KeepADBPairingTimeout.setObserved(false);
    }

    @Test
    public void durationKeepsTheUnitThatIsExact() {
        assertEquals("7 days", KeepADBPairingTimeout.duration(context.getResources(),
                KeepADBPairingTimeout.DEFAULT_MS));
        assertEquals("1 day", KeepADBPairingTimeout.duration(context.getResources(), DAY));
        assertEquals("30 days", KeepADBPairingTimeout.duration(context.getResources(), 30 * DAY));
        assertEquals("36 hours", KeepADBPairingTimeout.duration(context.getResources(), 36 * HOUR));
        assertEquals("3 hours", KeepADBPairingTimeout.duration(context.getResources(), 3 * HOUR));
        assertEquals("2 minutes", KeepADBPairingTimeout.duration(context.getResources(), 120_000L));
        assertEquals("90 minutes", KeepADBPairingTimeout.duration(context.getResources(), 90 * 60_000L));
        assertEquals("1470 minutes", KeepADBPairingTimeout.duration(context.getResources(),
                DAY + 30 * 60_000L));
        // Below one minute still reads as a duration, never as "0 minutes".
        assertEquals("1 minute", KeepADBPairingTimeout.duration(context.getResources(), 1_000L));
    }

    @Test
    public void anUnreadableOrNegativeValueIsNeverShownAsSevenDays() {
        Settings.Global.putString(context.getContentResolver(), KeepADBPairingTimeout.SETTING, "x");
        assertEquals(null, KeepADBPairingTimeout.read(context));
        assertEquals(context.getString(R.string.pairing_timeout_status_unknown),
                KeepADBPairingTimeout.status(context));
        assertEquals("", KeepADBConnectHelp.expiryText(context));
        assertFalse(KeepADBPairingTimeout.expires(null));
        put(-1L);
        assertEquals(context.getString(R.string.pairing_timeout_status_unknown),
                KeepADBPairingTimeout.status(context));
        assertFalse(KeepADBPairingTimeout.expires(-1L));
    }

    @Test
    public void switchingOffAfterAnOutsideChangeKeepsTheOutsideValue() {
        put(30 * DAY);
        KeepADBPairingTimeout.turnOff(context);
        put(DAY); // changed in the developer options while Settings was open

        assertTrue(KeepADBPairingTimeout.restore(context));

        assertEquals(DAY, system());
        assertFalse(prefs().contains(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS));
    }

    @Test
    public void outsideChangesWhileSettingsIsOpenAreFollowedWithoutWriting() {
        put(30 * DAY);
        KeepADBPairingTimeout.turnOff(context);
        org.robolectric.android.controller.ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        Switch toggle = controller.get().findViewById(R.id.settings_pairing_toggle);
        assertTrue(toggle.isChecked());

        put(DAY); // developer options, while Settings stays in front
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(toggle.isChecked());
        assertFalse(prefs().contains(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS));

        put(0L); // and off again from outside
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(toggle.isChecked());
        toggle.performClick();
        assertEquals("no stale 30 days", KeepADBPairingTimeout.DEFAULT_MS, system());
        controller.pause().stop().destroy();
    }

    @Test
    public void twoQueuedOutsideChangesStillDropTheMemory() {
        put(30 * DAY);
        org.robolectric.android.controller.ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        assertTrue(KeepADBPairingTimeout.turnOff(context));
        shadowOf(android.os.Looper.getMainLooper()).idle(); // own write: memory stays
        assertEquals(30 * DAY, prefs().getLong(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS, -1));

        // The main looper is paused in tests: both callbacks are queued before either runs.
        put(DAY);
        put(0L);
        shadowOf(android.os.Looper.getMainLooper()).idle();

        assertFalse(prefs().contains(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS));
        assertTrue(KeepADBPairingTimeout.restore(context));
        assertEquals(KeepADBPairingTimeout.DEFAULT_MS, system());
        controller.pause().stop().destroy();
    }

    @Test
    public void aDismissedWarningReturnsWhenTheTimeoutIsTurnedOffAgainInSettings() {
        put(0L);
        KeepADBWarningState.Snapshot shown = KeepADBWarningState.observe(context);
        assertTrue(shown.visible.contains(KeepADBWarningState.Card.LESS_SECURE));
        assertTrue(KeepADBWarningState.dismiss(context, KeepADBWarningState.Card.LESS_SECURE, shown));
        assertFalse(KeepADBWarningState.observe(context).visible
                .contains(KeepADBWarningState.Card.LESS_SECURE));

        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        Switch toggle = activity.findViewById(R.id.settings_pairing_toggle);
        toggle.performClick(); // timeout back on
        toggle.performClick(); // and off again, without leaving Settings
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        for (CheckBox box : checkBoxes(dialog.getWindow().getDecorView())) box.setChecked(true);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals(0L, system());
        assertTrue("a new episode shows again", KeepADBWarningState.observe(context).visible
                .contains(KeepADBWarningState.Card.LESS_SECURE));
    }

    @Test
    public void statusNamesNeverForZeroAndTheDaysOtherwise() {
        assertEquals(context.getString(R.string.pairing_timeout_status_after, "7 days"),
                KeepADBPairingTimeout.status(context));
        put(0L);
        assertEquals(context.getString(R.string.pairing_timeout_status_never),
                KeepADBPairingTimeout.status(context));
    }

    @Test
    public void turnOffRemembersTheValueAndRestorePutsItBack() {
        put(3 * DAY);
        assertTrue(KeepADBPairingTimeout.turnOff(context));
        assertEquals(0L, system());
        assertEquals(3 * DAY, prefs().getLong(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS, -1));

        assertTrue(KeepADBPairingTimeout.restore(context));
        assertEquals(3 * DAY, system());
        assertFalse(prefs().contains(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS));
    }

    @Test
    public void restoreWithoutAMemoryWritesTheAospDefault() {
        put(0L); // turned off outside KeepADB
        assertTrue(KeepADBPairingTimeout.isOff(context));
        assertTrue(KeepADBPairingTimeout.restore(context));
        assertEquals(KeepADBPairingTimeout.DEFAULT_MS, system());
        assertEquals(KeepADBPairingTimeout.DEFAULT_MS, KeepADBPairingTimeout.restoreValue(0L));
    }

    @Test
    public void nothingIsWrittenWithoutThePermission() {
        shadowOf((Application) context).denyPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertFalse(KeepADBPairingTimeout.turnOff(context));
        assertFalse(KeepADBPairingTimeout.isOff(context));
        assertFalse(prefs().contains(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS));
    }

    @Test
    public void anExternalChangeDropsTheMemoryWithoutWriting() {
        put(2 * DAY);
        KeepADBPairingTimeout.turnOff(context);
        put(5 * DAY); // Developer options turned the timeout back on

        KeepADBPairingTimeout.reconcile(context);

        assertFalse(prefs().contains(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS));
        assertEquals(5 * DAY, system());
    }

    @Test
    public void reconcileKeepsTheMemoryWhileTheZeroIsStillThere() {
        put(2 * DAY);
        KeepADBPairingTimeout.turnOff(context);
        KeepADBPairingTimeout.reconcile(context);
        assertEquals(2 * DAY, prefs().getLong(KeepADBPairingTimeout.KEY_PAIRING_TIMEOUT_PREVIOUS, -1));
    }

    @Test
    public void theWarningReasonFollowsTheSystemValueWhoeverWroteIt() {
        assertFalse(KeepADBHomeWarnings.reasons(context)
                .contains(KeepADBWarningState.Reason.PAIRING_TIMEOUT_OFF));
        put(0L);
        assertTrue(KeepADBHomeWarnings.reasons(context)
                .contains(KeepADBWarningState.Reason.PAIRING_TIMEOUT_OFF));
        KeepADBWarningState.Reason reason = KeepADBWarningState.Reason.PAIRING_TIMEOUT_OFF;
        assertEquals(KeepADBWarningState.Card.LESS_SECURE, reason.card);
        assertTrue(reason.security);
        assertTrue(reason.mutable);
    }

    @Test
    public void theBackupNeverCarriesTheTimeoutOrItsMemory() throws Exception {
        put(2 * DAY);
        KeepADBPairingTimeout.turnOff(context);
        String exported = KeepADBSettingsBackup.export(context, false, 0L, "test");
        assertFalse(exported, exported.contains("pairing_timeout"));
        assertFalse(exported, exported.contains(KeepADBPairingTimeout.SETTING));
    }

    @Test
    public void theSwitchWritesOnlyAfterBothBoxesAndTheConfirmation() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        Switch toggle = activity.findViewById(R.id.settings_pairing_toggle);
        assertFalse(toggle.isChecked());

        toggle.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertFalse("the switch follows only a confirmed dialog", toggle.isChecked());
        assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
        List<CheckBox> boxes = checkBoxes(dialog.getWindow().getDecorView());
        assertEquals(2, boxes.size());
        boxes.get(0).setChecked(true);
        assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
        assertEquals(KeepADBPairingTimeout.DEFAULT_MS, system());

        boxes.get(1).setChecked(true);
        assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(0L, system());
        assertTrue(toggle.isChecked());

        toggle.performClick();
        assertEquals(KeepADBPairingTimeout.DEFAULT_MS, system());
        assertFalse(toggle.isChecked());
    }

    @Test
    public void theDialogAsksAgainEveryTime() {
        put(0L);
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        Switch toggle = activity.findViewById(R.id.settings_pairing_toggle);
        assertTrue(toggle.isChecked());
        toggle.performClick(); // turns the timeout back on
        AlertDialog before = ShadowAlertDialog.getLatestAlertDialog();
        toggle.performClick();
        AlertDialog again = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(again);
        assertTrue(again != before && again.isShowing());
        assertEquals(KeepADBPairingTimeout.DEFAULT_MS, system());
    }

    @Test
    public void theConnectHelpNamesTheDaysAndNeverClaimsAnAutomaticReconnect() {
        String text = KeepADBConnectHelp.expiryText(context);
        assertTrue(text, text.contains("7 days"));
        assertFalse(context.getString(R.string.connect_help_step_connect).contains("by itself"));
        put(0L);
        assertEquals(context.getString(R.string.connect_help_expiry_never),
                KeepADBConnectHelp.expiryText(context));
    }

    private static List<CheckBox> checkBoxes(View view) {
        List<CheckBox> found = new ArrayList<>();
        if (view instanceof CheckBox) found.add((CheckBox) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) found.addAll(checkBoxes(group.getChildAt(i)));
        }
        return found;
    }

    private void put(long value) {
        Settings.Global.putLong(context.getContentResolver(), KeepADBPairingTimeout.SETTING, value);
    }

    private long system() {
        return Settings.Global.getLong(context.getContentResolver(), KeepADBPairingTimeout.SETTING,
                KeepADBPairingTimeout.DEFAULT_MS);
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }
}
