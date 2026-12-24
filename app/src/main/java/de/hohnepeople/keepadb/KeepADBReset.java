package de.hohnepeople.keepadb;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;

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
    private static final Predicate<Context> CLEAR = context -> {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        return manager != null && manager.clearApplicationUserData();
    };
    private static Predicate<Context> clear = CLEAR;

    private KeepADBReset() {}

    /** What is active right now and would survive a plain reset; read from Android. */
    static Set<RevokeItem> revocable(Context context) {
        Set<RevokeItem> items = EnumSet.noneOf(RevokeItem.class);
        if (KeepADB.hasPermission(context)) items.add(RevokeItem.SYSTEM_PERMISSION);
        if (KeepADBBatteryOptimization.isExempt(context)) items.add(RevokeItem.BATTERY);
        return items;
    }

    /** Which of {@code items} Android still shows as active; what is unreadable counts as such. */
    static Set<RevokeItem> remaining(Context context, Set<RevokeItem> items) {
        Set<RevokeItem> left = revocable(context);
        if (!Boolean.FALSE.equals(KeepADBBatteryOptimization.isExemptOrNull(context))) {
            left.add(RevokeItem.BATTERY);
        }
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
            try {
                context.revokeSelfPermissionOnKill(Manifest.permission.POST_NOTIFICATIONS);
                context.revokeSelfPermissionOnKill(Manifest.permission.ACCESS_FINE_LOCATION);
                context.revokeSelfPermissionOnKill(Manifest.permission.ACCESS_COARSE_LOCATION);
            } catch (Exception ignored) {
                // Defensive: PermissionController may be unavailable in test environments
                // or headless runtimes; proceed with clearing application data.
            }
        }
        return clear.test(context);
    }

    /** Tests: replaces the clearing; {@code null} restores the real one. */
    static void setClearForTesting(Predicate<Context> next) {
        clear = next == null ? CLEAR : next;
    }
}
