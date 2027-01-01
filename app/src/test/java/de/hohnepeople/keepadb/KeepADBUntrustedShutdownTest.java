package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import androidx.test.core.app.ApplicationProvider;

import java.util.Arrays;
import java.util.Collections;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowWifiInfo;

/**
 * #864: the opt-in shutdown of Wireless Debugging on an untrusted Wi-Fi. Covers both directions
 * of every rule: the cases that must switch off, and the ones that must leave a session alone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBUntrustedShutdownTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private static final String HOME = "aa:bb:cc:00:00:01";
    private static final String CAFE = "aa:bb:cc:00:00:02";
    private static final String CAFE_OTHER_AP = "aa:bb:cc:00:00:03";

    private final Context context = ApplicationProvider.getApplicationContext();
    private KeepADBFakeSettingsGateway gateway;
    private KeepADBFakeScheduler scheduler;

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADBForceMode.setClockForTesting(new KeepADBForceTestSupport.TestClock());
        gateway = new KeepADBFakeSettingsGateway(true);
        KeepADB.setGatewayForTesting(gateway);
        scheduler = new KeepADBFakeScheduler();
        KeepADBUntrustedShutdown.setSchedulerForTesting(scheduler);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBPreferences.setLastDesiredOn(context, true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(context, HOME, "Home");
        KeepADBPreferences.setUntrustedShutdownEnabled(context, true);
    }

    @After
    public void tearDown() {
        KeepADBUntrustedShutdown.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADB.resetForTesting();
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void offByDefault_anUntrustedNetworkOnlyKeepsTheOldBehavior() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .remove("untrusted_shutdown_enabled").commit();
        connectTo("Cafe", CAFE);

        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertEquals(Collections.emptyList(), gateway.writes);
        assertNull(posted());
    }

    @Test
    public void untrustedReadableNetwork_switchesOffWithoutRecordingAUserOff() {
        connectTo("Cafe", CAFE);

        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertFalse(gateway.isEnabled(context));
        assertTrue("Keep-Alive must stay armed: the policy is not the user's off",
                KeepADBPreferences.getLastDesiredOn(context));
        assertFalse(KeepADB.wasLastExplicitIntentOff(context));
        assertFalse(KeepADB.consumeUserDisabled());
        Notification notification = posted();
        assertNotNull(notification);
        assertEquals(context.getString(R.string.untrusted_shutdown_off_title),
                notification.extras.getString(Notification.EXTRA_TITLE));
    }

    @Test
    public void aTimerOnlySessionIsSwitchedOffOnAnUntrustedNetworkToo() {
        // #1000 review: the timer is a Keep-Alive overlay, so the network rules apply to it while
        // the stored Keep-Alive setting is off.
        KeepADBPreferences.setKeepAliveEnabled(context, false);
        KeepADBTimer.setClockForTesting(new KeepADBForceTestSupport.TestClock());
        connectTo("Home", HOME);
        KeepADBTimer.start(context, KeepADBTimer.Duration.HOUR_1, "test");
        connectTo("Cafe", CAFE);

        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertEquals(Boolean.FALSE, gateway.writes.get(gateway.writes.size() - 1));
        assertFalse(gateway.isEnabled(context));
        KeepADBTimer.resetForTesting();
    }

    @Test
    public void blockedAccessPoint_switchesOff() {
        connectTo("Home", HOME);
        KeepADBNetworkBlocklist.blockBssid(context, HOME);

        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertEquals(Collections.singletonList(false), gateway.writes);
    }

    @Test
    public void trustedNetwork_staysOn() {
        connectTo("Home", HOME);

        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertEquals(Collections.emptyList(), gateway.writes);
    }

    @Test
    public void withoutKeepAliveOrWifiOrWhenAlreadyOff_nothingIsWritten() {
        connectTo("Cafe", CAFE);
        KeepADBPreferences.setKeepAliveEnabled(context, false);
        KeepADBUntrustedShutdown.evaluate(context, "test");
        KeepADBPreferences.setKeepAliveEnabled(context, true);

        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
        KeepADBUntrustedShutdown.evaluate(context, "test");
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);

        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertEquals(Collections.emptyList(), gateway.writes);
    }

    @Test
    public void forceModeSuspendsThePolicy() {
        connectTo("Cafe", CAFE);
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));

        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertFalse("force mode must not be undone by the policy", gateway.writes.contains(false));
    }

    @Test
    public void manualEnableStaysOnInThatWifiUntilTheAccessPointChanges() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        assertEquals(KeepADB.ToggleResult.APPLIED, KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP));

        KeepADBUntrustedShutdown.evaluate(context, "test");
        assertEquals("the manual session stays on", Collections.singletonList(true), gateway.writes);

        connectTo("Cafe", CAFE_OTHER_AP);
        KeepADBUntrustedShutdown.evaluate(context, "test");
        assertEquals(Arrays.asList(true, false), gateway.writes);
    }

    @Test
    public void endedSessionEndsTheManualExemption() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        assertTrue(KeepADBUntrustedShutdown.isManuallyExempt(context));

        KeepADBUntrustedShutdown.onSessionEnded(context);

        assertFalse(KeepADBUntrustedShutdown.isManuallyExempt(context));
        KeepADBUntrustedShutdown.evaluate(context, "test");
        assertEquals(Arrays.asList(true, false), gateway.writes);
    }

    @Test
    public void automaticEnableGrantsNoExemption() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, "keep_alive_check");
        scheduler.advanceBy(10_000L);

        assertFalse(KeepADBUntrustedShutdown.isManuallyExempt(context));
    }

    @Test
    public void unreadableIdentity_isConfirmedBeforeSwitchingOff() {
        connectTo("", null);

        KeepADBUntrustedShutdown.evaluate(context, "test");
        assertEquals("no immediate write on a single unreadable read",
                Collections.emptyList(), gateway.writes);
        scheduler.advanceBy(KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS[0]);
        assertEquals(Collections.emptyList(), gateway.writes);
        scheduler.advanceBy(KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS[1]);

        assertEquals(Collections.singletonList(false), gateway.writes);
    }

    @Test
    public void unreadableIdentityThatTurnsTrusted_staysOn() {
        connectTo("", null);
        KeepADBUntrustedShutdown.evaluate(context, "test");
        scheduler.advanceBy(KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS[0]);

        connectTo("Home", HOME);
        scheduler.advanceBy(KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS[1]);

        assertEquals(Collections.emptyList(), gateway.writes);
    }

    @Test
    public void staleTrigger_isAbortedByTheGuardInsideTheLock() {
        connectTo("Cafe", CAFE);

        KeepADB.ToggleResult result = KeepADB.applyPolicyOff(context, "test", app -> false);

        assertEquals(KeepADB.ToggleResult.GUARD_ABORTED, result);
        assertEquals(Collections.emptyList(), gateway.writes);
    }

    @Test
    public void failedWrite_postsTheFailureNotice() {
        connectTo("Cafe", CAFE);
        gateway.setWriteSuccess(false);

        KeepADBUntrustedShutdown.evaluate(context, "test");

        Notification notification = posted();
        assertNotNull(notification);
        assertEquals(context.getString(R.string.untrusted_shutdown_failed_title),
                notification.extras.getString(Notification.EXTRA_TITLE));
    }

    /** Codex review: a trusted access point in between must not revive the exemption later. */
    @Test
    public void exemptionEndsOnAnyOtherAccessPointAndDoesNotReviveOnReturn() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        connectTo("Home", HOME);
        KeepADBUntrustedShutdown.evaluate(context, "test");
        assertEquals(Collections.singletonList(true), gateway.writes);

        connectTo("Cafe", CAFE);
        KeepADBUntrustedShutdown.evaluate(context, "test");
        assertEquals(Arrays.asList(true, false), gateway.writes);
    }

    /** #998: an automation "on" passed the network protection; it never exempts a network. */
    @Test
    public void automationEnableGrantsNoExemption() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_AUTOMATION);
        assertFalse(KeepADBUntrustedShutdown.isManuallyExempt(context));
    }

    /** #998: an automation "off" ends an exemption like any manual off. */
    @Test
    public void automationDisableEndsAnExemption() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        assertTrue(KeepADBUntrustedShutdown.isManuallyExempt(context));
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_AUTOMATION);
        assertFalse(KeepADBUntrustedShutdown.isManuallyExempt(context));
    }

    /** Codex review: an unreadable identity cannot prove the same access point. */
    @Test
    public void manualEnableOnAnUnreadableIdentityGrantsNoExemption() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("", null);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        assertFalse(KeepADBUntrustedShutdown.isManuallyExempt(context));

        KeepADBUntrustedShutdown.evaluate(context, "test");
        for (long delay : KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS) scheduler.advanceBy(delay);

        assertEquals(Arrays.asList(true, false), gateway.writes);
    }

    /** A brief unreadable phase (a roam back to the same access point) keeps the exemption. */
    @Test
    public void briefUnreadablePhaseOnTheSameAccessPointKeepsTheExemption() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);

        connectTo("", null);
        assertFalse("no exemption while the identity is unreadable",
                KeepADBUntrustedShutdown.isManuallyExempt(context));
        KeepADBUntrustedShutdown.evaluate(context, "test");
        connectTo("Cafe", CAFE);
        for (long delay : KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS) scheduler.advanceBy(delay);

        assertEquals(Collections.singletonList(true), gateway.writes);
    }

    /** Codex review: an accepted write that leaves debugging on is a failure, not "turned off". */
    @Test
    public void acceptedButIneffectiveWrite_reportsTheFailure() {
        KeepADB.setGatewayForTesting(new KeepADBSettingsGateway() {
            @Override
            public boolean isEnabled(Context context) {
                return true;
            }

            @Override
            public boolean write(Context appContext, boolean on) {
                return true;
            }
        });
        connectTo("Cafe", CAFE);

        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertEquals(context.getString(R.string.untrusted_shutdown_failed_title),
                posted().extras.getString(Notification.EXTRA_TITLE));
    }

    /** Codex review round 2: an unreadable readback after the write is no confirmed "off". */
    @Test
    public void unreadableReadbackAfterTheWrite_reportsTheFailure() {
        boolean[] written = {false};
        KeepADB.setGatewayForTesting(new KeepADBSettingsGateway() {
            @Override
            public boolean isEnabled(Context context) {
                if (written[0]) throw new SecurityException("read restricted");
                return true;
            }

            @Override
            public boolean write(Context appContext, boolean on) {
                written[0] = true;
                return true;
            }
        });
        connectTo("Cafe", CAFE);

        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertTrue(written[0]);
        assertEquals(context.getString(R.string.untrusted_shutdown_failed_title),
                posted().extras.getString(Notification.EXTRA_TITLE));
    }

    /**
     * Codex review round 2: an identity that turns unreadable between the readable decision and
     * the guarded write gets the confirmation period, not an immediate shutdown.
     */
    @Test
    public void identityTurningUnreadableBeforeTheWrite_isConfirmedFirst() {
        int[] reads = {0};
        KeepADBFakeSettingsGateway inner = new KeepADBFakeSettingsGateway(true);
        KeepADB.setGatewayForTesting(new KeepADBSettingsGateway() {
            @Override
            public boolean isEnabled(Context context) {
                // The second read is the guard's: the access point drops out right before it.
                if (++reads[0] == 2) connectTo("", null);
                return inner.isEnabled(context);
            }

            @Override
            public boolean write(Context appContext, boolean on) {
                return inner.write(appContext, on);
            }
        });
        connectTo("Cafe", CAFE);

        KeepADBUntrustedShutdown.evaluate(context, "test");
        assertEquals("no immediate write", Collections.emptyList(), inner.writes);

        for (long delay : KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS) scheduler.advanceBy(delay);
        assertEquals(Collections.singletonList(false), inner.writes);
    }

    /** Codex review round 3: a service restart ends an exemption recorded before the gap. */
    @Test
    public void serviceRestartEndsAnOlderExemption() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        scheduler.advanceBy(KeepADBUntrustedShutdown.OBSERVATION_RESUME_GRACE_MS + 1);

        KeepADBUntrustedShutdown.onObservationResumed(context);

        assertFalse(KeepADBUntrustedShutdown.isManuallyExempt(context));
        KeepADBUntrustedShutdown.evaluate(context, "test");
        assertEquals(Arrays.asList(true, false), gateway.writes);
    }

    /** The tap that starts the service keeps its own, fresh exemption. */
    @Test
    public void serviceStartRightAfterTheManualTapKeepsTheExemption() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        scheduler.advanceBy(1_000L);

        KeepADBUntrustedShutdown.onObservationResumed(context);

        assertTrue(KeepADBUntrustedShutdown.isManuallyExempt(context));
    }

    /** Codex review round 4: a pending confirmation ends when the service stops observing. */
    @Test
    public void serviceStopCancelsAPendingConfirmation() {
        connectTo("", null);
        KeepADBUntrustedShutdown.evaluate(context, "test");

        KeepADBUntrustedShutdown.onObservationStopped();
        for (long delay : KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS) scheduler.advanceBy(delay);

        assertEquals(Collections.emptyList(), gateway.writes);
    }

    /** Codex review round 4: a manual enable without an exemption starts the confirmation itself. */
    @Test
    public void manualEnableOnAnUnreadableIdentityStartsTheConfirmationAtOnce() {
        KeepADB.setGatewayForTesting(gateway = new KeepADBFakeSettingsGateway(false));
        connectTo("", null);

        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        for (long delay : KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS) scheduler.advanceBy(delay);

        assertEquals("no network callback or heartbeat needed", Arrays.asList(true, false), gateway.writes);
    }

    /** #880: a manual enable that Android reverts grants no exemption to a later settings enable. */
    @Test
    public void manualEnableThatDoesNotStick_grantsNoExemption() {
        boolean[] on = {false};
        KeepADB.setGatewayForTesting(new KeepADBSettingsGateway() {
            @Override
            public boolean isEnabled(Context context) {
                return on[0];
            }

            @Override
            public boolean write(Context appContext, boolean value) {
                if (!value) on[0] = false;
                return true;
            }
        });
        connectTo("Cafe", CAFE);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        assertNull(KeepADBPreferences.getUntrustedShutdownManualBssid(context));

        on[0] = true; // enabled later in Android's own settings
        KeepADBUntrustedShutdown.evaluate(context, "test");

        assertFalse("an Android-settings enable is not exempt", on[0]);
    }

    /** #885: switching the #860 security check on applies the shutdown at once. */
    @Test
    public void switchingTheSecurityCheckOnOverADowngradedAccessPoint_switchesOffAtOnce() {
        connectTo("Home", HOME);
        setSecurityType(2); // PSK
        KeepADBReceiver.allowBssidOnly(context, HOME, "Home"); // records the baseline
        setSecurityType(0); // now open
        gateway.writes.clear();
        ProtectionActivity activity = org.robolectric.Robolectric.buildActivity(ProtectionActivity.class)
                .setup().get();
        android.widget.Switch toggle = activity.findViewById(R.id.settings_security_check_toggle);
        assertFalse(toggle.isChecked());

        toggle.performClick();

        assertTrue(KeepADBTrustedNetwork.isSecurityCheckEnabled(context));
        assertEquals(Collections.singletonList(false), gateway.writes);
    }

    private void setSecurityType(int type) {
        WifiManager wifiManager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        WifiInfo info = wifiManager.getConnectionInfo();
        try {
            WifiInfo.class.getMethod("setCurrentSecurityType", int.class).invoke(info, type);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        shadowOf(wifiManager).setConnectionInfo(info);
    }

    /**
     * #1458: on Android 17 a recovery pulse interrupted by a roam to an untrusted network used to
     * put back "on" and left the shutdown to undo it. Its off stage must be the last write.
     */
    @Test
    public void aPulseOnAndroid17AfterARoamNeverSwitchesOnInTheUntrustedNetwork() {
        pulseOnAndroid17(() -> roamTo("Cafe", CAFE));

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertFalse(gateway.isEnabled(context));
        assertNotNull("the user still learns why Wifi-ADB is off", posted());
        assertEquals(KeepADBSessionEnd.Reason.NETWORK_PROTECTION, KeepADBSessionEnd.get(context));
        assertTrue("Keep-Alive must stay armed", KeepADBPreferences.getLastDesiredOn(context));
        assertFalse(KeepADB.isRecoveryPulseActive());
    }

    /** #1458: the decision knows no exception, so the optional shutdown does not have to be on. */
    @Test
    public void aPulseOnAndroid17StaysOffInTheUntrustedNetworkWithoutTheShutdownSetting() {
        KeepADBPreferences.setUntrustedShutdownEnabled(context, false);

        pulseOnAndroid17(() -> roamTo("Cafe", CAFE));

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertNull("no shutdown rule is on, so none is named", posted());
        assertNull(KeepADBSessionEnd.get(context));
    }

    /** #1458: the access point did not change, but the connection became an open one (#997). */
    @Test
    public void aPulseOnAndroid17StaysOffOnAnOpenNetwork() {
        KeepADBPreferences.setUntrustedShutdownEnabled(context, false);
        KeepADBPreferences.setOpenNetworkShutdownEnabled(context, true);

        pulseOnAndroid17(() -> {
            roamTo("Home", HOME);
            setSecurityType(0); // open
        });

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertNotNull(posted());
    }

    /** #1458: an unreadable identity is no trusted one, but no reason to name the protection. */
    @Test
    public void aPulseOnAndroid17StaysOffWhileTheIdentityIsUnreadable() {
        pulseOnAndroid17(() -> roamTo("", null));

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertNull(posted());
        assertNull(KeepADBSessionEnd.get(context));
    }

    /** #1458 review: an off stage without effect is made up for at once, not by the heartbeat. */
    @Test
    public void aProtectedPulseWhoseOffDidNotTakeEffectIsShutDownAtOnce() {
        gateway.setWriteTakesEffect(false);

        pulseOnAndroid17(() -> {
            moveTo("Cafe", CAFE);
            gateway.setWriteTakesEffect(true);
        });

        assertEquals("the pulse's off, then the shutdown's", Arrays.asList(false, false), gateway.writes);
        assertFalse(gateway.isEnabled(context));
        assertEquals(context.getString(R.string.untrusted_shutdown_off_title),
                posted().extras.getString(Notification.EXTRA_TITLE));
        assertEquals(KeepADBSessionEnd.Reason.NETWORK_PROTECTION, KeepADBSessionEnd.get(context));
    }

    @Test
    public void aProtectedPulseThatCannotSwitchOffReportsTheFailure() {
        gateway.setWriteTakesEffect(false);

        pulseOnAndroid17(() -> moveTo("Cafe", CAFE));

        assertEquals(Arrays.asList(false, false), gateway.writes);
        assertEquals(context.getString(R.string.untrusted_shutdown_failed_title),
                posted().extras.getString(Notification.EXTRA_TITLE));
        assertNull(KeepADBSessionEnd.get(context));
    }

    @Test
    public void aProtectedPulseWhoseOffDidNotTakeEffectClaimsNothingWithoutAShutdownRule() {
        KeepADBPreferences.setUntrustedShutdownEnabled(context, false);
        gateway.setWriteTakesEffect(false);
        markProfileActive();

        pulseOnAndroid17(() -> moveTo("Cafe", CAFE));

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertEquals("Wifi-ADB is still on, and so is its profile", 1,
                KeepADBProfiles.activeSlot(context));
        assertNull(posted());
        assertNull(KeepADBSessionEnd.get(context));
    }

    /** #1458 review: the decision that stops the pulse is the one that is reported. */
    @Test
    public void theReportedReasonIsTheDecisionThatStoppedThePulse() {
        KeepADBPreferences.setUntrustedShutdownEnabled(context, false);
        KeepADBPreferences.setOpenNetworkShutdownEnabled(context, true);
        int[] reads = {0};
        try {
            pulseOnAndroid17(() -> {
                moveTo("Home", HOME);
                KeepADBOpenNetwork.setProbeForTesting(new KeepADBOpenNetwork.Probe() {
                    @Override
                    public Integer securityTier(Context context) {
                        return null;
                    }

                    @Override
                    public boolean captivePortal(Context context) {
                        return reads[0]++ == 0; // signed in right after the first look
                    }
                });
            });
        } finally {
            KeepADBOpenNetwork.setProbeForTesting(null);
        }

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertEquals(context.getString(R.string.open_network_off_text),
                posted().extras.getString(Notification.EXTRA_TEXT));
        assertEquals(KeepADBSessionEnd.Reason.NETWORK_PROTECTION, KeepADBSessionEnd.get(context));
    }

    /** #1458 review: without Keep-Alive no shutdown rule runs, so none is named. */
    @Test
    public void aProtectedPulseNamesNoRuleOnceKeepAliveIsOff() {
        pulseOnAndroid17(() -> {
            moveTo("Cafe", CAFE);
            KeepADBPreferences.setKeepAliveEnabled(context, false);
        });

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertNull(posted());
        assertNull(KeepADBSessionEnd.get(context));
    }

    /** #1458 review: a manual session is exempt from the rule, so the rule is not the reason. */
    @Test
    public void aProtectedPulseNamesNoRuleForAManuallyExemptSession() {
        KeepADBPreferences.setUntrustedShutdownManualBssid(context, HOME, 0L);

        pulseOnAndroid17(() -> {
            KeepADBNetworkBlocklist.blockBssid(context, HOME);
            KeepADB.noteNetworkChanged();
        });

        assertEquals(Collections.singletonList(false), gateway.writes);
        assertNull(posted());
        assertNull(KeepADBSessionEnd.get(context));
    }

    /** #1458 review: a manual "on" right after the pulse was stopped makes its notice stale. */
    @Test
    public void aNewerManualOnSuppressesTheNoticeOfTheProtectedPulse() {
        runOnceOnSurfaceRefresh(() -> KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP));

        KeepADBFakeScheduler pulseScheduler = pulseOnAndroid17(() -> moveTo("Cafe", CAFE));
        pulseScheduler.advanceBy(KeepADB.MANUAL_REENABLE_GAP_MS);

        assertEquals(Arrays.asList(false, true), gateway.writes);
        assertTrue(gateway.isEnabled(context));
        assertNull(posted());
        assertNull(KeepADBSessionEnd.get(context));
    }

    /** The same for an "on" from Android's settings, which is no KeepADB intent. */
    @Test
    public void anOnFromAndroidSettingsSuppressesTheNoticeOfTheProtectedPulse() {
        runOnceOnSurfaceRefresh(() -> {
            KeepADBPreferences.setKeepAliveEnabled(context, false); // no shutdown of its own
            gateway.setEnabledByUser(true);
        });

        pulseOnAndroid17(() -> moveTo("Cafe", CAFE));

        assertTrue(gateway.isEnabled(context));
        assertNull(posted());
    }

    /** An off stage that took effect ends the profile, as every off does (#1068). */
    @Test
    public void aProtectedPulseEndsTheActiveProfile() {
        markProfileActive();

        pulseOnAndroid17(() -> moveTo("Cafe", CAFE));

        assertEquals(0, KeepADBProfiles.activeSlot(context));
    }

    private void markProfileActive() {
        KeepADBPreferences.prefs(context).edit().putInt(KeepADBProfiles.KEY_ACTIVE, 1).commit();
    }

    /** #1458 review: an "on" between the last check and the post takes the notice back. */
    @Test
    public void aManualOnWhileTheNoticeIsPostedWithdrawsIt() {
        // No other surface may post, so the hook runs for the notice of the protection alone.
        KeepADB.setSurfaceRefresherForTesting(new KeepADBFakeSurfaceRefresher());
        boolean[] posting = {false};
        KeepADBFakeScheduler pulseScheduler;
        KeepADBLockScreen.beforePostForTesting = () -> {
            if (posting[0]) return;
            posting[0] = true;
            KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        };
        try {
            pulseScheduler = pulseOnAndroid17(() -> moveTo("Cafe", CAFE));
        } finally {
            KeepADBLockScreen.beforePostForTesting = null;
        }
        pulseScheduler.advanceBy(KeepADB.MANUAL_REENABLE_GAP_MS);

        assertTrue("the notice was on its way", posting[0]);
        assertTrue(gateway.isEnabled(context));
        assertNull(posted());
    }

    /** The pulse refreshes the surfaces when it is stopped, before its notice. */
    private void runOnceOnSurfaceRefresh(Runnable action) {
        boolean[] done = {false};
        KeepADB.setSurfaceRefresherForTesting(app -> {
            if (done[0]) return;
            done[0] = true;
            action.run();
        });
    }

    /** The network changed, but no callback has evaluated the shutdown yet. */
    private void moveTo(String ssid, String bssid) {
        connectTo(ssid, bssid);
        KeepADB.noteNetworkChanged();
    }

    /** #1458: after the protected pulse, a trusted network brings Wifi-ADB back as usual. */
    @Test
    public void keepAliveSwitchesBackOnInATrustedNetworkAfterAProtectedPulse() {
        KeepADBFakeScheduler pulseScheduler = pulseOnAndroid17(() -> roamTo("Cafe", CAFE));
        KeepADB.setEnabled(context, true, "keep_alive_check", KeepADBService::isAutoEnableStillPermitted);
        pulseScheduler.advanceBy(KeepADB.TOGGLE_COOLDOWN_MS);
        assertEquals("not in the untrusted network", Collections.singletonList(false), gateway.writes);

        roamTo("Home", HOME);
        KeepADB.setEnabled(context, true, "keep_alive_check", KeepADBService::isAutoEnableStillPermitted);
        pulseScheduler.advanceBy(KeepADB.TOGGLE_COOLDOWN_MS);

        assertEquals(Arrays.asList(false, true), gateway.writes);
        assertNull("the new session drops the old reason", KeepADBSessionEnd.get(context));
    }

    /** #1197: a roam to a trusted network restores "on"; a later report of an untrusted one ends it. */
    @Test
    public void aPulseRestoredInATrustedNetworkIsShutDownByALaterUntrustedCallback() {
        KeepADBTrustedNetwork.addBssid(context, CAFE_OTHER_AP, "Office");
        pulseOnAndroid17(() -> roamTo("Office", CAFE_OTHER_AP));
        assertEquals(Arrays.asList(false, true), gateway.writes);
        assertNull(posted());

        roamTo("Cafe", CAFE);

        assertEquals(Arrays.asList(false, true, false), gateway.writes);
        assertNotNull(posted());
    }

    /** Force mode suspends the network protection (#763), for an interrupted pulse too. */
    @Test
    public void forceModeStillRestoresAnInterruptedPulseOnAndroid17() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        gateway.writes.clear();

        pulseOnAndroid17(() -> roamTo("Cafe", CAFE));

        assertEquals(Arrays.asList(false, true), gateway.writes);
    }

    /** Runs a pulse that starts in the trusted network; {@code duringPause} runs between its stages. */
    private KeepADBFakeScheduler pulseOnAndroid17(Runnable duringPause) {
        connectTo("Home", HOME);
        KeepADBFakeScheduler pulseScheduler = new KeepADBFakeScheduler() {
            @Override
            public void sleep(long delayMs) {
                super.sleep(delayMs);
                duringPause.run();
            }
        };
        KeepADB.setSchedulerForTesting(pulseScheduler);
        long generation = KeepADB.currentNetworkGeneration();
        KeepADB.systemRestartsWifiAdbOverrideForTesting = true;
        try {
            KeepADB.performRecoveryPulse(context,
                    ctx -> KeepADB.currentNetworkGeneration() == generation);
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
        } finally {
            KeepADB.systemRestartsWifiAdbOverrideForTesting = null;
        }
        return pulseScheduler;
    }

    /** What the Keep-Alive service does on a network callback. */
    private void roamTo(String ssid, String bssid) {
        moveTo(ssid, bssid);
        KeepADBUntrustedShutdown.evaluate(context, "roam");
    }

    private void connectTo(String ssid, String bssid) {
        WifiManager wifiManager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID(ssid);
        shadowOf(info).setBSSID(bssid);
        shadowOf(wifiManager).setConnectionInfo(info);
    }

    private Notification posted() {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        return shadowOf(manager).getNotification(KeepADBUntrustedShutdown.NOTIFICATION_ID);
    }
}
