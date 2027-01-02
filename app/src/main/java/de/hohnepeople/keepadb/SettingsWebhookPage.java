package de.hohnepeople.keepadb;

import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;

/** #1441: the Webhook topic: the switch, the target, the periodic refresh and the history. */
final class SettingsWebhookPage extends SettingsPage {
    private final KeepADBWebhookForm form;
    private final Switch showHomeSetup;
    /** The saved URL and the last reported endpoint, each with its copy button. */
    private final HomeWebhookCard facts;
    /** #1034 review: a report finishing in the background updates what the page says about it. */
    private final RegisterStateNotifier.Listener stateListener = this::refreshReport;

    SettingsWebhookPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_webhook);
        // #1034: one switch, above the form.
        form = new KeepADBWebhookForm(activity, activity::refresh,
                activity.findViewById(R.id.settings_webhook_header_toggle), null);
        facts = new HomeWebhookCard(activity);
        showHomeSetup = activity.findViewById(R.id.settings_webhook_show_home_setup);
        showHomeSetup.setOnCheckedChangeListener((button, show) -> {
            if (show == KeepADBPreferences.isHomeWebhookSetupDismissed(activity)) {
                KeepADBPreferences.setHomeWebhookSetupDismissed(activity, !show);
            }
        });
        activity.findViewById(R.id.settings_webhook_history).setOnClickListener(
                v -> activity.startActivity(ReportHistoryActivity.intent(activity)));
    }

    @Override
    void refresh() {
        form.refreshVisual();
        showHomeSetup.setChecked(!KeepADBPreferences.isHomeWebhookSetupDismissed(activity));
        refreshReport();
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

    /** #904: "Show" counts for one visit of this page. */
    @Override
    void onLeft() {
        KeepADBPrivacy.conceal(activity, KeepADBPrivacy.SCOPE_WEBHOOK);
        refresh();
    }

    @Override
    void onSettingsImported() {
        form.reloadFromPreferences();
    }

    /** #1034: the status line above the switch, and the facts while reports are sent. */
    private void refreshReport() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        ((TextView) activity.findViewById(R.id.settings_webhook_status))
                .setText(KeepADBWebhookStatusText.headerStatus(activity));
        facts.render();
        // The status line and the form already say that it is off or not set up.
        if (!KeepADBPreferences.isRegisterWebhookEnabled(activity) || !WebhookUrlCodec.isValid(
                KeepADBPreferences.getRegisterWebhookUrl(activity))) facts.hide();
    }
}
