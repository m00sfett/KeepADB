package de.hohnepeople.keepadb;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import de.hohnepeople.keepadb.ui.KeepADBTabs;

/**
 * #1470: the setup steps for the chosen automation app, on the Automation page. It only explains
 * and leads to the access switch; it never changes a setting.
 */
final class KeepADBAutomationGuides {
    private static final CharSequence[] APPS = {"Tasker", "MacroDroid", "Automate"};
    private static final int[] STEPS = {R.string.automation_guide_tasker,
            R.string.automation_guide_macrodroid, R.string.automation_guide_automate};
    private static final int[] BROADCASTS = {R.string.automation_guide_tasker_broadcast,
            R.string.automation_guide_macrodroid_broadcast,
            R.string.automation_guide_automate_broadcast};

    private final SettingsActivity activity;
    private final KeepADBTabs tabs;

    KeepADBAutomationGuides(SettingsActivity activity) {
        this.activity = activity;
        tabs = new KeepADBTabs(activity, APPS, 0, i -> refresh());
        ((ViewGroup) activity.findViewById(R.id.settings_automation_guide_tabs)).addView(tabs);
        ((TextView) activity.findViewById(R.id.settings_automation_guide_title))
                .setAccessibilityHeading(true);
        View link = activity.findViewById(R.id.settings_automation_guide_access_link);
        link.setOnClickListener(v -> activity.openEntry("automation.access", v));
    }

    int selected() {
        return tabs.getSelected();
    }

    void select(int app) {
        tabs.select(app >= 0 && app < APPS.length ? app : 0);
        refresh();
    }

    void refresh() {
        int app = tabs.getSelected();
        text(R.id.settings_automation_guide_access, activity.getString(
                KeepADBAutomation.isEnabled(activity) ? R.string.automation_guide_access_on
                        : R.string.automation_guide_access_off,
                activity.getString(R.string.settings_automation_toggle)));
        // A format with fewer placeholders ignores the extra arguments.
        text(R.id.settings_automation_guide_steps, activity.getString(STEPS[app],
                activity.getString(R.string.plugin_action_label),
                activity.getString(R.string.plugin_request_wifi_adb_on),
                activity.getString(R.string.plugin_save),
                activity.getString(R.string.plugin_condition_label)));
        text(R.id.settings_automation_guide_broadcast, activity.getString(BROADCASTS[app],
                activity.getPackageName(), KeepADBAutomation.ACTION_WIFI_ADB_ON));
    }

    private void text(int id, String value) {
        ((TextView) activity.findViewById(id)).setText(value);
    }
}
