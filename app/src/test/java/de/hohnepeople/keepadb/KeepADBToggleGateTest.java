package de.hohnepeople.keepadb;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.KeyguardManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #1187: the unlock gate the tile and the shortcut share. An unlock continuation may only enable,
 * never disable, and a newer explicit decision made while the unlock prompt showed wins.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBToggleGateTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private KeepADBFakeSettingsGateway gateway;

    @Before
    public void setUp() {
        shadowOf(app).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        gateway = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(gateway);
    }

    @After
    public void tearDown() {
        app.getSharedPreferences("keepadb_prefs", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit();
        KeepADB.resetForTesting();
    }

    @Test
    public void onlyASecureLockWithoutCredentialHoldsTheEnable() {
        KeyguardManager keyguard = app.getSystemService(KeyguardManager.class);
        shadowOf(keyguard).setIsDeviceLocked(true);
        assertTrue(KeepADBToggleGate.isDeviceLockedForEnable(app));

        // A swipe-only keyguard is "keyguard locked" but not "device locked".
        shadowOf(keyguard).setKeyguardLocked(true);
        shadowOf(keyguard).setIsDeviceLocked(false);
        assertFalse(KeepADBToggleGate.isDeviceLockedForEnable(app));
    }

    @Test
    public void theContinuationEnablesWhileWifiAdbIsStillOff() {
        long atTap = KeepADB.explicitIntentGeneration();

        assertTrue(KeepADBToggleGate.enableStillWanted(app, "tile", atTap));
    }

    @Test
    public void theContinuationNeverTurnsIntoADisable() {
        long atTap = KeepADB.explicitIntentGeneration();
        // Keep-Alive or another surface switched it on while the unlock prompt showed.
        gateway.write(app, true);

        assertFalse(KeepADBToggleGate.enableStillWanted(app, "tile", atTap));
    }

    @Test
    public void aNewerExplicitDecisionWinsOverTheTap() {
        long atTap = KeepADB.explicitIntentGeneration() - 1;

        assertTrue(KeepADBToggleGate.newerIntentSince(app, "shortcut", atTap));
        assertFalse("even while the state still asks for an enable",
                KeepADBToggleGate.enableStillWanted(app, "shortcut", atTap));
        assertFalse(KeepADBToggleGate.newerIntentSince(app, "shortcut",
                KeepADB.explicitIntentGeneration()));
    }
}
