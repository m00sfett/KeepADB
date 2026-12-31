package de.hohnepeople.keepadb;

import android.view.View;

/** #1441: the Privacy topic: the four independent switches (#904, #941). */
final class SettingsPrivacyPage extends SettingsPage {
    private final View switches;

    SettingsPrivacyPage(SettingsActivity activity) {
        super(activity);
        switches = activity.findViewById(R.id.privacy_switches);
        KeepADBPrivacySwitches.bind(activity, switches, activity::refresh);
    }

    @Override
    void refresh() {
        KeepADBPrivacySwitches.refresh(activity, switches);
    }
}
