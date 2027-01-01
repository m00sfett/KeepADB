package de.hohnepeople.keepadb;

/**
 * #957: what the home screen says about the main switch, split into a short state, at most one
 * reason line and at most one action. Pure mapping from the already-resolved app state to string
 * resources and an action kind: no {@code Context}, no platform reads, so every case is a plain
 * unit test ({@code KeepADBHomeStatusTest}). {@link MainActivity} resolves the inputs and renders
 * the result; the state logic itself ({@link KeepADB.State}, when Keep-Alive is blocked) is not
 * decided here.
 *
 * <p>The long sentences of the former single status text ({@code status_*},
 * {@code status_on_network_*}) are not shown inline any more; where one exists it is the
 * {@link Model#explanationRes details} behind a tap on the reason line.
 */
final class KeepADBHomeStatus {
    private KeepADBHomeStatus() {}

    /**
     * The one thing the user can do about the reason, as a button below it. The trust decision is
     * none of them: the warning about the current Wi-Fi has it (#1466).
     */
    enum Action {
        NONE(0),
        /** Network not readable: where the "Keep-Alive paused" warning leads. */
        FIX(R.string.home_warning_action_fix),
        /** Dialog of Android not confirmed: the switch's own path. */
        RETRY(R.string.home_action_retry),
        /** Manual enable while Keep-Alive has not run yet (#1351). */
        TURN_ON(R.string.plugin_request_wifi_adb_on),
        /** Permission missing: the full setup assistant (#1345). */
        SETUP_ASSISTANT(R.string.settings_onboarding_title),
        /**
         * #1027: on Wi-Fi, but Android does not announce the port: a manual off and on
         * ({@link KeepADBRestart}) makes adbd announce it again.
         */
        RESTART(R.string.home_action_restart_wifi_adb);

        /** The button label, or 0 for {@link #NONE}. */
        final int labelRes;

        Action(int labelRes) {
            this.labelRes = labelRes;
        }
    }

    /**
     * How the current Wi-Fi stands where it matters: while Keep-Alive is paused or stays off
     * because of it. {@link #NONE} everywhere else.
     */
    enum Network {
        NONE,
        /** Not decided yet (not trusted). */
        UNDECIDED,
        /** Blocked by the user. */
        BLOCKED
    }

    /** #1443: how the state line is colored; it only repeats what the text says. */
    enum Tone {
        NEUTRAL(R.color.ui_ink),
        /** On, with a verified address. */
        GOOD(R.color.ui_green),
        /** On while the protection is paused or the Wi-Fi is not trusted. */
        WARN(R.color.ui_warn);

        final int colorRes;

        Tone(int colorRes) {
            this.colorRes = colorRes;
        }
    }

    /** What is shown. A resource of 0 means "nothing to show" for that part. */
    static final class Model {
        final int stateRes;
        final int reasonRes;
        /** The long sentence behind the reason line, or 0 when the reason needs none. */
        final int explanationRes;
        final Action action;
        final Tone tone;

        Model(int stateRes, int reasonRes, int explanationRes, Action action) {
            this(stateRes, reasonRes, explanationRes, action, Tone.NEUTRAL);
        }

        Model(int stateRes, int reasonRes, int explanationRes, Action action, Tone tone) {
            this.stateRes = stateRes;
            this.reasonRes = reasonRes;
            this.explanationRes = explanationRes;
            this.action = action;
            this.tone = tone;
        }

        boolean hasReason() {
            return reasonRes != 0;
        }

        boolean hasExplanation() {
            return explanationRes != 0;
        }
    }

    /**
     * @param appState the state of {@link KeepADB#getState}
     * @param togglePending a scheduled but not yet written toggle (#318)
     * @param waiting why {@link KeepADB.State#OFF_KEEP_ALIVE_WAITING} applies; only read in that
     *        state (may be null otherwise)
     * @param network the current Wi-Fi where it is the reason: for
     *        {@link KeepAliveWaitingDetail#BLOCKED_UNTRUSTED_NETWORK} and, while it is
     *        on, when Keep-Alive would not switch it back on at this Wi-Fi (#949); otherwise
     *        {@link Network#NONE}
     */
    static Model of(KeepADB.State appState, boolean togglePending,
                    KeepAliveWaitingDetail waiting, Network network) {
        return of(appState, togglePending, waiting, network, false);
    }

    /**
     * @param wifiConnected separates a missing network from an unannounced endpoint (#1027)
     *        or a pending Keep-Alive check on a connected network (#1351)
     */
    static Model of(KeepADB.State appState, boolean togglePending,
                    KeepAliveWaitingDetail waiting, Network network,
                    boolean wifiConnected) {
        return of(appState, togglePending, waiting, network, wifiConnected, false);
    }

    /**
     * @param systemRestartsWifiAdb whether Android itself keeps Wifi-ADB wanted across Wi-Fi loss
     *        and restarts the listener (Android 17, #1192); "on" then only means "wanted", so the
     *        no-Wi-Fi and no-endpoint lines explain what Android does instead
     */
    static Model of(KeepADB.State appState, boolean togglePending,
                    KeepAliveWaitingDetail waiting, Network network,
                    boolean wifiConnected, boolean systemRestartsWifiAdb) {
        return of(appState, togglePending, waiting, network, wifiConnected, systemRestartsWifiAdb,
                null);
    }

