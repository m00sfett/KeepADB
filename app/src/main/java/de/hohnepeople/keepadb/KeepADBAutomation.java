package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * #998: the opt-in automation interface. Automation apps (Tasker, MacroDroid, Automate, ...) send
 * explicit broadcasts to {@link KeepADBAutomationReceiver}, one of the app's three exported
 * receivers; this class decides what such a request may do. The public contract (action and extra names, the
 * result values) is documented in {@code docs/automation.md} and frozen from 1.15 (first stable
 * release: 1.16.0): later changes are additive only.
 *
 * <p>Security model (maintainer decisions of 2026-11-18, see #998):
 * <ul>
 *   <li>The interface is off by default. While it is off every request is ignored: no reply, only
 *       a local journal line.</li>
 *   <li>Everything that can switch something on (Wifi-ADB on, toggle, Keep-Alive on) needs the
 *       secret token KeepADB generates. The comparison runs in constant time. The token is never
 *       logged, exported, put into diagnostics or into a webhook payload.</li>
 *   <li>Turning off and reading the on/off state need no token; the endpoint (address and port)
 *       is only part of a reply to a request with a valid token.</li>
 *   <li>A Wifi-ADB "on" never bypasses the network protection: it is refused unless Wi-Fi is
 *       connected and the current network allows an automatic enable, re-checked inside the
 *       toggle lock immediately before the write. It does not need an unlocked device; the token
 *       is the authorization.</li>
 *   <li>Requests go through the manual toggle path ({@link KeepADB#SOURCE_AUTOMATION}), so an
 *       automation "off" is the user's intent and Keep-Alive respects it.</li>
 * </ul>
 * A reply is sent only to the package named in {@link #EXTRA_REPLY_PACKAGE}, never as an
 * implicit broadcast. Any app can name any reply package, so a reply is information for the
 * client, never an authorization; {@link #EXTRA_REQUEST_ID} lets a client match a reply to its
 * own request.
 *
 * <p>Any installed app can also send requests in a loop. Requests without a valid token write at
 * most one journal line per kind and {@link #FLOOD_WINDOW_MS}, and the rejection counter is
 * saved at most once per window, so a flood neither churns storage nor pushes useful history out
 * of the diagnostics journal.
 */
final class KeepADBAutomation {
    private KeepADBAutomation() {}

    private static final String ACTION_PREFIX = "de.hohnepeople.keepadb.action.";
    static final String ACTION_WIFI_ADB_ON = ACTION_PREFIX + "WIFI_ADB_ON";
    static final String ACTION_WIFI_ADB_OFF = ACTION_PREFIX + "WIFI_ADB_OFF";
    static final String ACTION_WIFI_ADB_TOGGLE = ACTION_PREFIX + "WIFI_ADB_TOGGLE";
    static final String ACTION_KEEP_ALIVE_ON = ACTION_PREFIX + "KEEP_ALIVE_ON";
    static final String ACTION_KEEP_ALIVE_OFF = ACTION_PREFIX + "KEEP_ALIVE_OFF";
    static final String ACTION_STATUS = ACTION_PREFIX + "STATUS";
    /** The reply KeepADB sends to {@link #EXTRA_REPLY_PACKAGE}. */
    static final String ACTION_RESULT = ACTION_PREFIX + "RESULT";

    static final String EXTRA_TOKEN = "token";
    static final String EXTRA_REPLY_PACKAGE = "reply_package";
    /** Optional, echoed unchanged in the reply so a client can match it; never logged. */
    static final String EXTRA_REQUEST_ID = "request_id";
    static final int MAX_REQUEST_ID_LENGTH = 128;

    static final String EXTRA_REQUEST = "request";
    static final String EXTRA_RESULT = "result";
    static final String EXTRA_WIFI_ADB = "wifi_adb";
    static final String EXTRA_KEEP_ALIVE = "keep_alive";
    static final String EXTRA_IP = "ip";
    static final String EXTRA_PORT = "port";

    /** The values of {@link #EXTRA_RESULT}. */
    enum Result {
        OK("ok"),
        REJECTED_TOKEN("rejected_token"),
        REJECTED_NETWORK("rejected_network"),
        FAILED_PERMISSION("failed_permission"),
        FAILED("failed");

        final String value;

        Result(String value) {
            this.value = value;
        }
    }

    static final int TOKEN_BYTES = 32;

    /** A dotted Java package name; anything else is not used as a reply target. */
    private static final Pattern PACKAGE_NAME =
            Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");

    private static final String EVENT = "automation";

    /** Journal lines and counter writes caused by untokened requests: at most one per window. */
    static final long FLOOD_WINDOW_MS = 10_000L;
    private static volatile LongSupplier clock = SystemClock::elapsedRealtime;
    private static final Object FLOOD_LOCK = new Object();
    /** Journal key -> {elapsed time of the last written line, lines suppressed since}. */
    private static final Map<String, long[]> journalWindows = new HashMap<>();
    /** Rejections counted but not saved yet, and the wall-clock time of the newest one. */
    private static int pendingRejections;
    private static long pendingLastRejectedAt;
    private static long lastRejectionSaveAt;
    private static boolean rejectionSavedOnce;
    /**
     * #1211: the last untokened "off" that did real work: the state it found, when, and its
     * result. An identical repeat within {@link #FLOOD_WINDOW_MS} made no progress to build on.
     */
    private static String lastOffState;
    private static long lastOffAt;
    private static Result lastOffResult;
    /** #1146: the open Settings page, told about new rejections; at most one post is pending. */
    private static volatile Runnable rejectionListener;
    private static final AtomicBoolean rejectionPostPending = new AtomicBoolean();

    /** What a request ended with; {@code null} from {@link #process} means "ignored, no reply". */
    static final class Response {
        final String request;
        final Result result;
        final boolean wifiAdb;
        final boolean keepAlive;
        /** Only set for a request with a valid token and a known endpoint. */
        final String host;
        final int port;
        /**
         * #999: Wifi-ADB is on and KeepADB knows the endpoint, whatever the token. Only the plugin
         * condition reads it; the yes/no is no endpoint and not part of the broadcast reply.
         */
        final boolean endpointKnown;

        Response(String request, Result result, boolean wifiAdb, boolean keepAlive, String host,
                 int port) {
            this(request, result, wifiAdb, keepAlive, host, port, host != null && port > 0);
        }

        Response(String request, Result result, boolean wifiAdb, boolean keepAlive, String host,
                 int port, boolean endpointKnown) {
            this.request = request;
            this.result = result;
            this.wifiAdb = wifiAdb;
            this.keepAlive = keepAlive;
            this.host = host;
            this.port = port;
            this.endpointKnown = endpointKnown;
        }

        boolean hasEndpoint() {
            return host != null && port > 0;
        }
    }

    /** The side effects of a request, a seam so tests do not need a real Wifi-ADB switch. */
    interface Actions {
        /** Wi-Fi is connected and the current network allows an automatic enable. */
        boolean networkAllowsEnable(Context app);

        KeepADB.ToggleResult setWifiAdb(Context app, boolean on, KeepADB.EnableGuard guard);

        boolean isWifiAdbOn(Context app);

        /** #1019: a direct "on" is still waiting in its re-enable gap. */
        boolean isEnablePending();

        void setKeepAlive(Context app, boolean on);

        /** The verified endpoint, or {@code null}. */
        KeepADBEndpointCoordinator.Snapshot endpoint();

        void refreshSurfaces(Context app);
    }

    private static final Actions REAL_ACTIONS = new Actions() {
        @Override
        public boolean networkAllowsEnable(Context app) {
            return KeepADBService.isWifiConnected(app)
                    && KeepADBTrustedNetwork.isCurrentNetworkTrusted(app);
        }

        @Override
        public KeepADB.ToggleResult setWifiAdb(Context app, boolean on, KeepADB.EnableGuard guard) {
            return KeepADB.setEnabled(app, on, KeepADB.SOURCE_AUTOMATION, guard);
        }

        @Override
        public boolean isWifiAdbOn(Context app) {
            KeepADB.State state = KeepADB.getState(app);
            return state == KeepADB.State.ENABLED_CONNECTED
                    || state == KeepADB.State.ENABLED_DISCONNECTED;
        }

        @Override
        public boolean isEnablePending() {
            return KeepADB.isManualEnablePending();
        }

        @Override
        public void setKeepAlive(Context app, boolean on) {
            KeepADBPreferences.setKeepAliveEnabled(app, on);
        }

        @Override
        public KeepADBEndpointCoordinator.Snapshot endpoint() {
            return KeepADBEndpointCoordinator.snapshot();
        }

        @Override
        public void refreshSurfaces(Context app) {
            KeepADBService.sync(app);
            KeepADBWidget.refreshAll(app);
            KeepADBEndpointCoordinator.refresh(app);
            KeepADBTileService.requestRefresh(app);
        }
    };

    private static volatile Actions actions = REAL_ACTIONS;

    static void setActionsForTesting(Actions testActions) {
        actions = testActions == null ? REAL_ACTIONS : testActions;
    }

    /** A fake elapsed-time clock for the flood window; {@code null} restores the real one. */
    static void setClockForTesting(LongSupplier testClock) {
        clock = testClock == null ? SystemClock::elapsedRealtime : testClock;
    }

    /** Forgets the in-memory flood state (tests run in one process). */
    static void resetFloodStateForTesting() {
        synchronized (FLOOD_LOCK) {
            journalWindows.clear();
            rejectionPostPending.set(false);
            pendingRejections = 0;
            pendingLastRejectedAt = 0L;
            lastRejectionSaveAt = 0L;
            rejectionSavedOnce = false;
            lastOffState = null;
            lastOffResult = null;
        }
    }

    // ---- Settings -------------------------------------------------------------------------

    static boolean isEnabled(Context context) {
        return KeepADBPreferences.isAutomationEnabled(context);
    }

    /** Turns the interface on; the first time, a token is generated (Q12). */
    static void enable(Context context) {
        if (KeepADBPreferences.getAutomationToken(context) == null) {
            KeepADBPreferences.setAutomationToken(context, generateToken(new SecureRandom()));
        }
        KeepADBPreferences.setAutomationEnabled(context, true);
        KeepADBDiagnostics.event(context, EVENT, "settings", "enabled", "interface");
        // #999: hosts that got "unknown" while the interface was off query again now.
        KeepADBTaskerPlugin.onInterfaceSwitched(context);
    }

    /** Turns the interface off; the token is kept, so re-enabling keeps automations working. */
    static void disable(Context context) {
        KeepADBPreferences.setAutomationEnabled(context, false);
        KeepADBDiagnostics.event(context, EVENT, "settings", "disabled", "interface");
        KeepADBTaskerPlugin.onInterfaceSwitched(context);
    }

    /** A new token; the old one stops working at once. The rejection counter starts again. */
    static String regenerateToken(Context context) {
        String token = generateToken(new SecureRandom());
        KeepADBPreferences.setAutomationToken(context, token);
        synchronized (FLOOD_LOCK) {
            pendingRejections = 0;
            pendingLastRejectedAt = 0L;
            KeepADBPreferences.resetAutomationRejections(context);
        }
        KeepADBDiagnostics.event(context, EVENT, "settings", "token_regenerated", "interface");
        return token;
    }

    static String generateToken(SecureRandom random) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }

    /** Whether {@code presented} is the stored token (#1205: the plugin's completion gate). */
    static boolean isValidToken(Context app, String presented) {
        return tokenMatches(KeepADBPreferences.getAutomationToken(app), presented);
    }

    /** Constant-time comparison; a missing stored or presented token never matches. */
    static boolean tokenMatches(String stored, String presented) {
        if (stored == null || stored.isEmpty() || presented == null || presented.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(stored.getBytes(StandardCharsets.UTF_8),
                presented.getBytes(StandardCharsets.UTF_8));
    }

    static boolean isValidReplyPackage(String packageName) {
        return packageName != null && packageName.length() <= 255
                && PACKAGE_NAME.matcher(packageName).matches();
    }

    // ---- Requests -------------------------------------------------------------------------

    /** Handles one broadcast: decides, acts and replies if a reply package was named. */
    static void handle(Context context, Intent intent) {
        if (intent == null) return;
        Context app = context.getApplicationContext();
        Response response = process(app, intent.getAction(), intent.getStringExtra(EXTRA_TOKEN));
        if (response == null) return;
        String replyPackage = intent.getStringExtra(EXTRA_REPLY_PACKAGE);
        if (replyPackage == null || replyPackage.isEmpty()) return;
        if (!isValidReplyPackage(replyPackage)) {
            journal(app, "reply_skipped", "reason=invalid_reply_package", true);
            return;
        }
        app.sendBroadcast(replyIntent(response, replyPackage,
                intent.getStringExtra(EXTRA_REQUEST_ID)));
    }

    static Intent replyIntent(Response response, String replyPackage, String requestId) {
        Intent reply = new Intent(ACTION_RESULT).setPackage(replyPackage);
        if (requestId != null && !requestId.isEmpty()
                && requestId.length() <= MAX_REQUEST_ID_LENGTH) {
            reply.putExtra(EXTRA_REQUEST_ID, requestId);
        }
        reply.putExtra(EXTRA_REQUEST, response.request);
        reply.putExtra(EXTRA_RESULT, response.result.value);
        reply.putExtra(EXTRA_WIFI_ADB, response.wifiAdb);
        reply.putExtra(EXTRA_KEEP_ALIVE, response.keepAlive);
        if (response.hasEndpoint()) {
            reply.putExtra(EXTRA_IP, response.host);
            reply.putExtra(EXTRA_PORT, response.port);
        }
        return reply;
    }

    /**
     * Decides and performs one request. Returns {@code null} when the request is ignored (the
     * interface is off, or the action is unknown); every other outcome is a {@link Response}.
     */
    static Response process(Context app, String action, String presentedToken) {
        return process(app, action, presentedToken, false);
    }

    /**
     * @param polled {@code true} for a status read the automation app repeats on its own (the
     *     plugin condition, #999): its "accepted" journal line is throttled even with a valid
     *     token, so polling cannot push useful history out of the bounded journal.
     */
    static Response process(Context app, String action, String presentedToken, boolean polled) {
        String request = requestName(action);
        if (!isEnabled(app)) {
            journal(app, "ignored",
                    "reason=interface_disabled request=" + (request == null ? "unknown" : request),
                    true);
            return null;
        }
        if (request == null) {
            journal(app, "ignored", "reason=unknown_action", true);
            return null;
        }
        Actions act = actions;
        boolean tokenPresented = presentedToken != null && !presentedToken.isEmpty();
        boolean tokenValid = tokenMatches(KeepADBPreferences.getAutomationToken(app), presentedToken);

        if (ACTION_STATUS.equals(action)) {
            // The on/off state needs no token, a wrong one is still a rejection worth counting.
            if (tokenPresented && !tokenValid) {
                recordRejection(app, request, "token_invalid");
                return response(app, act, request, Result.REJECTED_TOKEN, false);
            }
            journal(app, "accepted", "request=" + request + " endpoint=" + tokenValid,
                    !tokenValid || polled);
            return response(app, act, request, Result.OK, tokenValid);
        }

        boolean needsToken = ACTION_WIFI_ADB_ON.equals(action)
                || ACTION_WIFI_ADB_TOGGLE.equals(action)
                || ACTION_KEEP_ALIVE_ON.equals(action);
        if (needsToken && !tokenValid) {
            recordRejection(app, request, tokenPresented ? "token_invalid" : "token_missing");
            return response(app, act, request, Result.REJECTED_TOKEN, false);
        }

        Result result;
        boolean skipRefresh = false;
        if (tokenValid || ACTION_WIFI_ADB_ON.equals(action) || ACTION_KEEP_ALIVE_ON.equals(action)
                || ACTION_WIFI_ADB_TOGGLE.equals(action)) {
            forgetOff();
        }
        if (ACTION_KEEP_ALIVE_ON.equals(action) || ACTION_KEEP_ALIVE_OFF.equals(action)) {
            boolean on = ACTION_KEEP_ALIVE_ON.equals(action);
            if (!on && !tokenValid && !KeepADBPreferences.isKeepAliveEnabled(app)
                    && !KeepADBSelfPairCleanup.hasClaim(app)) {
                // #1181: unauthenticated no-op KEEP_ALIVE_OFF must be throttled and skip side effects.
                journal(app, "accepted", "request=" + request + " noop=true", true);
                result = Result.OK;
                skipRefresh = true;
            } else {
                String offState = on || tokenValid ? null : keepAliveOffState(app);
                Result repeated = repeatedOff(offState);
                if (repeated != null) {
                    journal(app, "accepted", "request=" + request + " coalesced=true", true);
                    result = repeated;
                    skipRefresh = true;
                } else {
                    journal(app, "accepted", "request=" + request, !tokenValid);
                    act.setKeepAlive(app, on);
                    result = Result.OK;
                    rememberOff(offState, offState == null ? null : keepAliveOffState(app), result);
                }
            }
        } else {
            // #1019: a toggle flips the newest intent; an "on" still waiting in its re-enable gap
            // counts as on, or two quick toggles after an "off" would both request "on".
            boolean on = ACTION_WIFI_ADB_ON.equals(action)
                    || (ACTION_WIFI_ADB_TOGGLE.equals(action) && !act.isWifiAdbOn(app)
                            && !act.isEnablePending());
            if (!on && !tokenValid && isNoopWifiAdbOff(app)) {
                // #1181: unauthenticated no-op WIFI_ADB_OFF must not rewrite KeepADB diagnostics
                // or Settings.Global in a loop and evict the 128-entry ring buffer.
                journal(app, "accepted", "request=" + request + " desired=false noop=true", true);
                // #1259: an accepted off still voids a tile tap waiting for unlock, as below.
                KeepADB.voidUnlockContinuations();
                result = Result.OK;
                skipRefresh = true;
            } else {
                String offState = on || tokenValid ? null : wifiAdbOffState(app, act);
                Result repeated = repeatedOff(offState);
                if (repeated != null) {
                    // #1211: same state as the last untokened OFF moments ago, which did not change
                    // it; repeating the toggle would only add diagnostics and surface refreshes.
                    journal(app, "accepted", "request=" + request + " desired=false coalesced=true",
                            true);
                    KeepADB.voidUnlockContinuations();
                    result = repeated;
                    skipRefresh = true;
                } else {
                    result = switchWifiAdb(app, act, request, on, tokenValid);
                    rememberOff(offState, offState == null ? null : wifiAdbOffState(app, act), result);
                }
            }
        }
        if (!skipRefresh) {
            act.refreshSurfaces(app);
        }
        return response(app, act, request, result, tokenValid);
    }

    /** #1211: every input of {@link #isNoopWifiAdbOff}, plus the pending enable an OFF cancels. */
    private static String wifiAdbOffState(Context app, Actions act) {
        return "wifi " + KeepADB.wasLastExplicitIntentOff(app)
                + " " + KeepADB.hasPermission(app)
                + " " + KeepADB.isEnabledOrNull(app, KeepADB.SOURCE_AUTOMATION)
                + " " + act.isWifiAdbOn(app)
                + " " + act.isEnablePending()
                + " " + KeepADB.isTogglePending()
                + " " + KeepADB.isRecoveryPulseActive()
                + " " + KeepADBRuntimeMarkers.getRestartOnPendingAt(app)
                + " " + KeepADBTimer.isActive(app)
                + " " + KeepADBTimer.isExpiryPending(app)
                + " " + KeepADBTimer.isShutdownPending(app)
                + " " + KeepADBForceMode.isActive(app)
                + " " + KeepADBFixedPort.needsWatch(app)
                + " " + KeepADBProfiles.activeSlot(app)
                + " " + KeepADBSelfPairCleanup.hasClaim(app);
    }

    private static String keepAliveOffState(Context app) {
        return "keep_alive " + KeepADBPreferences.isKeepAliveEnabled(app) + " "
                + KeepADBSelfPairCleanup.hasClaim(app);
    }

    /** The result of the last untokened OFF when {@code state} repeats it within the window. */
    private static Result repeatedOff(String state) {
        if (state == null) return null;
        synchronized (FLOOD_LOCK) {
            boolean repeat = state.equals(lastOffState)
                    && clock.getAsLong() - lastOffAt < FLOOD_WINDOW_MS;
            return repeat ? lastOffResult : null;
        }
    }

    /**
     * Arms the shortcut only for an attempt that changed nothing ({@code before} equals
     * {@code after}); an OFF that made progress must not answer a later OFF after an ON (review).
     */
    private static void rememberOff(String before, String after, Result result) {
        if (before == null || !before.equals(after)) {
            forgetOff();
            return;
        }
        String state = before;
        synchronized (FLOOD_LOCK) {
            lastOffState = state;
            lastOffAt = clock.getAsLong();
            lastOffResult = result;
        }
    }

    /** Any other handled request may have changed what an OFF would find. */
    private static void forgetOff() {
        synchronized (FLOOD_LOCK) {
            lastOffState = null;
            lastOffResult = null;
        }
    }

    private static boolean isNoopWifiAdbOff(Context app) {
        return KeepADB.wasLastExplicitIntentOff(app)
                && KeepADB.hasPermission(app)
                && Boolean.FALSE.equals(KeepADB.isEnabledOrNull(app, KeepADB.SOURCE_AUTOMATION))
                && !KeepADB.isTogglePending()
                && !KeepADB.isRecoveryPulseActive()
                && KeepADBRuntimeMarkers.getRestartOnPendingAt(app) < 0
                && !KeepADBTimer.isActive(app)
                && !KeepADBTimer.isExpiryPending(app)
                && !KeepADBTimer.isShutdownPending(app)
                && !KeepADBForceMode.isActive(app)
                && !KeepADBFixedPort.needsWatch(app)
                && KeepADBProfiles.activeSlot(app) == 0
                && !KeepADBSelfPairCleanup.hasClaim(app);
    }

    private static Result switchWifiAdb(Context app, Actions act, String request, boolean on,
                                        boolean tokenValid) {
        if (on && !act.networkAllowsEnable(app)) {
            journal(app, "rejected", "request=" + request + " reason=network", false);
            return Result.REJECTED_NETWORK;
        }
        journal(app, "accepted", "request=" + request + " desired=" + on, !tokenValid);
        // Re-checked inside the toggle lock, immediately before the write: the interface may have
        // been switched off or the network may have changed in between.
        KeepADB.EnableGuard guard = on
                ? guarded -> isEnabled(guarded) && act.networkAllowsEnable(guarded)
                : null;
        KeepADB.ToggleResult toggle = act.setWifiAdb(app, on, guard);
        return mapToggleResult(toggle);
    }

    static Result mapToggleResult(KeepADB.ToggleResult toggle) {
        if (toggle.isSuccess()) return Result.OK;
        if (toggle.isPermissionFailure()) return Result.FAILED_PERMISSION;
        if (toggle == KeepADB.ToggleResult.GUARD_ABORTED) return Result.REJECTED_NETWORK;
        return Result.FAILED;
    }

    private static Response response(Context app, Actions act, String request, Result result,
                                     boolean withEndpoint) {
        boolean wifiAdb = act.isWifiAdbOn(app);
        String host = null;
        int port = 0;
        boolean endpointKnown = false;
        if (wifiAdb) {
            KeepADBEndpointCoordinator.Snapshot snapshot = act.endpoint();
            endpointKnown = snapshot != null && snapshot.hasEndpoint();
            if (withEndpoint && endpointKnown) {
                host = snapshot.host;
                port = snapshot.port;
            }
        }
        return new Response(request, result, wifiAdb, KeepADBPreferences.isKeepAliveEnabled(app),
                host, port, endpointKnown);
    }

    /** #999: the (Wifi-ADB on, endpoint known) pair the plugin condition answers, without a request. */
    static boolean[] conditionState(Context app) {
        Actions act = actions;
        boolean wifiAdb = act.isWifiAdbOn(app);
        boolean endpointKnown = false;
        if (wifiAdb) {
            KeepADBEndpointCoordinator.Snapshot snapshot = act.endpoint();
            endpointKnown = snapshot != null && snapshot.hasEndpoint();
        }
        return new boolean[] {wifiAdb, endpointKnown};
    }

    private static void recordRejection(Context app, String request, String reason) {
        long now = clock.getAsLong();
        synchronized (FLOOD_LOCK) {
            if (pendingRejections < Integer.MAX_VALUE) pendingRejections++;
            pendingLastRejectedAt = System.currentTimeMillis();
            if (!rejectionSavedOnce || now - lastRejectionSaveAt >= FLOOD_WINDOW_MS) {
                saveRejectionsLocked(app);
                lastRejectionSaveAt = now;
                rejectionSavedOnce = true;
            }
        }
        journal(app, "rejected", "request=" + request + " reason=" + reason, true);
        notifyRejectionListener();
    }

    /** {@code observer} runs on the main thread after new rejections; one at a time. */
    static void setRejectionListener(Runnable observer) {
        rejectionListener = observer;
    }

    static void clearRejectionListener(Runnable observer) {
        if (rejectionListener == observer) rejectionListener = null;
    }

    /** A flood of rejections leads to at most one pending refresh, which writes nothing. */
    private static void notifyRejectionListener() {
        if (rejectionListener == null || !rejectionPostPending.compareAndSet(false, true)) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            rejectionPostPending.set(false);
            Runnable observer = rejectionListener;
            if (observer != null) observer.run();
        });
    }

    /**
     * #1146: the counter as Settings shows it, saved plus still pending rejections, without
     * writing anything, so a flood seen on the open page does not bypass the save window.
     *
     * @return {count, wall-clock time of the newest rejection or 0}
     */
    static long[] rejectionsForDisplay(Context context) {
        synchronized (FLOOD_LOCK) {
            long count = (long) KeepADBPreferences.getAutomationRejectedCount(context)
                    + pendingRejections;
            long lastAt = Math.max(KeepADBPreferences.getAutomationLastRejectedAt(context),
                    pendingLastRejectedAt);
            return new long[] {Math.min(count, Integer.MAX_VALUE), lastAt};
        }
    }

    /**
     * Saves rejections counted within the current flood window. Settings calls this when it is
     * opened; a process death can lose at most one window of a flood, never the
     * first rejection, which is always saved at once.
     */
    static void flushRejections(Context context) {
        synchronized (FLOOD_LOCK) {
            saveRejectionsLocked(context);
        }
    }

    private static void saveRejectionsLocked(Context context) {
        if (pendingRejections <= 0) return;
        KeepADBPreferences.recordAutomationRejections(context, pendingRejections,
                pendingLastRejectedAt);
        pendingRejections = 0;
    }

    /**
     * One journal line. A throttled line (from a request without a valid token, which any app
     * can send in a loop) is written at most once per kind and {@link #FLOOD_WINDOW_MS}; the
     * next written line of that kind says how many were left out.
     */
    static void journal(Context app, String outcome, String detail, boolean throttled) {
        if (throttled) {
            long now = clock.getAsLong();
            String key = outcome + ' ' + detail;
            synchronized (FLOOD_LOCK) {
                long[] window = journalWindows.get(key);
                if (window != null && now - window[0] < FLOOD_WINDOW_MS) {
                    window[1]++;
                    return;
                }
                long suppressed = window == null ? 0 : window[1];
                journalWindows.put(key, new long[] {now, 0});
                if (suppressed > 0) detail = detail + " suppressed=" + suppressed;
            }
        }
        KeepADBDiagnostics.event(app, EVENT, "automation", outcome, detail);
    }

    /** The short request name used in replies and the journal, {@code null} for anything else. */
    static String requestName(String action) {
        if (action == null || !action.startsWith(ACTION_PREFIX)) return null;
        switch (action) {
            case ACTION_WIFI_ADB_ON:
            case ACTION_WIFI_ADB_OFF:
            case ACTION_WIFI_ADB_TOGGLE:
            case ACTION_KEEP_ALIVE_ON:
            case ACTION_KEEP_ALIVE_OFF:
            case ACTION_STATUS:
                return action.substring(ACTION_PREFIX.length());
            default:
                return null;
        }
    }
}
