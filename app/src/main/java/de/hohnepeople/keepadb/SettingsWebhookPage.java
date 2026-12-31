package de.hohnepeople.keepadb;

import android.os.Bundle;
import android.widget.TextView;

/** #1441: the Webhook topic: the switch, the target, the periodic refresh and the history. */
final class SettingsWebhookPage extends SettingsPage {
    private final KeepADBWebhookForm form;
    /** #1034 review: a report finishing in the background updates the header's status line. */
    private final RegisterStateNotifier.Listener stateListener = this::refreshStatusLine;

    SettingsWebhookPage(SettingsActivity activity) {
        super(activity);
        // #1034: one switch, in the section header; a refused enable opens the card so the
        // error and the URL field are visible.
        form = new KeepADBWebhookForm(activity, activity::refresh,
                activity.findViewById(R.id.settings_webhook_header_toggle),
                () -> SettingsActivity.setCardExpanded(activity,
                        activity.findViewById(R.id.settings_webhook_header),
                        activity.findViewById(R.id.settings_webhook_body),
                        activity.findViewById(R.id.settings_webhook_arrow), true));
        activity.findViewById(R.id.settings_webhook_history).setOnClickListener(
                v -> activity.startActivity(ReportHistoryActivity.intent(activity)));
    }

    @Override
    void refresh() {
        form.refreshVisual();
        refreshStatusLine();
    }

    @Override
    void onResume() {
        form.ensureDraftInitialized();
        RegisterStateNotifier.setListener(stateListener);
    }

    @Override
    void onPause() {
        RegisterStateNotifier.clearListener(stateListener);
    }

    @Override
    void save(Bundle outState) {
        form.saveState(outState);
    }

    @Override
    void restore(Bundle savedState) {
        form.restoreDraft(savedState);
    }

    /** After an import: the URL field follows the imported setting. */
    void reloadFromPreferences() {
        form.reloadFromPreferences();
    }

    /** #1034: the one line under the webhook section title. */
    private void refreshStatusLine() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        ((TextView) activity.findViewById(R.id.settings_webhook_status))
                .setText(KeepADBWebhookStatusText.headerStatus(activity));
    }
}
