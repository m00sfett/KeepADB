package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * #1141-#1143, #1145: the status line, the Activate button, the port error and the confirmation
 * boxes of the fixed-port card follow the real state.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBFixedPortStatusTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private KeepADBFakeSettingsGateway gateway;

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
        gateway = new KeepADBFakeSettingsGateway(true);
        KeepADB.setGatewayForTesting(gateway);
        KeepADBFixedPort.setForTesting(new KeepADBFixedPortTest.FakeEngine(), Runnable::run);
        KeepADBFixedPort.setWatcherForTesting(new KeepADBFixedPortTest.FakeWatcher());
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
    }

    @After
    public void tearDown() {
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBFixedPort.setWatcherForTesting(null);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        KeepADB.resetForTesting();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private void setUpPaired() {
        KeepADBPreferences.setFixedPortEnabled(context, true);
        KeepADBPreferences.setFixedPortPaired(context, true);
        KeepADBPreferences.setFixedPortConfirmations(context, true, true);
    }

    private static String text(SettingsActivity activity, int id) {
        return String.valueOf(((TextView) activity.findViewById(id)).getText());
    }

    @Test
    public void withWifiAdbOff_theStatusSaysSoAndActivateIsUnavailable() {
        setUpPaired();
        gateway.setEnabledByUser(false);
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();

        assertEquals(context.getString(R.string.fixed_port_status_wifi_adb_off),
                text(activity, R.id.settings_fixed_port_status));
        Button activate = activity.findViewById(R.id.settings_fixed_port_activate);
        assertEquals(View.VISIBLE, activate.getVisibility());
        assertFalse(activate.isEnabled());
    }

    @Test
    public void withWifiAdbOn_theCardIsReady() {
        setUpPaired();
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();

        assertEquals(context.getString(R.string.fixed_port_status_ready),
                text(activity, R.id.settings_fixed_port_status));
        assertTrue(activity.findViewById(R.id.settings_fixed_port_activate).isEnabled());
    }

    @Test
    public void aRefusedActivation_neverClaimsWifiAdbKeepsRunningWhileItIsOff() {
        setUpPaired();
        gateway.setEnabledByUser(false);
        KeepADBFixedPort.requestActivation(context); // refused: Wifi-ADB is off
        assertEquals(KeepADBFixedPort.REASON_WIFI_ADB_OFF, KeepADBFixedPort.lastReason(context));
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();

        String status = text(activity, R.id.settings_fixed_port_status);
        assertEquals(context.getString(R.string.fixed_port_status_wifi_adb_off), status);
    }

    @Test
    public void aFailedActivation_withWifiAdbOn_keepsTheRunningNote() {
        setUpPaired();
        KeepADBFixedPort.record(context,
                FixedPortResult.activationFailed(5555, FixedPortResult.Reason.REFUSED), false);
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();

        assertEquals(context.getString(R.string.fixed_port_status_not_active,
                        context.getString(R.string.fixed_port_reason_refused)),
                text(activity, R.id.settings_fixed_port_status));
    }

    @Test
    public void switchingWifiAdbOff_whileThePageIsOpen_updatesTheCard() {
        setUpPaired();
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        assertEquals(context.getString(R.string.fixed_port_status_ready),
                text(activity, R.id.settings_fixed_port_status));

        gateway.setEnabledByUser(false);
        android.provider.Settings.Global.putInt(context.getContentResolver(), "adb_wifi_enabled", 0);
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(context.getString(R.string.fixed_port_status_wifi_adb_off),
                text(activity, R.id.settings_fixed_port_status));
        assertFalse(activity.findViewById(R.id.settings_fixed_port_activate).isEnabled());
    }

    @Test
    public void anOutOfRangePort_showsTheAllowedRangeAsText() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        TextView error = activity.findViewById(R.id.settings_fixed_port_port_error);
        assertEquals(View.GONE, error.getVisibility());
        EditText port = activity.findViewById(R.id.settings_fixed_port_port);

        for (String invalid : new String[] {"1023", "65536", "0"}) {
            port.setText(invalid);
            activity.findViewById(R.id.settings_fixed_port_toggle).performClick();
            assertEquals(invalid, View.VISIBLE, error.getVisibility());
            assertEquals(context.getString(R.string.fixed_port_port_invalid),
                    String.valueOf(error.getText()));
            assertEquals(context.getString(R.string.fixed_port_port_invalid),
                    String.valueOf(port.getError()));
        }

        port.setText("5555");
        assertEquals("editing the port clears the old reason", View.GONE, error.getVisibility());
    }

    @Test
    public void theConfirmationBoxes_startEmptyOnEveryOpening() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        for (int round = 0; round < 2; round++) {
            activity.findViewById(R.id.settings_fixed_port_toggle).performClick();
            AlertDialog dialog = activity.getFixedPortDialogForTesting();
            List<CheckBox> boxes = checkBoxes(dialog.getWindow().getDecorView(), new ArrayList<>());
            assertTrue(boxes.size() >= 3);
            for (CheckBox box : boxes) {
                assertFalse(box.isChecked());
                assertFalse("no saved state may tick a box", box.isSaveEnabled());
            }
            assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            boxes.get(1).setChecked(true);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static List<CheckBox> checkBoxes(View view, List<CheckBox> out) {
        if (view instanceof CheckBox) out.add((CheckBox) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) checkBoxes(group.getChildAt(i), out);
        }
        return out;
    }
}
