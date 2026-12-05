package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.provider.Settings;

/**
 * #1119/#1120: Android's ADB authorization timeout, {@code Settings.Global.adb_allowed_connection_time}.
 * Android forgets every paired or "Always allow" computer that has not connected for this long
 * (AOSP default 7 days; {@code 0} = never, the Developer option "Disable adb authorization
 * timeout"). The setting is readable by apps and writable with WRITE_SECURE_SETTINGS.
 *
 * <p>The system value is the only truth, as for Wifi-ADB itself. KeepADB stores just the value it
 * replaced when the user turned the timeout off in the app, to put it back later. Nothing here
 * ever writes on its own: only {@link #turnOff} and {@link #restore}, both from an explicit tap.
 */
final class KeepADBPairingTimeout {
    static final String SETTING = "adb_allowed_connection_time";
    static final long DEFAULT_MS = 604_800_000L;
    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;
    /** The value KeepADB replaced with 0; absent when KeepADB did not write the current 0. */
    static final String KEY_PAIRING_TIMEOUT_PREVIOUS = "pairing_timeout_previous";
    /** #1119: the hint below the endpoint was closed for good. */
    static final String KEY_PAIRING_HINT_DISMISSED = "pairing_hint_dismissed";
    private static final String SOURCE = "pairing_timeout";
    /** Own writes whose change notification has not reached the Settings observer yet. */
    private static final java.util.concurrent.atomic.AtomicInteger pendingOwnWrites =
            new java.util.concurrent.atomic.AtomicInteger();
    /** Whether the Settings observer is registered; only then are own writes counted. */
    private static volatile boolean observed;

    static void setObserved(boolean value) {
        observed = value;
        pendingOwnWrites.set(0);
    }

    private KeepADBPairingTimeout() {}

