package de.hohnepeople.keepadb;

import android.Manifest;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Monitors Wi-Fi connectivity and Wireless Debugging state to perform allowed automatic recovery
 * and to report verified WLAN endpoints when the user enabled the webhook.
 *
 * <p>The service always uses the connected-device foreground type and adds the location type
 * when precise location permission is granted. A background start can lack the eligibility needed
 * for that type, especially on Android 14 and newer; the service retries with connected-device
 * only and trusted-network checks remain fail-closed while Wi-Fi identity is masked. The optional
 * background-location permission can make identity available after a background start. Current
 * rules and the limits of the historical measurements are in docs/trusted-networks.md.
 */
public class KeepADBService extends Service {
    private static final String TAG = "KeepADBService";

    private ContentObserver adbContentObserver;
    private ConnectivityManager.NetworkCallback networkCallback;
    // #867: follows the system default network (also a VPN coming up or going away) so a webhook
    // report can be repeated after a change; it does not drive any ADB or Keep-Alive decision.
    private ConnectivityManager.NetworkCallback defaultNetworkCallback;
    private Network lastDefaultNetwork;
    private boolean isRegisteredObserver = false;
    private boolean isRegisteredNetworkCallback = false;
    private boolean foregroundReady = false;
    // Network callbacks may overlap during a Wi-Fi handover. Keep the callback's own view so a
    // late onLost(old) cannot invalidate the still-live onAvailable(new) connection.
    private final Set<Network> availableWifiNetworks = ConcurrentHashMap.newKeySet();
    private static final long RECHECK_MIN_INTERVAL_MS = 300;
    private long lastRecheckTime = 0;
    private final Runnable accessPointRecheck = this::recheckAndEnable;
    // #1156: last BSSID woken up for an AP-change recovery check, so stationary RSSI updates on
    // an untrusted AP do not re-run recheckAndEnable() on every capabilities callback.
    private String lastAccessPointWakeupBssid;
    // #276: onCapabilitiesChanged() fires on every routine RSSI update, not just a roam, so the
    // re-verification it triggers is throttled independently of recheckAndEnable()'s own debounce.
    private long lastCapabilitiesRecheckTime = 0;
    private static final long CAPABILITIES_RECHECK_MIN_INTERVAL_MS = 5000;

    static boolean shouldRun(Context context) {
        if (context == null) return false;
        // #582: an unreadable value must not count as "on" here -- it falls through to
        // wasLastExplicitIntentOff(), which needs no Settings.Global read at all, instead of a
        // guessed true/false deciding whether the foreground service keeps running.
        Boolean adbEnabledOrNull = KeepADB.isEnabledOrNull(context, "service_should_run");
        // #1069: while the fixed port may be open, the service watches the network to close it.
        return (KeepADBPreferences.isKeepAliveEffective(context)
                && (Boolean.TRUE.equals(adbEnabledOrNull) || !KeepADB.wasLastExplicitIntentOff(context)))
                || KeepADBFixedPort.needsWatch(context);
    }

    /** #1069: whether a service instance is in the foreground; guarded by itself. */
    private static final Object FOREGROUND_LOCK = new Object();
    private static boolean foregroundRunning;

    private static void setForegroundRunning(boolean running) {
        synchronized (FOREGROUND_LOCK) {
            foregroundRunning = running;
            FOREGROUND_LOCK.notifyAll();
        }
    }

