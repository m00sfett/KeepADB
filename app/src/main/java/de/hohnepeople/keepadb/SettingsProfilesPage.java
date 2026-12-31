package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.widget.TextView;

/** #1441: the Profile switches topic: the three tile profiles (#1068). */
final class SettingsProfilesPage extends SettingsPage {
    /** #1068: the choice of the profile switch to set up, dismissed with the activity. */
    private AlertDialog activeDialog;

    SettingsProfilesPage(SettingsActivity activity) {
        super(activity);
        activity.findViewById(R.id.settings_profiles_row).setOnClickListener(v -> showChoice());
    }

    @Override
    void refresh() {
        ((TextView) activity.findViewById(R.id.settings_profiles_summary)).setText(
                activity.getString(R.string.settings_profiles_summary,
                        KeepADBProfiles.configuredCount(activity), KeepADBProfiles.SLOTS));
    }

    @Override
    void destroy() {
        if (activeDialog != null) activeDialog.dismiss();
        activeDialog = null;
    }

    /** #1068: one entry per profile switch; each opens its own screen. */
    private void showChoice() {
        String[] entries = new String[KeepADBProfiles.SLOTS];
        for (int slot = 1; slot <= KeepADBProfiles.SLOTS; slot++) {
            KeepADBProfiles.Profile profile = KeepADBProfiles.load(activity, slot);
            entries[slot - 1] = KeepADBProfileTileService.defaultName(activity, slot) + " – "
                    + (profile != null ? profile.label
                            : activity.getString(R.string.profile_not_set_up));
        }
        destroy();
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.settings_profiles_title)
                .setItems(entries, (d, which) -> activity.startActivity(
                        ProfileActivity.intent(activity, which + 1, false)))
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        activeDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (activeDialog == d) activeDialog = null;
        });
        dialog.show();
    }
}
