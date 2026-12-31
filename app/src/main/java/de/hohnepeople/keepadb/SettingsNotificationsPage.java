package de.hohnepeople.keepadb;

import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** #1441: the Notifications topic: the persistent status notification. */
final class SettingsNotificationsPage extends SettingsPage {
    private final Switch toggle;
    private final TextView subtext;

    SettingsNotificationsPage(SettingsActivity activity) {
        super(activity);
        toggle = activity.findViewById(R.id.settings_hide_notification_toggle);
        subtext = activity.findViewById(R.id.settings_hide_notification_subtext);
        toggle.setOnClickListener(v -> {
            if (KeepADBPreferences.isKeepAliveEnabled(activity)) {
                activity.refresh();
                return;
            }
            // #456: the switch shows positive framing ("persistent notification" ON = visible),
            // while the underlying preference and its accessor names stay hide-framed. Invert here.
            boolean wantHidden = !toggle.isChecked();
            KeepADBPreferences.setNotificationHidden(activity, wantHidden);
            KeepADBEndpointCoordinator.refresh(activity);
            Toast.makeText(activity, wantHidden ? R.string.settings_notification_hidden_toast
                    : R.string.settings_notification_visible_toast, Toast.LENGTH_SHORT).show();
            activity.refresh();
        });
    }

    @Override
    void refresh() {
        boolean keepAlive = KeepADBPreferences.isKeepAliveEnabled(activity);
        // Keep the saved choice while Android requires the foreground-service notification.
        toggle.setEnabled(!keepAlive);
        toggle.setChecked(keepAlive || !KeepADBPreferences.isNotificationHidden(activity));
        subtext.setText(keepAlive ? R.string.settings_hide_notification_subtext_keepalive
                : R.string.settings_hide_notification_subtext);
    }
}