    /**
     * #1069: waits up to {@code timeoutMs} until the service runs in the foreground, so the fixed
     * port is never opened without its watcher. Off the main thread only: the promotion itself
     * happens there.
     */
    static boolean awaitForeground(long timeoutMs) {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        synchronized (FOREGROUND_LOCK) {
            while (!foregroundRunning) {
                long left = end - SystemClock.elapsedRealtime();
                if (left <= 0) return false;
                try {
                    FOREGROUND_LOCK.wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return true;
        }
    }

    static void sync(Context context) {
        KeepADBWarningState.observe(context);
        // #1223 (review): also when the start below is refused before the service runs.
        KeepADBPeriodicReport.cancelIfIneligible(context);
        boolean shouldRun = shouldRun(context);
        Boolean adbEnabledOrNull = KeepADB.isEnabledOrNull(context, "service_sync");
        KeepADBDiagnostics.event(context, "service_sync", "state_change",
                shouldRun ? "start_requested" : "stop_requested",
                "keepAlive=" + KeepADBPreferences.isKeepAliveEffective(context)
                        + " adbWifi=" + adbEnabledOrNull
                        + " lastIntentOff=" + KeepADB.wasLastExplicitIntentOff(context));
        if (shouldRun) {
            start(context);
        } else {
            stop(context);
        }
    }

    /** #1099: whether a service instance is in the foreground right now. */
    static boolean isForegroundRunning() {
        synchronized (FOREGROUND_LOCK) {
            return foregroundRunning;
        }
    }

    static void setForegroundRunningForTests(boolean running) {
        setForegroundRunning(running);
    }

    /**
     * #1172: a startForegroundService() for a service that is not in the foreground has not
     * reached onStartCommand() yet. Stopping it now crashes the process (startForeground() was
     * never called), so stop() leaves it to onStartCommand(), which stops itself when the service
     * should not run. Static, so a process restart cannot leave it set, and bounded: Android
     * kills the app anyway when a requested start is not promoted within its 10 s timeout.
     * Cleared only once onStartCommand() ran startForeground() (or gave up), and checked together
     * with the system call under {@link #START_STOP_LOCK}: stop() also runs on worker threads.
     */
    private static final long START_PENDING_MAX_MS = 20_000L;
    private static final Object START_STOP_LOCK = new Object();
    /** elapsedRealtime() of the pending start request, or -1 when none is pending. */
    private static volatile long startPendingSinceMs = -1L;

    private static void clearStartPending() {
        synchronized (START_STOP_LOCK) {
            startPendingSinceMs = -1L;
        }
    }

    private static void requestForegroundStart(Context context, Intent intent) {
        synchronized (START_STOP_LOCK) {
            long previousStartPendingSinceMs = startPendingSinceMs;
            if (!isForegroundRunning()) startPendingSinceMs = SystemClock.elapsedRealtime();
            try {
                context.startForegroundService(intent);
            } catch (RuntimeException e) {
                startPendingSinceMs = previousStartPendingSinceMs;
                throw e;
            }
        }
    }

    private static boolean isStartPending() {
        long since = startPendingSinceMs;
        return since >= 0 && SystemClock.elapsedRealtime() - since < START_PENDING_MAX_MS;
    }

    static void resetStartPendingForTests() {
        clearStartPending();
    }

    /** #1103: minimum interval between refused-background-start hint toasts. */
    static final long BACKGROUND_HINT_COOLDOWN_MS = 30_000L;
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final Object BACKGROUND_HINT_LOCK = new Object();
    /** #1103: bumped when a tile trampoline takes over, canceling only pending hints from that tap. */
    private static long backgroundHintGeneration;
    private static long lastBackgroundHintShownAtMs = -BACKGROUND_HINT_COOLDOWN_MS;

    /**
     * #1103: cancels refusal hints already queued during the current tile tap because the
     * trampoline activity is taking over the start. Later unrelated refusals keep their hint.
     */
    static void cancelPendingBackgroundStartHint() {
        synchronized (BACKGROUND_HINT_LOCK) {
            backgroundHintGeneration++;
        }
    }

    private static boolean claimBackgroundStartHint(long generation) {
        synchronized (BACKGROUND_HINT_LOCK) {
            if (generation != backgroundHintGeneration) return false;
            long now = SystemClock.elapsedRealtime();
            if (now - lastBackgroundHintShownAtMs < BACKGROUND_HINT_COOLDOWN_MS) return false;
            lastBackgroundHintShownAtMs = now;
            return true;
        }
    }

    static void resetBackgroundStartHintForTests() {
        synchronized (BACKGROUND_HINT_LOCK) {
            backgroundHintGeneration = 0L;
            lastBackgroundHintShownAtMs = -BACKGROUND_HINT_COOLDOWN_MS;
        }
    }

    static boolean start(Context context) {
        return start(context, true);
    }

    static boolean start(Context context, boolean showRefusalHint) {
        Intent intent = new Intent(context, KeepADBService.class);
        try {
            requestForegroundStart(context, intent);
            KeepADBDiagnostics.event(context, "service_start", "system", "requested", "foreground=true");
            return true;
        } catch (RuntimeException e) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && e instanceof android.app.ForegroundServiceStartNotAllowedException) {
                // #1099: Android 12+ refuses a start from the background unless KeepADB is exempt
                // from battery optimization. Harmless while an instance already runs in the foreground.
                Log.w(TAG, "Background start of the KeepADB foreground service refused", e);
                KeepADBDiagnostics.event(context, "service_start", "system", "failed",
                        "background_start_not_allowed");
                if (showRefusalHint) {
                    // Checked when posted: a tile trampoline launched later in the same tap cancels
                    // this pending hint without suppressing later unrelated refusals (#1103).
                    final long generation;
                    synchronized (BACKGROUND_HINT_LOCK) {
                        generation = backgroundHintGeneration;
                    }
                    Context app = context.getApplicationContext();
                    MAIN_HANDLER.post(() -> {
                        if (isForegroundRunning() || !claimBackgroundStartHint(generation)) return;
                        android.widget.Toast.makeText(app,
                                KeepADBLocaleHelper.wrapContext(app).getString(
                                        R.string.keep_alive_background_start_refused_toast),
                                android.widget.Toast.LENGTH_LONG).show();
                    });
                }
                return false;
            }
            Log.e(TAG, "Failed to request KeepADB foreground service start", e);
            KeepADBDiagnostics.event(context, "service_start", "system", "failed", "runtime_exception");
            return false;
        }
    }

    static void stop(Context context) {
        // #1223: an ineligible refresh alarm ends now, also when the stop itself is deferred.
        KeepADBPeriodicReport.cancelIfIneligible(context);
        if (KeepADBFixedPort.needsWatch(context)) {
            // #1069: the fixed port may be open; the watcher stays until its teardown settled,
            // which syncs the service again.
            KeepADBDiagnostics.event(context, "service_stop", "state_change", "deferred",
                    "fixed_port_may_be_open");
            return;
        }
        Intent intent = new Intent(context, KeepADBService.class);
        synchronized (START_STOP_LOCK) {
            if (isStartPending()) {
                // #1172: onStartCommand() re-checks shouldRun() and stops the service itself.
                KeepADBDiagnostics.event(context, "service_stop", "state_change", "deferred",
                        "start_pending");
                return;
            }
            KeepADBPeriodicReport.cancel(context);
            context.stopService(intent);
        }
        KeepADBDiagnostics.event(context, "service_stop", "state_change", "requested", "stopService");
    }

    /**
     * The Keep-Alive auto-enable preconditions, re-evaluated as a {@link KeepADB.EnableGuard}
     * immediately before a debounced automatic enable actually writes (#310). Both signals are
     * read fresh: the Keep-Alive setting may have been switched off, and the device may have
     * moved to a network that is no longer on the trusted allowlist, while the enable sat in the
     * TOGGLE_COOLDOWN_MS window. Deliberately static and lock-free -- KeepADB invokes it while
     * holding {@code KeepADB.class}, so taking this service's own monitor here (as the
     * synchronized {@link #recheckAndEnable()} does on the way *in*) would invert the lock order.
     *
     * <p>#245 stays intact: the trust/Keep-Alive policy lives here at the automatic call site,
     * never inside the toggle facade, so a manual toggle can never be gated by either.
     *
     * <p>#348: {@link KeepADBTrustedNetwork#isCurrentNetworkTrusted} alone is not enough. In
     * {@code MODE_ALL_WIFI} it trusts unconditionally, without ever asking whether a Wi-Fi
     * transport is actually connected right now -- a device can keep that mode set while Wi-Fi
     * dropped in the background moments earlier. The active-transport check must gate the
     * decision independently, matching the invariant {@link
     * KeepADBEndpoint#maybeSendRecoveryPulse} already established for the recovery pulse (#296).
     */
    static boolean isAutoEnableStillPermitted(Context context) {
        // #496: re-checked here too, atomically with the write itself (this guard runs inside
        // KeepADB's lock, immediately before the actual Settings.Global call) -- not just at the
        // call sites that decide whether to schedule an attempt in the first place. Closes the
        // narrow race where two automatic triggers both pass the call-site pre-check before
        // either's write lands and the first one's mismatch engages the backoff.
        return isAutoEnableStillPermittedIgnoringBackoff(context)
                && !KeepADB.isAutomaticEnableBackoffBlockedForCurrentAccessPoint(context);
    }

