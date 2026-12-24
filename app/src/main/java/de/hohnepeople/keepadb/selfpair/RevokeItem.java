package de.hohnepeople.keepadb.selfpair;

/**
 * What a reset can take back over ADB (#1268), in the order the commands run. Each item maps to one
 * fixed command in {@link AdbGrantClient#revokeCommands}. Nothing else can be added at run time.
 */
public enum RevokeItem {
    /** {@code WRITE_SECURE_SETTINGS}, which survives clearing the app's data. */
    SYSTEM_PERMISSION,
    /** Exemption from battery optimization (Doze whitelist), which survives it as well. */
    BATTERY,
    /** Switches Wireless debugging off; it ends the connection, so it always comes last. */
    WIFI_ADB_OFF
}
