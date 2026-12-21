package de.hohnepeople.keepadb;

import android.content.Context;

/**
 * #458: why Keep-Alive is waiting, shared by the home status and timer. Keep this explanation
 * outside the toggle facade so {@link KeepADB} stays independent of the allowlist (#245).
 */
enum KeepAliveWaitingDetail {
    /** No Wi-Fi, or a connected network with no block to explain yet. */
    WIFI_DISCONNECTED,
    /** Wi-Fi is connected, but the network isn't on the trusted allowlist (#245). */
    BLOCKED_UNTRUSTED_NETWORK,
    /** Wi-Fi is connected, but its identity can't be read (missing Location permission). */
    BLOCKED_IDENTITY_UNAVAILABLE,
    /** #997: Wi-Fi is connected, but it is open or behind a captive portal. */
    BLOCKED_OPEN_NETWORK,
    /**
     * #496: Wi-Fi is connected and trusted, but the last automatic enable's write was
     * accepted while its readback stayed off -- most commonly because Android's own
     * "always allow Wireless Debugging on this network" pairing dialog was never confirmed.
     * Automatic retries are paused; see {@link KeepADBRecoveryBackoff}.
     */
    BLOCKED_RECOVERY_BACKOFF;

    /** Resolve the current explanation without changing the network policy or enabling Wifi-ADB. */
    static KeepAliveWaitingDetail resolve(Context context) {
        if (!KeepADBService.isWifiConnected(context)) {
            return KeepAliveWaitingDetail.WIFI_DISCONNECTED;
        }
        KeepADBTrustedNetwork.BlockReason reason = KeepADBTrustedNetwork.getBlockReason(context);
        if (reason == KeepADBTrustedNetwork.BlockReason.IDENTITY_UNAVAILABLE) {
            return KeepAliveWaitingDetail.BLOCKED_IDENTITY_UNAVAILABLE;
        }
        if (reason == KeepADBTrustedNetwork.BlockReason.UNTRUSTED_NETWORK) {
            return KeepAliveWaitingDetail.BLOCKED_UNTRUSTED_NETWORK;
        }
        if (reason == KeepADBTrustedNetwork.BlockReason.OPEN_NETWORK) {
            return KeepAliveWaitingDetail.BLOCKED_OPEN_NETWORK;
        }
        // #496: trusted network, but the automatic re-enable backoff is currently blocking
        // further attempts after an accepted-write-ineffective-readback cycle.
        if (KeepADB.isAutomaticEnableBackoffBlocked()) {
            return KeepAliveWaitingDetail.BLOCKED_RECOVERY_BACKOFF;
        }
        // Trusted (or all-Wi-Fi mode) but still waiting -- e.g. the debounce window hasn't fired
        // yet. Nothing wrong to explain; render the generic waiting text.
        return KeepAliveWaitingDetail.WIFI_DISCONNECTED;
    }
}
