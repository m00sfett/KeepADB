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

import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * #1069 Phase 2: the opt-in fixed TCP port around {@link FixedPortEngine}. The engine is stateless;
 * this class owns the state it leaves to its caller (see {@link KeepADBPreferences}), decides when
 * the port may be opened and closes it again.
 *
 * <ul>
 *   <li><b>Activation</b> only on a user action ({@link #requestActivation}), never on its own and
 *       never after a reboot (owner decision 2026-12-02), not while the device is locked (#586),
 *       and only while Wifi-ADB is on in a Wi-Fi that {@link #networkAllows} the port. A failed
 *       activation keeps the TLS Wifi-ADB running and records why.</li>
 *   <li><b>Teardown</b> ({@code usb:}) whenever Wifi-ADB goes off through KeepADB (every surface,
 *       the timer, the network policy), Wi-Fi is lost, the network stops allowing the port, or
 *       the user switches the feature off. "May be open" is cleared only after
 *       {@link FixedPortResult.Status#TEARDOWN_OK} (or a reboot, which closes the port). A failed
 *       teardown keeps it set, posts a warning and is not retried automatically, since every
 *       attempt with a revoked key may raise Android's "Allow USB debugging?" dialog.</li>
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
    static final String REASON_LOCKED = "DEVICE_LOCKED";

    private static final String TAG = "KeepADBFixedPort";

    /** The parts of the engine this class uses; a seam for tests. Calls block. */
    interface Engine {
        FixedPortResult activate(Context app, int port);

        FixedPortResult teardown(Context app, int port);

        void deleteKey() throws GeneralSecurityException;
    }

    private static final Engine REAL_ENGINE = new Engine() {
        private FixedPortEngine engine;

        private synchronized FixedPortEngine engine() {
            if (engine == null) engine = FixedPortEngine.create();
            return engine;
        }

        @Override
        public FixedPortResult activate(Context app, int port) {
            return engine().activate(port, tlsPorts(), lanIpv4(app));
        }

        @Override
        public FixedPortResult teardown(Context app, int port) {
            return engine().teardown(port, lanIpv4(app));
        }

        @Override
        public void deleteKey() throws GeneralSecurityException {
            FixedPortEngine.deleteKey();
        }
    };

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Engine engine = REAL_ENGINE;
    private static volatile Executor executor = Executors.newSingleThreadExecutor();
    private static volatile Runnable listener;

    private KeepADBFixedPort() {}

    /** Tests: a fake engine and executor; {@code null} restores the real ones. */
    static void setForTesting(Engine testEngine, Executor testExecutor) {
        engine = testEngine == null ? REAL_ENGINE : testEngine;
        executor = testExecutor == null ? Executors.newSingleThreadExecutor() : testExecutor;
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

    /** While the port may be open and a teardown can still be tried, the service watches. */
    static boolean needsWatch(Context context) {
        return portMayBeOpen(context) && !isTeardownFailed(context);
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
        if (!KeepADBService.isWifiConnected(app) || !networkAllows(app)) return REASON_NETWORK;
        return null;
    }

    /**
     * A trusted access point or name, or "All Wi-Fi networks" with its own fixed-port
     * confirmation. An open Wi-Fi or a captive portal never allows it, even while the
     * open-network rule is off, and the force mode does not count: it is not a trust decision.
     * An unreadable network fails closed.
     */
    static boolean networkAllows(Context app) {
        if (KeepADBOpenNetwork.currentRegardlessOfSetting(app) != KeepADBOpenNetwork.Reason.NONE) {
            return false;
        }
        switch (KeepADBTrustedNetwork.evaluateTrustLists(app)) {
            case TRUSTED_ACCESS_POINT:
            case TRUSTED_NAME:
                return true;
            case LEGACY_ALL_WIFI:
                return KeepADBPreferences.isFixedPortAllWifiConfirmed(app);
            default:
                return false;
        }
    }

    // ---- User actions ----------------------------------------------------------------------

    /** Activates the port off the main thread if everything allows it; the result is recorded. */
    static void requestActivation(Context context) {
        Context app = context.getApplicationContext();
        if (KeepADBToggleGate.isDeviceLockedForEnable(app)) {
            recordSkipped(app, REASON_LOCKED);
            afterChange(app);
            return;
        }
        executor.execute(() -> activateNow(app));
    }

    /** The user switched the feature off: close the port, also after an earlier failed teardown. */
    static void disable(Context context) {
        Context app = context.getApplicationContext();
        KeepADBPreferences.setFixedPortEnabled(app, false);
        executor.execute(() -> {
            teardownNow(app, "user_disable", true);
            afterChange(app);
        });
    }

    /**
     * "Delete key & disable": switches the feature off, closes the port (best effort, it needs the
     * key), deletes the key and forgets the pairing and the confirmations. A port that may still
     * be open stays recorded with its warning. {@code onDone} runs on the main thread.
     */
    static void deleteKeyAndDisable(Context context, Runnable onDone) {
        Context app = context.getApplicationContext();
        KeepADBPreferences.setFixedPortEnabled(app, false);
        executor.execute(() -> {
            teardownNow(app, "delete_key", true);
            try {
                engine.deleteKey();
            } catch (GeneralSecurityException | RuntimeException e) {
                Log.w(TAG, "cannot delete the fixed-port key", e);
            }
            forgetPairing(app);
            afterChange(app);
            if (onDone != null) MAIN.post(onDone);
        });
    }

    /** Called by the pairing service once the key is paired; activates right away. */
    static void onPaired(Context context) {
        Context app = context.getApplicationContext();
        KeepADBPreferences.setFixedPortPaired(app, true);
        synchronized (KeepADBFixedPort.class) {
            prefs(app).edit().remove(KeepADBPreferences.KEY_FIXED_PORT_LAST_STATUS)
                    .remove(KeepADBPreferences.KEY_FIXED_PORT_LAST_REASON).commit();
        }
        requestActivation(app);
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
                "reason=" + reason.toLowerCase(Locale.ROOT));
        requestTeardown(app, trigger);
    }

    // ---- Work on the executor --------------------------------------------------------------

    static void activateNow(Context app) {
        if (!KeepADBPreferences.isFixedPortEnabled(app)
                || !KeepADBPreferences.isFixedPortRiskConfirmed(app)
                || !KeepADBPreferences.isFixedPortPaired(app) || isActive(app)) {
            return;
        }
        String blocked = blockReason(app);
        if (blocked != null) {
            recordSkipped(app, blocked);
            afterChange(app);
            return;
        }
        int port = KeepADBPreferences.getFixedPort(app);
        boolean wasOpen = beginActivation(app, port);
        FixedPortResult result = engine.activate(app, port);
        record(app, result, wasOpen);
        afterChange(app);
        if (result.status == FixedPortResult.Status.ACTIVE) {
            // The activation waits up to 15 s for adbd; the network may have changed meanwhile.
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
     * middle still leaves a teardown to do. Returns whether it was possibly open before.
     */
    private static synchronized boolean beginActivation(Context app, int port) {
        SharedPreferences prefs = prefs(app);
        boolean wasOpen = prefs.getBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, false);
        prefs.edit().putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, port)
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_BOOT, bootCount(app))
                .commit();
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
        try {
            KeepADBService.sync(app);
        } catch (RuntimeException e) {
            Log.w(TAG, "cannot sync the service", e);
        }
        updateWarning(app);
        Runnable observer = listener;
        if (observer != null) MAIN.post(observer);
    }

    // ---- Teardown-failure warning ----------------------------------------------------------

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
        String text = localized.getString(R.string.fixed_port_teardown_failed_text,
                activePort(app));
        PendingIntent open = PendingIntent.getActivity(localized, NOTIFICATION_ID,
                new Intent(localized, SettingsActivity.class)
                        .putExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, true),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        KeepADBLockScreen.post(app, manager, NOTIFICATION_ID,
                new Notification.Builder(localized, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_warning)
                        .setContentTitle(localized.getString(R.string.fixed_port_teardown_failed_title))
                        .setContentText(text)
                        .setStyle(new Notification.BigTextStyle().bigText(text))
                        .setCategory(Notification.CATEGORY_ERROR)
                        .setOnlyAlertOnce(true)
                        .setContentIntent(open)
                        .build());
    }

    // ---- Discovery for the real engine -----------------------------------------------------

    /** Wifi-ADB's TLS port: the endpoint KeepADB already knows, else a loopback scan. */
    private static List<Integer> tlsPorts() {
        KeepADBEndpointCoordinator.Snapshot snapshot = KeepADBEndpointCoordinator.snapshot();
        if (snapshot.hasEndpoint() && LoopbackAdbScan.offersAdbOverTls(snapshot.port)) {
            return Collections.singletonList(snapshot.port);
        }
        try {
            return LoopbackAdbScan.findEphemeral(() -> false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Collections.emptyList();
        }
    }

    private static String lanIpv4(Context app) {
        try {
            return KeepADBNetwork.get(app).getWifiIpv4Address();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
