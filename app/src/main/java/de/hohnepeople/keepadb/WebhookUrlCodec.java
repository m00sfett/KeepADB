package de.hohnepeople.keepadb;

/**
 * #1050: validation and authority stripping of the user-entered webhook URL, split out of
 * {@link KeepADBPreferences}. Pure functions of their argument: no preferences, no context.
 *
 * <ul>
 *   <li>{@link #isValid}: an {@code http://} or {@code https://} URL with a host; the scheme
 *       may be in any case (#1232).</li>
 *   <li>{@link #sanitize}: the stored form -- trimmed, scheme lower-cased, userinfo and fragment
 *       removed (#377); {@code null} for a value with control characters, {@code ""} for a blank
 *       one. A value {@link java.net.URI} rejects (e.g. an IPv6 zone id) is stripped by hand.</li>
 * </ul>
 */
final class WebhookUrlCodec {
    private WebhookUrlCodec() {}

    static boolean isValid(String url) {
        if (url == null) return false;
        String trimmed = url.trim();
        if (trimmed.isEmpty()) return false;
        // #1232: schemes are case-insensitive (RFC 3986 3.1); sanitize stores them lower-cased.
        if (!trimmed.regionMatches(true, 0, "http://", 0, 7)
                && !trimmed.regionMatches(true, 0, "https://", 0, 8)) {
            return false;
        }
        try {
            java.net.URI uri = new java.net.URI(trimmed);
            return uri.getHost() != null && !uri.getHost().isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    static String sanitize(String rawUrl) {
        if (rawUrl == null) return null;
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) return "";
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) return null;
        }

        try {
            java.net.URI uri = new java.net.URI(trimmed);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme != null && host != null) {
                // #1175: assemble directly from raw path/query so percent-encoded reserved
                // characters (%2B, %26, %3D, %2F, %25) are preserved instead of decoded and
                // left unescaped by the 7-arg URI constructor.
                StringBuilder sanitized = new StringBuilder(trimmed.length());
                sanitized.append(scheme.toLowerCase(java.util.Locale.ROOT)).append("://");
                if (host.indexOf(':') >= 0 && !host.startsWith("[")) {
                    sanitized.append('[').append(host).append(']');
                } else {
                    sanitized.append(host);
                }
                int port = uri.getPort();
                if (port != -1) {
                    sanitized.append(':').append(port);
                }
                String rawPath = uri.getRawPath();
                if (rawPath != null && !rawPath.isEmpty()) {
                    sanitized.append(rawPath);
                }
                String rawQuery = uri.getRawQuery();
                if (rawQuery != null) {
                    sanitized.append('?').append(rawQuery);
                }
                return sanitized.toString();
            }
        } catch (Exception ignored) {
            // Non-standard URI syntax; fallback to manual stripping below.
        }

        String result = trimmed;
        int hashIdx = result.indexOf('#');
        if (hashIdx >= 0) {
            result = result.substring(0, hashIdx);
        }
        int schemeIdx = result.indexOf("://");
        if (schemeIdx >= 0) {
            String schemePart = result.substring(0, schemeIdx + 3).toLowerCase(java.util.Locale.ROOT);
            String remainder = result.substring(schemeIdx + 3);
            int slashIdx = remainder.indexOf('/');
            int queryIdx = remainder.indexOf('?');
            int authEnd = (slashIdx >= 0 && queryIdx >= 0)
                    ? Math.min(slashIdx, queryIdx)
                    : (slashIdx >= 0 ? slashIdx : queryIdx);
            // A password may contain '@'. Strip the complete userinfo authority suffix, not just
            // the part before its first embedded '@' (legacy values can reach this fallback when
            // URI parsing rejects a non-standard host such as an IPv6 zone-id literal). Ignore
            // any '@' that belongs to the path or query when locating that authority delimiter.
            int atIdx = authEnd >= 0
                    ? remainder.lastIndexOf('@', authEnd - 1)
                    : remainder.lastIndexOf('@');
            if (atIdx >= 0 && (authEnd < 0 || atIdx < authEnd)) {
                remainder = remainder.substring(atIdx + 1);
            }
            result = schemePart + remainder;
        }
        return result;
    }
}
