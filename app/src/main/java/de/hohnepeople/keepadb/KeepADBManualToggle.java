package de.hohnepeople.keepadb;

import android.content.Context;

/**
 * #1000: what a manual on/off of Wifi-ADB ends (the trust prompt's "Allow" ends no timer). {@link KeepADB#setEnabled} calls this for every
 * manual source before it takes its lock; the toggle facade itself stays ignorant of the force
 * mode (#245: manual controls are never gated, only followed).
 *
 * <ul>
 *   <li>A running Wifi-ADB timer ends on any manual on or off, except the timer's own start
 *       ({@link KeepADBTimer#onManualToggle}).</li>
 *   <li>A running force mode ends on a manual off ({@link KeepADBForceMode#endNow}): whoever
 *       switches off wants it off, so the dangerous mode must not take hold again at the next
 *       "on".</li>
 *   <li>Any manual on (the trust prompt's included) supersedes a timer's outstanding switch-off and
 *       its end notice, a posted one too ({@link KeepADBTimer#onManualOn}, #1008).</li>
 * </ul>
 * The self-pairing cleanup's switch-off is not the user's decision about Wifi-ADB and ends
 * nothing.
 */
final class KeepADBManualToggle {
    private KeepADBManualToggle() {}

    /**
     * After a manual or timer-expiry write went through; see {@link KeepADBTimer#onWriteApplied}.
     * Called under the {@link KeepADB} monitor: a preference write only, nothing else (#1011).
     *
     * <p>#1010: the self-pairing setup is not the user's decision about Wifi-ADB, so its "on"
     * settles no outstanding timer switch-off, exactly as {@link #onManualToggle} ends nothing for
     * it. An "off" the readback confirms still settles one: the obligation is a fact about Wifi-ADB
     * (it must be off), and it is.
     */
    static void onWriteApplied(Context appContext, String source, boolean on, boolean confirmedOff) {
        if (on && KeepADB.SOURCE_SELF_PAIRING.equals(source)) return;
        KeepADBTimer.onWriteApplied(appContext, source, on, confirmedOff);
    }

    /**
     * #1016: the debounced switch-on of a timer start failed (rejected or refused). Called by
     * {@link KeepADB} under its monitor; see {@link KeepADBTimer#onDelayedStartFailed}.
     */
    static void onTimerStartFailed(Context appContext, String result) {
        KeepADBTimer.onDelayedStartFailed(appContext, result);
    }

    /**
     * Whether a timer's switch-off is still owed. A pure preference read: {@link KeepADB} checks it
     * under its own monitor before it writes or records the timer's "off", so a manual "on" that
     * settled the obligation in between is never switched off again (review #1000).
     */
    static boolean isTimerOffOwed(Context appContext) {
        return KeepADBTimer.isShutdownPending(appContext);
    }

    static void onManualToggle(Context appContext, boolean on, String source) {
        if (appContext == null || KeepADB.SOURCE_SELF_PAIRING.equals(source)) return;
        // #1027: any newer decision voids an owed restart "on", in every process.
        KeepADBRestart.onManualDecision(appContext);
        // Review #1000 (maintainer decision): "Allow" on the trust prompt answers a question about
        // the network, not about the limit; a running timer keeps running.
        // #1068: a profile's "on" ends a running timer only once its write went through
        // (onManualOnApplied), so a rejected activation keeps the timer and its deadline.
        if (!KeepADB.SOURCE_NETWORK_TRUST_PROMPT.equals(source)
                && !(on && KeepADB.SOURCE_PROFILE.equals(source))) {
            KeepADBTimer.onManualToggle(appContext, on, source);
        }
        // #1008: after the timer branch, which may finish an expired timer and post its notice.
        if (on) KeepADBTimer.onManualOn(appContext);
        if (!on && !KeepADB.SOURCE_TIMER.equals(source)) {
            KeepADBForceMode.endNow(appContext, "manual_off");
        }
    }

    /**
     * Whether a manual "on" from {@code source} replaces a running timer. Review #1000 (maintainer
     * decision): "Allow" on the trust prompt answers a question about the network, not about the
     * limit; a running timer keeps running. {@link KeepADB#SOURCE_TIMER} is the timer's own start.
     */
    static boolean endsTimer(String source) {
        return !KeepADB.SOURCE_NETWORK_TRUST_PROMPT.equals(source)
                && !KeepADB.SOURCE_TIMER.equals(source)
                && !KeepADB.SOURCE_SELF_PAIRING.equals(source);
    }

    /**
     * #1176: side effects of a manual "on" once its write actually applied (outside {@link KeepADB}'s
     * monitor). Deferred until then so a failed permission/guard/write check never retires a
     * running timer or supersedes a self-pairing cleanup claim.
     *
     * @param timerDeferred #1457: the readback shows off, so the timer is left to {@link
     *     KeepADBTimer#retireAfterLateOn}; decided with the write, never read again here
     */
    static void onManualOnApplied(Context appContext, String source, boolean timerDeferred) {
        if (appContext == null || KeepADB.SOURCE_SELF_PAIRING.equals(source)) return;
        // #1027: any newer decision voids an owed restart "on", in every process.
        KeepADBRestart.onManualDecision(appContext);
        if (endsTimer(source) && !timerDeferred) {
            KeepADBTimer.retireAfterManualOn(appContext, source);
        }
        // #1008: clear any pending shutdown/notice and cancel a posted expired notice.
        KeepADBTimer.onManualOn(appContext);
    }
}
