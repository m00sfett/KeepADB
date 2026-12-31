package de.hohnepeople.keepadb;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import de.hohnepeople.keepadb.selfpair.FixedPortEngine;
import de.hohnepeople.keepadb.selfpair.FixedPortResult;
import de.hohnepeople.keepadb.selfpair.LoopbackAdbScan;
import de.hohnepeople.keepadb.selfpair.SelfPairSession;

import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/**
 * #1069 Phase 2: the opt-in fixed TCP port around {@link FixedPortEngine}. The engine is stateless;
 * this class owns the state it leaves to its caller (see {@link KeepADBPreferences}), decides when
 * the port may be opened and closes it again.
 *
 * <ul>
 *   <li><b>Activation</b> only on a user action ({@link #requestActivation}), never on its own and
 *       never after a reboot (owner decision 2026-12-02), not while the device is locked (#586),
 *       and only while Wifi-ADB is on and {@link #networkBlockReason} allows the port. The
 *       watcher service is started during the user action and must run in the foreground, and the
 *       "may be open" marker must be on disk, before anything is sent; every condition is checked
 *       again right before each {@code tcpip:} attempt. A failed activation keeps the TLS Wifi-ADB
 *       running and records why.</li>
 *   <li><b>Teardown</b> ({@code usb:}) whenever Wifi-ADB goes off through KeepADB (every surface,
 *       the timer, the network policy), Wi-Fi is lost, the network stops allowing the port, or
 *       the user switches the feature off. "May be open" is cleared only after
 *       {@link FixedPortResult.Status#TEARDOWN_OK} (or a reboot, which closes the port). A failed
 *       teardown keeps it set, posts a warning and is not retried automatically, since every
 *       attempt with a revoked key may raise Android's "Allow USB debugging?" dialog. Without a
 *       key the heartbeat only probes the port ({@link #recheckWithoutKey}, #1089).</li>
 * </ul>
 *
 * Engine calls block, so they run on one background thread, in order: a teardown queued after an
 * activation waits for it.
 */
final class KeepADBFixedPort {
    static final String SOURCE = "fixed_port";
    static final String CHANNEL_ID = "keepadb_fixed_port";
    static final int NOTIFICATION_ID = 9;
    /** Reasons for an activation that was not even tried; the engine's are Reason names. */
    static final String REASON_WIFI_ADB_OFF = "WIFI_ADB_OFF";
    static final String REASON_NETWORK = "NETWORK_NOT_ALLOWED";
    static final String REASON_IDENTITY = "IDENTITY_UNAVAILABLE";
    static final String REASON_UNTRUSTED = "UNTRUSTED_NETWORK";
    static final String REASON_OPEN = "OPEN_NETWORK";
    static final String REASON_LOCKED = "DEVICE_LOCKED";
    /** The feature is off, unconfirmed or unpaired (e.g. switched off during an activation). */
    static final String REASON_NOT_ENABLED = "NOT_ENABLED";
    /** The caller's own guard said no (#1068 b); shown like the engine's last-moment refusal. */
    static final String GUARD_REFUSED = FixedPortResult.Reason.NOT_ALLOWED.name();
    /** The watcher service could not be started or did not reach the foreground in time. */
    static final String REASON_NO_WATCHER = "NO_WATCHER";
    /** The "may be open" marker could not be saved. */
    static final String REASON_PERSISTENCE = "PERSISTENCE";
    /** How long an activation waits for the watcher to run in the foreground. */
    static final long WATCHER_TIMEOUT_MS = 5_000;

    private static final String TAG = "KeepADBFixedPort";

    /** The parts of the engine this class uses; a seam for tests. Calls block. */
    interface Engine {
        /** {@code allowed} is asked right before every {@code tcpip:} attempt. */
        FixedPortResult activate(Context app, int port, BooleanSupplier allowed);

        FixedPortResult teardown(Context app, int port);

        /** Probe only, never any traffic with a key; {@code null} while a key exists (#1089). */
        FixedPortResult recheckWithoutKey(Context app, int port);

        void deleteKey() throws GeneralSecurityException;
    }

