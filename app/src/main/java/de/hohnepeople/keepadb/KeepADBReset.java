package de.hohnepeople.keepadb;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.util.Log;

import de.hohnepeople.keepadb.selfpair.RevokeItem;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * "Reset App": what survives clearing the app's data (#1268) and the clearing itself. Android takes
 * runtime permissions back on its own then, but not the system permission and not the exemption
 * from battery optimization; those only go over ADB, see {@link KeepADBResetService}.
 */
final class KeepADBReset {
    private static final String TAG = "KeepADBReset";
    private static final Predicate<Context> CLEAR = context -> {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        return manager != null && manager.clearApplicationUserData();
    };
    private static Predicate<Context> clear = CLEAR;

    private KeepADBReset() {}

    /**
     * What is active right now and would survive a plain reset; read from Android. What Android
     * does not say counts as active.
     */
    static Set<RevokeItem> revocable(Context context) {
        Set<RevokeItem> items = EnumSet.noneOf(RevokeItem.class);
        if (KeepADB.hasPermission(context)) items.add(RevokeItem.SYSTEM_PERMISSION);
        if (!Boolean.FALSE.equals(KeepADBBatteryOptimization.isExemptOrNull(context))) {
            items.add(RevokeItem.BATTERY);
        }
        return items;
    }

    /** Which of {@code items} are still active, in the same sense. */
    static Set<RevokeItem> remaining(Context context, Set<RevokeItem> items) {
        Set<RevokeItem> left = revocable(context);
        if (!Boolean.FALSE.equals(
                KeepADB.isEnabledOrNull(context, KeepADB.SOURCE_SELF_PAIRING))) {
            left.add(RevokeItem.WIFI_ADB_OFF);
        }
        left.retainAll(items);
        return left;
    }

    /** Deletes all app data; Android ends the process. Returns {@code false} if it refused. */
    static boolean clearAppData(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            for (String permission : new String[] {
                    Manifest.permission.POST_NOTIFICATIONS,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}) {
                try {
                    context.revokeSelfPermissionOnKill(permission);
                } catch (Exception e) {
                    // PermissionController may be unavailable; the data is cleared all the same.
                    // #1325: the clearing also deletes the stored diagnostics, logcat keeps both.
                    Log.w(TAG, "cannot revoke " + permission + " on reset", e);
                    KeepADBDiagnostics.event(context, "app_reset", "app", "revoke_failed",
                            permission + " " + e.getClass().getSimpleName());
                }
            }
        }
        return clear.test(context);
    }

    /** Tests: replaces the clearing; {@code null} restores the real one. */
    static void setClearForTesting(Predicate<Context> next) {
        clear = next == null ? CLEAR : next;
    }
}
