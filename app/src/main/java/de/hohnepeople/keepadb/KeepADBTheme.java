package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.Application;
import android.app.UiModeManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

import de.hohnepeople.keepadb.ui.KeepADBThemeMode;

/**
 * #1464: applies the stored {@link KeepADBThemeMode}. Every screen takes it in
 * {@code attachBaseContext} ({@link #wrapScreen}), so its first frame is already right. From
 * Android 12 the system knows the choice too: it recreates the open screens on a change and draws
 * the starting window in the right look. On Android 11 the app recreates its screens itself.
 */
final class KeepADBTheme {
    private KeepADBTheme() {}

    /** The base context of a screen: the chosen language and the chosen look. */
    static Context wrapScreen(Context base) {
        // The pre-33 locale helper copies the entire configuration, including the night mode.
        // A subsequent night-only override can discard the locale and trigger repeated recreation.
        return KeepADBLocaleHelper.wrapContext(KeepADBPreferences.getThemeMode(base).wrap(base));
    }

    /** Stores {@code mode} and shows it at once. */
    static void select(Activity screen, KeepADBThemeMode mode) {
        if (mode == KeepADBPreferences.getThemeMode(screen)) return;
        KeepADBPreferences.setThemeMode(screen, mode);
        if (!tellSystem(screen) && !mode.isAppliedTo(screen)) screen.recreate();
    }

    /**
     * Repeats the stored choice to the system at every process start. The first start after the
     * update and an upgrade from Android 11 have not told it yet; an unchanged value does nothing.
     */
    static void syncAtStart(Application app) {
        if (!tellSystem(app)) app.registerActivityLifecycleCallbacks(RECREATE_STALE);
    }

    /** False when this Android version cannot keep a look per app. */
    private static boolean tellSystem(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false;
        context.getSystemService(UiModeManager.class).setApplicationNightMode(
                KeepADBPreferences.getThemeMode(context).applicationNightMode);
        return true;
    }

    /** Android 11: a screen behind Settings was drawn before the change; redraw it on return. */
    private static final Application.ActivityLifecycleCallbacks RECREATE_STALE =
            new Application.ActivityLifecycleCallbacks() {
        @Override
        public void onActivityStarted(Activity activity) {
            if (!KeepADBPreferences.getThemeMode(activity).isAppliedTo(activity)) activity.recreate();
        }

        @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
        @Override public void onActivityResumed(Activity activity) {}
        @Override public void onActivityPaused(Activity activity) {}
        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
        @Override public void onActivityDestroyed(Activity activity) {}
    };
}
