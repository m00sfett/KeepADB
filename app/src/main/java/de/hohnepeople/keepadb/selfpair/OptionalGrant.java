package de.hohnepeople.keepadb.selfpair;

/**
 * The optional items of the self-pairing run (#1123): each maps to fixed commands for the own
 * package in {@link AdbGrantClient#optionalCommands}. Nothing else can be added at run time.
 */
public enum OptionalGrant {
    /** Coarse and fine location. */
    LOCATION,
    /** "Allow all the time"; always sent together with {@link #LOCATION}. */
    BACKGROUND_LOCATION,
    /** Exemption from battery optimization (Doze whitelist). */
    BATTERY
}
