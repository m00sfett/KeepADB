package de.hohnepeople.keepadb;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * #1027: Home's "Restart Wifi-ADB" when Wi-Fi is up but Android does not announce the port.
 * A restart makes adbd announce it again. It is deliberately a plain manual "off" followed by a
 * manual "on", through the same path as the main switch, so every usual rule applies: a running
 * timer or Force mode ends, the "on" is the user's own decision (with its exemption on an
 * untrusted Wi-Fi), and network protection, Keep-Alive and the shutdown rules see two ordinary
 * manual toggles. An earlier version reused the background recovery pulse; guarding that pulse
 * against every network, timer and exemption edge case did not converge (Codex reviews of #1029).
 *
 * <p>The "on" follows after {@link #PAUSE_MS} and is dropped when any newer explicit decision was
 * accepted meanwhile ({@link KeepADB#explicitIntentGeneration()}), so a tap elsewhere wins. #1254:
 * it also passes the same network and elapsed-time checks as a resumed restart, so a switch to
 * another access point or a lost Wi-Fi during the pause leaves Wifi-ADB off.
 *
 * <p>The owed "on" is also stored ({@link KeepADBRuntimeMarkers#getRestartOnPendingAt}, Codex review
 * of #1029): if the process dies during the pause, the next process start finishes the restart
 * ({@link #resumeAfterProcessStart}). Every manual decision clears the record, in any process
 * ({@link #onManualDecision}, called for every manual toggle), so a newer decision always wins. A
 * record older than {@link #RESUME_WINDOW_MS}, from another boot (boot counter stored with it,
 * second Codex review) or with an unreadable boot counter is dropped and Wifi-ADB stays off: a
 * restart that late, or one the device cannot attribute to this boot, would surprise the user.
 */
final class KeepADBRestart {
    /** Time between the "off" and the "on", long enough for adbd to stop its listener. */
    static final long PAUSE_MS = 1_000L;
    /** How long after the "off" a new process still finishes an interrupted restart. */
    static final long RESUME_WINDOW_MS = 60_000L;
    private static final String IN_PROCESS = "in_process";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile KeepADBDeadline.Clock clock = KeepADBDeadline.SYSTEM_CLOCK;

    static void setClockForTesting(KeepADBDeadline.Clock testClock) {
        clock = testClock == null ? KeepADBDeadline.SYSTEM_CLOCK : testClock;
    }

    private KeepADBRestart() {}

    /** Switches Wifi-ADB off now and on again after the pause; returns the result of the off. */
    static KeepADB.ToggleResult restart(Context context) {
        Context app = context.getApplicationContext();
        // #1254: the network the user restarted on, read before the first state change.
        KeepADBNetworkIdentity identity = KeepADBNetworkIdentity.current(app);
        String bssid = identity.isKnown() ? identity.bssid : "";
        KeepADBDiagnostics.event(app, "user_action", "app", "restart", "stage=off");
        KeepADB.ToggleResult off = KeepADB.setEnabled(app, false, "app");
        KeepADBService.sync(app);
        if (!off.isSuccess()) {
            return off;
        }
        // After the off: its own manual-decision hook must not clear the record it precedes.
        long at = clock.elapsedMs();
        KeepADBRuntimeMarkers.setRestartOnPending(app, at, clock.bootCount(app), bssid);
        final long generation = KeepADB.explicitIntentGeneration();
        MAIN.postDelayed(() -> {
            if (KeepADB.explicitIntentGeneration() != generation
                    || KeepADBRuntimeMarkers.getRestartOnPendingAt(app) != at) {
                KeepADBDiagnostics.event(app, "user_action", "app", "restart",
                        "stage=on skipped reason=newer_decision");
                return;
            }
            long elapsed = clock.elapsedMs() - at;
            if (elapsed < 0 || elapsed > RESUME_WINDOW_MS) {
                KeepADBRuntimeMarkers.clearRestartOnPending(app);
                KeepADBDiagnostics.event(app, "user_action", "app", "restart",
                        "stage=on skipped reason=expired");
                showStayedOff(app);
                return;
            }
            switchOnGuarded(app, bssid, IN_PROCESS);
        }, PAUSE_MS);
        return off;
    }

    /** Called for every manual toggle: a newer decision voids an owed restart "on". */
    static void onManualDecision(Context appContext) {
        if (KeepADBRuntimeMarkers.getRestartOnPendingAt(appContext) >= 0) {
            KeepADBRuntimeMarkers.clearRestartOnPending(appContext);
        }
    }

    /** Finishes a restart a process death interrupted; called once per process start. */
    static void resumeAfterProcessStart(Context context) {
        Context app = context.getApplicationContext();
        long at = KeepADBRuntimeMarkers.getRestartOnPendingAt(app);
        if (at < 0) return;
        long now = clock.elapsedMs();
        int boot = clock.bootCount(app);
        int storedBoot = KeepADBRuntimeMarkers.getRestartOnPendingBoot(app);
        String storedBssid = KeepADBRuntimeMarkers.getRestartOnPendingBssid(app);
        String drop = null;
        if (boot < 0 || storedBoot < 0) drop = "boot_unreadable";
        else if (boot != storedBoot || now < at) drop = "rebooted";
        else if (now - at > RESUME_WINDOW_MS) drop = "expired";
        else drop = resumeNetworkDropReason(app, storedBssid);
        if (drop != null) {
            KeepADBRuntimeMarkers.clearRestartOnPending(app);
            KeepADBDiagnostics.event(app, "user_action", "app", "restart",
                    "stage=on skipped reason=" + drop);
            return;
        }
        long delay = Math.max(0L, at + PAUSE_MS - now);
        MAIN.postDelayed(() -> {
            if (KeepADBRuntimeMarkers.getRestartOnPendingAt(app) != at) return; // decided meanwhile
            switchOnGuarded(app, storedBssid, "resumed");
        }, delay);
    }

    private static String resumeNetworkDropReason(Context app, String storedBssid) {
        if (!KeepADBService.isWifiConnected(app)) return "wifi_disconnected";
        if (storedBssid != null && !storedBssid.isEmpty()) {
            KeepADBNetworkIdentity current = KeepADBNetworkIdentity.current(app);
            if (!current.isKnown() || !storedBssid.equalsIgnoreCase(current.bssid)) {
                return "network_changed";
            }
            return null;
        }
        return KeepADBTrustedNetwork.isCurrentNetworkTrusted(app) ? null : "network_untrusted";
    }

    /**
     * #1177: the owed "on", in process after the pause or resumed after process death (#1254: both
     * paths). Guards against switching Wi-Fi networks during the gap, also at write time, and when
     * the original BSSID could not be recorded it requires a trusted network and uses
     * {@link KeepADB#SOURCE_AUTOMATION} so no manual untrusted-network exemption is granted.
     */
    private static void switchOnGuarded(Context app, String storedBssid, String path) {
        KeepADBRuntimeMarkers.clearRestartOnPending(app);
        String drop = resumeNetworkDropReason(app, storedBssid);
        if (drop != null) {
            KeepADBDiagnostics.event(app, "user_action", "app", "restart",
                    "stage=on skipped reason=" + drop);
            if (IN_PROCESS.equals(path)) showStayedOff(app);
            return;
        }
        boolean hasStoredBssid = storedBssid != null && !storedBssid.isEmpty();
        KeepADB.EnableGuard guard = guarded -> resumeNetworkDropReason(guarded, storedBssid) == null;
        KeepADB.ToggleResult on = hasStoredBssid
                ? KeepADB.setEnabled(app, true, "app", guard)
                : KeepADB.setEnabled(app, true, KeepADB.SOURCE_AUTOMATION, guard);
        KeepADBDiagnostics.event(app, "user_action", "app", "restart",
                "stage=on " + path + " result=" + on);
        // shortcut: only a guard abort reported right away is shown; one inside a delayed write
        // is not. Upgrade if the toggle facade gets a completion callback.
        if (IN_PROCESS.equals(path) && on == KeepADB.ToggleResult.GUARD_ABORTED) showStayedOff(app);
        KeepADBService.sync(app);
        KeepADBWidget.refreshAllState(app);
    }

    /**
     * #1263: the user just tapped "Restart Wifi-ADB" and its "on" was skipped, so say that
     * Wifi-ADB stayed off instead of leaving it off silently. No network names in the text.
     */
    private static void showStayedOff(Context app) {
        Toast.makeText(app, R.string.home_restart_stayed_off_toast, Toast.LENGTH_LONG).show();
    }
}
