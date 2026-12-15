package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.Switch;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * #1187: the privacy switches decide which surfaces show endpoints, network names and tokens. The
 * block shows the stored state, and every switch writes exactly its own setting and has the host
 * redraw.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBPrivacySwitchesTest {
    private Activity activity;
    private View root;
    private int redraws;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setContentView(R.layout.view_privacy_switches);
        root = activity.findViewById(R.id.privacy_switches);
    }

    @After
    public void tearDown() {
        activity.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBEndpointCoordinator.resetForTesting();
    }

    @Test
    public void allSwitchesStartOffAndShowTheStoredState() {
        KeepADBPrivacySwitches.bind(activity, root, null);
        assertFalse(isChecked(R.id.privacy_switch_app));
        assertFalse(isChecked(R.id.privacy_switch_notifications));
        assertFalse(isChecked(R.id.privacy_switch_widgets));
        assertFalse(isChecked(R.id.privacy_switch_lockscreen));

        KeepADBPreferences.setAppPrivacyEnabled(activity, true);
        KeepADBPreferences.setWidgetPrivacyEnabled(activity, true);
        KeepADBPrivacySwitches.refreshIfShown(activity);

        assertTrue(isChecked(R.id.privacy_switch_app));
        assertFalse(isChecked(R.id.privacy_switch_notifications));
        assertTrue(isChecked(R.id.privacy_switch_widgets));
    }

    @Test
    public void eachSwitchStoresOnlyItsOwnSettingAndRedrawsTheHost() {
        KeepADBPrivacySwitches.bind(activity, root, () -> redraws++);

        click(R.id.privacy_switch_notifications);
        assertTrue(KeepADBPreferences.isNotificationPrivacyEnabled(activity));
        assertFalse(KeepADBPreferences.isAppPrivacyEnabled(activity));
        assertFalse(KeepADBPreferences.isWidgetPrivacyEnabled(activity));

        click(R.id.privacy_switch_app);
        click(R.id.privacy_switch_widgets);
        click(R.id.privacy_switch_lockscreen);
        assertTrue(KeepADBPreferences.isAppPrivacyEnabled(activity));
        assertTrue(KeepADBPreferences.isWidgetPrivacyEnabled(activity));
        assertTrue(KeepADBPreferences.isLockScreenPrivacyEnabled(activity));
        assertEquals(4, redraws);

        click(R.id.privacy_switch_app);
        assertFalse("a second click turns it off again", KeepADBPreferences.isAppPrivacyEnabled(activity));
    }

    private boolean isChecked(int id) {
        return ((Switch) root.findViewById(id)).isChecked();
    }

    private void click(int id) {
        root.findViewById(id).performClick();
    }
}
