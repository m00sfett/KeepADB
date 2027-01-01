package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w960dp-h540dp-television")
public class TelevisionNetworkListTest {
    private static final String NETWORKS_RESULT = "search:protection.networks";

    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    @Test public void backFromHomeSearchReturnsToTheFocusedSettingsResult() {
        assertReturnFromNetworks(null, false);
    }

    @Test public void headerBackFromHomeSearchReturnsToTheFocusedSettingsResult() {
        assertReturnFromNetworks(null, true);
    }

    @Test public void backFromSettingsSearchReturnsToTheExistingFocusedSettingsResult() {
        assertReturnFromNetworks(Robolectric.buildActivity(SettingsActivity.class).setup(), false);
    }

    @Test public void headerBackFromSettingsSearchReturnsToTheExistingFocusedSettingsResult() {
        assertReturnFromNetworks(Robolectric.buildActivity(SettingsActivity.class).setup(), true);
    }

    private static void assertReturnFromNetworks(ActivityController<SettingsActivity> origin,
                                                 boolean header) {
        Intent protectionIntent;
        if (origin == null) {
            MainActivity home = Robolectric.buildActivity(MainActivity.class).setup().get();
            assertTrue(home.findViewById(R.id.home_network_row).performClick());
            protectionIntent = nextActivity(home, ProtectionActivity.class);
        } else {
            assertTrue(origin.get().topicRow("protection").performClick());
            protectionIntent = nextActivity(origin.get(), ProtectionActivity.class);
            origin.pause().stop();
        }
        ProtectionActivity protection =
                Robolectric.buildActivity(ProtectionActivity.class, protectionIntent).setup().get();
        searchField(protection).setText("Wi-Fi networks");
        View result = networkResult(protection);
        assertNotNull(result);
        assertTrue(result.performClick());

        Intent handoff = nextActivity(protection, SettingsActivity.class);
        assertEquals(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_PREVIOUS_IS_TOP,
                handoff.getFlags());
        assertTrue("Protection must leave the stack", protection.isFinishing());
        assertNull(shadowOf(protection).getNextStartedActivity());

        ActivityController<SettingsActivity> settingsController;
        if (origin == null) {
            settingsController = Robolectric.buildActivity(SettingsActivity.class, handoff).setup();
        } else {
            settingsController = origin.newIntent(handoff).start().resume();
        }
        SettingsActivity settings = settingsController.get();
        Intent networksIntent = nextActivity(settings, NetworkListActivity.class);
        settingsController.pause().stop();
        ActivityController<NetworkListActivity> networksController =
                Robolectric.buildActivity(NetworkListActivity.class, networksIntent).setup();
        NetworkListActivity networks = networksController.get();
        if (header) {
            assertTrue(networks.findViewById(R.id.btn_back).performClick());
        } else {
            networks.onBackPressed();
        }
        assertTrue(networks.isFinishing());
        assertNull(shadowOf(networks).getNextStartedActivity());
        networksController.pause().stop().destroy();

        settingsController.start().resume();
        ShadowLooper.idleMainLooper();
        assertFalse(settings.isFinishing());
        assertEquals("", settings.currentTopic());
        assertEquals("Wi-Fi networks", searchField(settings).getText().toString());
        View restoredResult = networkResult(settings);
        assertNotNull(restoredResult);
        assertTrue(restoredResult.isFocused());
        settings.onBackPressed();
        assertEquals("", searchField(settings).getText().toString());
        settings.onBackPressed();
        assertTrue("No more Settings pages after clearing the search", settings.isFinishing());
        assertNull(shadowOf(settings).getNextStartedActivity());
    }

