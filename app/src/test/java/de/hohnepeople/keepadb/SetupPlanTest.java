package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.PowerManager;

import androidx.test.core.app.ApplicationProvider;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowWifiInfo;

/** #1467, AK-04: what each purpose changes, without a screen: new and existing data, exclusions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SetupPlanTest {
    private static final String HOME = "Home";
    private static final String KITCHEN = "aa:bb:cc:11:22:33";
    private static final String GARDEN = "aa:bb:cc:44:55:66";

    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    private Application context;
    private KeepADBFakeSettingsGateway wifiAdb;
    private boolean wifi = true;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.prefs(context).edit().clear().commit();
        KeepADB.resetForTesting();
        KeepADBTimer.resetForTesting();
        KeepADBTimer.setClockForTesting(new KeepADBForceTestSupport.TestClock());
        wifiAdb = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(wifiAdb);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> wifi);
        shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS,
                Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_FINE_LOCATION);
        connectTo(HOME, KITCHEN);
    }

    @After
    public void tearDown() {
        KeepADBPreferences.prefs(context).edit().clear().commit();
        KeepADB.resetForTesting();
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
    }

    // ---- New installation: what each purpose proposes ---------------------------------------------------

    @Test
    public void computerBeforeItsFirstPairingProposesTheShortcutsThatLeadThere() {
        SetupDraft draft = SetupDraft.start(context, SetupGoal.PC);
        assertNull("the end of the session is asked", draft.session);
        draft.paired = SetupDraft.Paired.NO;
        draft.session = SetupGoal.Session.MANUAL;

        assertEquals("the default shortcuts are already timer, protection and pairing",
                List.of("start"), ids(draft));

        draft.paired = SetupDraft.Paired.YES;
        assertEquals(List.of("shortcut:copy_command", "start"), ids(draft));
    }

    @Test
    public void aNewShortcutSelectionFollowsTheOrderOfThePurpose() {
        SetupDraft draft = pairedComputer(SetupGoal.Session.MANUAL);
        assertEquals("the preview names the new order", List.of(HomeShortcut.COPY_COMMAND,
                        HomeShortcut.TIMER, HomeShortcut.PROTECTION),
                new SetupPlan(context, draft).shortcutsAfter(Set.of()));
        assertEquals(HomeShortcuts.selected(context),
                new SetupPlan(context, draft).shortcutsAfter(Set.of("shortcut:copy_command")));
        apply(draft);
        assertEquals(List.of("copy_command", "timer", "protection"), shortcuts());
    }

    @Test
    public void manualStopSwitchesOnAndLeavesKeepAliveOff() {
        apply(pairedComputer(SetupGoal.Session.MANUAL));
        assertEquals(List.of(true), wifiAdb.writes);
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertFalse(KeepADBTimer.isActive(context));
    }

    @Test
    public void timerStoresItsLengthAndStarts() {
        SetupDraft draft = pairedComputer(SetupGoal.Session.TIMER);
        draft.duration = KeepADBTimer.Duration.HOURS_4;
        assertEquals(List.of("timer_length", "shortcut:copy_command", "start"), ids(draft));
        apply(draft);
        assertEquals(KeepADBTimer.Duration.HOURS_4, KeepADBPreferences.getTimerDefaultDuration(context));
        assertTrue(KeepADBTimer.isActive(context));
        assertEquals(List.of(true), wifiAdb.writes);
    }

    @Test
    public void reachableProposesRecoveryAndNeverTrustsByItself() {
        SetupDraft draft = SetupDraft.start(context, SetupGoal.REACHABLE);
        assertEquals(SetupGoal.Session.RECOVERY, draft.session);
        assertEquals(List.of("untrusted_shutdown", "shortcut:copy_command", "shortcut:diagnostics",
                "keep_alive"), ids(draft));
        assertTrue("the open question is asked", SetupPage.TRUST.applies(context, draft));
        assertFalse(SetupPage.TRUST.isAnswered(context, draft));

        apply(draft);
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        assertTrue(KeepADBPreferences.isUntrustedShutdownEnabled(context));
        assertTrue("not started in a Wi-Fi nobody trusted", wifiAdb.writes.isEmpty());
        assertEquals(List.of("copy_command", "protection", "diagnostics"), shortcuts());
    }

    @Test
    public void reachableWithTrustStoresExactlyThatAccessPointAndStarts() {
        SetupDraft draft = reachable(true);
        assertEquals("trust", ids(draft).get(0));
        assertEquals("start", ids(draft).get(ids(draft).size() - 1));
        assertEquals(text(R.string.purpose_start_now), notice(draft));
        apply(draft);
        assertEquals(List.of(KITCHEN), trusted());
        assertEquals(List.of(true), wifiAdb.writes);
    }

    @Test
    public void automateStartsNothingAndSuggestsTheChosenIntegration() {
        SetupDraft draft = SetupDraft.start(context, SetupGoal.AUTOMATE);
        draft.integration = SetupGoal.Integration.APP;
        assertEquals(List.of("shortcut:automation", "shortcut:diagnostics"), ids(draft));
        draft.integration = SetupGoal.Integration.SERVER;
        assertFalse(ids(draft).contains("shortcut:webhook"));
        assertEquals(List.of(HomeShortcut.DIAGNOSTICS, HomeShortcut.PROTECTION), draft.shortcuts(context));
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .putString("register_webhook_url", "https://example.com/hook").commit();
        assertEquals(text(R.string.purpose_start_no), notice(draft));
        apply(draft);
        assertEquals(List.of("webhook", "diagnostics", "protection"), shortcuts());
        assertTrue(wifiAdb.writes.isEmpty());
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(context));
    }

    @Test
    public void onlyWifiAdbChangesNothingElse() {
        Map<String, ?> before = settings();
        SetupDraft draft = SetupDraft.start(context, SetupGoal.ONLY);
        assertEquals(List.of("start"), ids(draft));
        apply(draft);
        assertEquals(List.of(true), wifiAdb.writes);
        assertEquals(before, settings());

        // Keep-Alive that is on stays on; the page before says so (E-4).
        wifiAdb.setEnabledByUser(false);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        assertTrue(SetupPage.KEEP_ALIVE_NOTE.applies(context, draft));
        assertEquals(List.of("start"), ids(draft));
    }

    // ---- Existing data: differences only (E-7) --------------------------------------------------------------

    @Test
    public void aFittingInstallationHasNoChangesAndKeepsEverything() {
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBPreferences.setUntrustedShutdownEnabled(context, true);
        KeepADBPreferences.setHomeShortcuts(context, "diagnostics,protection,copy_command");
        wifiAdb.setEnabledByUser(true);
        Map<String, ?> before = settings();

        SetupDraft draft = SetupDraft.start(context, SetupGoal.REACHABLE);
        assertEquals(List.of(), ids(draft));
        assertFalse("already trusted, nothing to ask", SetupPage.TRUST.applies(context, draft));
        apply(draft);
        assertEquals(before, settings());
        assertTrue(wifiAdb.writes.isEmpty());
    }

    @Test
    public void runningRecoveryStaysTheProposalOfAnotherPurpose() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        assertEquals(SetupGoal.Session.RECOVERY,
                SetupDraft.start(context, SetupGoal.DEVELOP).session);
        assertEquals(SetupGoal.Session.NONE, SetupDraft.start(context, SetupGoal.AUTOMATE).session);
    }

    @Test
    public void shortcutsReplaceOnlyWhatThePurposeDoesNotNameAndKeepTheOwnOrder() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .putString("register_webhook_url", "https://example.com/hook").commit();
        KeepADBPreferences.setHomeShortcuts(context, "webhook,protection,diagnostics");
        SetupDraft draft = pairedComputer(SetupGoal.Session.MANUAL);
        SetupPlan plan = new SetupPlan(context, draft);
        assertEquals(List.of("shortcut:copy_command", "shortcut:timer", "start"), ids(draft));
        assertEquals(text(R.string.purpose_change_shortcut_replaces, text(R.string.home_shortcut_diagnostics)),
                plan.changes.get(0).detail);

        plan.apply(Set.of("shortcut:copy_command", "start"));
        assertEquals("only the accepted one, in the place of the one it names",
                List.of("timer", "protection", "diagnostics"), shortcuts());
    }

    @Test
    public void manualStopOffersToSwitchKeepAliveOffAndCanKeepIt() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        wifiAdb.setEnabledByUser(true);
        SetupDraft draft = pairedComputer(SetupGoal.Session.MANUAL);
        assertTrue(ids(draft).contains("keep_alive"));
        draft.excluded.add("keep_alive");
        apply(draft);
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        draft.excluded.clear();
        apply(draft);
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
    }

    @Test
    public void aPreviousProtectionSettingIsNeverPreselected() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        SetupDraft draft = SetupDraft.start(context, SetupGoal.REACHABLE);
        assertNull(draft.level);
        assertFalse(SetupPage.LEVEL.isAnswered(context, draft));
        draft.level = KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY;
        assertEquals("level", ids(draft).get(0));
        assertEquals("leaving the old setting ends its trust in every Wi-Fi",
                text(R.string.purpose_start_no_reason, text(R.string.overview_reason_untrusted))
                        + " " + text(R.string.purpose_start_later), notice(draft));
        draft.excluded.add("level");
        apply(draft);
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.LEGACY_ALL_WIFI,
                KeepADBTrustedNetwork.getProtectionLevel(context));
    }

    @Test
    public void trustByNameLetsTheCurrentWifiStartOnlyWithThatChange() {
        KeepADBTrustedNetwork.addBssid(context, GARDEN, HOME);
        SetupDraft draft = SetupDraft.start(context, SetupGoal.REACHABLE);
        draft.level = KeepADBTrustedNetwork.ProtectionLevel.BALANCED;
        assertEquals(text(R.string.purpose_start_now), notice(draft));
        draft.excluded.add("level");
        assertFalse(new SetupPlan(context, draft).starts(draft.excluded));
        apply(draft);
        assertTrue(wifiAdb.writes.isEmpty());
        assertFalse(KeepADBTrustedNetwork.isTrustByNameEnabled(context));
    }

    // ---- Exclusions and the start ---------------------------------------------------------------------------

    @Test
    public void excludingTheTrustAlsoExcludesTheStart() {
        SetupDraft draft = reachable(true);
        draft.excluded.add("trust");
        SetupPlan plan = new SetupPlan(context, draft);
        assertFalse(plan.canStart(draft.excluded));
        plan.apply(draft.excluded);
        assertTrue(trusted().isEmpty());
        assertTrue(wifiAdb.writes.isEmpty());
        assertFalse("Keep-Alive may act later", KeepADB.wasLastExplicitIntentOff(context));
    }

    @Test
    public void excludingTheStartHoldsAlthoughKeepAliveGoesOn() {
        SetupDraft draft = reachable(true);
        draft.excluded.add("start");
        assertEquals(text(R.string.purpose_start_no) + " " + text(R.string.purpose_start_waits),
                notice(draft));
        apply(draft);
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(List.of(KITCHEN), trusted());
        assertTrue(wifiAdb.writes.isEmpty());
        assertTrue("or the service would switch it on a moment later",
                KeepADB.wasLastExplicitIntentOff(context));
    }

    @Test
    public void excludingEverythingWritesNothing() {
        Map<String, ?> before = settings();
        SetupDraft draft = reachable(true);
        new SetupPlan(context, draft).changes.forEach(change -> draft.excluded.add(change.id));
        assertEquals(List.of(), apply(draft));
        assertEquals(before, settings());
        assertTrue(wifiAdb.writes.isEmpty());
    }

    @Test
    public void theNoticeNamesWhyNothingStarts() {
        SetupDraft draft = pairedComputer(SetupGoal.Session.MANUAL);
        wifi = false;
        assertNotStarted(draft, R.string.overview_reason_no_wifi);
        wifi = true;
        KeepADBNetworkBlocklist.blockBssid(context, KITCHEN);
        assertNotStarted(draft, R.string.purpose_reason_blocked);
        assertFalse("a blocked Wi-Fi is not offered for trust",
                SetupPage.TRUST.applies(context, reachable(false)));
        KeepADBNetworkBlocklist.unblockBssid(context, KITCHEN);
        shadowOf(context).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        assertNotStarted(draft, R.string.purpose_reason_permission);
        assertEquals(List.of("system"), draft.missing(context));
    }

    @Test
    public void aFailedWriteIsReportedAndTheOthersHold() {
        wifiAdb.setWriteSuccess(false);
        SetupDraft draft = pairedComputer(SetupGoal.Session.MANUAL);
        SetupPlan plan = new SetupPlan(context, draft);
        assertEquals("a start is no setting", List.of(), plan.apply(Set.of()));
        assertTrue(plan.startFailed);
        assertEquals(List.of(text(R.string.home_state_off), text(R.string.purpose_done_start_failed)),
                new SetupPlan(context, draft).observed(true));
        assertEquals(List.of("copy_command", "timer", "protection"), shortcuts());
    }

    @Test
    public void wifiAdbThatIsOnIsNotWrittenAgainAndARunningTimerStays() {
        wifiAdb.setEnabledByUser(true);
        assertEquals(List.of("shortcut:copy_command"), ids(pairedComputer(SetupGoal.Session.MANUAL)));
        SetupDraft timer = pairedComputer(SetupGoal.Session.TIMER);
        assertTrue("limits what runs", ids(timer).contains("start"));
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, KeepADB.SOURCE_APP);
        assertFalse(ids(timer).contains("start"));
    }

    // ---- The protection at the moment of the start --------------------------------------------------------------

    @Test
    public void recoveryDoesNotStartWhenItsTrustWasRefused() {
        SetupPlan plan = new SetupPlan(context, reachable(true));
        KeepADBNetworkBlocklist.blockBssid(context, KITCHEN); // after the preview
        assertEquals("the trust is what failed", 1, plan.apply(Set.of()).size());
        assertTrue(trusted().isEmpty());
        assertTrue(wifiAdb.writes.isEmpty());
        assertNull(KeepADBPreferences.getUntrustedShutdownManualBssid(context));
    }

    @Test
    public void setupGrantKeepsTheValidatedBaselineIfWifiChangesDuringTheWrite() {
        KeepADBTrustedNetwork.setSecurityCheckEnabled(context, true);
        KeepADBNetworkIdentity validated = new KeepADBNetworkIdentity(
                HOME, KITCHEN, KeepADBNetworkSecurity.TIER_PERSONAL);
        connectTo("Garden", GARDEN);

        KeepADBTrustedNetwork.Entry entry = KeepADBReceiver.allowSetupAccessPoint(context, validated, HOME);
        assertEquals(List.of(KITCHEN), trusted());
        assertEquals(Integer.valueOf(KeepADBNetworkSecurity.TIER_PERSONAL),
                KeepADBTrustedNetwork.getSecurityBaseline(context, entry.id));
    }

    @Test
    public void noStartOutlivesAChangeOfTheWifi() {
        SetupPlan plan = new SetupPlan(context, reachable(true));
        connectTo("Cafe", GARDEN);
        plan.apply(Set.of());
        assertTrue(plan.trustStale);
        assertTrue(trusted().isEmpty());
        assertTrue("nobody trusted this one", wifiAdb.writes.isEmpty());

        KeepADBPreferences.prefs(context).edit().clear().commit();
        for (SetupGoal.Session session : new SetupGoal.Session[] {
                SetupGoal.Session.MANUAL, SetupGoal.Session.TIMER}) {
            connectTo(HOME, KITCHEN);
            plan = new SetupPlan(context, pairedComputer(session));
            assertTrue(plan.starts(Set.of()));
            KeepADBNetworkBlocklist.blockBssid(context, GARDEN);
            connectTo("Cafe", GARDEN);
            plan.apply(Set.of());
            assertTrue(session + " in a blocked Wi-Fi", wifiAdb.writes.isEmpty());
            assertFalse(KeepADBTimer.isActive(context));
        }
    }

    @Test
    public void theConfirmedPlanCannotAddAStartAfterValidation() {
        KeepADB.recordExplicitIntent(context, false);
        KeepADBReceiver.allowBssidOnly(context, GARDEN, "Garden");
        SetupDraft draft = reachable(true);
        draft.excluded.add(SetupPlan.TRUST);
        SetupPlan plan = new SetupPlan(context, draft);
        SetupPlan.Preview confirmed = plan.preview(draft.excluded);
        assertFalse(confirmed.starts());

        connectTo("Garden", GARDEN);
        assertTrue(new SetupPlan(context, draft).preview(draft.excluded).starts());
        plan.apply(draft.excluded, confirmed);
        assertHeldOff();
    }

    @Test
    public void aRecoveryStartIsNoManualExemptionFromTheProtection() {
        apply(reachable(true));
        assertEquals(List.of(true), wifiAdb.writes);
        assertNull(KeepADBPreferences.getUntrustedShutdownManualBssid(context));
    }

    // ---- The last explicit "off" --------------------------------------------------------------------------------

    /** Every Wi-Fi was trusted; the stricter level or its exclusion decides whether it may start. */
    @Test
    public void anOffHoldsUnlessAnAllowedStartIsIncluded() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADB.recordExplicitIntent(context, false);
        SetupDraft draft = reachable(false);
        draft.level = KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY;
        assertEquals(text(R.string.purpose_start_no_reason, text(R.string.overview_reason_untrusted))
                + " " + text(R.string.purpose_start_waits), notice(draft));
        apply(draft);
        assertHeldOff();

        // The old level stays: now this Wi-Fi allows it, so the start is a change of its own.
        KeepADBPreferences.setKeepAliveEnabled(context, false);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADB.recordExplicitIntent(context, false);
        draft.excluded.add("level");
        draft.excluded.add("start");
        assertEquals(text(R.string.purpose_start_no) + " " + text(R.string.purpose_start_waits),
                notice(draft));
        apply(draft);
        assertHeldOff();

        draft.excluded.remove("start");
        assertEquals(text(R.string.purpose_start_now), notice(draft));
        apply(draft);
        assertEquals(List.of(true), wifiAdb.writes);
        assertFalse(KeepADB.wasLastExplicitIntentOff(context));
    }

    @Test
    public void excludingEverythingKeepsTheOffOfARunningKeepAlive() {
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADB.recordExplicitIntent(context, false);
        SetupDraft draft = SetupDraft.start(context, SetupGoal.REACHABLE);
        new SetupPlan(context, draft).changes.forEach(change -> draft.excluded.add(change.id));
        assertEquals(text(R.string.purpose_start_no) + " " + text(R.string.purpose_start_waits),
                notice(draft));
        apply(draft);
        assertHeldOff();
    }

    /** The protection this purpose proposes can end the running session in this very Wi-Fi. */
    @Test
    public void thePreviewSaysWhenApplyingSwitchesWifiAdbOff() {
        wifiAdb.setEnabledByUser(true);
        SetupDraft draft = reachable(false);
        assertEquals(text(R.string.purpose_start_stops, text(R.string.overview_reason_untrusted)),
                notice(draft));
        for (String needed : List.of("untrusted_shutdown", "keep_alive")) {
            draft.excluded.add(needed);
            assertEquals(needed, text(R.string.purpose_start_running), notice(draft));
            draft.excluded.clear();
        }
        assertEquals(text(R.string.purpose_start_running), notice(reachable(true)));

        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBUntrustedShutdown.onManualToggleApplied(context, true);
        assertEquals("a session switched on by hand here is exempt",
                text(R.string.purpose_start_running), notice(draft));
        KeepADBUntrustedShutdown.onManualToggleApplied(context, false);
        KeepADBPreferences.setKeepAliveEnabled(context, false);

        apply(draft);
        assertEquals(List.of(false), wifiAdb.writes);
        assertEquals(List.of(text(R.string.home_state_off),
                        text(R.string.purpose_done_no_start, text(R.string.overview_reason_untrusted)),
                        text(R.string.purpose_start_later)),
                new SetupPlan(context, draft).observed(false));
    }

    @Test
    public void shutdownAppliesImmediatelyWhileOnlyATimerKeepsWifiAdbAlive() {
        KeepADBReceiver.allowBssidOnly(context, KITCHEN, HOME);
        assertTrue(KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30,
                KeepADB.SOURCE_APP).isSuccess());
        shadowOf((WifiManager) context.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(
                new WifiInfo.Builder().setSsid(new byte[] {'G'}).setBssid(GARDEN)
                        .setCurrentSecurityType(WifiInfo.SECURITY_TYPE_PSK).build());
        assertTrue(KeepADBTimer.isActive(context));
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertFalse(KeepADBPreferences.isUntrustedShutdownEnabled(context));
        SetupDraft draft = reachable(false);
        draft.excluded.add(SetupPlan.KEEP_ALIVE);

        assertEquals(text(R.string.purpose_start_stops, text(R.string.overview_reason_untrusted)),
                notice(draft));
        apply(draft);
        assertTrue(KeepADBPreferences.isUntrustedShutdownEnabled(context));
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(List.of(true, false), wifiAdb.writes);
    }

    @Test
    public void enablingShutdownChecksAnUnreadableOpenWifiDespiteTheManualExemption() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBPreferences.setOpenNetworkShutdownEnabled(context, true);
        shadowOf((WifiManager) context.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(
                new WifiInfo.Builder().setBssid(KeepADBNetworkIdentity.REDACTED_BSSID)
                        .setCurrentSecurityType(WifiInfo.SECURITY_TYPE_OPEN).build());
        wifiAdb.setEnabledByUser(true);
        KeepADBUntrustedShutdown.onManualToggleApplied(context, true);
        assertEquals(KeepADBTrustedNetwork.Decision.OPEN_NETWORK,
                KeepADBTrustedNetwork.evaluateCurrent(context));
        assertEquals(KeepADBTrustedNetwork.Decision.IDENTITY_UNAVAILABLE,
                KeepADBUntrustedShutdown.actionableDecision(context));

        SetupDraft draft = SetupDraft.start(context, SetupGoal.REACHABLE);
        assertEquals(text(R.string.purpose_start_stops_after_check), notice(draft));
        advanceIdentityRechecks();
        assertTrue(wifiAdb.writes.isEmpty());

        apply(draft);
        assertTrue(wifiAdb.writes.isEmpty());
        advanceIdentityRechecks();
        assertEquals(List.of(false), wifiAdb.writes);
    }

    @Test
    public void aSelectedTimerMakesShutdownCheckAnUnreadableWifi() {
        connectTo("", KeepADBNetworkIdentity.REDACTED_BSSID);
        wifiAdb.setEnabledByUser(true);
        KeepADBPreferences.setUntrustedShutdownEnabled(context, true);
        SetupDraft draft = pairedComputer(SetupGoal.Session.TIMER);
        assertFalse(KeepADBPreferences.isKeepAliveEffective(context));

        draft.excluded.add(SetupPlan.START);
        assertEquals(text(R.string.purpose_start_running), notice(draft));
        apply(draft);
        advanceIdentityRechecks();
        assertFalse(KeepADBTimer.isActive(context));
        assertTrue(wifiAdb.writes.isEmpty());

        draft.excluded.clear();
        assertEquals(text(R.string.purpose_start_stops_after_check), notice(draft));
        advanceIdentityRechecks();
        assertTrue(wifiAdb.writes.isEmpty());

        apply(draft);
        assertTrue(KeepADBTimer.isActive(context));
        assertEquals(List.of(true), wifiAdb.writes);
        advanceIdentityRechecks();
        assertEquals(List.of(true, false), wifiAdb.writes);
    }

    @Test
    public void aSelectedTimerKeepsTheManualExemptionOnAReadableWifi() {
        wifiAdb.setEnabledByUser(true);
        KeepADBPreferences.setUntrustedShutdownEnabled(context, true);
        SetupDraft draft = pairedComputer(SetupGoal.Session.TIMER);
        assertEquals(text(R.string.purpose_start_running), notice(draft));
        apply(draft);
        advanceIdentityRechecks();
        assertTrue(KeepADBTimer.isActive(context));
        assertEquals(List.of(true), wifiAdb.writes);
    }

    @Test
    public void shutdownPreviewUsesTheSelectedProtectionLevelOnUnreadableWifi() {
        connectTo("", KeepADBNetworkIdentity.REDACTED_BSSID);
        wifiAdb.setEnabledByUser(true);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        SetupDraft draft = SetupDraft.start(context, SetupGoal.REACHABLE);
        draft.level = KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY;
        assertEquals(KeepADBTrustedNetwork.Decision.LEGACY_ALL_WIFI,
                KeepADBTrustedNetwork.evaluateCurrent(context));

        draft.excluded.add(SetupPlan.LEVEL);
        assertEquals(text(R.string.purpose_start_running), notice(draft));
        draft.excluded.clear();
        draft.excluded.add(SetupPlan.SHUTDOWN);
        assertEquals(text(R.string.purpose_start_running), notice(draft));
        draft.excluded.clear();

        assertEquals(text(R.string.purpose_start_stops_after_check), notice(draft));
        advanceIdentityRechecks();
        assertTrue(wifiAdb.writes.isEmpty());
        assertFalse(KeepADBPreferences.isUntrustedShutdownEnabled(context));
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.LEGACY_ALL_WIFI,
                KeepADBTrustedNetwork.getProtectionLevel(context));

        apply(draft);
        assertTrue(wifiAdb.writes.isEmpty());
        advanceIdentityRechecks();
        assertEquals(List.of(false), wifiAdb.writes);
    }

    private void advanceIdentityRechecks() {
        for (long delay : KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(delay));
        }
    }

    private void assertHeldOff() {
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        assertTrue(KeepADB.wasLastExplicitIntentOff(context));
        assertFalse("the service would switch it on", KeepADBService.shouldRun(context));
        assertNull("nor was it asked to", shadowOf(context).getNextStartedService());
        assertTrue(wifiAdb.writes.isEmpty());
    }

    // ---- Permissions (E-2) -----------------------------------------------------------------------------------

    @Test
    public void onlyNeededAndMissingPermissionsAreAsked() {
        assertFalse(SetupPage.PERMISSIONS.applies(context, pairedComputer(SetupGoal.Session.MANUAL)));
        assertEquals(List.of("background_location", "battery", "unused_app"),
                reachable(false).missing(context));
        shadowOf(context.getSystemService(PowerManager.class))
                .setIgnoringBatteryOptimizations(context.getPackageName(), true);
        shadowOf(context.getPackageManager()).setAutoRevokeWhitelisted(true);
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        assertFalse(SetupPage.PERMISSIONS.applies(context, reachable(false)));
    }

    // ---- The draft (E-6) ----------------------------------------------------------------------------------------

    @Test
    public void aDraftSurvivesStorageAndDamagedDataIsNone() {
        SetupDraft draft = reachable(true);
        draft.page = SetupPage.PREVIEW;
        draft.excluded.add("keep_alive");
        draft.asked.add("battery");
        draft.save(context);
        assertEquals(draft.encode(), SetupDraft.load(context).encode());
        SetupDraft.discard(context);
        assertNull(SetupDraft.load(context));
        assertNull(SetupDraft.decode("{"));
        assertNull(SetupDraft.decode("{\"goal\":\"TELEVISION\"}"));
        assertNull("an unknown answer is asked again",
                SetupDraft.decode("{\"goal\":\"PC\",\"session\":\"FOREVER\"}").session);
    }

    @Test
    public void aTrustAnswerHoldsOnlyForTheAccessPointItWasGivenFor() {
        SetupDraft draft = reachable(true);
        assertTrue(SetupPage.TRUST.isAnswered(context, draft));
        connectTo("Cafe", GARDEN);
        assertFalse(SetupPage.TRUST.isAnswered(context, draft));
        apply(draft);
        assertTrue("the old access point must be confirmed again", trusted().isEmpty());
        assertTrue(wifiAdb.writes.isEmpty());
    }

    // ---- Helpers --------------------------------------------------------------------------------------------------

    private SetupDraft pairedComputer(SetupGoal.Session session) {
        SetupDraft draft = SetupDraft.start(context, SetupGoal.PC);
        draft.paired = SetupDraft.Paired.YES;
        draft.session = session;
        return draft;
    }

    private SetupDraft reachable(boolean trust) {
        SetupDraft draft = SetupDraft.start(context, SetupGoal.REACHABLE);
        draft.answerTrust(KeepADBNetworkIdentity.current(context), trust);
        return draft;
    }

    private List<String> apply(SetupDraft draft) {
        return new SetupPlan(context, draft).apply(draft.excluded);
    }

    private List<String> ids(SetupDraft draft) {
        return new SetupPlan(context, draft).changes.stream()
                .map(change -> change.id).collect(Collectors.toList());
    }

    private String notice(SetupDraft draft) {
        return new SetupPlan(context, draft).preview(draft.excluded).notice();
    }

    private void assertNotStarted(SetupDraft draft, int reason) {
        assertEquals(text(R.string.purpose_start_no_reason, text(reason)), notice(draft));
        apply(draft);
        assertTrue(wifiAdb.writes.isEmpty());
    }

    private List<String> shortcuts() {
        return HomeShortcuts.selected(context).stream()
                .map(shortcut -> shortcut.id).collect(Collectors.toList());
    }

    private List<String> trusted() {
        return KeepADBTrustedNetwork.getEntries(context).stream()
                .map(entry -> entry.bssid).collect(Collectors.toList());
    }

    /** Every stored setting; not the bookkeeping of a switch. */
    private Map<String, ?> settings() {
        KeepADBTrustedNetwork.getMode(context); // stores its default on the first read
        Map<String, Object> all = new TreeMap<>(KeepADBPreferences.prefs(context).getAll());
        all.keySet().removeIf(key -> key.startsWith("last_desired")
                || key.startsWith("untrusted_shutdown_manual_") || key.startsWith("warnings_"));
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
