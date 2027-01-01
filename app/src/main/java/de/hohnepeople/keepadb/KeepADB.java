package de.hohnepeople.keepadb;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Process;
import android.util.Log;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Reads and writes Android's "Wireless debugging" switch (Settings.Global.adb_wifi_enabled).
 *
 * <p>#248: this class is now purely the Android-facing orchestrator. Every decision about
 * <em>what</em> should happen -- user intent, generation tokens, debounce timing -- lives in the
 * framework-free {@link KeepADBToggleState}; every <em>effect</em> goes through one of three
 * explicit boundaries: {@link KeepADBSettingsGateway} for Settings.Global, {@link KeepADBScheduler}
 * for delay/thread/clock, and {@link KeepADBSurfaceRefresher} for the service/notification/widget
 * fan-out. What remains here is the glue that ties a decision to its effects: permission checks,
 * the persisted last-intent preference, diagnostics, and the locking that keeps a decision and the
 * write it authorizes atomic.
 */
final class KeepADB {
    private static final String TAG = "KeepADB";

    // Kept on KeepADB as the public names callers and tests already use; the values (and the
    // reasoning behind them) live with the state machine that applies them.
    static final long TOGGLE_COOLDOWN_MS = KeepADBToggleState.TOGGLE_COOLDOWN_MS;
    static final long MANUAL_REENABLE_GAP_MS = KeepADBToggleState.MANUAL_REENABLE_GAP_MS;
    static final long RECOVERY_PULSE_OFF_MS = KeepADBToggleState.RECOVERY_PULSE_OFF_MS;

    // #248: static mutable state is down to four slots -- one decision core plus the three
    // effect boundaries -- from the previous four loose state fields plus two collaborators.
    // Their lifecycle is deliberately process-wide and explicitly justified: KeepADB is reached
    // from a tile service, an app widget receiver, a boot receiver, a foreground service and two
    // activities, i.e. from several independently created Android components that must agree on
    // one debounce window and one generation-token sequence. There is no instance any of them
    // could share instead, so the toggle state is process-scoped by necessity, not by habit; it
    // is reset wholesale by resetForTesting(). The three boundaries are swapped only by tests.
    private static volatile KeepADBSettingsGateway gateway = new KeepADBAndroidSettingsGateway();
    private static volatile KeepADBScheduler scheduler = new KeepADBAndroidScheduler();
    private static volatile KeepADBSurfaceRefresher surfaces = new KeepADBAndroidSurfaceRefresher();
    private static final KeepADBToggleState state = new KeepADBToggleState();
    // #496: bounds automatic re-enable attempts after a write that was accepted but whose
    // readback never reflected it (the untrusted/unconfirmed Wireless Debugging pairing dialog
    // case). See KeepADBRecoveryBackoff's own javadoc for the full policy.
    private static final KeepADBRecoveryBackoff recoveryBackoff = new KeepADBRecoveryBackoff();

    static void setGatewayForTesting(KeepADBSettingsGateway testGateway) {
        gateway = testGateway;
    }

    static void setSchedulerForTesting(KeepADBScheduler testScheduler) {
        scheduler = testScheduler;
    }

    static void setSurfaceRefresherForTesting(KeepADBSurfaceRefresher testSurfaces) {
        surfaces = testSurfaces;
    }

    /**
     * #1052: the debounced toggle waiting for its window, or null. Its fields always move
     * together, so they live in one immutable value; set, replaced and cleared under the class
     * lock only.
     */
    private static final class PendingToggle {
        /** The scheduled {@code applyNow} call. */
        final Runnable runnable;
        /**
         * #776: the last-intent value that was actually in force before the pending (debounced)
         * intent chain started. A newer setEnabled() that supersedes a still-pending predecessor
         * must roll back to this value, not to the predecessor's own never-applied intent that
         * setEnabled() has already persisted.
         */
        final boolean baselineLastDesiredOn;
        /** #776: the token of the newest intent in that chain. */
        final long baselineToken;
        /**
         * #780: whether it carries a direct user action (always a re-enable tap in the
         * MANUAL_REENABLE_GAP_MS window; a manual disable is never pending).
         */
        final boolean manual;
        /** #1013: its direction. */
        final boolean on;
        /** #1068: told the final result of this intent, or null. */
        final Consumer<ToggleResult> settled;

        PendingToggle(Runnable runnable, boolean baselineLastDesiredOn, long baselineToken,
                boolean manual, boolean on, Consumer<ToggleResult> settled) {
            this.runnable = runnable;
            this.baselineLastDesiredOn = baselineLastDesiredOn;
            this.baselineToken = baselineToken;
            this.manual = manual;
            this.on = on;
            this.settled = settled;
        }
    }

    private static PendingToggle pendingToggle;
    // #1022: counts the explicit user decisions setEnabled() accepted (manual sources except the
    // self-pairing cleanup, so a Keep-Alive pulse, a timer expiry or that cleanup does not count). An unlock continuation captures it at
    // its tap and acts only while it is unchanged. Read and written under the class lock.
    private static long explicitIntentGeneration;
    // #500: the delayed "did the accepted write actually stick?" check for the automatic enable
    // path. Deliberately separate from pendingToggle, which drives the debounce window and
    // the surfaces' "switching…" indicator; this one changes no state a surface renders.
    private static Runnable pendingBackoffConfirmationRunnable;
    // #1177: intent token of the recovery pulse currently in flight (0 when idle), guarded by
    // KeepADB.class so ContentObserver ignores the transient off-stage drop.
    private static long activePulseToken;
    // #1457: the newest manual "on" that would end a running timer but read back as off; null once
    // decided, or once a newer decision took effect (cancelUnconfirmedOn()). Under the class lock.
    private static UnconfirmedOn unconfirmedOn;

    /**
     * #1457: an accepted manual "on" whose readback shows off. Some devices apply the write late, so
     * the running timer is only ended once a second look after {@link
     * KeepADBRecoveryBackoff#SUCCESS_CONFIRMATION_MS} does not show off any more.
     */
    private static final class UnconfirmedOn implements Runnable {
        final Context appContext;
        final String source;
        /** {@link KeepADBTimer#storedGeneration} of the timer it would end, never a newer one. */
        final long timerGeneration;

        UnconfirmedOn(Context appContext, String source, long timerGeneration) {
            this.appContext = appContext;
            this.source = source;
            this.timerGeneration = timerGeneration;
        }

        @Override
        public void run() {
            boolean tookEffect;
            synchronized (KeepADB.class) {
                if (unconfirmedOn != this) return;
                unconfirmedOn = null;
                // A pulse only starts on a value seen on.
                Boolean actual = isRecoveryPulseActive() ? Boolean.TRUE
                        : isEnabledOrNull(appContext, source);
                tookEffect = !Boolean.FALSE.equals(actual); // Unreadable is no confirmed off.
                // #1446: only an "on" that is seen starts a new session.
                if (Boolean.TRUE.equals(actual)) KeepADBSessionEnd.clear(appContext);
                KeepADBDiagnostics.event(appContext, diagnosticEventName(source), source,
                        tookEffect ? "success" : "state_mismatch",
                        "stage=manual_confirmation afterMs="
                                + KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS);
            }
            // Outside the lock: both refresh surfaces.
            if (!tookEffect
                    || !KeepADBTimer.retireAfterLateOn(appContext, source, timerGeneration)) {
                KeepADBTimer.finishIfExpired(appContext); // A deadline that waited for this verdict.
            }
        }
    }

    // #310: source strings whose caller is a direct, explicit user action. Everything else is
    // treated as automatic, so an unrecognized/new source keeps today's conservative behavior
    // (debounced, never written straight away) instead of silently gaining an instant write.
    static final String SOURCE_APP = "app";
    static final String SOURCE_TILE = "tile";
    static final String SOURCE_WIDGET = "widget";
    static final String SOURCE_NOTIFICATION = "notification";
    /** #954: the "Toggle Wifi-ADB" launcher shortcut; a direct tap, like the tile and the widget. */
    static final String SOURCE_SHORTCUT = "shortcut";
    /**
     * #446: the user tapped "allow" on the untrusted-network prompt; #470: the user tapped the
     * main screen's per-access-point trust button, which triggers the exact same immediate
     * connection attempt via {@link KeepADBReceiver#trustBssidAndAttemptConnect}. Manual, like
     * every other direct trust decision: it must write immediately instead of being debounced
     * like the automatic Keep-Alive paths it unblocks.
     */
    static final String SOURCE_NETWORK_TRUST_PROMPT = "network_trust_prompt";
    /**
     * #962: the user granted the system permission on the phone itself and had switched Wifi-ADB
     * on only for that; it is switched off again as the last act of what they started. Manual:
     * it writes at once, so the result can be read back and reported.
     */
    static final String SOURCE_SELF_PAIRING = "self_pairing";
    /**
     * #1000: the switch-on of a Wifi-ADB timer start. Manual (the user started it, it writes at
     * once) and the one manual source that does not end a running timer.
     */
    static final String SOURCE_TIMER = "timer";
    /**
     * #1000: the switch-off when a timer's time is up. Automatic (debounced like every automatic
     * path), but it records "off" as the last explicit intent like every write does, so Keep-Alive
     * does not bring Wifi-ADB back afterwards.
     */
    static final String SOURCE_TIMER_EXPIRY = "timer_expiry";
    /**
     * #998: a request of the automation interface ({@link KeepADBAutomation}). Manual: an
     * automation "on" or "off" is the user's intent, written at once, and Keep-Alive respects it.
     * Unlike a tap it never exempts the current Wi-Fi from the network protection.
     */
    static final String SOURCE_AUTOMATION = "automation";
    /**
     * #1068: a profile switch tile ({@link KeepADBProfiles}). A direct tap like the main tile,
     * with exactly its semantics (no gate, the same untrusted-network exemption, #864).
     */
    static final String SOURCE_PROFILE = "profile";

