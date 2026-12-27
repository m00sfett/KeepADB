package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * #1069: the Settings card of the fixed port. Off by default; switching it on needs the global risk
 * confirmation with the approved warning and three ticked boxes, and an invalid port enables
 * nothing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBFixedPortSettingsTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private final KeepADBFixedPortTest.FakeEngine engine = new KeepADBFixedPortTest.FakeEngine();
    /** The warning as the owner approved it in #1069; the resource must keep these words. */
    private static final String APPROVED_WARNING = "Warning: the fixed port runs without encryption"
            + " and is reachable from the network. The ADB key blocks commands from strangers, but"
            + " not reading the traffic on the same network. Enable only if you know exactly what"
            + " you are doing.";

    @Before
    public void setUp() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBFixedPort.setForTesting(engine, Runnable::run);
        KeepADBFixedPort.setWatcherForTesting(new KeepADBFixedPortTest.FakeWatcher());
        // No Wi-Fi: the pairing step after the confirmation stops at its toast.
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
    }

    @After
    public void tearDown() {
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBFixedPort.setWatcherForTesting(null);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static List<CheckBox> checkBoxes(View view, List<CheckBox> out) {
        if (view instanceof CheckBox) out.add((CheckBox) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) checkBoxes(group.getChildAt(i), out);
        }
        return out;
    }

    private static boolean containsText(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsText(group.getChildAt(i), text)) return true;
            }
        }
        return false;
    }

    @Test
    public void switchingOn_needsTheConfirmationWithThreeTickedBoxes() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        Switch toggle = activity.findViewById(R.id.settings_fixed_port_toggle);
        assertFalse("off by default", toggle.isChecked());

        toggle.performClick();
        assertFalse("the switch only follows a confirmed dialog", toggle.isChecked());
        assertFalse(KeepADBPreferences.isFixedPortEnabled(context));
        AlertDialog dialog = activity.getFixedPortDialogForTesting();
        assertNotNull(dialog);
        View content = dialog.getWindow().getDecorView();
        assertEquals(APPROVED_WARNING, context.getString(R.string.fixed_port_warning));
        assertTrue("the approved warning is shown verbatim", containsText(content, APPROVED_WARNING));
        List<CheckBox> boxes = checkBoxes(content, new ArrayList<>());
        // Three required boxes, plus the optional "All Wi-Fi networks" one outside allowlist mode.
        assertTrue(boxes.size() >= 3);
        View confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        assertFalse(confirm.isEnabled());
        boxes.get(0).setChecked(true);
        boxes.get(1).setChecked(true);
        assertFalse("two of three is not enough", confirm.isEnabled());
        boxes.get(2).setChecked(true);
        assertTrue(confirm.isEnabled());

        confirm.performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(KeepADBPreferences.isFixedPortRiskConfirmed(context));
        assertTrue(KeepADBPreferences.isFixedPortEnabled(context));
        assertFalse("the optional box was not ticked",
                KeepADBPreferences.isFixedPortAllWifiConfirmed(context));
        assertTrue("no key yet: nothing is activated", engine.calls.isEmpty());
    }

    @Test
    public void anInvalidPort_enablesNothing() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        EditText port = activity.findViewById(R.id.settings_fixed_port_port);
        port.setText("80");
        activity.findViewById(R.id.settings_fixed_port_toggle).performClick();
        assertEquals(context.getString(R.string.fixed_port_port_invalid), String.valueOf(port.getError()));
        assertFalse(KeepADBPreferences.isFixedPortEnabled(context));
        assertEquals(null, activity.getFixedPortDialogForTesting());
    }

    @Test
    public void cancellingTheConfirmation_storesNothing() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        activity.findViewById(R.id.settings_fixed_port_toggle).performClick();
        activity.getFixedPortDialogForTesting().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(KeepADBPreferences.isFixedPortRiskConfirmed(context));
        assertFalse(KeepADBPreferences.isFixedPortEnabled(context));
    }

    @Test
    public void resumingAScreen_rechecksAFailedTeardownWithoutAKey() {
        engine.recheck = de.hohnepeople.keepadb.selfpair.FixedPortResult.teardownOk(5555);
        KeepADBFixedPort.record(context, de.hohnepeople.keepadb.selfpair.FixedPortResult
                .teardownFailed(5555, de.hohnepeople.keepadb.selfpair.FixedPortResult.Reason
                        .NEEDS_REPAIR), true);
        assertTrue(KeepADBFixedPort.isTeardownFailed(context));

        Robolectric.buildActivity(SettingsActivity.class).setup();
        assertEquals(java.util.Collections.singletonList("recheck:5555"), engine.calls);
        assertFalse("a closed port clears the warning state", KeepADBFixedPort.portMayBeOpen(context));

        engine.calls.clear();
        Robolectric.buildActivity(MainActivity.class, new android.content.Intent()
                .putExtra(MainActivity.EXTRA_SKIP_ASSISTANT_ONCE, true)).setup();
        assertTrue("nothing failed any more: no re-check", engine.calls.isEmpty());
        KeepADBFixedPort.record(context, de.hohnepeople.keepadb.selfpair.FixedPortResult
                .teardownFailed(5555, de.hohnepeople.keepadb.selfpair.FixedPortResult.Reason
                        .NEEDS_REPAIR), true);
        engine.recheck = null; // a key exists
        Robolectric.buildActivity(MainActivity.class, new android.content.Intent()
                .putExtra(MainActivity.EXTRA_SKIP_ASSISTANT_ONCE, true)).setup();
        assertEquals(java.util.Collections.singletonList("recheck:5555"), engine.calls);
        assertTrue("with a key the state stays", KeepADBFixedPort.isTeardownFailed(context));
    }

    /** #1327: the pairing steps stay while pairing is needed and close once it has succeeded. */
    @Test
    public void thePairingSteps_closeOnceThePairingSucceeded() {
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        org.robolectric.Shadows.shadowOf((android.app.Application) context)
                .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        KeepADBPreferences.setFixedPortConfirmations(context, true, false);
        org.robolectric.android.controller.ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        activity.findViewById(R.id.settings_fixed_port_toggle).performClick();
        AlertDialog steps = activity.getFixedPortDialogForTesting();
        assertNotNull(steps);

        controller.pause().resume();
        assertTrue("still waiting for the code", steps.isShowing());

        controller.pause();
        KeepADBPreferences.setFixedPortPaired(context, true);
        controller.resume();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(steps.isShowing());
        assertEquals(null, activity.getFixedPortDialogForTesting());
    }
}
