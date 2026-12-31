package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import org.junit.After;
import org.junit.Before;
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

/**
 * #959: every way into the former Network card of Settings (focus extras, warning actions, home
 * lines and buttons, the force-mode notice, the widget, the Wi-Fi networks list) opens the
 * Protection page at the right section. One test per entry; each one runs the intent the sender
 * really builds, resolves it through the manifest and starts the page with it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ProtectionEntryPointsTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();

    @Before
    public void setUp() {
        shadowOf((android.app.Application) context).grantPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        prefs().edit().clear().commit();
        KeepADBForceMode.resetForTesting();
        KeepADBForceMode.setClockForTesting(new KeepADBForceTestSupport.TestClock());
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
    }

    @After
    public void tearDown() {
        prefs().edit().clear().commit();
        KeepADBForceMode.resetForTesting();
        KeepADB.resetForTesting();
    }

    // --- the page itself ------------------------------------------------------------------------------

    @Test
    public void thePageIsDeclaredInTheManifestAndNotExported() {
        Intent intent = ProtectionActivity.intent(context);
        assertNotNull("The page must resolve through the manifest",
                context.getPackageManager().resolveActivity(intent, 0));
        assertFalse(context.getPackageManager().resolveActivity(intent, 0).activityInfo.exported);
    }

    @Test
    public void withoutAnExtraThePageOpensAtItsTopAndFocusesNothing() {
        ProtectionActivity page = start(ProtectionActivity.intent(context));

        assertFalse(page.getIntent().hasExtra(ProtectionActivity.EXTRA_FOCUS_LEVEL));
        assertFalse(page.getIntent().hasExtra(ProtectionActivity.EXTRA_FOCUS_FORCE));
        assertNull("Nothing is focused by default", page.getCurrentFocus());
    }

    @Test
    public void theLevelExtraBringsTheStoredLevelIntoFocusAndIsConsumed() {
        ProtectionActivity page = start(ProtectionActivity.levelIntent(context));

        assertTrue("The stored level's card takes the focus", storedLevelCard(page).hasFocus());
        assertFalse(page.getIntent().hasExtra(ProtectionActivity.EXTRA_FOCUS_LEVEL));
    }

    @Test
    public void lateWindowFocusRestoresTheLevelOnceAndThenLeavesTheUserAlone() {
        ActivityController<ProtectionActivity> controller = Robolectric.buildActivity(
                ProtectionActivity.class, ProtectionActivity.levelIntent(context)).setup();
        ProtectionActivity page = controller.get();
        controller.windowFocusChanged(false);
        ShadowLooper.idleMainLooper();
        View level = storedLevelCard(page);
        level.clearFocus();
        assertFalse(level.hasFocus());
        controller.windowFocusChanged(true);
        ShadowLooper.idleMainLooper();
        assertTrue("A late window focus must restore the level card", level.hasFocus());

        View other = page.findViewById(R.id.network_networks_row);
        other.setFocusable(true);
        assertTrue(other.requestFocusFromTouch());
        controller.windowFocusChanged(false);
        controller.windowFocusChanged(true);
        ShadowLooper.idleMainLooper();
        assertTrue("A later window focus must not pull the user back", other.hasFocus());
        controller.pause().stop().destroy();
    }

    @Test
    public void theForceExtraLeadsToTheButtonThatFitsTheState() {
        assertForwardsToForce(ProtectionActivity.forceIntent(context));
        assertForceFocused(new Intent(context, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_FOCUS_FORCE, true));

        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        assertForwardsToForce(ProtectionActivity.forceIntent(context));
    }

    // --- the senders ------------------------------------------------------------------------------------

    @Test
    public void theHomeKeepAliveLineLeadsToTheLevel() {
        MainActivity home = Robolectric.buildActivity(MainActivity.class).setup().get();
        home.findViewById(R.id.keep_alive_subtext).performClick();

        assertOpensPage(shadowOf(home).getNextStartedActivity(),
                ProtectionActivity.EXTRA_FOCUS_LEVEL);
    }

    @Test
    public void theHomeForceCardsSettingsButtonLeadsToTheForceRow() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        MainActivity home = Robolectric.buildActivity(MainActivity.class).setup().get();
        home.findViewById(R.id.btn_force_settings).performClick();

        assertOpensPage(shadowOf(home).getNextStartedActivity(),
                ProtectionActivity.EXTRA_FOCUS_FORCE);
    }

    @Test
    public void theReviewActionOfTheForceWarningLeadsToTheForceRow() {
        assertOpensPage(KeepADBWarningState.reviewIntent(context,
                KeepADBWarningState.Reason.FORCE_MODE), ProtectionActivity.EXTRA_FOCUS_FORCE);
    }

    @Test
    public void theReviewActionOfTheAllWifiWarningLeadsToTheLevel() {
        assertOpensPage(KeepADBWarningState.reviewIntent(context,
                KeepADBWarningState.Reason.PROTECTION_ALL_WIFI),
                ProtectionActivity.EXTRA_FOCUS_LEVEL);
    }

    @Test
    public void theForceExpiryNoticeLeadsToTheForceRow() {
        Intent tap = KeepADBForceNotice.focusForceIntent(context);
        assertEquals("No detour over the Protection page", SettingsActivity.class.getName(),
                tap.getComponent().getClassName());
        assertEquals("keep_alive.force", SettingsNavigation.destination(tap));
        assertEquals("A notification needs a task, and reuses an open page",
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP, tap.getFlags());
        assertForceFocused(tap);
    }

    /** A notification of an older version still leads to the Protection page. */
    @Test
    public void theFormerForceIntentIsForwardedBeforeThePageIsBuilt() {
        ActivityController<ProtectionActivity> controller = Robolectric.buildActivity(
                ProtectionActivity.class, ProtectionActivity.forceIntent(context)).create();
        ProtectionActivity page = controller.get();
        assertTrue(page.isFinishing());
        assertNull("Nothing is drawn", page.findViewById(R.id.protection_scroll));
        Intent forwarded = shadowOf(page).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(), forwarded.getComponent().getClassName());
        assertEquals("keep_alive.force", SettingsNavigation.destination(forwarded));
        assertEquals("Reuses the Settings below this page",
                Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_PREVIOUS_IS_TOP,
                forwarded.getFlags());
        controller.destroy(); // Android goes straight there after finish() in onCreate
    }

    @Test
    public void theWidgetsNetworkTapLeadsToTheLevel() {
        PendingIntent pending = KeepADBWidgetActions.openNetwork(context);
        assertTrue(shadowOf(pending).isActivityIntent());

        assertOpensPage(shadowOf(pending).getSavedIntent(), ProtectionActivity.EXTRA_FOCUS_LEVEL);
    }

    @Test
    public void theSettingsRowLeadsToTheTopOfThePage() {
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settings.topicRow("protection").performClick();

        Intent opened = shadowOf(settings).getNextStartedActivity();
        assertOpensPage(opened, null);
    }

    @Test
    public void theLevelRowOfTheWifiNetworksListLeadsToTheLevel() {
        NetworkListActivity list = Robolectric.buildActivity(NetworkListActivity.class,
                NetworkListActivity.intent(context)).setup().get();
        ShadowLooper.idleMainLooper();
        View row = findClickableWithText(list.getWindow().getDecorView(),
                context.getString(R.string.networks_level, KeepADBForceNotice.levelLabel(context)));
        assertNotNull("The list shows the level as a row", row);

        row.performClick();

        assertOpensPage(shadowOf(list).getNextStartedActivity(),
                ProtectionActivity.EXTRA_FOCUS_LEVEL);
    }

    @Test
    public void theBackgroundDialogsChooseLevelButtonScrollsToTheLevelInsteadOfOpeningTheAssistant() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        ProtectionActivity page = start(ProtectionActivity.intent(context));
        page.findViewById(R.id.settings_background_location_button).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertNull("Nothing is focused before the choice", page.getCurrentFocus());

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        ShadowLooper.idleMainLooper();

        assertNull("The level is chosen on this page: the assistant does not open",
                shadowOf(page).getNextStartedActivity());
        assertTrue("The level section takes the focus", storedLevelCard(page).hasFocus());
    }

    // --- what an older version may still have posted ----------------------------------------------

    /**
     * #959: a notification or shortcut of an older version still carries the extras of the former
     * card on {@link SettingsActivity}. Each one is forwarded to the page at the same section, and
     * used up, so it does not open the page a second time.
     */
    @Test
    public void theFormerSettingsExtrasAreForwardedToTheSameSectionOfThePage() {
        assertForwarded(SettingsActivity.EXTRA_FOCUS_NETWORK, ProtectionActivity.EXTRA_FOCUS_LEVEL);
        // #1444: the former card's first section, the current network, is the exact destination now.
        assertForwarded(SettingsActivity.EXTRA_FOCUS_NETWORK_CARD, null,
                R.id.settings_network_status_panel);
    }

    private void assertForwarded(String formerExtra, String expectedExtra) {
        assertForwarded(formerExtra, expectedExtra, 0);
    }

    private void assertForwarded(String formerExtra, String expectedExtra, int focused) {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(
                SettingsActivity.class,
                new Intent(context, SettingsActivity.class).putExtra(formerExtra, true)).setup();
        SettingsActivity settings = controller.get();

        Intent forwarded = shadowOf(settings).getNextStartedActivity();
        assertOpensPage(forwarded, expectedExtra, focused);
        assertFalse("The former extra is used up", settings.getIntent().hasExtra(formerExtra));
        assertNull("... and forwards once only", shadowOf(settings).getNextStartedActivity());
        controller.pause().stop().destroy();
    }

    /** #1442/#1444: a search result lands on its control, once, and changes nothing. */
    @Test
    public void aCatalogDestinationFocusesItsControlWithoutUsingIt() {
        start(ProtectionActivity.intent(context)); // the first visit stores the default level
        java.util.Map<String, ?> before = new java.util.HashMap<>(prefs().getAll());
        for (String id : new String[] {"protection.current_network", "protection.background",
                "protection.untrusted_shutdown", "protection.open_network_shutdown",
                "protection.security_check", "protection.level"}) {
            de.hohnepeople.keepadb.catalog.Catalog.Entry entry =
                    KeepADBSettingsCatalog.CATALOG.entry(id);
            Intent intent = entry.page.intent(context)
                    .putExtra(SettingsNavigation.EXTRA_DESTINATION, id);
            ActivityController<ProtectionActivity> controller =
                    Robolectric.buildActivity(ProtectionActivity.class, intent).setup();
            ShadowLooper.idleMainLooper();
            ProtectionActivity page = controller.get();
            View target = id.equals("protection.level")
                    ? storedLevelCard(page) : page.findViewById(entry.anchorId);
            assertTrue(id, target.isFocused());
            controller.pause().stop().destroy();
        }
        assertEquals(before, prefs().getAll());
    }

    // --- helpers ----------------------------------------------------------------------------------------

    /** The intent resolves to the page, names the expected section (or none) and starts it. */
    private void assertOpensPage(Intent intent, String expectedExtra) {
        assertOpensPage(intent, expectedExtra, 0);
    }

    private void assertOpensPage(Intent intent, String expectedExtra, int focused) {
        assertNotNull("The entry must start something", intent);
        assertEquals(ProtectionActivity.class.getName(), intent.getComponent().getClassName());
        assertNotNull("... which resolves through the manifest",
                context.getPackageManager().resolveActivity(intent, 0));
        for (String extra : new String[] {ProtectionActivity.EXTRA_FOCUS_LEVEL,
                ProtectionActivity.EXTRA_FOCUS_FORCE}) {
            assertEquals("Section extra " + extra, extra.equals(expectedExtra),
                    intent.getBooleanExtra(extra, false));
        }
        if (ProtectionActivity.EXTRA_FOCUS_FORCE.equals(expectedExtra)) {
            assertForwardsToForce(intent);
            return;
        }
        ActivityController<ProtectionActivity> controller =
                Robolectric.buildActivity(ProtectionActivity.class, intent).setup();
        ShadowLooper.idleMainLooper();
        ProtectionActivity page = controller.get();
        if (ProtectionActivity.EXTRA_FOCUS_LEVEL.equals(expectedExtra)) {
            assertTrue("The level is focused", storedLevelCard(page).hasFocus());
        } else if (focused != 0) {
            assertTrue("The section is focused", page.findViewById(focused).isFocused());
        } else {
            assertNull("No section is focused", page.getCurrentFocus());
        }
        controller.pause().stop().destroy();
    }

    /**
     * #1441: the page hands over to the force mode on the Keep-Alive page and is gone itself:
     * after finish() in onCreate Android goes straight to onDestroy.
     */
    private void assertForwardsToForce(Intent intent) {
        ActivityController<ProtectionActivity> controller =
                Robolectric.buildActivity(ProtectionActivity.class, intent).create();
        assertTrue(controller.get().isFinishing());
        assertForceFocused(shadowOf(controller.get()).getNextStartedActivity());
        controller.destroy();
    }

    private void assertForceFocused(Intent intent) {
        SettingsActivity settings =
                Robolectric.buildActivity(SettingsActivity.class, intent).setup().get();
        ShadowLooper.idleMainLooper();
        assertEquals("keep_alive", settings.currentTopic());
        assertNull(shadowOf(settings).getNextStartedActivity());
        assertTrue("The force row is focused", settings.findViewById(
                KeepADBForceMode.isActive(context) ? R.id.settings_force_end
                        : R.id.settings_force_activate).hasFocus());
    }

    private ProtectionActivity start(Intent intent) {
        ProtectionActivity page =
                Robolectric.buildActivity(ProtectionActivity.class, intent).setup().get();
        ShadowLooper.idleMainLooper();
        return page;
    }

    /** The card of the stored protection level on the page. */
    private View storedLevelCard(ProtectionActivity page) {
        android.view.ViewGroup options = page.findViewById(R.id.protection_level_options);
        KeepADBTrustedNetwork.ProtectionLevel stored = KeepADBTrustedNetwork.getProtectionLevel(page);
        int index = stored == KeepADBTrustedNetwork.ProtectionLevel.LEGACY_ALL_WIFI ? 0
                : stored == KeepADBTrustedNetwork.ProtectionLevel.LEGACY_NAME_LIST ? 1
                : stored == KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY ? 2 : 3;
        View card = options.getChildAt(index);
        assertEquals("The stored level's card is shown", View.VISIBLE, card.getVisibility());
        return card;
    }

    private static View findClickableWithText(View view, String text) {
        if (view instanceof android.widget.TextView && view.isClickable()
                && text.contentEquals(((android.widget.TextView) view).getText())) {
            return view;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findClickableWithText(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private android.content.SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }
}
