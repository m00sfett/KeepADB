package de.hohnepeople.keepadb;

import android.os.Bundle;

/**
 * #1441: one topic of {@link SettingsActivity}. The activity creates every page once and forwards
 * its lifecycle; a page owns its controls, its dialogs and their saved state.
 */
abstract class SettingsPage {
    final SettingsActivity activity;

    SettingsPage(SettingsActivity activity) {
        this.activity = activity;
    }

    /** Redraws from the stored settings; may run while the page is not visible. */
    void refresh() {}

    void onResume() {}

    void onPause() {}

    void save(Bundle outState) {}

    void restore(Bundle savedState) {}

    void destroy() {}
}
