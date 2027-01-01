package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowWifiInfo;

import de.hohnepeople.keepadb.ui.KeepADBSwitchRow;

/** #1467, AK-04: the setup through its real screens: answers, leaving, resuming, preview, result. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h800dp-mdpi")
public class SetupActivityTest {
    private static final String KITCHEN = "aa:bb:cc:11:22:33";
    private static final String GARDEN = "aa:bb:cc:44:55:66";

    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    private final List<ActivityController<?>> controllers = new ArrayList<>();
    private Application context;
    private KeepADBFakeSettingsGateway wifiAdb;
    private OnboardingActivity setup;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.prefs(context).edit().clear().commit();
        KeepADB.resetForTesting();
        KeepADBTimer.resetForTesting();
        wifiAdb = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(wifiAdb);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS,
                Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_FINE_LOCATION);
        connectTo("Home", KITCHEN);
    }

    @After
    public void tearDown() {
        for (int i = controllers.size() - 1; i >= 0; i--) {
            try {
                controllers.get(i).pause().stop().destroy();
            } catch (RuntimeException ignored) {
                // Already finished.
            }
        }
        KeepADBPreferences.prefs(context).edit().clear().commit();
        KeepADB.resetForTesting();
        KeepADBTimer.resetForTesting();
    }

    // ---- First screen and help ------------------------------------------------------------------------------

    @Test
    public void theFirstScreenShowsEveryWayAndChangesNothing() {
        open();
        Map<String, ?> before = settings();
        for (SetupGoal goal : SetupGoal.values()) assertTrue(goal.name(), view(goal).isShown());
        assertTrue(view(SetupPage.HELP).isShown());
        assertTrue(view("restore").isShown());
        assertFalse("a tap on a purpose is the way on", next().isShown());

        setup.onBackPressed();
        assertTrue(setup.isFinishing());
        assertEquals(before, settings());
        assertNull("no purpose, nothing to resume", SetupDraft.load(context));
    }

    @Test
    public void helpNeedsAtMostTwoQuestionsAndBackLeadsOut() {
        open();
        tap(SetupPage.HELP);
        assertNotNull(view(SetupGoal.LOCAL_APP));
        assertNotNull(view(SetupGoal.AUTOMATE));
        tap(SetupPage.HELP_COMPUTER);
        setup.onBackPressed();
        setup.onBackPressed();
        assertNotNull(view(SetupGoal.ONLY));
        tap(SetupPage.HELP);
        tap(SetupPage.HELP_COMPUTER);
        tap(SetupGoal.PC);
        assertTitle(R.string.purpose_paired_title);
    }

    // ---- Only Wifi-ADB (E-4) ----------------------------------------------------------------------------------

    @Test
    public void onlyWifiAdbStartsWithoutPreview() {
        open();
        tap(SetupGoal.ONLY);
        assertTitle(R.string.onboarding_summary_title);
        assertEquals(List.of(true), wifiAdb.writes);
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertShows(R.string.purpose_start_now);
    }

    @Test
    public void onlyWifiAdbAsksForTheOnePermissionAndSkippingEndsWithoutStart() {
        shadowOf(context).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        open();
        tap(SetupGoal.ONLY);
        assertTitle(R.string.onboarding_permissions_title);
        assertShows(R.string.onboarding_perm_system_title);
        assertHidden(R.string.onboarding_perm_battery_title);
        assertHidden(R.string.onboarding_perm_location_title);

        next().performClick();
        assertTitle(R.string.onboarding_summary_title_incomplete);
        assertShows(R.string.purpose_start_no_reason, text(R.string.purpose_reason_permission));
        assertTrue(wifiAdb.writes.isEmpty());

        // #1331: the result names the blocker, leads to it and follows the grant.
        tap(SetupPage.PERMISSIONS);
        assertEquals(KeepADBOnboarding.Step.PERMISSIONS.id, shadowOf(setup).getNextStartedActivity()
                .getStringExtra(OnboardingActivity.EXTRA_STEP));
        shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        setup.onWindowFocusChanged(true);
        assertTitle(R.string.onboarding_summary_title);
        assertNull(view(SetupPage.PERMISSIONS));
        assertTrue("a grant alone starts nothing", wifiAdb.writes.isEmpty());
    }

    /** #1331: a grant from a computer or from the self-pairing run arrives without a pause. */
    @Test
    public void thePreviewFollowsAGrantThatArrivesWithoutAPause() {
        for (boolean selfPaired : new boolean[] {false, true}) {
            shadowOf(context).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
            open();
            SetupWalk.take(setup, SetupGoal.PC, SetupDraft.Paired.YES, SetupGoal.Session.MANUAL, null);
            assertTitle(R.string.purpose_preview_title);
            assertShows(R.string.purpose_missing_system);

            shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
            if (selfPaired) {
                KeepADBSelfPairService.publishForTesting(new KeepADBSelfPairService.Status(
                        KeepADBSelfPairService.Phase.DONE, null,
                        KeepADBSelfPairService.Cleanup.LEFT_ON));
                shadowOf(android.os.Looper.getMainLooper()).idle();
            } else {
                setup.onWindowFocusChanged(true);
            }
            assertHidden(R.string.purpose_missing_system);
            assertShows(R.string.purpose_start_now);
            assertTrue(wifiAdb.writes.isEmpty());
        }
        KeepADBSelfPairService.publishForTesting(new KeepADBSelfPairService.Status(
                KeepADBSelfPairService.Phase.IDLE, null, KeepADBSelfPairService.Cleanup.LEFT_ON));
    }

    @Test
    public void activeKeepAliveIsExplainedBeforeTheStart() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        open();
        tap(SetupGoal.ONLY);
        assertTitle(R.string.purpose_keep_alive_note_title);
        assertTrue(wifiAdb.writes.isEmpty());
        assertEquals(text(R.string.purpose_change_start), next().getText().toString());
        next().performClick();
        assertEquals(List.of(true), wifiAdb.writes);
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
    }

    // ---- Questions, back, rotation --------------------------------------------------------------------------

    @Test
    public void aQuestionWithoutDefaultNeedsAnAnswerAndNothingIsWrittenBeforeApply() {
        open();
        Map<String, ?> before = settings();
        tap(SetupGoal.PC);
        assertFalse(next().isEnabled());
        answer(SetupDraft.Paired.YES);
        assertTitle(R.string.purpose_session_title);
        assertFalse(next().isEnabled());
        answer(SetupGoal.Session.TIMER);
        answer(KeepADBTimer.Duration.MINUTES_30);
        assertTitle(R.string.purpose_preview_title);
        assertEquals(before, settings());
        assertTrue(wifiAdb.writes.isEmpty());

        // Back to the first question and forward again: the answers are still there.
        setup.onBackPressed();
        setup.onBackPressed();
        setup.onBackPressed();
        assertTitle(R.string.purpose_paired_title);
        assertTrue(next().isEnabled());

        // Another end of the session has other pages.
        next().performClick();
        answer(SetupGoal.Session.MANUAL);
        assertTitle(R.string.purpose_preview_title);
        next().performClick();
        assertEquals(List.of(true), wifiAdb.writes);
        assertEquals("the timer was no longer chosen", KeepADBTimer.Duration.DEFAULT,
                KeepADBPreferences.getTimerDefaultDuration(context));
    }

    @Test
    public void recreationKeepsPageAnswersAndExclusionsAndNeverAppliesTwice() {
        open();
        tap(SetupGoal.PC);
        answer(SetupDraft.Paired.YES);
        answer(SetupGoal.Session.MANUAL);
        change("shortcut:copy_command").performClick();
        recreate();
        assertTitle(R.string.purpose_preview_title);
        assertFalse(change("shortcut:copy_command").isChecked());
        assertTrue(change("start").isChecked());

        next().performClick();
        assertEquals(List.of(true), wifiAdb.writes);
        assertNull("the excluded shortcut left the selection alone",
                KeepADBPreferences.getHomeShortcuts(context));
        recreate();
        assertTitle(R.string.onboarding_summary_title);
        assertShows(R.string.purpose_start_now);
        assertEquals(List.of(true), wifiAdb.writes);
        assertNull(SetupDraft.load(context));
    }

    // ---- Leaving, resuming, discarding (E-6) --------------------------------------------------------------------

    @Test
    public void leavingKeepsTheAnswersAndHomeContinuesWithoutStarting() {
        open();
        tap(SetupGoal.PC);
        answer(SetupDraft.Paired.NO);
        answer(SetupGoal.Session.MANUAL);
        setup.findViewById(R.id.onboarding_close).performClick();
        assertTrue(setup.isFinishing());
        assertTrue(wifiAdb.writes.isEmpty());

        MainActivity home = home();
        assertTrue(allText(home).contains(text(R.string.purpose_resume_body,
                text(R.string.purpose_goal_pc_title))));
        button(home, R.string.purpose_resume_action).performClick();
        Intent resume = shadowOf(home).getNextStartedActivity();
        setup = start(resume);
        assertTitle(R.string.purpose_preview_title);
        assertEquals(SetupDraft.Paired.NO, SetupDraft.load(context).paired);
        assertTrue("continuing starts nothing", wifiAdb.writes.isEmpty());
    }

    @Test
    public void resumingOnlyWifiAdbDoesNotStartItEvenIfThePermissionArrived() {
        shadowOf(context).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        open();
        tap(SetupGoal.ONLY);
        setup.findViewById(R.id.onboarding_close).performClick();
        shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        setup = start(OnboardingActivity.resumeIntent(context));
        assertTrue(wifiAdb.writes.isEmpty());
        assertFalse(setup.isFinishing());
    }

    @Test
    public void discardingRemovesTheDraftAndChangesNothing() {
        open();
        tap(SetupGoal.REACHABLE);
        setup.findViewById(R.id.onboarding_close).performClick();
        MainActivity home = home();
        Map<String, ?> before = settings();
        button(home, R.string.purpose_resume_discard).performClick();
        assertNull(SetupDraft.load(context));
        assertFalse(allText(home).contains(text(R.string.purpose_resume_title)));
        assertEquals(before, settings());
        assertTrue(wifiAdb.writes.isEmpty());
    }

    @Test
    public void theSamePurposeKeepsItsAnswersAndAnotherStartsFresh() {
        open();
        tap(SetupGoal.PC);
        answer(SetupDraft.Paired.UNSURE);
        setup.onBackPressed();
        setup.onBackPressed();
        tap(SetupGoal.PC);
        assertTrue("still answered", next().isEnabled());
        setup.onBackPressed();
        tap(SetupGoal.DEVELOP);
        assertFalse(next().isEnabled());
        assertEquals(SetupGoal.Session.MANUAL, SetupDraft.load(context).session);
    }

    // ---- Trust (E-5) --------------------------------------------------------------------------------------------

    @Test
    public void trustIsNeverPreselectedAndOnlyAppliedFromThePreview() {
        openTrust();
        assertFalse(next().isEnabled());
        assertTrue(allText(setup).contains("Home"));
        answer(true);
        assertTitle(R.string.purpose_preview_title);
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        next().performClick();
        assertEquals(KITCHEN, KeepADBTrustedNetwork.getEntries(context).get(0).bssid);
        assertEquals(List.of(true), wifiAdb.writes);
    }

    @Test
    public void decidingLaterTrustsNothingAndTheWifiThatChangedIsAskedAgain() {
        openTrust();
        answer(false);
        setup.onBackPressed();
        assertTrue(next().isEnabled());
        connectTo("Cafe", GARDEN);
        setup.onWindowFocusChanged(true);
        assertTrue(allText(setup).contains("Cafe"));
        assertFalse(next().isEnabled());
        answer(false);
        next().performClick();
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertTrue(wifiAdb.writes.isEmpty());
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
    }

    @Test
    public void appPrivacyHidesTheNameUntilShow() {
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        openTrust();
        assertFalse(allText(setup).contains("Home"));
        button(setup, R.string.networks_hidden_show).performClick();
        assertTrue(allText(setup).contains("Home"));
        setup.onBackPressed();
        next().performClick();
        assertFalse("masked again after leaving the page", allText(setup).contains("Home"));
        answer(true);
        assertFalse("the preview does not inherit the reveal",
                change("trust").getContentDescription().toString().contains("Home"));
    }

    // ---- Permissions (E-2) and the preview (E-3) -----------------------------------------------------------------

    @Test
    public void skippedPermissionsAreNamedWithTheirConsequence() {
        shadowOf(context).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        open();
        tap(SetupGoal.REACHABLE);
        next().performClick(); // the level of a new installation is preselected
        assertTitle(R.string.onboarding_permissions_title);
        assertHidden(R.string.onboarding_perm_system_title);
        assertShows(R.string.onboarding_perm_location_title);
        assertShows(R.string.onboarding_perm_battery_title);
        assertTrue("skipping never blocks", next().isEnabled());

        // A grant keeps the row, now as done.
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        setup.onRequestPermissionsResult(OnboardingPermissions.REQUEST_LOCATION, new String[0], new int[0]);
        assertShows(R.string.onboarding_perm_location_title);

        next().performClick();
        answer(false);
        assertShows(R.string.purpose_missing_battery);
        assertHidden(R.string.purpose_missing_location);
    }

    @Test
    public void thePreviewSaysWhetherItStartsAndFollowsTheSwitches() {
        openTrust();
        answer(true);
        TextView notice = setup.findViewById(R.id.setup_start_notice);
        assertEquals(text(R.string.purpose_start_now), notice.getText().toString());
        change("trust").performClick();
        assertTrue(notice.getText().toString().startsWith(text(R.string.purpose_start_no_reason,
                text(R.string.overview_reason_untrusted))));
        assertFalse(change("start").isEnabled());
        change("trust").performClick();
        assertTrue(change("start").isEnabled());
    }

    @Test
    public void applyShowsAChangedPreviewFirst() {
        open();
        tap(SetupGoal.PC);
        answer(SetupDraft.Paired.YES);
        answer(SetupGoal.Session.MANUAL);
        change("shortcut:copy_command").performClick(); // the user's own change needs no second look
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        next().performClick();
        assertTitle(R.string.purpose_preview_title);
        assertNotNull("the new difference is shown before anything is written", change("keep_alive"));
        assertTrue(wifiAdb.writes.isEmpty());
        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
    }

    // ---- Results, the offer on Home (E-1) and the instructions -------------------------------------------------------

    @Test
    public void afterTheFirstPairingHomeOffersTheShortcutsOnce() {
        open();
        tap(SetupGoal.PC);
        answer(SetupDraft.Paired.NO);
        answer(SetupGoal.Session.MANUAL);
        next().performClick();
        assertShows(R.string.purpose_next_pair);
        assertFalse("nothing to offer before pairing was tried",
                allText(home()).contains(text(R.string.purpose_offer_title)));

        setup.findViewById(R.id.onboarding_connect_help).performClick();
        MainActivity home = home();
        assertTrue(allText(home).contains(text(R.string.purpose_offer_title)));
        assertEquals("only on acceptance", List.of(HomeShortcut.TIMER, HomeShortcut.PROTECTION,
                HomeShortcut.PAIR_PC), HomeShortcuts.selected(context));
        button(home, R.string.purpose_offer_accept).performClick();
        assertEquals(List.of(HomeShortcut.COPY_COMMAND, HomeShortcut.TIMER, HomeShortcut.PROTECTION),
                HomeShortcuts.selected(context));
        assertFalse(allText(home()).contains(text(R.string.purpose_offer_title)));
    }

    @Test
    public void decliningTheOfferKeepsTheOwnShortcuts() {
        KeepADBPreferences.setHomeShortcuts(context, "webhook");
        SetupShortcutOffer.arm(context, SetupGoal.DEVELOP);
        SetupShortcutOffer.onConnectHelpShown(context);
        MainActivity home = home();
        button(home, R.string.purpose_offer_decline).performClick();
        assertEquals("webhook", KeepADBPreferences.getHomeShortcuts(context));
        assertFalse(allText(home).contains(text(R.string.purpose_offer_title)));
    }

    @Test
    public void automateLeadsToTheChosenIntegrationAndStartsNothing() {
        shadowOf(context.getPackageManager()).setAutoRevokeWhitelisted(true);
        open();
        tap(SetupGoal.AUTOMATE);
        answer(SetupGoal.Integration.APP);
        next().performClick();
        button(setup, R.string.settings_automation_title).performClick();
        assertEquals(SettingsActivity.class.getName(),
                shadowOf(setup).getNextStartedActivity().getComponent().getClassName());
        assertTrue(wifiAdb.writes.isEmpty());
    }

    @Test
    public void theInstructionsOfALocalAppOpenAgainFromTheirShortcut() {
        open();
        tap(SetupGoal.LOCAL_APP);
        next().performClick();
        next().performClick();
        assertShows(R.string.purpose_guide_pair);
        assertEquals(HomeShortcut.APP_GUIDE, HomeShortcuts.selected(context).get(0));

        HomeShortcut.APP_GUIDE.command(setup, () -> { }).run();
        setup = start(shadowOf(setup).getNextStartedActivity());
        assertShows(R.string.purpose_guide_pair);
        next().performClick();
        assertTrue(setup.isFinishing());
    }

    // ---- Helpers -----------------------------------------------------------------------------------------------------

    private void open() {
        setup = start(OnboardingActivity.fullIntent(context));
    }

    /** Keep the device reachable, up to the question about the Wi-Fi. */
    private void openTrust() {
        open();
        tap(SetupGoal.REACHABLE);
        next().performClick();
        next().performClick();
        assertTitle(R.string.network_decision_title);
    }

    private OnboardingActivity start(Intent intent) {
        ActivityController<OnboardingActivity> controller =
                Robolectric.buildActivity(OnboardingActivity.class, intent).setup();
        controllers.add(controller);
        return controller.get();
    }

    private MainActivity home() {
        ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(controller);
        return controller.get();
    }

    private void recreate() {
        Bundle state = new Bundle();
        ActivityController<?> old = controllers.remove(controllers.size() - 1);
        old.pause().saveInstanceState(state).stop().destroy();
        ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                OnboardingActivity.class, OnboardingActivity.fullIntent(context)).setup(state);
        controllers.add(controller);
        setup = controller.get();
    }

    private View view(Object tag) {
        return setup.findViewById(R.id.onboarding_page_content).findViewWithTag(tag);
    }

    private KeepADBSwitchRow change(String id) {
        return (KeepADBSwitchRow) view(id);
    }

    private void tap(Object tag) {
        assertNotNull(String.valueOf(tag), view(tag));
        view(tag).performClick();
    }

    private void answer(Object value) {
        tap(value);
        next().performClick();
    }

    private Button next() {
        return setup.findViewById(R.id.onboarding_next);
    }

    private void assertTitle(int res) {
        assertEquals(text(res),
                ((TextView) setup.findViewById(R.id.onboarding_page_title)).getText().toString());
    }

    private void assertShows(int res, Object... args) {
        assertTrue(allText(setup), allText(setup).contains(text(res, args)));
    }

    private void assertHidden(int res) {
        assertFalse(allText(setup), allText(setup).contains(text(res)));
    }

    private Button button(Activity activity, int label) {
        ArrayList<View> found = new ArrayList<>();
        activity.findViewById(android.R.id.content)
                .findViewsWithText(found, text(label), View.FIND_VIEWS_WITH_TEXT);
        for (View view : found) {
            if (view instanceof Button && ((Button) view).getText().toString().equals(text(label))) {
                return (Button) view;
            }
        }
        throw new AssertionError("no button " + text(label));
    }

    private static String allText(Activity activity) {
        StringBuilder all = new StringBuilder();
        collect(activity.findViewById(android.R.id.content), all);
        return all.toString();
    }

    private static void collect(View view, StringBuilder into) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView) into.append(((TextView) view).getText()).append('\n');
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), into);
        }
    }

    /** Every stored setting; not the setup's own draft and the bookkeeping around it. */
    private Map<String, ?> settings() {
        KeepADBTrustedNetwork.getMode(context); // stores its default on the first read
        Map<String, Object> all = new TreeMap<>(KeepADBPreferences.prefs(context).getAll());
        all.keySet().removeIf(key -> key.startsWith("setup_") || key.startsWith("onboarding_")
                || key.startsWith("warnings_"));
        return all;
    }

    private String text(int res, Object... args) {
        return context.getString(res, args);
    }

    private void connectTo(String ssid, String bssid) {
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID(ssid);
        shadowOf(info).setBSSID(bssid);
        shadowOf((WifiManager) context.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(info);
    }
}
