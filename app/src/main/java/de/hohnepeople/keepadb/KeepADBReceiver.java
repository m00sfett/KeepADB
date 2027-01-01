package de.hohnepeople.keepadb;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handles explicit KeepADB broadcast actions (such as the notification disable action).
 */
public final class KeepADBReceiver extends BroadcastReceiver {
    static final String ACTION_DISABLE = "de.hohnepeople.keepadb.ACTION_DISABLE";
    /** #734: the notification's Keep-Alive on/off action. */
    static final String ACTION_TOGGLE_KEEP_ALIVE = "de.hohnepeople.keepadb.ACTION_TOGGLE_KEEP_ALIVE";
    /** #446: the user allowed the access point the trust prompt named. */
    static final String ACTION_TRUST_NETWORK = "de.hohnepeople.keepadb.ACTION_TRUST_NETWORK";
    /**
     * #766: the user blocked the access point the trust prompt named. It replaces #446's
     * "dismiss" action, which only closed the notification while its label promised a block (N1).
     */
    static final String ACTION_BLOCK_NETWORK = "de.hohnepeople.keepadb.ACTION_BLOCK_NETWORK";
    /** #763: the notification's "End force mode" action. The safe direction, no question asked. */
    static final String ACTION_FORCE_END = "de.hohnepeople.keepadb.ACTION_FORCE_END";
    /** #763: the expiry alarm. Only re-evaluates; it cannot start or extend the force mode. */
    static final String ACTION_FORCE_EXPIRE = "de.hohnepeople.keepadb.ACTION_FORCE_EXPIRE";
    /** #1000: the inexact alarm at the end of a Wifi-ADB timer. */
    static final String ACTION_TIMER_EXPIRE = "de.hohnepeople.keepadb.ACTION_TIMER_EXPIRE";
    /** #1000: "+1 h" on the timer notification; needs an unlocked device. */
    static final String ACTION_TIMER_EXTEND = "de.hohnepeople.keepadb.ACTION_TIMER_EXTEND";
    /** #1000: "+1 h" on the red force notification; needs an unlocked device. */
    static final String ACTION_FORCE_EXTEND = "de.hohnepeople.keepadb.ACTION_FORCE_EXTEND";
    /** #870: the webhook alert's next check. Only re-reads the persisted failure episode. */
    static final String ACTION_WEBHOOK_ALERT_CHECK = "de.hohnepeople.keepadb.ACTION_WEBHOOK_ALERT_CHECK";
    /** #893: "Report now" on the webhook alert: one user-triggered report, no polling. */
    static final String ACTION_WEBHOOK_REPORT_NOW = "de.hohnepeople.keepadb.ACTION_WEBHOOK_REPORT_NOW";
    /**
     * #911: the widgets' switch for automatic webhook synchronization. One action per target state,
     * not a toggle, so a repeated tap cannot undo itself. Explicit intents to this non-exported
     * receiver only; neither action is in the manifest's intent filter.
     */
    static final String ACTION_WEBHOOK_SYNC_ENABLE = "de.hohnepeople.keepadb.ACTION_WEBHOOK_SYNC_ENABLE";
    static final String ACTION_WEBHOOK_SYNC_DISABLE = "de.hohnepeople.keepadb.ACTION_WEBHOOK_SYNC_DISABLE";
    /**
     * #976 (based on inaciopestana/KeepADB@bd9983bc): the scheduled alarm armed by
     * {@link KeepADBPeriodicReport}. Explicit intents to this non-exported receiver only; not in
     * the manifest's intent filter.
     */
    static final String ACTION_PERIODIC_REPORT = "de.hohnepeople.keepadb.ACTION_PERIODIC_REPORT";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (ACTION_DISABLE.equals(action)) {
            handleDisableAction(context);
        } else if (ACTION_TOGGLE_KEEP_ALIVE.equals(action)) {
            handleToggleKeepAliveAction(context);
        } else if (ACTION_TRUST_NETWORK.equals(action)) {
            handleTrustNetworkAction(context,
                    intent.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID),
                    intent.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_LABEL));
        } else if (ACTION_BLOCK_NETWORK.equals(action)) {
            handleBlockNetworkAction(context,
                    intent.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID));
        } else if (ACTION_FORCE_END.equals(action)) {
            handleForceEndAction(context);
        } else if (ACTION_FORCE_EXPIRE.equals(action)) {
            KeepADBForceMode.restore(context);
        } else if (ACTION_TIMER_EXPIRE.equals(action)) {
            KeepADBTimer.restore(context);
        } else if (ACTION_TIMER_EXTEND.equals(action)) {
            handleExtendAction(context, false);
        } else if (ACTION_FORCE_EXTEND.equals(action)) {
            handleExtendAction(context, true);
        } else if (ACTION_WEBHOOK_ALERT_CHECK.equals(action)) {
            KeepADBWebhookAlert.evaluate(context.getApplicationContext());
        } else if (ACTION_WEBHOOK_REPORT_NOW.equals(action)) {
            // Codex review: keep the process alive until the attempt is done, also without a
            // running foreground service.
            PendingResult pending = goAsync();
            handleReportNowAction(context.getApplicationContext(), () -> {
                if (pending != null) pending.finish();
            });
        } else if (ACTION_WEBHOOK_SYNC_ENABLE.equals(action)
                || ACTION_WEBHOOK_SYNC_DISABLE.equals(action)) {
            // #911 (Codex review): the opt-out turns the preference off at once but sends its
            // DELETE asynchronously, and enabling kicks the coordinator, which queues a report of
            // a known endpoint. Keep the process alive until the work queued by then has been
            // attempted, also without a running foreground service. A cold process that still has
            // to discover its endpoint is not awaited: its report is sent by the next normal
            // synchronization trigger, which stays on.
            PendingResult pending = goAsync();
            handleWebhookSyncAction(context.getApplicationContext(),
                    ACTION_WEBHOOK_SYNC_ENABLE.equals(action), () -> {
                        if (pending != null) pending.finish();
                    });
        } else if (ACTION_PERIODIC_REPORT.equals(action)) {
            // #976: keep the process alive until the scheduled report attempt is done, also while
            // the device was asleep.
            PendingResult pending = goAsync();
            handlePeriodicReportAction(context.getApplicationContext(), () -> {
                if (pending != null) pending.finish();
            });
        }
    }

    /**
     * #976: handles the scheduled alarm ({@link KeepADBPeriodicReport}). Arms the next alarm first
     * so a failure below cannot break the chain, then sends the current endpoint through
     * {@link KeepADBRegisterClient#reportNow}. When Keep-Alive, Webhook Sync, or Periodic Refresh
     * is off, the chain stops immediately.
     */
    static KeepADBRegisterClient.ReportNowResult handlePeriodicReportAction(Context app,
            Runnable finishBroadcast) {
        Runnable safeFinish = finishBroadcast != null ? finishBroadcast : () -> {};
        if (!KeepADBPeriodicReport.isEligible(app)) {
            KeepADBPeriodicReport.cancel(app);
            String reason = !KeepADBPreferences.isKeepAliveEffective(app) ? "keep_alive_off"
                    : !KeepADBPreferences.isRegisterWebhookEnabled(app) ? "webhook_off"
                    : !KeepADBPreferences.isPeriodicWebhookReportEnabled(app) ? "periodic_off"
                    : "invalid_url";
            KeepADBDiagnostics.event(app, "webhook_periodic", "alarm", "skipped", reason);
            safeFinish.run();
            return !WebhookUrlCodec.isValid(
                    KeepADBPreferences.getRegisterWebhookUrl(app))
                    ? KeepADBRegisterClient.ReportNowResult.NEEDS_SETUP
                    : KeepADBRegisterClient.ReportNowResult.SYNC_OFF;
        }
        KeepADBPeriodicReport.arm(app);
        Runnable finish = boundedFinish(safeFinish);
        KeepADBDiagnostics.event(app, "webhook_periodic", "alarm", "fired", "scheduled_report");
        KeepADBRegisterClient.ReportNowResult result =
                KeepADBRegisterClient.reportNow(app, finish);
        if (result == KeepADBRegisterClient.ReportNowResult.NO_ENDPOINT
                && KeepADBService.isWifiConnected(app)) {
            KeepADBEndpointCoordinator.refresh(app);
        }
        return result;
    }

    /**
     * Codex review: at most this long the broadcast stays open. Before the report's POST, every due
     * cleanup DELETE and the DELETE at a previous URL can run, each with its connect and read
     * timeout; the hold covers that worst case plus a margin, so the POST is dispatched while the
     * process is still kept alive. The notification action is a background broadcast (no
     * FLAG_RECEIVER_FOREGROUND), whose window is 60 s; the hold stays well below it.
     */
    static final long REPORT_NOW_MAX_HOLD_MS =
            (PendingWebhookCleanupStore.MAX_PENDING_CLEANUPS + 2) * KeepADBHttpDeadline.TOTAL_MS
                    + 4_000L;

    /**
     * "Report now" from the webhook alert and (#911) from the widgets: a manual push into the
     * normal flow of an enabled synchronization, see {@link KeepADBRegisterClient#reportNow}. With
     * synchronization off it does nothing, and it never switches it on.
     */
    static KeepADBRegisterClient.ReportNowResult handleReportNowAction(Context app,
            Runnable finishBroadcast) {
        Runnable finish = boundedFinish(finishBroadcast);
        KeepADBDiagnostics.event(app, "user_action", "webhook", "report_now", "tap");
        return KeepADBRegisterClient.reportNow(app, finish);
    }

    /**
     * Finishes the broadcast once, when the work is done or after {@link #REPORT_NOW_MAX_HOLD_MS},
     * whichever comes first. The hold covers every request that can run before the one the action
     * queued (the due cleanups and the DELETE at a previous URL), so it bounds the sync actions as
     * well. When it expires first the process may die with the DELETE of an opt-out unsent; the
     * registration then stays until the user switches off again (the report snapshot still names
     * it).
     */
    private static Runnable boundedFinish(Runnable finishBroadcast) {
        AtomicBoolean finished = new AtomicBoolean(false);
        Runnable finish = () -> {
            if (finished.compareAndSet(false, true)) finishBroadcast.run();
        };
        new Handler(Looper.getMainLooper()).postDelayed(finish, REPORT_NOW_MAX_HOLD_MS);
        return finish;
    }

    /**
     * #911: a widget asks for a target state of the automatic synchronization. Goes through the
     * form's validated path ({@link KeepADBWebhookSync}); without a valid saved URL it changes and
     * sends nothing, and the widget's setup action leads to the settings instead.
     *
     * @param finishBroadcast called once the work queued by the request (the DELETE of an opt-out,
     *         the report of an endpoint an enable found already known) has been attempted, at the
     *         latest after the hold limit.
     */
    static KeepADBWebhookSync.Result handleWebhookSyncAction(Context app, boolean enable,
            Runnable finishBroadcast) {
        Runnable finish = boundedFinish(finishBroadcast);
        KeepADBDiagnostics.event(app, "user_action", "widget", enable ? "enable" : "disable",
                "webhook_sync");
        KeepADBWebhookSync.Result result = KeepADBWebhookSync.setAutomaticSync(app, enable, finish);
        if (result == KeepADBWebhookSync.Result.NEEDS_SETUP) {
            KeepADBDiagnostics.event(app, "user_action", "widget", "skipped",
                    "webhook_sync reason=needs_setup");
        }
        return result;
    }

    /**
     * #763: "End force mode" from the notification. {@link KeepADBForceMode#endNow} reports false
     * when there was nothing to end (already over, or it just ran out), in which case no "ended by
     * you" toast is shown.
     */
    static boolean handleForceEndAction(Context context) {
        KeepADBDiagnostics.event(context, "user_action", "notification", "force_end", "action_button");
        boolean ended = KeepADBForceMode.endNow(context);
        if (ended) KeepADBForceNotice.showEndedToast(context);
        return ended;
    }


    /**
     * #1000: "+1 h" of the timer or the force notification. Both lengthen the time Wifi-ADB stays
     * on, so a locked device extends nothing, for the same reason and with the same check as the
     * trust prompt below: the action asks for authentication on API 31+, but this receiver cannot
     * rely on every lock screen honoring it, and API 30 has no such flag at all. The tap is not
     * lost: the notification still offers it after the unlock.
     *
     * @return whether the running timer or force mode was extended
     */
    static boolean handleExtendAction(Context context, boolean force) {
        String what = force ? "force_extend" : "timer_extend";
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        if (keyguardManager != null && keyguardManager.isDeviceLocked()) {
            KeepADBDiagnostics.event(context, "user_action", "notification", "blocked",
                    what + " device_locked");
            return false;
        }
        KeepADBDiagnostics.event(context, "user_action", "notification", what, "action_button");
        return force ? KeepADBForceMode.extend(context) : KeepADBTimer.extend(context, "notification");
    }

    static boolean handleDisableAction(Context context) {
        KeepADBDiagnostics.event(context, "user_action", "notification", "disable", "action_button");
        Context localizedContext = KeepADBLocaleHelper.wrapContext(context);
        KeepADB.ToggleResult result = KeepADB.setEnabled(context, false, "notification");
        boolean success = result.isSuccess();
        if (!success) {
            try {
                // #795: only a permission failure points at the one-time grant.
                Toast.makeText(context,
                        result.isPermissionFailure()
                                ? localizedContext.getString(R.string.permission_error_toast,
                                        KeepADB.grantTarget(context))
                                : localizedContext.getString(R.string.toggle_failed_toast),
                        Toast.LENGTH_LONG).show();
            } catch (RuntimeException ignored) {
            }
        }
        KeepADBService.sync(context);
        KeepADBEndpointCoordinator.refresh(context);
        KeepADBWidget.refreshAll(context);
        return success;
    }

    /**
     * #734/#1183: flips the real Keep-Alive setting, lets the service/widgets follow and redraws the
     * card so its status line and the action label match the new state. Turning Keep-Alive on from
     * the notification requires an unlocked device (defense in depth alongside {@code
     * setAuthenticationRequired} on API 31+); turning it off remains immediate.
     */
    static boolean handleToggleKeepAliveAction(Context context) {
        boolean want = !KeepADBPreferences.isKeepAliveEnabled(context);
        if (want) {
            KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
            if (keyguardManager != null && keyguardManager.isDeviceLocked()) {
                KeepADBDiagnostics.event(context, "user_action", "notification", "blocked",
                        "keep_alive_on device_locked");
                KeepADBEndpointCoordinator.refresh(context);
                return false;
            }
        }
        KeepADBDiagnostics.event(context, "user_action", "notification",
                want ? "enable" : "disable", "keep_alive_action");
        KeepADBPreferences.setKeepAliveEnabled(context, want);
        KeepADBService.sync(context);
        KeepADBEndpointCoordinator.refresh(context);
        KeepADBWidget.refreshAll(context);
        return want;
    }

    /**
     * #446: the user explicitly allowed the access point the prompt named. The BSSID goes into
     * the allowlist through {@link KeepADBTrustedNetwork#addBssid} -- the very same entry point
     * the manual "add current network" button and the mesh convenience use, so there is exactly
     * one way a network can become trusted.
     *
     * @return true if Wireless Debugging was actually turned on by this call.
     */
    static boolean handleTrustNetworkAction(Context context, String bssid, String label) {
        return trustNetworkAction(context, bssid, label).enabled;
    }

    /**
     * #812: {@link #handleTrustNetworkAction} with the cause of a failed enable, so a caller that
     * reports it (the in-app decision view) does not have to read the permission a second time.
     */
    static TrustAttempt trustNetworkAction(Context context, String bssid, String label) {
        String cleanBssid = bssid == null ? "" : bssid.trim();
        // #578: defense in depth against this action reaching the receiver while the device is
        // locked. Notification.Action#setAuthenticationRequired (API 31+) already asks the
        // platform to reauthenticate before the PendingIntent fires, but that flag is enforced by
        // SystemUI -- not by this app -- does not exist below API 31 (minSdk 30), and there is no
        // way for this receiver to tell whether a given OEM lock screen actually honored it.
        // isDeviceLocked() is used rather than isKeyguardLocked(): the risk here is specifically
        // that credentials were required and never supplied, which is exactly what
        // isDeviceLocked() reports. isKeyguardLocked() stays true for a device with no secure lock
        // configured at all (swipe-only) until the lock screen is swiped away, which would gate a
        // device with no authentication to bypass in the first place -- a false positive against
        // a user who deliberately chose not to secure their device.
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        if (keyguardManager != null && keyguardManager.isDeviceLocked()) {
            KeepADBDiagnostics.event(context, "user_action", "network_trust_prompt", "blocked",
                    "device_locked");
            // Keep the question open rather than silently dropping the tap: re-post the exact
            // same prompt so the user can decide once they unlock, instead of the notification
            // just disappearing with nothing trusted and no way to retry short of roaming off
            // and back onto the access point.
            KeepADBNetworkTrustPrompt.reshow(context, cleanBssid, label);
            return TrustAttempt.NOT_ATTEMPTED;
        }
        // #1280: a stored grant dismisses its prompt in recordTrust; a failed one keeps it open.
        // Fail closed on anything that isn't a real, matchable access point identifier: storing a
        // placeholder BSSID would make every later unidentifiable network compare equal to it.
        if (cleanBssid.isEmpty()
                || KeepADBNetworkIdentity.REDACTED_BSSID.equalsIgnoreCase(cleanBssid)
                || KeepADBNetworkIdentity.UNSET_BSSID.equalsIgnoreCase(cleanBssid)) {
            KeepADBDiagnostics.event(context, "user_action", "network_trust_prompt", "failed",
                    "invalid_bssid");
            KeepADBNetworkTrustPrompt.cancel(context);
            return TrustAttempt.NOT_ATTEMPTED;
        }
        // #760: trusting never lifts a block -- only an explicit unblock does. A prompt raised
        // before the block (or an in-app confirmation opened from it) may still be tapped; it
        // then changes nothing.
        if (isBlockedTarget(context, cleanBssid, label)) {
            KeepADBDiagnostics.event(context, "user_action", "network_trust_prompt", "blocked",
                    "network_blocked");
            KeepADBNetworkTrustPrompt.cancel(context, cleanBssid);
            return TrustAttempt.NOT_ATTEMPTED;
        }
        return trustBssidAndAttemptConnect(context, cleanBssid, label);
    }

    /**
     * #470: trusts {@code bssid} and immediately attempts the connection that being untrusted
     * was blocking -- shared by {@link #handleTrustNetworkAction} (the notification's "allow"
     * action) and {@link SettingsActivity}'s in-app trust confirmation for that same prompt
     * (#598), so a trust decision taken on the prompt itself takes effect right away. The
     * Settings list and card actions do not use this path any more: since #654 they only grant
     * the allowance, see {@link #allowBssidOnly}.
     *
     * <p>Also cancels/clears the notification prompt either way: once a network is trusted from
     * anywhere in the app, the question the prompt was asking no longer applies and it must not
     * remain visible.
     *
     * <p>The subsequent enable is gated by {@link KeepADBService#isAutoEnableStillPermittedIgnoringBackoff},
     * not performed unconditionally: this can run arbitrarily late relative to when the access
     * point was actually seen (a tapped notification), and by then the device may have roamed to
     * a <em>different</em> untrusted access point or dropped Wi-Fi entirely. Turning Wireless
     * Debugging on there would extend the user's consent for this access point to one they never
     * saw. If the guard says no, the allowlist entry still stands and the normal Keep-Alive path
     * enables as soon as the device is back on it.
     *
     * @return whether Wireless Debugging was actually turned on by this call and, if the enable
     *     failed, whether the cause was the missing {@code WRITE_SECURE_SETTINGS} grant (#812).
     */
    static TrustAttempt trustBssidAndAttemptConnect(Context context, String bssid, String label) {
        // #1280: nothing stored (refused or no free ID) -- recordTrust logged why; never enable.
        if (recordTrust(context, bssid, label) == null) {
            return TrustAttempt.NOT_STORED;
        }
        KeepADBDiagnostics.event(context, "user_action", "network_trust_prompt", "allowed",
                "bssid=" + bssid);

        boolean enabled = false;
        boolean permissionFailure = false;
        // #1256: the write may run after the re-enable delay; re-check at write time that the
        // network is still the one the pre-check below saw and the rule still allows it.
        long networkGeneration = KeepADB.currentNetworkGeneration();
        KeepADB.EnableGuard guard = guarded -> KeepADB.currentNetworkGeneration() == networkGeneration
                && KeepADBService.isAutoEnableStillPermittedIgnoringBackoff(guarded);
        // #670: the explicit tap must not be blocked by the automatic-retry backoff.
        if (KeepADBService.isAutoEnableStillPermittedIgnoringBackoff(context)) {
            KeepADB.ToggleResult result = KeepADB.setEnabled(context, true,
                    KeepADB.SOURCE_NETWORK_TRUST_PROMPT, guard);
            enabled = result.isSuccess();
            // #795: a rejected or superseded write is no reason to show the permission hint.
            permissionFailure = result.isPermissionFailure();
            if (permissionFailure) {
                KeepADBNotification.showPermissionMissing(context);
            }
        } else {
            KeepADBDiagnostics.event(context, "user_action", "network_trust_prompt", "skipped",
                    "auto_enable_not_permitted");
        }
        KeepADBService.sync(context);
        KeepADBEndpointCoordinator.refresh(context);
        KeepADBWidget.refreshAll(context);
        return new TrustAttempt(enabled, permissionFailure);
    }

    /**
     * #812: outcome of a trust answer that tried to switch Wireless Debugging on. {@code enabled}
     * is the former boolean; {@code permissionFailure} is true only when the enable failed because
     * of the {@code WRITE_SECURE_SETTINGS} grant (never for a skipped, rejected or superseded one).
     */
    static final class TrustAttempt {
        /** Nothing was attempted: locked device, invalid or blocked access point. */
        static final TrustAttempt NOT_ATTEMPTED = new TrustAttempt(false, false);
        /** The device gate passed, but the grant was not stored. */
        static final TrustAttempt NOT_STORED = new TrustAttempt(false, false);

        final boolean enabled;
        final boolean permissionFailure;

        TrustAttempt(boolean enabled, boolean permissionFailure) {
            this.enabled = enabled;
            this.permissionFailure = permissionFailure;
        }
    }

    /**
     * #654: the grant-only path of the Settings surfaces (the current-connection action, the
     * allowed, observed and recently-prevented lists, the mesh offer). Allowing an access point
     * afterwards grants exactly that and nothing else: it writes the allowlist entry and clears
     * the question it answers, but never switches Wireless Debugging on itself. What happens next
     * is decided by the regular Keep-Alive path from the current connection, mode and settings;
     * {@link KeepADBService#sync} only lets that path look again (a service start ends in its
     * normal {@code recheckAndEnable()}), it does not bypass any of its guards.
     *
     * @return the allowlist entry, or null if nothing was stored (blank {@code bssid}, blocked
     *     target or no free allowlist ID).
     */
    static KeepADBTrustedNetwork.Entry allowBssidOnly(Context context, String bssid, String label) {
        return allowBssidOnly(context, bssid, label, null);
    }

    /**
     * #796: {@link #allowBssidOnly(Context, String, String)} for a caller that knows the Wi-Fi name
     * of the access point from somewhere other than the label (the name stored with an earlier
     * block of it). {@code knownSsid} is stored with the entry as display data only: it takes no
     * part in the block check (it may be stale), and the label, and with it every trust decision,
     * stays what the caller passed.
     */
    static KeepADBTrustedNetwork.Entry allowBssidOnly(Context context, String bssid, String label,
                                                      String knownSsid) {
        return finishGrantOnly(context, recordTrust(context, bssid, label, knownSsid));
    }

    /** Setup has just validated this exact association against the user's answer. */
    static KeepADBTrustedNetwork.Entry allowSetupAccessPoint(Context context,
            KeepADBNetworkIdentity identity, String label) {
        return finishGrantOnly(context,
                recordTrust(context, identity.bssid, label, identity.displaySsid(), identity));
    }

    private static KeepADBTrustedNetwork.Entry finishGrantOnly(Context context,
            KeepADBTrustedNetwork.Entry entry) {
        // #760/#1280: a refused or failed grant has already been reported as such by recordTrust.
        if (entry != null) {
            KeepADBDiagnostics.event(context, "user_action", "network_allow", "allowed", "grant_only");
        }
        KeepADBService.sync(context);
        KeepADBEndpointCoordinator.refresh(context);
        KeepADBWidget.refreshAll(context);
        return entry;
    }

    /**
     * #760: whether {@code bssid} or the Wi-Fi name carried by {@code label} (the SSID or, without
     * one, the BSSID itself) is blocked.
     */
    private static boolean isBlockedTarget(Context context, String bssid, String label) {
        return KeepADBNetworkBlocklist.isBlocked(context, bssid,
                KeepADBTrustedNetwork.ssidFromLabel(label, bssid));
    }

    private static KeepADBTrustedNetwork.Entry recordTrust(Context context, String bssid, String label) {
        return recordTrust(context, bssid, label, null);
    }

    private static KeepADBTrustedNetwork.Entry recordTrust(Context context, String bssid, String label,
                                                           String knownSsid) {
        return recordTrust(context, bssid, label, knownSsid, null);
    }

    private static KeepADBTrustedNetwork.Entry recordTrust(Context context, String bssid, String label,
            String knownSsid, KeepADBNetworkIdentity setupIdentity) {
        // #760: the choke point of every trust write that goes through this class (notification
        // action, in-app confirmation, list and card actions, mesh offer). A block wins over trust
        // and is lifted only explicitly -- never as a side effect of trusting the same network --
        // so nothing is stored here; the caller sees the same null as for a blank BSSID.
        if (isBlockedTarget(context, bssid, label) || setupIdentity != null
                && KeepADBNetworkBlocklist.isBlocked(context, bssid, knownSsid)) {
            KeepADBDiagnostics.event(context, "user_action", "network_allow", "blocked",
                    "network_blocked");
            return null;
        }
        KeepADBTrustedNetwork.Entry entry =
                KeepADBTrustedNetwork.addBssid(context, bssid, label, knownSsid,
                        setupIdentity == null ? null : setupIdentity.securityTier);
        // #1280: blank address or no free ID -- nothing was trusted, so the question stays open.
        if (entry == null) {
            KeepADBDiagnostics.event(context, "user_action", "network_allow", "failed",
                    "not_stored");
            return null;
        }
        // #860: every explicit trust (re)records the security baseline of the current access point.
        if (setupIdentity == null) KeepADBTrustedNetwork.recordSecurityBaseline(context, entry.bssid);
        KeepADBBlockedNetworkHistory.remove(context, bssid);
        // #1280: a pending prompt for a different access point is still an open question.
        KeepADBNetworkTrustPrompt.cancel(context, bssid);
        // #474: only forget the marker for the access point just trusted -- a global clear would
        // also silently drop the anti-spam history for a different, still-untrusted access point
        // that has its own pending prompt (e.g. trusting a historical AP from MainActivity while
        // the currently-connected, untrusted AP still awaits its own decision).
        KeepADBNetworkTrustPrompt.clearPromptState(context, bssid);
        return entry;
    }

    /**
     * #766: the user chose "block" on the prompt: the access point it named is blocked, so
     * KeepADB never switches Wireless Debugging on there by itself and never asks about it again
     * (#760). Only the access point is blocked, not its Wi-Fi name; the name block is a separate
     * choice of the decision dialog.
     *
     * <p>Blocking is the safe direction -- it only ever takes automatic actions away -- so unlike
     * the trust action this one is not gated on the lock state. The lock-screen version of the
     * notification carries no actions at all. A block is lifted only explicitly, never by trusting
     * (#760); the user interface for that is the network list (#762).
     *
     * @return true if the access point is blocked afterwards.
     */
    static boolean handleBlockNetworkAction(Context context, String bssid) {
        KeepADBNetworkDecision.Outcome outcome =
                KeepADBNetworkDecision.blockAccessPoint(context, bssid);
        boolean blocked = outcome == KeepADBNetworkDecision.Outcome.BLOCKED_ACCESS_POINT;
        if (blocked) {
            try {
                Toast.makeText(context, KeepADBLocaleHelper.wrapContext(context)
                        .getString(R.string.network_decision_blocked_toast), Toast.LENGTH_SHORT)
                        .show();
            } catch (RuntimeException ignored) {
            }
        }
        return blocked;
    }
}