    /**
     * #670: every {@link #isAutoEnableStillPermitted} condition except the #496 automatic-enable
     * backoff. For explicit user confirmations (the trust prompt's "allow"): the backoff only
     * throttles <em>automatic</em> retries and is reset by the manual {@link KeepADB#setEnabled}
     * source anyway, while the Keep-Alive, Wi-Fi and trust conditions must still hold.
     */
    static boolean isAutoEnableStillPermittedIgnoringBackoff(Context context) {
        return KeepADBPreferences.isKeepAliveEffective(context)
                && isWifiConnected(context)
                && KeepADBTrustedNetwork.isCurrentNetworkTrusted(context);
    }

    /**
     * #352: the synchronous {@code KeepADBEndpoint.getWifiIpAddress()} fallback below reads a
     * {@code WifiInfo} snapshot that can be stale -- e.g. briefly still reporting a just-dropped
     * connection's address. Falling back to it unconditionally would let that staleness produce
     * a false "connected" when {@link KeepADBNetwork}'s live, callback-driven state has already
     * and correctly answered "no". The fallback is therefore only trusted while this tracker's
     * negative answer is not "disconnected" but "unknown".
     *
     * <p>Review repair on top of #352/#390: that condition used to be {@link
     * KeepADBNetwork#isWifiCallbackRegistered()} alone, which covered only one of the two ways
     * the tracker can fail to know. Registration succeeds synchronously, but the framework
     * delivers the first callback asynchronously, so between {@link KeepADBNetwork#get} and that
     * first delivery the tracked maps are empty for reasons that have nothing to do with Wi-Fi
     * being off -- and "registered" was already true. The first call in a process therefore
     * deterministically answered "no Wi-Fi" even on a connected network, which since #348 gates
     * automatic re-enable, and also drives the tile/notification state. #390
     * introduced exactly the right predicate for this ({@link
     * KeepADBNetwork#isWifiTrackingAuthoritative()}, registered <em>and</em> observed) but applied
     * it only to the endpoint-address path; this call site now uses it too.
     */
    /** #1052: why an automatic re-enable may not run right now, shared by both callers. */
    enum AutoEnableBlock {
        /** Nothing blocks it: an attempt is due. */
        NONE(null),
        /** The current Wi-Fi network is not trusted (#446 prompt is the caller's to show). */
        UNTRUSTED_NETWORK("untrusted_network"),
        /** #1245: the trust gate blocked because the identity is unreadable (e.g. reassociating). */
        IDENTITY_UNAVAILABLE("identity_unavailable"),
        /** #1245: the trust gate blocked an open network or captive portal (#997). */
        OPEN_NETWORK("open_network"),
        /** #496/#536: the previous automatic write was accepted but never read back as on. */
        RECOVERY_BACKOFF(null);

        /** #1245: the log and diagnostics detail of a trust-gate block; null for the others. */
        final String trustDetail;

        AutoEnableBlock(String trustDetail) {
            this.trustDetail = trustDetail;
        }

        /** Whether the trust gate, not the readback backoff, blocked the attempt. */
        boolean isTrustBlock() {
            return trustDetail != null;
        }
    }

    /**
     * #1052: the decision the content observer and the keep-alive heartbeat both make before an
     * automatic re-enable, in the same order: trust first, then the readback backoff. The callers
     * keep their own logs, diagnostics and refreshes.
     */
    static AutoEnableBlock autoEnableBlock(Context context) {
        // #1245: one evaluation both decides the block and names its reason, so a network that
        // changes between two reads cannot be logged as something it was not.
        switch (KeepADBTrustedNetwork.blockReason(KeepADBTrustedNetwork.evaluateCurrent(context))) {
            case IDENTITY_UNAVAILABLE:
                return AutoEnableBlock.IDENTITY_UNAVAILABLE;
            case OPEN_NETWORK:
                return AutoEnableBlock.OPEN_NETWORK;
            case UNTRUSTED_NETWORK:
                return AutoEnableBlock.UNTRUSTED_NETWORK;
            default:
                break;
        }
        if (KeepADB.isAutomaticEnableBackoffBlockedForCurrentAccessPoint(context)) {
            return AutoEnableBlock.RECOVERY_BACKOFF;
        }
        return AutoEnableBlock.NONE;
    }

    /**
     * #1052: what both callers do with the result of their automatic re-enable (each calls
     * {@code KeepADB.setEnabled} with its own literal source and {@link
     * #isAutoEnableStillPermitted} as the write-time guard). A missing {@code WRITE_SECURE_SETTINGS}
     * grant shows the permission hint; #795: every other failure (manual intent pending #780, guard
     * abort, rejected write, superseded) is no permission problem and is only logged.
     *
     * @return whether the attempt failed for lack of the permission; the caller then stops, so
     *         nothing it would do next replaces the hint
     */
    static boolean handleAutoEnableResult(Context context, KeepADB.ToggleResult result) {
        if (result.isPermissionFailure()) {
            Log.e(TAG, "Failed to auto-enable Wireless Debugging (WRITE_SECURE_SETTINGS missing?)");
            KeepADBNotification.showPermissionMissing(context);
            return true;
        }
        if (!result.isSuccess()) {
            Log.i(TAG, "Automatic re-enable not applied: " + result);
        }
        return false;
    }

    static boolean isWifiConnected(Context context) {
        if (KeepADBNetwork.get(context).isWifiConnected()) {
            return true;
        }
        if (KeepADBNetwork.get(context).isWifiTrackingAuthoritative()) {
            return false;
        }
        return KeepADBEndpoint.getWifiIpAddress(context) != null || activeNetworkIsWifi(context);
    }

