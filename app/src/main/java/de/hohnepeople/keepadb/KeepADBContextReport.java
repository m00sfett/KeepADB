package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import java.util.WeakHashMap;
import android.content.Context;
import android.content.Intent;
import android.view.View;

/** Fixed, non-sensitive contexts for reports launched from an error. */
final class KeepADBContextReport {
    static final String EXTRA = "contextual_report";
    static final String SELF_PAIR = "self_pair";
    static final String RESET = "reset";
    static final String PORT = "port";

    private static final WeakHashMap<Activity, Boolean> launching = new WeakHashMap<>();

    private KeepADBContextReport() {}

    private static void launch(Activity activity, String reason) {
        if (launching.containsKey(activity)) return;
        launching.put(activity, true);
        Application app = activity.getApplication();
        Application.ActivityLifecycleCallbacks callbacks = new Application.ActivityLifecycleCallbacks() {
            private boolean paused;
            private void clear() {
                launching.remove(activity);
                app.unregisterActivityLifecycleCallbacks(this);
            }
            @Override public void onActivityPaused(Activity current) {
                if (current == activity) paused = true;
            }
            @Override public void onActivityResumed(Activity current) {
                if (current == activity && paused) clear();
            }
            @Override public void onActivityDestroyed(Activity current) {
                if (current == activity) clear();
            }
            @Override public void onActivityCreated(Activity current, Bundle state) {}
            @Override public void onActivityStarted(Activity current) {}
            @Override public void onActivityStopped(Activity current) {}
            @Override public void onActivitySaveInstanceState(Activity current, Bundle state) {}
        };
        app.registerActivityLifecycleCallbacks(callbacks);
        try {
            activity.startActivity(intent(activity, reason));
        } catch (RuntimeException e) {
            launching.remove(activity);
            app.unregisterActivityLifecycleCallbacks(callbacks);
            throw e;
        }
    }

    static int hint(String context) {
        if (SELF_PAIR.equals(context)) return R.string.report_context_self_pair;
        if (RESET.equals(context)) return R.string.report_context_reset;
        if (PORT.equals(context)) return R.string.report_context_port;
        return 0;
    }

    static Intent intent(Context context, String reason) {
        return SettingsActivity.entryIntent(context, "help.report_problem").putExtra(EXTRA, reason);
    }

    static View action(Activity activity, String reason) {
        View action = OnboardingActionSteps.button(activity,
                activity.getString(R.string.settings_issue_report_button), false,
                v -> launch(activity, reason));
        action.setTag("context_report");
        return action;
    }
}
