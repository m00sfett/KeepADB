package de.hohnepeople.keepadb;

import static de.hohnepeople.keepadb.KeepADBForceTestSupport.HOUR;
import static de.hohnepeople.keepadb.KeepADBForceTestSupport.MINUTE;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.FILLED;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.FIXED_PORT_OPEN;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.RESTART_OWED;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.SELF_PAIR_OWED;
import static de.hohnepeople.keepadb.KeepADBUpgradeTestSupport.TOKEN;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.wifi.WifiInfo;
import android.os.SystemClock;
import android.util.Base64;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

/**
 * #1453: what 1.18.0 had running or owed in the same boot as the update, so that it still counts,
 * and what its automation token may still do. {@link KeepADBUpgradeFrom118Test} has the leftovers of
 * an earlier boot; {@link KeepADBUpgradeTestSupport} says what neither shows.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBUpgradeSameBootTest {
    private static final String HOME = "02:11:22:33:44:01";
    private static final String ELSEWHERE = "02:11:22:33:44:ee";
    private static final List<Boolean> ON = Collections.singletonList(true);
    private static final List<Boolean> OFF = Collections.singletonList(false);
    private static final List<Boolean> NOTHING = Collections.emptyList();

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

    // ---- An owed restart ----------------------------------------------------------------------------

    @Test
    public void anOwedRestartIsFinishedOnceOnTheSameNetwork() {
        installOwedRestart();
        device.startAfterUpdate();
        assertRestartFinished("update");

        device.startAfterUpdate();
        device.openHome();
        assertRestartFinished("next starts");
    }

    @Test
    public void anOwedRestartIsDroppedElsewhereOrTooLate() {
        for (boolean late : new boolean[] {false, true}) {
            installOwedRestart();
            if (late) device.clock.advance(KeepADBRestart.RESUME_WINDOW_MS);
            else device.joinWifi("Test Hotel", ELSEWHERE, WifiInfo.SECURITY_TYPE_PSK);

            device.startAfterUpdate();
            device.joinWifi("Test Home", HOME, WifiInfo.SECURITY_TYPE_PSK);
            device.openHome();

            assertEquals("late " + late, NOTHING, device.gateway.writes);
            assertFalse(restartOwed());
            assertFalse(KeepADBPreferences.getLastDesiredOn(app));
        }
    }

    /**
     * At most once: the record goes before the switch is written, as in 1.18.0. So a death after that
     * leaves Wifi-ADB as it is at that moment, and no later start switches it on a second time.
     */
    @Test
    public void anInterruptedRestartNeverSwitchesOnTwice() {
        for (Runnable recovery : recoveries()) {
            installOwedRestart();
            int writes = device.startAfterUpdate();
            assertRestartFinished("undisturbed");
            int resumed = 0;
            int stayedOff = 0;
            for (int death = 0; death < writes; death++) {
                String at = "killed before write " + death + " of " + writes;
                installOwedRestart();
                assertEquals(at, death, device.startAfterUpdate(death));
                boolean owed = restartOwed();
                boolean switched = device.gateway.isEnabled(app);
                assertEquals(at + ", first attempt", switched ? ON : NOTHING, takeWrites());
                assertFalse(at + ": switched on, but still owed", switched && owed);

                recovery.run();
                assertEquals(at + ", recovery", owed ? ON : NOTHING, takeWrites());
                assertEquals(at, switched || owed, device.gateway.isEnabled(app));
                assertFalse(at, restartOwed());
                if (owed) resumed++;
                else if (!switched) stayedOff++;
                recovery.run();
                assertEquals(at + ", next start", NOTHING, takeWrites());
            }
            assertTrue("a death before the record goes", resumed > 0);
            assertTrue("a death between the record and the switch", stayedOff > 0);
        }
    }

    // ---- An owed off after pairing --------------------------------------------------------------------

    @Test
    public void anOwedOffAfterPairingIsDoneOnce() {
        installOwedSelfPair();
        device.startAfterUpdate();
        assertEquals(OFF, device.gateway.writes);
        assertTrue(selfPair().getAll().isEmpty());

        // The user switches it on in Android's settings; nothing owes an off any more.
        device.gateway.setEnabledByUser(true);
        device.startAfterUpdate();
        device.openHome();
        assertEquals(OFF, device.gateway.writes);
        assertTrue(device.gateway.isEnabled(app));
    }

    @Test
    public void anOwedOffAfterPairingIsDroppedWhenTheUpdateTookTooLong() {
        installOwedSelfPair();
        ShadowSystemClock.advanceBy(Duration.ofMillis(KeepADBSelfPairCleanup.WINDOW_MS));

        device.startAfterUpdate();
        device.openHome();

        assertEquals(NOTHING, device.gateway.writes);
        assertTrue(device.gateway.isEnabled(app));
        assertTrue(selfPair().getAll().isEmpty());
    }

    /**
     * Each start writes at most one off. A second one follows only where the first went through and
     * the death left its record standing: the next start cannot know that it did, as in 1.18.0.
     */
    @Test
    public void anInterruptedOffAfterPairingIsFinishedByTheNextStart() {
        for (Runnable recovery : recoveries()) {
            installOwedSelfPair();
            int writes = device.startAfterUpdate();
            assertEquals("undisturbed", OFF, takeWrites());
            int repeated = 0;
            for (int death = 0; death < writes; death++) {
                String at = "killed before write " + death + " of " + writes;
                installOwedSelfPair();
                assertEquals(at, death, device.startAfterUpdate(death));
                boolean owed = KeepADBSelfPairCleanup.hasClaim(app);
                boolean switched = !device.gateway.isEnabled(app);
                assertEquals(at + ", first attempt", switched ? OFF : NOTHING, takeWrites());
                assertTrue(at + ": neither done nor owed", switched || owed);

                recovery.run();
                assertEquals(at + ", recovery", owed ? OFF : NOTHING, takeWrites());
                assertFalse(at, device.gateway.isEnabled(app));
                assertTrue(at, selfPair().getAll().isEmpty());
                if (switched && owed) repeated++;
                recovery.run();
                assertEquals(at + ", next start", NOTHING, takeWrites());
            }
            assertTrue("a death between the switch and the record", repeated > 0);
        }
    }

    // ---- The fixed port ---------------------------------------------------------------------------------

    @Test
    public void aFixedPortThatCouldNotBeClosedKeepsItsWarningUntilAReboot() {
        device.install(FIXED_PORT_OPEN, true);
        for (Runnable start : recoveries()) {
            start.run();
            assertTrue(KeepADBFixedPort.isTeardownFailed(app));
            assertEquals(5557, KeepADBFixedPort.activePort(app));
            assertTrue(KeepADBFixedPort.isCleanupRequired(app));
            assertTrue(KeepADBWarningState.observe(app).visible.contains(KeepADBWarningState.Card.FIXED_PORT));
        }
        assertEquals("no blind retry with a key", Collections.emptyList(), device.fixedPortCalls);

        device.clock.reboot(MINUTE, MINUTE);
        device.startAfterUpdate();
        assertFalse(KeepADBFixedPort.portMayBeOpen(app));
        assertNull(KeepADBFixedPort.lastStatus(app));
        assertTrue("the key is still to be deleted", KeepADBFixedPort.isCleanupRequired(app));
        assertEquals(Collections.emptyList(), device.fixedPortCalls);
        assertEquals(NOTHING, device.gateway.writes);
    }

    @Test
    public void anActiveFixedPortStaysWatchedAndIsNotOpenedAgainAfterAReboot() {
        device.install(FIXED_PORT_OPEN, true);
        // As 1.18.0 stores it after a successful activation.
        device.prefs().edit().putBoolean("fixed_port_enabled", true)
                .putString("fixed_port_last_status", "ACTIVE").putString("fixed_port_last_reason", "NONE")
                .remove("fixed_port_teardown_failed").remove("fixed_port_cleanup_required").commit();

        device.startAfterUpdate();
        assertTrue(KeepADBFixedPort.isActive(app));
        assertEquals("watch the port exactly once, even without Keep-Alive",
                Collections.singletonList(KeepADBService.class.getName()), device.requestedServices());
        assertEquals(Collections.emptyList(), device.fixedPortCalls);

        device.clock.reboot(MINUTE, MINUTE);
        device.startAfterUpdate();
        device.openHome();
        assertFalse(KeepADBFixedPort.portMayBeOpen(app));
        assertTrue("the setting stays", KeepADBPreferences.isFixedPortEnabled(app));
        assertEquals(Collections.emptyList(), device.fixedPortCalls);
        assertTrue(device.requestedServices().isEmpty());
    }

    // ---- Automation ---------------------------------------------------------------------------------------

    @Test
    public void theTokenOf118SwitchesOnOnlyWhereTheNetworkAllowsIt() {
        assertEquals(KeepADBAutomation.TOKEN_BYTES,
                Base64.decode(TOKEN, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP).length);
        device.install(FILLED, false);
        // The timer and the force mode, which overrides the network rules, end by themselves.
        device.clock.advance(25 * HOUR);
        device.startAfterUpdate();
        assertTrue(KeepADBAutomation.isEnabled(app));
        assertFalse(KeepADBForceMode.isActive(app));
        assertEquals(NOTHING, device.gateway.writes);

        device.joinWifi("Test Hotel", ELSEWHERE, WifiInfo.SECURITY_TYPE_PSK);
        assertEquals("rejected_network", requestOn(TOKEN));
        device.joinWifi("Test Cafe", ELSEWHERE, WifiInfo.SECURITY_TYPE_PSK);
        assertEquals("rejected_network", requestOn(TOKEN));
        device.joinWifi("Test Home", HOME, WifiInfo.SECURITY_TYPE_OPEN);
        assertEquals("rejected_network", requestOn(TOKEN));
        device.joinWifi("Test Home", HOME, WifiInfo.SECURITY_TYPE_PSK);
        assertEquals("rejected_token", requestOn("another-token"));
        assertEquals("rejected_token", requestOn(null));
        assertEquals("no refused request writes", NOTHING, device.gateway.writes);
        assertFalse(device.gateway.isEnabled(app));

        assertEquals("ok", requestOn(TOKEN));
        assertEquals(ON, device.gateway.writes);
        assertTrue(device.gateway.isEnabled(app));
    }

    /** Sends the broadcast an automation app sends and returns the result of the reply. */
    private String requestOn(String token) {
        shadowOf(app).clearBroadcastIntents();
        new KeepADBAutomationReceiver().onReceive(app, new Intent(KeepADBAutomation.ACTION_WIFI_ADB_ON)
                .putExtra(KeepADBAutomation.EXTRA_TOKEN, token)
                .putExtra(KeepADBAutomation.EXTRA_REPLY_PACKAGE, "com.example.automation"));
        KeepADBUpgradeTestSupport.settle();
        String result = null;
        for (Intent sent : shadowOf(app).getBroadcastIntents()) {
            if (!KeepADBAutomation.ACTION_RESULT.equals(sent.getAction())) continue;
            assertNull("one reply", result);
            result = sent.getStringExtra(KeepADBAutomation.EXTRA_RESULT);
        }
        return result;
    }

    // ---- Helpers --------------------------------------------------------------------------------------------

    /** The next start after a death: the broadcast once more, or only the user opening the app. */
    private List<Runnable> recoveries() {
        return Arrays.asList(() -> device.startAfterUpdate(), () -> device.openHome());
    }

    private void installOwedRestart() {
        device.install(RESTART_OWED, false);
        device.joinWifi("Test Home", HOME, WifiInfo.SECURITY_TYPE_PSK);
    }

    private boolean restartOwed() {
        return KeepADBRuntimeMarkers.getRestartOnPendingAt(app) >= 0;
    }

    /** What was written to the Wifi-ADB switch since the last call or install. */
    private List<Boolean> takeWrites() {
        List<Boolean> writes = new ArrayList<>(device.gateway.writes);
        device.gateway.writes.clear();
        return writes;
    }

    private void assertRestartFinished(String at) {
        assertEquals(at, ON, device.gateway.writes);
        assertTrue(at, device.gateway.isEnabled(app));
        assertFalse(at, restartOwed());
        assertTrue(at, KeepADBPreferences.getLastDesiredOn(app));
    }

    /** The clean-up reads Android's own clock, which runs on with every start; the times move along. */
    private void installOwedSelfPair() {
        device.install(SELF_PAIR_OWED, true);
        long ahead = SystemClock.elapsedRealtime() - device.clock.elapsed;
        SharedPreferences.Editor editor = selfPair().edit();
        for (String key : new String[] {"claim_elapsed", "found_off_elapsed"}) {
            editor.putLong(key, selfPair().getLong(key, 0L) + ahead);
        }
        editor.commit();
    }

    private SharedPreferences selfPair() {
        return app.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE);
    }
}
