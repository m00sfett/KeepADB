package de.hohnepeople.keepadb;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import de.hohnepeople.keepadb.privacy.KeepADBAddressMask;

/** #1441: the Privacy topic: the four independent switches (#904, #941). */
final class SettingsPrivacyPage extends SettingsPage {
    private final View switches;

    SettingsPrivacyPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.view_settings_privacy);
        switches = activity.findViewById(R.id.privacy_switches);
        KeepADBPrivacySwitches.bind(activity, switches, activity::refresh);
    }

    @Override
    void refresh() {
        KeepADBPrivacySwitches.refresh(activity, switches);
        String endpoint = activity.getString(R.string.privacy_preview_endpoint);
        String state = activity.getString(R.string.privacy_preview_state);
        String notification = KeepADBPreferences.isNotificationPrivacyEnabled(activity) ? state : endpoint;
        String app = KeepADBPrivacy.isScreenMasked(activity)
                ? activity.getString(R.string.privacy_preview_app_hidden,
                        KeepADBAddressMask.maskEndpointForDisplay("192.0.2.42:5555"))
                : activity.getString(R.string.privacy_preview_app_shown);
        setPreview(R.id.privacy_preview_app, R.string.privacy_preview_app, app);
        setPreview(R.id.privacy_preview_notifications, R.string.privacy_preview_notifications, notification);
        setPreview(R.id.privacy_preview_lockscreen, R.string.privacy_preview_lockscreen,
                KeepADBPreferences.isLockScreenPrivacyEnabled(activity)
                        ? activity.getString(R.string.privacy_preview_lock_hidden)
                        : activity.getString(R.string.privacy_preview_lock_visible, notification));
        setPreview(R.id.privacy_preview_widgets, R.string.privacy_preview_widgets,
                KeepADBPreferences.isWidgetPrivacyEnabled(activity) ? state : endpoint);
        int visibility = TelevisionUi.isTelevision(activity) ? View.GONE : View.VISIBLE;
        activity.findViewById(R.id.privacy_preview_lockscreen).setVisibility(visibility);
        activity.findViewById(R.id.privacy_preview_widgets).setVisibility(visibility);
    }

    private void setPreview(int id, int label, String example) {
        ((TextView) activity.findViewById(id)).setText(activity.getString(label, example));
    }
}
