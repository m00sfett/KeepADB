package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #1068: the profile switches at their real call path: the bundle applied on "on", the explicit
 * off, one active profile, the lock-screen gate of the tile, a tile that is not set up, that a
 * profile neither starts the force mode nor touches the protection settings, and the settings
 * backup round trip.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBProfilesTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private KeepADBFakeSettingsGateway gateway;
    private KeepADBForceTestSupport.TestClock clock;
    private final List<String> notices = new ArrayList<>();

    /** Holds the unlock callback back and records which screen the tile would open. */
    public static class TestTile extends KeepADBProfileTileService {
        int slot = 1;
        final List<Runnable> pendingUnlock = new ArrayList<>();
        final List<Boolean> openedScreens = new ArrayList<>();

        @Override
        int slot() {
            return slot;
        }

        @Override
        void requestUnlockAndRun(Runnable afterUnlock) {
            pendingUnlock.add(afterUnlock);
        }

        @Override
        void openProfileScreen(boolean confirmForce) {
            openedScreens.add(confirmForce);
        }
    }

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS);
        resetState();
        clock = new KeepADBForceTestSupport.TestClock();
        KeepADBTimer.setNoticeSink((app, reason) -> notices.add(String.valueOf(reason)));
        KeepADBTimer.setClockForTesting(clock);
        KeepADBForceMode.setClockForTesting(clock);
        gateway = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.recordExplicitIntent(context, false);
    }

    @After
    public void tearDown() {
        setDeviceLocked(false);
        resetState();
    }

    private void resetState() {
        prefs().edit().clear().commit();
        context.getSharedPreferences("keepadb_diagnostics", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADB.resetForTesting(context);
        KeepADB.setSurfaceRefresherForTesting(new KeepADBFakeSurfaceRefresher());
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    private static KeepADBProfiles.Profile profile(int slot, KeepADBProfiles.Choice keepAlive,
            KeepADBTimer.Duration timer, KeepADBForceMode.Span force) {
        return new KeepADBProfiles.Profile(slot, "P" + slot, keepAlive, timer, force,
                KeepADBProfiles.Choice.UNCHANGED);
    }

    private TestTile tile(int slot) {
        TestTile tile = Robolectric.buildService(TestTile.class).create().get();
        tile.slot = slot;
        tile.onStartListening();
        return tile;
    }

    private void setDeviceLocked(boolean locked) {
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        shadowOf(keyguardManager).setIsKeyguardSecure(locked);
        shadowOf(keyguardManager).setIsDeviceLocked(locked);
    }

    // ---- On / off -------------------------------------------------------------------------------

    @Test
    public void onSwitchesWifiAdbOnAndAppliesTheBundle() {
        assertTrue(KeepADBProfiles.save(context,
                profile(1, KeepADBProfiles.Choice.ON, KeepADBTimer.Duration.MINUTES_30, null)));
        TestTile tile = tile(1);
        try {
            tile.onClick();
        } finally {
            tile.onStopListening();
        }
        assertEquals(Collections.singletonList(true), gateway.writes);
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        assertTrue("the timer of the profile runs", KeepADBTimer.isActive(context));
        assertTrue(KeepADBProfiles.isActive(context, 1));
        assertTrue(tile.openedScreens.isEmpty());
    }

    @Test
    public void keepAliveOffAndUnchangedAreRespected() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADB.recordExplicitIntent(context, false);
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        KeepADBProfiles.save(context, profile(2, KeepADBProfiles.Choice.OFF, null, null));

        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        assertFalse("no timer", KeepADBTimer.isActive(context));

        assertTrue(KeepADBProfiles.activate(context, 2).isSuccess());
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
    }

    @Test
    public void keepAliveOffProfileDoesNotStopTheServiceBeforeItsRequestedStart() {
        // #1172: Keep-Alive on, Wifi-ADB last switched off: the service is stopped. The "on"
        // starts it, the profile's Keep-Alive off would stop it again in the same main-thread
        // turn -- before onStartCommand(), which Android punishes with a crash.
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADB.recordExplicitIntent(context, false);
        KeepADB.setSurfaceRefresherForTesting(new KeepADBAndroidSurfaceRefresher());
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.OFF, null, null));
        Application app = (Application) context;
        while (shadowOf(app).getNextStartedService() != null) { /* drain */ }
        while (shadowOf(app).getNextStoppedService() != null) { /* drain */ }

        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());

        Intent started = shadowOf(app).getNextStartedService();
        assertNotNull("the \"on\" requests the foreground service", started);
        assertEquals(KeepADBService.class.getName(), started.getComponent().getClassName());
        assertNull("no stopService() before the requested start reached onStartCommand()",
                shadowOf(app).getNextStoppedService());
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertFalse(KeepADBService.shouldRun(context));

        // The system delivers the start: the service goes foreground and stops itself.
        KeepADBService service = Robolectric.buildService(KeepADBService.class, started)
                .create().startCommand(0, 1).get();
        assertTrue(shadowOf(service).isStoppedBySelf());

        // Once the start arrived, a stop goes through again.
        KeepADBService.sync(context);
        assertNotNull(shadowOf(app).getNextStoppedService());
    }

    @Test
    public void offIsExplicitAndStopsTimerAndForceMode() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.ON,
                KeepADBTimer.Duration.HOUR_1, null));
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        gateway.writes.clear();

        TestTile tile = tile(1);
        try {
            tile.onClick();
        } finally {
            tile.onStopListening();
        }
        assertEquals(Collections.singletonList(false), gateway.writes);
        assertFalse(KeepADBTimer.isActive(context));
        assertFalse(KeepADBForceMode.isActive(context));
        assertFalse(KeepADBProfiles.isActive(context, 1));
        assertEquals(0, KeepADBProfiles.activeSlot(context));
        assertTrue("Keep-Alive stays as it is", KeepADBPreferences.isKeepAliveEnabled(context));
    }

    @Test
    public void onlyTheProfileActivatedLastIsActive() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        KeepADBProfiles.save(context, profile(2, KeepADBProfiles.Choice.UNCHANGED, null, null));

        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        assertTrue(KeepADBProfiles.activate(context, 2).isSuccess());

        assertFalse(KeepADBProfiles.isActive(context, 1));
        assertTrue(KeepADBProfiles.isActive(context, 2));
        assertTrue(gateway.isEnabled(context));
    }

    @Test
    public void anOffByAnyOtherPathEndsTheProfile() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());

        assertTrue(KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP).isSuccess());
        assertEquals(0, KeepADBProfiles.activeSlot(context));

        // Wifi-ADB on again from the main tile: the profile stays inactive.
        assertTrue(KeepADB.setEnabled(context, true, KeepADB.SOURCE_TILE).isSuccess());
        shadowOf(android.os.Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(KeepADB.MANUAL_REENABLE_GAP_MS + 1));
        assertTrue(gateway.isEnabled(context));
        assertFalse(KeepADBProfiles.isActive(context, 1));
    }

    @Test
    public void anOffInAndroidsSettingsReadsAsInactive() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        gateway.write(context, false); // Not through KeepADB at all, and no read in between.

        // The main tile starts a new session: the old profile must not come back with it.
        assertTrue(KeepADB.setEnabled(context, true, KeepADB.SOURCE_TILE).isSuccess());
        afterReenableGap();
        assertTrue(gateway.isEnabled(context));
        assertFalse(KeepADBProfiles.isActive(context, 1));
        assertEquals(0, KeepADBProfiles.activeSlot(context));
    }

    @Test
    public void processStartAndTheSettingJobEndAProfileWhoseWifiAdbIsOff() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        gateway.write(context, false);
        assertTrue(KeepADBProfiles.reconcile(context)); // KeepADBApplication#onCreate
        assertEquals(0, KeepADBProfiles.activeSlot(context));

        gateway.write(context, true);
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        gateway.write(context, false);
        KeepADBWidgetRefreshJob job = Robolectric.buildService(KeepADBWidgetRefreshJob.class)
                .create().get();
        assertFalse(job.onStartJob(null));
        assertEquals("the content-triggered job reconciles without Keep-Alive",
                0, KeepADBProfiles.activeSlot(context));
    }

    // ---- Debounced activation (review round 1) -----------------------------------------------

    /** Wifi-ADB was switched off by hand just now, so the next "on" waits in the re-enable gap. */
    private void offJustNow() {
        assertTrue(KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP).isSuccess());
        assertTrue(KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP).isSuccess());
        gateway.writes.clear();
    }

    private static void afterReenableGap() {
        shadowOf(android.os.Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(KeepADB.MANUAL_REENABLE_GAP_MS + 1));
    }

    private List<KeepADB.ToggleResult> activateScheduled() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.ON, null, null));
        offJustNow();
        List<KeepADB.ToggleResult> settled = new ArrayList<>();
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADBProfiles.activate(context, 1, settled::add));
        assertFalse("nothing of the bundle before the write", KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(0, KeepADBProfiles.activeSlot(context));
        assertTrue(settled.isEmpty());
        return settled;
    }

    @Test
    public void aDebouncedActivationAppliesTheBundleOnlyAfterItsWrite() {
        List<KeepADB.ToggleResult> settled = activateScheduled();
        afterReenableGap();
        assertEquals(Collections.singletonList(KeepADB.ToggleResult.APPLIED), settled);
        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        assertTrue(KeepADBProfiles.isActive(context, 1));
    }

    @Test
    public void aDebouncedActivationWhoseWriteIsRejectedAppliesNothing() {
        List<KeepADB.ToggleResult> settled = activateScheduled();
        gateway.setWriteSuccess(false);
        afterReenableGap();
        assertEquals(Collections.singletonList(KeepADB.ToggleResult.WRITE_REJECTED), settled);
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(0, KeepADBProfiles.activeSlot(context));
    }

    @Test
    public void aDebouncedActivationWhoseWriteThrowsAppliesNothing() {
        List<KeepADB.ToggleResult> settled = activateScheduled();
        gateway.setWriteThrowsSecurityException(true);
        afterReenableGap();
        assertEquals(Collections.singletonList(KeepADB.ToggleResult.SECURITY_EXCEPTION), settled);
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(0, KeepADBProfiles.activeSlot(context));
    }

    @Test
    public void aSupersededDebouncedActivationAppliesNothing() {
        List<KeepADB.ToggleResult> settled = activateScheduled();
        assertTrue(KeepADB.setEnabled(context, false, KeepADB.SOURCE_NOTIFICATION).isSuccess());
        afterReenableGap();
        assertEquals(Collections.singletonList(KeepADB.ToggleResult.SUPERSEDED), settled);
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(0, KeepADBProfiles.activeSlot(context));
        assertFalse(gateway.isEnabled(context));
    }

    @Test
    public void anExpiredButUnprocessedTimerDoesNotSwitchTheProfileOff() {
        assertEquals(KeepADB.ToggleResult.APPLIED,
                KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_15, "test"));
        clock.advance(16L * 60L * 1000L); // Due, but no driver has processed the expiry yet.
        assertTrue(KeepADBTimer.isExpiryPending(context));
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));

        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADBProfiles.activate(context, 1));
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5));

        assertTrue("Wifi-ADB stays on", gateway.isEnabled(context));
        assertFalse(gateway.writes.contains(false));
        assertFalse(KeepADBTimer.isExpiryPending(context));
        assertFalse(KeepADBTimer.isShutdownPending(context));
        assertTrue("no expiry notice", notices.isEmpty());
        assertFalse(KeepADBTimer.finishIfExpired(context));
        assertTrue(KeepADBProfiles.isActive(context, 1));
    }

    @Test
    public void aRejectedActivationWithoutTimerKeepsTheRunningTimer() {
        assertEquals(KeepADB.ToggleResult.APPLIED,
                KeepADBTimer.start(context, KeepADBTimer.Duration.MINUTES_30, "test"));
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        gateway.setWriteSuccess(false);

        assertEquals(KeepADB.ToggleResult.WRITE_REJECTED, KeepADBProfiles.activate(context, 1));

        assertTrue("the timer and its deadline survive", KeepADBTimer.isActive(context));
        assertEquals(0, KeepADBProfiles.activeSlot(context));

        gateway.setWriteSuccess(true);
        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADBProfiles.activate(context, 1));
        assertFalse("a profile without timer means no limit", KeepADBTimer.isActive(context));
    }

    // ---- Tile -----------------------------------------------------------------------------------

    @Test
    public void aTileThatIsNotSetUpOpensTheScreenAndWritesNothing() {
        TestTile tile = tile(2);
        try {
            tile.onClick();
        } finally {
            tile.onStopListening();
        }
        assertEquals(Collections.singletonList(false), tile.openedScreens);
        assertTrue(gateway.writes.isEmpty());
        assertEquals(0, KeepADBProfiles.activeSlot(context));
    }

    @Test
    public void lockedEnableWaitsForTheUnlock() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.ON, null, null));
        setDeviceLocked(true);
        TestTile tile = tile(1);
        try {
            tile.onClick();
            assertTrue("no write before the unlock", gateway.writes.isEmpty());
            assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
            assertEquals(1, tile.pendingUnlock.size());

            setDeviceLocked(false);
            tile.pendingUnlock.get(0).run();
            assertEquals(Collections.singletonList(true), gateway.writes);
            assertTrue(KeepADBProfiles.isActive(context, 1));
        } finally {
            tile.onStopListening();
        }
    }

    /**
     * #1108: on Android 12 SystemUI may destroy the tile service while the unlock prompt is up, so
     * a locked tap must not rely on the unlockAndRun continuation. It goes to the trampoline, which
     * activates the profile and opens the force dialog once it resumes after the unlock.
     */
    @Test
    @Config(sdk = 31)
    public void lockedTapOnAndroid12GoesThroughTheTrampoline() {
        KeepADBProfiles.save(context, profile(2, KeepADBProfiles.Choice.UNCHANGED, null,
                KeepADBForceMode.Span.HOUR_1));
        setDeviceLocked(true);
        TestTile tile = tile(2);
        Intent trampoline;
        try {
            tile.onClick();
            assertTrue("no unlockAndRun continuation", tile.pendingUnlock.isEmpty());
            assertTrue("no write before the unlock", gateway.writes.isEmpty());
            trampoline = shadowOf((Application) context).getNextStartedActivity();
            assertNotNull("the trampoline was not started", trampoline);
            assertEquals(KeepADBServiceStartActivity.class.getName(),
                    trampoline.getComponent().getClassName());
        } finally {
            tile.onStopListening();
        }

        setDeviceLocked(false);
        Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singletonList(true), gateway.writes);
        assertTrue(KeepADBProfiles.isActive(context, 2));
        Intent force = shadowOf((Application) context).getNextStartedActivity();
        assertNotNull("the force dialog was not opened", force);
        assertEquals(ProfileActivity.class.getName(), force.getComponent().getClassName());
        assertTrue(force.getBooleanExtra(ProfileActivity.EXTRA_CONFIRM_FORCE, false));
        assertFalse("the force mode never starts by itself", KeepADBForceMode.isActive(context));
    }

    /** Taps the locked profile tile on Android 11-13 and returns the trampoline intent. */
    private Intent lockedTapTrampoline(int slot) {
        KeepADBProfiles.save(context, profile(slot, KeepADBProfiles.Choice.UNCHANGED, null,
                KeepADBForceMode.Span.HOUR_1));
        setDeviceLocked(true);
        shadowOf(context.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        TestTile tile = tile(slot);
        try {
            tile.onClick();
        } finally {
            tile.onStopListening();
        }
        Intent trampoline = shadowOf((Application) context).getNextStartedActivity();
        assertNotNull("the trampoline was not started", trampoline);
        return trampoline;
    }

    private static KeyguardManager.KeyguardDismissCallback pendingDismissCallback()
            throws Exception {
        java.lang.reflect.Field field =
                org.robolectric.shadows.ShadowKeyguardManager.class.getDeclaredField("callback");
        field.setAccessible(true);
        return (KeyguardManager.KeyguardDismissCallback) field.get(null);
    }

    private void unlockDevice() {
        setDeviceLocked(false);
        shadowOf(context.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
    }

    /** #1108: resumed behind the keyguard it only asks; the activation follows the unlock. */
    @Test
    @Config(sdk = 31)
    public void trampolineWaitsForTheKeyguardDismissal() throws Exception {
        Intent trampoline = lockedTapTrampoline(2);
        Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("no write while locked", gateway.writes.isEmpty());
        KeyguardManager.KeyguardDismissCallback callback = pendingDismissCallback();
        assertNotNull("the trampoline did not ask for the unlock", callback);

        unlockDevice();
        callback.onDismissSucceeded();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singletonList(true), gateway.writes);
        assertTrue(KeepADBProfiles.isActive(context, 2));
    }

    /** #1219: a recreated trampoline must not act on a request an earlier instance acted on. */
    @Test
    @Config(sdk = 31)
    public void recreatedTrampolineDoesNotActTwice() throws Exception {
        Intent trampoline = lockedTapTrampoline(2);
        unlockDevice();
        Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singletonList(true), gateway.writes);

        gateway.writes.clear();
        Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("the same request acted again", gateway.writes.isEmpty());
        assertTrue(KeepADBDiagnostics.export(context).contains("already_handled"));
    }

    /** #1219: recreated while the prompt is up, the new instance acts once; the old answer is void. */
    @Test
    @Config(sdk = 31)
    public void trampolineRecreatedDuringThePromptActsOnce() throws Exception {
        Intent trampoline = lockedTapTrampoline(2);
        org.robolectric.android.controller.ActivityController<KeepADBServiceStartActivity> first =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        KeyguardManager.KeyguardDismissCallback stale = pendingDismissCallback();
        first.pause().stop().destroy();
        // The shadow rejects a second request while one is pending; the system would cancel the
        // destroyed instance's request instead.
        java.lang.reflect.Field pending =
                org.robolectric.shadows.ShadowKeyguardManager.class.getDeclaredField("callback");
        pending.setAccessible(true);
        pending.set(null, null);

        Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        KeyguardManager.KeyguardDismissCallback current = pendingDismissCallback();
        assertNotNull(current);
        setDeviceLocked(false);
        stale.onDismissSucceeded();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("the destroyed instance acted", gateway.writes.isEmpty());

        current.onDismissSucceeded();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singletonList(true), gateway.writes);
        assertTrue(KeepADBProfiles.isActive(context, 2));
    }

    /** #1109 review: a cancelled prompt ends the request even if the device is unlocked later. */
    @Test
    @Config(sdk = 31)
    public void trampolineCancelledPromptNeverActivates() throws Exception {
        Intent trampoline = lockedTapTrampoline(2);
        KeepADBServiceStartActivity activity =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup().get();
        KeyguardManager.KeyguardDismissCallback callback = pendingDismissCallback();
        // The user unlocked another way before the cancellation arrived. Only the device lock
        // changes: the shadow would report a dismissal success when the keyguard flag drops.
        setDeviceLocked(false);
        callback.onDismissCancelled();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10));
        assertTrue(gateway.writes.isEmpty());
        assertFalse(KeepADBProfiles.isActive(context, 2));
        assertTrue(activity.isFinishing());
    }

    /** #1109 review: the delayed recheck never treats an unlocked device as a granted request. */
    @Test
    @Config(sdk = 31)
    public void trampolineRecheckBeforeTheCancellationDoesNotActivate() throws Exception {
        Intent trampoline = lockedTapTrampoline(2);
        KeepADBServiceStartActivity activity =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup().get();
        KeyguardManager.KeyguardDismissCallback callback = pendingDismissCallback();
        setDeviceLocked(false);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1_600));
        assertTrue("the recheck must not act", gateway.writes.isEmpty());
        callback.onDismissCancelled();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10));
        assertTrue(gateway.writes.isEmpty());
        assertFalse(KeepADBProfiles.isActive(context, 2));
        assertTrue(activity.isFinishing());
    }

    /** #1109 review: unlocked without any keyguard answer, the request expires after the grace. */
    @Test
    @Config(sdk = 31)
    public void trampolineWithoutAKeyguardAnswerExpires() {
        Intent trampoline = lockedTapTrampoline(2);
        KeepADBServiceStartActivity activity =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup().get();
        // Polls at 1.5 s and 3.0 s see the device locked.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(4_000));
        assertFalse("still waiting while locked", activity.isFinishing());
        setDeviceLocked(false);
        // The poll at 4.5 s sees it unlocked; the request expires 5 s later, at 9.5 s.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(5_400));
        assertFalse("still within the grace", activity.isFinishing());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
        assertTrue(activity.isFinishing());
        assertTrue(gateway.writes.isEmpty());
        assertFalse(KeepADBProfiles.isActive(context, 2));
    }

    /** #1109 review: held locked without any keyguard answer, the request ends at the deadline. */
    @Test
    @Config(sdk = 31)
    public void trampolineHeldLockedWithoutAnswerEndsAtTheDeadline() {
        Intent trampoline = lockedTapTrampoline(2);
        KeepADBServiceStartActivity activity =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup().get();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(
                KeepADBServiceStartActivity.UNLOCK_REQUEST_TIMEOUT_MS - 100));
        assertFalse("still waiting for the PIN", activity.isFinishing());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
        assertTrue(activity.isFinishing());
        assertTrue(gateway.writes.isEmpty());
        assertTrue(KeepADBDiagnostics.export(context).contains("trampoline no_unlock_result"));
    }

    /** #1109 review: destroying the activity drops its queued polls and deadline. */
    @Test
    @Config(sdk = 31)
    public void trampolineDestroyRemovesQueuedCallbacks() {
        Intent trampoline = lockedTapTrampoline(2);
        org.robolectric.android.controller.ActivityController<KeepADBServiceStartActivity> controller =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        controller.pause().stop().destroy();
        setDeviceLocked(false);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(
                KeepADBServiceStartActivity.UNLOCK_REQUEST_TIMEOUT_MS + 1_000));
        assertFalse(KeepADBDiagnostics.export(context).contains("no_unlock_result"));
        assertTrue(gateway.writes.isEmpty());
    }

    /** #1109 review: an unlock reported while paused does not count once the device relocked. */
    @Test
    @Config(sdk = 31)
    public void trampolineDoesNotActAfterTheDeviceLockedAgain() throws Exception {
        Intent trampoline = lockedTapTrampoline(2);
        org.robolectric.android.controller.ActivityController<KeepADBServiceStartActivity> controller =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        KeyguardManager.KeyguardDismissCallback callback = pendingDismissCallback();
        controller.pause();
        callback.onDismissSucceeded(); // Recorded while paused; the device is still locked.
        controller.resume();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(gateway.writes.isEmpty());
        assertFalse(KeepADBProfiles.isActive(context, 2));
        assertTrue(controller.get().isFinishing());
    }

    /** #1109 review: a request from an earlier process never passes the in-memory #1022 check. */
    @Test
    @Config(sdk = 31)
    public void trampolineFromAnEarlierProcessIsSkipped() {
        Intent trampoline = lockedTapTrampoline(2);
        trampoline.putExtra("de.hohnepeople.keepadb.extra.START_PROCESS", "earlier-process");
        unlockDevice();
        KeepADBServiceStartActivity activity =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(gateway.writes.isEmpty());
        assertFalse(KeepADBProfiles.isActive(context, 2));
        assertTrue(activity.isFinishing());
    }

    @Test
    public void lockedOffIsImmediate() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        gateway.writes.clear();
        setDeviceLocked(true);
        TestTile tile = tile(1);
        try {
            tile.onClick();
            assertTrue(tile.pendingUnlock.isEmpty());
            assertEquals(Collections.singletonList(false), gateway.writes);
        } finally {
            tile.onStopListening();
        }
    }

    @Test
    public void unlockContinuationSkipsAfterANewerExplicitDecision() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        setDeviceLocked(true);
        TestTile tile = tile(1);
        try {
            tile.onClick();
            assertTrue(KeepADB.setEnabled(context, false, KeepADB.SOURCE_NOTIFICATION).isSuccess());
            gateway.writes.clear();

            setDeviceLocked(false);
            tile.pendingUnlock.get(0).run();
            assertTrue(gateway.writes.isEmpty());
            assertEquals(0, KeepADBProfiles.activeSlot(context));
        } finally {
            tile.onStopListening();
        }
    }

    // ---- Protection -----------------------------------------------------------------------------

    @Test
    public void aProfileNeverStartsTheForceModeItself() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null,
                KeepADBForceMode.Span.HOURS_24));
        TestTile tile = tile(1);
        try {
            tile.onClick();
        } finally {
            tile.onStopListening();
        }
        assertTrue(gateway.isEnabled(context));
        assertFalse("only the force dialog starts it (#763)", KeepADBForceMode.isActive(context));
        assertEquals("the tile asks for the confirmation instead",
                Collections.singletonList(true), tile.openedScreens);
    }

    @Test
    public void aProfileWithoutForceModeEndsARunningOne() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED, null, null));
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        assertFalse(KeepADBForceMode.isActive(context));
    }

    @Test
    public void aProfileLeavesTheProtectionSettingsAlone() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBNetworkBlocklist.blockBssid(context, "11:22:33:44:55:66", "Cafe", null);
        Map<String, Object> before = protectionKeys();
        KeepADBProfiles.save(context, new KeepADBProfiles.Profile(1, "All", KeepADBProfiles.Choice.ON,
                null, null, KeepADBProfiles.Choice.ON));

        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());

        assertEquals(before, protectionKeys());
        assertTrue("same manual path as the main tile", KeepADB.isManualSource(KeepADB.SOURCE_PROFILE));
        assertTrue(KeepADBDiagnostics.export(context).contains("source=profile"));
    }

    private Map<String, Object> protectionKeys() {
        Map<String, Object> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            String key = e.getKey();
            if (key.startsWith("trusted_") || key.startsWith("blocked_")
                    || key.contains("shutdown_enabled")) {
                out.put(key, e.getValue());
            }
        }
        return out;
    }

    // ---- Backup ---------------------------------------------------------------------------------

    @Test
    public void profilesSurviveTheSettingsBackupButTheActiveOneDoesNot() throws Exception {
        KeepADBProfiles.save(context, new KeepADBProfiles.Profile(1, "Desk", KeepADBProfiles.Choice.ON,
                KeepADBTimer.Duration.HOURS_2, null, KeepADBProfiles.Choice.OFF));
        KeepADBProfiles.save(context, profile(3, KeepADBProfiles.Choice.OFF, null,
                KeepADBForceMode.Span.DAYS_7));
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        String file = KeepADBSettingsBackup.export(context, false, 1_000L, "test");
        assertFalse(file.contains(KeepADBProfiles.KEY_ACTIVE));

        prefs().edit().clear().commit();
        KeepADBSettingsBackup.apply(context, KeepADBSettingsBackup.parse(file));

        KeepADBProfiles.Profile desk = KeepADBProfiles.load(context, 1);
        assertNotNull(desk);
        assertEquals("Desk", desk.label);
        assertEquals(KeepADBProfiles.Choice.ON, desk.keepAlive);
        assertEquals(KeepADBTimer.Duration.HOURS_2, desk.timer);
        assertNull(desk.force);
        assertEquals(KeepADBProfiles.Choice.OFF, desk.webhook);
        assertNull(KeepADBProfiles.load(context, 2));
        assertEquals(KeepADBForceMode.Span.DAYS_7, KeepADBProfiles.load(context, 3).force);
        assertEquals(0, KeepADBProfiles.activeSlot(context));
    }

    @Test
    public void anImportReplacingTheActiveDefinitionEndsTheActiveProfile() throws Exception {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.OFF, null, null));
        String file = KeepADBSettingsBackup.export(context, false, 1_000L, "test");
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.ON, null, null));
        assertTrue(KeepADBProfiles.activate(context, 1).isSuccess());
        assertTrue(KeepADBProfiles.isActive(context, 1));

        KeepADBSettingsBackup.apply(context, KeepADBSettingsBackup.parse(file));

        assertTrue("Wifi-ADB stays on", gateway.isEnabled(context));
        assertEquals(KeepADBProfiles.Choice.OFF, KeepADBProfiles.load(context, 1).keepAlive);
        assertEquals(0, KeepADBProfiles.activeSlot(context));
        assertFalse(KeepADBProfiles.isActive(context, 1));
    }

    @Test
    public void nameRuleIsSharedByTheScreenAndTheImport() {
        assertEquals("Desk", KeepADBProfiles.normalizeLabel("  Desk "));
        assertNull(KeepADBProfiles.normalizeLabel("   "));
        String tooLong = "x".repeat(KeepADBProfiles.MAX_LABEL_LENGTH + 1);
        assertNull(KeepADBProfiles.normalizeLabel(tooLong));
        assertFalse(KeepADBProfiles.save(context, new KeepADBProfiles.Profile(1, tooLong,
                KeepADBProfiles.Choice.UNCHANGED, null, null, KeepADBProfiles.Choice.UNCHANGED)));
        for (String bad : new String[] {"   ", " Desk", tooLong}) {
            String file = "{\"format\":\"keepadb-settings\",\"version\":1,\"settings\":"
                    + "{\"privacy_mode_enabled\":true,\"profile_1_label\":\"" + bad + "\"}}";
            try {
                KeepADBSettingsBackup.parse(file);
                fail("an invalid name must be rejected: '" + bad + "'");
            } catch (KeepADBSettingsBackup.ImportException e) {
                assertEquals(KeepADBSettingsBackup.Error.INVALID_VALUE, e.error);
            }
        }
        assertFalse("nothing was applied", KeepADBPreferences.isAppPrivacyEnabled(context));
    }

    @Test
    public void anInvalidProfileValueRejectsTheFile() {
        String file = "{\"format\":\"keepadb-settings\",\"version\":1,\"settings\":"
                + "{\"profile_1_label\":\"X\",\"profile_1_force\":\"forever\"}}";
        try {
            KeepADBSettingsBackup.parse(file);
            fail("an unknown force span must be rejected");
        } catch (KeepADBSettingsBackup.ImportException e) {
            assertEquals(KeepADBSettingsBackup.Error.INVALID_VALUE, e.error);
        }
    }

    @Test
    public void timedProfileImmediateWriteFailure_rollsBackTimerBeforeSettledCallback() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED,
                KeepADBTimer.Duration.HOUR_1, null));
        gateway.setWriteSuccess(false);
        boolean[] timerActiveInCallback = {true};
        boolean[] shouldRunInCallback = {true};

        KeepADB.ToggleResult result = KeepADBProfiles.activate(context, 1, r -> {
            timerActiveInCallback[0] = KeepADBTimer.isActive(context);
            shouldRunInCallback[0] = KeepADBService.shouldRun(context);
        });

        assertEquals(KeepADB.ToggleResult.WRITE_REJECTED, result);
        assertFalse("timer must already be rolled back when settled runs (#1157)",
                timerActiveInCallback[0]);
        assertFalse("service shouldRun must be false when settled runs (#1157)",
                shouldRunInCallback[0]);
    }

    @Test
    public void debouncedTimedProfileSupersededByFailingNonTimerProfile_doesNotLeakTimer() {
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED,
                KeepADBTimer.Duration.HOUR_1, null));
        KeepADBProfiles.save(context, profile(2, KeepADBProfiles.Choice.UNCHANGED, null, null));
        offJustNow();

        // Profile 1 (1h timer) schedules its debounced write.
        List<KeepADB.ToggleResult> firstSettled = new ArrayList<>();
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADBProfiles.activate(context, 1, firstSettled::add));
        assertTrue(KeepADBTimer.isActive(context));

        // Now gateway rejects writes, and Profile 2 (no timer) supersedes Profile 1 inside 100 ms.
        gateway.setWriteSuccess(false);
        KeepADB.ToggleResult second = KeepADBProfiles.activate(context, 2);
        assertTrue("second profile either queues or fails immediately: " + second,
                second == KeepADB.ToggleResult.SCHEDULED
                        || second == KeepADB.ToggleResult.WRITE_REJECTED);

        afterReenableGap();

        assertEquals(Collections.singletonList(KeepADB.ToggleResult.SUPERSEDED), firstSettled);
        assertFalse("superseded debounced timed profile must not leak timer state (#1157)",
                KeepADBTimer.isActive(context));
        assertEquals(0, KeepADBProfiles.activeSlot(context));
    }

    @Test
    public void debouncedTimedProfileSupersededBySameDurationTimedProfile_keepsSecondTimer() {
        KeepADBForceTestSupport.TestClock fixedClock = new KeepADBForceTestSupport.TestClock();
        KeepADBTimer.setClockForTesting(fixedClock);
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.UNCHANGED,
                KeepADBTimer.Duration.HOUR_1, null));
        KeepADBProfiles.save(context, profile(2, KeepADBProfiles.Choice.UNCHANGED,
                KeepADBTimer.Duration.HOUR_1, null));
        offJustNow();

        List<KeepADB.ToggleResult> firstSettled = new ArrayList<>();
        assertEquals(KeepADB.ToggleResult.SCHEDULED,
                KeepADBProfiles.activate(context, 1, firstSettled::add));
        // Second 1h-timer profile starts at the exact same timestamp (identical encoded KEY_STATE).
        KeepADB.ToggleResult second = KeepADBProfiles.activate(context, 2);
        assertTrue(second == KeepADB.ToggleResult.SCHEDULED
                || second == KeepADB.ToggleResult.APPLIED);

        afterReenableGap();

        assertEquals(Collections.singletonList(KeepADB.ToggleResult.SUPERSEDED), firstSettled);
        assertTrue("superseded first timer must not wipe out the newer same-ms timer (#1157)",
                KeepADBTimer.isActive(context));
        assertEquals(2, KeepADBProfiles.activeSlot(context));
    }

    @Test
    public void openProfileScreenOnUnboundTile_catchesRuntimeExceptionInsteadOfCrashing() {
        KeepADBProfileTileService tile = org.robolectric.Robolectric.buildService(
                KeepADBProfileTileService.Slot1.class).create().get();
        // Unbound TileService throws from startActivityAndCollapse on API 34; must not crash.
        tile.openProfileScreen(true);

        String export = KeepADBDiagnostics.export(context);
        assertTrue("unbound tile failure must be logged rather than crashing (#1157)",
                export.contains("outcome=open_screen_failed"));
    }

    @Test
    public void widgetRefreshJob_stopsReschedulingAfterProfileEndsWithoutWidgets() {
        android.app.job.JobScheduler scheduler =
                context.getSystemService(android.app.job.JobScheduler.class);
        KeepADBProfiles.save(context, profile(1, KeepADBProfiles.Choice.OFF, null, null));
        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADBProfiles.activate(context, 1));
        assertNotNull("job scheduled while profile is active",
                scheduler.getPendingJob(KeepADBWidgetRefreshJob.JOB_ID));

        // Wifi-ADB turns off outside KeepADB, then the content-triggered job runs once.
        gateway.write(context, false);
        scheduler.cancel(KeepADBWidgetRefreshJob.JOB_ID);
        KeepADBWidgetRefreshJob job =
                org.robolectric.Robolectric.buildService(KeepADBWidgetRefreshJob.class).create().get();
        job.onStartJob(null);

        assertEquals(0, KeepADBProfiles.activeSlot(context));
        assertNull("job must not re-arm when profile ended and no widgets are placed (#1160)",
                scheduler.getPendingJob(KeepADBWidgetRefreshJob.JOB_ID));
    }
}