    /**
     * #1056: the rest of the not-yet-authoritative fallback. {@link KeepADBEndpoint#getWifiIpAddress}
     * only finds an IPv4 address, so an IPv6-only Wi-Fi read as "no Wi-Fi" there. The active
     * network with a Wi-Fi transport counts as well; a VPN on top of Wi-Fi carries that transport
     * too, as the setup assistant's own check accepted before #1047.
     */
    private static boolean activeNetworkIsWifi(Context context) {
        try {
            android.net.ConnectivityManager manager =
                    context.getSystemService(android.net.ConnectivityManager.class);
            if (manager == null) return false;
            android.net.Network active = manager.getActiveNetwork();
            android.net.NetworkCapabilities capabilities =
                    active == null ? null : manager.getNetworkCapabilities(active);
            return capabilities != null
                    && capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        // #496: a fresh service instance is one of the explicit triggers that reopens the
        // automatic re-enable backoff, so a restart (whether user-initiated or after the system
        // killed the process) always gets a clean, un-blocked first attempt.
        KeepADB.resetAutomaticEnableBackoff();
        // #864: what happened while no service observed it is unknown; an older manual exemption
        // from the untrusted-Wi-Fi shutdown ends here.
        KeepADBUntrustedShutdown.onObservationResumed(this);
        long lastHeartbeat = KeepADBPreferences.getServiceLastHeartbeat(this);
        if (lastHeartbeat > 0) {
            long gapMs = System.currentTimeMillis() - lastHeartbeat;
            KeepADBDiagnostics.event(this, "service_create", "lifecycle", "restarted", "heartbeatGapMs=" + gapMs);
            Log.i(TAG, "onCreate: service (re)started, " + gapMs + "ms since last heartbeat"
                    + (gapMs > 90_000 ? " -- process was likely killed and restarted by the system" : ""));
        } else {
            KeepADBDiagnostics.event(this, "service_create", "lifecycle", "first_start", "no_prior_heartbeat");
            Log.i(TAG, "onCreate: service starting for the first time (no prior heartbeat)");
        }
    }

    /**
     * Requests the connected-device type and, when precise location is granted, the location
     * type needed for Wi-Fi identity checks. Android may reject location promotion from a
     * background start; on that path onStartCommand retries with connected-device only. See
     * docs/trusted-networks.md for the user-visible permission and fail-closed behavior.
     */
    static int determineForegroundServiceType(Context context) {
        int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
        if (context != null
                && context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
        }
        return type;
    }

    /**
     * Wrapper around startForeground so tests can exercise both the requested type and a denied
     * location-type promotion without mocking the Android service API.
     */
    void promoteToForeground(int serviceType) {
        KeepADBLockScreen.startForeground(this, KeepADBNotification.NOTIFICATION_ID,
                KeepADBNotification.getServiceNotification(this), serviceType);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        KeepADBDiagnostics.event(this, "service_start_command", "lifecycle", "received",
                "startId=" + startId + " flags=" + flags);
        Log.d(TAG, "onStartCommand startId=" + startId + " flags=" + flags);
        int serviceType = determineForegroundServiceType(this);
        try {
            promoteToForeground(serviceType);
        } catch (SecurityException locationDenied) {
            // Android can reject location promotion when this service starts from the background.
            // Keep the service available with its connected-device type, but do not treat a masked
            // Wi-Fi identity as trusted until a later eligible start can read it.
            if ((serviceType & ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) == 0) {
                // No location bit was requested in the first place, so this is not the known
                // background/location restriction -- behave exactly as before.
                KeepADBDiagnostics.event(this, "service_start_command", "lifecycle", "failed",
                        "foreground_promotion_exception");
                failForegroundStart(startId, locationDenied);
                return START_NOT_STICKY;
            }
            int fallbackType = serviceType & ~ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            KeepADBDiagnostics.event(this, "service_start_command", "lifecycle", "retrying",
                    "foreground_promotion_denied_location fallbackType=" + fallbackType);
            Log.w(TAG, "startForeground denied type=location from background; "
                    + "retrying with connectedDevice only (#629)", locationDenied);
            try {
                promoteToForeground(fallbackType);
            } catch (RuntimeException fallbackFailed) {
                KeepADBDiagnostics.event(this, "service_start_command", "lifecycle", "failed",
                        "foreground_promotion_exception_after_fallback");
                failForegroundStart(startId, fallbackFailed);
                return START_NOT_STICKY;
            }
        } catch (RuntimeException e) {
            KeepADBDiagnostics.event(this, "service_start_command", "lifecycle", "failed",
                    "foreground_promotion_exception");
            failForegroundStart(startId, e);
            return START_NOT_STICKY;
        }
        // #1172: startForeground() ran, so a stop can no longer crash the process.
        clearStartPending();
        if (!shouldRun(this)) {
            foregroundReady = false;
            setForegroundRunning(false);
            Log.i(TAG, "onStartCommand: service should not run; stopping foreground mode");
            KeepADBDiagnostics.event(this, "service_start_command", "lifecycle", "stopped", "should_not_run");
            KeepADBPeriodicReport.cancel(this);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        foregroundReady = true;
        heartbeatNow();
        registerAdbObserver();
        registerNetworkCallback();
        startHeartbeatTicker();
        setForegroundRunning(true);
        KeepADBDiagnostics.event(this, "service_start_command", "lifecycle", "ready", "foreground=true");
        // #976: opt-in periodic webhook refresh while Keep-Alive and Webhook Sync are both active.
        KeepADBPeriodicReport.sync(this);
        recheckAndEnable();
        return START_STICKY;
    }

    private void failForegroundStart(int startId, RuntimeException cause) {
        clearStartPending();
        // #1223: this start never reached onStartCommand's sync; an alarm armed earlier for a
        // Keep-Alive that is now off must not outlive it.
        KeepADBPeriodicReport.cancelIfIneligible(this);
        foregroundReady = false;
        setForegroundRunning(false);
        stopHeartbeatTicker();
        unregisterAdbObserver();
        unregisterNetworkCallback();
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (RuntimeException cleanupError) {
            Log.w(TAG, "Failed to remove foreground notification after startup failure", cleanupError);
        }
        boolean stopRequested = stopSelfResult(startId);
        Log.e(TAG, "Failed to enter foreground mode; cleanup requested=" + stopRequested, cause);
        KeepADBDiagnostics.event(this, "service_start_command", "lifecycle", "stopped",
                "foreground_promotion_failed cleanupRequested=" + stopRequested);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        KeepADBDiagnostics.event(this, "service_destroy", "lifecycle", "started", "foregroundReady=" + foregroundReady);
        Log.w(TAG, "onDestroy: service stopping");
        foregroundReady = false;
        setForegroundRunning(false);
        stopHeartbeatTicker();
        // #864: no shutdown confirmation may outlive the observation it belongs to.
        KeepADBUntrustedShutdown.onObservationStopped();
        if (!shouldRun(this)) {
            KeepADBPeriodicReport.cancel(this);
        } else {
            // #1223: shouldRun() also holds for the fixed-port watch alone.
            KeepADBPeriodicReport.cancelIfIneligible(this);
        }
        unregisterAdbObserver();
        unregisterNetworkCallback();
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (RuntimeException cleanupError) {
            Log.w(TAG, "Failed to remove foreground notification on destroy", cleanupError);
        }
        KeepADBDiagnostics.event(this, "service_destroy", "lifecycle", "completed", "foreground=false");
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        KeepADBDiagnostics.event(this, "service_task_removed", "lifecycle", "received", "task_swiped");
        Log.w(TAG, "onTaskRemoved: app task was swiped away from recents");
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        Log.w(TAG, "onTrimMemory: level=" + level + " -- system is reclaiming memory, may kill this process next");
        KeepADBDiagnostics.event(this, "service_trim_memory", "system", "received", "level=" + level);
    }

    private void heartbeatNow() {
        KeepADBWarningState.observe(this);
        KeepADBPreferences.setServiceLastHeartbeatNow(this);
        if (!foregroundReady) return;
        // #1069: also catches Wifi-ADB switched off outside KeepADB and a missed network change.
        KeepADBFixedPort.evaluate(this, "service_heartbeat");
        KeepADBFixedPort.recheckWithoutKey(this, "service_heartbeat");
        // #763: the minute tick finishes an expired force mode (state cleared, notice delivered).
        // The trust gate never waits for this: it reads the pure deadline itself.
        KeepADBForceMode.finishIfExpired(this);
        // #1000: same for the Wifi-ADB timer; the Keep-Alive gate reads its deadline itself.
        KeepADBTimer.finishIfExpired(this);
        // #566: read-only, debug-build-only minute snapshot; a no-op in release builds.
        KeepADBDiagnostics.snapshot(this);
        // #881: a sparse webhook re-attempt while a failure episode lasts (at most every 15 min).
        KeepADBRegisterClient.reattemptStaleEpisode(this);
        // #892: expired report history entries leave the disk even while nothing new is recorded.
        KeepADBReportHistory.pruneStored(this);
        // #582: an unreadable value is not treated as "on" -- it falls through to
        // recheckAndEnable() below, which re-derives every gate itself (including its own safe
        // read) instead of skipping straight to the "already on" health check on an unconfirmed
        // value.
        if (Boolean.TRUE.equals(KeepADB.isEnabledOrNull(this, "service_heartbeat"))) {
            // #864: bounds the exposure when no network callback fires (e.g. switched on later).
            KeepADBUntrustedShutdown.evaluate(this, "service_heartbeat");
            KeepADBEndpointCoordinator.verifyEndpointHealth(this);
            return;
        }
        // #536: the heartbeat is the long-lived timer that re-triggers a due automatic recheck
        // once the #496 backoff window elapses -- a stored blockedUntil alone never re-fires
        // anything on its own, it only ever gets asked about by whichever event happens to fire
        // next. recheckAndEnable() re-derives every gate itself (Wi-Fi state, trust, the backoff)
        // so this is always safe to call on every tick, whether the backoff is still blocking,
        // already open, or Keep-Alive isn't even armed.
        recheckAndEnable();
    }

    private static final long HEARTBEAT_INTERVAL_MS = 60_000;
    private final Handler heartbeatHandler = new Handler(Looper.getMainLooper());
    private Runnable heartbeatRunnable;

    private void startHeartbeatTicker() {
        stopHeartbeatTicker();
        heartbeatRunnable = () -> {
            heartbeatNow();
            heartbeatHandler.postDelayed(heartbeatRunnable, HEARTBEAT_INTERVAL_MS);
        };
        heartbeatHandler.postDelayed(heartbeatRunnable, HEARTBEAT_INTERVAL_MS);
    }

    private void stopHeartbeatTicker() {
        if (heartbeatRunnable != null) {
            heartbeatHandler.removeCallbacks(heartbeatRunnable);
            heartbeatRunnable = null;
        }
    }

    private void registerAdbObserver() {
        if (isRegisteredObserver) return;
        try {
            adbContentObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange, Uri uri) {
                    super.onChange(selfChange, uri);
                    Log.d(TAG, "ContentObserver: adb_wifi_enabled changed");
                    // #582: read once and reuse below instead of the four separate (and equally
                    // unguarded) isEnabled() calls this callback used to make. An unreadable value
                    // is treated as "unknown", not "off": noteObservedEnabled() below only fires on
                    // a positively known "on" (an unconfirmed read is not evidence the pairing
                    // dialog was confirmed), and every "adb_wifi_enabled is off" branch below only
                    // fires on a positively known "off" -- an unknown value takes neither branch,
                    // i.e. no automatic re-enable write and no stop, exactly the "no automatic
                    // write on an unknown value" rule this issue is about. The next successful read
                    // (next heartbeat tick, or the next change this observer fires on) revisits it.
                    Boolean adbEnabledOrNull = KeepADB.isEnabledOrNull(KeepADBService.this, "content_observer");
                    KeepADBDiagnostics.event(KeepADBService.this, "state_observed", "content_observer",
                            "changed", "adbWifi=" + adbEnabledOrNull);
                    if (Boolean.FALSE.equals(adbEnabledOrNull)) {
                        // #1069: tcpip:<port> outlives this off, also one made in Android's
                        // settings: close the fixed port before any recovery or stop below.
                        KeepADBFixedPort.requestTeardown(KeepADBService.this, "observed_off");
                        // #864: the session ended, so does a manual exemption from the shutdown.
                        KeepADBUntrustedShutdown.onSessionEnded(KeepADBService.this);
                        // #1068: also an off in Android's settings ends the active profile.
                        KeepADBProfiles.onWifiAdbOff(KeepADBService.this);
                    }
                    if (Boolean.FALSE.equals(adbEnabledOrNull) && KeepADB.isRecoveryPulseActive()) {
                        // #1177: keep the off bookkeeping, but let the pulse handle re-enabling.
                        KeepADBDiagnostics.event(KeepADBService.this, "recovery_or_stop",
                                "content_observer", "skipped", "reason=recovery_pulse_active");
                        return;
                    }
                    if (Boolean.TRUE.equals(adbEnabledOrNull)) {
                        // #496: the readback now reflects "on" -- e.g. the user confirmed
                        // Android's pairing dialog independently -- so the automatic-enable
                        // backoff reopens instead of waiting out its fallback timer. Ahead of the
                        // foreground gate, like the network-generation bookkeeping in the
                        // NetworkCallback below.
                        //
                        // #500: no longer unconditional. Our own accepted-but-reverted write also
                        // surfaces here as a momentary "on", and resetting on it cleared the very
                        // backoff that write had just engaged -- so the following revert looked
                        // like a fresh unblocked cycle and the 1.5s retry loop continued. While an
                        // attempt of ours is awaiting its verdict, only that verdict decides.
                        KeepADB.noteObservedEnabled();
                    }
                    if (!foregroundReady) {
                        Log.d(TAG, "Ignoring state change before foreground promotion");
                        return;
                    }
                    if (KeepADBPreferences.isKeepAliveEffective(KeepADBService.this)) {
                        if (isWifiConnected(KeepADBService.this) && Boolean.FALSE.equals(adbEnabledOrNull)) {
                            if (KeepADB.consumeUserDisabled() || KeepADB.wasLastExplicitIntentOff(KeepADBService.this)) {
                                Log.i(TAG, "Wireless Debugging manually disabled by user; stopping service");
                                KeepADBDiagnostics.event(KeepADBService.this, "recovery_or_stop", "content_observer",
                                        "stopped", "user_disabled");
                                stop(KeepADBService.this);
                                KeepADBEndpointCoordinator.refresh(KeepADBService.this);
                                KeepADBWidget.refreshAll(KeepADBService.this);
                                return;
                            } else {
                                AutoEnableBlock block = autoEnableBlock(KeepADBService.this);
                                switch (block) {
                                    case UNTRUSTED_NETWORK:
                                    case IDENTITY_UNAVAILABLE:
                                    case OPEN_NETWORK: {
                                        String reason = block.trustDetail;
                                        Log.i(TAG, "Wireless Debugging dropped; not auto re-enabling (" + reason + ")");
                                        KeepADBDiagnostics.event(KeepADBService.this, "recovery_or_stop", "content_observer",
                                                "blocked", reason);
                                        // #446: the block used to be silent. Ask once per access
                                        // point instead; the prompt itself never trusts anything.
                                        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(KeepADBService.this);
                                        break;
                                    }
                                    case RECOVERY_BACKOFF:
                                        // #496: the previous automatic attempt's write was accepted
                                        // but its readback never flipped on -- wait for one of the
                                        // recognized reset triggers instead of retrying on every
                                        // ContentObserver callback, which is exactly the fast loop
                                        // this bounds (a write the OS accepts and then reverts
                                        // re-fires this very callback).
                                        Log.i(TAG, "Automatic re-enable paused after a readback mismatch"
                                                + " (#496); waiting for a reset trigger");
                                        KeepADBDiagnostics.event(KeepADBService.this, "recovery_or_stop", "content_observer",
                                                "blocked", "reason=recovery_backoff_active");
                                        break;
                                    case NONE:
                                    default:
                                        Log.i(TAG, "Wireless Debugging dropped while Wi-Fi connected; re-enabling...");
                                        if (handleAutoEnableResult(KeepADBService.this, KeepADB.setEnabled(
                                                KeepADBService.this, true, "content_observer",
                                                KeepADBService::isAutoEnableStillPermitted))) {
                                            return;
                                        }
                                        break;
                                }
                            }
                        } else if (Boolean.FALSE.equals(adbEnabledOrNull)) {
                            if (KeepADB.consumeUserDisabled() || KeepADB.wasLastExplicitIntentOff(KeepADBService.this)) {
                                Log.i(TAG, "Wireless Debugging explicitly disabled by user; stopping service");
                                KeepADBDiagnostics.event(KeepADBService.this, "recovery_or_stop", "content_observer",
                                        "stopped", "user_disabled");
                                stop(KeepADBService.this);
                            } else {
                                Log.i(TAG, "Wireless Debugging dropped while Wi-Fi disconnected; keeping service alive for reconnect");
                                KeepADBDiagnostics.event(KeepADBService.this, "recovery_or_stop", "content_observer",
                                        "waiting_wifi", "keep_alive_active");
                            }
                        }
                    } else if (Boolean.FALSE.equals(adbEnabledOrNull)) {
                        stop(KeepADBService.this);
                    }
                    KeepADBEndpointCoordinator.refresh(KeepADBService.this);
                    KeepADBWidget.refreshAll(KeepADBService.this);
                }
            };
            getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(KeepADB.KEY),
                    false,
                    adbContentObserver);
            isRegisteredObserver = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to register content observer for adb_wifi_enabled", e);
            KeepADBDiagnostics.event(this, "content_observer", "service", "failed", "registration_exception");
        }
    }

    private void unregisterAdbObserver() {
        if (!isRegisteredObserver || adbContentObserver == null) return;
        ContentObserver observer = adbContentObserver;
        isRegisteredObserver = false;
        adbContentObserver = null;
        try {
            getContentResolver().unregisterContentObserver(observer);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to unregister content observer", e);
        }
    }

    private void registerNetworkCallback() {
        if (isRegisteredNetworkCallback) return;
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            if (cm == null) return;
            NetworkRequest request = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build();
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    if (network != null) {
                        availableWifiNetworks.add(network);
                    }
                    lastAccessPointWakeupBssid = null;
                    Log.d(TAG, "NetworkCallback: Wi-Fi network available");
                    // #310: advance the generation *before* recheckAndEnable() plans a new
                    // intent, so the new intent is stamped with the network it was planned for
                    // and every intent planned for the previous network is now stale.
                    long generation = KeepADB.noteNetworkChanged();
                    KeepADBDiagnostics.event(KeepADBService.this, "wifi_change", "network_callback",
                            "available", "network generation=" + generation);
                    recheckAndEnable();
                    checkNetworkTrustWhileActive();
                    // #867: the endpoint may be unchanged, but a report sent during the change
                    // may have failed; try again once the callbacks have settled.
                    KeepADBRegisterClient.requestResyncAsync(KeepADBService.this);
                }

                @Override
                public void onLost(Network network) {
                    KeepADBWarningState.observe(KeepADBService.this);
                    if (network != null) {
                        availableWifiNetworks.remove(network);
                    }
                    if (!availableWifiNetworks.isEmpty()) {
                        Log.d(TAG, "Ignoring network loss while another Wi-Fi network remains");
                        return;
                    }
                    lastAccessPointWakeupBssid = null;
                    // #864: a manual exemption from the untrusted-network shutdown ends with Wi-Fi.
                    KeepADBUntrustedShutdown.onSessionEnded(KeepADBService.this);
                    // #1069: leaving the Wi-Fi leaves the trusted network: close the fixed port.
                    KeepADBFixedPort.requestTeardown(KeepADBService.this, "wifi_lost");
                    // #310: unconditional, and ahead of the foregroundReady gate -- a pending
                    // automatic enable can outlive foreground promotion state, and losing the
                    // network invalidates it either way.
                    long generation = KeepADB.noteNetworkChanged();
                    if (!foregroundReady) {
                        Log.d(TAG, "Ignoring network loss before foreground promotion");
                        return;
                    }
                    Log.d(TAG, "NetworkCallback: Wi-Fi network lost");
                    KeepADBDiagnostics.event(KeepADBService.this, "wifi_change", "network_callback",
                            "lost", "network generation=" + generation);
                    KeepADBEndpointCoordinator.invalidateEndpoint(KeepADBService.this);
                    // #349: invalidate the local endpoint and its discovery generation before
                    // queueing remote cleanup. This prevents stale local work from re-registering
                    // the lost endpoint; markUnavailableAsync() then retains a failed cleanup's
                    // last-known registration and reports the error through the register listener.
                    // Refresh comes last so it cannot race ahead of either invalidation step.
                    KeepADBRegisterClient.markUnavailableAsync(KeepADBService.this);
                    KeepADBEndpointCoordinator.refresh(KeepADBService.this);
                    KeepADBWidget.refreshAll(KeepADBService.this);
                }

                // Issue #276: a same-SSID mesh roam (new BSSID, same physical Wi-Fi Network
                // object) fires neither onAvailable() nor onLost() above, so adbd rotating its
                // wireless-debugging port on such a roam previously went undetected until the
                // next 60s heartbeat (KeepADBEndpointCoordinator.verifyEndpointHealth() via
                // heartbeatNow()) -- KeepADBTileService picked up the new endpoint immediately
                // because it re-verifies on every onStartListening(), which is what made the
                // notification lag behind it. onCapabilitiesChanged() is documented (see
                // KeepADBNetwork) to fire at least once on registration for an already-existing
                // network, and is the established Android mechanism for reporting capability
                // changes -- including a roam -- on an already-tracked network, so re-verifying
                // here closes that gap. Throttled since it also fires for routine RSSI updates,
                // not just roams.
                //
                // #310: deliberately does NOT advance KeepADB's network generation. It cannot
                // distinguish a roam from an RSSI update, so counting it would cancel perfectly
                // valid automatic enables at random on a busy link. #1122: use this as a wake-up
                // for the recovery check only if the current association has a different known
                // BSSID from the last attempt, regardless of which Network sent the callback.
                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                    if (!foregroundReady) return;
                    String changedBssid = KeepADB.changedRecoveryAccessPointBssid(KeepADBService.this);
                    if (changedBssid != null) {
                        if (!changedBssid.equalsIgnoreCase(lastAccessPointWakeupBssid)
                                && !heartbeatHandler.hasCallbacks(accessPointRecheck)) {
                            lastAccessPointWakeupBssid = changedBssid;
                            // Coalesce updates arriving inside the main recheck's debounce. The
                            // eventual check still evaluates Wi-Fi, trust and user intent from scratch.
                            heartbeatHandler.postDelayed(accessPointRecheck, RECHECK_MIN_INTERVAL_MS);
                        }
                    } else {
                        lastAccessPointWakeupBssid = null;
                    }
                    // #1180: run trust checks on every capabilities callback (not behind the 5 s
                    // endpoint-health throttle) so roaming onto an untrusted AP is never delayed by
                    // an earlier RSSI update.
                    checkNetworkTrustWhileActive();
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastCapabilitiesRecheckTime < CAPABILITIES_RECHECK_MIN_INTERVAL_MS) return;
                    lastCapabilitiesRecheckTime = now;
                    Log.d(TAG, "NetworkCallback: Wi-Fi capabilities changed; re-verifying cached endpoint");
                    KeepADBDiagnostics.event(KeepADBService.this, "wifi_change", "network_callback",
                            "capabilities_changed", "reverify_triggered");
                    KeepADBEndpointCoordinator.verifyEndpointHealth(KeepADBService.this);
                }
            };
            cm.registerNetworkCallback(request, networkCallback, new Handler(Looper.getMainLooper()));
            isRegisteredNetworkCallback = true;
            registerDefaultNetworkCallback(cm);
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to register network callback", e);
            KeepADBDiagnostics.event(this, "wifi_change", "network_callback", "failed", "registration_exception");
        }
    }

    /**
     * #867: a new default network (Wi-Fi, mobile data or a VPN on top of them) asks the webhook
     * client for a fresh report. Only a change of the default network counts -- capability updates
     * of the same network (signal strength) do not -- and the client coalesces bursts, so this is
     * event-driven, not polling.
     */
    private void registerDefaultNetworkCallback(ConnectivityManager cm) {
        if (defaultNetworkCallback != null) return;
        ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                if (network == null || network.equals(lastDefaultNetwork)) return;
                lastDefaultNetwork = network;
                KeepADBRegisterClient.requestResyncAsync(KeepADBService.this);
            }

            @Override
            public void onLost(Network network) {
                if (network != null && network.equals(lastDefaultNetwork)) {
                    lastDefaultNetwork = null;
                }
            }
        };
        try {
            cm.registerDefaultNetworkCallback(callback, new Handler(Looper.getMainLooper()));
            defaultNetworkCallback = callback;
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to register default network callback", e);
        }
    }

    private void unregisterNetworkCallback() {
        heartbeatHandler.removeCallbacks(accessPointRecheck);
        lastAccessPointWakeupBssid = null;
        if (!isRegisteredNetworkCallback || networkCallback == null) return;
        ConnectivityManager.NetworkCallback callback = networkCallback;
        isRegisteredNetworkCallback = false;
        networkCallback = null;
        availableWifiNetworks.clear();
        ConnectivityManager.NetworkCallback defaultCallback = defaultNetworkCallback;
        defaultNetworkCallback = null;
        lastDefaultNetwork = null;
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            if (cm != null) {
                cm.unregisterNetworkCallback(callback);
                if (defaultCallback != null) {
                    cm.unregisterNetworkCallback(defaultCallback);
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to unregister network callback", e);
        }
    }

    /**
     * #460: {@link #recheckAndEnable()} and the content observer above only ever ask the trust
     * question while Wireless Debugging is currently off and Keep-Alive is deciding whether to
     * turn it back on. That left a gap: roaming onto a new, untrusted access point (or one whose
     * identity has become unreadable) while it was already on raised nothing, and the user found
     * out only after the connection eventually dropped and the silent auto re-enable block hit.
     * This fires from the network callback regardless of that decision, reusing the exact same
     * throttled prompt in {@link KeepADBNetworkTrustPrompt} -- so it never re-alerts for an
     * access point (or identity-unavailable state) already answered or recently shown. The prompt
     * itself never disables anything; only the opt-in #864 policy ({@link
     * KeepADBUntrustedShutdown}) may, and it is off by default.
     */
    private void checkNetworkTrustWhileActive() {
        KeepADBWarningState.observe(this);
        if (!foregroundReady) return;
        // #864: the optional shutdown policy re-derives every condition itself.
        KeepADBUntrustedShutdown.evaluate(this, "network_callback");
        // #1069: the fixed port closes once the network no longer allows it.
        KeepADBFixedPort.evaluate(this, "network_callback");
        // #582: an unreadable value skips this check the same way a confirmed "off" already did --
        // there is nothing to warn about on a state that is not positively known to be "on".
        if (!Boolean.TRUE.equals(KeepADB.isEnabledOrNull(this, "network_callback"))) return;
        if (!isWifiConnected(this)) return;
        if (KeepADBTrustedNetwork.isCurrentNetworkTrusted(this)) return;
        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(this);
    }

    synchronized void recheckAndEnable() {
        KeepADBWarningState.observe(this);
        if (!foregroundReady) {
            Log.d(TAG, "Ignoring recheck before foreground promotion");
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastRecheckTime < RECHECK_MIN_INTERVAL_MS) {
            Log.d(TAG, "recheckAndEnable skipped (<300ms since last check)");
            return;
        }
        lastRecheckTime = now;
        // #582: read once and reuse below for the actual re-enable decision, instead of the two
        // separate (and unguarded) isEnabled() calls this method used to make. An unreadable value
        // must not be treated as "off, so enable it" -- the exact automatic write this method
        // exists to gate -- so only a positively known "off" takes that branch; an unknown value
        // takes neither the "already on" nor the "off, re-enable" path this tick, and the next
        // heartbeat tick (60s later) re-derives it fresh.
        Boolean adbEnabledOrNull = KeepADB.isEnabledOrNull(this, "keep_alive_check");
        KeepADBDiagnostics.heartbeatEvent(this, "recheck_started", "keep_alive_check", "service",
                "started", "wifiConnected=" + isWifiConnected(this) + " adbWifi=" + adbEnabledOrNull);
        if (KeepADBPreferences.isKeepAliveEffective(this) && !KeepADB.wasLastExplicitIntentOff(this)) {
            if (isWifiConnected(this)) {
                if (Boolean.FALSE.equals(adbEnabledOrNull)) {
                    AutoEnableBlock block = autoEnableBlock(this);
                    if (block.isTrustBlock()) {
                        String reason = block.trustDetail;
                        Log.i(TAG, "Wi-Fi connected but automatic enable is blocked (" + reason + ")");
                        KeepADBDiagnostics.heartbeatEvent(this, "recheck_result", "keep_alive_check", "service", "blocked", reason);
                        // #446: same prompt as the content-observer path above. It is throttled
                        // per access point, so the 60s heartbeat cannot turn it into spam.
                        KeepADBNetworkTrustPrompt.onBlockedByUntrustedNetwork(this);
                        KeepADBEndpointCoordinator.refresh(this);
                        KeepADBWidget.refreshAll(this);
                        return;
                    }
                    if (block == AutoEnableBlock.RECOVERY_BACKOFF) {
                        // #496/#536: the previous automatic attempt's write was accepted but its
                        // readback never flipped on (e.g. Android's own Wireless Debugging
                        // pairing dialog was never confirmed). Deferred, not abandoned: this same
                        // heartbeat tick is what will fire the actual retry once the #536 two-stage
                        // window (~2 minutes, then capped at 5) elapses -- no separate re-trigger
                        // needed, and no write happens in the meantime.
                        Log.i(TAG, "Automatic re-enable paused after a readback mismatch (#496); "
                                + "retry deferred until the backoff window elapses");
                        KeepADBDiagnostics.heartbeatEvent(this, "recheck_result", "keep_alive_check", "service", "blocked",
                                "reason=recovery_backoff_active");
                        KeepADBEndpointCoordinator.refresh(this);
                        KeepADBWidget.refreshAll(this);
                        return;
                    }
                    // #536: distinct from the "blocked" outcome above -- the backoff window (if
                    // any) has elapsed and a fresh automatic attempt is due right now, whether
                    // this is the very first one or a scheduled retry.
                    KeepADBDiagnostics.heartbeatEvent(this, "recheck_result", "keep_alive_check", "service", "due",
                            "reason=recheck_due");
                    Log.i(TAG, "Auto-enabling Wireless Debugging (Wi-Fi connected)");
                    if (handleAutoEnableResult(this, KeepADB.setEnabled(this, true, "keep_alive_check",
                            KeepADBService::isAutoEnableStillPermitted))) {
                        return;
                    }
                }
            } else {
                // #536: the third diagnosable waiting state -- no Wi-Fi transport at all, so
                // there is nothing yet to retry against. Distinct from "blocked" (network present,
                // backoff active) and from "due" (network present, attempting now).
                KeepADBDiagnostics.heartbeatEvent(this, "recheck_result", "keep_alive_check", "service", "waiting",
                        "reason=waiting_for_network");
            }
        }
        KeepADBEndpointCoordinator.refresh(this);
        KeepADBWidget.refreshAll(this);
    }

    ContentObserver getAdbContentObserverForTesting() {
        return adbContentObserver;
    }
}