    @Test @Config(qualifiers = "en-w960dp-h540dp-normal")
    public void mobileProtectionSearchKeepsProtectionUnderTheNetworkList() {
        ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class).setup().get();
        searchField(protection).setText("Wi-Fi networks");
        assertTrue(networkResult(protection).performClick());
        nextActivity(protection, NetworkListActivity.class);
        assertFalse(protection.isFinishing());
    }

    @Test public void protectionLocationSearchStillOpensThePermissionScreenDirectly() {
        ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class).setup().get();
        searchField(protection).setText(protection.getString(R.string.onboarding_perm_location_title));
        View result = protection.findViewById(R.id.settings_overview)
                .findViewWithTag("search:protection.location");
        assertNotNull(result);
        assertTrue(result.performClick());
        Intent permissions = nextActivity(protection, OnboardingActivity.class);
        assertEquals(KeepADBOnboarding.ITEM_LOCATION,
                permissions.getStringExtra(OnboardingActivity.EXTRA_FOCUS_ITEM));
        assertFalse(protection.isFinishing());
    }

    @Test public void glossaryKeepsFocusAcrossRepeatedRemoteToggles() {
        NetworkListActivity activity = Robolectric.buildActivity(NetworkListActivity.class).setup().get();
        String label = activity.getString(R.string.networks_glossary_toggle);
        ViewGroup root = activity.findViewById(R.id.networks_root);
        View toggle = controls(root, label).get(0);
        assertTrue(toggle.requestFocusFromTouch());
        for (boolean open : new boolean[]{true, false, true, false}) {
            select(toggle);
            View replacement = controls(root, label).get(0);
            assertEquals(activity.getString(open ? R.string.card_state_expanded
                    : R.string.card_state_collapsed), replacement.getStateDescription());
            assertReplacementFocused(toggle, replacement);
            toggle = replacement;
        }
    }

    @Test public void eachGroupKeepsItsOwnToggleFocusedAcrossRepeatedRemoteToggles() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        int groupSize = NetworkListRenderer.COLLAPSE_ABOVE + 1;
        for (int i = 0; i < groupSize; i++) {
            KeepADBTrustedNetwork.addBssid(context, String.format(Locale.ROOT, "02:00:00:00:01:%02x", i),
                    null, "Test group A");
            KeepADBTrustedNetwork.addBssid(context, String.format(Locale.ROOT, "02:00:00:00:02:%02x", i),
                    null, "Test group B");
        }
        NetworkListActivity activity = Robolectric.buildActivity(NetworkListActivity.class).setup().get();
        ViewGroup root = activity.findViewById(R.id.networks_root);
        String more = context.getString(R.string.wifi_aps_show_more_button,
                groupSize - NetworkListRenderer.COLLAPSED_ROWS);
        String less = context.getString(R.string.wifi_aps_show_less_button);
        for (int group : new int[]{1, 0}) {
            View toggle = controls(root, more).get(group);
            assertTrue(toggle.requestFocusFromTouch());
            for (int visit = 0; visit < 2; visit++) {
                select(toggle);
                assertEquals(1, controls(root, more).size());
                View collapse = controls(root, less).get(0);
                assertReplacementFocused(toggle, collapse);
                select(collapse);
                assertEquals(2, controls(root, more).size());
                toggle = controls(root, more).get(group);
                assertReplacementFocused(collapse, toggle);
            }
        }
    }

    private static EditText searchField(Activity activity) {
        return activity.findViewById(R.id.settings_search_field);
    }

    private static View networkResult(Activity activity) {
        return activity.findViewById(R.id.settings_overview).findViewWithTag(NETWORKS_RESULT);
    }

    private static Intent nextActivity(Activity from, Class<? extends Activity> target) {
        Intent intent = shadowOf(from).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(target.getName(), intent.getComponent().getClassName());
        return intent;
    }

    private static List<View> controls(ViewGroup root, String label) {
        List<View> controls = new ArrayList<>();
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof TextView text && child.isClickable()
                    && text.getText().toString().startsWith(label)) {
                controls.add(child);
            }
        }
        return controls;
    }

    private static void select(View view) {
        int key = KeyEvent.KEYCODE_DPAD_CENTER;
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        ShadowLooper.idleMainLooper();
    }

    private static void assertReplacementFocused(View removed, View replacement) {
        assertNotSame(removed, replacement);
        assertNull(removed.getParent());
        assertTrue(replacement.isShown());
        assertTrue("The replacement control has focus", replacement.isFocused());
    }
}
