package de.hohnepeople.keepadb;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/**
 * #1441: one topic of {@link SettingsActivity}. The activity creates every page once and forwards
 * its lifecycle; a page owns its layout, its controls, its dialogs and their saved state.
 */
abstract class SettingsPage {
    final SettingsActivity activity;
    private final View root;

    SettingsPage(SettingsActivity activity, ViewGroup container, int layoutRes) {
        this.activity = activity;
        root = activity.getLayoutInflater().inflate(layoutRes, container, false);
        root.setVisibility(View.GONE);
        container.addView(root);
    }

    final void setShown(boolean shown) {
        boolean left = !shown && root.getVisibility() == View.VISIBLE;
        root.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (left) onLeft();
    }

    /** Adds a row that opens another entry of the catalog and is named like it. */
    final KeepADBValueRow addEntryRow(int containerId, String entryId) {
        KeepADBValueRow row = addRow(containerId, activity.getString(
                KeepADBSettingsCatalog.CATALOG.entry(entryId).titleRes),
                v -> activity.openEntry(entryId, v));
        row.setTag("entry:" + entryId); // how Back finds it again
        return row;
    }

    final KeepADBValueRow addRow(int containerId, CharSequence title, View.OnClickListener open) {
        KeepADBValueRow row = new KeepADBValueRow(activity, title, open);
        ((ViewGroup) activity.findViewById(containerId)).addView(row);
        return row;
    }

    final String onOrOff(boolean on) {
        return activity.getString(on ? R.string.onboarding_value_on : R.string.onboarding_value_off);
    }

    /** The Wifi-ADB state in Home's words, and its reason if there is one. */
    static void showStatus(KeepADBHomeStatus.Model status, TextView state, TextView reason) {
        state.setText(status.stateRes);
        reason.setVisibility(status.hasReason() ? View.VISIBLE : View.GONE);
        if (status.hasReason()) reason.setText(status.reasonRes);
    }

    /** Redraws from the stored settings; may run while the page is not visible. */
    void refresh() {}

    void onResume() {}

    void onPause() {}

    /**
     * The user went to another page of the settings, or a link did: what was shown on request is
     * hidden again, and no dialog of this page stays open over the next one.
     */
    void onLeft() {}

    /** A link led to this page while it was open: closes what covers the linked control. */
    void uncover(Intent link) {
        onLeft();
    }

    void onSettingsImported() {}

    void save(Bundle outState) {}

    void restore(Bundle savedState) {}

    void destroy() {}
}
