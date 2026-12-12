package de.hohnepeople.keepadb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Listens for device boot, package replacement and clock changes and initiates keep-alive
 * monitoring. It also re-evaluates the force mode (#763) and the Wifi-ADB timer (#1000) on the same
 * events: alarms do not survive a reboot or an update, and a clock set moves the effective deadline.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_TIME_CHANGED.equals(action)) {
            KeepADBForceMode.restore(context);
            KeepADBTimer.restore(context);
            return;
        }
        boolean bootCompleted = Intent.ACTION_BOOT_COMPLETED.equals(action);
        boolean packageReplaced = Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
        if (!bootCompleted && !packageReplaced) return;

        // #778: the old observation history is dropped once, on the first update or boot.
        KeepADBBssidHistory.discardLegacyOnce(context);
        // #763: independent of Keep-Alive and before it, so an expiry that happened while the
        // device was off is reported even when nothing else starts.
        KeepADBForceMode.restore(context);
        // #1000: before Keep-Alive is looked at. A timer whose time ran out while the device was
        // off (or before this broadcast arrived) is finished here, which records "off" as the
        // last intent, so Keep-Alive below finds nothing to restore. A running timer makes
        // Keep-Alive effective, so the service below restores Wifi-ADB for the time left.
        KeepADBTimer.restore(context);
        boolean keepAlive = KeepADBPreferences.isKeepAliveEffective(context);
        boolean fixedPortWatch = KeepADBFixedPort.needsWatch(context);
        String event = packageReplaced ? "package_replaced" : "boot_completed";
        String recoveryEvent = packageReplaced ? "package_recovery" : "boot_recovery";
        KeepADBDiagnostics.event(context, event, "system", "received",
                "keepAlive=" + keepAlive + (fixedPortWatch ? " fixedPortWatch=true" : ""));
        if (keepAlive || fixedPortWatch) {
            if (!KeepADBService.shouldRun(context)) {
                KeepADBDiagnostics.event(context, recoveryEvent, "boot_receiver", "skipped", "persisted_intent_off");
                return;
            }
            // #1112: since Android 15 a stopped app also gets BOOT_COMPLETED when it leaves the
            // stopped state (e.g. SystemUI binding a tile). That delivery has no background-start
            // exemption, so a refusal is expected there: no toast for merely opening Quick
            // Settings; Keep-Alive resumes on the next app open or tile tap.
            if (!KeepADBService.start(context, false)) {
                KeepADBDiagnostics.event(context, recoveryEvent, "boot_receiver", "failed", "service_start");
                Log.e(TAG, "BootReceiver: Failed to start KeepADB foreground service");
                return;
            }
            KeepADBDiagnostics.event(context, recoveryEvent, "boot_receiver", "success", "service_start");
        }
    }
}