    private static final Engine REAL_ENGINE = new Engine() {
        private FixedPortEngine engine;

        private synchronized FixedPortEngine engine() {
            if (engine == null) engine = FixedPortEngine.create();
            return engine;
        }

        @Override
        public FixedPortResult activate(Context app, int port, BooleanSupplier allowed) {
            if (!allowed.getAsBoolean()) {
                return FixedPortResult.activationFailed(port, FixedPortResult.Reason.NOT_ALLOWED);
            }
            return engine().activate(port, tlsPorts(), lanIpv4(app), allowed);
        }

        @Override
        public FixedPortResult teardown(Context app, int port) {
            // #1171: usb: over TLS while Wifi-ADB is on; plain TCP only as the fallback.
            boolean wifiAdbOn = Boolean.TRUE.equals(KeepADB.isEnabledOrNull(app, SOURCE));
            return engine().teardown(port,
                    wifiAdbOn ? tlsPorts() : Collections.<Integer>emptyList(), lanIpv4(app));
        }

        @Override
        public FixedPortResult recheckWithoutKey(Context app, int port) {
            return engine().recheckWithoutKey(port, lanIpv4(app));
        }

        @Override
        public void deleteKey() throws GeneralSecurityException {
            FixedPortEngine.deleteKey();
        }
    };

    /** The foreground watcher (the Keep-Alive service); a seam for tests. */
    interface Watcher {
        /** Requests the start; must be called during the user action. False if refused. */
        boolean start(Context app);

        /** Blocks until the watcher runs in the foreground, or the time is up. */
        boolean awaitRunning(long timeoutMs);
    }

    private static final Watcher REAL_WATCHER = new Watcher() {
        @Override
        public boolean start(Context app) {
            // #1103: fixed-port reports REASON_NO_WATCHER on its own surface/toast path.
            return KeepADBService.start(app, false);
        }

        @Override
        public boolean awaitRunning(long timeoutMs) {
            return KeepADBService.awaitForeground(timeoutMs);
        }
    };

    /** The outcome of a pairing attempt run by {@link #pair}. */
    interface PairingCallback {
        /** On the key thread; {@code accepted} is false for a failed or a stale attempt. */
        void done(SelfPairSession.Result result, boolean accepted);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Engine engine = REAL_ENGINE;
    private static volatile Watcher watcher = REAL_WATCHER;
    private static volatile Executor executor = Executors.newSingleThreadExecutor();
    /** Key creation (pairing) and deletion run here, one at a time (#1069 review). */
    private static volatile Executor keyExecutor = Executors.newSingleThreadExecutor();
    /** Bumped when the user deletes the key or switches off: older pairings are stale. */
    private static final AtomicLong PAIRING_GENERATION = new AtomicLong();
    /**
     * Deletions requested and not yet done. Set when the user asks, before the teardown that has
     * to come first: while any is pending no pairing starts or is accepted, so a deletion can
     * never remove a key paired after its request (#1069 review round 2).
     */
    private static final AtomicInteger PENDING_DELETIONS = new AtomicInteger();
    /** In-flight activations between the user action and their result; the watcher stays meanwhile (#1154). */
    private static final AtomicInteger ACTIVATING = new AtomicInteger();
    /** Tests: makes the "may be open" marker commit fail. */
    static volatile boolean failMarkerCommitForTesting;
    private static volatile Runnable listener;

    private KeepADBFixedPort() {}

    /** Tests: a fake engine and executor; {@code null} restores the real ones. */
    static void setForTesting(Engine testEngine, Executor testExecutor) {
        setForTesting(testEngine, testExecutor, testExecutor);
    }

    /** Tests: separate coordinator and key executors, to interleave their work. */
    static void setForTesting(Engine testEngine, Executor testExecutor, Executor testKeyExecutor) {
        engine = testEngine == null ? REAL_ENGINE : testEngine;
        executor = testExecutor == null ? Executors.newSingleThreadExecutor() : testExecutor;
        keyExecutor = testKeyExecutor == null ? Executors.newSingleThreadExecutor() : testKeyExecutor;
        ACTIVATING.set(0);
        failMarkerCommitForTesting = false;
        PENDING_DELETIONS.set(0);
    }

    /** Whether at least one fixed-port activation is currently queued or running (#1154). */
    static boolean isActivating() {
        return ACTIVATING.get() > 0;
    }

    /** A "Delete key &amp; disable" is under way; pairing and enabling wait for it. */
    static boolean isDeletionPending() {
        return PENDING_DELETIONS.get() > 0;
    }

