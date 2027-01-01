package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;

/** Fixed, non-sensitive contexts for reports launched from an error. */
final class KeepADBContextReport {
    static final String EXTRA = "contextual_report";
    static final String SELF_PAIR = "self_pair";
    static final String RESET = "reset";
    static final String PORT = "port";

    private KeepADBContextReport() {}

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
                v -> activity.startActivity(intent(activity, reason)));
        action.setTag("context_report");
        return action;
    }
}
