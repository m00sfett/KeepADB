package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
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
    public void rotationKeepsFocusOnTheChosenStartRow() {
        open();
        View chosen = view(SetupGoal.AUTOMATE);
        assertTrue(chosen.requestFocus());
        android.os.Bundle state = new android.os.Bundle();
        setup.onSaveInstanceState(state);
        OnboardingActivity restored = Robolectric.buildActivity(OnboardingActivity.class,
                OnboardingActivity.fullIntent(context)).setup(state).get();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(restored.findViewById(R.id.onboarding_page_content).findViewWithTag(SetupGoal.AUTOMATE).isFocused());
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
        assertShows(R.string.home_state_on);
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
        assertShows(R.string.purpose_done_no_start, text(R.string.purpose_reason_permission));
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
        assertShows(R.string.home_state_on);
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

    /** The process died in the middle of the very first setup, which was never closed. */
    @Test
    public void aColdStartWithAnswersReachesHomeToContinueOrDiscard() {
        KeepADBOnboarding.setAutoStartEnabledForTesting(true);
        assertTrue("a first start hands over", home().isFinishing());
        open();
        tap(SetupGoal.REACHABLE);
        controllers.clear(); // no pause, no close

        MainActivity home = home();
        assertFalse(home.isFinishing());
        assertNotNull(button(home, R.string.purpose_resume_action));
        button(home, R.string.purpose_resume_discard).performClick();
        assertNull(SetupDraft.load(context));
        assertFalse("discarded is answered", home().isFinishing());
        assertTrue(wifiAdb.writes.isEmpty());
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

    @Test
    public void aNewlyEnabledStartRequiresAnotherLookEvenWhenTheRowsAreTheSame() {
        KeepADB.recordExplicitIntent(context, false);
        KeepADBReceiver.allowBssidOnly(context, GARDEN, "Garden");
        openTrust();
        answer(true);
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY,
                SetupDraft.load(context).level);
        change(SetupPlan.TRUST).performClick();
        assertFalse(change(SetupPlan.START).isEnabled());
        assertShows(R.string.purpose_start_no_reason, text(R.string.overview_reason_untrusted));

        connectTo("Garden", GARDEN);
        next().performClick();
        assertTitle(R.string.purpose_preview_title);
        assertTrue(wifiAdb.writes.isEmpty());
        assertTrue(KeepADB.wasLastExplicitIntentOff(context));
        assertTrue(change(SetupPlan.START).isEnabled());
        assertTrue(change(SetupPlan.START).isChecked());
        assertFalse(change(SetupPlan.TRUST).isChecked());
        assertShows(R.string.purpose_start_now);

        change(SetupPlan.START).performClick();
        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
        assertTrue(wifiAdb.writes.isEmpty());
        assertTrue(KeepADB.wasLastExplicitIntentOff(context));
    }

    @Test
    public void theTrustAnswerMustBeRenewedAfterRoamingOrAChangeInSecurityTier() {
        KeepADBTrustedNetwork.setSecurityCheckEnabled(context, true);
        connectTo("Garden", GARDEN, WifiInfo.SECURITY_TYPE_PSK);
        KeepADBReceiver.allowBssidOnly(context, GARDEN, "Garden");
        for (String changedBssid : List.of(GARDEN, KITCHEN)) {
            connectTo("Home", KITCHEN, WifiInfo.SECURITY_TYPE_PSK);
            openTrust();
            answer(true);
            connectTo("Changed", changedBssid, WifiInfo.SECURITY_TYPE_EAP);
            next().performClick();
            if (GARDEN.equals(changedBssid)) {
                assertTitle(R.string.purpose_preview_title);
                assertNull(change(SetupPlan.TRUST));
            } else {
                assertTitle(R.string.network_decision_title);
                assertFalse(next().isEnabled());
            }
            assertNull(SetupDraft.load(context).trust);
            assertEquals(List.of(GARDEN), KeepADBTrustedNetwork.getEntries(context).stream()
                    .map(entry -> entry.bssid).collect(Collectors.toList()));
            assertTrue(wifiAdb.writes.isEmpty());
            assertFalse(KeepADBPreferences.isUntrustedShutdownEnabled(context));
        }
        answer(true);
        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
        KeepADBTrustedNetwork.Entry trusted = KeepADBTrustedNetwork.findEntryForCurrentNetwork(context);
        assertEquals(KITCHEN, trusted.bssid);
        assertEquals(Integer.valueOf(KeepADBNetworkSecurity.TIER_ENTERPRISE),
                KeepADBTrustedNetwork.getSecurityBaseline(context, trusted.id));
    }

    @Test
    public void staleTrustIsRemovedFromThePreviewWhenTheNewAccessPointIsBlocked() {
        KeepADBNetworkBlocklist.blockBssid(context, GARDEN);
        openTrust();
        answer(true);
        connectTo("Garden", GARDEN);

        next().performClick();
        assertTitle(R.string.purpose_preview_title);
        assertNull(change(SetupPlan.TRUST));
        assertNull(SetupDraft.load(context).trust);
        assertTrue(wifiAdb.writes.isEmpty());

        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
        assertTrue(KeepADBNetworkBlocklist.isBssidBlocked(context, GARDEN));
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertTrue(wifiAdb.writes.isEmpty());
    }

    @Test
    public void unknownSecurityCannotCreateAnAddressOnlyTrustWhenTheCheckIsEnabled() {
        KeepADBTrustedNetwork.setSecurityCheckEnabled(context, true);
        openTrust();
        assertShows(R.string.purpose_trust_security_unreadable);
        assertNull(view(true));
        next().performClick();
        assertNull(change(SetupPlan.TRUST));
        next().performClick();
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
    }

    // ---- Results, the offer on Home (E-1) and the instructions -------------------------------------------------------

    /** KeepADB cannot see a pairing: only the user's word counts, and help says nothing about it. */
    @Test
    public void onlyAConfirmedPairingBringsTheOfferAndOnlyOnce() {
        finishComputer(SetupGoal.PC, SetupDraft.Paired.NO);
        assertShows(R.string.purpose_next_pair);
        setup.findViewById(R.id.onboarding_connect_help).performClick();
        AlertDialog help = (AlertDialog) ShadowDialog.getLatestDialog();
        assertEquals(text(R.string.purpose_offer_confirm),
                help.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
        help.dismiss();
        assertFalse("opening the help is no pairing", homeOffers());

        button(setup, R.string.purpose_offer_confirm).performClick();
        assertShows(R.string.purpose_offer_confirmed);
        MainActivity home = home();
        assertTrue(allText(home).contains(text(R.string.purpose_offer_title)));
        assertEquals("only on acceptance", List.of(HomeShortcut.TIMER, HomeShortcut.PROTECTION,
                HomeShortcut.PAIR_PC), HomeShortcuts.selected(context));
        button(home, R.string.purpose_offer_accept).performClick();
        assertEquals(List.of(HomeShortcut.COPY_COMMAND, HomeShortcut.TIMER, HomeShortcut.PROTECTION),
                HomeShortcuts.selected(context));
        assertFalse(homeOffers());
    }

    @Test
    public void theHelpOfHomeTakesTheConfirmationToo() {
        finishComputer(SetupGoal.PC, SetupDraft.Paired.UNSURE);
        MainActivity home = home();
        button(home, HomeShortcut.PAIR_PC.titleRes).performClick();
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue("without leaving Home", allText(home).contains(text(R.string.purpose_offer_title)));
    }

    @Test
    public void aDeclinedOfferStaysDeclined() {
        KeepADBPreferences.setHomeShortcuts(context, "webhook");
        finishComputer(SetupGoal.DEVELOP, SetupDraft.Paired.NO);
        SetupShortcutOffer.confirmPaired(context);
        MainActivity home = home();
        List<HomeShortcut> before = HomeShortcuts.selected(context);
        button(home, R.string.purpose_offer_decline).performClick();
        assertEquals(before, HomeShortcuts.selected(context));
        assertFalse(allText(home).contains(text(R.string.purpose_offer_title)));

        finishComputer(SetupGoal.PC, SetupDraft.Paired.NO);
        assertHidden(R.string.purpose_offer_confirm);
        SetupShortcutOffer.confirmPaired(context);
        assertFalse(homeOffers());
    }

    @Test
    public void reapplyingTheSamePurposeWithoutChangesKeepsAConfirmedOfferReady() {
        finishComputer(SetupGoal.PC, SetupDraft.Paired.UNSURE);
        SetupShortcutOffer.confirmPaired(context);
        List<HomeShortcut> offer = SetupShortcutOffer.due(context);
        assertFalse(offer.isEmpty());

        open();
        SetupWalk.take(setup, SetupGoal.PC, SetupDraft.Paired.UNSURE, SetupGoal.Session.MANUAL);
        assertEquals(text(R.string.onboarding_next), next().getText().toString());
        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
        assertFalse(SetupShortcutOffer.awaitsPairing(context));
        assertEquals(offer, SetupShortcutOffer.due(context));
    }

    @Test
    public void decliningTheOfferKeepsTheCurrentShortcutsAndDoesNotResetPairing() {
        finishComputer(SetupGoal.PC, SetupDraft.Paired.NO);
        SetupShortcutOffer.confirmPaired(context);
        List<HomeShortcut> before = HomeShortcuts.selected(context);
        button(home(), R.string.purpose_offer_decline).performClick();
        assertEquals(before, HomeShortcuts.selected(context));

        open();
        SetupWalk.take(setup, SetupGoal.PC, SetupDraft.Paired.UNSURE, SetupGoal.Session.MANUAL);
        assertNotNull(change(SetupPlan.SHORTCUT + HomeShortcut.COPY_COMMAND.id));
        change(SetupPlan.SHORTCUT + HomeShortcut.COPY_COMMAND.id).performClick();
        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
        assertEquals(before, HomeShortcuts.selected(context));
        assertHidden(R.string.purpose_offer_confirm);
        assertFalse(homeOffers());
    }

    @Test
    public void aRecordedFirstPairingKeepsThePurposeShortcutsEvenWhenTheAnswerIsUnsure() {
        finishComputer(SetupGoal.PC, SetupDraft.Paired.NO);
        SetupShortcutOffer.confirmPaired(context);
        button(home(), R.string.purpose_offer_accept).performClick();
        List<HomeShortcut> accepted = HomeShortcuts.selected(context);

        open();
        SetupWalk.take(setup, SetupGoal.PC, SetupDraft.Paired.UNSURE, SetupGoal.Session.MANUAL);
        assertNull(change(SetupPlan.SHORTCUT + HomeShortcut.PAIR_PC.id));
        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
        assertShows(R.string.purpose_next_unsure);
        assertEquals(accepted, HomeShortcuts.selected(context));
        assertFalse(homeOffers());
    }

    @Test
    public void theCommandLineTabSurvivesAStateRedrawAndRecreation() {
        finishComputer(SetupGoal.DEVELOP, SetupDraft.Paired.YES);
        ArrayList<View> tabs = new ArrayList<>();
        setup.findViewById(R.id.onboarding_page_content).findViewsWithText(tabs,
                text(R.string.purpose_next_command_line), View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, tabs.size());
        tabs.get(0).performClick();
        assertShows(R.string.purpose_next_paired);

        wifiAdb.setEnabledByUser(false);
        setup.onWindowFocusChanged(true);
        assertShows(R.string.home_state_off);
        assertShows(R.string.purpose_next_paired);
        recreate();
        assertShows(R.string.purpose_next_paired);
    }

    @Test
    public void anOfferEndsWithAnotherPurpose() {
        finishComputer(SetupGoal.PC, SetupDraft.Paired.NO);
        SetupShortcutOffer.confirmPaired(context);
        assertTrue(homeOffers());
        open();
        tap(SetupGoal.LOCAL_APP);
        next().performClick();
        next().performClick();
        assertFalse(homeOffers());
    }

    /** Decision 37: unsure means checking the connection, and a refusal is no missing pairing. */
    @Test
    public void notSureLeadsThroughTheConnectionChecks() {
        finishComputer(SetupGoal.PC, SetupDraft.Paired.UNSURE);
        assertShows(R.string.purpose_next_unsure);
        assertShows(R.string.purpose_check_address);
        assertShows(R.string.purpose_check_paired);
        assertHidden(R.string.purpose_next_pair);
    }

    @Test
    public void bothDevelopmentTabsRespectTheAnswerAboutPairing() {
        for (SetupDraft.Paired paired : SetupDraft.Paired.values()) {
            finishComputer(SetupGoal.DEVELOP, paired);
            if (paired == SetupDraft.Paired.NO) {
                assertShows(R.string.purpose_next_studio);
            } else {
                assertHidden(R.string.purpose_next_studio);
                if (paired == SetupDraft.Paired.YES) {
                    assertShows(R.string.purpose_next_studio_paired);
                } else {
                    assertShows(R.string.purpose_next_unsure);
                    assertShows(R.string.purpose_check_studio);
                    assertShows(R.string.purpose_check_paired);
                    assertHidden(R.string.purpose_check_address);
                }
            }

            ArrayList<View> tabs = new ArrayList<>();
            setup.findViewById(R.id.onboarding_page_content).findViewsWithText(tabs,
                    text(R.string.purpose_next_command_line), View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1, tabs.size());
            tabs.get(0).performClick();
            assertHidden(R.string.purpose_next_studio);
            switch (paired) {
                case YES: assertShows(R.string.purpose_next_paired); break;
                case NO: assertShows(R.string.purpose_next_pair); break;
                case UNSURE:
                    assertShows(R.string.purpose_next_unsure);
                    assertShows(R.string.purpose_check_address);
                    assertShows(R.string.purpose_check_paired);
                    assertHidden(R.string.purpose_next_pair);
                    break;
            }
        }
    }

    /** The state is read from Android; a setting that failed is a line of its own. */
    @Test
    public void theResultFollowsTheObservedState() {
        finishComputer(SetupGoal.PC, SetupDraft.Paired.YES);
        assertEquals(text(R.string.home_state_on) + "\n", resultState());
        wifiAdb.setEnabledByUser(false);
        setup.onWindowFocusChanged(true);
        assertEquals(text(R.string.home_state_off) + "\n", resultState());
    }

    @Test
    public void aRefusedStartIsReportedAsTheStateAndNotAsASetting() {
        wifiAdb.setWriteSuccess(false);
        finishComputer(SetupGoal.PC, SetupDraft.Paired.YES);
        assertEquals(text(R.string.home_state_off) + "\n" + text(R.string.purpose_done_start_failed) + "\n",
                resultState());
        assertHidden(R.string.purpose_change_start);
    }

    // ---- One primary action, and none without a change -----------------------------------------------------------------

    @Test
    public void withoutASelectedChangeThereIsNothingToApply() {
        open();
        SetupWalk.take(setup, SetupGoal.PC, SetupDraft.Paired.YES, SetupGoal.Session.MANUAL);
        assertEquals(text(R.string.purpose_apply), next().getText().toString());
        change("shortcut:copy_command").performClick();
        change("start").performClick();
        assertEquals(text(R.string.onboarding_next), next().getText().toString());
        assertEquals(0, primaries(next()));
        assertEquals(context.getColorStateList(R.color.btn_text_secondary).getDefaultColor(),
                next().getCurrentTextColor());
        assertTrue(next().isEnabled());
        assertTrue(next().isFocusable());
        change("start").performClick();
        assertEquals(text(R.string.purpose_apply), next().getText().toString());
        assertEquals(1, primaries(next()));
        assertEquals(context.getColorStateList(R.color.btn_text_primary).getDefaultColor(),
                next().getCurrentTextColor());
        change("start").performClick();
        assertEquals(0, primaries(next()));
        Map<String, ?> before = settings();
        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
        assertEquals(1, primaries(next()));
        assertEquals(before, settings());
        assertTrue(wifiAdb.writes.isEmpty());
    }

    @Test
    public void thePreviewNamesTheShortcutsInTheirNewOrder() {
        open();
        SetupWalk.take(setup, SetupGoal.PC, SetupDraft.Paired.YES, SetupGoal.Session.MANUAL);
        TextView after = setup.findViewById(R.id.setup_shortcuts_after);
        assertEquals(text(R.string.purpose_preview_shortcuts, text(HomeShortcut.COPY_COMMAND.titleRes)
                + ", " + text(HomeShortcut.TIMER.titleRes) + ", " + text(HomeShortcut.PROTECTION.titleRes)),
                after.getText().toString());
        change("shortcut:copy_command").performClick();
        assertEquals(text(R.string.purpose_preview_shortcuts, text(HomeShortcut.TIMER.titleRes)
                + ", " + text(HomeShortcut.PROTECTION.titleRes) + ", " + text(HomeShortcut.PAIR_PC.titleRes)),
                after.getText().toString());
    }

    @Test
    public void noPageHasASecondPrimaryButton() {
        shadowOf(context).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS,
                Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_FINE_LOCATION);
        connectTo("<unknown ssid>", "02:00:00:00:00:00"); // no access, so nothing to trust
        int[] seen = {0};
        for (Object[] route : SetupWalk.ROUTES) {
            open();
            SetupWalk.toResult(setup, () -> {
                seen[0]++;
                assertEquals(((TextView) setup.findViewById(R.id.onboarding_page_title)).getText().toString(),
                        0, primaries(setup.findViewById(R.id.onboarding_page_content)));
            }, route);
        }
        assertTrue(seen[0] > 20);
    }

    /** A filled button has dark text on yellow; every other one is outlined with yellow text. */
    private int primaries(View view) {
        if (view.getVisibility() != View.VISIBLE) return 0;
        if (view instanceof Button) {
            int drawn = shadowOf(view.getBackground()).getCreatedFromResId();
            return drawn == R.drawable.bg_btn_primary ? 1 : 0;
        }
        int count = 0;
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            count += primaries(((ViewGroup) view).getChildAt(i));
        }
        return count;
    }

    // ---- Accessibility of the first page (UI spec, section 2 and 3) -----------------------------------------------------

    @Test
    public void theRowsOfTheFirstPageAreButtonsAndNoTextIsSmallerThan14sp() {
        open();
        List<Object> rows = new ArrayList<>(Arrays.asList(SetupGoal.values()));
        rows.add(SetupPage.HELP);
        rows.add("restore");
        for (Object row : rows) {
            assertEquals(String.valueOf(row), Button.class.getName(),
                    view(row).createAccessibilityNodeInfo().getClassName().toString());
        }
        assertEquals(14f, ((TextView) setup.findViewById(R.id.onboarding_advice_text)).getTextSize(), 0.01f);
        connectTo("<unknown ssid>", "02:00:00:00:00:00");
        SetupWalk.toResult(setup, () -> {
            // The status badges there are the shared kit's, with its size.
            if (!allText(setup).contains(text(R.string.onboarding_permissions_question))) {
                assertReadable(setup.findViewById(R.id.onboarding_page));
            }
        }, SetupGoal.REACHABLE);
    }

    private static void assertReadable(View view) {
        if (view instanceof TextView && ((TextView) view).length() > 0) { // mdpi: 1 sp is 1 px
            assertTrue(((TextView) view).getText().toString(), ((TextView) view).getTextSize() >= 14f);
        }
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            assertReadable(((ViewGroup) view).getChildAt(i));
        }
    }

    @Test
    public void serverWithoutWebhookOffersConfigurationButNoShortcut() {
        shadowOf(context.getPackageManager()).setAutoRevokeWhitelisted(true);
        open();
        tap(SetupGoal.AUTOMATE);
        answer(SetupGoal.Integration.SERVER);
        assertTitle(R.string.purpose_preview_title);
        assertNull(view("shortcut:webhook"));
        assertFalse(((TextView) setup.findViewById(R.id.setup_shortcuts_after)).getText()
                .toString().contains(text(HomeShortcut.WEBHOOK.titleRes)));
        next().performClick();
        assertFalse(HomeShortcuts.selected(context).contains(HomeShortcut.WEBHOOK));
        String stored = KeepADBPreferences.getHomeShortcuts(context);
        assertTrue(stored == null || !stored.contains("webhook"));
        button(setup, HomeShortcut.WEBHOOK.titleRes).performClick();
        Intent destination = shadowOf(setup).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(), destination.getComponent().getClassName());
        assertEquals("webhook", destination.getStringExtra(SettingsActivity.EXTRA_ENTRY));
        assertTrue(wifiAdb.writes.isEmpty());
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

    /** A computer purpose with its defaults up to the result. */
    private void finishComputer(SetupGoal goal, SetupDraft.Paired paired) {
        open();
        tap(goal);
        answer(paired);
        answer(SetupGoal.Session.MANUAL);
        next().performClick();
        assertTitle(R.string.onboarding_summary_title);
    }

    private boolean homeOffers() {
        return allText(home()).contains(text(R.string.purpose_offer_title));
    }

    private String resultState() {
        StringBuilder all = new StringBuilder();
        collect(setup.findViewById(R.id.setup_state), all);
        return all.toString();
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

    private void connectTo(String ssid, String bssid, int securityType) {
        shadowOf((WifiManager) context.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(
                new WifiInfo.Builder().setSsid(ssid.getBytes(StandardCharsets.UTF_8))
                        .setBssid(bssid).setCurrentSecurityType(securityType).build());
    }

    private void connectTo(String ssid, String bssid) {
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID(ssid);
        shadowOf(info).setBSSID(bssid);
        shadowOf((WifiManager) context.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(info);
    }
}
