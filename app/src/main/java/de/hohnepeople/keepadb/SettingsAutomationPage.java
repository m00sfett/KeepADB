package de.hohnepeople.keepadb;

/** #1441: the Automation topic: access for other apps, its token and the guide (#998). */
final class SettingsAutomationPage extends SettingsPage {
    private final KeepADBAutomationSection section;

    SettingsAutomationPage(SettingsActivity activity) {
        super(activity);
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

    @Override
    void destroy() {
        section.destroy();
    }
}
