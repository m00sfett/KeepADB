package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * #1068: up to {@link #SLOTS} profile switches. A profile is a name and a bundle of KeepADB's own
 * options; its Quick Settings tile ({@link KeepADBProfileTileService}) switches Wifi-ADB on with
 * the bundle, or off.
 *
 * <ul>
 *   <li><b>On</b> ({@link #activate}): Wifi-ADB on through the manual toggle path, exactly like the
 *       main tile (the same network semantics: no gate, #245; Keep-Alive re-enables only where the
 *       protection level allows). With a timer the switch-on is the timer's start. Only after the
 *       switch-on went through are Keep-Alive and Webhook Sync set as the profile says, and a
 *       running force mode is ended when the profile has none. A profile with a force mode does
 *       not start it: the tile opens the force dialog with its warnings instead
 *       ({@link KeepADBForceDialog} stays the only way to start it, #763).</li>
 *   <li><b>Off</b> ({@link #deactivate}): an explicit manual off, which ends the timer and the
 *       force mode on its own ({@link KeepADBManualToggle}). Nothing is restored.</li>
 *   <li><b>One active profile</b>: the slot activated last ({@link #KEY_ACTIVE}). It stops being
 *       active the moment Wifi-ADB is off, whatever switched it off ({@link #onWifiAdbOff}, and
 *       {@link #isActive} reads Wifi-ADB itself).</li>
 * </ul>
 * The protection level, trusted and blocked networks are not part of a profile: no existing
 * setting maps to a per-tap change without bypassing the trust model.
 *
 * <p>Storage: plain keys {@code profile_<slot>_<field>} in {@code keepadb_prefs}; the settings
 * backup exports them ({@link KeepADBSettingsBackup}), they hold no secret. The active slot is
 * run-time state and not exported. Part b of #1068 (fixed TCP port per profile) adds a field here.
 */
final class KeepADBProfiles {
    static final int SLOTS = 3;
    /** The active slot (1..{@link #SLOTS}), absent when none is active. Not in the backup. */
    static final String KEY_ACTIVE = "profile_active";
    static final String FIELD_LABEL = "label";
    static final String FIELD_KEEP_ALIVE = "keep_alive";
    static final String FIELD_TIMER = "timer";
    static final String FIELD_FORCE = "force";
    static final String FIELD_WEBHOOK = "webhook";
    /** The stored value of "no timer" / "no force mode". */
    static final String NONE = "none";
    /** Longest name the screen accepts; the tile has little room. */
    static final int MAX_LABEL_LENGTH = 30;

    /** A setting the profile switches on, off, or leaves as it is. */
    enum Choice {
        UNCHANGED("unchanged"), ON("on"), OFF("off");

        final String token;

        Choice(String token) {
            this.token = token;
        }

        static Choice fromToken(String token) {
            for (Choice choice : values()) {
                if (choice.token.equals(token)) return choice;
            }
            return UNCHANGED;
        }
    }

    /** One configured profile. */
    static final class Profile {
        final int slot;
        final String label;
        final Choice keepAlive;
        /** Null: no timer, Wifi-ADB stays on until switched off. */
        final KeepADBTimer.Duration timer;
        /** Null: no force mode, a running one is ended. */
        final KeepADBForceMode.Span force;
        final Choice webhook;

        Profile(int slot, String label, Choice keepAlive, KeepADBTimer.Duration timer,
                KeepADBForceMode.Span force, Choice webhook) {
            this.slot = slot;
            this.label = label;
            this.keepAlive = keepAlive;
            this.timer = timer;
            this.force = force;
            this.webhook = webhook;
        }
    }

    private KeepADBProfiles() {}

    static boolean isValidSlot(int slot) {
        return slot >= 1 && slot <= SLOTS;
    }

    static String key(int slot, String field) {
        return "profile_" + slot + "_" + field;
    }

    /** The profile of {@code slot}, or null while it is not set up (no name). */
    static Profile load(Context context, int slot) {
        if (context == null || !isValidSlot(slot)) return null;
        SharedPreferences prefs = KeepADBPreferences.prefs(context);
        String label = prefs.getString(key(slot, FIELD_LABEL), null);
        if (label == null || label.trim().isEmpty()) return null;
        String timer = prefs.getString(key(slot, FIELD_TIMER), NONE);
        return new Profile(slot, label,
                Choice.fromToken(prefs.getString(key(slot, FIELD_KEEP_ALIVE), null)),
                NONE.equals(timer) ? null : KeepADBTimer.Duration.fromToken(timer),
                KeepADBForceMode.Span.fromToken(prefs.getString(key(slot, FIELD_FORCE), NONE)),
                Choice.fromToken(prefs.getString(key(slot, FIELD_WEBHOOK), null)));
    }

    static int configuredCount(Context context) {
        int count = 0;
        for (int slot = 1; slot <= SLOTS; slot++) {
            if (load(context, slot) != null) count++;
        }
        return count;
    }

    static boolean save(Context context, Profile profile) {
        if (context == null || profile == null || !isValidSlot(profile.slot)
                || profile.label == null || profile.label.trim().isEmpty()) {
            return false;
        }
        int slot = profile.slot;
        return KeepADBPreferences.prefs(context).edit()
                .putString(key(slot, FIELD_LABEL), profile.label.trim())
                .putString(key(slot, FIELD_KEEP_ALIVE), profile.keepAlive.token)
                .putString(key(slot, FIELD_TIMER), profile.timer == null ? NONE : profile.timer.token)
                .putString(key(slot, FIELD_FORCE), profile.force == null ? NONE : profile.force.token)
                .putString(key(slot, FIELD_WEBHOOK), profile.webhook.token)
                .commit();
    }

    /** Removes the profile; Wifi-ADB and every setting stay as they are. */
    static void delete(Context context, int slot) {
        if (context == null || !isValidSlot(slot)) return;
        SharedPreferences prefs = KeepADBPreferences.prefs(context);
        SharedPreferences.Editor editor = prefs.edit();
        for (String field : new String[] {FIELD_LABEL, FIELD_KEEP_ALIVE, FIELD_TIMER, FIELD_FORCE,
                FIELD_WEBHOOK}) {
            editor.remove(key(slot, field));
        }
        if (prefs.getInt(KEY_ACTIVE, 0) == slot) editor.remove(KEY_ACTIVE);
        editor.commit();
    }

    /** The slot activated last, 0 if none. Says nothing about Wifi-ADB; see {@link #isActive}. */
    static int activeSlot(Context context) {
        return context == null ? 0 : KeepADBPreferences.prefs(context).getInt(KEY_ACTIVE, 0);
    }

    /** Whether the profile of {@code slot} is set up, was activated last and Wifi-ADB is on. */
    static boolean isActive(Context context, int slot) {
        if (activeSlot(context) != slot || load(context, slot) == null) return false;
        return Boolean.TRUE.equals(KeepADB.isEnabledOrNull(context, KeepADB.SOURCE_PROFILE))
                || KeepADB.isManualEnablePending();
    }

    /**
     * Wifi-ADB went off by any path: no profile is active any more. A preference write only, so it
     * is safe under the {@link KeepADB} monitor.
     */
    static void onWifiAdbOff(Context context) {
        if (context == null) return;
        SharedPreferences prefs = KeepADBPreferences.prefs(context);
        if (prefs.contains(KEY_ACTIVE)) prefs.edit().remove(KEY_ACTIVE).apply();
    }

    /**
     * Switches Wifi-ADB on with the profile's bundle (see the class comment). The caller handles
     * the unlock gate and the force-mode confirmation. Must not be called under the {@link KeepADB}
     * monitor.
     *
     * @return the result of the switch-on; null when the slot is not set up.
     */
    static KeepADB.ToggleResult activate(Context context, int slot) {
        Profile profile = load(context, slot);
        if (profile == null) return null;
        Context app = context.getApplicationContext();
        KeepADBDiagnostics.event(app, "profile", KeepADB.SOURCE_PROFILE, "activate",
                "slot=" + slot);
        KeepADB.ToggleResult result = profile.timer != null
                ? KeepADBTimer.start(app, profile.timer, KeepADB.SOURCE_PROFILE)
                : KeepADB.setEnabled(app, true, KeepADB.SOURCE_PROFILE);
        if (result == null) result = KeepADB.ToggleResult.WRITE_REJECTED; // timer state not stored
        if (!result.isSuccess()) {
            refresh(app);
            return result;
        }
        if (profile.keepAlive != Choice.UNCHANGED) {
            boolean on = profile.keepAlive == Choice.ON;
            if (KeepADBPreferences.isKeepAliveEnabled(app) != on) {
                KeepADBPreferences.setKeepAliveEnabled(app, on);
            }
        }
        if (profile.webhook != Choice.UNCHANGED) {
            // Without a saved URL this changes nothing (NEEDS_SETUP), as the widget switch does.
            KeepADBWebhookSync.setAutomaticSync(app, profile.webhook == Choice.ON);
        }
        if (profile.force == null) {
            KeepADBForceMode.endNow(app, "profile");
        }
        KeepADBPreferences.prefs(app).edit().putInt(KEY_ACTIVE, slot).apply();
        refresh(app);
        return result;
    }

    /** The explicit off: Wifi-ADB off, which also stops the timer and the force mode. */
    static KeepADB.ToggleResult deactivate(Context context, int slot) {
        Context app = context.getApplicationContext();
        KeepADBDiagnostics.event(app, "profile", KeepADB.SOURCE_PROFILE, "deactivate",
                "slot=" + slot);
        KeepADB.ToggleResult result = KeepADB.setEnabled(app, false, KeepADB.SOURCE_PROFILE);
        if (result.isSuccess()) onWifiAdbOff(app);
        refresh(app);
        return result;
    }

    private static void refresh(Context app) {
        KeepADBService.sync(app);
        KeepADBWidget.refreshAll(app);
        KeepADBEndpointCoordinator.refresh(app);
        KeepADBTileService.requestRefresh(app);
    }
}
