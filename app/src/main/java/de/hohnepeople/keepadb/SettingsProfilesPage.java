package de.hohnepeople.keepadb;

import android.view.ViewGroup;

import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/** #1441: the Profile switches topic: one row per tile (#1068), each opens its own screen. */
final class SettingsProfilesPage extends SettingsPage {
    private final KeepADBValueRow[] rows = new KeepADBValueRow[KeepADBProfiles.SLOTS];

    SettingsProfilesPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_profiles);
        for (int i = 0; i < rows.length; i++) {
            int slot = i + 1;
            rows[i] = addRow(R.id.settings_profiles_rows,
                    KeepADBProfileTileService.defaultName(activity, slot),
                    v -> activity.startActivity(ProfileActivity.intent(activity, slot, false)));
            rows[i].setTag("profile:" + slot); // how a rotation finds it again
        }
    }

    @Override
    void refresh() {
        for (int i = 0; i < rows.length; i++) {
            KeepADBProfiles.Profile profile = KeepADBProfiles.load(activity, i + 1);
            rows[i].setValue(profile != null ? profile.label
                    : activity.getString(R.string.profile_not_set_up));
        }
    }
}
