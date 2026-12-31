package de.hohnepeople.keepadb;

import android.view.View;
import android.view.ViewGroup;

/** #1441: the Privacy topic: the four independent switches (#904, #941). */
final class SettingsPrivacyPage extends SettingsPage {
    private final View switches;

    SettingsPrivacyPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.view_settings_privacy);
        switches = activity.findViewById(R.id.privacy_switches);
        KeepADBPrivacySwitches.bind(activity, switches, activity::refresh);
    }

    @Override
    void refresh() {
        KeepADBPrivacySwitches.refresh(activity, switches);
    }
}