    private static final Set<String> MANUAL_SOURCES = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList(SOURCE_APP, SOURCE_TILE, SOURCE_WIDGET, SOURCE_NOTIFICATION,
                    SOURCE_SHORTCUT, SOURCE_NETWORK_TRUST_PROMPT, SOURCE_SELF_PAIRING,
                    SOURCE_TIMER, SOURCE_AUTOMATION, SOURCE_PROFILE)));

    /** True for the sources that represent a direct user action rather than an automatic one. */
    static boolean isManualSource(String source) {
        return MANUAL_SOURCES.contains(source);
    }

    /**
     * Caller-supplied re-check evaluated immediately before an automatic enable actually writes
     * (#310). It exists so the toggle facade can revalidate a delayed intent without knowing
     * <em>what</em> makes it valid: the Keep-Alive setting and the trusted-network allowlist stay
     * with the call sites that own that policy (#245), and this class never learns about either.
     * Implementations must not block and must not acquire another lock -- they are invoked while
     * {@code KeepADB.class} is held, together with the write they authorize.
     */
    interface EnableGuard {
        /**
         * False aborts the pending enable with no write and restores the intent that preceded it.
         */
        boolean stillApplies(Context appContext);
    }

    /**
     * Outcome of {@link #setEnabled(Context, boolean, String, EnableGuard)} (#795). It replaces a
     * bare {@code boolean} whose {@code false} used to mean several different things, which made
     * the automatic callers read every failure as "permission missing". The values map onto the
     * {@code reason=} detail of the diagnostics event written at the same point.
     */
    enum ToggleResult {
        /** The write was accepted and recorded. */
        APPLIED,
        /** Debounced: the write is planned and will be applied (or cancelled) later. */
        SCHEDULED,
        /** {@code WRITE_SECURE_SETTINGS} is not granted; nothing was planned or written. */
        PERMISSION_MISSING,
        /** The write was attempted and the platform refused it with a SecurityException. */
        SECURITY_EXCEPTION,
        /** The platform did not accept the write (the gateway returned {@code false}). */
        WRITE_REJECTED,
        /**
         * The write-time guard aborted an automatic enable: the network changed or the
         * preconditions no longer hold. Nothing was written.
         */
        GUARD_ABORTED,
        /** A newer intent superseded this one before it was applied. Nothing was written. */
        SUPERSEDED,
        /**
         * An automatic request was dropped because a manual intent is still pending (#780).
         * Nothing was planned or written.
         */
        MANUAL_INTENT_PENDING;

        /** True if the request went through (applied now, or planned for later). */
        boolean isSuccess() {
            return this == APPLIED || this == SCHEDULED;
        }

        /**
         * True only for the causes that concern the {@code WRITE_SECURE_SETTINGS} grant, i.e. the
         * ones that justify the "permission missing" hint.
         */
        boolean isPermissionFailure() {
            return this == PERMISSION_MISSING || this == SECURITY_EXCEPTION;
        }
    }

    /**
     * Records that the connected Wi-Fi network changed, invalidating every automatic intent that
     * was planned for the previous one. Returns the new generation for diagnostics.
     */
    static synchronized long noteNetworkChanged() {
        // #496: a network change is one of the explicit triggers that reopens the automatic
        // re-enable backoff -- the "unchanged state" cycle it bounds is, by definition, over.
        recoveryBackoff.reset();
        return state.noteNetworkChanged();
    }

    static long currentNetworkGeneration() {
        return state.currentNetworkGeneration();
    }

    /**
     * True while an automatic Keep-Alive enable attempt is currently suppressed by the #496
     * readback-mismatch backoff. Consulted by {@link KeepADBService}'s automatic call sites
     * before scheduling a write -- mirroring how the trusted-network policy already stays at the
     * call site (#245) rather than inside this facade.
     */
    static boolean isAutomaticEnableBackoffBlocked() {
        return recoveryBackoff.isBlocked(scheduler.elapsedRealtimeMs());
    }

    /**
     * A roam can keep the same ConnectivityManager Network (#1122). Compare the Wi-Fi association
     * Android exposes to the app with the one at the last attempt. Masked identities and routine
     * capability updates on the same access point leave the retry window in place.
     */
    static synchronized boolean hasRecoveryAccessPointChanged(Context context) {
        return recoveryBackoff.hasAttemptedBssid()
                && recoveryBackoff.isDifferentAccessPoint(currentRecoveryBssid(context));
    }

    /**
     * #1156: returns the current known BSSID if the recovery backoff is active and the device
     * roamed to a different access point; {@code null} otherwise.
     */
    static synchronized String changedRecoveryAccessPointBssid(Context context) {
        if (!isAutomaticEnableBackoffBlocked() || !recoveryBackoff.hasAttemptedBssid()) {
            return null;
        }
        String current = currentRecoveryBssid(context);
        return recoveryBackoff.isDifferentAccessPoint(current) ? current : null;
    }

    static synchronized boolean isAutomaticEnableBackoffBlockedForCurrentAccessPoint(Context context) {
        return isAutomaticEnableBackoffBlocked() && !hasRecoveryAccessPointChanged(context);
    }

    private static String currentRecoveryBssid(Context context) {
        KeepADBNetworkIdentity identity = KeepADBNetworkIdentity.current(context);
        return identity.isKnown() ? identity.bssid : null;
    }

    /**
     * Reopens the #496 automatic-enable backoff ahead of its fallback timer. Called for every
     * explicit trigger that is not already covered elsewhere: an externally observed successful
     * readback and a fresh app/service instance. (A network change goes through {@link
     * #noteNetworkChanged()}; a manual user action resets it inline in {@link #setEnabled}.)
     */
    static synchronized void resetAutomaticEnableBackoff() {
        recoveryBackoff.reset();
    }

    private KeepADB() {}

    /**
     * The one raw, unguarded read of {@code adb_wifi_enabled} (#582). Every production call site
     * outside this class -- and every other production read inside it, except the readback sites
     * documented at {@link #isEnabledOrNull(Context, String)} -- must go through that wrapper
     * instead, so a platform read restriction (see its javadoc) cannot reach unguarded code.
     * Package-private, not {@code private}: several existing tests deliberately assert against
     * this raw read with a working (non-throwing) fake gateway, e.g. to confirm the real
     * post-write state, and rewriting all of them for a visibility change is out of scope for
     * #582. Production main sources are instead kept honest by a static contract test
     * (KeepADBIsEnabledSingleReadApiContractTest), which greps {@code app/src/main} for a direct
     * call to this method or to {@code gateway.isEnabled(} outside this file and fails the build
     * if one reappears; {@code app/src/test} is deliberately out of that test's scope.
     */
    static boolean isEnabled(Context ctx) {
        return gateway.isEnabled(ctx);
    }

    // #582: at most one "read_failed" diagnostics event per this window, regardless of which of
    // the now much more numerous isEnabledOrNull() call sites hits the restriction -- a
    // persistent OEM read restriction would otherwise be re-logged on every heartbeat tick,
    // content-observer callback and UI refresh (potentially several times a minute), flooding the
    // bounded diagnostics ring buffer/journal with identical entries and pushing out rarer, more
    // useful ones. Logcat (Log.e below) stays unthrottled -- it is not the scarce resource here,
    // mirroring the existing heartbeatEvent()/state_snapshot precedent for the same concern. One
    // shared, time-based gate (rather than one per source) is deliberately simple: the failure
    // mode is the same OEM restriction regardless of caller, so distinguishing sources in the
    // bounded store buys little and a per-source map would need its own testing reset hook.
    private static final long READ_FAILED_DIAGNOSTIC_THROTTLE_MS = 60_000;
    private static volatile long lastReadFailedDiagnosticAtMs = Long.MIN_VALUE / 2;

    /**
     * #1192: from Android 17 (API 37, "ADB Wi-Fi 2.0") the system keeps {@code adb_wifi_enabled} at 1 across
     * Wi-Fi loss and reboot and stops or restarts the listener itself, so 1 means "wanted", not
     * "listening". Before that, losing Wi-Fi reset the setting to 0.
     */
    static boolean systemRestartsWifiAdb() {
        Boolean override = systemRestartsWifiAdbOverrideForTesting;
        return override != null ? override : android.os.Build.VERSION.SDK_INT >= 37;
    }

    /** Test-only (#1192): Robolectric has no API 37 runtime. null in production. */
    static volatile Boolean systemRestartsWifiAdbOverrideForTesting;

    /**
     * Safe wrapper around {@link #isEnabled(Context)} for read paths that must not crash when
     * the platform throws instead of returning a value (#580). AOSP normally permits reading
     * {@code adb_wifi_enabled} without {@code WRITE_SECURE_SETTINGS}, but {@link
     * KeepADBAndroidSettingsGateway}'s own javadoc already flags that an OEM (or a future
     * provider) may impose additional read restrictions and throw {@link SecurityException}
     * anyway -- possibly even while the write permission is granted. Returns {@code null} on
     * failure instead of a boolean so each caller keeps its own semantically correct fallback
     * ({@link State#PERMISSION_MISSING} in {@link #getState}, plain "not enabled" everywhere
     * else) rather than this shared helper guessing one for all of them.
     *
     * <p>#582: this is now the <em>only</em> sanctioned way to read {@code adb_wifi_enabled}
     * anywhere in the app -- every call site that used to read {@link #isEnabled} directly
     * (display surfaces, the foreground service, the recovery pulse, and the
     * post-write readbacks in {@link #applyNow} and {@link #confirmAutomaticAttempt} that #580
     * deliberately left unguarded) now goes through here instead, each with its own
     * context-appropriate null fallback documented at the call site. A failure is recorded via
     * {@link KeepADBDiagnostics}, tagged with the caller-supplied {@code source}, subject to the
     * throttle above.
     */
    static Boolean isEnabledOrNull(Context appContext, String source) {
        try {
            return isEnabled(appContext);
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException reading adb_wifi_enabled", e);
            long now = scheduler.elapsedRealtimeMs();
            if (now - lastReadFailedDiagnosticAtMs >= READ_FAILED_DIAGNOSTIC_THROTTLE_MS) {
                lastReadFailedDiagnosticAtMs = now;
                KeepADBDiagnostics.event(appContext, "read_failed", source, "failed",
                        "reason=security_exception");
            }
            return null;
        }
    }

    static boolean isUserDisabled() {
        return state.isUserDisabled();
    }

    /**
     * Non-consumed counterpart to {@link #isUserDisabled()}: reflects the on/off state of the
     * last explicit {@link #setEnabled} call and is never reset as a side effect of an unrelated
     * {@link #consumeUserDisabled()} read. See the {@code lastDesiredOn} field comment in
     * {@link KeepADBToggleState} for why two independent flags exist.
     */
    static boolean wasLastExplicitIntentOff() {
        return state.wasLastExplicitIntentOff();
    }

    static boolean wasLastExplicitIntentOff(Context ctx) {
        if (ctx == null) return wasLastExplicitIntentOff();
        synchronized (LAST_DESIRED_LOCK) {
            if (!KeepADBPreferences.getLastDesiredOn(ctx.getApplicationContext())) {
                state.forceLastDesiredOn(false);
                return true;
            }
        }
        return state.wasLastExplicitIntentOff();
    }

    /**
     * #1186: guards the persisted last-desired-on preference together with its in-memory copy,
     * so the sync in {@link #wasLastExplicitIntentOff(Context)} cannot overwrite a newer intent
     * with a stale "off". Not the {@code KeepADB} monitor: readers run where taking that monitor
     * can deadlock with {@link KeepADBEndpointCoordinator}. Nothing is called out while it is held.
     */
    private static final Object LAST_DESIRED_LOCK = new Object();

    /**
     * #1186: writes the last-desired-on preference and keeps the memory copy equal. The one other
     * writer is the timer's expiry ({@code KeepADBTimer.finishIfExpired}): it only ever writes
     * "off" in one atomic commit with its own state, and the reader copies "off" into memory.
     */
    private static void persistLastDesiredOn(Context ctx, boolean on) {
        synchronized (LAST_DESIRED_LOCK) {
            KeepADBPreferences.setLastDesiredOn(ctx, on);
            state.forceLastDesiredOn(on);
        }
    }

    /** Undoes the intent of a toggle that was not applied: both memory flags and the preference. */
    private static void restorePreviousIntent(Context appContext, boolean previousLastDesiredOn) {
        state.rollbackIntent(previousLastDesiredOn);
        persistLastDesiredOn(appContext, previousLastDesiredOn);
    }

    /**
     * Records an explicit on/off intent without initiating a toggle write. Used when Keep-Alive
     * is enabled while Wi-Fi is disconnected so the standby service can auto-enable upon reconnect (#312).
     */
    static synchronized void recordExplicitIntent(Context ctx, boolean on) {
        state.forceLastDesiredOn(on);
        if (ctx != null) {
            persistLastDesiredOn(ctx.getApplicationContext(), on);
        }
    }

    /**
     * #1000: the timer's "off" intent, recorded only while its switch-off is still owed, checked
     * under this monitor: a manual "on" settles the obligation before it takes the monitor, so it
     * can never be overwritten by a timer driver that looked a moment earlier.
     *
     * <p>#1013: a debounced automatic "on" still waiting at the deadline is superseded here too
     * (fresh token, runnable dropped). Otherwise, with Wifi-ADB already off and so nothing written
     * by the timer, it would fire with the stored Keep-Alive on and switch Wifi-ADB back on; and a
     * guard abort would roll the intent back to its baseline "on". A pending manual intent or a
     * pending "off" (the timer's own included) is left alone.
     *
     * <p>{@link #applyNow} drops a debounced timer off whose obligation was settled meanwhile and
     * rolls back to its baseline intent (#1014). That rollback is only safe because this method
     * runs before the timer's {@code setEnabled}: the baseline it captures is already "off".
     */
    static synchronized void recordTimerOffIntent(Context ctx) {
        if (ctx == null) return;
        Context appContext = ctx.getApplicationContext();
        if (!KeepADBManualToggle.isTimerOffOwed(appContext)) return;
        if (pendingToggle != null && !pendingToggle.manual && pendingToggle.on) {
            scheduler.removeCallbacks(pendingToggle.runnable);
            pendingToggle = null;
            long token = state.supersedeIntents();
            KeepADBDiagnostics.event(appContext, "toggle_attempt", SOURCE_TIMER_EXPIRY, "superseded",
                    "intentId=" + token + " reason=timer_off_owed");
            surfaces.refreshAll(appContext);
        }
        recordExplicitIntent(appContext, false);
    }

    /**
     * The four operational states plus the one that #318 split out of {@code ENABLED_DISCONNECTED}.
     *
     * <p>Invariant introduced by #318: the {@code ENABLED_*} values mean, and only ever mean, that
     * {@code Settings.Global.adb_wifi_enabled == 1}. Before, {@code ENABLED_DISCONNECTED} was also
     * returned while the setting was {@code 0} and Keep-Alive was merely waiting to switch it back
     * on, which made MainActivity render its main switch as checked ("ON") while wireless debugging
     * was in fact off in the Android system. That case is now {@link #OFF_KEEP_ALIVE_WAITING}: an
     * off state with an explanatory subtext, never an on state.
     *
     * <p>#1445: {@code ENABLED_CONNECTED} means ready: on, Wi-Fi up and the phone's own ADB address
     * found. It is no evidence that a computer is connected, and no text may say so.
     */
    enum State {
        PERMISSION_MISSING,
        OFF,
        // adb_wifi_enabled is 0, but Keep-Alive is on and the last explicit intent was "on", so
        // the standby service will switch it back on once the network allows it (#318).
        OFF_KEEP_ALIVE_WAITING,
        ENABLED_DISCONNECTED,
        ENABLED_CONNECTED
    }

    /**
     * #318: single, shared definition of what a click means, so MainActivity's switch, the quick
     * settings tile and the home screen widget cannot drift apart again. A click always requests
     * the opposite of the <em>real</em> {@code adb_wifi_enabled} value:
     *
     * <ul>
     *     <li>{@code OFF} and {@code OFF_KEEP_ALIVE_WAITING} -&gt; enable now. For the waiting case
     *         this is the deliberate "don't wait for Keep-Alive's own timer" shortcut from #267;
     *         it is now the behavior of all three surfaces instead of the tile alone.</li>
     *     <li>{@code ENABLED_DISCONNECTED} and {@code ENABLED_CONNECTED} -&gt; disable. Wireless
     *         debugging really is on in both, so switching it off is what the surfaces show.</li>
     *     <li>{@code PERMISSION_MISSING} -&gt; the surfaces disable the control instead of
     *         clicking; the value below is irrelevant there.</li>
     * </ul>
     *
     * <p>There is exactly one sanctioned exception, and it is not expressed here: the quick
     * settings tile intercepts {@code ENABLED_DISCONNECTED} before consulting this method and
     * retriggers endpoint discovery instead of disabling (#267, upheld for #318 by explicit user
     * decision). See the comment in {@code KeepADBTileService.onClick()}. Any further divergence
     * belongs in this method, so that it applies to every surface at once.
     */
    static boolean desiredOnForClick(State state) {
        return state == State.OFF || state == State.OFF_KEEP_ALIVE_WAITING;
    }

    /**
     * #1019: what a toggle means right now. Like {@link #desiredOnForClick}, except that a direct
     * user "on" still waiting in its {@link KeepADBToggleState#MANUAL_REENABLE_GAP_MS} window
     * counts as on: {@code adb_wifi_enabled} still reads 0 then, and a second toggle reading only
     * that value would request "on" again instead of cancelling the first one. The surfaces run
     * on the main thread, so a read here and the following {@code setEnabled} are not
     * interleaved with another tap.
     */
    static boolean desiredOnForToggle(State state) {
        return !isManualEnablePending() && desiredOnForClick(state);
    }

    /**
     * #1022: the number of explicit user decisions accepted so far. A tile or shortcut tap that has
     * to wait for an unlock captures it; after the unlock, a changed value means the user decided
     * something newer on another surface (or a second continuation already acted), so the old
     * tap must not act any more.
     */
    static synchronized long explicitIntentGeneration() {
        return explicitIntentGeneration;
    }

    /**
     * #1211 (review): an explicit "off" answered without a toggle (a repeated automation request)
     * is still a newer decision, so it voids every unlock continuation (and, #1457, an "on" that is
     * still unconfirmed) exactly as the toggle would.
     */
    static synchronized void voidUnlockContinuations() {
        ++explicitIntentGeneration;
        cancelUnconfirmedOn();
    }

    /** #1019: a direct user "on" is waiting in its re-enable gap and is still the newest intent. */
    static synchronized boolean isManualEnablePending() {
        return isManualIntentPending() && pendingToggle.on;
    }

    /** #1457: a manual "on" read back as off, and no newer decision took effect since. */
    static synchronized boolean isManualOnUnconfirmed() {
        return unconfirmedOn != null;
    }

    /**
     * #1457: a newer decision about Wifi-ADB or its timer took effect; a rejected or aborted one
     * must not call this. Takes the class lock, so never call it under {@link KeepADBTimer}'s lock.
     */
    static synchronized void cancelUnconfirmedOn() {
        if (unconfirmedOn == null) return;
        scheduler.removeCallbacks(unconfirmedOn);
        unconfirmedOn = null;
    }

    /**
     * #1457: called under the class lock after an applied manual "on" that ends a timer.
     *
     * @return whether the running timer is left to the delayed check of exactly this "on"
     */
    private static boolean awaitConfirmationIfOff(Context appContext, String source,
            boolean confirmedOff) {
        cancelUnconfirmedOn();
        long timerGeneration = confirmedOff ? KeepADBTimer.storedGeneration(appContext)
                : KeepADBTimer.NO_TIMER;
        if (timerGeneration == KeepADBTimer.NO_TIMER) return false;
        unconfirmedOn = new UnconfirmedOn(appContext, source, timerGeneration);
        scheduler.postDelayed(unconfirmedOn, KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS);
        return true;
    }

    /** #1461: any "on", manual or automatic, is still waiting for its write. */
    static synchronized boolean isEnablePending() {
        return pendingToggle != null && pendingToggle.on;
    }

    /**
     * True while a toggle write has been accepted but not yet applied, i.e. during the debounce
     * window of up to {@link #TOGGLE_COOLDOWN_MS}. The surfaces render this as an explicit pending
     * state (#318) instead of showing the stale pre-toggle value with no hint that a write is in
     * flight.
     */
    static synchronized boolean isTogglePending() {
        return pendingToggle != null;
    }

    /**
     * True while a user action (manual source) is waiting in its debounce window and is still the
     * newest intent (#780). An automatic intent must not be planned over it, see {@link
     * #setEnabled(Context, boolean, String, EnableGuard)}. A manual intent already superseded by
     * a recovery pulse does not count: its runnable will only cancel itself. The skip is
     * reported to callers as {@link ToggleResult#MANUAL_INTENT_PENDING} (#795).
     */
    static synchronized boolean isManualIntentPending() {
        return pendingToggle != null && pendingToggle.manual
                && state.isCurrentIntent(pendingToggle.baselineToken);
    }

    static boolean hasPermission(Context ctx) {
        if (ctx == null) return false;
        return ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Android's uid layout: the user id is the uid without its last five digits. */
    private static final int UIDS_PER_USER = 100_000;

    /** The Android user or work profile this app runs in; each has its own grant. */
    static int userId() {
        return Process.myUid() / UIDS_PER_USER;
    }

    /** The package for a {@code pm grant} on a computer, which means user 0 unless told (#1292). */
    static String grantTarget(Context ctx) {
        return grantTarget(ctx.getPackageName(), userId());
    }

    static String grantTarget(String packageName, int userId) {
        return userId == 0 ? packageName : "--user " + userId + " " + packageName;
    }

    static State getState(Context ctx) {
        if (ctx == null) return State.OFF;
        Context appContext = ctx.getApplicationContext();
        if (!hasPermission(appContext)) {
            return State.PERMISSION_MISSING;
        }
        Boolean enabledOrNull = isEnabledOrNull(appContext, "get_state");
        if (enabledOrNull == null) {
            // #580: the permission grant alone does not guarantee a readable value on every
            // OEM -- treat a failed read the same as a missing permission, since that is exactly
            // what it prevents the surfaces from doing (see PERMISSION_MISSING's own javadoc).
            return State.PERMISSION_MISSING;
        }
        boolean enabled = enabledOrNull;
        if (!enabled) {
            // #318: this used to return ENABLED_DISCONNECTED, which claimed wireless debugging was
            // on while the setting read 0. Keep-Alive waiting is a separate dimension, not an
            // on-state; it gets its own value so no surface can render it as "switched on".
            if (KeepADBPreferences.isKeepAliveEffective(appContext) && !wasLastExplicitIntentOff(appContext)) {
                return State.OFF_KEEP_ALIVE_WAITING;
            }
            return State.OFF;
        }
        if (!KeepADBService.isWifiConnected(appContext)) {
            return State.ENABLED_DISCONNECTED;
        }
        if (KeepADBEndpointCoordinator.snapshot().hasEndpoint()) {
            return State.ENABLED_CONNECTED;
        }
        return State.ENABLED_DISCONNECTED;
    }

    /**
     * Toggles Wireless Debugging. Rapid repeated calls from an <em>automatic</em> source within
     * TOGGLE_COOLDOWN_MS are debounced to the latest requested state; manual sources
     * ({@link #isManualSource}) write immediately.
     */
    static ToggleResult setEnabled(Context ctx, boolean on) {
        return setEnabled(ctx, on, "app");
    }

    static ToggleResult setEnabled(Context ctx, boolean on, String source) {
        return setEnabled(ctx, on, source, null);
    }

    /**
     * Toggle variant for automatic enable callers (#310). {@code guard} is re-evaluated
     * immediately before the write -- after any debounce delay -- and aborts the toggle if the
     * conditions that justified it no longer hold. It is only consulted for {@code on == true};
     * a disable is never blocked by it.
     *
     * <p>#780: an <em>automatic</em> call (either direction) made while a manual intent is still
     * waiting in its debounce window ({@link #isManualIntentPending()}) is not planned at all: it
     * returns {@link ToggleResult#MANUAL_INTENT_PENDING}, logs {@code reason=manual_intent_pending}
     * and displaces nothing. The opposite direction is unchanged -- a manual call always
     * supersedes a pending intent.
     *
     * <p>#795: the result tells the failure causes apart ({@link ToggleResult}); only {@link
     * ToggleResult#isPermissionFailure()} is a reason to point the user at the permission grant.
     */
    static ToggleResult setEnabled(Context ctx, boolean on, String source, EnableGuard guard) {
        return setEnabled(ctx, on, source, guard, null);
    }

    /**
     * #1068: {@link #setEnabled(Context, boolean, String, EnableGuard)} that also tells
     * {@code settled} the final result of exactly this intent: at once for every result but
     * {@link ToggleResult#SCHEDULED}, otherwise once the debounced write ran ({@link
     * ToggleResult#APPLIED} or its failure) or a newer intent replaced it ({@link
     * ToggleResult#SUPERSEDED}). Never called under this class's lock.
     */
    static ToggleResult setEnabled(Context ctx, boolean on, String source, EnableGuard guard,
            Consumer<ToggleResult> settled) {
        ToggleResult result = setEnabledInternal(ctx, on, source, guard, settled);
        if (result == ToggleResult.SCHEDULED && on && isManualSource(source)
                && !SOURCE_SELF_PAIRING.equals(source)) {
            // #1176: invalidate stale settlement UI epochs at once without clearing a held claim
            // until the debounced write actually succeeds.
            KeepADBSelfPairCleanup.invalidateEpoch();
        }
        if (settled != null && result != ToggleResult.SCHEDULED) settled.accept(result);
        return result;
    }

    /** {@link #applyNow} and, outside the class lock, the side effects of a manual "on". */
    private static ToggleResult applyWithSideEffects(Context appContext, boolean on, String source,
            long token, long networkGeneration, EnableGuard guard, boolean previousLastDesiredOn) {
        boolean[] timerDeferred = {false};
        ToggleResult result = applyNow(appContext, on, source, token, networkGeneration, guard,
                previousLastDesiredOn, timerDeferred);
        if (result == ToggleResult.APPLIED) {
            runManualOnAppliedSideEffects(appContext, on, source, timerDeferred[0]);
        }
        return result;
    }

    private static void runManualOnAppliedSideEffects(Context appContext, boolean on, String source,
            boolean timerDeferred) {
        if (!on || !isManualSource(source) || SOURCE_SELF_PAIRING.equals(source)) return;
        // #1176: retire running timers and supersede self-pairing cleanup only after the manual
        // "on" write succeeds, outside KeepADB.class's lock (cleanup holds its own lock).
        KeepADBSelfPairCleanup.supersede(appContext);
        KeepADBManualToggle.onManualOnApplied(appContext, source, timerDeferred);
    }

    private static ToggleResult setEnabledInternal(Context ctx, boolean on, String source,
            EnableGuard guard, Consumer<ToggleResult> settled) {
        Context appContext = ctx.getApplicationContext();
        if (!on && isManualSource(source) && !SOURCE_SELF_PAIRING.equals(source)) {
            // #962: the user decided about Wifi-ADB; a pending self-pairing cleanup is void.
            // Before any lock of this class is taken: the cleanup holds its own while it calls in.
            KeepADBSelfPairCleanup.supersede(appContext);
            // #1457: first, so an end the unconfirmed "on" held back is performed as one below. Also
            // right if this off then fails: the timer ends here in any case and owes the off.
            if (KeepADBManualToggle.endsTimer(source)) cancelUnconfirmedOn();
            // #1000: a manual off ends a running timer and the force mode.
            // Same place and reason as above: both refresh surfaces, never under our lock.
            KeepADBManualToggle.onManualToggle(appContext, false, source);
        }
        // #580: this observed value only ever feeds a diagnostics detail string below -- it does
        // not decide anything -- so a failed read is treated as "not enabled" instead of crashing
        // the caller.
        Boolean observedOrNull = isEnabledOrNull(appContext, source);
        boolean observed = observedOrNull != null && observedOrNull;
        if (on && Boolean.FALSE.equals(observedOrNull)) {
            // #1068: a new session starts; an earlier profile is not revived by it (a preference
            // write, before our lock). An activating profile marks itself after its write.
            KeepADBProfiles.onWifiAdbOff(appContext);
        }
        String eventName = diagnosticEventName(source);
        if (!hasPermission(appContext)) {
            KeepADBDiagnostics.event(appContext, eventName, source, "failed",
                    "desired=" + on + " observed=" + observed + " reason=permission_missing");
            return ToggleResult.PERMISSION_MISSING;
        }

        final long token;
        final long delayMs;
        final long networkGeneration;
        final boolean previousLastDesiredOn;
        synchronized (KeepADB.class) {
            if (SOURCE_TIMER_EXPIRY.equals(source) && !KeepADBManualToggle.isTimerOffOwed(appContext)) {
                // #1000 (review): the timer's off is no longer owed (a manual "on" settled it).
                KeepADBDiagnostics.event(appContext, eventName, source, "skipped",
                        "desired=" + on + " observed=" + observed + " reason=timer_off_settled");
                return ToggleResult.SUPERSEDED;
            }
            if (!isManualSource(source) && isManualIntentPending()) {
                // #780: a pending user tap (the re-enable inside its 100 ms teardown gap) must
                // not be displaced by an automatic intent. Taking the intent token would make the
                // tap's applyNow() cancel as newer_intent, and the automatic enable's own guard
                // may then abort as well -- nothing would be written and the tap would be lost.
                // The automatic request is dropped instead; the next automatic trigger decides
                // anew once the tap has been applied, so this never leaves a lasting block.
                KeepADBDiagnostics.event(appContext, eventName, source, "skipped",
                        "desired=" + on + " observed=" + observed + " reason=manual_intent_pending");
                return ToggleResult.MANUAL_INTENT_PENDING;
            }
            if (isManualSource(source)) {
                // #496: a direct user action is the sanctioned way to re-open a blocked
                // automatic path ("manual user actions ... can deliberately trigger a blocked
                // automatic path again"). Reset unconditionally, for both
                // directions -- an explicit off is just as much evidence the user is in control
                // as an explicit on.
                recoveryBackoff.reset();
                // #1022: a newer explicit decision voids every unlock continuation still waiting.
                // The self-pairing cleanup writes like a manual source but is not the user's
                // decision about Wifi-ADB (see KeepADBManualToggle), so it voids nothing.
                if (!SOURCE_SELF_PAIRING.equals(source)) {
                    ++explicitIntentGeneration;
                }
            }
            // #776: with a pending predecessor still the newest intent, the persisted/in-memory
            // last intent is that predecessor's (never applied) value -- inherit the baseline it
            // captured instead. A predecessor already superseded by a pulse is not a chain.
            previousLastDesiredOn = pendingToggle != null
                    && state.isCurrentIntent(pendingToggle.baselineToken)
                    ? pendingToggle.baselineLastDesiredOn
                    : !wasLastExplicitIntentOff(appContext);
            KeepADBToggleState.ToggleDecision decision = state.requestToggle(
                    on, scheduler.elapsedRealtimeMs(), !isManualSource(source));
            token = decision.token;
            delayMs = decision.delayMs;
            networkGeneration = decision.networkGeneration;
            // Persist the requested intent while it is pending; applyNow() rolls it back if the
            // actual Settings.Global write is rejected.
            persistLastDesiredOn(appContext, on);
            if (pendingToggle != null) {
                scheduler.removeCallbacks(pendingToggle.runnable);
                Consumer<ToggleResult> replaced = pendingToggle.settled;
                if (replaced != null) {
                    // #1068: outside our lock; the replaced intent will never be written.
                    scheduler.postDelayed(() -> replaced.accept(ToggleResult.SUPERSEDED), 0);
                }
                pendingToggle = null;
            }
            if (!decision.isImmediate()) {
                Runnable apply = () -> {
                    ToggleResult delayed = applyWithSideEffects(appContext, on, source, token,
                            networkGeneration, guard, previousLastDesiredOn);
                    if (settled != null) settled.accept(delayed); // applyNow released the lock
                };
                pendingToggle = new PendingToggle(apply, previousLastDesiredOn, token,
                        isManualSource(source), on, settled);
                scheduler.postDelayed(apply, delayMs);
            }
        }
        KeepADBDiagnostics.event(appContext, eventName, source,
                delayMs > 0 ? "scheduled" : "accepted",
                "intentId=" + token + " desired=" + on + " observed=" + observed
                        + (delayMs > 0 ? " delayMs=" + delayMs : ""));
        if (delayMs > 0) {
            // #318: make the debounce window visible. Without this the surfaces keep rendering the
            // pre-toggle value for up to TOGGLE_COOLDOWN_MS with no indication that a write is
            // already scheduled; isTogglePending() is what they render, and it is true from here
            // until applyNow() clears the pending runnable.
            surfaces.refreshAll(appContext);
            return ToggleResult.SCHEDULED;
        }
        return applyWithSideEffects(appContext, on, source, token, networkGeneration, guard,
                previousLastDesiredOn);
    }

    /** @param timerDeferred out: #1457, this "on" left the running timer to its delayed check */
    private static synchronized ToggleResult applyNow(Context appContext, boolean on, String source,
            long token, long networkGeneration, EnableGuard guard, boolean previousLastDesiredOn,
            boolean[] timerDeferred) {
        String eventName = diagnosticEventName(source);
        if (!state.isCurrentIntent(token)) {
            KeepADBDiagnostics.event(appContext, eventName, source, "cancelled",
                    "intentId=" + token + " reason=newer_intent");
            // #780: a superseded runnable that is still registered is the one this very intent
            // left behind (a recovery pulse issues a newer token without touching it) -- drop it,
            // or isTogglePending() stays true and the surfaces keep showing "switching..." for
            // good. A runnable registered by a newer setEnabled() carries that intent's own
            // token and must stay: it is still waiting for its window.
            if (pendingToggle != null && pendingToggle.baselineToken == token) {
                pendingToggle = null;
                surfaces.refreshAll(appContext);
            }
            return ToggleResult.SUPERSEDED; // Superseded by a newer toggle intent
        }
        pendingToggle = null;
        if (SOURCE_TIMER_EXPIRY.equals(source) && !KeepADBManualToggle.isTimerOffOwed(appContext)) {
            // #1000 (review): a debounced timer off whose obligation a manual "on" or a readback
            // settled while it waited is dropped, with the intent it replaced. #1014: rolling back
            // to the baseline is safe only because recordTimerOffIntent() runs before the timer's
            // setEnabled(), so that baseline is already "off".
            KeepADBDiagnostics.event(appContext, eventName, source, "cancelled",
                    "intentId=" + token + " reason=timer_off_settled");
            restorePreviousIntent(appContext, previousLastDesiredOn);
            surfaces.refreshAll(appContext);
            return ToggleResult.SUPERSEDED;
        }
        // #310: an automatic enable was authorized under conditions read at planning time, up to
        // TOGGLE_COOLDOWN_MS ago. Re-check them here, inside the same lock as the write they
        // authorize, so a network change or a withdrawn Keep-Alive during the delay cancels the
        // write instead of being written blind. Treated exactly like a superseded intent.
        boolean automaticEnable = on && !isManualSource(source);
        String attemptedBssid = automaticEnable ? currentRecoveryBssid(appContext) : null;
        if (on && guard != null) {
            // #318: unlike a supersession -- where a newer intent is already in flight and will
            // refresh the surfaces itself -- these two abort without any successor. The pending
            // runnable was cleared just above, so without a fan-out the surfaces would keep
            // showing "switching…" indefinitely.
            if (!state.isCurrentNetworkGeneration(networkGeneration)) {
                KeepADBDiagnostics.event(appContext, eventName, source, "cancelled",
                        "intentId=" + token + " reason=network_changed");
                restorePreviousIntent(appContext, previousLastDesiredOn);
                surfaces.refreshAll(appContext);
                return ToggleResult.GUARD_ABORTED;
            }
            // Use the same snapshot for the final backoff check and for recording the attempt.
            if (!guard.stillApplies(appContext)
                    || (automaticEnable && isAutomaticEnableBackoffBlocked()
                            && !recoveryBackoff.isDifferentAccessPoint(attemptedBssid))) {
                KeepADBDiagnostics.event(appContext, eventName, source, "cancelled",
                        "intentId=" + token + " reason=preconditions_changed");
                restorePreviousIntent(appContext, previousLastDesiredOn);
                surfaces.refreshAll(appContext);
                return ToggleResult.GUARD_ABORTED;
            }
        }
        // #1446: an off only ends a session that was on.
        boolean endsSession = !on && Boolean.TRUE.equals(isEnabledOrNull(appContext, source));
        try {
            boolean writeAccepted = gateway.write(appContext, on);
            if (!writeAccepted) {
                // #309: a rejected write is a failure, not a success with a footnote. Recording
                // it as applied would move the debounce anchor and the persisted last-intent to
                // a state the system never actually reached, and returning true would tell the
                // caller (tile, widget, service) the toggle went through.
                KeepADBDiagnostics.event(appContext, eventName, source, "failed",
                        "intentId=" + token + " desired=" + on + " reason=write_rejected");
                restorePreviousIntent(appContext, previousLastDesiredOn);
                // #318: clear the pending indicator the surfaces are showing; a rejected write
                // must end in the real state, not in a pending state that never resolves.
                if (SOURCE_TIMER.equals(source)) {
                    // #1016: a debounced timer start that never came on leaves no timer.
                    KeepADBManualToggle.onTimerStartFailed(appContext, "WRITE_REJECTED");
                }
                surfaces.refreshAll(appContext);
                return ToggleResult.WRITE_REJECTED;
            }
            state.recordApplied(on, scheduler.elapsedRealtimeMs());
            persistLastDesiredOn(appContext, on);
            // #582: this readback used to be the bare isEnabled(), which threw straight into the
            // catch below and made a write that actually succeeded get reported as a permission
            // failure (misleading message, and the automatic-attempt bookkeeping two lines below
            // never ran, so the #496 backoff never engaged and the same failing readback repeated
            // every heartbeat). An unconfirmed readback here is "not confirmed", not "off" or
            // "failed" -- the write itself is already committed by this point.
            Boolean actualOrNull = isEnabledOrNull(appContext, source);
            boolean actualConfirmed = actualOrNull != null;
            boolean actual = actualConfirmed && actualOrNull;
            KeepADBDiagnostics.event(appContext, eventName, source,
                    actualConfirmed && actual == on ? "success" : "state_mismatch",
                    "intentId=" + token + " desired=" + on + " actual=" + actual
                            + " writeAccepted=" + writeAccepted
                            + (actualConfirmed ? "" : " actualUnknown=true"));
            // #496/#500: an accepted write whose value does not actually stick is exactly the
            // failure mode the backoff bounds -- but only for the automatic enable path it was
            // built for. Manual sources already reset the backoff unconditionally above, and a
            // disable is not part of the re-enable loop this guards against. Note that `actual`
            // above is deliberately *not* what decides success here: see
            // KeepADBRecoveryBackoff#SUCCESS_CONFIRMATION_MS.
            if (automaticEnable) {
                recordAutomaticAttemptAndScheduleConfirmation(appContext, source, token,
                        attemptedBssid);
            }
            if (isManualSource(source)) {
                // #864: a manual enable on this Wi-Fi exempts it from the untrusted-network
                // shutdown until the network changes; a manual disable ends the exemption.
                // #880: an enable the readback shows as off created no session, so it exempts
                // nothing -- a later enable in Android's settings must not inherit it. An
                // unreadable readback is not a confirmed off and keeps the exemption.
                boolean confirmedOff = actualConfirmed && !actual;
                // #998: an automation "on" passed the network protection instead of overriding
                // it, so it neither records nor touches an exemption; its "off" still ends one.
                if (!on || !SOURCE_AUTOMATION.equals(source)) {
                    KeepADBUntrustedShutdown.onManualToggleApplied(appContext, on && !confirmedOff);
                }
                if (on && KeepADBManualToggle.endsTimer(source)) {
                    timerDeferred[0] = awaitConfirmationIfOff(appContext, source, confirmedOff);
                } else if (SOURCE_TIMER.equals(source) || KeepADBManualToggle.endsTimer(source)) {
                    cancelUnconfirmedOn(); // A new timer, or an off.
                }
            }
            // Before the timer settles its outstanding off below, which forgets whose off it was.
            KeepADBSessionEnd.onWriteApplied(appContext, on, source, endsSession, actualOrNull);
            if (isManualSource(source) || SOURCE_TIMER_EXPIRY.equals(source)) {
                // #1000: a manual "on", or an "off" the readback shows (manual or the timer's own,
                // also when it was debounced), settles a timer's outstanding switch-off. #1178: an
                // accepted timer-expiry off write with an unreadable readback also settles it. A
                // preference write only, safe under this lock.
                boolean acceptedTimerOffWithoutReadback = !actualConfirmed && !on
                        && SOURCE_TIMER_EXPIRY.equals(source);
                KeepADBManualToggle.onWriteApplied(appContext, source, on,
                        (actualConfirmed && !actual) || acceptedTimerOffWithoutReadback);
                if (acceptedTimerOffWithoutReadback) {
                    KeepADBDiagnostics.event(appContext, "timer", "timer", "shutdown_settled",
                            "reason=write_accepted_readback_unreadable");
                }
            }
            if (!on) {
                // #1069: tcpip:<port> outlives adb_wifi_enabled=0, so every accepted off from any
                // surface (and the timer's) closes the fixed port too. Only queues work on the
                // fixed-port executor; it never calls back into this class under our lock.
                KeepADBFixedPort.requestTeardown(appContext, source);
                // #1068: Wifi-ADB is off, so no profile is active any more. A preference write.
                KeepADBProfiles.onWifiAdbOff(appContext);
            }
            surfaces.refreshAll(appContext);
            return ToggleResult.APPLIED;
        } catch (SecurityException e) {
            Log.e(TAG, "Missing WRITE_SECURE_SETTINGS when applying toggle", e);
            KeepADBDiagnostics.event(appContext, eventName, source, "failed",
                    "intentId=" + token + " reason=security_exception");
            restorePreviousIntent(appContext, previousLastDesiredOn);
            if (SOURCE_TIMER.equals(source)) {
                KeepADBManualToggle.onTimerStartFailed(appContext, "SECURITY_EXCEPTION"); // #1016
            }
            surfaces.refreshAll(appContext); // #318: never leave the surfaces stuck in pending.
            return ToggleResult.SECURITY_EXCEPTION;
        }
    }

    /**
     * #864: the OFF write of the untrusted-network shutdown policy. Unlike {@link #setEnabled} it
     * records no intent: the user's last explicit intent stays "on", so Keep-Alive is neither
     * stopped nor treated as switched off by the user, and re-enables once the network is trusted
     * again. {@code guard} re-checks the whole policy inside the lock, immediately before the
     * write, so a stale trigger cannot switch off a session that has become legitimate meanwhile.
     * While any toggle intent is still pending nothing is written: that intent is newer evidence,
     * and the next trigger decides again.
     */
    static synchronized ToggleResult applyPolicyOff(Context ctx, String source, EnableGuard guard) {
        Context appContext = ctx.getApplicationContext();
        if (!hasPermission(appContext)) {
            KeepADBDiagnostics.event(appContext, "policy_off", source, "failed",
                    "reason=permission_missing");
            return ToggleResult.PERMISSION_MISSING;
        }
        if (pendingToggle != null) {
            KeepADBDiagnostics.event(appContext, "policy_off", source, "skipped",
                    "reason=toggle_pending");
            return pendingToggle.manual ? ToggleResult.MANUAL_INTENT_PENDING : ToggleResult.SUPERSEDED;
        }
        if (guard != null && !guard.stillApplies(appContext)) {
            KeepADBDiagnostics.event(appContext, "policy_off", source, "cancelled",
                    "reason=preconditions_changed");
            return ToggleResult.GUARD_ABORTED;
        }
        try {
            if (!gateway.write(appContext, false)) {
                KeepADBDiagnostics.event(appContext, "policy_off", source, "failed",
                        "reason=write_rejected");
                return ToggleResult.WRITE_REJECTED;
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Missing WRITE_SECURE_SETTINGS when applying policy off", e);
            KeepADBDiagnostics.event(appContext, "policy_off", source, "failed",
                    "reason=security_exception");
            return ToggleResult.SECURITY_EXCEPTION;
        }
        // #1069: the network policy's off closes the fixed port as well; only queues work.
        KeepADBFixedPort.requestTeardown(appContext, source);
        KeepADBProfiles.onWifiAdbOff(appContext); // #1068: a preference write only.
        Boolean actualOrNull = isEnabledOrNull(appContext, source);
        KeepADBDiagnostics.event(appContext, "policy_off", source,
                Boolean.FALSE.equals(actualOrNull) ? "success" : "state_mismatch",
                "actual=" + actualOrNull);
        if (Boolean.FALSE.equals(actualOrNull)) {
            KeepADBSessionEnd.record(appContext, KeepADBSessionEnd.Reason.NETWORK_PROTECTION);
        }
        surfaces.refreshAll(appContext);
        // Only a readback that confirms "off" counts: an accepted write that still reads as on, or
        // whose state cannot be read, must be reported as a failure, never as "turned off".
        return Boolean.FALSE.equals(actualOrNull) ? ToggleResult.APPLIED : ToggleResult.WRITE_REJECTED;
    }

    /**
     * Books an accepted automatic enable as one attempt and schedules its delayed verdict (#500).
     * Called while {@code KeepADB.class} is held, immediately after the write.
     *
     * <p>Why delayed: the readback taken right after the write is worthless as evidence. Android
     * accepts {@code adb_wifi_enabled=1} and serves it back as 1 even on a network whose Wireless
     * Debugging pairing dialog was never confirmed, and only reverts it to 0 a moment later. The
     * previous version booked that first read as a success and reset the backoff before the revert
     * arrived -- so the ContentObserver saw the revert as a brand new, unblocked cycle and started
     * the next attempt, 186 times in 72 seconds on the device test for #500. The attempt is
     * therefore booked unconditionally (blocking further automatic attempts straight away) and
     * only a value that is still on after {@link KeepADBRecoveryBackoff#SUCCESS_CONFIRMATION_MS}
     * releases the block.
     */
    private static void recordAutomaticAttemptAndScheduleConfirmation(Context appContext,
            String source, long token, String attemptedBssid) {
        if (recoveryBackoff.recordAttempt(scheduler.elapsedRealtimeMs(), attemptedBssid)) {
            KeepADBDiagnostics.event(appContext, "wifi_change", source,
                    "access_point_changed", "reason=recovery_window_reopened");
        }
        if (pendingBackoffConfirmationRunnable != null) {
            scheduler.removeCallbacks(pendingBackoffConfirmationRunnable);
        }
        Runnable confirmation = new Runnable() {
            @Override
            public void run() {
                confirmAutomaticAttempt(appContext, source, token, this);
            }
        };
        pendingBackoffConfirmationRunnable = confirmation;
        scheduler.postDelayed(confirmation, KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS);
    }

    private static synchronized void confirmAutomaticAttempt(Context appContext, String source,
            long token, Runnable self) {
        if (pendingBackoffConfirmationRunnable != self) {
            return; // Superseded by a newer attempt's confirmation.
        }
        pendingBackoffConfirmationRunnable = null;
        if (!recoveryBackoff.isAwaitingConfirmation()) {
            return; // Already resolved by an explicit trigger (manual action, network change, ...).
        }
        // #582: this ran as the bare isEnabled() before, uncaught -- and this callback fires from
        // a scheduler.postDelayed() runnable, i.e. on the main looper in production, so an OEM
        // read restriction here used to crash the app outright. An unconfirmed readback is
        // treated exactly like "still off": recordUnconfirmed() only clears the "awaiting" marker
        // and leaves the existing #496/#536 backoff window in place, so a persistent restriction
        // settles into that window's steady cadence (2 then capped at 5 minutes) instead of
        // retrying faster, and confirmSuccess() is only ever called on a positively known "on".
        Boolean stillOnOrNull = isEnabledOrNull(appContext, source);
        boolean stillOn = stillOnOrNull != null && stillOnOrNull;
        if (stillOnOrNull != null && stillOn) {
            recoveryBackoff.confirmSuccess();
        } else {
            recoveryBackoff.recordUnconfirmed();
        }
        KeepADBDiagnostics.event(appContext, diagnosticEventName(source), source,
                stillOn ? "success" : "state_mismatch",
                "intentId=" + token + " stage=confirmation actual=" + stillOn
                        + " afterMs=" + KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS
                        + (stillOnOrNull == null ? " actualUnknown=true" : ""));
    }

    /**
     * An "on" readback observed outside our own in-flight attempt -- the ContentObserver's signal
     * that the user confirmed Android's pairing dialog or switched Wireless Debugging on
     * elsewhere. Unlike {@link #resetAutomaticEnableBackoff()} this deliberately does nothing
     * while one of our own automatic attempts is still awaiting its verdict: the transient "on"
     * that an accepted-then-reverted write produces is not evidence of success (#500).
     */
    static synchronized void noteObservedEnabled(Context context) {
        recoveryBackoff.noteObservedEnabled();
        dropSessionEndWhileOn(context);
    }

    /**
     * #1446: Wifi-ADB was seen on, so the reason of an earlier off is over. Reads the setting again
     * under the lock: an off written since the caller looked keeps its own reason.
     */
    static void dropSessionEndWhileOn(Context context) {
        if (KeepADBSessionEnd.get(context) == null
                || !Boolean.TRUE.equals(isEnabledOrNull(context, "session_end"))) return;
        synchronized (KeepADB.class) {
            if (Boolean.TRUE.equals(isEnabledOrNull(context, "session_end"))) {
                KeepADBSessionEnd.clear(context);
            }
        }
    }

    private static String diagnosticEventName(String source) {
        return "content_observer".equals(source) || "keep_alive_check".equals(source)
                ? "recovery_attempt" : "toggle_attempt";
    }

    /**
     * Runs a recovery pulse (OFF -> PAUSE -> ON) in a controlled manner.
     * Aborts if the user manually turns it off during the pulse.
     */
    /** #1052: what one locked stage of the recovery pulse did. */
    private static final class PulseStage {
        static final PulseStage CANCELLED = new PulseStage(true, false, false, false, null);

        /** A newer user intent or a changed precondition stopped the stage before its write. */
        final boolean cancelled;
        /** The write or its readback threw: the grant is lost (STATE-03, #572). */
        final boolean securityException;
        /** The write was not accepted (also true after a security exception). */
        final boolean rejected;
        /** The value read back right after the write. */
        final boolean actual;
        /** #1458: what the network protection that kept the pulse off has to say, or null. */
        final Consumer<BooleanSupplier> notice;

        private PulseStage(boolean cancelled, boolean securityException, boolean rejected,
                boolean actual, Consumer<BooleanSupplier> notice) {
            this.cancelled = cancelled;
            this.securityException = securityException;
            this.rejected = rejected;
            this.actual = actual;
            this.notice = notice;
        }
    }

    /**
     * #1052: one stage of the recovery pulse, writing {@code on}. #309: the guards are re-checked
     * <em>inside</em> the same lock that covers the write they authorize. Checking outside (or, as
     * once, not at all for the disable stage) leaves a window in which a manual toggle lands
     * between the decision and the write, so a superseded pulse would overwrite a newer explicit
     * user intent. A cancellation is logged here; the caller handles every other outcome.
     *
     * <p>STATE-01 (#572): a cancelled enable stage comes after the disable stage already wrote
     * off, so the surfaces drop the stale on state -- still inside the lock, as before #1052.
     */
    private static PulseStage runPulseStage(Context appContext, long pulseToken, EnableGuard guard,
            boolean on) {
        String stage = on ? "enable" : "disable";
        synchronized (KeepADB.class) {
            if (pulseSuperseded(appContext, pulseToken)) {
                logPulseCancelled(appContext, pulseToken, stage, "newer_user_intent");
                if (on) surfaces.refreshAll(appContext);
                return PulseStage.CANCELLED;
            }
            // #1255: a timer whose deadline passed during the pause has an end still to perform,
            // a "manual off" not written yet. Checked before the Android 17 restore below, which
            // would otherwise write on past the deadline. Pure prefs reads, safe under this lock.
            if (on && (KeepADBTimer.isExpiryPending(appContext)
                    || KeepADBTimer.isShutdownPending(appContext))) {
                logPulseCancelled(appContext, pulseToken, stage, "timer_expired");
                surfaces.refreshAll(appContext);
                return PulseStage.CANCELLED;
            }
            if (!guardStillApplies(guard, appContext)) {
                // #1197: on Android 17 the system itself restarts Wifi-ADB on the next Wi-Fi
                // while the setting is on, so the enable stage restores the pre-pulse value
                // instead of leaving it off with nothing to bring it back. A newer explicit
                // "off" was already ruled out by pulseSuperseded() above.
                if (!on || !systemRestartsWifiAdb()) {
                    logPulseCancelled(appContext, pulseToken, stage, "preconditions_changed");
                    if (on) surfaces.refreshAll(appContext);
                    return PulseStage.CANCELLED;
                }
                // #1458: never in a network that allows no automatic "on", not even until the
                // shutdown gets to it. Keep-Alive switches on again in the next trusted network.
                Consumer<BooleanSupplier> notice =
                        KeepADBUntrustedShutdown.keepPulseOff(appContext);
                if (notice != null) {
                    logPulseCancelled(appContext, pulseToken, stage, "network_not_allowed");
                    surfaces.refreshAll(appContext);
                    return new PulseStage(true, false, false, false, notice);
                }
                Log.i(TAG, "Recovery pulse: preconditions changed, restoring the pre-pulse state");
                KeepADBDiagnostics.event(appContext, "recovery_attempt", "endpoint", "restore",
                        "intentId=" + pulseToken + " stage=enable reason=preconditions_changed");
            }
            // #1192: Keep-Alive may have been turned off since the pulse was queued. Only the
            // disable stage checks this: a pulse that already wrote off must still restore.
            if (!on && !KeepADBEndpointCoordinator.recoveryPulseAllowed(appContext)) {
                logPulseCancelled(appContext, pulseToken, stage, "system_restarts_wifi_adb");
                return PulseStage.CANCELLED;
            }
            try {
                boolean rejected = !gateway.write(appContext, on);
                state.recordAppliedTime(scheduler.elapsedRealtimeMs());
                // #582: deliberately the bare isEnabled() -- unlike the two reads before the pulse
                // starts, this one sits inside the write's own SecurityException catch right
                // below, so a read restriction here cannot crash; it lands on securityException,
                // which shows the permission-missing hint (STATE-03/#572), matching the "readback
                // unknown" fallback without touching the write path.
                boolean actual = isEnabled(appContext);
                return new PulseStage(false, false, rejected, actual, null);
            } catch (SecurityException e) {
                return new PulseStage(false, true, true, false, null);
            }
        }
    }

    static void performRecoveryPulse(Context ctx) {
        performRecoveryPulse(ctx, null);
    }

    static void performRecoveryPulse(Context ctx, EnableGuard guard) {
        Context appContext = ctx.getApplicationContext();
        // #582: these two reads (unlike the mid-pulse disable/enable readbacks further down,
        // which already sit inside the write's own SecurityException catch) used to be the bare
        // isEnabled(), uncaught, on what can be a background thread (KeepADBEndpoint's Handler
        // callback) -- an OEM read restriction here crashed that thread outright. An unknown
        // value is treated exactly like an observed "off": a pulse must never be started on a
        // value it cannot confirm is currently "on".
        Boolean observedOrNull = isEnabledOrNull(appContext, "endpoint");
        boolean observed = observedOrNull != null && observedOrNull;
        if (!hasPermission(appContext)) {
            KeepADBDiagnostics.event(appContext, "recovery_attempt", "endpoint", "failed",
                    "stage=request observed=" + observed + " reason=permission_missing");
            return;
        }

        final long pulseToken;
        synchronized (KeepADB.class) {
            Boolean currentlyEnabledOrNull = isEnabledOrNull(appContext, "endpoint");
            boolean currentlyEnabled = currentlyEnabledOrNull != null && currentlyEnabledOrNull;
            if (state.isUserDisabled() || wasLastExplicitIntentOff(appContext) || !currentlyEnabled) {
                KeepADBDiagnostics.event(appContext, "recovery_attempt", "endpoint", "skipped",
                        "stage=request observed=" + observed + " reason=user_disabled_or_state_off");
                return;
            }
            pulseToken = state.beginPulse();
            activePulseToken = pulseToken;
        }
        KeepADBDiagnostics.event(appContext, "recovery_attempt", "endpoint", "started",
                "intentId=" + pulseToken + " observed=" + observed);

        try {
            scheduler.runAsync(() -> {
                try {
                    PulseStage disable = runPulseStage(appContext, pulseToken, guard, false);
                    if (disable.cancelled) {
                        return;
                    }
                    boolean disableRejected = disable.rejected;
                    boolean disableActual = disable.actual;
                    if (disable.securityException) {
                        KeepADBDiagnostics.event(appContext, "recovery_attempt", "endpoint", "failed",
                                "intentId=" + pulseToken + " stage=disable reason=security_exception");
                        // STATE-03 (#572): a lost WRITE_SECURE_SETTINGS grant must surface the same
                        // permission hint the other automatic paths show (KeepADBService.recheckAndEnable,
                        // the content-observer re-enable) instead of a diagnostics-only silent failure.
                        KeepADBNotification.showPermissionMissing(appContext);
                        return;
                    }
                    KeepADBDiagnostics.event(appContext, "recovery_state", "endpoint",
                            !disableRejected && !disableActual ? "success" : "state_mismatch",
                            "intentId=" + pulseToken + " stage=disable actual=" + disableActual
                                    + " writeAccepted=" + !disableRejected);
                    if (disableRejected) {
                        return;
                    }

                    try {
                        scheduler.sleep(RECOVERY_PULSE_OFF_MS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        logPulseCancelled(appContext, pulseToken, "sleep", "interrupted");
                        // STATE-01 (#572): the disable stage already wrote AUS above; without this the
                        // surfaces would keep showing the pre-pulse ON state indefinitely, exactly the
                        // #318 rationale applyNow() already follows for its own guard-abort paths.
                        surfaces.refreshAll(appContext);
                        return;
                    }

                    PulseStage enable = runPulseStage(appContext, pulseToken, guard, true);
                    if (enable.cancelled) {
                        if (enable.notice != null) { // Outside the lock.
                            enable.notice.accept(() -> isPulseOffCurrent(appContext, pulseToken));
                        }
                        // #1458: an off stage without effect left "on" standing.
                        endPulseAndJudgeNetwork(appContext, pulseToken);
                        return;
                    }
                    boolean enableRejected = enable.rejected;
                    boolean enableActual = enable.actual;
                    if (enable.securityException) {
                        KeepADBDiagnostics.event(appContext, "recovery_attempt", "endpoint", "failed",
                                "intentId=" + pulseToken + " stage=enable reason=security_exception");
                        // STATE-01/STATE-03 (#572): AUS is already written at this point, so the surfaces
                        // must drop the stale ON state, and a lost grant must show the same permission
                        // hint the other automatic paths show.
                        KeepADBNotification.showPermissionMissing(appContext);
                        surfaces.refreshAll(appContext);
                        return;
                    }
                    KeepADBDiagnostics.event(appContext, "recovery_attempt", "endpoint",
                            !enableRejected && enableActual ? "success" : "state_mismatch",
                            "intentId=" + pulseToken + " stage=enable actual=" + enableActual
                                    + " writeAccepted=" + !enableRejected);
                    surfaces.refreshAll(appContext);
                    // #1197: a shutdown evaluated during the pause saw "off" and skipped; the network
                    // may have changed since the check before the write, so judge it again.
                    endPulseAndJudgeNetwork(appContext, pulseToken);
                } finally {
                    clearActivePulseToken(pulseToken);
                }
            });
        } catch (RuntimeException e) {
            clearActivePulseToken(pulseToken);
            throw e;
        }
    }

    /** #1458: the off of this pulse still holds: no newer intent and nothing switched on since. */
    private static synchronized boolean isPulseOffCurrent(Context appContext, long pulseToken) {
        return state.isCurrentIntent(pulseToken)
                && Boolean.FALSE.equals(isEnabledOrNull(appContext, "endpoint"));
    }

    /**
     * Has the shutdown rules judge what the pulse left: on the main looper, in order with the
     * service's network callbacks that also evaluate, and after the pulse no longer counts as active.
     */
    private static void endPulseAndJudgeNetwork(Context appContext, long pulseToken) {
        clearActivePulseToken(pulseToken);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(
                () -> KeepADBUntrustedShutdown.evaluate(appContext, "recovery_pulse"));
    }

    private static synchronized void clearActivePulseToken(long pulseToken) {
        if (activePulseToken == pulseToken) {
            activePulseToken = 0L;
        }
    }

    /** #1177: true while a recovery pulse is in flight and has not been superseded. */
    static synchronized boolean isRecoveryPulseActive() {
        return activePulseToken != 0L && state.isCurrentIntent(activePulseToken);
    }

    private static boolean guardStillApplies(EnableGuard guard, Context appContext) {
        return guard == null || guard.stillApplies(appContext);
    }

    /**
     * True when the in-flight recovery pulse identified by {@code pulseToken} must not write:
     * a newer intent superseded it, or the user disabled wireless debugging in the meantime.
     * Must be called while holding {@code KeepADB.class}, together with the write it guards.
     */
    private static boolean pulseSuperseded(Context appContext, long pulseToken) {
        return !state.isCurrentIntent(pulseToken) || state.isUserDisabled()
                || wasLastExplicitIntentOff(appContext);
    }

    private static void logPulseCancelled(Context appContext, long pulseToken, String stage,
            String reason) {
        Log.i(TAG, "Recovery pulse cancelled: " + reason);
        KeepADBDiagnostics.event(appContext, "recovery_attempt", "endpoint", "cancelled",
                "intentId=" + pulseToken + " stage=" + stage + " reason=" + reason);
    }

    /** Consumes and returns whether the last disable was user-initiated (vs. an external drop). */
    static synchronized boolean consumeUserDisabled() {
        return state.consumeUserDisabled();
    }

    /** Reset state for unit tests. Also restores the production gateway/scheduler/surface
     * refresher; a test that wants fakes must call the corresponding setter afterward. */
    static synchronized void resetForTesting() {
        if (pendingToggle != null) {
            scheduler.removeCallbacks(pendingToggle.runnable);
            pendingToggle = null;
        }
        explicitIntentGeneration = 0;
        activePulseToken = 0L;
        if (unconfirmedOn != null) {
            scheduler.removeCallbacks(unconfirmedOn);
            unconfirmedOn = null;
        }
        if (pendingBackoffConfirmationRunnable != null) {
            scheduler.removeCallbacks(pendingBackoffConfirmationRunnable);
            pendingBackoffConfirmationRunnable = null;
        }
        state.reset();
        recoveryBackoff.reset();
        gateway = new KeepADBAndroidSettingsGateway();
        scheduler = new KeepADBAndroidScheduler();
        surfaces = new KeepADBAndroidSurfaceRefresher();
        // #582: otherwise a read_failed event asserted by one test could be silently swallowed by
        // the throttle above because an earlier test (sharing this JVM) logged one within the same
        // window.
        lastReadFailedDiagnosticAtMs = Long.MIN_VALUE / 2;
    }

    static synchronized void resetForTesting(Context ctx) {
        resetForTesting();
        if (ctx != null) {
            persistLastDesiredOn(ctx.getApplicationContext(), true);
        }
    }
}
