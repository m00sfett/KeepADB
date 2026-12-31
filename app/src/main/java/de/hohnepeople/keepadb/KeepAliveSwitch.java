package de.hohnepeople.keepadb;

import android.content.Context;

/** #1441: what the user's own tap on a Keep-Alive switch does, the same on every screen. */
final class KeepAliveSwitch {
    private KeepAliveSwitch() {}

    /** Returns the result of switching Wifi-ADB on right away, or null if that was not tried. */
    static KeepADB.ToggleResult apply(Context context, boolean wantKeepAlive) {
        KeepADBDiagnostics.event(context, "user_action", "app",
                wantKeepAlive ? "enable" : "disable", "keep_alive_toggle");
        KeepADBPreferences.setKeepAliveEnabled(context, wantKeepAlive);
        KeepADB.ToggleResult result = null;
        // #582: an unreadable current state must not be treated as "off, so enable it" -- that
        // is exactly the automatic write this branch exists to gate. Only a positively known
        // "off" triggers it; an unknown read simply skips this immediate enable, same as the
        // other Keep-Alive/service paths that make automatic writes.
        Boolean adbEnabledOrNull = KeepADB.isEnabledOrNull(context, "app");
        if (wantKeepAlive && KeepADBService.isWifiConnected(context)
                && adbEnabledOrNull != null && !adbEnabledOrNull) {
            // #577: "Keep-Alive ON" means "keep it alive wherever that's permitted", not
            // "switch it on right here regardless of trust" -- so this immediate enable now
            // shares the automatic-enable guard the service itself re-checks
            // (KeepADBService#isAutoEnableStillPermittedIgnoringBackoff: Keep-Alive, Wi-Fi and
            // trust, minus the #496 backoff, see #680 below) instead of a second, parallel
            // trust check. On an untrusted network this falls through to the same trust-prompt path
            // the automatic recheck already uses, rather than writing immediately. The main
            // switch, tile and widget are untouched and keep writing without this gate (#245).
            // #680: deliberately switching Keep-Alive on is a user intent, so it overrides an
            // active #496 recovery backoff (which only throttles automatic retries), like the
            // trust prompt's "allow" (#670); Keep-Alive, Wi-Fi and trust must still hold.
            if (KeepADBService.isAutoEnableStillPermittedIgnoringBackoff(context)) {
                result = KeepADB.setEnabled(context, true, "app");
            } else if (!KeepADBTrustedNetwork.isCurrentNetworkTrusted(context)) {
                KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(context);
            }
        }
        KeepADBService.sync(context);
        KeepADBWidget.refreshAll(context);
        KeepADBEndpointCoordinator.refresh(context);
        return result;
    }
}