    /** Tests: a fake watcher; {@code null} restores the Keep-Alive service. */
    static void setWatcherForTesting(Watcher testWatcher) {
        watcher = testWatcher == null ? REAL_WATCHER : testWatcher;
    }

    static long pairingGeneration() {
        return PAIRING_GENERATION.get();
    }

    /** {@code observer} runs on the main thread after every state change; one at a time. */
    static void setListener(Runnable observer) {
        listener = observer;
    }

    static void clearListener(Runnable observer) {
        if (listener == observer) listener = null;
    }

    // ---- State -----------------------------------------------------------------------------

    /** Whether the unencrypted port can be open right now, as far as KeepADB knows. */
    static boolean portMayBeOpen(Context context) {
        return context != null && prefs(context).getBoolean(
                KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, false);
    }

    /** Active and verified: the last result was ACTIVE and no teardown followed. */
    static boolean isActive(Context context) {
        return portMayBeOpen(context)
                && FixedPortResult.Status.ACTIVE.name().equals(lastStatus(context));
    }

    /** A teardown failed and the port may still be open: the warning case. */
    static boolean isTeardownFailed(Context context) {
        return portMayBeOpen(context) && prefs(context).getBoolean(
                KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED, false);
    }

    /**
     * While the port may be open and a teardown can still be tried, or an activation is under
     * way, the service watches.
     */
    static boolean needsWatch(Context context) {
        return ACTIVATING.get() > 0 || (portMayBeOpen(context) && !isTeardownFailed(context));
    }

    /** Deleting the key failed: the key may still exist; "Delete key & disable" tries again. */
    static boolean isCleanupRequired(Context context) {
        return context != null && prefs(context).getBoolean(
                KeepADBPreferences.KEY_FIXED_PORT_CLEANUP_REQUIRED, false);
    }

    static String lastStatus(Context context) {
        return prefs(context).getString(KeepADBPreferences.KEY_FIXED_PORT_LAST_STATUS, null);
    }

    static String lastReason(Context context) {
        return prefs(context).getString(KeepADBPreferences.KEY_FIXED_PORT_LAST_REASON, null);
    }

    /** The port the last {@code tcpip:} went to, or the configured one. */
    static int activePort(Context context) {
        int port = prefs(context).getInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, 0);
        return FixedPortEngine.isValidPort(port) ? port : KeepADBPreferences.getFixedPort(context);
    }

    /**
     * Reads the state after a reboot as closed: the plain port does not survive one (spike #1071),
     * and the fixed port stays off until the user activates it again. Unknown boot counts change
     * nothing.
     */
    private static synchronized SharedPreferences prefs(Context context) {
        SharedPreferences prefs = KeepADBPreferences.prefs(context);
        int stored = prefs.getInt(KeepADBPreferences.KEY_FIXED_PORT_BOOT, -1);
        int current = bootCount(context);
        if (stored != -1 && current != -1 && stored != current) {
            prefs.edit()
                    .remove(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN)
                    .remove(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT)
                    .remove(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED)
                    .remove(KeepADBPreferences.KEY_FIXED_PORT_LAST_STATUS)
                    .remove(KeepADBPreferences.KEY_FIXED_PORT_LAST_REASON)
                    .remove(KeepADBPreferences.KEY_FIXED_PORT_BOOT)
                    .commit();
        }
        return prefs;
    }

