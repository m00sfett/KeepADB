package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import de.hohnepeople.keepadb.KeepADBHomeStatus.Action;
import de.hohnepeople.keepadb.KeepADBHomeStatus.Model;
import de.hohnepeople.keepadb.KeepADBHomeStatus.Network;
import de.hohnepeople.keepadb.KeepADBHomeStatus.Tone;
import org.junit.Test;

/**
 * #957: every row of the table of the issue, as the pure mapping from the resolved app state to
 * the state line, the reason line, the long explanation behind it and the action button.
 */
public class KeepADBHomeStatusTest {

    private static Model of(KeepADB.State state) {
        return KeepADBHomeStatus.of(state, false, null, Network.NONE);
    }

    private static void assertModel(Model model, int state, int reason, int explanation, Action action) {
        assertEquals("state", state, model.stateRes);
        assertEquals("reason", reason, model.reasonRes);
        assertEquals("explanation", explanation, model.explanationRes);
        assertEquals("action", action, model.action);
    }

    @Test
    public void permissionMissingIsSetupMissingWithTheAssistant() {
        assertModel(of(KeepADB.State.PERMISSION_MISSING), R.string.home_state_setup,
                R.string.home_reason_permission, 0, Action.SETUP_ASSISTANT);
    }

    @Test
    public void aMissingPermissionWinsOverAPendingToggle() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.PERMISSION_MISSING, true, null, Network.NONE),
                R.string.home_state_setup, R.string.home_reason_permission, 0, Action.SETUP_ASSISTANT);
    }

    @Test
    public void aPendingToggleIsSwitchingWithoutReasonOrAction() {
        for (KeepADB.State state : new KeepADB.State[] {KeepADB.State.OFF,
                KeepADB.State.OFF_KEEP_ALIVE_WAITING, KeepADB.State.ENABLED_CONNECTED,
                KeepADB.State.ENABLED_DISCONNECTED}) {
            assertModel(KeepADBHomeStatus.of(state, true, KeepAliveWaitingDetail.BLOCKED_UNTRUSTED_NETWORK,
                            Network.UNDECIDED),
                    R.string.status_pending, 0, 0, Action.NONE);
        }
    }

    @Test
    public void offIsOffWithoutReason() {
        assertModel(of(KeepADB.State.OFF), R.string.home_state_off, 0, 0, Action.NONE);
    }

    @Test
    public void keepAliveWaitingForWifiHasAReasonAndNoAction() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false,
                        KeepAliveWaitingDetail.WIFI_DISCONNECTED, Network.NONE),
                R.string.home_state_off, R.string.home_reason_waiting,
                R.string.status_off_keep_alive_waiting, Action.NONE);
    }

    @Test
    public void keepAliveWaitingWithoutADetailFallsBackToWaiting() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false, null, Network.NONE),
                R.string.home_state_off, R.string.home_reason_waiting,
                R.string.status_off_keep_alive_waiting, Action.NONE);
    }

    @Test
    public void anUndecidedWifiBlocksTheStart() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false,
                        KeepAliveWaitingDetail.BLOCKED_UNTRUSTED_NETWORK, Network.UNDECIDED),
                R.string.home_state_blocked, R.string.home_reason_untrusted,
                R.string.status_off_keep_alive_blocked_untrusted, Action.NONE);
    }

    @Test
    public void aBlockedWifiBlocksTheStart() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false,
                        KeepAliveWaitingDetail.BLOCKED_UNTRUSTED_NETWORK, Network.BLOCKED),
                R.string.home_state_blocked, R.string.home_reason_blocked,
                R.string.status_off_keep_alive_blocked_by_user, Action.NONE);
    }

    @Test
    public void pausedBecauseTheNetworkIsUnreadableOffersFix() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false,
                        KeepAliveWaitingDetail.BLOCKED_IDENTITY_UNAVAILABLE, Network.NONE),
                R.string.home_state_blocked, R.string.home_reason_identity,
                R.string.status_off_keep_alive_blocked_identity_unavailable, Action.FIX);
    }

    /** #997: an open Wi-Fi or a captive portal; nothing on Home can lift it, so no button. */
    @Test
    public void pausedBecauseTheWifiIsOpenOffersNoAction() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false,
                        KeepAliveWaitingDetail.BLOCKED_OPEN_NETWORK, Network.NONE),
                R.string.home_state_blocked, R.string.home_reason_open_network,
                R.string.status_off_keep_alive_blocked_open_network, Action.NONE);
    }

    @Test
    public void pausedBecauseAndroidsDialogWasNotConfirmedOffersRetry() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false,
                        KeepAliveWaitingDetail.BLOCKED_RECOVERY_BACKOFF, Network.NONE),
                R.string.home_state_off, R.string.home_reason_backoff,
                R.string.status_off_keep_alive_blocked_recovery_backoff, Action.RETRY);
    }

    @Test
    public void onWithoutWifiNamesTheMissingConnection() {
        assertModel(of(KeepADB.State.ENABLED_DISCONNECTED), R.string.home_state_on,
                R.string.home_reason_no_wifi, 0, Action.NONE);
    }

    @Test
    public void onWithWifiButNoEndpointOffersTheRestart() {
        // #1027: Wi-Fi is up, Android just does not announce the port.
        assertModel(KeepADBHomeStatus.of(KeepADB.State.ENABLED_DISCONNECTED, false, null,
                        Network.NONE, true),
                R.string.home_state_on, R.string.home_reason_no_endpoint,
                R.string.status_on_no_endpoint, Action.RESTART);
        assertEquals(R.string.home_action_restart_wifi_adb, Action.RESTART.labelRes);
    }

    @Test
    public void androidSeventeenExplainsWhatTheSystemDoesInstead() {
        // #1192: on Android 17 "on" only means "wanted"; the lines say what Android does.
        assertModel(KeepADBHomeStatus.of(KeepADB.State.ENABLED_DISCONNECTED, false, null,
                        Network.NONE, false, true),
                R.string.home_state_on, R.string.home_reason_no_wifi,
                R.string.status_on_no_wifi_system, Action.NONE);
        assertModel(KeepADBHomeStatus.of(KeepADB.State.ENABLED_DISCONNECTED, false, null,
                        Network.NONE, true, true),
                R.string.home_state_on, R.string.home_reason_no_endpoint,
                R.string.status_on_no_endpoint_system, Action.RESTART);
        assertModel(KeepADBHomeStatus.of(KeepADB.State.ENABLED_CONNECTED, false, null,
                Network.NONE, true, true), R.string.home_state_on, 0, 0, Action.NONE);
    }

    @Test
    public void wifiOnlyMattersWhileTheEndpointIsMissing() {
        assertModel(KeepADBHomeStatus.of(KeepADB.State.ENABLED_CONNECTED, false, null,
                Network.NONE, true), R.string.home_state_on, 0, 0, Action.NONE);
        assertModel(KeepADBHomeStatus.of(KeepADB.State.ENABLED_DISCONNECTED, false, null,
                Network.NONE, false), R.string.home_state_on, R.string.home_reason_no_wifi, 0,
                Action.NONE);
    }

    @Test
    public void onAndConnectedIsJustOn() {
        assertModel(of(KeepADB.State.ENABLED_CONNECTED), R.string.home_state_on, 0, 0, Action.NONE);
    }

    @Test
    public void onAtAnUndecidedWifiSaysKeepAliveStaysOff() {
        for (KeepADB.State state : new KeepADB.State[] {KeepADB.State.ENABLED_CONNECTED,
                KeepADB.State.ENABLED_DISCONNECTED}) {
            assertModel(KeepADBHomeStatus.of(state, false, null, Network.UNDECIDED),
                    R.string.home_state_on, R.string.home_reason_stays_off_untrusted,
                    R.string.status_on_network_untrusted, Action.NONE);
        }
    }

    @Test
    public void onAtABlockedWifiSaysKeepAliveStaysOff() {
        for (KeepADB.State state : new KeepADB.State[] {KeepADB.State.ENABLED_CONNECTED,
                KeepADB.State.ENABLED_DISCONNECTED}) {
            assertModel(KeepADBHomeStatus.of(state, false, null, Network.BLOCKED),
                    R.string.home_state_on, R.string.home_reason_stays_off_blocked,
                    R.string.status_on_network_blocked, Action.NONE);
        }
    }

    @Test
    public void everyActionButHasALabelAndNoneHasNone() {
        for (Action action : Action.values()) {
            assertEquals(action == Action.NONE, action.labelRes == 0);
        }
    }

    @Test
    public void aReasonWithoutAnExplanationIsPlainText() {
        Model noWifi = of(KeepADB.State.ENABLED_DISCONNECTED);
        assertTrue(noWifi.hasReason());
        assertFalse(noWifi.hasExplanation());
        Model paused = KeepADBHomeStatus.of(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false,
                KeepAliveWaitingDetail.BLOCKED_RECOVERY_BACKOFF, Network.NONE);
        assertTrue(paused.hasReason() && paused.hasExplanation());
        assertFalse(of(KeepADB.State.OFF).hasReason());
    }

    private static Model ended(KeepADB.State state, boolean pending, KeepAliveWaitingDetail waiting,
            Network network, KeepADBSessionEnd.Reason reason) {
        return KeepADBHomeStatus.of(state, pending, waiting, network, true, false, reason);
    }

    /** #1446: off names what switched it off when it was not the user. */
    @Test
    public void offNamesTheTimerTheAutomationOrTheNetworkProtection() {
        for (KeepADBSessionEnd.Reason reason : KeepADBSessionEnd.Reason.values()) {
            assertModel(ended(KeepADB.State.OFF, false, null, Network.NONE, reason),
                    R.string.home_state_off, reason.textRes, 0, Action.NONE);
        }
        assertModel(ended(KeepADB.State.OFF, false, null, Network.NONE, null),
                R.string.home_state_off, 0, 0, Action.NONE);
    }

    /** #1446: an old end never covers a current block, a pending toggle or a running session. */
    @Test
    public void anEndReasonNeverReplacesTheCurrentSituation() {
        KeepADBSessionEnd.Reason old = KeepADBSessionEnd.Reason.TIMER;
        assertModel(ended(KeepADB.State.OFF_KEEP_ALIVE_WAITING, false,
                        KeepAliveWaitingDetail.BLOCKED_UNTRUSTED_NETWORK, Network.BLOCKED, old),
                R.string.home_state_blocked, R.string.home_reason_blocked,
                R.string.status_off_keep_alive_blocked_by_user, Action.NONE);
        assertModel(ended(KeepADB.State.OFF, true, null, Network.NONE, old),
                R.string.status_pending, 0, 0, Action.NONE);
        assertModel(ended(KeepADB.State.PERMISSION_MISSING, false, null, Network.NONE, old),
                R.string.home_state_setup, R.string.home_reason_permission, 0, Action.SETUP_ASSISTANT);
        assertModel(ended(KeepADB.State.ENABLED_CONNECTED, false, null, Network.NONE, old),
                R.string.home_state_on, 0, 0, Action.NONE);
    }

    // ---- #1443: the tone, the Force mode and the warning about the current Wi-Fi ----

    private static Model home(KeepADB.State state, Network network, boolean wifi, boolean force,
            boolean networkWarning) {
        return KeepADBHomeStatus.of(state, false, null, network, wifi, false, null, force, networkWarning);
    }

    @Test
    public void onlyAVerifiedAddressWithoutAnyReservationIsGood() {
        assertEquals(Tone.GOOD, of(KeepADB.State.ENABLED_CONNECTED).tone);
        assertEquals(Tone.NEUTRAL, of(KeepADB.State.ENABLED_DISCONNECTED).tone);
        assertEquals(Tone.NEUTRAL, of(KeepADB.State.OFF).tone);
        assertEquals(Tone.NEUTRAL, of(KeepADB.State.PERMISSION_MISSING).tone);
        for (KeepADB.State state : new KeepADB.State[] {KeepADB.State.ENABLED_CONNECTED,
                KeepADB.State.ENABLED_DISCONNECTED}) {
            assertEquals(Tone.WARN, home(state, Network.NONE, true, true, false).tone);
            assertEquals(Tone.WARN, home(state, Network.NONE, true, false, true).tone);
            assertEquals(Tone.WARN, home(state, Network.UNDECIDED, true, false, false).tone);
        }
    }

    @Test
    public void forceNamesThePausedProtectionOnlyWhileOn() {
        assertEquals(R.string.home_state_on_force,
                home(KeepADB.State.ENABLED_CONNECTED, Network.NONE, true, true, false).stateRes);
        assertModel(home(KeepADB.State.ENABLED_DISCONNECTED, Network.NONE, false, true, false),
                R.string.home_state_on_force, R.string.home_reason_no_wifi, 0, Action.NONE);
        assertEquals(R.string.home_state_off,
                home(KeepADB.State.OFF, Network.NONE, true, true, false).stateRes);
    }

    /** The warning says it already; what is left is the reason only this line has. */
    @Test
    public void theNetworkWarningReplacesTheReasonWhileOn() {
        assertModel(home(KeepADB.State.ENABLED_CONNECTED, Network.BLOCKED, true, false, true),
                R.string.home_state_on, 0, 0, Action.NONE);
        assertModel(home(KeepADB.State.ENABLED_DISCONNECTED, Network.UNDECIDED, true, false, true),
                R.string.home_state_on, R.string.home_reason_no_endpoint,
                R.string.status_on_no_endpoint, Action.RESTART);
    }
}
