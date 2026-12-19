package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import androidx.test.core.app.ApplicationProvider;

import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowKeyguardManager;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowWifiInfo;

/**
 * Behavior of the untrusted-network prompt (#446): when it is raised, when it must stay quiet,
 * and what its two action buttons actually do.
 *
 * <p>The load-bearing property is that the prompt never fails open. The allow action is the only
 * path from here into {@link KeepADBTrustedNetwork}, and declining, throttling or cancelling must
 * leave the allowlist untouched -- each of those is asserted separately below, because a prompt
 * that silently trusted a network would defeat the whole allowlist introduced in #245.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBNetworkTrustPromptTest {

    private static final String BSSID = "aa:bb:cc:dd:ee:01";
    private static final String OTHER_BSSID = "aa:bb:cc:dd:ee:02";

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = ApplicationProvider.getApplicationContext();

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        prefs().edit().clear().commit();
        KeepADB.resetForTesting();
    }

    @After
    public void tearDown() {
        prefs().edit().clear().commit();
        KeepADB.resetForTesting();
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
    }

    // --- Raising and throttling -------------------------------------------------------------

    @Test
    public void aBlockOnAReadableAccessPointRaisesThePromptWithBothActions() {
        // #592: SSID/BSSID only appear in the prompt text after the opt-in.
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        connectTo("Cafe-WLAN", BSSID);

        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        Notification notification = postedPrompt();
        assertNotNull("The block must raise a prompt notification", notification);
        assertEquals(2, notification.actions.length);
        assertEquals(KeepADBReceiver.ACTION_TRUST_NETWORK, actionIntent(notification, 0).getAction());
        assertEquals(KeepADBReceiver.ACTION_BLOCK_NETWORK, actionIntent(notification, 1).getAction());
        assertEquals(BSSID,
                actionIntent(notification, 0).getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID));
        assertEquals("The block action names the same access point", BSSID,
                actionIntent(notification, 1).getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID));
        // The SSID is what the user recognizes; the BSSID disambiguates a mesh access point.
        String text = notification.extras.getString(Notification.EXTRA_TEXT);
        assertTrue("Prompt text must name the SSID: " + text, text.contains("Cafe-WLAN"));
        assertTrue("Prompt text must name the BSSID: " + text,
                text.contains(BSSID.toUpperCase(java.util.Locale.ROOT)));
        // #759/#766: with details on, the content tap opens the decision dialog for this access
        // point (it used to open the top of SettingsActivity).
        Intent content = shadowOf(notification.contentIntent).getSavedIntent();
        assertEquals(NetworkDecisionActivity.class.getName(), content.getComponent().getClassName());
        assertEquals(KeepADBNetworkTrustPrompt.ACTION_DECIDE, content.getAction());
        assertEquals(BSSID, content.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID));
    }

    @Test
    public void anUnreadableSsidDisplaysUppercaseWithoutChangingTheTrustedLabel() {
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        connectTo("", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        Notification notification = postedPrompt();
        assertTrue(notification.extras.getString(Notification.EXTRA_TEXT)
                .contains(BSSID.toUpperCase(java.util.Locale.ROOT)));
        Intent allow = actionIntent(notification, 0);
        assertEquals(BSSID, allow.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID));
        assertEquals("The action keeps the raw fallback label", BSSID,
                allow.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_LABEL));
        KeepADBReceiver.handleTrustNetworkAction(context,
                allow.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID),
                allow.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_LABEL));
        assertEquals(BSSID, KeepADBTrustedNetwork.getEntries(context).get(0).bssid);
        assertEquals("Storage keeps the raw fallback label", BSSID,
                KeepADBTrustedNetwork.getEntries(context).get(0).label);
    }

    @Test
    public void thePromptUsesItsOwnAudibleChannelSeparateFromTheSilentServiceChannel() {
        connectTo("Cafe-WLAN", BSSID);
        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context);

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel =
                manager.getNotificationChannel(KeepADBNetworkTrustPrompt.CHANNEL_ID);
        assertNotNull(channel);
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel.getImportance());
        assertFalse("A question must not share the ongoing service notification's id",
                KeepADBNetworkTrustPrompt.NOTIFICATION_ID == KeepADBNotification.NOTIFICATION_ID);
    }

    @Test
    public void theBlockedAccessPointIsRecordedForTheSettingsTransparencyList() {
        connectTo("Cafe-WLAN", BSSID);
        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context);

        List<KeepADBBlockedNetworkHistory.Entry> entries =
                KeepADBBlockedNetworkHistory.getEntries(context);
        assertEquals(1, entries.size());
        assertEquals(BSSID, entries.get(0).bssid);
    }

    /**
     * The regression this throttle exists for: both block sites are reached repeatedly (the 60s
     * heartbeat and every {@code adb_wifi_enabled} change), so an unthrottled prompt would
     * re-alert the user every minute for as long as they stay on the untrusted network.
     */
    @Test
    public void aSecondBlockOnTheSameAccessPointDoesNotPromptAgain() {
        connectTo("Cafe-WLAN", BSSID);

        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
    }

    @Test
    public void movingToADifferentAccessPointPromptsAgain() {
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        connectTo("Hotel-WLAN", OTHER_BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
    }

    /**
     * Issue #450: flapping between two untrusted APs (e.g. mesh edge or weak signal) must not
     * re-fire the prompt on every roam back and forth.
     */
    @Test
    public void flappingBetweenTwoUntrustedAccessPointsDoesNotRefirePrompt() {
        connectTo("Cafe-WLAN", BSSID);
        assertTrue("First visit to Cafe-WLAN must prompt",
                KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        connectTo("Hotel-WLAN", OTHER_BSSID);
        assertTrue("First visit to Hotel-WLAN must prompt",
                KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        // Roam back to Cafe-WLAN within the throttle interval
        connectTo("Cafe-WLAN", BSSID);
        assertFalse("Roam back to Cafe-WLAN must be throttled, not re-prompt",
                KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        // Roam back to Hotel-WLAN within the throttle interval
        connectTo("Hotel-WLAN", OTHER_BSSID);
        assertFalse("Roam back to Hotel-WLAN must be throttled, not re-prompt",
                KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        // A third, genuinely new untrusted AP must prompt
        String thirdBssid = "aa:bb:cc:dd:ee:03";
        connectTo("Airport-WLAN", thirdBssid);
        assertTrue("A third unseen AP must still prompt",
                KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
    }

    @Test
    public void promptHistoryEvictsOldestWhenCapacityExceeded() {
        for (int i = 0; i < KeepADBNetworkTrustPrompt.MAX_PROMPTED_BSSIDS; i++) {
            String bssid = String.format("aa:bb:cc:dd:ee:%02x", i);
            connectTo("Test-WLAN-" + i, bssid);
            assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        }

        // All entered BSSIDs should currently be throttled
        long checkNow = System.currentTimeMillis();
        for (int i = 0; i < KeepADBNetworkTrustPrompt.MAX_PROMPTED_BSSIDS; i++) {
            String bssid = String.format("aa:bb:cc:dd:ee:%02x", i);
            assertFalse("BSSID " + bssid + " must be throttled",
                    KeepADBNetworkTrustPrompt.shouldPrompt(context, bssid, checkNow));
        }

        // Adding one more should evict the oldest (index 0)
        String newBssid = "aa:bb:cc:dd:ee:ff";
        connectTo("New-WLAN", newBssid);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        long afterEvictNow = System.currentTimeMillis();
        String oldestBssid = String.format("aa:bb:cc:dd:ee:%02x", 0);
        assertTrue("Oldest BSSID must have been evicted and should prompt again",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, oldestBssid, afterEvictNow));
        assertFalse("Newly added BSSID must be throttled",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, newBssid, afterEvictNow));
    }

    @Test
    public void clearPromptStateClearsAllPromptedBssids() {
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        connectTo("Hotel-WLAN", OTHER_BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        KeepADBNetworkTrustPrompt.clearPromptState(context);

        long now = System.currentTimeMillis();
        assertTrue(KeepADBNetworkTrustPrompt.shouldPrompt(context, BSSID, now));
        assertTrue(KeepADBNetworkTrustPrompt.shouldPrompt(context, OTHER_BSSID, now));
    }

    /**
     * #474: the BSSID-targeted counterpart must forget only the access point named, leaving any
     * other access point's throttle marker intact.
     */
    @Test
    public void clearPromptStateForOneBssidLeavesTheOthersThrottleMarkerIntact() {
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        connectTo("Hotel-WLAN", OTHER_BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        KeepADBNetworkTrustPrompt.clearPromptState(context, BSSID);

        long now = System.currentTimeMillis();
        assertTrue("The trusted access point's marker must be gone",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, BSSID, now));
        assertFalse("A different, still-untrusted access point's marker must survive",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, OTHER_BSSID, now));
    }

    /**
     * #474: the regression this issue is about, end to end through the real entry point. Trusting
     * access point A from the main screen (or the notification) must not silently make the
     * currently-connected, still-untrusted access point B's own pending prompt notification
     * un-repeatable -- B was never trusted and must still get its own re-prompt after B's
     * suppression window would otherwise have already lapsed (simulated here by moving the clock
     * forward less than that window, which used to be irrelevant because the old global clear
     * wiped B's marker outright, making {@code shouldPrompt} return true regardless of elapsed
     * time).
     */
    @Test
    public void trustingOneAccessPointDoesNotClearAnotherAccessPointsPendingPromptState() {
        // B is the currently-connected, untrusted access point with a pending prompt.
        connectTo("Hotel-WLAN", OTHER_BSSID);
        assertTrue("B must be prompted once",
                KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        // The user instead trusts a different, historical access point A from the main screen.
        KeepADBReceiver.trustBssidAndAttemptConnect(context, BSSID, "Cafe-WLAN");

        // B's own throttle marker must still be exactly what it was: within the suppression
        // window, still throttled -- not wiped by A's trust action.
        long shortlyAfter = System.currentTimeMillis();
        assertFalse("B's pending prompt state must survive trusting a different access point",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, OTHER_BSSID, shortlyAfter));
    }

    /**
     * The counter-question to "does the gate ever fire?": does the suppression ever stop? A
     * throttle that no user action clears would be a permanently switched-off alarm for exactly
     * the failure this issue is about, so it must expire on its own.
     */
    @Test
    public void theSuppressionExpiresAndDoesNotSurviveAClockMovedBackwards() {
        connectTo("Cafe-WLAN", BSSID);
        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context);
        // The marker is stamped with wall-clock time by the production path above, so the
        // reference point here has to be the same clock.
        long now = System.currentTimeMillis();

        assertFalse(KeepADBNetworkTrustPrompt.shouldPrompt(context, BSSID, now));
        assertTrue(KeepADBNetworkTrustPrompt.shouldPrompt(context, BSSID,
                now + KeepADBNetworkTrustPrompt.PROMPT_REPEAT_INTERVAL_MS));
        assertTrue("A backwards clock must not suppress forever",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, BSSID, 0L));
        assertFalse(KeepADBNetworkTrustPrompt.shouldPrompt(context, "  ", now));
    }

    /**
     * #460: an unreadable identity used to be swallowed silently. It must now surface its own
     * notification (not the allow/block prompt -- there is no BSSID to act on) while still never
     * entering the blocked-access-point history, which only makes sense for a real, matchable
     * network.
     */
    @Test
    public void anUnreadableIdentityRaisesItsOwnNotificationInsteadOfBeingSwallowed() {
        connectTo("Cafe-WLAN", KeepADBNetworkIdentity.REDACTED_BSSID);

        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBIdentityRecheckDriver.blockAndConfirm(context);

        Notification notification = postedPrompt();
        assertNotNull("The unreadable identity must raise its own notification", notification);
        assertEquals(0, notification.actions == null ? 0 : notification.actions.length);
        assertTrue(KeepADBBlockedNetworkHistory.getEntries(context).isEmpty());
    }

    /**
     * #643 (AK1): with ACCESS_BACKGROUND_LOCATION the identity is readable after a background
     * start (measurement "Addendum 5", API 30 to 36.1), so the real call path -- {@link
     * KeepADBNetworkTrustPrompt#onBlockedByUntrustedNetwork} and {@link
     * KeepADBTrustedNetwork#getBlockReason} -- must see an ordinary unlisted network: the
     * allow/block prompt and UNTRUSTED_NETWORK, never the identity-unavailable fallback.
     */
    @Test
    public void aReadableIdentityRaisesTheAllowBlockPromptAndNotTheIdentityUnavailableFallback() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        connectTo("Cafe-WLAN", BSSID);

        assertEquals(KeepADBTrustedNetwork.BlockReason.UNTRUSTED_NETWORK,
                KeepADBTrustedNetwork.getBlockReason(context));
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        Notification notification = postedPrompt();
        assertNotNull(notification);
        assertEquals(context.getString(R.string.network_prompt_title),
                String.valueOf(notification.extras.getCharSequence(Notification.EXTRA_TITLE)));
        assertEquals("The readable network belongs in the blocked history", 1,
                KeepADBBlockedNetworkHistory.getEntries(context).size());
    }

    /**
     * #643 (AK1), counterpart: without the background grant the identity stays masked and the
     * fallback (block reason and its own notification) must remain -- fail closed.
     */
    @Test
    public void aMaskedIdentityStillYieldsTheIdentityUnavailableFallbackInAllowlistMode() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        connectTo("Cafe-WLAN", KeepADBNetworkIdentity.REDACTED_BSSID);

        assertEquals(KeepADBTrustedNetwork.BlockReason.IDENTITY_UNAVAILABLE,
                KeepADBTrustedNetwork.getBlockReason(context));
        KeepADBIdentityRecheckDriver.blockAndConfirm(context);

        Notification notification = postedPrompt();
        assertNotNull(notification);
        assertEquals(context.getString(R.string.network_prompt_identity_unavailable_title),
                String.valueOf(notification.extras.getCharSequence(Notification.EXTRA_TITLE)));
        assertTrue(KeepADBBlockedNetworkHistory.getEntries(context).isEmpty());
    }

    /**
     * Same throttle mechanism as the BSSID-keyed prompt (#460): repeated blocks on an unreadable
     * identity must not re-alert on every heartbeat.
     */
    @Test
    public void aSecondBlockOnAnUnreadableIdentityDoesNotNotifyAgain() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        connectTo("Cafe-WLAN", KeepADBNetworkIdentity.REDACTED_BSSID);
        KeepADBFakeScheduler scheduler = KeepADBIdentityRecheckDriver.blockAndConfirm(context);
        assertNotNull(postedPrompt());
        context.getSystemService(NotificationManager.class).cancelAll();

        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        assertFalse("A throttled state does not even start a new confirmation",
                scheduler.hasAnyPending());
        KeepADBIdentityRecheckDriver.runAllChecks(scheduler);
        assertNull(postedPrompt());
    }

    // --- #872: confirmation of an unreadable identity -----------------------------------------

    /**
     * The roam measured on s20: the first read is unreadable, the access point is readable again
     * before the first recheck. Nothing may be posted, and nothing may be throttled either -- a
     * later lasting problem must still be reported.
     */
    @Test
    public void anIdentityUnreadableOnlyDuringARoamPostsNothing() {
        KeepADBFakeScheduler scheduler = startConfirmation();
        assertFalse("The first unreadable read alone never posts", postedPromptExists());

        connectTo("Cafe-WLAN", BSSID);
        KeepADBIdentityRecheckDriver.runAllChecks(scheduler);

        assertNull(postedPrompt());
        assertFalse(scheduler.hasAnyPending());
        assertTrue("A resolved confirmation must not consume the 24 h throttle",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, "identity_unavailable",
                        System.currentTimeMillis()));
    }

    /** Readable again only at the third check: still a transient state, still nothing posted. */
    @Test
    public void anIdentityReadableAgainAtTheLastCheckPostsNothing() {
        KeepADBFakeScheduler scheduler = startConfirmation();
        long[] delays = KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS;
        scheduler.advanceBy(delays[0]);
        assertNull("Still unreadable at the second check: not yet", postedPrompt());

        connectTo("Cafe-WLAN", BSSID);
        scheduler.advanceBy(delays[1]);

        assertNull(postedPrompt());
        assertFalse(scheduler.hasAnyPending());
    }

    /**
     * A lasting problem is reported after exactly three unreadable checks: immediately, 5 s and
     * 10 s later -- not a moment earlier.
     */
    @Test
    public void aLastingUnreadableIdentityIsPostedOnlyAfterTheThirdCheck() {
        assertEquals(2, KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS.length);
        assertEquals(5_000L, KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS[0]);
        assertEquals(10_000L, KeepADBNetworkTrustPrompt.IDENTITY_RECHECK_DELAYS_MS[1]);
        KeepADBFakeScheduler scheduler = startConfirmation();

        scheduler.advanceBy(5_000L);
        assertNull(postedPrompt());
        scheduler.advanceBy(9_999L);
        assertNull("The third check is due only 15 s after the first", postedPrompt());
        scheduler.advanceBy(1L);

        Notification notification = postedPrompt();
        assertNotNull(notification);
        assertEquals(context.getString(R.string.network_prompt_identity_unavailable_title),
                String.valueOf(notification.extras.getCharSequence(Notification.EXTRA_TITLE)));
        assertFalse(scheduler.hasAnyPending());
    }

    /** Leaving Wi-Fi during the confirmation is not an unreadable network. */
    @Test
    public void losingWifiDuringTheConfirmationPostsNothing() {
        KeepADBFakeScheduler scheduler = startConfirmation();

        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
        KeepADBIdentityRecheckDriver.runAllChecks(scheduler);

        assertNull(postedPrompt());
        assertFalse(scheduler.hasAnyPending());
    }

    /**
     * Review finding (Codex, P2): switching Keep-Alive off during the confirmation makes the
     * warning irrelevant. It must not be posted, and must not consume the throttle that a later,
     * relevant warning needs.
     */
    @Test
    public void switchingKeepAliveOffDuringTheConfirmationPostsNothing() {
        KeepADBFakeScheduler scheduler = startConfirmation();
        KeepADBPreferences.setKeepAliveEnabled(context, false);
        KeepADBIdentityRecheckDriver.runAllChecks(scheduler);

        assertNull(postedPrompt());
        assertTrue(KeepADBNetworkTrustPrompt.shouldPrompt(context, "identity_unavailable",
                System.currentTimeMillis()));
    }

    /**
     * Review finding (Codex, round 3): switching Keep-Alive on after an explicit off in the app
     * reports the block from {@link MainActivity} while Wireless Debugging is off and the explicit
     * off is still stored. The warning that explains the pause must still arrive.
     */
    @Test
    public void enablingKeepAliveAfterAnExplicitOffStillGetsTheWarning() {
        KeepADBFakeScheduler scheduler = startConfirmation();
        KeepADBPreferences.setLastDesiredOn(context, false);
        assertFalse("Precondition: the service itself would not run",
                KeepADBService.shouldRun(context));

        KeepADBIdentityRecheckDriver.runAllChecks(scheduler);

        assertNotNull(postedPrompt());
    }

    /**
     * Review finding (Codex, round 2): the while-active check also runs after an explicit off in
     * the app when Wireless Debugging was then switched on outside it -- the service runs on
     * "debugging on" alone. A lasting unreadable identity must still be reported there.
     */
    @Test
    public void anExplicitOffFollowedByAnOutsideEnableStillGetsTheWarning() {
        android.provider.Settings.Global.putInt(context.getContentResolver(),
                "adb_wifi_enabled", 1);
        KeepADBFakeScheduler scheduler = startConfirmation();
        KeepADBPreferences.setLastDesiredOn(context, false);
        assertTrue("Precondition: the service still runs", KeepADBService.shouldRun(context));

        KeepADBIdentityRecheckDriver.runAllChecks(scheduler);

        assertNotNull(postedPrompt());
    }

    /**
     * The network callback reports every few seconds during a roam. Further blocks join the
     * running confirmation: neither a second schedule that would post twice nor a restart that
     * would postpone the result forever.
     */
    @Test
    public void furtherBlocksDuringTheConfirmationJoinIt() {
        KeepADBFakeScheduler scheduler = startConfirmation();
        scheduler.advanceBy(3_000L);
        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        scheduler.advanceBy(2_000L);
        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        scheduler.advanceBy(6_000L);
        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        scheduler.advanceBy(4_000L);

        assertNotNull("Joining must not postpone the 15 s result", postedPrompt());
        assertFalse(scheduler.hasAnyPending());
        assertTrue(diagnosticsExport().contains("outcome=joined"));
    }

    private KeepADBFakeScheduler startConfirmation() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        connectTo("Cafe-WLAN", KeepADBNetworkIdentity.REDACTED_BSSID);
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        KeepADBNetworkTrustPrompt.setSchedulerForTesting(scheduler);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBPreferences.setLastDesiredOn(context, true);
        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        assertTrue(scheduler.hasAnyPending());
        return scheduler;
    }

    private boolean postedPromptExists() {
        return postedPrompt() != null;
    }

    /**
     * #460: the click path differs by likely cause -- missing/denied ACCESS_FINE_LOCATION sends
     * the user to this app's system permission page rather than just to Settings, where they
     * would otherwise have to figure out the fix on their own.
     */
    @Test
    public void theIdentityUnavailableNotificationLinksToTheAppPermissionPageWhenPermissionIsMissing() {
        connectTo("Cafe-WLAN", KeepADBNetworkIdentity.REDACTED_BSSID);
        shadowOf((Application) context).denyPermissions(
                android.Manifest.permission.ACCESS_FINE_LOCATION);

        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBIdentityRecheckDriver.blockAndConfirm(context);

        Notification notification = postedPrompt();
        Intent target = shadowOf(notification.contentIntent).getSavedIntent();
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                target.getAction());
        assertEquals("package:" + context.getPackageName(), target.getData().toString());
    }

    /**
     * When the permission IS granted, an unreadable identity means location services are off
     * (the other documented cause), so the click path must go to the system location toggle
     * instead of repeating the same app-permission screen that would show nothing to fix.
     */
    @Test
    public void theIdentityUnavailableNotificationLinksToLocationSettingsWhenPermissionIsGrantedButLocationIsOff() {
        connectTo("Cafe-WLAN", KeepADBNetworkIdentity.REDACTED_BSSID);
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.ACCESS_FINE_LOCATION);
        android.location.LocationManager locationManager =
                (android.location.LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        shadowOf(locationManager).setLocationEnabled(false);

        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBIdentityRecheckDriver.blockAndConfirm(context);

        Notification notification = postedPrompt();
        Intent target = shadowOf(notification.contentIntent).getSavedIntent();
        assertEquals(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS, target.getAction());
    }

    /**
     * #628: measured for #626 (see {@code docs/archive/trusted-networks-measurements-2026-09.md},
     * "Addendum 3") --
     * on API 33, when both permission and location service are fine and the identity is still
     * unavailable, the actual cause is a Keep-Alive service that was started from the background
     * and never received a While-in-Use location grant for its foreground-service record. Neither
     * the app-permission page nor the location toggle fixes that -- only promoting the service
     * through a foreground start does ({@link KeepADBService#sync} on resume). {@link
     * SettingsActivity} does not call it and cannot re-promote the service.
     *
     * <p>#767 (phase 2 of #759): the target is now the permissions step of the setup assistant, at
     * the background-detection row. The step calls {@code sync()} on every resume, which {@link
     * OnboardingActivityPermissionsTest} pins by opening exactly this intent.
     */
    @Test
    public void theIdentityUnavailableNotificationOpensThePermissionsStepWhenPermissionAndLocationAreBothFine() {
        connectTo("Cafe-WLAN", KeepADBNetworkIdentity.REDACTED_BSSID);
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.ACCESS_FINE_LOCATION);
        android.location.LocationManager locationManager =
                (android.location.LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        shadowOf(locationManager).setLocationEnabled(true);

        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBIdentityRecheckDriver.blockAndConfirm(context);

        Notification notification = postedPrompt();
        Intent target = shadowOf(notification.contentIntent).getSavedIntent();
        assertEquals("The fix path must open the assistant, whose permissions step promotes the "
                        + "service back to foreground via sync() -- SettingsActivity does not "
                        + "call sync() and cannot re-promote the service",
                OnboardingActivity.class.getName(), target.getComponent().getClassName());
        assertEquals(KeepADBOnboarding.Step.PERMISSIONS.id,
                target.getStringExtra(OnboardingActivity.EXTRA_STEP));
        assertEquals(OnboardingPermissionsStep.ITEM_BACKGROUND_LOCATION,
                target.getStringExtra(OnboardingActivity.EXTRA_FOCUS_ITEM));
    }

    @Test
    public void raisingAndThrottlingThePromptNeverTrustsAnything() {
        // #492: allowlist mode is now an opt-in, so the "is this network trusted" assertion below
        // needs it stated -- otherwise MODE_ALL_WIFI trusts unconditionally and the assertion
        // would pass for the wrong reason.
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        connectTo("Cafe-WLAN", BSSID);
        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context);
        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context);
        KeepADBNetworkTrustPrompt.cancel(context);

        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertFalse(KeepADBTrustedNetwork.isCurrentNetworkTrusted(context));
    }

    // --- The action buttons -----------------------------------------------------------------

    @Test
    public void allowingAddsTheAccessPointToTheAllowlistAndEnablesWirelessDebugging() {
        // MODE_ALL_WIFI makes isAutoEnableStillPermitted's trust check pass under Robolectric,
        // whose WifiManager identity the allowlist branch cannot be driven through; the point of
        // this test is the handler's own behavior once the guard says yes.
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        KeepADBBlockedNetworkHistory.record(context, identity("Cafe-WLAN", BSSID), 1L);

        assertTrue(KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));

        List<KeepADBTrustedNetwork.Entry> entries = KeepADBTrustedNetwork.getEntries(context);
        assertEquals(1, entries.size());
        assertEquals(BSSID, entries.get(0).bssid);
        assertEquals("Cafe-WLAN", entries.get(0).label);
        assertTrue("Wireless Debugging must be on after an explicit allow",
                KeepADB.isEnabled(context));
        // The access point is answered, so it leaves the "recently blocked" list.
        assertTrue(KeepADBBlockedNetworkHistory.getEntries(context).isEmpty());
        assertNull("The answered prompt must go away", postedPrompt());
    }

    /** #670: an explicit allow must not wait for the automatic-retry backoff to expire. */
    @Test
    public void allowingEnablesImmediatelyEvenWhileTheAutomaticRecoveryBackoffIsActive() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        // A stale readback after an automatic enable engages the #496 backoff.
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(100_000);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADB.setGatewayForTesting(new KeepADBStuckOffSettingsGateway());
        KeepADB.setEnabled(context, true, "keep_alive_check");
        assertTrue(KeepADB.isAutomaticEnableBackoffBlocked());
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));

        assertTrue(KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));

        assertTrue(KeepADB.isEnabled(context));
        assertFalse("the manual confirmation must reopen the automatic path",
                KeepADB.isAutomaticEnableBackoffBlocked());
    }

    /**
     * #1256: right after an off, the allow's enable waits out the re-enable delay. A roam to an
     * untrusted access point in that window must stop the write and grant no exemption there.
     */
    @Test
    public void aRoamDuringTheDelayedEnableAfterAllowingStopsTheWrite() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBPreferences.setUntrustedShutdownEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        connectTo("Cafe-WLAN", BSSID);
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(100_000);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(true);
        KeepADB.setGatewayForTesting(gateway);
        assertTrue(KeepADB.setEnabled(context, false, "app").isSuccess());

        KeepADBReceiver.trustBssidAndAttemptConnect(context, BSSID, "Cafe-WLAN");
        assertEquals("the enable must wait for the re-enable delay",
                java.util.Arrays.asList(false), gateway.writes);
        connectTo("Other-WLAN", OTHER_BSSID);
        KeepADB.noteNetworkChanged();
        scheduler.advanceBy(KeepADB.TOGGLE_COOLDOWN_MS);

        assertEquals(java.util.Arrays.asList(false), gateway.writes);
        assertNull("no manual exemption for the access point the user never saw",
                KeepADBPreferences.getUntrustedShutdownManualBssid(context));
        assertEquals("the trust decision for the confirmed access point stays",
                1, KeepADBTrustedNetwork.getEntries(context).size());
    }

    /** #670: ignoring the backoff must not weaken the other guard conditions. */
    @Test
    public void allowingDuringTheBackoffStillDoesNotEnableWhenWifiIsGone() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(100_000);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADB.setGatewayForTesting(new KeepADBStuckOffSettingsGateway());
        KeepADB.setEnabled(context, true, "keep_alive_check");
        assertTrue(KeepADB.isAutomaticEnableBackoffBlocked());
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);

        assertFalse(KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));

        assertFalse(KeepADB.isEnabled(context));
    }

    /**
     * A notification can be tapped arbitrarily late. Allowing the access point the user actually
     * saw must never turn Wireless Debugging on wherever the device happens to be by then.
     */
    @Test
    public void allowingStillAllowlistsButDoesNotEnableWhenTheGuardNoLongerPermitsIt() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));

        assertFalse(KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));

        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
        assertFalse(KeepADB.isEnabled(context));
    }

    @Test
    public void allowingRefusesAPlaceholderBssidInsteadOfAllowlistingAFailOpenWildcard() {
        for (String bssid : new String[] {null, "", "   ",
                KeepADBNetworkIdentity.REDACTED_BSSID, KeepADBNetworkIdentity.UNSET_BSSID}) {
            assertFalse(KeepADBReceiver.handleTrustNetworkAction(context, bssid, "Cafe-WLAN"));
            assertTrue("Must not allowlist placeholder BSSID: " + bssid,
                    KeepADBTrustedNetwork.getEntries(context).isEmpty());
        }
    }

    /**
     * #470: the main screen's per-access-point trust button calls {@link
     * KeepADBReceiver#trustBssidAndAttemptConnect} directly, not {@link
     * KeepADBReceiver#handleTrustNetworkAction} -- so this pins that entry point separately:
     * trusting a network from anywhere in the app must make an already-showing prompt disappear,
     * not only a tap on the notification's own "allow" action.
     */
    @Test
    public void trustingANetworkAnywhereInTheAppDismissesAnAlreadyPostedPrompt() {
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        assertNotNull(postedPrompt());

        KeepADBReceiver.trustBssidAndAttemptConnect(context, BSSID, "Cafe-WLAN");

        assertNull("Trusting a network anywhere in the app must dismiss the prompt", postedPrompt());
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
    }

    /**
     * #766 (N1): the "block" action of the prompt really blocks the access point it names. It used
     * to only close the notification while its label promised a block. The block is exactly that
     * access point: not its Wi-Fi name, not another access point; nothing is trusted, and the
     * answered question is gone (prompt, "recently prevented" entry).
     */
    @Test
    public void theBlockActionBlocksTheNamedAccessPointAndNothingElse() {
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        connectTo("Cafe-WLAN", BSSID);
        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context);
        Notification notification = postedPrompt();
        assertNotNull(notification);
        assertFalse("Control: before the action nothing is blocked",
                KeepADBNetworkBlocklist.isBssidBlocked(context, BSSID));

        new KeepADBReceiver().onReceive(context, actionIntent(notification, 1));

        assertTrue("Block must really block the access point",
                KeepADBNetworkBlocklist.isBssidBlocked(context, BSSID));
        assertFalse("... but not the Wi-Fi name", KeepADBNetworkBlocklist.isSsidBlocked(context, "Cafe-WLAN"));
        assertFalse("... and not another access point",
                KeepADBNetworkBlocklist.isBssidBlocked(context, OTHER_BSSID));
        assertEquals(KeepADBTrustedNetwork.Decision.BLOCKED_ACCESS_POINT,
                KeepADBTrustedNetwork.evaluate(context, identity("\"Cafe-WLAN\"", BSSID)));
        assertNull("The answered prompt goes away", postedPrompt());
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertFalse(KeepADB.isEnabled(context));
        assertTrue("A blocked network is not listed as recently prevented",
                KeepADBBlockedNetworkHistory.getEntries(context).isEmpty());
        // ... and it is not asked about again, not even after the repeat interval.
        assertFalse(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        assertNull(postedPrompt());
        assertTrue(diagnosticsExport(), diagnosticsExport()
                .contains("source=network_block outcome=blocked detail=access_point"));
    }

    /** The receiver routes the three actions and ignores everything else. */
    @Test
    public void theReceiverRoutesItsActionsAndIgnoresEverythingElse() {
        KeepADBReceiver receiver = new KeepADBReceiver();
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));

        receiver.onReceive(context, new Intent("com.example.UNKNOWN"));
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertTrue(KeepADBNetworkBlocklist.isEmpty(context));

        receiver.onReceive(context, new Intent(KeepADBReceiver.ACTION_TRUST_NETWORK)
                .putExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID, BSSID)
                .putExtra(KeepADBNetworkTrustPrompt.EXTRA_LABEL, "Cafe-WLAN"));
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
        assertTrue("Trusting must not block anything", KeepADBNetworkBlocklist.isEmpty(context));

        receiver.onReceive(context, new Intent(KeepADBReceiver.ACTION_BLOCK_NETWORK)
                .putExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID, OTHER_BSSID));
        assertTrue(KeepADBNetworkBlocklist.isBssidBlocked(context, OTHER_BSSID));
        assertFalse("Blocking one access point leaves the trusted one alone",
                KeepADBNetworkBlocklist.isBssidBlocked(context, BSSID));
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
    }

    /** A block action without a usable BSSID (placeholder or none) blocks nothing. */
    @Test
    public void theBlockActionRefusesAPlaceholderBssid() {
        for (String bssid : new String[] {null, "", "   ",
                KeepADBNetworkIdentity.REDACTED_BSSID, KeepADBNetworkIdentity.UNSET_BSSID}) {
            assertFalse("Must not block: " + bssid, KeepADBReceiver.handleBlockNetworkAction(context, bssid));
        }
        assertTrue("A placeholder block would match every unreadable network",
                KeepADBNetworkBlocklist.isEmpty(context));
    }

    /**
     * #766: swiping the notification away decides nothing. There is no delete intent, so no code
     * runs on a swipe; the state afterwards equals the state before, and the same access point is
     * asked again only once the repeat interval (24 hours) has passed -- not earlier.
     */
    @Test
    public void swipingThePromptAwayChangesNoStateAndTheQuestionReturnsAfter24Hours() {
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        Notification notification = postedPrompt();
        assertNull("A swipe must not run any code of ours", notification.deleteIntent);
        java.util.Map<String, ?> before = prefs().getAll();

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.cancel(KeepADBNetworkTrustPrompt.NOTIFICATION_ID);

        assertNull(postedPrompt());
        assertEquals("Swiping away changes no stored state", before, prefs().getAll());
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertTrue(KeepADBNetworkBlocklist.isEmpty(context));
        assertEquals(1, KeepADBBlockedNetworkHistory.getEntries(context).size());
        assertEquals(24L * 60L * 60L * 1000L, KeepADBNetworkTrustPrompt.PROMPT_REPEAT_INTERVAL_MS);
        long now = System.currentTimeMillis();
        long hour = 60L * 60L * 1000L;
        assertFalse("Not asked again right away", KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        assertFalse("Not after 6 hours (the former interval)",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, BSSID, now + 6 * hour));
        assertFalse("Not after 23 hours",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, BSSID, now + 23 * hour));
        assertTrue("Asked again after 24 hours",
                KeepADBNetworkTrustPrompt.shouldPrompt(context, BSSID, now + 24 * hour + 1000L));
    }

    // --- #578: locked-screen authentication -------------------------------------------------

    /**
     * #578: trusting a network can re-enable Wireless Debugging, so the allow action must ask the
     * platform to reauthenticate the user before its PendingIntent fires when the notification is
     * reached from a locked screen. The block action stays ungated -- blocking is the safe
     * direction (it only takes automatic actions away, and the lock-screen version carries no
     * actions anyway).
     */
    @Test
    public void theAllowActionRequiresAuthenticationButTheBlockActionDoesNot() {
        // #598: the allow action only exists with connection details on.
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        Notification notification = postedPrompt();
        assertTrue("Allow must require authentication (API 31+)",
                notification.actions[0].isAuthenticationRequired());
        assertFalse("Block must stay ungated -- blocking never trusts anything",
                notification.actions[1].isAuthenticationRequired());
    }

    /**
     * #578: the lock screen must not leak which access point is asking to be trusted. The default
     * visibility is already VISIBILITY_PRIVATE (unchanged here), but a publicVersion is required so
     * a device configured to show private notification content on the lock screen (as the s20
     * tested against #578 was) does not also show the label and BSSID there.
     */
    @Test
    public void thePublicVersionNamesNeitherTheLabelNorTheBssid() {
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        Notification notification = postedPrompt();
        assertNotNull("A publicVersion must be set for the lock screen", notification.publicVersion);
        String publicText = notification.publicVersion.extras.getString(Notification.EXTRA_TEXT);
        assertFalse("publicVersion must not name the SSID: " + publicText,
                publicText != null && publicText.contains("Cafe-WLAN"));
        assertFalse("publicVersion must not name the BSSID: " + publicText,
                publicText != null && publicText.contains(BSSID.toUpperCase(java.util.Locale.ROOT)));
    }

    /**
     * #592/#598: with the opt-in off (the default), neither the private prompt nor its
     * publicVersion may name the network or the BSSID anywhere visible -- Android shows the private
     * copy on the lock screen when sensitive content is allowed there. #598/#766 (F3 of #758):
     * and since the user cannot see which network it is, there is no action button at all -- not
     * allow, and no block either; the text points to the decision dialog instead.
     */
    @Test
    public void withNotificationPrivacyOnThePromptNamesNeitherTheNetworkNorTheBssidAndHasNoActionButton() {
        KeepADBPreferences.setNotificationPrivacyEnabled(context, true);
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        Notification notification = postedPrompt();
        assertNotNull(notification);
        KeepADBNotificationTextScan.assertMentionsNone(notification, "Cafe-WLAN", BSSID,
                BSSID.toUpperCase(java.util.Locale.ROOT));
        String confirmText = context.getString(R.string.network_prompt_confirm_in_app_text);
        assertEquals(confirmText,
                notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
        assertEquals(confirmText,
                notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
        assertTrue("No action may touch a network the user cannot see",
                notification.actions == null || notification.actions.length == 0);
    }

    /**
     * #598/#766: the details-off tap opens the decision dialog for exactly the access point the
     * prompt was raised for. The intent has its own component, action and request code so it can
     * never be matched -- and have its extras overwritten by FLAG_UPDATE_CURRENT -- by a plain
     * SettingsActivity PendingIntent posted with request code 0.
     */
    @Test
    public void withNotificationPrivacyOnTheContentIntentOpensTheDecisionForThePromptedBssid() {
        KeepADBPreferences.setNotificationPrivacyEnabled(context, true);
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        Intent content = shadowOf(postedPrompt().contentIntent).getSavedIntent();
        assertEquals(NetworkDecisionActivity.class.getName(), content.getComponent().getClassName());
        assertEquals(KeepADBNetworkTrustPrompt.ACTION_DECIDE, content.getAction());
        assertEquals(BSSID, content.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID));
        assertFalse("The label must come from the app's own record, not from the intent",
                content.hasExtra(KeepADBNetworkTrustPrompt.EXTRA_LABEL));
        assertFalse(content.filterEquals(new Intent(context, SettingsActivity.class)));
        assertTrue("Tapping the prompt must not trust anything by itself",
                KeepADBTrustedNetwork.getEntries(context).isEmpty());
    }

    /**
     * #598/#766: the decision only ever offers an access point the app itself recorded as
     * prevented, and names it with the recorded label; anything else resolves to "expired", and an
     * access point answered in the meantime to "already decided".
     */
    @Test
    public void theDecisionOnlyResolvesBssidsTheAppItselfRecordedAndNotYetAnswered() {
        KeepADBBlockedNetworkHistory.record(context, identity("\"Cafe-WLAN\"", BSSID), 1L);

        KeepADBNetworkDecision.Resolution pending =
                KeepADBNetworkDecision.resolve(context, " AA:BB:CC:DD:EE:01 ");
        assertEquals(KeepADBNetworkDecision.Status.PENDING, pending.status);
        assertEquals(BSSID, pending.pending.bssid);
        assertEquals("Cafe-WLAN", pending.pending.ssid);

        for (String bssid : new String[] {null, "", "   ", OTHER_BSSID,
                KeepADBNetworkIdentity.REDACTED_BSSID, KeepADBNetworkIdentity.UNSET_BSSID}) {
            KeepADBNetworkDecision.Resolution resolution = KeepADBNetworkDecision.resolve(context, bssid);
            assertEquals("Must not resolve: " + bssid,
                    KeepADBNetworkDecision.Status.EXPIRED, resolution.status);
            assertNull(resolution.pending);
        }

        // Once trusted (from anywhere), the question is answered and no longer pending.
        KeepADBReceiver.trustBssidAndAttemptConnect(context, BSSID, "Cafe-WLAN");
        assertEquals(KeepADBNetworkDecision.Status.ALREADY_DECIDED,
                KeepADBNetworkDecision.resolve(context, BSSID).status);
    }

    /** #592: the re-post after a rejected locked tap honors the opt-in as well. */
    @Test
    public void withNotificationPrivacyOnTheLockedReshowNamesNeitherTheNetworkNorTheBssid() {
        KeepADBPreferences.setNotificationPrivacyEnabled(context, true);
        lockDevice();

        assertFalse(KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));

        Notification reshown = postedPrompt();
        assertNotNull(reshown);
        KeepADBNotificationTextScan.assertMentionsNone(reshown, "Cafe-WLAN", BSSID,
                BSSID.toUpperCase(java.util.Locale.ROOT));
    }

    @Test
    public void withNotificationPrivacyOffThePromptNamesNetworkAndBssidInTextAndBigText() {
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));

        Notification notification = postedPrompt();
        String bigText = String.valueOf(notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        assertTrue(bigText, bigText.contains("Cafe-WLAN")
                && bigText.contains(BSSID.toUpperCase(java.util.Locale.ROOT)));
        KeepADBNotificationTextScan.assertMentionsNone(notification.publicVersion, "Cafe-WLAN", BSSID,
                BSSID.toUpperCase(java.util.Locale.ROOT));
    }

    /**
     * #578: defense in depth for the receiver, independent of API level and of whatever a given
     * OEM lock screen does with setAuthenticationRequired. If ACTION_TRUST_NETWORK still reaches
     * the receiver while KeyguardManager reports the device as locked, nothing may be trusted and
     * Wireless Debugging must not be turned on.
     */
    @Test
    public void handleTrustNetworkActionRefusesToTrustWhileTheDeviceIsLocked() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        lockDevice();

        assertFalse(KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));

        assertTrue("A locked device must never allowlist the access point",
                KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertFalse(KeepADB.isEnabled(context));
        String export = KeepADBDiagnostics.export(context);
        assertTrue("A diagnostics event must record the block",
                export.contains("event=user_action source=network_trust_prompt outcome=blocked "
                        + "detail=device_locked"));
    }

    /**
     * #578: "does the state heal itself once unlocked?" -- there is no unlock listener; instead
     * the receiver re-posts the exact same prompt so the question stays open and answerable. This
     * pins that the notification (with both actions and the original BSSID) is showing again right
     * after the rejected attempt, not merely that nothing was trusted.
     */
    @Test
    public void aRejectedLockedAttemptLeavesThePromptAvailableToAnswerAfterUnlocking() {
        // MODE_ALL_WIFI + the wifi override make isAutoEnableStillPermitted's trust check pass
        // under Robolectric for the post-unlock retry below; see
        // allowingAddsTheAccessPointToTheAllowlistAndEnablesWirelessDebugging for the same setup.
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        // #598: the re-offered allow action only exists with connection details on.
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        connectTo("Cafe-WLAN", BSSID);
        assertTrue(KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context));
        lockDevice();
        // Model a lock screen that dismissed the notification on the action tap: only the
        // receiver's own re-post can bring the prompt back, so this pins reshow() itself rather
        // than the original notification merely never having been removed.
        KeepADBNetworkTrustPrompt.cancel(context);
        assertNull(postedPrompt());

        assertFalse(KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));
        Notification stillLocked = postedPrompt();
        assertNotNull("The prompt must remain/be re-offered while still locked", stillLocked);
        assertEquals(2, stillLocked.actions.length);
        assertEquals(BSSID,
                actionIntent(stillLocked, 0).getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID));

        unlockDevice();
        assertTrue("Once unlocked, the same tap must succeed",
                KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
    }

    /**
     * Counter-test to the two above: an unlocked device must trust exactly as before -- the gate
     * must not become a "never trusts" regression.
     */
    @Test
    public void handleTrustNetworkActionStillTrustsNormallyWhenUnlocked() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        unlockDevice();

        assertTrue(KeepADBReceiver.handleTrustNetworkAction(context, BSSID, "Cafe-WLAN"));

        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
        assertTrue(KeepADB.isEnabled(context));
    }

    // --- helpers ----------------------------------------------------------------------------

    private static KeepADBNetworkIdentity identity(String ssid, String bssid) {
        return new KeepADBNetworkIdentity(ssid, bssid);
    }

    private void connectTo(String ssid, String bssid) {
        WifiManager wifiManager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID(ssid);
        shadowOf(info).setBSSID(bssid);
        shadowOf(wifiManager).setConnectionInfo(info);
    }

    private Notification postedPrompt() {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        ShadowNotificationManager shadow = shadowOf(manager);
        return shadow.getNotification(KeepADBNetworkTrustPrompt.NOTIFICATION_ID);
    }

    private Intent actionIntent(Notification notification, int index) {
        return shadowOf(notification.actions[index].actionIntent).getSavedIntent();
    }

    private void lockDevice() {
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        ShadowKeyguardManager shadow = shadowOf(keyguardManager);
        shadow.setIsDeviceLocked(true);
        shadow.setKeyguardLocked(true);
    }

    private void unlockDevice() {
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        ShadowKeyguardManager shadow = shadowOf(keyguardManager);
        shadow.setIsDeviceLocked(false);
        shadow.setKeyguardLocked(false);
    }

    private String diagnosticsExport() {
        return KeepADBDiagnostics.export(context);
    }

    private android.content.SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }
}
