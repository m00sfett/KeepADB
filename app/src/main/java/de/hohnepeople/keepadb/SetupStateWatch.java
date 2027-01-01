package de.hohnepeople.keepadb;

import android.app.Activity;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;

/** #1467: tells the setup when Android's Wifi-ADB setting, or a switch-on still under way, changed. */
final class SetupStateWatch {
    private static final long PENDING_RECHECK_MS = 1000;

    private final Activity activity;
    private final Runnable onChanged;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ContentObserver setting = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            check();
        }
    };

    SetupStateWatch(Activity activity, Runnable onChanged) {
        this.activity = activity;
        this.onChanged = onChanged;
    }

    void start() {
        activity.getContentResolver().registerContentObserver(
                KeepADBAndroidSettingsGateway.wifiAdbUri(), false, setting);
        check();
    }

    void stop() {
        activity.getContentResolver().unregisterContentObserver(setting);
        handler.removeCallbacksAndMessages(null);
    }

    /** A switch-on that fails changes no setting, so a pending one is looked at again. */
    void check() {
        handler.removeCallbacksAndMessages(null);
        onChanged.run();
        if (SetupPlan.isPending()) handler.postDelayed(this::check, PENDING_RECHECK_MS);
    }
}
