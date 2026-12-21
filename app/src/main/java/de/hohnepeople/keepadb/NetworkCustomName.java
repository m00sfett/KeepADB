package de.hohnepeople.keepadb;

/** User-chosen display names for trusted and blocked access points. Never used for matching. */
final class NetworkCustomName {
    /** Same UTF-16 limit as the rename field (#714). */
    static final int MAX_LENGTH = 40;

    private NetworkCustomName() {}

    /**
     * Trims, turns control characters such as line breaks into spaces (a name is one line) and cuts
     * at {@link #MAX_LENGTH} without splitting a surrogate pair. Returns "" for no
     * usable name.
     */
    static String normalize(String name) {
        if (name == null) return "";
        StringBuilder cleaned = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            cleaned.append(Character.isISOControl(c) ? ' ' : c);
        }
        String trimmed = cleaned.toString().trim();
        if (trimmed.length() <= MAX_LENGTH) return trimmed;
        int end = MAX_LENGTH;
        if (Character.isHighSurrogate(trimmed.charAt(end - 1))) end--;
        return trimmed.substring(0, end).trim();
    }
}
