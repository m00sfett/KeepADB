package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.ForegroundServiceStartNotAllowedException;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.provider.Settings;

import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

/**
 * Unit tests for #1103 and #1105: scoped cancellation, rate-limiting, and fixed-port refusal
 * handling of the refused-background-start hint toast in {@link KeepADBService}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBBackgroundStartHintTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private Application app;
    private Context refusingContext;
    private String expectedToastText;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        KeepADBService.resetBackgroundStartHintForTests();
        KeepADBService.setForegroundRunningForTests(false);
        ShadowToast.reset();
        expectedToastText = app.getString(R.string.keep_alive_background_start_refused_toast);
        refusingContext = new ContextWrapper(app) {
            @Override
            public Context getApplicationContext() {
                return this;
            }

            @Override
            public ComponentName startForegroundService(Intent service) {
                throw new ForegroundServiceStartNotAllowedException("test background refusal");
            }
        };
    }

    @After
    public void tearDown() {
        KeepADBService.setForegroundRunningForTests(false);
        KeepADBService.resetBackgroundStartHintForTests();
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBFixedPort.setWatcherForTesting(null);
        KeepADBOpenNetwork.setProbeForTesting(null);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        KeepADB.resetForTesting(app);
        app.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        ShadowToast.reset();
    }

    @Test
    public void trampolineCancelsPendingHintFromSameTap() {
        assertFalse(KeepADBService.start(refusingContext));
        KeepADBService.cancelPendingBackgroundStartHint();

        ShadowLooper.idleMainLooper();

        assertEquals(0, ShadowToast.shownToastCount());
        assertNull(ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void unrelatedRefusedStartAfterTrampolineStillShowsHint() {
        // First refusal belongs to the tile tap and is canceled when the trampoline launches.
        assertFalse(KeepADBService.start(refusingContext));
        KeepADBService.cancelPendingBackgroundStartHint();

        // An unrelated refusal (e.g. widget or automation) right afterwards must not be suppressed.
        assertFalse(KeepADBService.start(refusingContext));

        ShadowLooper.idleMainLooper();

        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(expectedToastText, ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void twoQueuedRefusalsBeforeIdleShowSingleToast() {
        assertFalse(KeepADBService.start(refusingContext));
        assertFalse(KeepADBService.start(refusingContext));

        ShadowLooper.idleMainLooper();

        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(expectedToastText, ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void refusedStartToastIsRateLimitedAndRecoversAtExactCooldownBoundary() {
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());

        // 1 ms before the cooldown expires: still suppressed.
        ShadowLooper.idleMainLooper(KeepADBService.BACKGROUND_HINT_COOLDOWN_MS - 1L,
                TimeUnit.MILLISECONDS);
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());

        // At the exact cooldown boundary: allowed again.
        ShadowLooper.idleMainLooper(1L, TimeUnit.MILLISECONDS);
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(2, ShadowToast.shownToastCount());
        assertEquals(expectedToastText, ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void foregroundRunningSuppressesToastWithoutSpendingCooldown() {
        KeepADBService.setForegroundRunningForTests(true);
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(0, ShadowToast.shownToastCount());

        // Once no foreground instance runs, an immediate refusal still shows its hint.
        KeepADBService.setForegroundRunningForTests(false);
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(expectedToastText, ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void quietStartForFixedPortDoesNotShowToastOrConsumeCooldown() {
        assertFalse(KeepADBService.start(refusingContext, false));
        ShadowLooper.idleMainLooper();
        assertEquals(0, ShadowToast.shownToastCount());

        // A normal refused start right after still shows its hint because cooldown was not spent.
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(expectedToastText, ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void fixedPortWatcherRefusalWithKeepAliveDoesNotShowBackgroundToast() {
        setUpFixedPortReady(true);

        String reason = KeepADBFixedPort.requestActivation(refusingContext, null);
        ShadowLooper.idleMainLooper();

        assertEquals(KeepADBFixedPort.REASON_NO_WATCHER, reason);
        assertEquals(0, ShadowToast.shownToastCount());
    }

    @Test
    public void profileRequestFixedPortPropagatesReasonNoWatcher() {
        setUpFixedPortReady(false);
        KeepADBProfiles.Profile profile = new KeepADBProfiles.Profile(
                1, "P1", KeepADBProfiles.Choice.UNCHANGED, null, null,
                KeepADBProfiles.Choice.UNCHANGED, true);
        KeepADBProfiles.save(app, profile);
        KeepADBProfiles.confirmFixedPort(app, 1);

        String reason = KeepADBProfiles.requestFixedPort(refusingContext, profile);
        ShadowLooper.idleMainLooper();

        assertEquals(KeepADBFixedPort.REASON_NO_WATCHER, reason);
        assertEquals(0, ShadowToast.shownToastCount());
    }

    private void setUpFixedPortReady(boolean keepAliveEnabled) {
        shadowOf(app).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS);
        app.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting(app);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADB.recordExplicitIntent(app, true);
        KeepADBPreferences.setKeepAliveEnabled(app, keepAliveEnabled);
        KeepADBPreferences.setFixedPortEnabled(app, true);
        KeepADBPreferences.setFixedPortPaired(app, true);
        KeepADBPreferences.setFixedPortConfirmations(app, true, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBOpenNetwork.setProbeForTesting(KeepADBFixedPortTest.PROTECTED);
        KeepADBTrustedNetwork.setMode(app, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        Settings.Global.putInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, 3);
        KeepADBFixedPort.setForTesting(new KeepADBFixedPortTest.FakeEngine(), Runnable::run);
        KeepADBFixedPort.setWatcherForTesting(null); // Use REAL_WATCHER -> KeepADBService.start(app, false)
    }
}
