package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.function.Consumer;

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
 * run-time state and not exported.
 *
 * <p>Part b of #1068: the option "fixed TCP port" ({@link #FIELD_FIXED_PORT}, exported) needs the
 * global risk confirmation and a paired key ({@link #isFixedPortAvailable}) plus a one-time
 * confirmation of this profile ({@link #FIELD_FIXED_PORT_CONFIRMED}, never exported or imported).
 * That confirmation names the port, the global confirmation and the consent generation it was
 * given under, so a new port, a revoked global confirmation or a settings import invalidates it. The tile never asks for it; see
 * {@link #requestFixedPort}.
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
    static final String FIELD_FIXED_PORT = "fixed_port";
    /** "port:confirmation id:generation" of the one-time profile confirmation. Not in the backup. */
    static final String FIELD_FIXED_PORT_CONFIRMED = "fixed_port_confirmed";
    /** The fixed-port option is on but this profile's confirmation is missing or outdated. */
    static final String REASON_NOT_CONFIRMED = "PROFILE_NOT_CONFIRMED";
    /**
     * Bumped by every settings import (never reset, not in the backup): a confirmation given in an
     * editor before an import, even one not saved yet, no longer matches afterwards.
     */
    static final String KEY_CONSENT_GENERATION = "profile_fixed_port_consent_generation";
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
        /** Also open the fixed TCP port on "on" (#1068 b). */
        final boolean fixedPort;

        Profile(int slot, String label, Choice keepAlive, KeepADBTimer.Duration timer,
                KeepADBForceMode.Span force, Choice webhook) {
            this(slot, label, keepAlive, timer, force, webhook, false);
        }

        Profile(int slot, String label, Choice keepAlive, KeepADBTimer.Duration timer,
                KeepADBForceMode.Span force, Choice webhook, boolean fixedPort) {
            this.slot = slot;
            this.label = label;
            this.keepAlive = keepAlive;
            this.timer = timer;
            this.force = force;
            this.webhook = webhook;
            this.fixedPort = fixedPort;
        }
    }

    private KeepADBProfiles() {}

    static boolean isValidSlot(int slot) {
        return slot >= 1 && slot <= SLOTS;
    }

    static String key(int slot, String field) {
        return "profile_" + slot + "_" + field;
    }

    /**
     * The one name rule of the screen and the settings import: trimmed, not empty, at most
     * {@link #MAX_LABEL_LENGTH} characters. Returns the trimmed name, or null if it is not valid.
     */
    static String normalizeLabel(String raw) {
        if (raw == null) return null;
        String label = raw.trim();
        return label.isEmpty() || label.length() > MAX_LABEL_LENGTH ? null : label;
    }

    /** The profile of {@code slot}, or null while it is not set up (no valid name). */
    static Profile load(Context context, int slot) {
        if (context == null || !isValidSlot(slot)) return null;
        SharedPreferences prefs = KeepADBPreferences.prefs(context);
        String label = normalizeLabel(prefs.getString(key(slot, FIELD_LABEL), null));
        if (label == null) return null;
        String timer = prefs.getString(key(slot, FIELD_TIMER), NONE);
        return new Profile(slot, label,
                Choice.fromToken(prefs.getString(key(slot, FIELD_KEEP_ALIVE), null)),
                NONE.equals(timer) ? null : KeepADBTimer.Duration.fromToken(timer),
                KeepADBForceMode.Span.fromToken(prefs.getString(key(slot, FIELD_FORCE), NONE)),
                Choice.fromToken(prefs.getString(key(slot, FIELD_WEBHOOK), null)),
                prefs.getBoolean(key(slot, FIELD_FIXED_PORT), false));
    }

    static int configuredCount(Context context) {
        int count = 0;
        for (int slot = 1; slot <= SLOTS; slot++) {
            if (load(context, slot) != null) count++;
        }
        return count;
    }

    static boolean save(Context context, Profile profile) {
        String label = profile == null ? null : normalizeLabel(profile.label);
        if (context == null || label == null || !isValidSlot(profile.slot)) return false;
        int slot = profile.slot;
        SharedPreferences.Editor editor = KeepADBPreferences.prefs(context).edit()
                .putString(key(slot, FIELD_LABEL), label)
                .putString(key(slot, FIELD_KEEP_ALIVE), profile.keepAlive.token)
                .putString(key(slot, FIELD_TIMER), profile.timer == null ? NONE : profile.timer.token)
                .putString(key(slot, FIELD_FORCE), profile.force == null ? NONE : profile.force.token)
                .putString(key(slot, FIELD_WEBHOOK), profile.webhook.token)
                .putBoolean(key(slot, FIELD_FIXED_PORT), profile.fixedPort);
        // Turning the option off forgets the confirmation: turning it on again asks again.
        if (!profile.fixedPort) editor.remove(key(slot, FIELD_FIXED_PORT_CONFIRMED));
        return editor.commit();
    }

    /** Removes the profile; Wifi-ADB and every setting stay as they are. */
    static void delete(Context context, int slot) {
        if (context == null || !isValidSlot(slot)) return;
        SharedPreferences prefs = KeepADBPreferences.prefs(context);
        SharedPreferences.Editor editor = prefs.edit();
        for (String field : new String[] {FIELD_LABEL, FIELD_KEEP_ALIVE, FIELD_TIMER, FIELD_FORCE,
                FIELD_WEBHOOK, FIELD_FIXED_PORT, FIELD_FIXED_PORT_CONFIRMED}) {
            editor.remove(key(slot, field));
        }
        if (prefs.getInt(KEY_ACTIVE, 0) == slot) editor.remove(KEY_ACTIVE);
        editor.commit();
    }

    // ---- Fixed TCP port (#1068 b) ---------------------------------------------------------------

    /** The option can be chosen: the global risk confirmation exists and the key is paired. */
    static boolean isFixedPortAvailable(Context context) {
        return KeepADBPreferences.isFixedPortRiskConfirmed(context)
                && KeepADBPreferences.isFixedPortPaired(context);
    }

    /**
     * What a valid profile confirmation holds right now: the port, the global confirmation and the
     * consent generation.
     */
    static String confirmationToken(Context context) {
        return KeepADBPreferences.getFixedPort(context) + ":"
                + KeepADBPreferences.fixedPortRiskConfirmationId(context) + ":"
                + KeepADBPreferences.prefs(context).getInt(KEY_CONSENT_GENERATION, 0);
    }

    /** Whether {@code slot} holds a confirmation for today's port and global confirmation. */
    static boolean isFixedPortConfirmed(Context context, int slot) {
        if (context == null || !isValidSlot(slot) || !isFixedPortAvailable(context)) return false;
        return confirmationToken(context).equals(KeepADBPreferences.prefs(context)
                .getString(key(slot, FIELD_FIXED_PORT_CONFIRMED), null));
    }

    /** Stores the one-time confirmation of {@code slot}; only while the option is available. */
    static boolean confirmFixedPort(Context context, int slot) {
        if (context == null || !isValidSlot(slot) || !isFixedPortAvailable(context)) return false;
        return KeepADBPreferences.prefs(context).edit()
                .putString(key(slot, FIELD_FIXED_PORT_CONFIRMED), confirmationToken(context))
                .commit();
    }

    /**
     * After the profile went on: asks for the fixed port through the user-action path of
     * {@link KeepADBFixedPort#requestActivation} (watcher first, every policy check, the guard
     * before {@code tcpip:}). Never asks the user anything. Must run on the main thread of the
     * user's tap.
     *
     * @return null when the fixed port was requested (or is not part of the profile); otherwise
     *     why it was not: {@link #REASON_NOT_CONFIRMED} or {@link KeepADBFixedPort#notAllowedReason}.
     */
    static String requestFixedPort(Context context, Profile profile) {
        if (profile == null || !profile.fixedPort) return null;
        Context app = context.getApplicationContext();
        if (!isFixedPortConfirmed(app, profile.slot)) {
            KeepADBDiagnostics.event(app, "profile", KeepADB.SOURCE_PROFILE, "fixed_port_skipped",
                    "slot=" + profile.slot + " reason=not_confirmed");
            // #1152: applyBundle deferred stopping the watcher for profile.fixedPort; sync now.
            KeepADBService.sync(app);
            return REASON_NOT_CONFIRMED;
        }
        if (KeepADBFixedPort.isActive(app)) {
            KeepADBService.sync(app);
            return null;
        }
        String token = KeepADBPreferences.prefs(app)
                .getString(key(profile.slot, FIELD_FIXED_PORT_CONFIRMED), null);
        // #1151: require this profile to remain the active slot until tcpip: goes out (a direct
        // call with no active slot keeps 0 as baseline so switching to another profile still aborts).
        int expectedActiveSlot = activeSlot(app) == 0 ? 0 : profile.slot;
        // Records a refusal itself, so Settings shows the same reason. The guard runs again right
        // before every tcpip: (#1068 b review): an import or a saved "off" meanwhile stops it.
        // Propagate synchronous skip reasons including REASON_NO_WATCHER (#1105).
        String reason = KeepADBFixedPort.requestActivation(app,
                () -> stillConfirmed(app, profile.slot, token, expectedActiveSlot));
        if (KeepADBFixedPort.REASON_NO_WATCHER.equals(reason) && !KeepADBService.shouldRun(app)) {
            // #1152: applyBundle deferred stopping a previously running watcher; stop it directly
            // without calling sync() so #1105's refusal-toast suppression stays intact.
            KeepADBService.stop(app);
        }
        return KeepADBFixedPort.GUARD_REFUSED.equals(reason) ? REASON_NOT_CONFIRMED : reason;
    }

    /** The slot is still active, its option is on, and its stored confirmation matches "on". */
    static boolean stillConfirmed(Context app, int slot, String token) {
        return stillConfirmed(app, slot, token, slot);
    }

    private static boolean stillConfirmed(Context app, int slot, String token,
            int expectedActiveSlot) {
        int currentActive = activeSlot(app);
        boolean activeOk = expectedActiveSlot == 0
                ? (currentActive == 0 || currentActive == slot)
                : currentActive == slot;
        Profile profile = load(app, slot);
        return activeOk && profile != null && profile.fixedPort && token != null
                && isFixedPortConfirmed(app, slot)
                && token.equals(KeepADBPreferences.prefs(app)
                        .getString(key(slot, FIELD_FIXED_PORT_CONFIRMED), null));
    }

    /** The slot activated last, 0 if none. Says nothing about Wifi-ADB; see {@link #isActive}. */
    static int activeSlot(Context context) {
        return context == null ? 0 : KeepADBPreferences.prefs(context).getInt(KEY_ACTIVE, 0);
    }

    /**
     * Whether the profile of {@code slot} is set up, was activated last and Wifi-ADB is on. A
     * confirmed off found here ends the profile for good ({@link #reconcile}).
     */
    static boolean isActive(Context context, int slot) {
        if (activeSlot(context) != slot || load(context, slot) == null) return false;
        return !reconcile(context);
    }

    /**
     * Ends the active profile when Wifi-ADB reads as confirmed off and no "on" is waiting, so a
     * later "on" from another path cannot revive it. Called on every read, at process start and by
     * the content-triggered job while a profile is active (also without Keep-Alive).
     *
     * @return true when no profile is active afterwards because Wifi-ADB is off.
     */
    static boolean reconcile(Context context) {
        if (context == null || activeSlot(context) == 0) return false;
        Boolean on = KeepADB.isEnabledOrNull(context, KeepADB.SOURCE_PROFILE);
        if (Boolean.TRUE.equals(on) || KeepADB.isManualEnablePending()) return false;
        if (on == null) return true; // Unknown: shown inactive, but not forgotten on a failed read.
        onWifiAdbOff(context);
        KeepADBWidgetRefreshJob.cancelIfUnneeded(context);
        return true;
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
     * Switches Wifi-ADB on with the profile's bundle (see the class comment). The bundle, the
     * active marker and {@code settled} with {@link KeepADB.ToggleResult#APPLIED} follow only after
     * the write of exactly this activation went through, also when it was debounced; a rejected,
     * failed or superseded write applies nothing and reports its result instead. The caller handles
     * the unlock gate and the force-mode confirmation. Must not be called under the {@link KeepADB}
     * monitor.
     *
     * @param settled told the final result once (may be null); on the main thread for a debounced
     *     write, at once otherwise
     * @return the immediate result of the switch-on; null when the slot is not set up.
     */
    static KeepADB.ToggleResult activate(Context context, int slot,
            Consumer<KeepADB.ToggleResult> settled) {
        return activate(context, slot, settled, false);
    }

    /**
     * {@link #activate(Context, int, Consumer)} where {@code willRequestFixedPort} tells
     * {@link #applyBundle} that {@code settled} will immediately call {@link #requestFixedPort}
     * on {@code APPLIED}, so a running watcher service is not stopped before the port claims it
     * (#1152).
     */
    static KeepADB.ToggleResult activate(Context context, int slot,
            Consumer<KeepADB.ToggleResult> settled, boolean willRequestFixedPort) {
        Profile profile = load(context, slot);
        if (profile == null) return null;
        Context app = context.getApplicationContext();
        KeepADBDiagnostics.event(app, "profile", KeepADB.SOURCE_PROFILE, "activate",
                "slot=" + slot);
        Consumer<KeepADB.ToggleResult> onResult = result -> {
            if (result == KeepADB.ToggleResult.APPLIED) {
                applyBundle(app, profile, profile.fixedPort && willRequestFixedPort);
            } else {
                KeepADBDiagnostics.event(app, "profile", KeepADB.SOURCE_PROFILE, "not_applied",
                        "slot=" + slot + " result=" + result);
                refresh(app, true);
            }
            if (settled != null) settled.accept(result);
        };
        KeepADB.ToggleResult result = profile.timer != null
                ? KeepADBTimer.start(app, profile.timer, KeepADB.SOURCE_PROFILE, onResult)
                : KeepADB.setEnabled(app, true, KeepADB.SOURCE_PROFILE, null, onResult);
        if (result == null) {
            // The timer state could not be stored: nothing was switched and no result follows.
            result = KeepADB.ToggleResult.WRITE_REJECTED;
            onResult.accept(result);
        }
        return result;
    }

    /** {@link #activate(Context, int, Consumer)} without a listener. */
    static KeepADB.ToggleResult activate(Context context, int slot) {
        return activate(context, slot, null);
    }

    private static void applyBundle(Context app, Profile profile, boolean deferServiceStop) {
        if (profile.timer == null) {
            // Held back until now (KeepADBManualToggle): "on" without a timer means no limit.
            // Retired without its end: a due expiry must not switch this fresh "on" off again.
            KeepADBTimer.retireAfterManualOn(app, KeepADB.SOURCE_PROFILE);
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
        KeepADBPreferences.prefs(app).edit().putInt(KEY_ACTIVE, profile.slot).apply();
        // #1151: switching to a profile without the fixed TCP port closes any open fixed port
        // (KEY_ACTIVE is already updated above so any in-flight activation aborts immediately).
        if (!profile.fixedPort) {
            KeepADBFixedPort.requestTeardown(app, KeepADB.SOURCE_PROFILE);
        }
        // Watches adb_wifi_enabled while the profile is active, also without Keep-Alive.
        KeepADBWidgetRefreshJob.schedule(app);
        refresh(app, !deferServiceStop);
    }

    /** The explicit off: Wifi-ADB off, which also stops the timer and the force mode. */
    static KeepADB.ToggleResult deactivate(Context context, int slot) {
        Context app = context.getApplicationContext();
        KeepADBDiagnostics.event(app, "profile", KeepADB.SOURCE_PROFILE, "deactivate",
                "slot=" + slot);
        KeepADB.ToggleResult result = KeepADB.setEnabled(app, false, KeepADB.SOURCE_PROFILE);
        if (result.isSuccess()) {
            onWifiAdbOff(app);
            KeepADBWidgetRefreshJob.cancelIfUnneeded(app);
        }
        refresh(app, true);
        return result;
    }

    private static void refresh(Context app, boolean allowServiceStop) {
        // #1152: when the caller is about to request the fixed port, do not tear down a running
        // watcher service first (Android 14+ would refuse restarting it from the tile background).
        if (allowServiceStop || KeepADBService.shouldRun(app)) {
            KeepADBService.sync(app);
        }
        KeepADBWidget.refreshAll(app);
        KeepADBEndpointCoordinator.refresh(app);
        KeepADBTileService.requestRefresh(app);
    }
}
