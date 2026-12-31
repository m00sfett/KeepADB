package de.hohnepeople.keepadb;

import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/** #1441: the Notifications topic: the status notification, its permission and its content. */
final class SettingsNotificationsPage extends SettingsPage {
    private final Switch toggle;
    private final TextView subtext;
    private final KeepADBValueRow permission;
    private final KeepADBValueRow content;

    SettingsNotificationsPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_notifications);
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
        permission = addEntryRow(R.id.settings_notifications_rows, "notifications.permission");
        content = addEntryRow(R.id.settings_notifications_rows, "privacy.notifications");
    }

    @Override
    void refresh() {
        permission.setVisibility(
                OnboardingPermissions.hasNotificationPermission() ? View.VISIBLE : View.GONE);
        permission.setValue(activity.getString(OnboardingPermissions.isNotificationMissing(activity)
                ? R.string.settings_value_not_allowed : R.string.settings_value_granted));
        content.setValue(onOrOff(KeepADBPreferences.isNotificationPrivacyEnabled(activity)));
        boolean keepAlive = KeepADBPreferences.isKeepAliveEnabled(activity);
        // Keep the saved choice while Android requires the foreground-service notification.
        toggle.setEnabled(!keepAlive);
        toggle.setChecked(keepAlive || !KeepADBPreferences.isNotificationHidden(activity));
        subtext.setText(keepAlive ? R.string.settings_hide_notification_subtext_keepalive
                : R.string.settings_hide_notification_subtext);
    }
}
