package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowWifiInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w960dp-h540dp-television")
public class TelevisionNetworkListTest {
    private static final String NETWORKS_RESULT = "search:protection.networks";
    private static final String FIRST_AP = "02:00:00:00:01:01";
    private static final String SECOND_AP = "02:00:00:00:02:01";
    private static final String FIRST_GROUP = "Test group A";
    private static final String SECOND_GROUP = "Test group B";

    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    @Test @Config(qualifiers = "en-w480dp-h320dp-television")
    public void compactDirectEntriesReturnToTheFocusedTopicList() {
        assertDirectEntriesReturnToTopics();
    }

    @Test public void wideDirectEntriesReturnToTheFocusedTopicList() {
        assertDirectEntriesReturnToTopics();
    }

    private static void assertDirectEntriesReturnToTopics() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        MainActivity home = Robolectric.buildActivity(MainActivity.class).setup().get();
        for (boolean header : new boolean[]{false, true}) {
            for (int entry : new int[]{R.id.network_networks_row, R.id.network_status_decide}) {
                assertTrue(home.findViewById(R.id.home_network_row).performClick());
                Intent fromHome = nextActivity(home, ProtectionActivity.class);
                ActivityController<SettingsActivity> settings = openDirectEntry(null, fromHome,
                        entry, header);
                assertTrue(settings.get().topicRow("protection").performClick());
                Intent fromSettings = nextActivity(settings.get(), ProtectionActivity.class);
                settings.pause().stop();
                openDirectEntry(settings, fromSettings, entry, header);
                settings.get().onBackPressed();
                assertTrue(settings.get().isFinishing());
                settings.pause().stop().destroy();
            }
        }
    }

    private static ActivityController<SettingsActivity> openDirectEntry(
            ActivityController<SettingsActivity> settings, Intent protectionIntent,
            int entry, boolean header) {
        connect(FIRST_GROUP, FIRST_AP);
        ActivityController<ProtectionActivity> protectionController =
                Robolectric.buildActivity(ProtectionActivity.class, protectionIntent).setup();
        ProtectionActivity protection = protectionController.get();
        View control = protection.findViewById(entry);
        assertTrue(control.isShown());
        // A roam without a refresh must leave the click bound to the displayed access point.
        connect(SECOND_GROUP, SECOND_AP);
        assertTrue(control.performClick());
        assertTrue("Protection must leave the stack", protection.isFinishing());

        Intent list;
        if (settings == null) {
            Intent handoff = nextActivity(protection, SettingsActivity.class);
            assertEquals(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_PREVIOUS_IS_TOP,
                    handoff.getFlags());
            settings = Robolectric.buildActivity(SettingsActivity.class, handoff).setup();
            list = nextActivity(settings.get(), NetworkListActivity.class);
            settings.pause().stop();
        } else {
            list = nextActivity(protection, NetworkListActivity.class);
        }
        assertNull(shadowOf(protection).getNextStartedActivity());
        protectionController.pause().stop().destroy();
        assertEquals(entry == R.id.network_status_decide ? FIRST_AP : null,
                list.getStringExtra(NetworkListActivity.EXTRA_FOCUS_BSSID));

        ActivityController<NetworkListActivity> networks =
                Robolectric.buildActivity(NetworkListActivity.class, list).setup();
        if (header) {
            assertTrue(networks.get().findViewById(R.id.btn_back).performClick());
        } else {
            networks.get().onBackPressed();
        }
        assertTrue(networks.get().isFinishing());
        assertNull(shadowOf(networks.get()).getNextStartedActivity());
        networks.pause().stop().destroy();
        settings.start().resume();
        ShadowLooper.idleMainLooper();
        assertEquals("", settings.get().currentTopic());
        assertTrue(settings.get().topicRow("protection").isFocused());
        assertNull(shadowOf(settings.get()).getNextStartedActivity());
        assertTrue(KeepADBTrustedNetwork.getEntries(settings.get()).isEmpty());
        assertTrue(KeepADBNetworkBlocklist.isEmpty(settings.get()));
        return settings;
    }

    @Test
    public void systemBackFromProtectionLevelReturnsThroughNetworksToTheOriginalWifiSearch() {
        assertReturnFromProtectionLevelToSearch(ProtectionExit.SYSTEM_BACK);
    }

    @Test
    public void headerBackFromProtectionLevelReturnsThroughNetworksToTheOriginalWifiSearch() {
        assertReturnFromProtectionLevelToSearch(ProtectionExit.HEADER_BACK);
    }

    private enum ProtectionExit {
        SYSTEM_BACK, HEADER_BACK, NETWORKS_ROW, NETWORKS_SEARCH,
        DECIDE_NOW, DECIDE_CURRENT, DECIDE_MISSING, DECIDE_HIDDEN;

        boolean decides() {
            return switch (this) {
                case DECIDE_NOW, DECIDE_CURRENT, DECIDE_MISSING, DECIDE_HIDDEN -> true;
                default -> false;
            };
        }
    }

    @Test
    public void networksRowInProtectionLevelReusesTheListAndOriginalWifiSearch() {
        assertReturnFromProtectionLevelToSearch(ProtectionExit.NETWORKS_ROW);
    }

    @Test
    public void decideNowInProtectionLevelReusesTheListAndHighlightsTheDisplayedAccessPoint() {
        assertReturnFromProtectionLevelToSearch(ProtectionExit.DECIDE_NOW);
    }

    @Test
    public void networksResultInProtectionLevelReusesTheListAndOriginalWifiSearch() {
        assertReturnFromProtectionLevelToSearch(ProtectionExit.NETWORKS_SEARCH);
    }

    @Test
    public void decideNowFocusesTheCurrentCardWithoutInvokingItsActions() {
        assertReturnFromProtectionLevelToSearch(ProtectionExit.DECIDE_CURRENT);
    }

    @Test
    public void decideNowWithAMissingAccessPointKeepsTheListFocus() {
        assertReturnFromProtectionLevelToSearch(ProtectionExit.DECIDE_MISSING);
    }

    @Test
    public void decideNowWithAHiddenAccessPointKeepsTheListFocus() {
        assertReturnFromProtectionLevelToSearch(ProtectionExit.DECIDE_HIDDEN);
    }

    private static void assertReturnFromProtectionLevelToSearch(ProtectionExit exit) {
        ActivityController<SettingsActivity> origin = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity settings = origin.get();
        searchField(settings).setText("wifi");
        ShadowLooper.idleMainLooper();
        View result = networkResult(settings);
        assertNotNull(result);
        assertTrue(result.requestFocusFromTouch());
        ScrollView scroll = settings.findViewById(R.id.settings_scroll_view);
        // Keep a scrollable viewport even when the query matches only a few results.
        scroll.measure(View.MeasureSpec.makeMeasureSpec(scroll.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(result.getHeight(), View.MeasureSpec.EXACTLY));
        scroll.layout(scroll.getLeft(), scroll.getTop(), scroll.getRight(), scroll.getTop() + result.getHeight());
        result.requestRectangleOnScreen(new android.graphics.Rect(0, 0,
                result.getWidth(), result.getHeight()), true);
        int searchScroll = scroll.getScrollY();
        assertTrue("The search list has scrolled", searchScroll > 0);
        assertTrue(result.performClick());
        Intent networksIntent = nextActivity(settings, NetworkListActivity.class);
        ShadowLooper.idleMainLooper();
        origin.pause().stop();

        assertReturnFromProtectionLevelToNetworks(networksIntent, exit);

        origin.start().resume();
        ShadowLooper.idleMainLooper();
        assertFalse(settings.isFinishing());
        assertEquals("wifi", searchField(settings).getText().toString());
        assertEquals(searchScroll, scroll.getScrollY());
        assertTrue(networkResult(settings).isFocused());
        assertNull(shadowOf(settings).getNextStartedActivity());
    }

    @Test
    public void protectionLevelAlsoReturnsToADirectlyOpenedNetworkList() {
        Context context = RuntimeEnvironment.getApplication();
        assertReturnFromProtectionLevelToNetworks(NetworkListActivity.intent(context, FIRST_AP), ProtectionExit.SYSTEM_BACK);
        assertReturnFromProtectionLevelToNetworks(NetworkListActivity.intent(context), ProtectionExit.HEADER_BACK);
    }

    private static void assertReturnFromProtectionLevelToNetworks(Intent networksIntent, ProtectionExit exit) {
        Context context = RuntimeEnvironment.getApplication();
        if (exit.decides()) {
            KeepADBPreferences.setAppPrivacyEnabled(context, false);
            KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
            connect(FIRST_GROUP, FIRST_AP);
        }
        ActivityController<NetworkListActivity> list =
                Robolectric.buildActivity(NetworkListActivity.class, networksIntent).setup();
        NetworkListActivity networks = list.get();
        ViewGroup root = networks.findViewById(R.id.networks_root);
        String label = networks.getString(R.string.networks_level, KeepADBForceNotice.levelLabel(networks));
        View level = controls(root, label).get(0);
        assertTrue(level.requestFocusFromTouch());
        assertTrue(level.performClick());
        Intent levelIntent = nextActivity(networks, ProtectionActivity.class);
        list.pause().stop();

        ActivityController<ProtectionActivity> detail =
                Robolectric.buildActivity(ProtectionActivity.class, levelIntent).setup();
        ProtectionActivity protection = detail.get();
        ShadowLooper.idleMainLooper();
        assertTrue(protection.findViewById(R.id.protection_level_options).hasFocus());
        boolean header = exit == ProtectionExit.HEADER_BACK;
        switch (exit) {
            case SYSTEM_BACK, HEADER_BACK -> back(protection, header);
            case NETWORKS_ROW -> assertTrue(protection.findViewById(R.id.network_networks_row).performClick());
            case NETWORKS_SEARCH -> {
                searchField(protection).setText("wifi");
                View result = networkResult(protection);
                assertNotNull(result);
                assertTrue(result.requestFocusFromTouch());
                assertTrue(result.performClick());
            }
            case DECIDE_NOW, DECIDE_CURRENT, DECIDE_MISSING, DECIDE_HIDDEN -> {
                View decide = protection.findViewById(R.id.network_status_decide);
                assertTrue(decide.isShown());
                if (exit != ProtectionExit.DECIDE_CURRENT) connect(SECOND_GROUP, SECOND_AP);
                assertTrue(decide.performClick());
            }
        }
        assertTrue(protection.isFinishing());
        assertNull("Returning must reveal the list without launching another activity",
                shadowOf(protection).getNextStartedActivity());
        if (exit.decides()) {
            assertEquals(Activity.RESULT_OK, shadowOf(protection).getResultCode());
            Intent result = shadowOf(protection).getResultIntent();
            assertEquals(FIRST_AP, result.getStringExtra(NetworkListActivity.EXTRA_FOCUS_BSSID));
            if (exit == ProtectionExit.DECIDE_NOW || exit == ProtectionExit.DECIDE_HIDDEN) {
                KeepADBNetworkBlocklist.blockBssid(context, FIRST_AP);
                KeepADBNetworkBlocklist.blockBssid(context, SECOND_AP);
            }
            if (exit == ProtectionExit.DECIDE_HIDDEN) {
                KeepADBPreferences.setAppPrivacyEnabled(context, true);
            }
            shadowOf(networks).receiveResult(levelIntent, Activity.RESULT_OK, result);
        }
        detail.pause().stop().destroy();

        list.start().resume();
        ShadowLooper.idleMainLooper();
        assertFalse(networks.isFinishing());
        View target = selectedChild(root);
        if (exit == ProtectionExit.DECIDE_NOW) {
            assertEquals(describedControl(networks, FIRST_AP), target);
            assertFalse(describedControl(networks, SECOND_AP).isSelected());
            assertEquals(target, root.findFocus());
            select(root.findFocus());
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());
            View decor = dialog.getWindow().getDecorView();
            ArrayList<View> first = new ArrayList<>();
            ArrayList<View> second = new ArrayList<>();
            decor.findViewsWithText(first, FIRST_AP, View.FIND_VIEWS_WITH_TEXT);
            decor.findViewsWithText(second, SECOND_AP, View.FIND_VIEWS_WITH_TEXT);
            assertFalse(first.isEmpty());
            assertTrue(second.isEmpty());
            select(dialogButton(networks.getString(android.R.string.cancel)));
        } else if (exit == ProtectionExit.DECIDE_CURRENT) {
            assertNotNull(target);
            assertNotNull(target.findViewById(R.id.decision_trust));
            assertEquals(target, root.findFocus());
            select(root.findFocus());
            assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
            assertTrue(KeepADBNetworkBlocklist.isEmpty(context));
            assertEquals(target, root.findFocus());
            assertEquals(target.findViewById(R.id.decision_trust), target.focusSearch(View.FOCUS_DOWN));
            assertNull(shadowOf(networks).getNextStartedActivity());
        } else {
            assertNull(target);
            assertReplacementFocused(level, controls(root, label).get(0));
        }
        back(networks, header);
        assertTrue(networks.isFinishing());
        assertNull(shadowOf(networks).getNextStartedActivity());
        list.pause().stop().destroy();
    }

    private static View selectedChild(ViewGroup root) {
        View selected = null;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child.isSelected()) {
                assertNull("Only one network should be marked", selected);
                selected = child;
            }
        }
        return selected;
    }

    @Test
    public void protectionLevelOpenedDirectlyKeepsItsTopicListFallback() {
        for (boolean header : new boolean[]{false, true}) {
            Context context = RuntimeEnvironment.getApplication();
            ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class,
                    ProtectionActivity.levelIntent(context)).setup().get();
            back(protection, header);
            assertTrue(protection.isFinishing());
            Intent intent = nextActivity(protection, SettingsActivity.class);
            SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class, intent).setup().get();
            ShadowLooper.idleMainLooper();
            assertTrue(settings.topicRow("protection").isFocused());
        }
    }

    private static void back(Activity activity, boolean header) {
        if (header) {
            assertTrue(activity.findViewById(R.id.btn_back).performClick());
        } else {
            activity.onBackPressed();
        }
    }

    @Test
    @Config(qualifiers = "+night")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void focusedGroupKeepsContrastAfterDialogCancellationInDarkTheme() {
        assertFocusedGroupContrastAfterCancellation();
    }

    @Test
    @Config(qualifiers = "+notnight")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void focusedGroupKeepsContrastAfterDialogCancellationInLightTheme() {
        assertFocusedGroupContrastAfterCancellation();
    }

    private static void assertFocusedGroupContrastAfterCancellation() {
        NetworkListActivity activity = openTwoGroups();
        ViewGroup header = (ViewGroup) groupOptions(activity, FIRST_GROUP);
        assertTrue(header.requestFocusFromTouch());
        select(header);
        select(dialogButton(activity.getString(android.R.string.cancel)));
        assertTrue(header.isFocused());

        int ground = activity.getColor(R.color.ground);
        Bitmap background = draw(header.getBackground(), 160, 48, ground);
        int fill = background.getPixel(80, 24);
        TextView name = (TextView) header.getChildAt(0);
        assertContrast("Group name", name.getCurrentTextColor(), fill, 4.5);
        ImageView overflow = (ImageView) header.getChildAt(header.getChildCount() - 1);
        int icon = draw(overflow.getDrawable(), 24, 24, fill).getPixel(12, 12);
        assertContrast("Overflow icon", icon, fill, 3.0);
        assertContrast("Focus ring", background.getPixel(80, 1), ground, 3.0);
    }

    private static Bitmap draw(Drawable drawable, int width, int height, int background) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(background);
        android.graphics.Rect saved = drawable.copyBounds();
        drawable.setBounds(0, 0, width, height);
        drawable.jumpToCurrentState();
        drawable.draw(new Canvas(bitmap));
        drawable.setBounds(saved);
        return bitmap;
    }

    private static void assertContrast(String element, int foreground, int background, double minimum) {
        double ratio = ButtonContrastTest.contrastRatio(foreground, background);
        assertTrue(element + " contrast " + ratio, ratio >= minimum);
    }

    @Test @Config(qualifiers = "en-w960dp-h540dp-normal")
    public void networksRowFromProtectionLevelKeepsTheMobileNavigation() {
        NetworkListActivity networks = Robolectric.buildActivity(NetworkListActivity.class).setup().get();
        ViewGroup root = networks.findViewById(R.id.networks_root);
        String label = networks.getString(R.string.networks_level, KeepADBForceNotice.levelLabel(networks));
        assertTrue(controls(root, label).get(0).performClick());
        ProtectionActivity level = Robolectric.buildActivity(ProtectionActivity.class,
                nextActivity(networks, ProtectionActivity.class)).setup().get();
        assertTrue(level.findViewById(R.id.network_networks_row).performClick());
        nextActivity(level, NetworkListActivity.class);
        assertFalse(level.isFinishing());
    }

    @Test public void groupOptionsKeepFocusAfterChangesAndCancellation() {
        NetworkListActivity activity = openTwoGroups();
        for (String group : new String[]{SECOND_GROUP, FIRST_GROUP}) {
            View header = groupOptions(activity, group);
            assertTrue(header.requestFocusFromTouch());
            select(header);
            select(dialogButton(activity.getString(android.R.string.cancel)));
            assertTrue(header.isFocused());
            assertFalse(KeepADBNetworkBlocklist.isSsidBlocked(activity, group));
            assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());

            select(header);
            select(dialogButton(activity.getString(R.string.network_decision_block_name, group)));
            View blocked = groupOptions(activity, group);
            assertReplacementFocused(header, blocked);
            assertTrue(KeepADBNetworkBlocklist.isSsidBlocked(activity, group));
            assertEquals(group.equals(FIRST_GROUP),
                    KeepADBNetworkBlocklist.isSsidBlocked(activity, FIRST_GROUP));
            assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        }
    }

    @Test public void aRemovedAccessPointReturnsFocusToItsSurvivingGroup() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBTrustedNetwork.addBssid(context, "02:00:00:00:02:02", null, SECOND_GROUP);
        NetworkListActivity activity = openTwoGroups();
        View row = describedControl(activity, SECOND_AP.toUpperCase(Locale.ROOT));
        assertTrue(row.requestFocusFromTouch());
        select(row);
        select(dialogButton(activity.getString(R.string.networks_action_untrust)));
        assertReplacementFocused(row, groupOptions(activity, SECOND_GROUP));
        assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());
    }

    private static NetworkListActivity openTwoGroups() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        KeepADBTrustedNetwork.addBssid(context, FIRST_AP, null, FIRST_GROUP);
        KeepADBTrustedNetwork.addBssid(context, SECOND_AP, null, SECOND_GROUP);
        return Robolectric.buildActivity(NetworkListActivity.class).setup().get();
    }

    private static View groupOptions(NetworkListActivity activity, String group) {
        return describedControl(activity, activity.getString(R.string.networks_a11y_group_options, group));
    }

    private static View describedControl(NetworkListActivity activity, String description) {
        ViewGroup root = activity.findViewById(R.id.networks_root);
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child.isClickable() && child.getContentDescription() != null
                    && child.getContentDescription().toString().contains(description)) return child;
        }
        throw new AssertionError("Control missing: " + description);
    }

    private static View dialogButton(String label) {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());
        ArrayList<View> matches = new ArrayList<>();
        dialog.getWindow().getDecorView().findViewsWithText(matches, label, View.FIND_VIEWS_WITH_TEXT);
        for (View match : matches) {
            if (match instanceof Button button && label.contentEquals(button.getText())) return button;
        }
        throw new AssertionError("Dialog button missing: " + label);
    }

    private static void connect(String ssid, String bssid) {
        WifiManager wifi = RuntimeEnvironment.getApplication().getSystemService(WifiManager.class);
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID(ssid);
        shadowOf(info).setBSSID(bssid);
        shadowOf(wifi).setConnectionInfo(info);
    }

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
