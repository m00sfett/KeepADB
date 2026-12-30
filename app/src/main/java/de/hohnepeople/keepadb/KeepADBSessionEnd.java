package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * #1446: what switched Wifi-ADB off last, as far as KeepADB knows. Display data only: no rule, no
 * Keep-Alive decision and no write may read it. Stored once an off is seen after the write of one
 * of the {@link Reason}s, dropped by every "on" that took effect. An on and off in Android's
 * settings while KeepADB does not run goes unnoticed, so an older reason can outlive it until the
 * next "on" KeepADB sees.
 */
final class KeepADBSessionEnd {
    enum Reason {
        /** The user, in KeepADB itself. The widget names it, Home does not. */
        MANUAL("manual", 0),
        TIMER("timer", R.string.home_reason_ended_timer),
        AUTOMATION("automation", R.string.home_reason_ended_automation),
        NETWORK_PROTECTION("network_protection", R.string.home_reason_ended_network_protection);

        final String token;
        final int textRes;

        Reason(String token, int textRes) {
            this.token = token;
            this.textRes = textRes;
        }
    }

    private static final String PREFS_NAME = "keepadb_prefs";
    static final String KEY_REASON = "session_end_reason";

    private KeepADBSessionEnd() {}

    /** The stored reason, or null while it is not known who switched off. Pure. */
    static Reason get(Context context) {
        String token = prefs(context).getString(KEY_REASON, null);
        for (Reason reason : Reason.values()) {
            if (reason.token.equals(token)) return reason;
        }
        return null;
    }

    static void record(Context context, Reason reason) {
        prefs(context).edit().putString(KEY_REASON, reason.token).apply();
    }

    static void clear(Context context) {
        SharedPreferences preferences = prefs(context);
        if (preferences.contains(KEY_REASON)) preferences.edit().remove(KEY_REASON).apply();
    }

    /**
     * An accepted write of {@link KeepADB#setEnabled}, called under its lock: preferences only.
     *
     * @param wasOn whether Wifi-ADB read as on right before the write; an off while it is already
     *        off ends nothing and leaves the reason that did, unless the user decided it
     * @param confirmedOff whether the readback shows it off
     */
    static void onWriteApplied(Context context, boolean on, String source, boolean wasOn,
            boolean confirmedOff) {
        // The timer's retry also finishes a rejected off of the user or an automation.
        String owner = KeepADB.SOURCE_TIMER_EXPIRY.equals(source)
                ? KeepADBTimer.shutdownOwner(context) : source;
        Reason reason = null;
        if (KeepADB.SOURCE_TIMER_EXPIRY.equals(owner)) reason = Reason.TIMER;
        else if (KeepADB.SOURCE_AUTOMATION.equals(owner)) reason = Reason.AUTOMATION;
        else if (owner != null && KeepADB.isManualSource(owner)
                && !KeepADB.SOURCE_SELF_PAIRING.equals(owner)) reason = Reason.MANUAL;
        if (on) {
            if (!confirmedOff) clear(context);
        } else if (reason == null || (reason == Reason.MANUAL && !confirmedOff)) {
            clear(context);
        } else if (confirmedOff && (wasOn || reason == Reason.MANUAL)) {
            record(context, reason);
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
