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
        assertStored(false, true, false, false, 1);
        click(R.id.privacy_switch_app);
        assertStored(true, true, false, false, 2);
        click(R.id.privacy_switch_widgets);
        assertStored(true, true, true, false, 3);
        click(R.id.privacy_switch_lockscreen);
        assertStored(true, true, true, true, 4);

        click(R.id.privacy_switch_app);
        assertStored(false, true, true, true, 5);
    }

    /** All four settings and the redraw count after every click, so no switch writes another's. */
    private void assertStored(boolean app, boolean notifications, boolean widgets, boolean lockScreen,
            int expectedRedraws) {
        assertEquals(app, KeepADBPreferences.isAppPrivacyEnabled(activity));
        assertEquals(notifications, KeepADBPreferences.isNotificationPrivacyEnabled(activity));
        assertEquals(widgets, KeepADBPreferences.isWidgetPrivacyEnabled(activity));
        assertEquals(lockScreen, KeepADBPreferences.isLockScreenPrivacyEnabled(activity));
        assertEquals(expectedRedraws, redraws);
    }

    private boolean isChecked(int id) {
        return ((Switch) root.findViewById(id)).isChecked();
    }

    private void click(int id) {
        root.findViewById(id).performClick();
    }
}
