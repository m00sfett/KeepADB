package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import java.lang.reflect.Field;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowTileService;

/**
 * #586: the Quick Settings tile must not enable wireless debugging on a locked, secured device
 * without an unlock; disabling from the lock screen stays immediate.
 *
 * <p>Both directions of the gate are pinned: an enable while locked must be deferred to the
 * unlock callback, and a disable while locked (or an enable while unlocked) must not be deferred.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBTileUnlockGateTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = ApplicationProvider.getApplicationContext();
    private ServerSocket endpointServer;

    /** Holds the unlock callback back instead of Robolectric's run-immediately shadow. */
    public static class CapturingTileService extends KeepADBTileService {
        final List<Runnable> pendingUnlockCallbacks = new ArrayList<>();

        @Override
        void requestUnlockAndRun(Runnable afterUnlock) {
            pendingUnlockCallbacks.add(afterUnlock);
        }
    }

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS);
        resetState();
    }

    @After
    public void tearDown() {
        closeEndpointServer();
        setDeviceLocked(false);
        resetState();
    }

    private void resetState() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        context.getSharedPreferences("keepadb_diagnostics", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBNetwork.resetForTesting();
        KeepADB.resetForTesting(context);
        KeepADB.setSurfaceRefresherForTesting(new KeepADBFakeSurfaceRefresher());
    }

    @Test
    public void lockedEnableIsDeferredUntilUnlockAndThenEnablesOnce() {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();

            assertEquals("A locked enable must not write before the unlock",
                    Collections.emptyList(), gateway.writes);
            assertFalse(gateway.isEnabled(context));
            assertEquals("The enable must be routed through unlockAndRun()",
                    1, tile.pendingUnlockCallbacks.size());
            assertTrue(diagnostics().contains("outcome=unlock_required"));

            setDeviceLocked(false);
            tile.pendingUnlockCallbacks.get(0).run();

            assertEquals(Collections.singletonList(true), gateway.writes);
            assertTrue(gateway.isEnabled(context));
        } finally {
            tile.onStopListening();
        }
    }

    /**
     * #1110: on Android 11-13 SystemUI may destroy the tile service while the unlock prompt is up,
     * so a locked enable goes to the trampoline instead of an unlockAndRun continuation; the
     * trampoline enables once it resumes after the unlock.
     */
    @Test
    @Config(sdk = 31)
    public void lockedEnableOnAndroid12GoesThroughTheTrampoline() throws Exception {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        shadowOf(keyguard).setKeyguardLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        Intent trampoline;
        try {
            tile.onClick();
            assertTrue("no unlockAndRun continuation", tile.pendingUnlockCallbacks.isEmpty());
            assertTrue("no write before the unlock", gateway.writes.isEmpty());
            trampoline = shadowOf((Application) context).getNextStartedActivity();
            assertNotNull("the trampoline was not started", trampoline);
            assertEquals(KeepADBServiceStartActivity.class.getName(),
                    trampoline.getComponent().getClassName());
        } finally {
            tile.onStopListening();
        }

        // Resumed behind the keyguard, the trampoline only asks; the enable follows the unlock.
        Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("no write while locked", gateway.writes.isEmpty());
        java.lang.reflect.Field field =
                org.robolectric.shadows.ShadowKeyguardManager.class.getDeclaredField("callback");
        field.setAccessible(true);
        KeyguardManager.KeyguardDismissCallback callback =
                (KeyguardManager.KeyguardDismissCallback) field.get(null);
        assertNotNull("the trampoline did not ask for the unlock", callback);

        setDeviceLocked(false);
        shadowOf(keyguard).setKeyguardLocked(false);
        callback.onDismissSucceeded();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singletonList(true), gateway.writes);
        assertTrue(gateway.isEnabled(context));
    }

    @Test
    @Config(sdk = 31)
    public void trampolineExpiresWhenResumeDoesNotFollowPausedUnlock() throws Exception {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        shadowOf(keyguard).setKeyguardLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        Intent trampoline;
        try {
            tile.onClick();
            trampoline = shadowOf((Application) context).getNextStartedActivity();
            assertNotNull(trampoline);
        } finally {
            tile.onStopListening();
        }

        org.robolectric.android.controller.ActivityController<KeepADBServiceStartActivity> controller =
                Robolectric.buildActivity(KeepADBServiceStartActivity.class, trampoline).setup();
        shadowOf(Looper.getMainLooper()).idle();
        java.lang.reflect.Field field =
                org.robolectric.shadows.ShadowKeyguardManager.class.getDeclaredField("callback");
        field.setAccessible(true);
        KeyguardManager.KeyguardDismissCallback callback =
                (KeyguardManager.KeyguardDismissCallback) field.get(null);
        assertNotNull(callback);

        // Activity is paused (covered by another screen) when unlock succeeds.
        controller.pause();
        setDeviceLocked(false);
        shadowOf(keyguard).setKeyguardLocked(false);
        callback.onDismissSucceeded();

        // Advance past UNLOCK_RESULT_GRACE_MS without resuming: request must expire (#1162).
        shadowOf(Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(KeepADBServiceStartActivity.UNLOCK_RESULT_GRACE_MS + 100));
        assertTrue("trampoline must finish after resume timeout (#1162)",
                controller.get().isFinishing());
        assertTrue(diagnostics().contains("trampoline resume_timeout"));

        // A late resume must NOT execute the expired enable.
        controller.resume();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("late resume after timeout must not write", gateway.writes.isEmpty());
        assertFalse(gateway.isEnabled(context));
    }

    @Test
    public void unlockCallbackRederivesStateAndNeverDisables() {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            // Two taps while the unlock prompt is up queue two callbacks.
            tile.onClick();
            tile.onClick();
            assertEquals(2, tile.pendingUnlockCallbacks.size());
            assertTrue(gateway.writes.isEmpty());

            setDeviceLocked(false);
            for (Runnable callback : tile.pendingUnlockCallbacks) {
                callback.run();
            }

            assertEquals("Only the first callback may enable; the second must see 'on' and"
                    + " skip, not toggle back off", Collections.singletonList(true), gateway.writes);
            assertTrue(gateway.isEnabled(context));
            assertTrue(diagnostics().contains("outcome=skipped"));
        } finally {
            tile.onStopListening();
        }
    }

    @Test
    public void unlockCallbackSkipsWhenSomethingElseEnabledMeanwhile() throws Exception {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();
            assertNotNull(tile.pendingUnlockCallbacks.get(0));

            // Keep-Alive (or another surface) switched it on while the prompt was showing, and the
            // endpoint is up -- a stale "want" would now be a disable.
            gateway.write(context, true);
            gateway.writes.clear();
            KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
            seedEndpoint("127.0.0.1", openEndpointServer());
            assertEquals(KeepADB.State.ENABLED_CONNECTED, KeepADB.getState(context));

            setDeviceLocked(false);
            tile.pendingUnlockCallbacks.get(0).run();

            assertTrue("The unlock callback must never write, least of all a disable",
                    gateway.writes.isEmpty());
            assertTrue(gateway.isEnabled(context));
        } finally {
            tile.onStopListening();
        }
    }

    @Test
    public void lockedEnableUsesTheRealUnlockAndRun() {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        KeepADBTileService tile = startTile(KeepADBTileService.class);
        ShadowTileService shadowTile = shadowOf(tile);
        shadowTile.setLocked(true);
        try {
            tile.onClick();

            // Robolectric's unlockAndRun() shadow models a successful unlock: it clears the
            // shadow's locked flag and runs the callback right away. Both prove the production
            // seam delegates to the real TileService#unlockAndRun().
            assertFalse("unlockAndRun() was not called", tile.isLocked());
            assertEquals(Collections.singletonList(true), gateway.writes);
        } finally {
            tile.onStopListening();
        }
    }

    @Test
    public void lockedDisableIsImmediateAndNotGated() throws Exception {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        KeepADB.setGatewayForTesting(gateway);
        KeepADBPreferences.setKeepAliveEnabled(context, false);
        KeepADB.recordExplicitIntent(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        seedEndpoint("127.0.0.1", openEndpointServer());
        assertEquals(KeepADB.State.ENABLED_CONNECTED, KeepADB.getState(context));
        setDeviceLocked(true);

        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();

            assertTrue("A disable must never ask for an unlock",
                    tile.pendingUnlockCallbacks.isEmpty());
            assertEquals(Collections.singletonList(false), gateway.writes);
            assertFalse(gateway.isEnabled(context));
        } finally {
            tile.onStopListening();
        }
    }

    @Test
    public void unlockedEnableIsImmediate() {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(false);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();

            assertTrue(tile.pendingUnlockCallbacks.isEmpty());
            assertEquals(Collections.singletonList(true), gateway.writes);
            assertFalse(diagnostics().contains("outcome=unlock_required"));
        } finally {
            tile.onStopListening();
        }
    }

    @Test
    public void swipeOnlyKeyguardDoesNotGateTheEnable() {
        // Keyguard shown but no credential required: isDeviceLocked() is false, nothing to bypass.
        KeepADBFakeSettingsGateway gateway = offState();
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        shadowOf(keyguardManager).setKeyguardLocked(true);
        shadowOf(keyguardManager).setIsKeyguardSecure(false);
        shadowOf(keyguardManager).setIsDeviceLocked(false);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();

            assertTrue(tile.pendingUnlockCallbacks.isEmpty());
            assertEquals(Arrays.asList(true), gateway.writes);
        } finally {
            shadowOf(keyguardManager).setKeyguardLocked(false);
            tile.onStopListening();
        }
    }

    /** #1019: Wifi-ADB was just switched off by hand, so a new "on" waits in the re-enable gap. */
    private void switchedOffJustNow(KeepADBFakeSettingsGateway gateway) {
        assertTrue(KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP).isSuccess());
        assertTrue(KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP).isSuccess());
        assertFalse(gateway.isEnabled(context));
        gateway.writes.clear();
    }

    private static void afterReenableGap() {
        shadowOf(android.os.Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(KeepADB.MANUAL_REENABLE_GAP_MS + 1));
    }

    @Test
    public void secondUnlockCallbackSkipsAnOnStillWaitingInTheReenableGap() {
        KeepADBFakeSettingsGateway gateway = offState();
        switchedOffJustNow(gateway);
        setDeviceLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();
            tile.onClick();
            assertEquals(2, tile.pendingUnlockCallbacks.size());

            setDeviceLocked(false);
            tile.pendingUnlockCallbacks.get(0).run();
            assertTrue("the first on waits in the gap", KeepADB.isManualEnablePending());
            assertTrue(gateway.writes.isEmpty());

            tile.pendingUnlockCallbacks.get(1).run();
            assertTrue("#1019: the second callback must not request on again, nor skip the gap",
                    gateway.writes.isEmpty());
            assertTrue(KeepADB.isManualEnablePending());

            afterReenableGap();
            assertEquals(Collections.singletonList(true), gateway.writes);
            assertTrue(diagnostics().contains("outcome=skipped"));
        } finally {
            tile.onStopListening();
        }
    }

    /**
     * #1022: while the unlock prompt was showing, Wifi-ADB was switched on and explicitly off again
     * from other surfaces. The state reads "off" as at the tap, but the "off" is newer than the
     * tap, so the old continuation must not switch Wifi-ADB on.
     */
    @Test
    public void unlockCallbackSkipsAfterANewerExplicitOffFromAnotherSurface() {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();
            assertEquals(1, tile.pendingUnlockCallbacks.size());

            assertTrue(KeepADB.setEnabled(context, true, KeepADB.SOURCE_WIDGET).isSuccess());
            assertTrue(KeepADB.setEnabled(context, false, KeepADB.SOURCE_NOTIFICATION).isSuccess());
            assertFalse(gateway.isEnabled(context));
            gateway.writes.clear();

            setDeviceLocked(false);
            tile.pendingUnlockCallbacks.get(0).run();

            assertTrue("the newer explicit off wins over the older tap", gateway.writes.isEmpty());
            assertFalse(gateway.isEnabled(context));
            assertTrue(diagnostics().contains("reason=newer_intent"));
        } finally {
            tile.onStopListening();
        }
    }

    /** #1022: an automatic request is not a user decision and does not cancel the tap. */
    @Test
    public void anAutomaticRequestWhileTheUnlockPromptShowsDoesNotCancelTheTap() {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();
            KeepADB.setEnabled(context, false, "keep_alive_check");

            setDeviceLocked(false);
            tile.pendingUnlockCallbacks.get(0).run();
            afterReenableGap();

            assertEquals(Collections.singletonList(true), gateway.writes);
            assertTrue(gateway.isEnabled(context));
        } finally {
            tile.onStopListening();
        }
    }

    /**
     * #1022 (Codex review of #1024): the self-pairing cleanup writes like a manual source, but it
     * is not the user's decision about Wifi-ADB and must not cancel a waiting tap.
     */
    @Test
    public void theSelfPairingCleanupWhileTheUnlockPromptShowsDoesNotCancelTheTap() {
        KeepADBFakeSettingsGateway gateway = offState();
        setDeviceLocked(true);
        CapturingTileService tile = startTile(CapturingTileService.class);
        try {
            tile.onClick();
            assertTrue(KeepADB.setEnabled(context, false, KeepADB.SOURCE_SELF_PAIRING).isSuccess());
            gateway.writes.clear();

            setDeviceLocked(false);
            tile.pendingUnlockCallbacks.get(0).run();
            afterReenableGap();

            assertEquals(Collections.singletonList(true), gateway.writes);
            assertTrue(gateway.isEnabled(context));
        } finally {
            tile.onStopListening();
        }
    }

    private KeepADBFakeSettingsGateway offState() {
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(gateway);
        KeepADBPreferences.setKeepAliveEnabled(context, false);
        KeepADB.recordExplicitIntent(context, false);
        assertEquals(KeepADB.State.OFF, KeepADB.getState(context));
        return gateway;
    }

    private <T extends KeepADBTileService> T startTile(Class<T> type) {
        // Like the other tile suites: no destroy() (Robolectric's TileService shadow does not
        // support it); onStopListening() is the cleanup.
        T tile = Robolectric.buildService(type).create().get();
        tile.onStartListening();
        return tile;
    }

    private void setDeviceLocked(boolean locked) {
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        shadowOf(keyguardManager).setIsKeyguardSecure(locked);
        shadowOf(keyguardManager).setIsDeviceLocked(locked);
    }

    private String diagnostics() {
        return KeepADBDiagnostics.export(context);
    }

    private void seedEndpoint(String host, int port) throws Exception {
        synchronized (KeepADBEndpointCoordinator.class) {
            setStaticNotificationField("currentHost", host);
            setStaticNotificationField("currentPort", port);
        }
    }

    private void setStaticNotificationField(String fieldName, Object value) throws Exception {
        Field field = KeepADBEndpointCoordinator.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(null, value);
    }

    private int openEndpointServer() throws java.io.IOException {
        closeEndpointServer();
        endpointServer = new ServerSocket(0);
        return endpointServer.getLocalPort();
    }

    private void closeEndpointServer() {
        if (endpointServer == null) return;
        try {
            endpointServer.close();
        } catch (java.io.IOException ignored) {
        }
        endpointServer = null;
    }
}
