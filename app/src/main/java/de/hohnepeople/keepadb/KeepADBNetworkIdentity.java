package de.hohnepeople.keepadb;

import android.content.Context;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import java.util.EnumSet;
import java.util.Set;

/**
 * Reads the currently connected Wi-Fi identity used by trusted-network checks.
 *
 * <p>The BSSID is the match key; the SSID is a display label and an optional, weaker match. Android
 * may return masked placeholder values unless precise location permission, enabled location
 * services, and an eligible foreground-service context are present. Treat placeholders as unknown
 * so an unreadable identity cannot satisfy the allowlist. See docs/trusted-networks.md.
 */
final class KeepADBNetworkIdentity {
    static final String REDACTED_BSSID = "02:00:00:00:00:00";
    /**
     * What WifiInfo reports for "no associated access point" on the devices/OEM builds that
     * return a non-null placeholder instead of null. Treated exactly like {@link
     * #REDACTED_BSSID}: storing it as an allowlist entry (by tapping "add current network"
     * while not associated) would otherwise make every later disconnected state compare equal
     * to a listed entry, i.e. fail open.
     */
    static final String UNSET_BSSID = "00:00:00:00:00:00";

    /** #1458: an access point is chosen; scanning, idle and disconnected states are not in here. */
    private static final Set<SupplicantState> JOINING_OR_JOINED = EnumSet.of(
            SupplicantState.AUTHENTICATING, SupplicantState.ASSOCIATING, SupplicantState.ASSOCIATED,
            SupplicantState.FOUR_WAY_HANDSHAKE, SupplicantState.GROUP_HANDSHAKE,
            SupplicantState.COMPLETED);

    final String ssid;
    final String bssid;
    /**
     * #860: the association's security tier ({@link KeepADBNetworkSecurity}), or null when it was
     * not read: before Android 12, and for identities built from stored data, which no security
     * check applies to.
     */
    final Integer securityTier;

    /** Package-visible so tests can construct known/unknown identities without a real WifiInfo. */
    KeepADBNetworkIdentity(String ssid, String bssid) {
        this(ssid, bssid, null);
    }

    KeepADBNetworkIdentity(String ssid, String bssid, Integer securityTier) {
        this.ssid = ssid;
        this.bssid = bssid;
        this.securityTier = securityTier;
    }

    static KeepADBNetworkIdentity from(WifiInfo info) {
        if (info == null) return new KeepADBNetworkIdentity(null, null);
        return new KeepADBNetworkIdentity(info.getSSID(), info.getBSSID(),
                KeepADBNetworkSecurity.tierOf(info));
    }

    static KeepADBNetworkIdentity current(Context context) {
        if (context == null) return new KeepADBNetworkIdentity(null, null);
        try {
            WifiManager wm = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                return from(wm.getConnectionInfo());
            }
        } catch (Exception ignored) {
        }
        return new KeepADBNetworkIdentity(null, null);
    }

    /**
     * #1458: whether the phone is on, or joining, a Wi-Fi access point, as {@link WifiManager} knows
     * it ahead of the network callbacks. Without location access the names and the network id are
     * masked, the supplicant state is not. The masked BSSID itself is no evidence: Android reports it
     * without a Wi-Fi as well.
     */
    static boolean isAssociated(Context context) {
        try {
            WifiManager wm = context.getApplicationContext().getSystemService(WifiManager.class);
            WifiInfo info = wm == null ? null : wm.getConnectionInfo();
            if (info == null) return false;
            KeepADBNetworkIdentity identity = from(info);
            String ssid = identity.displaySsid();
            return JOINING_OR_JOINED.contains(info.getSupplicantState()) || info.getNetworkId() != -1
                    || identity.isKnown() || (ssid != null && !ssid.isEmpty());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    boolean isKnown() {
        return bssid != null && !bssid.isEmpty()
                && !REDACTED_BSSID.equalsIgnoreCase(bssid)
                && !UNSET_BSSID.equalsIgnoreCase(bssid);
    }

    /**
     * Returns a readable SSID without WifiInfo's surrounding quotes, or null for an unknown value.
     * The allowlist keeps checking BSSID separately and never stores an Android placeholder as a
     * name. See docs/trusted-networks.md.
     */
    String displaySsid() {
        if (ssid == null || WifiManager.UNKNOWN_SSID.equals(ssid)) return null;
        if (ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"")) {
            return ssid.substring(1, ssid.length() - 1);
        }
        return ssid;
    }
}