    private static int bootCount(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(),
                    Settings.Global.BOOT_COUNT, -1);
        } catch (RuntimeException unreadable) {
            return -1;
        }
    }

    // ---- Policy ----------------------------------------------------------------------------

    /** Why the fixed port may not be open right now, or {@code null} when it may. */
    static String blockReason(Context app) {
        if (!Boolean.TRUE.equals(KeepADB.isEnabledOrNull(app, SOURCE))) return REASON_WIFI_ADB_OFF;
        if (!KeepADBService.isWifiConnected(app)) return REASON_NETWORK;
        return networkBlockReason(app);
    }

    /**
     * A trusted access point; a trusted name or "All Wi-Fi networks" (with its own fixed-port
     * confirmation) only on a Wi-Fi whose password protection is known. An open Wi-Fi or a
     * captive portal never allows it, even while the open-network rule is off, and the force mode
     * does not count: it is not a trust decision. Unknown security fails closed except at an
     * explicitly trusted access point. Android 11 (API 30) never reports the security, so there
     * only trusted access points allow the fixed port. An unreadable network fails closed. With a
     * second concurrent Wi-Fi association (#1257), every association must be known to be
     * protected; a trusted access point does not override that.
     *
     * @return the reason for refusing this network, or {@code null} if allowed
     */
    static String networkBlockReason(Context app) {
        // Keep the reason from this check. On return to the foreground Android may reveal the
        // access point again, even though it was unreadable during pairing (#1370).
        KeepADBOpenNetwork.Reason reason = KeepADBOpenNetwork.currentRegardlessOfSetting(app);
        if (reason == KeepADBOpenNetwork.Reason.OPEN) return REASON_OPEN;
        if (reason != KeepADBOpenNetwork.Reason.NONE || KeepADBOpenNetwork.concurrentWifiUnsafe(app)) {
            return REASON_NETWORK;
        }
        Integer tier = KeepADBOpenNetwork.currentSecurityTier(app);
        boolean knownProtected = tier != null && tier != KeepADBNetworkSecurity.TIER_UNKNOWN
                && tier != KeepADBNetworkSecurity.TIER_OPEN;
        switch (KeepADBTrustedNetwork.evaluateTrustLists(app)) {
            case TRUSTED_ACCESS_POINT:
                return null;
            case TRUSTED_NAME:
                return knownProtected ? null : REASON_NETWORK;
            case LEGACY_ALL_WIFI:
                return knownProtected && KeepADBPreferences.isFixedPortAllWifiConfirmed(app)
                        ? null : REASON_NETWORK;
            case IDENTITY_UNAVAILABLE:
                return REASON_IDENTITY;
            case UNKNOWN_NETWORK:
                return REASON_UNTRUSTED;
            default:
                return REASON_NETWORK;
        }
    }

    /** Everything an activation needs right now, or the first reason it may not happen. */
    static String notAllowedReason(Context app) {
        if (!KeepADBPreferences.isFixedPortEnabled(app)
                || !KeepADBPreferences.isFixedPortRiskConfirmed(app)
                || !KeepADBPreferences.isFixedPortPaired(app) || isDeletionPending()) {
            return REASON_NOT_ENABLED;
        }
        if (KeepADBToggleGate.isDeviceLockedForEnable(app)) return REASON_LOCKED;
        return blockReason(app);
    }

    // ---- User actions ----------------------------------------------------------------------

    /**
     * A user action on the main thread: starts the watcher while the app may still start a
     * foreground service, then activates off the main thread if everything allows it. The result
     * is recorded either way.
     *
     * @return the immediate refusal reason, or {@code null} if active or queued
     */
    static String requestActivation(Context context) {
        return requestActivation(context, null);
    }

    /**
     * {@link #requestActivation(Context)} with a caller's own condition (a profile's confirmation,
     * #1068 b), checked with the policy and again right before every {@code tcpip:}; null for none.
     *
     * @return null when activation is already active or queued on the worker; otherwise the
     *     synchronous skip reason (including {@link #REASON_NO_WATCHER} when the watcher start was
     *     refused, #1105).
     */
    static String requestActivation(Context context, BooleanSupplier guard) {
        Context app = context.getApplicationContext();
        if (isActive(app)) return null;
        String reason = notAllowedReason(app);
        if (reason == null && guard != null && !guard.getAsBoolean()) reason = GUARD_REFUSED;
        if (reason != null) {
            recordSkipped(app, reason);
            afterChange(app);
            return reason;
        }
        ACTIVATING.incrementAndGet();
        if (!watcher.start(app)) {
            ACTIVATING.decrementAndGet();
            recordSkipped(app, REASON_NO_WATCHER);
            // #1105: watcher.start already failed; do not immediately retry KeepADBService.sync()
            // (which would log a duplicate refusal and fire the background-start toast).
            afterChange(app, false);
            return REASON_NO_WATCHER;
        }
        executor.execute(() -> {
            try {
                activateNow(app, guard);
            } finally {
                ACTIVATING.decrementAndGet();
                afterChange(app);
            }
        });
        return null;
    }

    /** The user switched the feature off: close the port, also after an earlier failed teardown. */
    static void disable(Context context) {
        Context app = context.getApplicationContext();
        KeepADBPreferences.setFixedPortEnabled(app, false);
        cancelPairing(app);
        executor.execute(() -> {
            teardownNow(app, "user_disable", true);
            afterChange(app);
        });
    }

    /** Whether "Reset App" has to close the port first: without its data nothing here could. */
    static boolean blocksReset(Context context) {
        return isActivating() || portMayBeOpen(context);
    }

    /**
     * #1293: closes the port before "Reset App" deletes the key and the state, also after an earlier
     * failed teardown, and says whether it is closed. Blocks; call it off the main thread.
     */
    static boolean closeForReset(Context context) throws InterruptedException {
        Context app = context.getApplicationContext();
        FutureTask<Boolean> close = new FutureTask<>(() -> {
            try {
                teardownNow(app, "reset", true);
            } catch (RuntimeException e) {
                Log.w(TAG, "closing the fixed port for a reset failed", e);
                record(app, FixedPortResult.teardownFailed(activePort(app),
                        FixedPortResult.Reason.NOT_REACHABLE), true);
            }
            return !portMayBeOpen(app);
        });
        executor.execute(close);
        try {
            return close.get();
        } catch (ExecutionException e) {
            Log.w(TAG, "no result for closing the fixed port", e);
            return false;
        } finally {
            afterChange(app);
        }
    }

    /**
     * "Delete key & disable": switches the feature off, closes the port (best effort, it needs the
     * key), deletes the key and forgets the pairing and the confirmations. A port that may still
     * be open stays recorded with its warning. {@code onDone} runs on the main thread.
     */
    static void deleteKeyAndDisable(Context context, Runnable onDone) {
        Context app = context.getApplicationContext();
        // The barrier goes up with the request, before the teardown that has to come first.
        PENDING_DELETIONS.incrementAndGet();
        KeepADBPreferences.setFixedPortEnabled(app, false);
        cancelPairing(app);
        executor.execute(() -> {
            try {
                teardownNow(app, "delete_key", true);
                FutureTask<Boolean> delete = new FutureTask<>(() -> deleteKeyNow(app));
                keyExecutor.execute(delete);
                try {
                    delete.get();
                } catch (ExecutionException e) {
                    Log.w(TAG, "fixed-port key deletion failed", e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            } finally {
                PENDING_DELETIONS.decrementAndGet();
            }
            afterChange(app);
            if (onDone != null) MAIN.post(onDone);
        });
    }

    /**
     * Makes every running or later pairing of an older generation stale and ends the pairing
     * service with its notification.
     */
    private static void cancelPairing(Context app) {
        PAIRING_GENERATION.incrementAndGet();
        KeepADBFixedPortPairService.cancel(app);
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(KeepADBFixedPortPairService.NOTIFICATION_ID);
            manager.cancel(KeepADBFixedPortPairService.SKIPPED_ID);
        }
    }

    /** On the key thread: deletes the key; the metadata goes only once that is confirmed. */
    private static boolean deleteKeyNow(Context app) {
        try {
            engine.deleteKey();
        } catch (GeneralSecurityException | RuntimeException e) {
            Log.w(TAG, "cannot delete the fixed-port key", e);
            synchronized (KeepADBFixedPort.class) {
                prefs(app).edit()
                        .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_CLEANUP_REQUIRED, true)
                        .commit();
            }
            return false;
        }
        forgetPairing(app);
        return true;
    }

    /**
     * Runs one pairing attempt of generation {@code generation} on the key thread, so it can
     * never overlap a deletion. A successful attempt that went stale meanwhile (the key was
     * deleted, or the feature switched off) deletes its new key again and is not accepted.
     */
    static void pair(Context context, long generation, Supplier<SelfPairSession.Result> attempt,
            PairingCallback done) {
        Context app = context.getApplicationContext();
        SelfPairSession.Result refused =
                new SelfPairSession.Result(SelfPairSession.Failure.CANCELLED, null);
        if (isDeletionPending()) {
            // Refused before any key exists: the pending deletion must stay the newer action.
            done.done(refused, false);
            return;
        }
        keyExecutor.execute(() -> {
            if (isDeletionPending() || generation != PAIRING_GENERATION.get()) {
                done.done(refused, false);
                return;
            }
            SelfPairSession.Result result;
            try {
                result = attempt.get();
            } catch (RuntimeException e) {
                Log.w(TAG, "fixed-port pairing failed unexpectedly", e);
                result = new SelfPairSession.Result(SelfPairSession.Failure.PAIRING_FAILED, null);
            }
            done.done(result, acceptPairing(app, generation, result));
        });
    }

    /** On the key thread. Package-private for tests. */
    static boolean acceptPairing(Context app, long generation, SelfPairSession.Result result) {
        if (result.failure != null) return false;
        synchronized (KeepADBFixedPort.class) {
            if (generation == PAIRING_GENERATION.get() && !isDeletionPending()
                    && KeepADBPreferences.isFixedPortEnabled(app)) {
                prefs(app).edit().putBoolean(KeepADBPreferences.KEY_FIXED_PORT_PAIRED, true)
                        .remove(KeepADBPreferences.KEY_FIXED_PORT_CLEANUP_REQUIRED)
                        .remove(KeepADBPreferences.KEY_FIXED_PORT_LAST_STATUS)
                        .remove(KeepADBPreferences.KEY_FIXED_PORT_LAST_REASON)
                        .commit();
                return true;
            }
        }
        // Stale: never restore the paired marker, and take the new key away again.
        deleteKeyNow(app);
        return false;
    }

    // ---- Automatic triggers ----------------------------------------------------------------

    /**
     * Wifi-ADB went off through KeepADB, or Wi-Fi is gone: close the port. Only queues work, so
     * it is safe under any lock of {@link KeepADB}; it takes none of its own there.
     */
    static void requestTeardown(Context context, String trigger) {
        Context app = context.getApplicationContext();
        if (!needsWatch(app)) return;
        executor.execute(() -> {
            teardownNow(app, trigger, false);
            afterChange(app);
        });
    }

    /** Network callbacks and the heartbeat: close the port once the policy no longer allows it. */
    static void evaluate(Context context, String trigger) {
        Context app = context.getApplicationContext();
        if (!needsWatch(app)) return;
        String reason = blockReason(app);
        if (reason == null) return;
        KeepADBDiagnostics.event(app, SOURCE, trigger, "teardown_requested",
                "reason=" + reason.toLowerCase(Locale.ROOT)
                        + (KeepADBOpenNetwork.concurrentWifiUnsafe(app) ? " concurrent_wifi=1" : ""));
        requestTeardown(app, trigger);
    }

    /**
     * #1089, from the service heartbeat: after a failed teardown with no key left (deleted or
     * never re-created), the warning would stay until a reboot even if the port was closed by
     * other means. Probes the port (no AUTH, no ADB command) and clears the state only on
     * TEARDOWN_OK; with a key this does nothing, as the no-blind-retry rule above applies.
     */
    static void recheckWithoutKey(Context context, String trigger) {
        Context app = context.getApplicationContext();
        if (!isTeardownFailed(app)) return;
        executor.execute(() -> {
            if (!isTeardownFailed(app)) return;
            FixedPortResult result = engine.recheckWithoutKey(app, activePort(app));
            if (result == null || result.status != FixedPortResult.Status.TEARDOWN_OK) return;
            record(app, result, true);
            KeepADBDiagnostics.event(app, SOURCE, trigger, "recheck_closed", String.valueOf(result));
            afterChange(app);
        });
    }

    // ---- Work on the executor --------------------------------------------------------------

    /** On the executor; the caller ends the activation and syncs the watcher afterwards. */
    private static void activateNow(Context app, BooleanSupplier guard) {
        if (isActive(app)) return;
        String reason = notAllowedReason(app);
        if (reason == null && guard != null && !guard.getAsBoolean()) reason = GUARD_REFUSED;
        if (reason != null) {
            recordSkipped(app, reason);
            return;
        }
        if (!watcher.awaitRunning(WATCHER_TIMEOUT_MS)) {
            recordSkipped(app, REASON_NO_WATCHER);
            return;
        }
        int port = KeepADBPreferences.getFixedPort(app);
        Boolean wasOpen = beginActivation(app, port);
        if (wasOpen == null) {
            recordSkipped(app, REASON_PERSISTENCE);
            return;
        }
        FixedPortResult result = engine.activate(app, port, () -> notAllowedReason(app) == null
                && (guard == null || guard.getAsBoolean()));
        record(app, result, wasOpen);
        if (result.status == FixedPortResult.Status.ACTIVE) {
            MAIN.post(() -> {
                if (isActive(app)) KeepADBFixedPortPairService.dismissSkipped(app);
            });
        }
        if (result.reason == FixedPortResult.Reason.NOT_ALLOWED) {
            String why = notAllowedReason(app);
            if (why != null) recordSkipped(app, why);
        }
        if (result.portMayBeOpen() && !isTeardownFailed(app)) {
            // The activation waits up to 15 s for adbd; the network may have changed meanwhile
            // (including when verification failed, #1159).
            evaluate(app, "after_activation");
        }
    }

    private static void teardownNow(Context app, String trigger, boolean byUser) {
        if (!portMayBeOpen(app) || (!byUser && isTeardownFailed(app))) return;
        FixedPortResult result = engine.teardown(app, activePort(app));
        record(app, result, true);
        KeepADBDiagnostics.event(app, SOURCE, trigger, "teardown", String.valueOf(result));
    }

    /**
     * Marks the port possibly open before {@code tcpip:} can go out, so a process death in the
     * middle still leaves a teardown to do. Returns whether it was possibly open before, or
     * {@code null} when the marker did not reach the disk: then nothing may be sent.
     */
    private static synchronized Boolean beginActivation(Context app, int port) {
        SharedPreferences prefs = prefs(app);
        boolean wasOpen = prefs.getBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, false);
        boolean saved = prefs.edit().putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, port)
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_BOOT, bootCount(app))
                .commit() && !failMarkerCommitForTesting;
        if (!saved) {
            // commit() changes the in-memory values even when the disk write fails: undo that.
            prefs.edit().putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, wasOpen).commit();
            return null;
        }
        return wasOpen;
    }

    /**
     * Stores one engine result. "May be open" is cleared only by TEARDOWN_OK; a failed activation
     * only takes back the mark {@link #beginActivation} set, unless {@code tcpip:} may have gone
     * out ({@link FixedPortResult#portMayBeOpen}). Package-private for tests.
     */
    static synchronized void record(Context app, FixedPortResult result, boolean wasOpen) {
        SharedPreferences.Editor editor = prefs(app).edit()
                .putString(KeepADBPreferences.KEY_FIXED_PORT_LAST_STATUS, result.status.name())
                .putString(KeepADBPreferences.KEY_FIXED_PORT_LAST_REASON, result.reason.name());
        switch (result.status) {
            case ACTIVE:
                // The key is accepted again, so a teardown can work: automatic triggers resume.
                editor.putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                        .remove(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED);
                break;
            case ACTIVATION_FAILED:
                editor.putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN,
                        wasOpen || result.portMayBeOpen());
                break;
            case TEARDOWN_OK:
                editor.remove(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN)
                        .remove(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT)
                        .remove(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED)
                        .remove(KeepADBPreferences.KEY_FIXED_PORT_BOOT);
                break;
            case TEARDOWN_FAILED:
            default:
                editor.putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                        .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED, true);
                break;
        }
        editor.commit();
    }

    private static synchronized void recordSkipped(Context app, String reason) {
        prefs(app).edit()
                .putString(KeepADBPreferences.KEY_FIXED_PORT_LAST_STATUS,
                        FixedPortResult.Status.ACTIVATION_FAILED.name())
                .putString(KeepADBPreferences.KEY_FIXED_PORT_LAST_REASON, reason)
                .commit();
        KeepADBDiagnostics.event(app, SOURCE, "activation", "skipped",
                "reason=" + reason.toLowerCase(Locale.ROOT));
    }

    /** After the key is deleted: no pairing, no confirmations; a failed teardown stays visible. */
    private static synchronized void forgetPairing(Context app) {
        SharedPreferences.Editor editor = prefs(app).edit()
                .remove(KeepADBPreferences.KEY_FIXED_PORT_PAIRED)
                .remove(KeepADBPreferences.KEY_FIXED_PORT_CLEANUP_REQUIRED)
                .remove(KeepADBPreferences.KEY_FIXED_PORT_RISK_CONFIRMED)
                .remove(KeepADBPreferences.KEY_FIXED_PORT_ALL_WIFI_CONFIRMED);
        if (!isTeardownFailed(app)) {
            editor.remove(KeepADBPreferences.KEY_FIXED_PORT_LAST_STATUS)
                    .remove(KeepADBPreferences.KEY_FIXED_PORT_LAST_REASON);
        }
        editor.commit();
    }

    /** The service watches while needed, the warning follows the state, the screen redraws. */
    private static void afterChange(Context app) {
        afterChange(app, true);
    }

    private static void afterChange(Context app, boolean syncService) {
        if (syncService) {
            try {
                KeepADBService.sync(app);
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot sync the service", e);
            }
        } else {
            KeepADBWarningState.observe(app);
        }
        updateWarning(app);
        KeepADBFixedPortSurfaces.onStateChanged(app);
        Runnable observer = listener;
        if (observer != null) MAIN.post(observer);
    }

    // ---- Teardown-failure warning ----------------------------------------------------------

    /**
     * #1155: re-renders the teardown-failure warning if it is currently active, so privacy-switch
     * changes take effect immediately.
     */
    static void refreshWarningNotification(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        if (isTeardownFailed(app)) updateWarning(app);
    }

    private static void updateWarning(Context app) {
        Context localized = KeepADBLocaleHelper.wrapContext(app);
        NotificationManager manager = localized.getSystemService(NotificationManager.class);
        if (manager == null) return;
        if (!isTeardownFailed(app)) {
            manager.cancel(NOTIFICATION_ID);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && localized.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                localized.getString(R.string.fixed_port_channel_name),
                NotificationManager.IMPORTANCE_HIGH));
        String title = localized.getString(R.string.fixed_port_teardown_failed_title);
        String hiddenText = localized.getString(R.string.fixed_port_teardown_failed_text_hidden);
        // #1155: notification privacy omits the port number entirely (SECURITY.md).
        String text = KeepADBPreferences.isNotificationPrivacyEnabled(app)
                ? hiddenText
                : localized.getString(R.string.fixed_port_teardown_failed_text, activePort(app));
        PendingIntent open = PendingIntent.getActivity(localized, NOTIFICATION_ID,
                new Intent(localized, SettingsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, true),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification publicVersion = new Notification.Builder(localized, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_warning)
                .setContentTitle(title)
                .setContentText(hiddenText)
                .setStyle(new Notification.BigTextStyle().bigText(hiddenText))
                .setCategory(Notification.CATEGORY_ERROR)
                .build();
        KeepADBLockScreen.post(app, manager, NOTIFICATION_ID,
                new Notification.Builder(localized, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_warning)
                        .setContentTitle(title)
                        .setContentText(text)
                        .setStyle(new Notification.BigTextStyle().bigText(text))
                        .setCategory(Notification.CATEGORY_ERROR)
                        .setOnlyAlertOnce(true)
                        .setContentIntent(open)
                        .setPublicVersion(publicVersion)
                        .build());
    }

    // ---- Discovery for the real engine -----------------------------------------------------

    /** Wifi-ADB's TLS port: the endpoint KeepADB already knows, else a loopback scan. */
    private static List<Integer> tlsPorts() {
        return tlsPorts(KeepADBEndpointCoordinator.snapshot(), LoopbackAdbScan::offersAdbOverTls,
                () -> {
                    try {
                        return LoopbackAdbScan.findEphemeral(() -> false);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return null;
                    }
                });
    }

    /** Package-private for tests (#1158). */
    static List<Integer> tlsPorts(KeepADBEndpointCoordinator.Snapshot snapshot,
            IntPredicate loopbackOffersTls, Supplier<List<Integer>> loopbackScan) {
        if (snapshot.hasEndpoint() && loopbackOffersTls.test(snapshot.port)) {
            return Collections.singletonList(snapshot.port);
        }
        List<Integer> discovered = loopbackScan.get();
        if (discovered == null) return Collections.emptyList();
        // #1158: on OEMs that block loopback (e.g. HyperOS), the loopback probe and scan both
        // fail even though the known endpoint port is reachable on the Wi-Fi IPv4 address. Keep
        // snapshot.port as a candidate so FixedPortEngine.activate() can reach its LAN fallback.
        if (snapshot.hasEndpoint() && !discovered.contains(snapshot.port)) {
            List<Integer> combined = new ArrayList<>(discovered.size() + 1);
            combined.addAll(discovered);
            combined.add(snapshot.port);
            return combined;
        }
        return discovered;
    }

    private static String lanIpv4(Context app) {
        try {
            return KeepADBNetwork.get(app).getWifiIpv4Address();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
