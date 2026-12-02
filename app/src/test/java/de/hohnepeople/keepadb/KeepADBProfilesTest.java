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
import android.content.SharedPreferences;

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
        KeepADBForceTestSupport.TestClock clock = new KeepADBForceTestSupport.TestClock();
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
        gateway.write(context, false); // Not through KeepADB at all.
        assertFalse(KeepADBProfiles.isActive(context, 1));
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
}
