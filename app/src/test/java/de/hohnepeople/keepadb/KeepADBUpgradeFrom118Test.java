package de.hohnepeople.keepadb;

import static de.hohnepeople.keepadb.KeepADBForceTestSupport.HOUR;
import static de.hohnepeople.keepadb.KeepADBForceTestSupport.MINUTE;
import static de.hohnepeople.keepadb.KeepADBForceTestSupport.connectTo;
import static de.hohnepeople.keepadb.KeepADBForceTestSupport.posted;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.FILLED;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.FIXED_PORT_OPEN;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.FRESH;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.OLDER;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.PENDING;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.RESTART_OWED;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.SELF_PAIR_OWED;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.changes;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.settle;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.net.wifi.WifiInfo;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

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

import de.hohnepeople.keepadb.KeepADBTrustedNetwork.Decision;
import de.hohnepeople.keepadb.KeepADBTrustedNetwork.ProtectionLevel;

/**
 * #1453: this version starts on the stored data of 1.18.0. Every key is compared before and after,
 * the decisions behind the values stay, and a start that is repeated or killed before any of its
 * writes ends in the same place. {@link KeepADBUpgradeTestSupport} says what this does not show.
 *
 * <p>The original characterization ran against 1.18.0 before adding the theme migration.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = KeepADBUpgradeTestSupport.CountingNotificationManager.class)
public class KeepADBUpgradeFrom118Test {

    /**
     * What this version stores in addition when it first starts on an existing installation, as
     * {@code added keepadb_prefs/<key>=<value>}. Even an untouched 1.18 installation stays dark.
     */
    private static final Set<String> ADDED_BY_THIS_VERSION =
            Collections.singleton("added keepadb_prefs/app_theme=dark");

    private static final String WARNINGS = "keepadb_prefs/warnings_v1_state";
    private static final String MUTED = "battery_exemption_missing|webhook_cleartext";
    private static final String HOME = "02:11:22:33:44:01";
    private static final String ELSEWHERE = "02:11:22:33:44:ee";
    private static final String TOKEN = KeepADBUpgradeTestSupport.TOKEN;

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Application app = RuntimeEnvironment.getApplication();
    private KeepADBUpgradeTestSupport device;

    @Before
    public void setUp() {
        device = new KeepADBUpgradeTestSupport(app);
    }

    @After
    public void tearDown() {
        device.close();
    }

    // ---- The test data -----------------------------------------------------------------------------

    @Test
    public void theSnapshotsHoldEveryInventoriedKeyInItsTypeAndNoOther() {
        Set<String> unseen = new TreeSet<>();
        for (KeepADBUpgradeTestSupport.Row row : device.inventory()) unseen.add(row.toString());
        for (String snapshot : new String[] {FILLED, FRESH, PENDING,
                FIXED_PORT_OPEN, RESTART_OWED, SELF_PAIR_OWED}) {
            device.install(snapshot, true);
            for (Map.Entry<String, Object> entry : device.stored().entrySet()) {
                KeepADBUpgradeTestSupport.Row found = null;
                for (KeepADBUpgradeTestSupport.Row row : device.inventory()) {
                    if (!row.matches(entry.getKey())) continue;
                    assertNull(entry.getKey() + " has two rows", found);
                    found = row;
                }
                assertNotNull(entry.getKey() + " of " + snapshot + " is not in the inventory", found);
                String type = entry.getValue() instanceof Set ? "Set"
                        : entry.getValue().getClass().getSimpleName();
                assertEquals(entry.getKey(), found.type, type);
                unseen.remove(found.toString());
            }
        }
        assertEquals("inventoried keys without test data", Collections.emptySet(), unseen);
    }

    @Test
    public void updatingFrom118DefaultsToShowingTheWebhookSetupHint() {
        device.install(FILLED, true);
        device.startAfterUpdate();
        assertFalse(KeepADBPreferences.isHomeWebhookSetupDismissed(app));
        assertFalse(device.stored().containsKey("keepadb_prefs/home_webhook_setup_dismissed"));
    }

    /** Negative control: the comparison names each key that is lost, changed or added. */
    @Test
    public void theComparisonNoticesEverySingleKey() {
        device.install(FILLED, true);
        Map<String, Object> before = device.stored();
        assertEquals(Collections.emptySet(), changes(before, device.stored()));
        for (String path : before.keySet()) {
            Map<String, Object> after = new TreeMap<>(before);
            after.remove(path);
            assertEquals(Collections.singleton("lost " + path), changes(before, after));
            after.put(path, "other");
            assertEquals(path, 1, changes(before, after).size());
        }
        Map<String, Object> after = new TreeMap<>(before);
        after.put("keepadb_prefs/new_key", true);
        assertEquals(Collections.singleton("added keepadb_prefs/new_key=true"), changes(before, after));
        after = new TreeMap<>(before);
        after.put("keepadb_prefs/fixed_port_port", 5557L);
        assertEquals("the same number in another type would crash its reader",
                Collections.singleton("changed keepadb_prefs/fixed_port_port=5557"), changes(before, after));
    }

    // ---- Nothing gets lost ---------------------------------------------------------------------------

    @Test
    public void aFilledInstallationKeepsEveryStoredValueHoweverOftenItStarts() {
        device.install(FILLED, true);
        Map<String, Object> before = device.stored();

        for (int start = 1; start <= 3; start++) {
            device.clock.advance(5 * MINUTE);
            device.startAfterUpdate();
            settle();
            assertEquals("start " + start, ADDED_BY_THIS_VERSION, changes(before, device.stored()));
        }

        assertEquals("Wifi-ADB is on and stays untouched", Collections.emptyList(), device.gateway.writes);
        assertTrue("no request leaves the device", device.network.recordedRequests.isEmpty());
    }

    @Test
    public void aFresh118InstallationKeepsItsFourKeys() {
        device.install(FRESH, false);
        Map<String, Object> before = device.stored();

        device.startAfterUpdate();
        settle();

        Set<String> expected = new TreeSet<>(ADDED_BY_THIS_VERSION);
        expected.add("added keepadb_prefs/observation_history_discarded=true");
        assertEquals(expected, changes(before, device.stored()));
        // 1.18.0 froze "new installation" at its own first start. After an update this answer is no
        // sign of a new 1.19.0 installation, so no default of 1.19.0 may be chosen by it.
        assertFalse(KeepADBOnboarding.isExistingInstall(app));
        assertTrue(device.gateway.writes.isEmpty());
        assertTrue(device.requestedServices().isEmpty());
    }

    @Test
    @Config(sdk = {32, 34})
    public void openingHomeAndSettingsAfterTheUpdateChangesNoSetting() {
        Settings.Global.putLong(app.getContentResolver(), KeepADBPairingTimeout.SETTING, 0L);
        device.install(FILLED, true);
        Map<String, Object> before = device.stored("setting");
        device.startAfterUpdate();

        for (Class<? extends Activity> screen : Arrays.asList(MainActivity.class, SettingsActivity.class)) {
            ActivityController<? extends Activity> controller = Robolectric.buildActivity(screen).setup();
            settle();
            controller.pause().stop().destroy();
            // From Android 13 on the system keeps the language; Settings drops a value from before.
            boolean dropsLanguage = Build.VERSION.SDK_INT >= 33 && screen == SettingsActivity.class;
            assertEquals(screen.getSimpleName(), dropsLanguage
                            ? Collections.singleton("lost keepadb_prefs/app_language") : Collections.emptySet(),
                    changes(before, device.stored("setting")));
        }
        assertEquals("hidden warnings stay hidden", MUTED, device.mutedWarnings());
        assertTrue(device.gateway.writes.isEmpty());
    }

    // ---- The values still mean the same ----------------------------------------------------------------

    @Test
    public void networksAndPrivacyDecideAsBefore() {
        device.install(FILLED, true);
        device.startAfterUpdate();

        assertEquals(ProtectionLevel.LEGACY_NAME_LIST, KeepADBTrustedNetwork.getProtectionLevel(app));
        assertDecision(Decision.TRUSTED_ACCESS_POINT, "Test Home", HOME);
        device.joinWifi("Test Home", HOME, WifiInfo.SECURITY_TYPE_OPEN);
        assertEquals("the recorded security still counts",
                Decision.SECURITY_MISMATCH, KeepADBTrustedNetwork.evaluateTrustLists(app));
        assertDecision(Decision.TRUSTED_NAME, "Test Home", ELSEWHERE);
        assertDecision(Decision.TRUSTED_NAME, "Test Mesh", ELSEWHERE);
        assertDecision(Decision.BLOCKED_ACCESS_POINT, "Test Home", "02:11:22:33:44:99");
        assertDecision(Decision.BLOCKED_NAME, "Test Hotel", ELSEWHERE);
        assertDecision(Decision.BLOCKED_NAME, " Test Cafe", ELSEWHERE);
        assertDecision(Decision.UNKNOWN_NETWORK, "Test Cafe", ELSEWHERE);
        assertTrue(KeepADBPreferences.isUntrustedShutdownEnabled(app));
        assertTrue(KeepADBPreferences.isOpenNetworkShutdownEnabled(app));
        assertTrue(KeepADBTrustedNetwork.isSecurityCheckEnabled(app));

        assertTrue(KeepADBPreferences.isAppPrivacyEnabled(app));
        assertTrue(KeepADBPreferences.isNotificationPrivacyEnabled(app));
        assertTrue(KeepADBPreferences.isWidgetPrivacyEnabled(app));
        assertTrue(KeepADBPreferences.isLockScreenPrivacyEnabled(app));
    }

    @Test
    public void profilesWidgetsAndAutomationWorkAsBefore() {
        device.install(FILLED, true);
        device.startAfterUpdate();

        assertEquals(3, KeepADBProfiles.configuredCount(app));
        assertTrue(KeepADBProfiles.isActive(app, 2));
        KeepADBProfiles.Profile travel = KeepADBProfiles.load(app, 2);
        assertEquals("Travel", travel.label);
        assertEquals(KeepADBTimer.Duration.MINUTES_30, travel.timer);
        assertEquals(KeepADBForceMode.Span.HOUR_1, travel.force);
        assertEquals(KeepADBProfiles.Choice.OFF, travel.webhook);
        assertTrue("the confirmation of port 5557 is still valid", KeepADBProfiles.isFixedPortConfirmed(app, 2));
        assertFalse("confirmed is not open", KeepADBFixedPort.needsWatch(app));

        KeepADBWidgetConfig widget = KeepADBWidgetConfig.load(app, 11);
        assertEquals(KeepADBWidgetConfig.Action.KEEP_ALIVE, widget.primary);
        assertTrue(widget.hideDetails);

        assertTrue(KeepADBAutomation.isValidToken(app, TOKEN));
        assertEquals(KeepADBAutomation.Result.REJECTED_TOKEN, KeepADBAutomation.process(app,
                KeepADBAutomation.ACTION_WIFI_ADB_ON, "another-token").result);
        assertEquals("Test Mesh", KeepADBTrustedNetwork.getSsidEntries(app).get(0).ssid);
        assertEquals(Arrays.asList("https://old-2.example.invalid/adb", "https://old-1.example.invalid/adb"),
                new ArrayList<>(PendingWebhookCleanupStore.get(app)));
    }

    /** Whatever is off stays off, also with everything it needs stored beside it. */
    @Test
    public void theUpdateOpensNoAccessThatWasOff() {
        device.install(FILLED, false);
        device.prefs().edit()
                .putBoolean("automation_enabled", false)
                .putBoolean("register_webhook_enabled", false)
                .putBoolean("fixed_port_enabled", false)
                .putBoolean("keep_alive_enabled", false)
                .remove("timer_state").remove("force_state").remove("profile_active").commit();
        Map<String, Object> before = device.stored();

        device.startAfterUpdate();
        settle();

        assertEquals(ADDED_BY_THIS_VERSION, changes(before, device.stored()));
        assertNull("the automation interface answers nobody", KeepADBAutomation.process(app,
                KeepADBAutomation.ACTION_WIFI_ADB_ON, TOKEN));
        assertTrue(device.gateway.writes.isEmpty());
        assertTrue(device.requestedServices().isEmpty());
        assertTrue(device.network.recordedRequests.isEmpty());
    }

    // ---- Explicit off and deadlines ----------------------------------------------------------------------

    @Test
    public void anExplicitOffSurvivesTheUpdateWithKeepAliveOn() {
        for (boolean lastIntentOn : new boolean[] {false, true}) {
            device.install(FILLED, false);
            device.prefs().edit().putBoolean("last_desired_on", lastIntentOn)
                    .remove("timer_state").remove("force_state").remove("profile_active").commit();

            List<String> expectedServices = lastIntentOn
                    ? Collections.singletonList(KeepADBService.class.getName()) : Collections.emptyList();
            for (int start = 1; start <= 2; start++) {
                device.startAfterUpdate();
                settle();
                assertEquals("start " + start, expectedServices, device.requestedServices());
            }

            assertTrue(device.gateway.writes.isEmpty());
            assertEquals(lastIntentOn, KeepADBPreferences.getLastDesiredOn(app));
            assertTrue(KeepADBPreferences.isKeepAliveEnabled(app));
        }
    }

    @Test
    public void runningDeadlinesKeepTheirEndAcrossTheUpdateAndAReboot() {
        device.install(FILLED, true);
        long timerEnd = device.clock.wall + 2 * HOUR;
        long forceEnd = device.clock.wall + 24 * HOUR;

        device.clock.advance(5 * MINUTE);
        device.startAfterUpdate();
        assertEquals(timerEnd, KeepADBTimer.status(app).endsAtWallMs);
        assertEquals(forceEnd, KeepADBForceMode.status(app).endsAtWallMs);

        device.clock.reboot(10 * MINUTE, MINUTE);
        device.startAfterUpdate();
        assertEquals(timerEnd, KeepADBTimer.status(app).endsAtWallMs);
        assertEquals(forceEnd, KeepADBForceMode.status(app).endsAtWallMs);
        assertTrue(device.gateway.writes.isEmpty());
    }

    @Test
    public void aTimerThatRanOutDuringTheUpdateSwitchesOffOnce() {
        device.install(FILLED, true);
        device.clock.advance(3 * HOUR);

        for (int start = 1; start <= 3; start++) {
            device.startAfterUpdate();
            settle();
            assertEquals("start " + start, Collections.singletonList(false), device.gateway.writes);
            assertFalse("Keep-Alive does not bring it back", KeepADBService.shouldRun(app));
        }
        assertTrue("the setting itself stays", KeepADBPreferences.isKeepAliveEnabled(app));
        assertFalse(KeepADBPreferences.getLastDesiredOn(app));
        assertNotNull("the user is told", posted(app, KeepADBTimerNotice.NOTIFICATION_ID));
        assertEquals("once", Collections.singletonList(KeepADBTimerNotice.NOTIFICATION_ID),
                device.deliveredNotices());
    }

    @Test
    public void aForceModeThatRanOutDuringTheUpdateGivesTheProtectionBack() {
        device.install(FILLED, true);
        device.prefs().edit().remove("timer_state").commit();
        connectTo(app, "Test Hotel", ELSEWHERE);
        device.startAfterUpdate();
        assertEquals(Decision.FORCE_MODE, KeepADBTrustedNetwork.evaluateCurrentWithoutOpenRule(app));

        device.clock.advance(25 * HOUR);
        device.startAfterUpdate();

        assertFalse(KeepADBForceMode.isActive(app));
        assertFalse(device.prefs().contains("force_state"));
        assertEquals(Decision.BLOCKED_NAME, KeepADBTrustedNetwork.evaluateCurrentWithoutOpenRule(app));
    }

    /** 1.18.0 was replaced while it still owed an off, a notice, a restart and a pairing clean-up. */
    @Test
    public void whatWasOwedAtTheUpdateIsSettledOnce() {
        device.install(PENDING, true);
        Map<String, Object> before = device.stored();

        device.startAfterUpdate();
        settle();

        Set<String> expected = new TreeSet<>(ADDED_BY_THIS_VERSION);
        for (String path : before.keySet()) {
            if (path.matches("keepadb_selfpair/.*|keepadb_prefs/(timer_|force_|restart_).*")) {
                expected.add("lost " + path);
            }
        }
        expected.add("changed keepadb_prefs/last_desired_on=false");
        // The notices look at the warnings, which records the ones that apply.
        assertEquals("hidden warnings stay hidden", MUTED, device.mutedWarnings());
        before.remove(WARNINGS);
        Map<String, Object> after = withoutEvents(device.stored());
        assertNotNull(after.remove(WARNINGS));
        assertEquals(expected, changes(before, after));
        after = withoutEvents(device.stored());
        assertEquals("one off, and the restart of an earlier boot switches nothing on",
                Collections.singletonList(false), device.gateway.writes);
        assertNotNull(posted(app, KeepADBTimerNotice.NOTIFICATION_ID));
        assertNotNull(posted(app, KeepADBForceNotice.NOTIFICATION_ID));

        device.startAfterUpdate();
        settle();
        assertEquals(Collections.emptySet(), changes(after, withoutEvents(device.stored())));
        assertEquals(1, device.gateway.writes.size());
        assertEquals("each notice once", Arrays.asList(KeepADBForceNotice.NOTIFICATION_ID,
                KeepADBTimerNotice.NOTIFICATION_ID), device.deliveredNotices());
    }

    // ---- Older data and interruptions ----------------------------------------------------------------------

    /** An update that skips 1.18.0: the one-time migrations of earlier versions still run. */
    @Test
    public void olderDataIsMigratedToTheStricterSide() {
        device.install(OLDER, false);
        Map<String, Object> before = device.stored();

        device.startAfterUpdate();
        settle();

        Set<String> expected = new TreeSet<>(ADDED_BY_THIS_VERSION);
        for (String path : before.keySet()) {
            if (path.matches("keepadb_prefs/(usb_|bssid_history_|advice_banner_|register_webhook_retry_).*")) {
                expected.add("lost " + path);
            }
        }
        expected.addAll(Arrays.asList(
                "added keepadb_prefs/notification_privacy_enabled=true",
                "added keepadb_prefs/widget_privacy_enabled=true",
                "added keepadb_prefs/privacy_split_initialized=true",
                "added keepadb_prefs/open_network_shutdown_enabled=false",
                "added keepadb_prefs/trusted_network_security_check=false",
                "added keepadb_prefs/onboarding_existing_install=true",
                "added keepadb_prefs/observation_history_discarded=true"));
        assertEquals(expected, changes(before, withoutEvents(device.stored())));
        assertEquals("the wide level stays, but stays named as such",
                ProtectionLevel.LEGACY_ALL_WIFI, KeepADBTrustedNetwork.getProtectionLevel(app));
    }

    /**
     * The process dies before its first, second, ... last write, then starts again: once with the
     * broadcast of the update repeated, once only because the user opens the app. Every time the
     * result is that of an undisturbed start, no setting and no hidden warning is different in
     * between, Wifi-ADB is switched as often as without the interruption, and both starts deliver
     * the notices and ask for the services of the undisturbed sequence. Only a notice whose delivery
     * was not stored yet comes twice.
     *
     * <p>Only writes that were completed before the death are covered, not an {@code apply()} the
     * death overtakes, see {@link KeepADBUpgradeTestSupport}.
     */
    @Test
    public void aStartKilledBeforeAnyOfItsWritesIsFinishedByTheNextOne() {
        assertTrue(killBeforeEveryWrite(MUTED, () -> device.install(FILLED, true)).isEmpty());
        killBeforeEveryWrite("", () -> device.install(FRESH, false));
        killBeforeEveryWrite("", () -> device.install(OLDER, false));
        assertTrue(killBeforeEveryWrite("", () -> device.install(FIXED_PORT_OPEN, true)).isEmpty());
        assertEquals("the owed off", Collections.singletonList(false),
                killBeforeEveryWrite(MUTED, () -> device.install(PENDING, true)));
    }

    @Test
    public void aTimerEndKilledBeforeAnyOfItsWritesIsFinishedByTheNextStart() {
        device.clock.advance(3 * HOUR);
        assertEquals(Collections.singletonList(false), killBeforeEveryWrite(MUTED, () -> {
            device.install(FILLED, true);
            // Its report about the off runs on its own thread and stores the real time.
            device.prefs().edit().putBoolean("register_webhook_enabled", false).commit();
        }));
    }

    /** Returns what the start wrote to the Wifi-ADB switch. */
    private List<Boolean> killBeforeEveryWrite(String muted, Runnable install) {
        List<Boolean> switched = killBeforeEveryWrite(muted, install, () -> device.startAfterUpdate());
        assertEquals(switched, killBeforeEveryWrite(muted, install, () -> device.openHome()));
        return switched;
    }

    private List<Boolean> killBeforeEveryWrite(String muted, Runnable install, Runnable recovery) {
        install.run();
        int writes = device.startAfterUpdate();
        List<Integer> healthyNotices = device.deliveredNotices();
        List<String> healthyServices = device.requestedServices();
        recovery.run();
        List<Integer> laterNotices = device.deliveredNotices();
        List<String> laterServices = device.requestedServices();
        Map<String, Object> undisturbed = withoutEvents(device.stored());
        List<Boolean> switched = device.gateway.writes;
        List<Boolean> notices = notices();
        assertTrue("the start must write something", writes > 0);

        for (int death = 0; death < writes; death++) {
            String at = "killed before write " + death + " of " + writes;
            install.run();
            assertEquals("seeded", muted, device.mutedWarnings());
            Map<String, Object> settings = device.stored("setting");

            assertEquals(at, death, device.startAfterUpdate(death));
            Map<String, Object> between = device.stored("setting");
            between.keySet().retainAll(settings.keySet());
            assertEquals(at, settings, between);
            assertEquals(at, muted, device.mutedWarnings());
            // The first start got through a part of the healthy sequence and did nothing twice.
            List<Integer> told = device.deliveredNotices();
            assertEquals(at, healthyNotices.subList(0, Math.min(told.size(), healthyNotices.size())), told);
            List<String> asked = device.requestedServices();
            assertEquals(at, healthyServices.subList(0, Math.min(asked.size(), healthyServices.size())), asked);
            // The next one tells what is left. It repeats a notice only if the death came between
            // posting it and storing that: twice under the same id rather than never.
            List<Integer> owedNotices = new ArrayList<>(healthyNotices);
            owedNotices.removeIf(id -> told.contains(id) && !device.prefs().contains(pendingKey(id)));
            owedNotices.addAll(laterNotices);

            recovery.run();
            assertEquals(at, owedNotices, device.deliveredNotices());
            assertEquals(at, laterServices, device.requestedServices());
            assertEquals(at, muted, device.mutedWarnings());
            Set<String> differences = changes(undisturbed, withoutEvents(device.stored()));
            // Not owed work: the next look at the warnings records which apply (the hidden ones are
            // compared above), and Home names no reason if the process died between the off and
            // storing it (#1446).
            differences.removeIf(change -> change.contains(WARNINGS)
                    || change.equals("lost keepadb_prefs/session_end_reason"));
            assertEquals(at, Collections.emptySet(), differences);
            assertEquals(at, switched, device.gateway.writes);
            assertEquals(at, notices, notices());
        }
        return switched;
    }

    // ---- Helpers ---------------------------------------------------------------------------------------------

    private static String pendingKey(int noticeId) {
        if (noticeId == KeepADBTimerNotice.NOTIFICATION_ID) return KeepADBTimer.KEY_NOTICE_PENDING;
        assertEquals("a notice the first start delivers", KeepADBForceNotice.NOTIFICATION_ID, noticeId);
        return KeepADBForceMode.KEY_NOTICE_PENDING;
    }

    /** Whether the user was told about the end of the timer and of the force mode. */
    private List<Boolean> notices() {
        return Arrays.asList(posted(app, KeepADBTimerNotice.NOTIFICATION_ID) != null,
                posted(app, KeepADBForceNotice.NOTIFICATION_ID) != null);
    }

    /** Without the diagnostics, and with the random ids of new warnings made equal. */
    private static Map<String, Object> withoutEvents(Map<String, Object> stored) {
        stored.remove(KeepADBUpgradeTestSupport.EVENTS);
        stored.computeIfPresent(WARNINGS, (key, value) -> ((String) value)
                .replaceAll("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", "id"));
        return stored;
    }

    /** The lists alone; a running force mode would override them. */
    private void assertDecision(Decision expected, String ssid, String bssid) {
        device.joinWifi(ssid, bssid, WifiInfo.SECURITY_TYPE_PSK);
        assertEquals(ssid + " " + bssid, expected, KeepADBTrustedNetwork.evaluateTrustLists(app));
    }
}
