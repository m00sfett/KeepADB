package de.hohnepeople.keepadb;

import android.os.Bundle;
import android.view.ViewGroup;

/** #1441: the Automation topic: access for other apps, its token and the guide (#998). */
final class SettingsAutomationPage extends SettingsPage {
    private static final String STATE_GUIDE = "automation_guide_app";

    private final KeepADBAutomationSection section;
    private final KeepADBAutomationGuides guides;

    SettingsAutomationPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.view_settings_automation);
        guides = new KeepADBAutomationGuides(activity);
        section = new KeepADBAutomationSection(activity, activity::openWebLink, guides::refresh);
        guides.refresh();
    }

    @Override
    void save(Bundle outState) {
        outState.putInt(STATE_GUIDE, guides.selected()); // #1470; never the token
    }

    @Override
    void restore(Bundle savedState) {
        guides.select(savedState.getInt(STATE_GUIDE));
    }

    @Override
    void refresh() {
        section.refresh();
        guides.refresh();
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
