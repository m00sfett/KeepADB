package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * #1446: what switched Wifi-ADB off, at the real write paths: stored for the timer, an automation
 * and the network protection only, only once the off is seen, and gone with the next decision.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBSessionEndTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private KeepADBForceTestSupport.TestClock clock;
    private Gateway gateway;

    /** Adds the two readbacks the shared fake cannot produce. */
    private static final class Gateway implements KeepADBSettingsGateway {
        boolean enabled;
        boolean reject;
        boolean ignoreWrites;
        boolean unreadableAfterWrite;
        boolean unreadable;

        @Override
        public boolean isEnabled(Context context) {
            if (unreadable) throw new SecurityException("read refused");
            return enabled;
        }

        @Override
        public boolean write(Context appContext, boolean on) {
            if (reject) return false;
            if (!ignoreWrites) enabled = on;
            if (unreadableAfterWrite) unreadable = true;
            return true;
        }
    }

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        resetState();
        clock = new KeepADBForceTestSupport.TestClock();
        KeepADBTimer.setClockForTesting(clock);
        KeepADBForceMode.setClockForTesting(clock);
        gateway = new Gateway();
        KeepADB.setGatewayForTesting(gateway);
    }

    @After
    public void tearDown() {
        resetState();
    }

    private void resetState() {
        prefs().edit().clear().commit();
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADB.resetForTesting();
        KeepADBSelfPairCleanup.supersede(context);
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    private static void drain() {
        ShadowLooper.idleMainLooper(5_000L, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    private void startTimer() {
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        drain();
        assertTrue(gateway.enabled);
    }

    private void expireTimer() {
        clock.advance(KeepADBForceTestSupport.HOUR);
        KeepADBTimer.finishIfExpired(context);
        drain();
    }

    private void on(String source) {
        KeepADB.setEnabled(context, true, source);
        drain();
    }

    private void off(String source) {
        KeepADB.setEnabled(context, false, source);
        drain();
    }

    private void assertReason(KeepADBSessionEnd.Reason expected) {
        assertEquals(expected, KeepADBSessionEnd.get(context));
    }

    @Test
    public void anExistingInstallationWithoutAValueHasNoReason() {
        assertReason(null);
        prefs().edit().putString(KeepADBSessionEnd.KEY_REASON, "from_a_newer_version").commit();
        assertReason(null);
    }

    @Test
    public void theTimerEndIsRemembered() {
        startTimer();
        expireTimer();

        assertFalse(gateway.enabled);
        assertReason(KeepADBSessionEnd.Reason.TIMER);
        assertEquals("timer", prefs().getString(KeepADBSessionEnd.KEY_REASON, null));
    }

    @Test
    public void anAutomationOffIsRemembered() {
        on(KeepADB.SOURCE_APP);
        off(KeepADB.SOURCE_AUTOMATION);
        assertReason(KeepADBSessionEnd.Reason.AUTOMATION);
    }

    @Test
    public void theNetworkProtectionOffIsRemembered() {
        on(KeepADB.SOURCE_APP);
        assertEquals(KeepADB.ToggleResult.APPLIED,
                KeepADB.applyPolicyOff(context, KeepADBUntrustedShutdown.SOURCE, null));
        assertReason(KeepADBSessionEnd.Reason.NETWORK_PROTECTION);
    }

    @Test
    public void aManualOffReplacesAnOlderReason() {
        on(KeepADB.SOURCE_APP);
        off(KeepADB.SOURCE_AUTOMATION);
        on(KeepADB.SOURCE_APP);
        off(KeepADB.SOURCE_TILE);
        assertReason(KeepADBSessionEnd.Reason.MANUAL);

        startTimer();
        expireTimer();
        off(KeepADB.SOURCE_APP);
        assertReason(null); // it was off already: nothing the user ended
    }

    @Test
    public void everyAcceptedOnDropsTheReason() {
        startTimer();
        expireTimer();
        on(KeepADB.SOURCE_AUTOMATION);
        assertReason(null);
    }

    @Test
    public void anOnObservedFromAndroidSettingsDropsTheReason() {
        startTimer();
        expireTimer();
        gateway.enabled = true;
        KeepADB.noteObservedEnabled(context);
        assertReason(null);
    }

    @Test
    public void anAutomationOffWhileAlreadyOffKeepsWhatEndedTheSession() {
        startTimer();
        expireTimer();
        off(KeepADB.SOURCE_AUTOMATION);
        assertReason(KeepADBSessionEnd.Reason.TIMER);
    }

    @Test
    public void anOffThatDidNotHappenHasNoReason() {
        on(KeepADB.SOURCE_APP);
        gateway.reject = true;
        off(KeepADB.SOURCE_AUTOMATION);
        assertReason(null);

        gateway.reject = false;
        gateway.ignoreWrites = true;
        off(KeepADB.SOURCE_AUTOMATION);
        KeepADB.applyPolicyOff(context, KeepADBUntrustedShutdown.SOURCE, null);
        assertReason(null);
    }

    @Test
    public void anUnreadableReadbackIsNotAnEnd() {
        on(KeepADB.SOURCE_APP);
        gateway.unreadableAfterWrite = true;
        off(KeepADB.SOURCE_AUTOMATION);
        gateway.unreadable = false;
        assertReason(null);
    }

    /** The timer's retry finishes an off that somebody else asked for; it must not claim it. */
    @Test
    public void aRejectedOffFinishedByTheTimerRetryKeepsItsOwner() {
        startTimer();
        gateway.reject = true;
        off(KeepADB.SOURCE_APP);
        gateway.reject = false;
        KeepADBTimer.restore(context);
        drain();
        assertFalse(gateway.enabled);
        assertReason(KeepADBSessionEnd.Reason.MANUAL);

        startTimer();
        gateway.reject = true;
        off(KeepADB.SOURCE_AUTOMATION);
        gateway.reject = false;
        KeepADBTimer.restore(context);
        drain();
        assertFalse(gateway.enabled);
        assertReason(KeepADBSessionEnd.Reason.AUTOMATION);
    }

    /** The second attempt after the owner case above: a plain timer end is the timer's again. */
    @Test
    public void aLaterTimerEndIsNotAttributedToAnEarlierManualOff() {
        startTimer();
        gateway.reject = true;
        off(KeepADB.SOURCE_APP);
        gateway.reject = false;
        on(KeepADB.SOURCE_APP);

        startTimer();
        expireTimer();
        assertReason(KeepADBSessionEnd.Reason.TIMER);
    }

    @Test
    public void aRejectedTimerEndIsRememberedOnceItsRetrySucceeds() {
        startTimer();
        gateway.reject = true;
        expireTimer();
        assertReason(null);

        gateway.reject = false;
        KeepADB.resetForTesting(); // process death: only the preferences survive
        KeepADB.setGatewayForTesting(gateway);
        KeepADBTimer.restore(context);
        drain();
        assertFalse(gateway.enabled);
        assertReason(KeepADBSessionEnd.Reason.TIMER);
    }

    @Test
    public void theReasonDecidesNothing() {
        startTimer();
        expireTimer();
        KeepADB.State with = KeepADB.getState(context);
        prefs().edit().remove(KeepADBSessionEnd.KEY_REASON).commit();
        assertEquals(with, KeepADB.getState(context));
        assertNull(KeepADBSessionEnd.get(context));
    }

    /** Priority rule 1 for the automation: an unlimited "on" replaces a running timer. */
    @Test
    public void anAutomationOnReplacesTheTimerAndARejectedOneKeepsIt() {
        startTimer();
        gateway.reject = true;
        on(KeepADB.SOURCE_AUTOMATION);
        assertTrue(KeepADBTimer.isActive(context));

        gateway.reject = false;
        on(KeepADB.SOURCE_AUTOMATION);
        assertFalse(KeepADBTimer.isActive(context));
        assertTrue(gateway.enabled);
    }

    /** The overview widget must not call a timer or automation end "turned off manually". */
    @Test
    public void theWidgetSaysManuallyOnlyForAManualOff() {
        prefs().edit().putBoolean("keep_alive_enabled", true).commit();
        startTimer();
        expireTimer();
        assertEquals(KeepADBWidgetState.Reason.NONE, KeepADBWidgetState.project(context).keepAliveReason);

        on(KeepADB.SOURCE_APP);
        off(KeepADB.SOURCE_APP);
        assertEquals(KeepADBWidgetState.Reason.MANUAL_OFF,
                KeepADBWidgetState.project(context).keepAliveReason);
    }

    /** Review: a later manual off that fails as well is the user's, whoever's off is outstanding. */
    @Test
    public void aLaterRejectedManualOffTakesOverTheOutstandingOne() {
        startTimer();
        gateway.reject = true;
        off(KeepADB.SOURCE_AUTOMATION);
        off(KeepADB.SOURCE_APP);
        gateway.reject = false;
        KeepADBTimer.restore(context);
        drain();
        assertFalse(gateway.enabled);
        assertReason(KeepADBSessionEnd.Reason.MANUAL);
    }

    /** Review: an off still outstanding from 1.18 has no owner; nobody is named. */
    @Test
    public void anOutstandingOffWithoutAnOwnerNamesNobody() {
        startTimer();
        gateway.reject = true;
        off(KeepADB.SOURCE_APP);
        prefs().edit().remove(KeepADBTimer.KEY_SHUTDOWN_OWNER).commit();
        gateway.reject = false;
        KeepADBTimer.restore(context);
        drain();
        assertFalse(gateway.enabled);
        assertReason(null);
    }

    /** Review: without Keep-Alive the tile and the widget job are the only ones to see an "on". */
    @Test
    public void anOnSeenByTheTileOrTheWidgetJobDropsTheReason() {
        on(KeepADB.SOURCE_APP);
        off(KeepADB.SOURCE_AUTOMATION);
        gateway.enabled = true;
        org.robolectric.Robolectric.buildService(KeepADBTileService.class).create().get()
                .onStartListening();
        assertReason(null);

        off(KeepADB.SOURCE_AUTOMATION);
        assertReason(KeepADBSessionEnd.Reason.AUTOMATION);
        gateway.enabled = true;
        org.robolectric.Robolectric.buildService(KeepADBWidgetRefreshJob.class).create().get()
                .onStartJob(null);
        assertReason(null);
    }

    /** Review: an "on" that did not happen started no session, so the last end still stands. */
    @Test
    public void anOnThatDidNotHappenKeepsTheReason() {
        on(KeepADB.SOURCE_APP);
        off(KeepADB.SOURCE_AUTOMATION);
        gateway.ignoreWrites = true;
        on(KeepADB.SOURCE_APP);
        assertFalse(gateway.enabled);
        assertReason(KeepADBSessionEnd.Reason.AUTOMATION);

        gateway.unreadableAfterWrite = true;
        on(KeepADB.SOURCE_APP);
        assertReason(KeepADBSessionEnd.Reason.AUTOMATION);
    }

    /** Review: an off and on in Android's settings starts a new session on a new port. */
    @Test
    public void theWidgetJobForgetsTheEndpointOfASessionThatIsOff() {
        on(KeepADB.SOURCE_APP);
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.0.2.10", 40123, 1L);
        KeepADBWidgetRefreshJob job = org.robolectric.Robolectric
                .buildService(KeepADBWidgetRefreshJob.class).create().get();
        job.onStartJob(null);
        assertTrue(KeepADBEndpointCoordinator.snapshot().hasEndpoint());

        gateway.unreadable = true;
        job.onStartJob(null);
        assertTrue("unknown is not off", KeepADBEndpointCoordinator.snapshot().hasEndpoint());

        gateway.unreadable = false;
        gateway.enabled = false;
        KeepADBService.setForegroundRunningForTests(true);
        try {
            job.onStartJob(null);
            assertTrue("the service handles it", KeepADBEndpointCoordinator.snapshot().hasEndpoint());
        } finally {
            KeepADBService.setForegroundRunningForTests(false);
        }

        // Keep-Alive on, but its service stopped with the last off: nobody else is watching.
        prefs().edit().putBoolean("keep_alive_enabled", true).commit();
        job.onStartJob(null);
        assertFalse(KeepADBEndpointCoordinator.snapshot().hasEndpoint());
    }

    /** Review: with the source unknown (unreadable readback, 1.18 data) the widget claims nothing. */
    @Test
    public void theWidgetNamesNobodyWhenTheSourceIsUnknown() {
        prefs().edit().putBoolean("keep_alive_enabled", true).commit();
        on(KeepADB.SOURCE_APP);
        gateway.unreadableAfterWrite = true;
        off(KeepADB.SOURCE_AUTOMATION);
        gateway.unreadable = false;
        KeepADBWidgetState state = KeepADBWidgetState.project(context);
        assertEquals(KeepADBWidgetState.KeepAlive.BLOCKED, state.keepAlive);
        assertEquals(KeepADBWidgetState.Reason.NONE, state.keepAliveReason);
    }

    /** #1457: an "on" over a running timer whose readback still shows off. */
    private void switchOnThatDoesNotShowYet() {
        startTimer();
        KeepADBSessionEnd.record(context, KeepADBSessionEnd.Reason.NETWORK_PROTECTION);
        gateway.enabled = false;
        gateway.ignoreWrites = true;
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        assertEquals(KeepADBSessionEnd.Reason.NETWORK_PROTECTION, KeepADBSessionEnd.get(context));
    }

    @Test
    public void anOnConfirmedLateDropsTheReason() {
        switchOnThatDoesNotShowYet();

        gateway.enabled = true;
        drain();

        assertNull(KeepADBSessionEnd.get(context));
    }

    @Test
    public void anOnThatTurnsUnreadableKeepsTheReason() {
        switchOnThatDoesNotShowYet();

        gateway.unreadable = true;
        drain();

        assertEquals(KeepADBSessionEnd.Reason.NETWORK_PROTECTION, KeepADBSessionEnd.get(context));
    }
}