    /**
     * @param ended what switched Wifi-ADB off last if it was not the user (#1446), or null; only
     *        shown while it is plainly off, so a current Keep-Alive block always wins
     */
    static Model of(KeepADB.State appState, boolean togglePending,
                    KeepAliveWaitingDetail waiting, Network network,
                    boolean wifiConnected, boolean systemRestartsWifiAdb,
                    KeepADBSessionEnd.Reason ended) {
        return of(appState, togglePending, waiting, network, wifiConnected, systemRestartsWifiAdb,
                ended, false, false);
    }

    /**
     * @param force whether the Force mode is on (#1443)
     * @param networkWarning whether the screen shows the warning about this Wi-Fi (#1466), which
     *        also has the decision: the reason is not repeated while on
     */
    static Model of(KeepADB.State appState, boolean togglePending,
                    KeepAliveWaitingDetail waiting, Network network,
                    boolean wifiConnected, boolean systemRestartsWifiAdb,
                    KeepADBSessionEnd.Reason ended, boolean force, boolean networkWarning) {
        if (appState == KeepADB.State.PERMISSION_MISSING) {
            return new Model(R.string.home_state_setup, R.string.home_reason_permission, 0,
                    Action.SETUP_ASSISTANT);
        }
        if (togglePending) {
            return new Model(R.string.status_pending, 0, 0, Action.NONE);
        }
        if (appState == KeepADB.State.OFF) {
            return new Model(R.string.home_state_off, ended == null ? 0 : ended.textRes, 0,
                    Action.NONE);
        }
        if (appState == KeepADB.State.OFF_KEEP_ALIVE_WAITING) {
            return waitingModel(waiting, network, wifiConnected);
        }
        // ON, with Wi-Fi or without.
        boolean connected = appState != KeepADB.State.ENABLED_DISCONNECTED;
        int on = force ? R.string.home_state_on_force : R.string.home_state_on;
        Tone tone = force || networkWarning || network != Network.NONE ? Tone.WARN
                : connected ? Tone.GOOD : Tone.NEUTRAL;
        if (network == Network.BLOCKED && !networkWarning) {
            return new Model(on, R.string.home_reason_stays_off_blocked,
                    R.string.status_on_network_blocked, Action.NONE, tone);
        }
        if (network == Network.UNDECIDED && !networkWarning) {
            return new Model(on, R.string.home_reason_stays_off_untrusted,
                    R.string.status_on_network_untrusted, Action.NONE, tone);
        }
        if (!connected && wifiConnected) {
            // #1027: Wi-Fi is up but discovery found no endpoint. Saying "no Wi-Fi" was wrong;
            // the restart is the one thing that brings the announcement back.
            return new Model(on, R.string.home_reason_no_endpoint,
                    systemRestartsWifiAdb ? R.string.status_on_no_endpoint_system
                            : R.string.status_on_no_endpoint, Action.RESTART, tone);
        }
        if (connected) return new Model(on, 0, 0, Action.NONE, tone);
        return new Model(on, R.string.home_reason_no_wifi,
                systemRestartsWifiAdb ? R.string.status_on_no_wifi_system : 0, Action.NONE, tone);
    }

    private static Model waitingModel(KeepAliveWaitingDetail waiting, Network network,
            boolean wifiConnected) {
        if (waiting == KeepAliveWaitingDetail.BLOCKED_UNTRUSTED_NETWORK) {
            // #790: a network the user blocked is not "not trusted yet": say so.
            return network == Network.BLOCKED
                    ? new Model(R.string.home_state_blocked, R.string.home_reason_blocked,
                            R.string.status_off_keep_alive_blocked_by_user, Action.NONE)
                    : new Model(R.string.home_state_blocked, R.string.home_reason_untrusted,
                            R.string.status_off_keep_alive_blocked_untrusted, Action.NONE);
        }
        if (waiting == KeepAliveWaitingDetail.BLOCKED_OPEN_NETWORK) {
            // #997: neither trust nor a block can change this; only another Wi-Fi or Force mode.
            return new Model(R.string.home_state_blocked, R.string.home_reason_open_network,
                    R.string.status_off_keep_alive_blocked_open_network, Action.NONE);
        }
        if (waiting == KeepAliveWaitingDetail.BLOCKED_IDENTITY_UNAVAILABLE) {
            return new Model(R.string.home_state_blocked, R.string.home_reason_identity,
                    R.string.status_off_keep_alive_blocked_identity_unavailable, Action.FIX);
        }
        if (waiting == KeepAliveWaitingDetail.BLOCKED_RECOVERY_BACKOFF) {
            // #496: an automatic enable's write was accepted but its readback never flipped on,
            // most commonly because Android's own dialog was never confirmed. Automatic retries
            // are paused; the switch itself is the sanctioned manual retry (KeepADB#setEnabled).
            // #1443: that is a past failure, no current block, so the state stays "off".
            return new Model(R.string.home_state_off, R.string.home_reason_backoff,
                    R.string.status_off_keep_alive_blocked_recovery_backoff, Action.RETRY);
        }
        // The resolver also returns WIFI_DISCONNECTED while a trusted Wi-Fi awaits a check.
        // Leave the service alone: refreshing the permission must never enable Wifi-ADB.
        if (wifiConnected) {
            return new Model(R.string.home_state_off, R.string.notification_text_disabled_keepalive_waiting,
                    0, Action.TURN_ON);
        }
        return new Model(R.string.home_state_off, R.string.home_reason_waiting,
                R.string.status_off_keep_alive_waiting, Action.NONE);
    }
}
