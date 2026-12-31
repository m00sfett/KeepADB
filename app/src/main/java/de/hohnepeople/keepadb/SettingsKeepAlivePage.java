package de.hohnepeople.keepadb;

import android.view.ViewGroup;
import android.widget.Switch;

import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/** #1441: the Keep-Alive topic: the switch, why it waits, and what keeps it running. */
final class SettingsKeepAlivePage extends SettingsPage {
    private final Switch toggle;
    private final KeepADBValueRow notification;

    SettingsKeepAlivePage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_keep_alive);
        toggle = activity.findViewById(R.id.settings_keep_alive_switch);
        KeepADBTouchGuard.guard(toggle);
        toggle.setOnClickListener(v -> {
            KeepADB.ToggleResult result = KeepAliveSwitch.apply(activity, toggle.isChecked());
            if (result != null && !result.isSuccess()) {
                MainActivity.showToggleErrorToast(activity, result);
            }
            activity.refresh();
        });
        addEntryRow(R.id.settings_keep_alive_rows, "keep_alive.force");
        addEntryRow(R.id.settings_keep_alive_rows, "keep_alive.battery");
        notification = addEntryRow(R.id.settings_keep_alive_rows, "notifications.persistent");
    }

    @Override
    void refresh() {
        // Locked like on Home: without the grant, or while Android refuses the read (#580).
        toggle.setEnabled(KeepADB.getState(activity) != KeepADB.State.PERMISSION_MISSING);
        toggle.setChecked(KeepADBPreferences.isKeepAliveEnabled(activity));
        showStatus(HomeStatusController.current(activity),
                activity.findViewById(R.id.settings_keep_alive_state),
                activity.findViewById(R.id.settings_keep_alive_reason));
        notification.setValue(KeepADBSettingsCatalog.persistentNotification(activity));
    }
}
