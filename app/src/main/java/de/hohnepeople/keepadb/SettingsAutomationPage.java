package de.hohnepeople.keepadb;

import android.view.ViewGroup;

/** #1441: the Automation topic: access for other apps, its token and the guide (#998). */
final class SettingsAutomationPage extends SettingsPage {
    private final KeepADBAutomationSection section;

    SettingsAutomationPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.view_settings_automation);
        section = new KeepADBAutomationSection(activity, activity::openWebLink);
    }

    @Override
    void refresh() {
        section.refresh();
    }

    @Override
    void onResume() {
        section.onResume(); // #1146
    }

    /** #998: the revealed token is hidden again once the screen is left. */
    @Override
    void onPause() {
        section.onPause();
    }

    /** The token is hidden as well once the user goes to another page of the settings. */
    @Override
    void onLeft() {
        section.hideToken();
        section.destroy(); // closes its dialog
    }

    @Override
    void destroy() {
        section.destroy();
    }
}
