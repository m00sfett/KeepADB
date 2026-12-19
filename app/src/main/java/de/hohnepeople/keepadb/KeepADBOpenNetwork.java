package de.hohnepeople.keepadb;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.TransportInfo;
import android.net.wifi.WifiInfo;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/**
 * #997: whether the current Wi-Fi is open or sits behind a captive portal. While the rule is on
 * ({@link KeepADBPreferences#isOpenNetworkShutdownEnabled}), such a network allows no automatic
 * enable -- trusted access points included -- and the Keep-Alive service turns Wifi-ADB off there
 * ({@link KeepADBUntrustedShutdown}). A running force mode overrides it, as it overrides every
 * other network rule ({@link KeepADBTrustedNetwork#evaluateCurrent}).
 *
 * <p>"Open" is {@link KeepADBNetworkSecurity#TIER_OPEN}: no secure password protection (open and
 * Enhanced Open have no password, WEP's key is broken).
 * Android 12 and later report the security type; Android 11 does not, so there only the captive
 * portal part applies. An unreadable or unknown type is not treated as open: the rule acts only
 * on positive evidence and leaves everything else to the trusted-network rules. A captive portal
 * is what Android itself reports for the Wi-Fi ({@link
 * NetworkCapabilities#NET_CAPABILITY_CAPTIVE_PORTAL}); once the user has signed in, Android drops
 * the capability and only the security type counts.
 */
final class KeepADBOpenNetwork {
    enum Reason { NONE, OPEN, CAPTIVE_PORTAL }

    /** Test seam for the two platform reads; null uses the platform. */
    interface Probe {
        Integer securityTier(Context context);

        boolean captivePortal(Context context);
    }

    private static volatile Probe probeForTesting;

    private KeepADBOpenNetwork() {}

    static void setProbeForTesting(Probe probe) {
        probeForTesting = probe;
    }

    /** The reason the current Wi-Fi falls under the rule, or NONE while the rule is off. */
    static Reason current(Context context) {
        if (context == null || !KeepADBPreferences.isOpenNetworkShutdownEnabled(context)) {
            return Reason.NONE;
        }
        return currentRegardlessOfSetting(context);
    }

    /** #1069: the same reading while the rule is off; the fixed port never opens on such a Wi-Fi. */
    static Reason currentRegardlessOfSetting(Context context) {
        Probe probe = probeForTesting;
        boolean captive = probe != null ? probe.captivePortal(context) : isCaptivePortal(context);
        return of(currentSecurityTier(context), captive);
    }

    /**
     * #1069: the security tier of the current Wi-Fi ({@link KeepADBNetworkSecurity}), or null when
     * it cannot be read. Android 11 (API 30) never reports it, so it is always null there.
     */
    static Integer currentSecurityTier(Context context) {
        Probe probe = probeForTesting;
        return probe != null ? probe.securityTier(context)
                : KeepADBNetworkIdentity.current(context).securityTier;
    }

    /** The pure rule: a captive portal first, then a readable open tier. */
    static Reason of(Integer securityTier, boolean captivePortal) {
        if (captivePortal) return Reason.CAPTIVE_PORTAL;
        if (securityTier != null && securityTier == KeepADBNetworkSecurity.TIER_OPEN) {
            return Reason.OPEN;
        }
        return Reason.NONE;
    }

    /** Whether any connected Wi-Fi network currently reports a captive portal. */
    private static boolean isCaptivePortal(Context context) {
        try {
            ConnectivityManager cm = context.getApplicationContext()
                    .getSystemService(ConnectivityManager.class);
            if (cm == null) return false;
            for (Network network : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
                    return true;
                }
            }
        } catch (RuntimeException ignored) {
            // No answer is no evidence: the rule does not apply.
        }
        return false;
    }

    /**
     * #1257: with two or more Wi-Fi associations at once (STA/STA, Android 12 and later), whether
     * any of them is open, behind a captive portal, or of unknown or unreadable security. The
     * fixed port listens on every interface, so each association must be known to be protected.
     * With a single association this returns false and the per-connection rules decide as before.
     * VPN networks also carry the Wi-Fi transport of their underlying network and are skipped.
     */
    static boolean concurrentWifiUnsafe(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false;
        List<NetworkCapabilities> wifi = new ArrayList<>();
        try {
            ConnectivityManager cm = context.getApplicationContext()
                    .getSystemService(ConnectivityManager.class);
            if (cm == null) return false;
            for (Network network : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    wifi.add(caps);
                }
            }
        } catch (RuntimeException ignored) {
            // No list is no evidence of a second association: the single-connection rules apply.
            return false;
        }
        if (wifi.size() < 2) return false;
        for (NetworkCapabilities caps : wifi) {
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) return true;
            TransportInfo info = caps.getTransportInfo();
            Integer tier = info instanceof WifiInfo
                    ? KeepADBNetworkSecurity.tierOf((WifiInfo) info) : null;
            if (tier == null || tier == KeepADBNetworkSecurity.TIER_UNKNOWN
                    || tier == KeepADBNetworkSecurity.TIER_OPEN) {
                return true;
            }
        }
        return false;
    }
}