    /** The system value in milliseconds, or null when it cannot be read. */
    static Long read(Context context) {
        try {
            return Settings.Global.getLong(context.getContentResolver(), SETTING);
        } catch (Settings.SettingNotFoundException missingOrUnparsable) {
            // Unset means Android uses its default; an unparsable value must stay unknown, not
            // read as the default the way getLong(..., default) would.
            try {
                return Settings.Global.getString(context.getContentResolver(), SETTING) == null
                        ? DEFAULT_MS : null;
            } catch (RuntimeException unreadable) {
                return null;
            }
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /** Whether paired computers currently never expire. */
    static boolean isOff(Context context) {
        Long value = read(context);
        return value != null && value == 0L;
    }

    /** Turns the timeout off after the confirmed dialog; remembers the value it replaces. */
    static boolean turnOff(Context context) {
        Long previous = read(context);
        if (previous == null || !KeepADB.hasPermission(context)) return false;
        if (previous == 0L) return true;
        // Without the remembered value a later switch-off could not put it back: do not write 0.
        if (!prefs(context).edit().putLong(KEY_PAIRING_TIMEOUT_PREVIOUS, previous).commit()) {
            KeepADBDiagnostics.event(context, SOURCE, "user", "off_failed", "persist");
            return false;
        }
        boolean written = write(context, 0L);
        if (!written) prefs(context).edit().remove(KEY_PAIRING_TIMEOUT_PREVIOUS).commit();
        KeepADBDiagnostics.event(context, SOURCE, "user", written ? "off" : "off_failed", "");
        return written;
    }

    /** Puts the remembered value back, or the AOSP default when there is none. */
    static boolean restore(Context context) {
        if (!KeepADB.hasPermission(context)) return false;
        Long current = read(context);
        if (current == null) return false;
        // Changed outside KeepADB since the screen was drawn: that value wins, nothing is written.
        if (current != 0L) {
            reconcile(context);
            return true;
        }
        long value = restoreValue(prefs(context).getLong(KEY_PAIRING_TIMEOUT_PREVIOUS, 0L));
        boolean written = write(context, value);
        if (written) prefs(context).edit().remove(KEY_PAIRING_TIMEOUT_PREVIOUS).commit();
        KeepADBDiagnostics.event(context, SOURCE, "user", written ? "on" : "on_failed",
                "ms=" + value);
        return written;
    }

    static long restoreValue(long stored) {
        return stored > 0L ? stored : DEFAULT_MS;
    }

    /**
     * A change outside KeepADB (Developer options, adb) wins: once the system no longer holds the
     * 0 that KeepADB wrote, the remembered value is dropped. Writes nothing to the system.
     */
    static void reconcile(Context context) {
        SharedPreferences prefs = prefs(context);
        if (!prefs.contains(KEY_PAIRING_TIMEOUT_PREVIOUS)) return;
        Long value = read(context);
        if (value == null || value == 0L) return;
        prefs.edit().remove(KEY_PAIRING_TIMEOUT_PREVIOUS).commit();
        KeepADBDiagnostics.event(context, SOURCE, "external", "changed", "ms=" + value);
    }

    static boolean isHintDismissed(Context context) {
        return prefs(context).getBoolean(KEY_PAIRING_HINT_DISMISSED, false);
    }

    static void dismissHint(Context context) {
        prefs(context).edit().putBoolean(KEY_PAIRING_HINT_DISMISSED, true).apply();
    }

    /** Whether a positive timeout was read, the only state in which pairings expire for sure. */
    static boolean expires(Long ms) {
        return ms != null && ms > 0L;
    }

    /**
     * A positive duration as words in the largest exact unit: whole days ("7 days"), whole hours
     * ("36 hours"), otherwise minutes ("1470 minutes").
     */
    static String duration(Resources resources, long ms) {
        if (ms >= DAY_MS && ms % DAY_MS == 0L) {
            int days = (int) Math.min(Integer.MAX_VALUE, ms / DAY_MS);
            return resources.getQuantityString(R.plurals.pairing_timeout_days, days, days);
        }
        if (ms % HOUR_MS == 0L) {
            int hours = (int) Math.min(Integer.MAX_VALUE, Math.round((double) ms / HOUR_MS));
            return resources.getQuantityString(R.plurals.pairing_timeout_hours, hours, hours);
        }
        // shortcut: seconds are rounded to minutes (at least 1); Android's UI sets whole days, and
        // only a hand-written adb value has seconds.
        int minutes = (int) Math.min(Integer.MAX_VALUE, Math.max(1L, Math.round((double) ms / 60_000L)));
        return resources.getQuantityString(R.plurals.pairing_timeout_minutes, minutes, minutes);
    }

    /** The one-line state: the duration, "never expire", or that Android does not report it. */
    static String status(Context context) {
        Long value = read(context);
        if (value == null || value < 0L) return context.getString(R.string.pairing_timeout_status_unknown);
        if (value == 0L) return context.getString(R.string.pairing_timeout_status_never);
        return context.getString(R.string.pairing_timeout_status_after,
                duration(context.getResources(), value));
    }

    private static boolean write(Context context, long value) {
        boolean counted = observed;
        if (counted) pendingOwnWrites.incrementAndGet();
        boolean written = false;
        try {
            written = Settings.Global.putLong(context.getContentResolver(), SETTING, value);
            return written;
        } catch (SecurityException refused) {
            return false;
        } finally {
            if (counted && !written) pendingOwnWrites.decrementAndGet();
        }
    }

    /**
     * Called for every change notification while Settings observes the value. A notification of
     * KeepADB's own write is consumed; any other one is an outside change, which ends KeepADB's
     * claim on the value even if the system holds 0 again by the time the callback runs.
     */
    static void onChangeNotified(Context context) {
        if (pendingOwnWrites.getAndUpdate(n -> Math.max(0, n - 1)) > 0) return;
        if (prefs(context).contains(KEY_PAIRING_TIMEOUT_PREVIOUS)) {
            prefs(context).edit().remove(KEY_PAIRING_TIMEOUT_PREVIOUS).commit();
            KeepADBDiagnostics.event(context, SOURCE, "external", "changed", "notified");
        }
    }

    private static SharedPreferences prefs(Context context) {
        return KeepADBPreferences.prefs(context);
    }
}
