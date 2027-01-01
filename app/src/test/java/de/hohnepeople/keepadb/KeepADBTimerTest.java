package de.hohnepeople.keepadb;

import static de.hohnepeople.keepadb.KeepADBForceTestSupport.HOUR;
import static de.hohnepeople.keepadb.KeepADBForceTestSupport.MINUTE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlarmManager;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import android.os.Looper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowLooper;

/**
 * #1000: the Wifi-ADB timer at its real call path. Start, extension and its cap, the manual on/off
 * that ends it, the expiry as a "manual off", the Keep-Alive overlay and its suppression between
 * expiry and end, process death, reboot with time left, expiry while the device was off, and the
 * fail-closed clock cases. Each rule from both sides.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBTimerTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private KeepADBForceTestSupport.TestClock clock;
    private KeepADBFakeSettingsGateway gateway;
    private final List<String> notices = new ArrayList<>();

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        resetState();
        clock = new KeepADBForceTestSupport.TestClock();
        KeepADBTimer.setClockForTesting(clock);
        KeepADBForceMode.setClockForTesting(clock);
        gateway = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(gateway);
        KeepADBTimer.setNoticeSink((app, reason) -> notices.add(reason == null ? "deadline" : reason));
    }

    @After
    public void tearDown() {
        resetState();
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
    }

    private void resetState() {
        prefs().edit().clear().commit();
        context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE).edit().clear().commit();
        context.getSharedPreferences("keepadb_diagnostics", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBEndpoint.resetForTesting();
        KeepADB.resetForTesting();
        KeepADBSelfPairCleanup.supersede(context);
        KeepADBRegisterClient.resetForTesting();
        context.getSystemService(NotificationManager.class).cancelAll();
        ShadowAlarmManager.reset();
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    /** Delivers the armed timer alarm the way the platform would, instead of calling restore(). */
    private boolean fireTimerAlarm() {
        ShadowAlarmManager alarms = shadowOf(context.getSystemService(AlarmManager.class));
        for (ShadowAlarmManager.ScheduledAlarm alarm : alarms.getScheduledAlarms()) {
            Intent fired = shadowOf(alarm.operation).getSavedIntent();
            if (KeepADBReceiver.ACTION_TIMER_EXPIRE.equals(fired.getAction())) {
                new KeepADBReceiver().onReceive(context, fired);
                return true;
            }
        }
        return false;
    }

    private void drainToggles() {
        ShadowLooper.idleMainLooper(5_000L, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    // ---- Start ------------------------------------------------------------------------------------

    @Test
    public void startSwitchesWifiAdbOnAndRunsForTheChosenDuration() {
        KeepADB.ToggleResult result = KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");

        assertEquals(KeepADB.ToggleResult.APPLIED, result);
        assertTrue(gateway.isEnabled(context));
        KeepADBTimer.Status status = KeepADBTimer.status(context);
        assertNotNull(status);
        assertEquals(30 * MINUTE, status.remainingMs);
        assertTrue("The start is an explicit on", KeepADBPreferences.getLastDesiredOn(context));
    }

    @Test
    public void theTimerIsAKeepAliveOverlayThatLeavesTheSettingAlone() {
        assertFalse(KeepADBPreferences.isKeepAliveEffective(context));

        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");

        assertTrue(KeepADBPreferences.isKeepAliveEffective(context));
        assertFalse("The stored setting is never written", KeepADBPreferences.isKeepAliveEnabled(context));
        assertFalse(prefs().contains("keep_alive_enabled"));
    }

    @Test
    public void startWithoutThePermissionLeavesNoTimerBehind() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);

        KeepADB.ToggleResult result = KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");

        assertEquals(KeepADB.ToggleResult.PERMISSION_MISSING, result);
        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
    }

    @Test
    public void startWithAnUnreadableBootCountIsRefused() {
        clock.bootCountReadable = false;

        assertNull(KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test"));
        assertFalse(gateway.isEnabled(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
    }

    @Test
    public void aNewStartReplacesTheRunningTimer() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_8, "test");
        clock.advance(HOUR);

        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");

        assertEquals(15 * MINUTE, KeepADBTimer.status(context).remainingMs);
    }

    @Test
    public void startArmsTheExpiryAlarmAtTheDeadline() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");

        ShadowAlarmManager alarms = shadowOf(context.getSystemService(AlarmManager.class));
        boolean armed = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : alarms.getScheduledAlarms()) {
            armed |= alarm.getTriggerAtMs() == clock.elapsed + 15 * MINUTE;
        }
        assertTrue("An alarm at the deadline", armed);

        KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
        for (ShadowAlarmManager.ScheduledAlarm alarm : alarms.getScheduledAlarms()) {
            assertFalse("A manual off cancels it",
                    alarm.getTriggerAtMs() == clock.elapsed + 15 * MINUTE);
        }
    }

    // ---- Extension --------------------------------------------------------------------------------

    @Test
    public void extendAddsOneHourToWhatIsLeft() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
        clock.advance(10 * MINUTE);

        assertTrue(KeepADBTimer.extend(context, "test"));

        assertEquals(20 * MINUTE + HOUR, KeepADBTimer.status(context).remainingMs);
    }

    @Test
    public void extendIsCappedAtTwentyFourHoursAndThenOffersNothing() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_8, "test");
        for (int i = 0; i < 20; i++) KeepADBTimer.extend(context, "test");

        KeepADBTimer.Status capped = KeepADBTimer.status(context);
        assertEquals(KeepADBTimer.MAX_REMAINING_MS, capped.remainingMs);
        assertFalse(capped.canExtend());
        assertFalse("At the cap a tap adds nothing", KeepADBTimer.extend(context, "test"));
        assertEquals(KeepADBTimer.MAX_REMAINING_MS, KeepADBTimer.status(context).remainingMs);
    }

    /** #1032: 24 h is the seventh duration and starts right at the cap. */
    @Test
    public void twentyFourHoursStartsAtTheCapWithoutExtension() {
        assertEquals("24h", KeepADBTimer.Duration.HOURS_24.token);
        assertEquals(24 * HOUR, KeepADBTimer.Duration.HOURS_24.millis);
        assertEquals(KeepADBTimer.MAX_REMAINING_MS, KeepADBTimer.Duration.HOURS_24.millis);
        assertEquals(KeepADBTimer.Duration.HOURS_24, KeepADBTimer.Duration.fromToken("24h"));
        assertEquals(7, KeepADBTimer.Duration.values().length);
        assertEquals(KeepADBTimer.Duration.HOURS_24,
                KeepADBTimer.Duration.values()[KeepADBTimer.Duration.values().length - 1]);

        KeepADB.ToggleResult result = KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_24, "test");

        assertTrue(result.isSuccess());
        assertTrue(gateway.isEnabled(context));
        KeepADBTimer.Status status = KeepADBTimer.status(context);
        assertEquals(KeepADBTimer.MAX_REMAINING_MS, status.remainingMs);
        assertFalse("A 24 h timer is already at the cap", status.canExtend());
        clock.advance(24 * HOUR - MINUTE);
        assertTrue(KeepADBTimer.isActive(context));
        clock.advance(2 * MINUTE);
        KeepADBTimer.finishIfExpired(context);
        assertFalse("It ends like every other duration", KeepADBTimer.isActive(context));
    }

    /**
     * #1032 Codex review: with the clock running, a fresh 24 h timer must not offer "+1 h" a
     * moment later, and a tap must not add the few seconds that passed.
     */
    @Test
    public void aRunningTwentyFourHourTimerDoesNotOfferAPartialExtension() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_24, "test");
        clock.advance(MINUTE);

        KeepADBTimer.Status status = KeepADBTimer.status(context);
        assertEquals(24 * HOUR - MINUTE, status.remainingMs);
        assertFalse(status.canExtend());
        assertFalse(KeepADBTimer.extend(context, "test"));
        assertEquals(24 * HOUR - MINUTE, KeepADBTimer.status(context).remainingMs);

        // The other side of the boundary: from 23 h left a whole hour fits again.
        clock.advance(HOUR - MINUTE);
        assertTrue(KeepADBTimer.status(context).canExtend());
        assertTrue(KeepADBTimer.extend(context, "test"));
        assertEquals(KeepADBTimer.MAX_REMAINING_MS, KeepADBTimer.status(context).remainingMs);
    }

    @Test
    public void extendableNeedsRoomForAWholeHour() {
        assertTrue(KeepADBTimer.extendable(23 * HOUR));
        assertFalse(KeepADBTimer.extendable(23 * HOUR + 1));
        assertFalse(KeepADBTimer.extendable(KeepADBTimer.MAX_REMAINING_MS));
        assertFalse(KeepADBTimer.extendable(0));
        assertTrue(KeepADBTimer.extendable(1));
    }

    @Test
    public void extendBelowTheCapStillOffersMore() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_8, "test");
        assertTrue(KeepADBTimer.status(context).canExtend());
    }

    @Test
    public void anExpiredTimerIsFinishedNotExtended() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(16 * MINUTE);

        assertFalse(KeepADBTimer.extend(context, "test"));
        drainToggles();
        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertEquals(1, notices.size());
    }

    // ---- Manual on/off ----------------------------------------------------------------------------

    @Test
    public void aManualOffEndsTheTimerWithoutANotice() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");

        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);

        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(gateway.isEnabled(context));
        assertTrue(notices.isEmpty());
        assertFalse(KeepADBPreferences.isKeepAliveEffective(context));
    }

    @Test
    public void aManualOnWithoutATimerEndsItAndLeavesWifiAdbOn() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        gateway.setEnabledByUser(false);

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        assertFalse(KeepADBTimer.isActive(context));
        assertTrue(gateway.isEnabled(context));
        clock.advance(2 * HOUR);
        KeepADBTimer.finishIfExpired(context);
        assertTrue("No timer left to switch it off", gateway.isEnabled(context));
    }

    @Test
    public void anAutomaticWriteDoesNotEndTheTimer() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");

        KeepADB.setEnabled(context, true, "keep_alive_check");
        drainToggles();

        assertTrue(KeepADBTimer.isActive(context));
    }

    // ---- Expiry -----------------------------------------------------------------------------------

    @Test
    public void expiryTurnsWifiAdbOffAsAnExplicitOffAndPostsTheNotice() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(15 * MINUTE);

        assertTrue(KeepADBTimer.finishIfExpired(context));
        drainToggles();

        assertFalse(gateway.isEnabled(context));
        assertFalse("Keep-Alive waits for the next deliberate on", KeepADBPreferences.getLastDesiredOn(context));
        assertTrue("The stored Keep-Alive setting stays as it was", KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(1, notices.size());
        assertEquals("deadline", notices.get(0));
    }

    @Test
    public void theEndHappensOnceWhateverTheNumberOfDrivers() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(20 * MINUTE);

        assertTrue(KeepADBTimer.finishIfExpired(context));
        assertFalse(KeepADBTimer.finishIfExpired(context));
        KeepADBTimer.restore(context);
        drainToggles();

        assertEquals(1, notices.size());
    }

    @Test
    public void betweenExpiryAndEndNothingKeepsWifiAdbAliveNotEvenTheStoredSettingOrForce() {
        // Codex review: every other guard condition holds (Wi-Fi up, Force makes it trusted, the
        // stored Keep-Alive is on), so only the timer's deadline can flip the guard.
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBForceTestSupport.connectTo(context, KeepADBForceTestSupport.SSID, KeepADBForceTestSupport.BSSID);
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOURS_24, false));
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        assertTrue("Control: permitted before the deadline",
                KeepADBService.isAutoEnableStillPermittedIgnoringBackoff(context));

        clock.advance(15 * MINUTE); // no driver has run yet

        assertTrue(KeepADBTimer.isExpiryPending(context));
        assertFalse(KeepADBPreferences.isKeepAliveEffective(context));
        assertFalse("The auto-enable guard refuses",
                KeepADBService.isAutoEnableStillPermittedIgnoringBackoff(context));
    }

    // ---- Codex review: the switch-off is an obligation until it is seen ---------------------------

    @Test
    public void aCrashBetweenTheEndAndTheOffWriteIsRepairedByTheNextDriver() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        // What the end's single commit leaves behind when the process dies before the write.
        prefs().edit().remove(KeepADBTimer.KEY_STATE)
                .putBoolean(KeepADBTimer.KEY_SHUTDOWN_PENDING, true)
                .putBoolean(KeepADBPreferences.KEY_LAST_DESIRED_ON, false).commit();
        assertTrue(gateway.isEnabled(context));
        assertFalse("Keep-Alive stays suppressed", KeepADBPreferences.isKeepAliveEffective(context));

        KeepADBTimer.restore(context);
        drainToggles();

        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBTimer.isShutdownPending(context));
        assertTrue("Settled: the stored setting decides again", KeepADBPreferences.isKeepAliveEffective(context)
                || !KeepADBPreferences.getLastDesiredOn(context));
    }

    @Test
    public void aRejectedOffKeepsTheObligationAndTheOffIntentUntilItSticks() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(15 * MINUTE);
        gateway.setWriteSuccess(false);

        assertTrue(KeepADBTimer.finishIfExpired(context));
        drainToggles();

        assertTrue(gateway.isEnabled(context));
        assertTrue(KeepADBTimer.isShutdownPending(context));
        assertTrue("No 'Wifi-ADB off' notice while it is on", notices.isEmpty());
        assertTrue("A retry alarm is armed", fireTimerAlarm());
        drainToggles();
        assertFalse("A rolled-back intent is asserted again", KeepADBPreferences.getLastDesiredOn(context));
        assertFalse(KeepADBPreferences.isKeepAliveEffective(context));
        assertTrue(notices.isEmpty());

        gateway.setWriteSuccess(true);
        assertTrue("Still armed while the off is outstanding", fireTimerAlarm());
        drainToggles();

        assertFalse(gateway.isEnabled(context));
        assertFalse("Settled by the write itself, no extra call", KeepADBTimer.isShutdownPending(context));
        assertEquals("The notice follows the real off, once", 1, notices.size());
    }

    @Test
    public void aDelayedOffThatSucceedsSettlesSoALaterExternalEnableStays() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(15 * MINUTE);
        // A recent automatic write puts the expiry's off into the debounce window.
        KeepADB.setEnabled(context, true, "keep_alive_check");

        KeepADBTimer.finishIfExpired(context);
        assertTrue("Debounced: still outstanding", KeepADBTimer.isShutdownPending(context));
        // Past the debounce window, before the timer's own re-check at window + 500 ms.
        ShadowLooper.idleMainLooper(KeepADB.TOGGLE_COOLDOWN_MS + 100L, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertFalse(gateway.isEnabled(context));
        assertFalse("The delayed off itself settled the obligation", KeepADBTimer.isShutdownPending(context));
        drainToggles();

        gateway.setEnabledByUser(true); // the user enables it in Android's settings
        fireTimerAlarm();
        KeepADBTimer.restore(context);
        drainToggles();
        assertTrue("A settled end never switches it off again", gateway.isEnabled(context));
    }

    @Test
    public void aFailedManualOffSurvivesARebootAsAnOff() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        gateway.setWriteSuccess(false);
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);
        assertTrue(KeepADBTimer.isShutdownPending(context));

        // Reboot: Android switches Wifi-ADB off itself; the process starts fresh.
        clock.reboot(MINUTE, MINUTE);
        gateway.setWriteSuccess(true);
        gateway.setEnabledByUser(false);
        KeepADB.resetForTesting();
        KeepADB.setGatewayForTesting(gateway);
        KeepADBTimer.settleShutdown(context); // what KeepADBApplication.onCreate does
        shadowOf((Application) context).clearStartedServices();
        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertFalse(KeepADBTimer.isShutdownPending(context));
        assertFalse("The user's off survives", KeepADBPreferences.getLastDesiredOn(context));
        assertFalse(KeepADBService.shouldRun(context));
        assertNull("Boot recovery does not start", shadowOf((Application) context).getNextStartedService());
    }

    @Test
    public void aFailedManualOffLeavesTheOffAsAnObligation() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        gateway.setWriteSuccess(false);

        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);

        assertFalse(KeepADBTimer.isActive(context));
        assertTrue(gateway.isEnabled(context));
        assertTrue(KeepADBTimer.isShutdownPending(context));
        gateway.setWriteSuccess(true);
        assertTrue(fireTimerAlarm());
        drainToggles();
        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBTimer.isShutdownPending(context));
    }

    @Test
    public void afterARebootTheServiceRestoresWifiAdbForTheTimeLeft() {
        // Codex review: run the service the boot path starts, through the real enable attempt.
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBForceTestSupport.connectTo(context, KeepADBForceTestSupport.SSID, KeepADBForceTestSupport.BSSID);
        KeepADBTrustedNetwork.addBssid(context, KeepADBForceTestSupport.BSSID, KeepADBForceTestSupport.SSID);
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        clock.reboot(MINUTE, MINUTE);
        gateway.setEnabledByUser(false);
        KeepADB.resetForTesting();
        KeepADB.setGatewayForTesting(gateway);
        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));

        ServiceController<KeepADBService> controller = Robolectric.buildService(KeepADBService.class);
        try {
            controller.create();
            controller.get().onStartCommand(new Intent(context, KeepADBService.class), 0, 1);
            ShadowLooper.idleMainLooper();
            android.os.SystemClock.sleep(1600);
            controller.get().recheckAndEnable();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1600));
        } finally {
            controller.destroy();
        }

        assertTrue("The timer, not the stored setting, kept it alive", gateway.isEnabled(context));
    }

    @Test
    public void aManualOnSettlesAnOutstandingOff() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        gateway.setWriteSuccess(false);
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);
        assertTrue(KeepADBTimer.isShutdownPending(context));
        gateway.setWriteSuccess(true);

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        assertFalse(KeepADBTimer.isShutdownPending(context));
        KeepADBTimer.restore(context);
        drainToggles();
        assertTrue("Nothing switches the user's on off again", gateway.isEnabled(context));
    }

    @Test
    public void aManualOnAfterAnOutstandingEndDropsTheOffNotice() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(15 * MINUTE);
        gateway.setWriteSuccess(false);
        KeepADBTimer.finishIfExpired(context);
        assertTrue(KeepADBTimer.isShutdownPending(context));
        gateway.setWriteSuccess(true);

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        fireTimerAlarm();
        KeepADBTimer.restore(context);
        drainToggles();

        assertTrue(gateway.isEnabled(context));
        assertTrue("No 'Wifi-ADB off' notice after the user switched it on", notices.isEmpty());
    }

    // ---- Review #1000 (Claude S4) ------------------------------------------------------------------

    @Test
    public void anExpiryWhileWifiAdbIsAlreadyOffStopsTheService() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        gateway.setEnabledByUser(false); // left the trusted Wi-Fi: Android dropped it, the timer waits
        clock.advance(16 * MINUTE);
        shadowOf((Application) context).clearStartedServices();
        // #1172: the timer's service start reached onStartCommand() long ago.
        KeepADBService.resetStartPendingForTests();

        assertTrue(KeepADBTimer.finishIfExpired(context));

        Intent stopped = shadowOf((Application) context).getNextStoppedService();
        assertNotNull("Nothing was written, yet the timer's service must stop", stopped);
        assertEquals(KeepADBService.class.getName(), stopped.getComponent().getClassName());
    }

    @Test
    public void allowingANetworkFromTheTrustPromptKeepsTheTimer() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        gateway.setEnabledByUser(false);

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_NETWORK_TRUST_PROMPT);

        assertTrue("The prompt answers a network question, not the limit", KeepADBTimer.isActive(context));
        assertTrue(gateway.isEnabled(context));
    }

    @Test
    public void aTimerOffThatIsNoLongerOwedIsNeitherRecordedNorWritten() {
        // The race the review found: a driver looked while the off was owed, then a manual "on"
        // settled it. Under the KeepADB monitor the timer's off and its intent are dropped.
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        assertFalse(KeepADBTimer.isShutdownPending(context));

        KeepADB.recordTimerOffIntent(context);
        KeepADB.ToggleResult result = KeepADB.setEnabled(context, false, KeepADB.SOURCE_TIMER_EXPIRY);
        drainToggles();

        assertEquals(KeepADB.ToggleResult.SUPERSEDED, result);
        assertTrue(gateway.isEnabled(context));
        assertTrue("The user's on stays the intent", KeepADBPreferences.getLastDesiredOn(context));
    }

    @Test
    public void aClockSetBroadcastFinishesATimerTheClockEnded() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
        clock.setWallClock(clock.wall + 2 * HOUR);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_TIME_CHANGED));
        drainToggles();

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertFalse(gateway.isEnabled(context));
    }

    @Test
    public void theApplicationRegistersTheNoticeSinkAndSettlesAnInterruptedOff() {
        KeepADBTimer.resetForTesting();
        KeepADBTimer.setClockForTesting(clock);
        prefs().edit().putBoolean(KeepADBTimer.KEY_SHUTDOWN_PENDING, true)
                .putBoolean(KeepADBTimer.KEY_NOTICE_PENDING, true).commit();
        gateway.setEnabledByUser(true);

        ((KeepADBApplication) context).onCreate();
        drainToggles();

        assertTrue("The production sink is registered", KeepADBTimer.hasNoticeSinkForTesting());
        assertFalse(gateway.isEnabled(context));
        KeepADBTimer.restore(context);
        assertFalse(KeepADBTimer.isShutdownPending(context));
    }

    @Test
    public void aSuccessfulManualOffSettlesAtOnce() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");

        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);

        assertFalse(KeepADBTimer.isShutdownPending(context));
    }

    @Test
    public void oneMillisecondBeforeTheDeadlineTheTimerStillHolds() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(15 * MINUTE - 1);

        assertFalse(KeepADBTimer.finishIfExpired(context));
        assertTrue(KeepADBTimer.isActive(context));
        assertTrue(KeepADBPreferences.isKeepAliveEffective(context));
        assertTrue(gateway.isEnabled(context));
    }

    @Test
    public void expiryWithoutThePermissionStillRecordsTheOff() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        clock.advance(16 * MINUTE);

        assertTrue(KeepADBTimer.finishIfExpired(context));

        assertFalse(KeepADBPreferences.getLastDesiredOn(context));
    }

    @Test
    public void theAlarmBroadcastFinishesTheTimer() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(15 * MINUTE);

        new KeepADBReceiver().onReceive(context,
                new Intent(context, KeepADBReceiver.class).setAction(KeepADBReceiver.ACTION_TIMER_EXPIRE));
        drainToggles();

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertEquals(1, notices.size());
    }

    // ---- Process death, reboot, clocks ------------------------------------------------------------

    @Test
    public void theStateSurvivesProcessDeathThroughPreferencesOnly() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        String stored = prefs().getString(KeepADBTimer.KEY_STATE, null);
        KeepADBTimer.resetForTesting();
        KeepADBTimer.setClockForTesting(clock);
        clock.advance(10 * MINUTE);

        assertNotNull(stored);
        assertEquals(50 * MINUTE, KeepADBTimer.status(context).remainingMs);
    }

    @Test
    public void aRebootWithTimeLeftKeepsTheTimerAndKeepAliveEffective() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        clock.reboot(5 * MINUTE, 2 * MINUTE);
        gateway.setEnabledByUser(false); // Android resets Wireless Debugging on boot

        shadowOf((Application) context).clearStartedServices();
        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        KeepADBTimer.Status status = KeepADBTimer.status(context);
        assertNotNull(status);
        assertEquals(53 * MINUTE, status.remainingMs);
        // Codex review: the boot path really starts the service that restores Wifi-ADB.
        Intent started = shadowOf((Application) context).getNextStartedService();
        assertNotNull("The boot path starts the Keep-Alive service", started);
        assertEquals(KeepADBService.class.getName(), started.getComponent().getClassName());
        assertTrue(KeepADBPreferences.isKeepAliveEffective(context));
        assertTrue("The intent is still on, so Keep-Alive restores", KeepADBPreferences.getLastDesiredOn(context));
        assertTrue(notices.isEmpty());
    }

    @Test
    public void afterTheRebootTheBudgetIsReboundSoAClockSetBackCannotExtendIt() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        clock.reboot(5 * MINUTE, 2 * MINUTE);
        KeepADBTimer.restore(context); // the first driver of the new boot rebinds

        clock.setWallClock(clock.wall - 3 * HOUR);
        clock.elapsed += MINUTE;

        assertEquals(52 * MINUTE, KeepADBTimer.status(context).remainingMs);
    }

    @Test
    public void expiryWhileTheDeviceWasOffKeepsWifiAdbOffAfterTheBoot() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.reboot(30 * MINUTE, MINUTE);
        gateway.setEnabledByUser(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        drainToggles();

        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(gateway.isEnabled(context));
        assertFalse("Keep-Alive finds an explicit off", KeepADBPreferences.getLastDesiredOn(context));
        assertFalse(KeepADBService.shouldRun(context));
        assertEquals(KeepADBTimer.REASON_WHILE_OFF, notices.get(0));
    }

    @Test
    public void aWallClockBeforeTheBaseAfterARebootFailsClosed() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_8, "test");
        clock.reboot(MINUTE, MINUTE);
        clock.setWallClock(clock.wall - 2 * HOUR);

        assertFalse(KeepADBTimer.isActive(context));
        assertTrue(KeepADBTimer.finishIfExpired(context));
        drainToggles();
        assertEquals(KeepADBTimer.REASON_SAFETY, notices.get(0));
    }

    @Test
    public void anUnreadableBootCountEndsARunningTimer() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_8, "test");
        clock.bootCountReadable = false;

        assertFalse(KeepADBTimer.isActive(context));
        assertTrue(KeepADBTimer.finishIfExpired(context));
        drainToggles();
        assertEquals(KeepADBTimer.REASON_SAFETY, notices.get(0));
    }

    @Test
    public void aClockSetForwardEndsItEarly() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_2, "test");
        clock.setWallClock(clock.wall + 3 * HOUR);

        assertFalse(KeepADBTimer.isActive(context));
    }

    // ---- Storage ----------------------------------------------------------------------------------

    @Test
    public void aBudgetAboveTheCapReadsAsDamaged() {
        assertNull(KeepADBTimer.decode("1;" + (KeepADBTimer.MAX_REMAINING_MS + 1) + ";1800000000000;5;41"));
        assertNotNull(KeepADBTimer.decode("1;" + KeepADBTimer.MAX_REMAINING_MS + ";1800000000000;5;41"));
        assertNull(KeepADBTimer.decode("1;0;1800000000000;5;41"));
        assertNull(KeepADBTimer.decode("2;3600000;1800000000000;5;41"));
        assertNull(KeepADBTimer.decode("1;abc;1800000000000;5;41"));
    }

    @Test
    public void theDefaultDurationIsOneHourAndUnknownTokensFallBackToIt() {
        assertEquals(KeepADBTimer.Duration.HOUR_1, KeepADBPreferences.getTimerDefaultDuration(context));
        KeepADBPreferences.setTimerDefaultDuration(context, KeepADBTimer.Duration.HOURS_4);
        assertEquals(KeepADBTimer.Duration.HOURS_4, KeepADBPreferences.getTimerDefaultDuration(context));
        prefs().edit().putString(KeepADBPreferences.KEY_TIMER_DEFAULT_DURATION, "99d").commit();
        assertEquals(KeepADBTimer.Duration.HOUR_1, KeepADBPreferences.getTimerDefaultDuration(context));
    }

    // ---- Follow-ups #1007-#1014 ------------------------------------------------------------------

    private boolean endNoticePosted() {
        return shadowOf(context.getSystemService(NotificationManager.class))
                .getNotification(KeepADBTimerNotice.NOTIFICATION_ID) != null;
    }

    @Test
    public void aManualOnCancelsAPostedEndNotice() {
        // #1008: the notice was posted at the end; an hour later the user switches Wifi-ADB on.
        assertTrue(KeepADBTimerNotice.postExpired(context, null));
        assertTrue(endNoticePosted());

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_TILE);

        assertTrue(gateway.isEnabled(context));
        assertFalse("'Wifi-ADB off' must not stay after a manual on", endNoticePosted());
    }

    @Test
    public void allowingFromTheTrustPromptAlsoCancelsAPostedEndNotice() {
        assertTrue(KeepADBTimerNotice.postExpired(context, null));

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_NETWORK_TRUST_PROMPT);

        assertFalse(endNoticePosted());
    }

    @Test
    public void aManualOnThatFinishesAnExpiredTimerLeavesNoEndNoticeBehind() {
        // #1008: the deadline passed while Wifi-ADB was off and no driver has finished the end yet
        // (the alarm is inexact). The manual on finishes it, which posts the notice; the notice
        // must be cancelled afterwards, not before.
        KeepADBTimer.setNoticeSink(KeepADBTimerNotice.SINK);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        gateway.setEnabledByUser(false);
        clock.advance(20 * MINUTE);
        assertTrue(KeepADBTimer.isExpiryPending(context));

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_TILE);
        drainToggles();

        assertTrue(gateway.isEnabled(context));
        assertFalse("'Wifi-ADB off' must not claim the state of a switched-on Wifi-ADB",
                endNoticePosted());
        assertFalse(KeepADBTimer.isShutdownPending(context));
    }

    @Test
    public void aManualOffOrAnAutomaticOnKeepsThePostedEndNotice() {
        assertTrue(KeepADBTimerNotice.postExpired(context, null));

        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);
        assertTrue("An off agrees with the notice", endNoticePosted());
        KeepADB.setEnabled(context, true, "keep_alive_check");
        drainToggles();
        assertTrue("Only a deliberate on supersedes it", endNoticePosted());
    }

    @Test
    public void aStartWhoseWriteIsRejectedLeavesNoTimer() {
        // #1009: the UI says the start failed, so nothing may wait and end with an "off" notice.
        gateway.setWriteSuccess(false);

        KeepADB.ToggleResult result = KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");

        assertEquals(KeepADB.ToggleResult.WRITE_REJECTED, result);
        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertFalse(KeepADBPreferences.isKeepAliveEffective(context));
        clock.advance(2 * HOUR);
        assertFalse(KeepADBTimer.finishIfExpired(context));
        assertTrue("No end for a start that never switched on", notices.isEmpty());
    }

    @Test
    public void aStartRefusedWithASecurityExceptionLeavesNoTimer() {
        gateway.setWriteThrowsSecurityException(true);

        KeepADB.ToggleResult result = KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");

        assertEquals(KeepADB.ToggleResult.SECURITY_EXCEPTION, result);
        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
    }

    @Test
    public void aFailedRestartKeepsTheTimerThatWasRunning() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
        clock.advance(10 * MINUTE);
        gateway.setWriteSuccess(false);

        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_8, "test");

        KeepADBTimer.Status status = KeepADBTimer.status(context);
        assertNotNull("Wifi-ADB is still on: its limit must stay", status);
        assertEquals(20 * MINUTE, status.remainingMs);
    }

    private void leaveAnOutstandingOff() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        gateway.setWriteSuccess(false);
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);
        assertTrue(KeepADBTimer.isShutdownPending(context));
        gateway.setWriteSuccess(true);
    }

    @Test
    public void aSelfPairingOnSettlesNoOutstandingTimerOff() {
        // #1010: the self-pairing setup ends nothing and settles nothing.
        leaveAnOutstandingOff();

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_SELF_PAIRING);

        assertTrue("The timer's off is still owed", KeepADBTimer.isShutdownPending(context));
        KeepADBTimer.restore(context);
        drainToggles();
        assertFalse("The owed off is carried out", gateway.isEnabled(context));
    }

    @Test
    public void aSelfPairingOffThatTheReadbackConfirmsSettlesTheOutstandingOff() {
        leaveAnOutstandingOff();

        KeepADB.setEnabled(context, false, KeepADB.SOURCE_SELF_PAIRING);

        assertFalse(gateway.isEnabled(context));
        assertFalse("Wifi-ADB is off: nothing is owed any more", KeepADBTimer.isShutdownPending(context));
    }

    @Test
    public void aPendingAutomaticOnAcrossTheDeadlineDoesNotSwitchWifiAdbBackOn() {
        // #1013: Wifi-ADB is already off at the deadline, so the timer writes nothing; a debounced
        // automatic on planned just before must not fire afterwards and record "on" again.
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        gateway.setEnabledByUser(false);
        KeepADB.ToggleResult planned = KeepADB.setEnabled(context, true, "keep_alive_check");
        assertEquals("Within the window after the start's own write", KeepADB.ToggleResult.SCHEDULED, planned);
        clock.advance(15 * MINUTE);

        assertTrue(KeepADBTimer.finishIfExpired(context));
        drainToggles();

        assertFalse("Still off after the pending on's window", gateway.isEnabled(context));
        assertFalse("The off intent stands", KeepADBPreferences.getLastDesiredOn(context));
        assertFalse(KeepADB.isTogglePending());
        assertFalse(KeepADBTimer.isShutdownPending(context));
    }

    @Test
    public void aPendingAutomaticOnWithAGuardLeavesNoStaleOnIntentAtTheDeadline() {
        // #1013: timer-only session; the guard would abort and roll back to the baseline "on".
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        gateway.setEnabledByUser(false);
        KeepADB.setEnabled(context, true, "keep_alive_check",
                app -> KeepADBPreferences.isKeepAliveEffective(app));
        clock.advance(15 * MINUTE);

        assertTrue(KeepADBTimer.finishIfExpired(context));
        drainToggles();

        assertFalse(gateway.isEnabled(context));
        assertFalse("No stale on intent", KeepADBPreferences.getLastDesiredOn(context));
    }

    @Test
    public void aPendingAutomaticOnThatTheLooperAlreadyDispatchedFindsItselfSupersededAtTheDeadline() {
        // #1013: dropping the posted callback is not enough. The debounce runnable may already be
        // dispatched and waiting for the KeepADB monitor while the deadline's off intent is
        // recorded; it must find its intent token out of date instead of writing "on".
        List<Runnable> posted = new ArrayList<>();
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler() {
            @Override
            public void postDelayed(Runnable runnable, long delayMs) {
                posted.add(runnable);
                super.postDelayed(runnable, delayMs);
            }
        };
        scheduler.setClockMs(100_000L);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        gateway.setEnabledByUser(false);
        assertEquals(KeepADB.ToggleResult.SCHEDULED, KeepADB.setEnabled(context, true, "keep_alive_check"));
        assertEquals(1, posted.size());
        int writesBefore = gateway.writes.size();
        clock.advance(15 * MINUTE);

        assertTrue(KeepADBTimer.finishIfExpired(context));
        posted.get(0).run();

        assertEquals("The superseded runnable writes nothing", writesBefore, gateway.writes.size());
        assertFalse(gateway.isEnabled(context));
        assertFalse("The off intent stands", KeepADBPreferences.getLastDesiredOn(context));
        assertFalse(KeepADB.isTogglePending());
    }

    @Test
    public void thePendingTimerOffItselfIsNotSupersededByARepeatedDriver() {
        // The other side of #1013: only a pending automatic "on" gives way, not the timer's own
        // debounced "off" that a later driver finds still waiting.
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(15 * MINUTE);
        KeepADB.setEnabled(context, true, "keep_alive_check");
        assertTrue(KeepADBTimer.finishIfExpired(context));
        assertTrue("The timer's off waits in the debounce window", KeepADB.isTogglePending());

        KeepADB.recordTimerOffIntent(context);

        assertTrue("Still pending", KeepADB.isTogglePending());
        drainToggles();
        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBTimer.isShutdownPending(context));
    }

    @Test
    public void aDebouncedTimerOffSettledByAReadbackBeforeItFiresWritesNothing() {
        // #1014: the off waits in the debounce window; the user switches Wifi-ADB off in Android's
        // settings, a driver's readback settles the obligation (no newer token), and the user
        // switches it on again. The waiting off must not switch it off once more.
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        clock.advance(15 * MINUTE);
        KeepADB.setEnabled(context, true, "keep_alive_check");
        assertTrue(KeepADBTimer.finishIfExpired(context));
        assertTrue(KeepADB.isTogglePending());
        int writesBefore = gateway.writes.size();

        gateway.setEnabledByUser(false);
        KeepADBTimer.settleShutdown(context);
        assertFalse("Settled by the readback", KeepADBTimer.isShutdownPending(context));
        assertTrue("Same intent, no newer token", KeepADB.isTogglePending());
        // The settings observer consumes the flag on the user's off; only the rollback sets it again.
        KeepADB.consumeUserDisabled();
        gateway.setEnabledByUser(true);
        drainToggles();

        assertEquals("The settled off is dropped, not written", writesBefore, gateway.writes.size());
        assertTrue(gateway.isEnabled(context));
        assertFalse("The off intent stays", KeepADBPreferences.getLastDesiredOn(context));
        assertTrue("The rollback restores both memory flags", KeepADB.wasLastExplicitIntentOff(context));
        assertTrue(KeepADB.isUserDisabled());
    }

    // ---- #1016: a debounced start --------------------------------------------------------------

    /** A manual off right before: the start's switch-on waits out the manual re-enable gap. */
    private KeepADB.ToggleResult startInsideTheReenableGap(KeepADBTimer.Duration duration) {
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);
        KeepADB.ToggleResult result = KeepADBTimer.start(context, duration, "test");
        assertEquals("Precondition: the switch-on is debounced", KeepADB.ToggleResult.SCHEDULED, result);
        return result;
    }

    /** #1467: the setup's start asks the network protection again when it finally writes. */
    @Test
    public void aGuardThatRefusesLeavesNoTimerAtOnceAndAfterTheGap() {
        KeepADB.ToggleResult refused = KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1,
                "test", app -> false, null);
        assertEquals(KeepADB.ToggleResult.GUARD_ABORTED, refused);
        assertFalse(KeepADBTimer.isActive(context));

        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);
        boolean[] allowed = {true};
        assertEquals(KeepADB.ToggleResult.SCHEDULED, KeepADBTimer.start(context,
                KeepADBTimer.Duration.HOUR_1, "test", app -> allowed[0], null));
        allowed[0] = false;
        drainToggles();
        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBTimer.isActive(context));
    }

    @Test
    public void theWidgetJobKeepsTheWaitingCardOfADebouncedStart() {
        // #1461: the switch-on still waits and the service is not in the foreground yet.
        gateway.setEnabledByUser(true);
        startInsideTheReenableGap(KeepADBTimer.Duration.HOUR_1);
        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBService.isForegroundRunning());
        assertNotNull("Precondition: the waiting card is up", endpointCard());
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.0.2.10", 40123, 1L);

        runWidgetJob();

        assertNotNull("The waiting card stays", endpointCard());
        assertFalse("#1445: the old endpoint is still forgotten",
                KeepADBEndpointCoordinator.snapshot().hasEndpoint());

        // Without a pending switch-on, an off seen by the job still removes the card.
        drainToggles();
        gateway.setEnabledByUser(false);
        assertFalse(KeepADB.isTogglePending());
        KeepADBNotification.renderEndpoint(context, "192.0.2.10", 40123);
        assertNotNull(endpointCard());
        runWidgetJob();
        assertNull(endpointCard());
    }

    @Test
    public void theWidgetJobRemovesTheCardWhileOnlyASwitchOffIsPending() {
        // #1461: only a waiting switch-on keeps the card.
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_TILE);
        KeepADB.setEnabled(context, false, "keep_alive_check");
        assertTrue("Precondition: the switch-off is debounced", KeepADB.isTogglePending());
        gateway.setEnabledByUser(false);
        KeepADBNotification.renderEndpoint(context, "192.0.2.10", 40123);
        assertNotNull(endpointCard());

        runWidgetJob();

        assertNull(endpointCard());
    }

    private void runWidgetJob() {
        Robolectric.buildService(KeepADBWidgetRefreshJob.class).create().get().onStartJob(null);
    }

    private android.app.Notification endpointCard() {
        return shadowOf(context.getSystemService(NotificationManager.class))
                .getNotification(KeepADBNotification.NOTIFICATION_ID);
    }

    @Test
    public void aDebouncedStartWhoseDelayedWriteIsRejectedLeavesNoTimer() {
        gateway.setEnabledByUser(true);
        startInsideTheReenableGap(KeepADBTimer.Duration.HOUR_1);
        assertTrue("Effective from the first instant, as before", KeepADBTimer.isActive(context));
        gateway.setWriteSuccess(false);

        drainToggles();

        assertFalse(gateway.isEnabled(context));
        assertFalse("No timer for a switch-on that never happened", KeepADBTimer.isActive(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertFalse(KeepADBPreferences.isKeepAliveEffective(context));
        clock.advance(2 * HOUR);
        assertFalse(KeepADBTimer.finishIfExpired(context));
        assertTrue("No 'off' notice for it either", notices.isEmpty());
    }

    @Test
    public void aDebouncedStartRefusedWithASecurityExceptionLeavesNoTimer() {
        gateway.setEnabledByUser(true);
        startInsideTheReenableGap(KeepADBTimer.Duration.HOUR_1);
        gateway.setWriteThrowsSecurityException(true);

        drainToggles();

        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
    }

    @Test
    public void aDebouncedStartThatGoesThroughKeepsItsTimer() {
        // The other side: the hook must not undo a start whose delayed write succeeded.
        gateway.setEnabledByUser(true);
        startInsideTheReenableGap(KeepADBTimer.Duration.MINUTES_30);

        drainToggles();

        assertTrue(gateway.isEnabled(context));
        assertEquals(30 * MINUTE, KeepADBTimer.status(context).remainingMs);
        gateway.setWriteSuccess(false);
        KeepADB.setEnabled(context, true, "keep_alive_check");
        drainToggles();
        assertTrue("A later failed timer-unrelated write leaves it", KeepADBTimer.isActive(context));
    }

    @Test
    public void aDebouncedStartSupersededByAManualOffEndsWithWifiAdbOff() {
        // A superseded start is left to the newer intent: a manual off ends the timer.
        gateway.setEnabledByUser(true);
        startInsideTheReenableGap(KeepADBTimer.Duration.HOUR_1);

        KeepADB.setEnabled(context, false, KeepADB.SOURCE_TILE);
        drainToggles();

        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(KeepADBPreferences.getLastDesiredOn(context));
    }

    @Test
    public void anImmediateFailedStartIsUndoneOnceAndLoggedOnce() {
        gateway.setWriteSuccess(false);

        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        drainToggles();

        assertFalse(KeepADBTimer.isActive(context));
        String journal = KeepADBDiagnostics.export(context);
        assertTrue(journal, journal.contains("outcome=cancelled detail=result=WRITE_REJECTED"));
        assertFalse("The delayed hook stands aside for an immediate failure",
                journal.contains("detail=result=WRITE_REJECTED delayed"));
    }

    @Test
    public void aDelayedFailureLeavesAStateThatReplacedTheStartAlone() {
        gateway.setEnabledByUser(true);
        startInsideTheReenableGap(KeepADBTimer.Duration.HOUR_1);
        assertTrue("+1 h inside the gap gives the timer a new state", KeepADBTimer.extend(context, "test"));
        gateway.setWriteSuccess(false);

        drainToggles();

        assertNotNull("Only the start's own state is undone", KeepADBTimer.status(context));
    }

    @Test
    public void aDelayedFailedRestartKeepsTheTimerThatWasRunning() {
        // Codex review #1016: the replaced timer comes back with its own deadline.
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
        // An "off" intent right after the start's own write: the next start's on waits out the gap.
        KeepADB.recordExplicitIntent(context, false);
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_8, "test"));
        gateway.setWriteSuccess(false);

        drainToggles();

        KeepADBTimer.Status status = KeepADBTimer.status(context);
        assertNotNull("The running timer is restored", status);
        assertEquals(30 * MINUTE, status.remainingMs);
    }

    // ---- #1176: manual "on" side effects wait until permission/guard/write succeed -----------

    @Test
    public void manualOnPermissionMissingKeepsActiveTimerAndSelfPairClaim() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
        android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT, 7);
        KeepADBSelfPairCleanup.authorize("run-1176");
        assertEquals(KeepADBSelfPairCleanup.Claim.HELD,
                KeepADBSelfPairCleanup.claim(context, "run-1176"));
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);

        assertEquals(KeepADB.ToggleResult.PERMISSION_MISSING,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP));

        assertTrue("active timer must survive failed manual on (#1176)",
                KeepADBTimer.isActive(context));
        assertTrue("self-pair claim must survive failed manual on (#1176)",
                KeepADBSelfPairCleanup.hasClaim(context));
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertEquals(KeepADBSelfPairCleanup.Claim.HELD,
                KeepADBSelfPairCleanup.claim(context, "run-1176"));
    }

    @Test
    public void manualOnWriteRejectedAndGuardAbortedKeepActiveTimerAndSelfPairClaim() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
        android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT, 7);
        KeepADBSelfPairCleanup.authorize("run-1176-b");
        assertEquals(KeepADBSelfPairCleanup.Claim.HELD,
                KeepADBSelfPairCleanup.claim(context, "run-1176-b"));

        assertEquals(KeepADB.ToggleResult.GUARD_ABORTED,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_AUTOMATION, ctx -> false));
        assertTrue(KeepADBTimer.isActive(context));
        assertTrue(KeepADBSelfPairCleanup.hasClaim(context));

        gateway.setWriteSuccess(false);
        assertEquals(KeepADB.ToggleResult.WRITE_REJECTED,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP));
        assertTrue(KeepADBTimer.isActive(context));
        assertTrue(KeepADBSelfPairCleanup.hasClaim(context));

        gateway.setWriteSuccess(true);
        assertEquals(KeepADB.ToggleResult.APPLIED,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP));
        assertFalse("applied manual on retires active timer", KeepADBTimer.isActive(context));
        assertFalse("applied manual on supersedes self-pair claim",
                KeepADBSelfPairCleanup.hasClaim(context));
        assertEquals(KeepADBSelfPairCleanup.Claim.SUPERSEDED,
                KeepADBSelfPairCleanup.claim(context, "run-1176-b"));
    }

    @Test
    public void debouncedManualOnRetiresTimerAndSelfPairClaimOnlyWhenApplied() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
        android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT, 7);
        KeepADBSelfPairCleanup.authorize("run-1176-c");
        assertEquals(KeepADBSelfPairCleanup.Claim.HELD,
                KeepADBSelfPairCleanup.claim(context, "run-1176-c"));

        // Make a manual "on" hit the 100 ms re-enable gap while timer & self-pair claim are active.
        KeepADB.recordExplicitIntent(context, false);
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP));
        assertTrue("timer stays active while manual on is only scheduled (#1176)",
                KeepADBTimer.isActive(context));
        assertTrue("self-pair claim stays held while manual on is only scheduled (#1176)",
                KeepADBSelfPairCleanup.hasClaim(context));

        gateway.setWriteSuccess(false);
        drainToggles();
        assertTrue("timer stays active when debounced manual on is rejected (#1176)",
                KeepADBTimer.isActive(context));
        assertTrue("self-pair claim stays held when debounced manual on is rejected (#1176)",
                KeepADBSelfPairCleanup.hasClaim(context));

        gateway.setWriteSuccess(true);
        // Re-apply an intent so the next manual "on" hits the 100 ms re-enable gap again.
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test");
        KeepADB.recordExplicitIntent(context, false);
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP));
        drainToggles();
        assertFalse("timer retires once debounced manual on is applied (#1176)",
                KeepADBTimer.isActive(context));
        assertFalse("self-pair claim is superseded once debounced manual on is applied (#1176)",
                KeepADBSelfPairCleanup.hasClaim(context));
    }

    // ---- #1178: shutdown retry backoff and unreadable-readback settlement --------------------

    @Test
    public void shutdownRetryBacksOffExponentiallyUpToSixtyMinutesAndResetsOnSettle() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        drainToggles();
        clock.advance(15 * MINUTE);
        gateway.setWriteSuccess(false);

        long[] expectedMinutes = {1, 2, 4, 8, 16, 32, 60, 60};
        ShadowAlarmManager alarms = shadowOf(context.getSystemService(AlarmManager.class));
        for (int i = 0; i < expectedMinutes.length; i++) {
            alarms.getScheduledAlarms().clear();
            KeepADBTimer.finishIfExpired(context);
            assertTrue(KeepADBTimer.isShutdownPending(context));
            ShadowAlarmManager.ScheduledAlarm scheduled = alarms.getNextScheduledAlarm();
            assertNotNull("retry alarm must be scheduled on attempt " + (i + 1), scheduled);
            assertEquals("backoff mismatch on attempt " + (i + 1),
                    clock.elapsedMs() + expectedMinutes[i] * MINUTE, scheduled.triggerAtTime);
        }

        // Settling clears the pending flag and resets the retry counter.
        gateway.setWriteSuccess(true);
        KeepADBTimer.settleShutdown(context);
        assertFalse(KeepADBTimer.isShutdownPending(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_SHUTDOWN_RETRY_COUNT));
    }

    @Test
    public void acceptedShutdownWriteWithUnreadableReadbackSettlesImmediately() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        drainToggles();
        clock.advance(15 * MINUTE);

        // Simulate OEM read-lock where reading adb_wifi_enabled throws SecurityException while
        // writing adb_wifi_enabled = 0 succeeds.
        List<Boolean> writes = new ArrayList<>();
        KeepADB.setGatewayForTesting(new KeepADBSettingsGateway() {
            @Override
            public boolean isEnabled(Context ctx) {
                throw new SecurityException("OEM read restriction");
            }

            @Override
            public boolean write(Context appContext, boolean on) {
                writes.add(on);
                return true;
            }
        });

        assertTrue(KeepADBTimer.finishIfExpired(context));

        assertEquals(java.util.Collections.singletonList(false), writes);
        assertFalse("accepted write with unreadable readback settles shutdown_pending (#1178)",
                KeepADBTimer.isShutdownPending(context));
        assertTrue("Keep-Alive is no longer permanently suppressed (#1178)",
                KeepADBPreferences.isKeepAliveEffective(context));
        assertEquals(java.util.Collections.singletonList("deadline"), notices);
        assertNull("no retry alarm left armed after settling (#1178)",
                shadowOf(context.getSystemService(AlarmManager.class)).getNextScheduledAlarm());
        assertTrue(KeepADBDiagnostics.export(context)
                .contains("reason=write_accepted_readback_unreadable"));
    }

    @Test
    public void acceptedShutdownWriteThatReadsBackOnKeepsTheObligation() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        drainToggles();
        clock.advance(15 * MINUTE);
        KeepADB.setGatewayForTesting(new KeepADBSettingsGateway() {
            private boolean wrote;
            private boolean checkedWrite;

            @Override
            public boolean isEnabled(Context ctx) {
                if (checkedWrite) throw new SecurityException("Later read unavailable");
                checkedWrite = wrote;
                return true;
            }

            @Override
            public boolean write(Context appContext, boolean on) {
                wrote = true;
                return true;
            }
        });

        assertTrue(KeepADBTimer.finishIfExpired(context));

        assertTrue(KeepADBTimer.isShutdownPending(context));
        assertNotNull(shadowOf(context.getSystemService(AlarmManager.class)).getNextScheduledAlarm());
    }


    @Test
    public void permissionFailureAtExpirySurvivesProcessRecreationUntilOffSucceeds() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test");
        drainToggles();
        assertTrue(gateway.isEnabled(context));
        gateway.writes.clear();
        // Preflight still sees a grant, but the platform rejects the actual write.
        gateway.setWriteThrowsSecurityException(true);
        clock.advance(15 * MINUTE);
        assertTrue(KeepADBTimer.finishIfExpired(context));
        drainToggles();
        assertTrue(gateway.writes.contains(false));
        assertTrue(gateway.isEnabled(context));
        assertTrue(KeepADBTimer.isShutdownPending(context));
        assertTrue(notices.isEmpty());

        KeepADB.resetForTesting();
        KeepADBTimer.resetForTesting();
        KeepADBTimer.setClockForTesting(clock);
        KeepADB.setGatewayForTesting(gateway);
        assertTrue(KeepADBTimer.isShutdownPending(context));
        assertFalse(KeepADBPreferences.isKeepAliveEffective(context));
        gateway.setWriteThrowsSecurityException(false);
        KeepADBTimer.settleShutdown(context);
        drainToggles();
        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBTimer.isShutdownPending(context));
        assertFalse(gateway.writes.contains(true));
        assertFalse(KeepADBPreferences.getLastDesiredOn(context));
    }

    // ---- #1457: an accepted "on" that does not show ---------------------------------------------

    /** A one-hour timer runs, Wifi-ADB reads off, and accepted writes change nothing for now. */
    private String runningTimerWhoseNextOnDoesNotShow() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        gateway.setEnabledByUser(false);
        gateway.setWriteTakesEffect(false);
        return prefs().getString(KeepADBTimer.KEY_STATE, null);
    }

    private static void passConfirmation() {
        ShadowLooper.idleMainLooper(KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS,
                java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    private void assertFailedOnKeepsTheTimer(String source) {
        String before = runningTimerWhoseNextOnDoesNotShow();

        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADB.setEnabled(context, true, source));
        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));
        passConfirmation();

        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));
        assertTrue(KeepADBTimer.isActive(context));
        gateway.setWriteTakesEffect(true);
        gateway.setEnabledByUser(true);
        clock.advance(HOUR);
        assertTrue("It still ends at its own deadline", KeepADBTimer.finishIfExpired(context));
        drainToggles();
        assertFalse(gateway.isEnabled(context));
    }

    @Test
    public void aManualOnThatStaysOffKeepsTheTimer() {
        assertFailedOnKeepsTheTimer(KeepADB.SOURCE_TILE);
    }

    @Test
    public void anAutomationOnThatStaysOffKeepsTheTimer() {
        assertFailedOnKeepsTheTimer(KeepADB.SOURCE_AUTOMATION);
    }

    /** The profile retires the timer in its own callback, not through the manual toggle. */
    @Test
    public void aProfileOnThatStaysOffKeepsTheTimer() {
        KeepADBProfiles.save(context, new KeepADBProfiles.Profile(1, "P1",
                KeepADBProfiles.Choice.UNCHANGED, null, null, KeepADBProfiles.Choice.UNCHANGED));
        String before = runningTimerWhoseNextOnDoesNotShow();

        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADBProfiles.activate(context, 1));
        passConfirmation();

        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));
    }

    private void assertUnreadableOnEndsTheTimer(String source) {
        runningTimerWhoseNextOnDoesNotShow();
        gateway.setUnreadable(true);

        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADB.setEnabled(context, true, source));

        assertFalse("Unknown is no confirmed failure", prefs().contains(KeepADBTimer.KEY_STATE));
    }

    @Test
    public void aManualOnWithAnUnreadableReadbackEndsTheTimer() {
        assertUnreadableOnEndsTheTimer(KeepADB.SOURCE_WIDGET);
    }

    @Test
    public void anAutomationOnWithAnUnreadableReadbackEndsTheTimer() {
        assertUnreadableOnEndsTheTimer(KeepADB.SOURCE_AUTOMATION);
    }

    @Test
    public void anOnThatTurnsUnreadableUntilItsConfirmationEndsTheTimer() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        assertTrue(KeepADBTimer.isActive(context));

        gateway.setUnreadable(true);
        passConfirmation();

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
    }

    private void assertLateOnEndsTheTimer(String source) {
        runningTimerWhoseNextOnDoesNotShow();

        KeepADB.setEnabled(context, true, source);
        assertTrue("Not decided yet", KeepADBTimer.isActive(context));
        gateway.setEnabledByUser(true);
        passConfirmation();

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        clock.advance(2 * HOUR);
        KeepADBTimer.finishIfExpired(context);
        drainToggles();
        assertTrue("On without a limit", gateway.isEnabled(context));
        assertTrue(notices.isEmpty());
    }

    @Test
    public void aManualOnAppliedLateEndsTheTimer() {
        assertLateOnEndsTheTimer(KeepADB.SOURCE_APP);
    }

    @Test
    public void anAutomationOnAppliedLateEndsTheTimer() {
        assertLateOnEndsTheTimer(KeepADB.SOURCE_AUTOMATION);
    }

    /** Keep-Alive's own attempt in between is no newer decision of the user. */
    @Test
    public void anAutomaticOnInBetweenDoesNotVoidTheLateOn() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        KeepADB.setEnabled(context, true, "keep_alive_check");
        gateway.setEnabledByUser(true);
        passConfirmation();

        assertFalse(KeepADBTimer.isActive(context));
    }

    @Test
    public void aTimerStartedWhileTheOnIsUnconfirmedSurvivesIt() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        gateway.setWriteTakesEffect(true);
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_2, "test");
        passConfirmation();

        assertEquals(2 * HOUR, KeepADBTimer.status(context).remainingMs);
    }

    @Test
    public void aTimerExtendedWhileTheOnIsUnconfirmedSurvivesIt() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        assertTrue(KeepADBTimer.extend(context, "test"));
        gateway.setEnabledByUser(true);
        passConfirmation();

        assertEquals(2 * HOUR, KeepADBTimer.status(context).remainingMs);
    }

    @Test
    public void aManualOffWhileTheOnIsUnconfirmedStaysOff() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        gateway.setWriteTakesEffect(true);
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
        passConfirmation();

        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(KeepADBPreferences.getLastDesiredOn(context));
    }

    /** The second "on" shows at once: it ends the timer now, the first one's check changes nothing. */
    @Test
    public void aSecondOnThatShowsAtOnceEndsTheTimerWithoutWaiting() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        gateway.setWriteTakesEffect(true);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        assertFalse(KeepADBTimer.isActive(context));
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_2, "test");
        passConfirmation();
        assertTrue(KeepADBTimer.isActive(context));
    }

    @Test
    public void aDeadlineWhileTheOnIsUnconfirmedDoesNotSwitchTheLateOnOff() {
        runningTimerWhoseNextOnDoesNotShow();
        clock.advance(HOUR - 1_000L);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        clock.advance(2_000L);
        assertFalse("Waits for the verdict", KeepADBTimer.finishIfExpired(context));
        assertFalse("Meanwhile nothing is kept alive",
                KeepADBPreferences.isKeepAliveEffective(context));
        gateway.setWriteTakesEffect(true);
        gateway.setEnabledByUser(true);
        passConfirmation();
        drainToggles();

        assertTrue(gateway.isEnabled(context));
        assertTrue(KeepADBPreferences.getLastDesiredOn(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertTrue(notices.isEmpty());
    }

    @Test
    public void aDeadlineWhileAFailedOnIsUnconfirmedIsPerformedAfterwards() {
        runningTimerWhoseNextOnDoesNotShow();
        clock.advance(HOUR - 1_000L);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        clock.advance(2_000L);
        assertFalse(KeepADBTimer.finishIfExpired(context));
        passConfirmation();

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertFalse(KeepADBTimer.isShutdownPending(context));
        assertFalse(KeepADBPreferences.getLastDesiredOn(context));
        assertEquals(1, notices.size());
    }

    // ---- #1457 review round 1 -------------------------------------------------------------------

    private void assertLateOnStillEndsTheTimer() {
        assertTrue("Not decided yet", prefs().contains(KeepADBTimer.KEY_STATE));
        gateway.setEnabledByUser(true);
        passConfirmation();
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertTrue(gateway.isEnabled(context));
    }

    private void assertARejectedOnDoesNotVoidTheLateOn(String source) {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        gateway.setWriteSuccess(false);
        assertEquals(KeepADB.ToggleResult.WRITE_REJECTED,
                KeepADB.setEnabled(context, true, source));

        assertLateOnStillEndsTheTimer();
    }

    @Test
    public void aRejectedManualOnDoesNotVoidTheLateOn() {
        assertARejectedOnDoesNotVoidTheLateOn(KeepADB.SOURCE_TILE);
    }

    @Test
    public void aRejectedAutomationOnDoesNotVoidTheLateOn() {
        assertARejectedOnDoesNotVoidTheLateOn(KeepADB.SOURCE_AUTOMATION);
    }

    @Test
    public void aRefusedOnDoesNotVoidTheLateOn() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        gateway.setWriteThrowsSecurityException(true);
        assertEquals(KeepADB.ToggleResult.SECURITY_EXCEPTION,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_TILE));

        assertLateOnStillEndsTheTimer();
    }

    @Test
    public void aGuardAbortedAutomationOnDoesNotVoidTheLateOn() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        assertEquals(KeepADB.ToggleResult.GUARD_ABORTED,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_AUTOMATION, app -> false));

        assertLateOnStillEndsTheTimer();
    }

    /** #1000: "Allow" answers a question about the network, not about the limit. */
    @Test
    public void allowOnTheTrustPromptDoesNotVoidTheLateOn() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        assertEquals(KeepADB.ToggleResult.APPLIED,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_NETWORK_TRUST_PROMPT));

        assertLateOnStillEndsTheTimer();
    }

    /** The failed start puts the old timer back, so the "on" still refers to it. */
    @Test
    public void aRejectedTimerStartDoesNotVoidTheLateOn() {
        String before = runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        gateway.setWriteSuccess(false);
        assertEquals(KeepADB.ToggleResult.WRITE_REJECTED,
                KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_2, "test"));
        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));

        assertLateOnStillEndsTheTimer();
    }

    /** The same for a start that fails only after its debounce window. */
    @Test
    public void aDelayedRejectedTimerStartDoesNotVoidTheLateOn() {
        String before = runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        KeepADB.recordExplicitIntent(context, false);
        gateway.setWriteSuccess(false);
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_2, "test"));
        ShadowLooper.idleMainLooper(KeepADB.MANUAL_REENABLE_GAP_MS,
                java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));

        assertLateOnStillEndsTheTimer();
    }

    @Test
    public void aClockSetBackWhileTheOnIsUnconfirmedDoesNotSaveTheTimer() {
        String before = runningTimerWhoseNextOnDoesNotShow();
        clock.advance(10 * MINUTE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        clock.setWallClock(clock.wall - 5 * MINUTE);
        assertFalse(KeepADBTimer.finishIfExpired(context));
        assertFalse("The rebind rewrote the state",
                before.equals(prefs().getString(KeepADBTimer.KEY_STATE, null)));

        assertLateOnStillEndsTheTimer();
    }

    @Test
    public void anExtendedTimerThatEndsForSafetyWhileTheOnIsUnconfirmedIsFinished() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        assertTrue(KeepADBTimer.extend(context, "test"));

        gateway.setWriteTakesEffect(true);
        gateway.setEnabledByUser(true);
        clock.bootCountReadable = false;
        KeepADBTimer.finishIfExpired(context);
        passConfirmation();
        drainToggles();

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertFalse(gateway.isEnabled(context));
        assertEquals(java.util.Collections.singletonList(KeepADBTimer.REASON_SAFETY), notices);
    }

    /** The check finds a newer timer, whose switch-on still waits, already ended. */
    @Test
    public void aLateOnThatMayNotRetireANewerTimerStillFinishesItsEnd() {
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(10_000L);
        KeepADB.setSchedulerForTesting(scheduler);
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        KeepADB.recordExplicitIntent(context, false);
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADBTimer.start(context, KeepADBTimer.Duration.HOURS_2, "test"));

        gateway.setEnabledByUser(true);
        clock.bootCountReadable = false;
        // Runs the check before the start's write: both are due, in the order they were posted.
        scheduler.advanceBy(KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS);

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
    }

    /** The check is over before the caller gets to its own timer handling. */
    private void assertAVerdictBeforeTheSideEffectsKeepsTheTimer(Runnable switchOn) {
        String before = runningTimerWhoseNextOnDoesNotShow();
        int[] confirmations = {0};
        KeepADB.setSchedulerForTesting(new KeepADBFakeScheduler() {
            @Override
            public void postDelayed(Runnable runnable, long delayMs) {
                if (delayMs == KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS) {
                    confirmations[0]++;
                    runnable.run();
                } else {
                    super.postDelayed(runnable, delayMs);
                }
            }
        });

        switchOn.run();

        assertEquals(1, confirmations[0]);
        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));
    }

    @Test
    public void aManualOnDecidedBeforeItsSideEffectsKeepsTheTimer() {
        assertAVerdictBeforeTheSideEffectsKeepsTheTimer(
                () -> KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP));
    }

    @Test
    public void aProfileOnDecidedBeforeItsSideEffectsKeepsTheTimer() {
        saveProfileWithoutTimer();
        assertAVerdictBeforeTheSideEffectsKeepsTheTimer(
                () -> KeepADBProfiles.activate(context, 1));
    }

    @Test
    public void aManualOffAfterTheDeadlineFinishesTheExpiryTheOnHeldBack() {
        runningTimerWhoseNextOnDoesNotShow();
        clock.advance(HOUR - 1_000L);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        clock.advance(2_000L);
        assertFalse(KeepADBTimer.finishIfExpired(context));

        gateway.setWriteTakesEffect(true);
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);

        assertFalse(KeepADB.isManualOnUnconfirmed());
        assertEquals("Ended by time, not by the off", 1, notices.size());
        passConfirmation();
        assertEquals(1, notices.size());
        assertFalse(gateway.isEnabled(context));
        assertFalse(KeepADBTimer.isShutdownPending(context));
        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
        assertFalse(KeepADBPreferences.getLastDesiredOn(context));
    }

    /** "Timer off" decides about the limit itself; a later timer is none of the old check's business. */
    @Test
    public void removingTheLimitCancelsThePendingCheck() {
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        assertTrue(KeepADB.isManualOnUnconfirmed());

        assertTrue(KeepADBTimer.removeLimit(context, "test"));

        assertFalse(KeepADB.isManualOnUnconfirmed());
    }

    private void saveProfileWithoutTimer() {
        KeepADBProfiles.save(context, new KeepADBProfiles.Profile(1, "P1",
                KeepADBProfiles.Choice.UNCHANGED, null, null, KeepADBProfiles.Choice.UNCHANGED));
    }

    @Test
    public void aProfileOnAppliedLateEndsTheTimer() {
        saveProfileWithoutTimer();
        runningTimerWhoseNextOnDoesNotShow();

        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADBProfiles.activate(context, 1));

        assertLateOnStillEndsTheTimer();
    }

    @Test
    public void aProfileOnWithAnUnreadableReadbackEndsTheTimer() {
        saveProfileWithoutTimer();
        runningTimerWhoseNextOnDoesNotShow();
        gateway.setUnreadable(true);

        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADBProfiles.activate(context, 1));

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
    }

    /** An "on" inside the re-enable gap: written, and read back as off, only after the gap. */
    private String debouncedOnThatDoesNotShow() {
        String before = runningTimerWhoseNextOnDoesNotShow();
        KeepADB.recordExplicitIntent(context, false);
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADB.setEnabled(context, true, KeepADB.SOURCE_TILE));
        int writes = gateway.writes.size();
        ShadowLooper.idleMainLooper(KeepADB.MANUAL_REENABLE_GAP_MS,
                java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(writes + 1, gateway.writes.size());
        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));
        return before;
    }

    @Test
    public void aDebouncedOnThatStaysOffKeepsTheTimer() {
        String before = debouncedOnThatDoesNotShow();

        passConfirmation();

        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));
        assertFalse(KeepADB.isManualOnUnconfirmed());
    }

    @Test
    public void aDebouncedOnAppliedLateEndsTheTimer() {
        debouncedOnThatDoesNotShow();

        assertLateOnStillEndsTheTimer();
    }

    /** A pulse only starts on a value seen on; its own off stage is no failed "on". */
    @Test
    public void aRecoveryPulseDuringTheCheckCountsAsOn() {
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(10_000L);
        KeepADB.setSchedulerForTesting(scheduler);
        runningTimerWhoseNextOnDoesNotShow();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        gateway.setEnabledByUser(true);
        scheduler.setDeferAsync(true);
        KeepADB.performRecoveryPulse(context);
        assertTrue(KeepADB.isRecoveryPulseActive());
        gateway.setEnabledByUser(false);
        scheduler.advanceBy(KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS);

        assertFalse(prefs().contains(KeepADBTimer.KEY_STATE));
    }

    /** #1458: a pulse kept off by the network rules is no user "off"; the timer runs on. */
    @Test
    public void aPulseKeptOffInAnUntrustedNetworkKeepsTheTimerAndItsDeadline() {
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler() {
            @Override
            public void sleep(long delayMs) {
                super.sleep(delayMs);
                KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
            }
        };
        scheduler.setClockMs(10_000L);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        String before = prefs().getString(KeepADBTimer.KEY_STATE, null);
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            KeepADB.performRecoveryPulse(context, KeepADBTrustedNetwork::isCurrentNetworkTrusted);
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }

        assertFalse(gateway.isEnabled(context));
        assertEquals(before, prefs().getString(KeepADBTimer.KEY_STATE, null));
        assertTrue(KeepADBTimer.isActive(context));
        clock.advance(HOUR);
        assertTrue("It still ends at its own deadline", KeepADBTimer.finishIfExpired(context));
        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(gateway.isEnabled(context));
    }
}
