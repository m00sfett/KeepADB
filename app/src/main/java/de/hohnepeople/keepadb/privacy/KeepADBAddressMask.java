package de.hohnepeople.keepadb.privacy;

import java.util.Locale;

/**
 * #483: display-only masking of network addresses while the privacy mode from #482 is on.
 *
 * <p><b>Nothing here ever produces a transport value.</b> Every method takes a value that is about
 * to be rendered and returns text for that render pass only. The stored originals
 * ({@code register_webhook_url}, {@code register_webhook_last_endpoint}) and the addresses the app
 * actually connects to are untouched, so switching the toggle can never break the webhook.
 *
 * <h2>The rule (user decision of 2026-09-18)</h2>
 * <ul>
 *   <li><b>IPv4 literal</b> — first octet stays, the remaining three are masked:
 *       {@code 192.168.0.42} becomes {@code 192.*.*.*}. The subnet hint that #350 kept for logs is
 *       deliberately dropped here; this mode exists for screenshots and shoulder surfers.</li>
 *   <li><b>IPv6 literal</b> — the first address group stays, everything after it collapses to
 *       {@link #MASKED} : {@code fe80::1%wlan0} becomes {@code fe80:***}. A zone id is part of the
 *       masked remainder. An address that starts with {@code ::} has no first group to show and
 *       becomes {@link #MASKED} alone.</li>
 *   <li><b>Registered name (DNS host, Tailnet name)</b> — {@link #MASKED} since #904 (user
 *       decision of 2026-11-08, replacing the earlier decision to leave names readable): a name
 *       identifies the user's network or server as well as an address does. This is the one
 *       rule for every host the app shows with the privacy mode on, the webhook address
 *       ({@link KeepADBUrlRedaction#forDisplay(String, boolean)}) included.</li>
 *   <li><b>Port</b> — always kept. "Did it report to :50829?" has to stay answerable.</li>
 * </ul>
 *
 * <p>This masking is <em>additional</em> to the URL redaction of #350/#378, not a replacement:
 * userinfo, query and fragment handling stay in {@link KeepADBUrlRedaction}, which calls
 * {@link #maskIpv4Octets(String[], int)} for the host part so both surfaces share one rule.
 */
public final class KeepADBAddressMask {

    /** Stands in for every address part that is not the first one. */
    static final String MASKED = "***";

    private KeepADBAddressMask() {}

    /**
     * Masks a bare host (no port, no scheme). Hostnames become {@link #MASKED}.
     *
     * @param host may be {@code null}, a hostname, an IPv4 literal, or an IPv6 literal with or
     *             without surrounding brackets and with or without a zone id.
     */
    public static String maskHost(String host) {
        if (host == null) return null;
        String trimmed = host.trim();
        if (trimmed.isEmpty()) return host;

        if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length() > 2) {
            return "[" + maskIpv6(trimmed.substring(1, trimmed.length() - 1)) + "]";
        }

        String[] octets = decimalOctets(trimmed);
        if (octets != null) return maskIpv4Octets(octets, 1);

        if (trimmed.indexOf(':') >= 0) return maskIpv6(trimmed);

        // Registered name (DNS host, Tailnet name, legacy IPv4 notation): masked since #904, user
        // decision of 2026-11-08. A name identifies the user's network or server as well as an
        // address does.
        return MASKED;
    }

    /**
     * Masks the host inside a {@code host:port} / {@code [v6]:port} endpoint as produced by
     * {@code KeepADBEndpoint.formatEndpoint}; the port stays visible.
     *
     * <p>A value that carries no recognisable port is masked as a bare host, so a partially
     * written or legacy stored endpoint is never rendered unmasked by accident.
     */
    public static String maskEndpointForDisplay(String hostOrIpWithPort) {
        if (hostOrIpWithPort == null) return null;
        String trimmed = hostOrIpWithPort.trim();
        if (trimmed.isEmpty()) return hostOrIpWithPort;

        if (trimmed.startsWith("[")) {
            int close = trimmed.indexOf(']');
            if (close < 0) return maskHost(trimmed);
            String remainder = trimmed.substring(close + 1);
            // #1213: only a numeric port may follow the brackets; anything else fails closed.
            if (!remainder.isEmpty()
                    && !(remainder.charAt(0) == ':' && isDigits(remainder.substring(1)))) {
                return MASKED;
            }
            return maskHost(trimmed.substring(0, close + 1)) + remainder;
        }

        int colon = trimmed.lastIndexOf(':');
        if (colon >= 0 && isDigits(trimmed.substring(colon + 1))
                && trimmed.substring(colon + 1).length() > 0
                && trimmed.substring(0, colon).indexOf(':') < 0) {
            return maskHost(trimmed.substring(0, colon)) + trimmed.substring(colon);
        }
        return maskHost(trimmed);
    }

    /**
     * #654: masks an access point's BSSID (its MAC address) while the privacy mode is on. The first
     * and the last octet stay, the four between them are masked (user decision of 2026-09-30):
     * {@code aa:bb:cc:dd:ee:01} becomes {@code AA:*:*:*:*:01}. The displayed octets are normalized
     * to uppercase. Anything that is not exactly six colon-separated hex octets -- a partial
     * value, a placeholder, a different notation -- is masked entirely to {@link #MASKED} rather
     * than shown as-is, so an unexpected format can never leak through the masking.
     */
    public static String maskBssid(String bssid) {
        if (bssid == null) return null;
        String trimmed = bssid.trim();
        if (trimmed.isEmpty()) return bssid;
        String[] parts = trimmed.toUpperCase(Locale.ROOT).split(":", -1);
        if (parts.length != 6) return MASKED;
        for (String part : parts) {
            if (part.length() != 2 || !isAsciiHex(part.charAt(0)) || !isAsciiHex(part.charAt(1))) {
                return MASKED;
            }
        }
        return parts[0] + ":*:*:*:*:" + parts[5];
    }

    /**
     * Shared IPv4 rule for this class and {@link KeepADBUrlRedaction}: keep {@code visibleOctets}
     * leading octets verbatim, replace every remaining octet with a single {@code *}.
     */
    static String maskIpv4Octets(String[] parts, int visibleOctets) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('.');
            if (i < visibleOctets) {
                sb.append(parts[i]);
            } else {
                sb.append('*');
            }
        }
        return sb.toString();
    }

    /**
     * First group only; the rest — zone id included — collapses to {@link #MASKED}. #1213: a value
     * that is not a complete IPv6 literal (a bracketed name, {@code db:5432}, a typo) shows
     * nothing and fails closed to {@link #MASKED}.
     */
    private static String maskIpv6(String address) {
        String withoutZone = address;
        int percent = withoutZone.indexOf('%');
        if (percent >= 0) withoutZone = withoutZone.substring(0, percent);
        if (!isIpv6Literal(withoutZone)) return MASKED;
        String first = withoutZone.substring(0, withoutZone.indexOf(':'));
        return first.isEmpty() ? MASKED : first + ":" + MASKED;
    }

    /** Eight hex groups, or fewer with exactly one {@code ::}; an IPv4 tail counts as two. */
    static boolean isIpv6Literal(String value) {
        int compressed = value.indexOf("::");
        if (compressed >= 0 && value.indexOf("::", compressed + 1) >= 0) return false;
        String[] groups = value.split(":", -1);
        int count = 0;
        for (int i = 0; i < groups.length; i++) {
            String group = groups[i];
            if (group.isEmpty()) {
                // Only the "::" itself (two empty groups at an edge, one inside) may be empty.
                if (compressed < 0) return false;
                continue;
            }
            if (i == groups.length - 1 && group.indexOf('.') >= 0) {
                if (decimalOctets(group) == null) return false;
                count += 2;
                continue;
            }
            if (group.length() > 4) return false;
            for (int c = 0; c < group.length(); c++) {
                if (!isAsciiHex(group.charAt(c))) return false;
            }
            count++;
        }
        if (compressed < 0) return count == 8;
        // A lone ':' at either edge (":1::", "1::2:") is malformed.
        if (value.startsWith(":") && !value.startsWith("::")) return false;
        if (value.endsWith(":") && !value.endsWith("::")) return false;
        return count < 8;
    }

    /** {@code null} unless the value is exactly four decimal octets in range. */
    private static String[] decimalOctets(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return null;
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) return null;
            for (int i = 0; i < part.length(); i++) {
                // ASCII only: Character.isDigit() also takes full-width and other script digits.
                char c = part.charAt(i);
                if (c < '0' || c > '9') return null;
            }
            if (Integer.parseInt(part) > 255) return null;
        }
        return parts;
    }

    private static boolean isAsciiHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static boolean isDigits(String value) {
        if (value.isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }
}
