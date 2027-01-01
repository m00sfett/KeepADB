package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;

/** Home's URL-free webhook status, synchronization switch and optional setup hint. */
final class HomeWebhookSection {
    private final MainActivity activity;
    private final View row;
    private final TextView title;
    private final TextView status;
    private final Switch toggle;
    private final View dismissSetup;
    private final Runnable onSyncChanged;
    private final RegisterStateNotifier.Listener reportListener = this::onReportChanged;
    private boolean resumed;
    private AlertDialog cleartextConfirmation;

    HomeWebhookSection(MainActivity activity, Runnable onSyncChanged) {
        this.activity = activity;
        this.onSyncChanged = onSyncChanged;
        row = activity.findViewById(R.id.home_webhook);
        title = row.findViewById(R.id.home_webhook_title);
        status = row.findViewById(R.id.home_webhook_status);
        toggle = row.findViewById(R.id.home_webhook_toggle);
        dismissSetup = row.findViewById(R.id.home_webhook_dismiss);
        View open = row.findViewById(R.id.home_webhook_open);
        open.setOnClickListener(v -> HomeShortcut.openSettings(activity, "webhook"));
        open.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName(Button.class.getName());
            }
        });
        KeepADBTouchGuard.guard(toggle);
        dismissSetup.setOnClickListener(v -> {
            KeepADBPreferences.setHomeWebhookSetupDismissed(activity, true);
            render();
        });
    }

    void resume() {
        resumed = true;
        RegisterStateNotifier.setListener(reportListener);
        render();
    }

    void pause() {
        resumed = false;
        RegisterStateNotifier.clearListener(reportListener);
        if (cleartextConfirmation != null) cleartextConfirmation.dismiss();
    }

    private void onReportChanged() {
        if (!resumed) return;
        boolean wasEnabled = toggle.isChecked();
        render();
        if (wasEnabled != toggle.isChecked()) onSyncChanged.run();
    }

    private void render() {
        boolean configured = WebhookUrlCodec.isValid(
                KeepADBPreferences.getRegisterWebhookUrl(activity));
        boolean visible = configured || !KeepADBPreferences.isHomeWebhookSetupDismissed(activity);
        row.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) return;

        title.setText(configured ? R.string.webhook_status_title : R.string.webhook_status_action_setup);
        status.setVisibility(configured ? View.VISIBLE : View.GONE);
        toggle.setVisibility(configured ? View.VISIBLE : View.GONE);
        dismissSetup.setVisibility(configured ? View.GONE : View.VISIBLE);
        if (configured) {
            boolean enabled = KeepADBPreferences.isRegisterWebhookEnabled(activity);
            displaySyncState(enabled);
            String summary = KeepADBWebhookStatusText.homeStatus(activity, enabled);
            if (!summary.contentEquals(status.getText())) status.setText(summary);
        }
    }

    private void displaySyncState(boolean enabled) {
        // A thumb drag changes the checked state without a click. Ignore our own refreshes.
        toggle.setOnCheckedChangeListener(null);
        toggle.setChecked(enabled);
        toggle.setOnCheckedChangeListener((button, checked) -> requestSyncChange(checked));
    }

    private void requestSyncChange(boolean wanted) {
        // The native switch has already flipped. It reflects the saved state even while a
        // confirmation is open, including after Cancel or Back.
        boolean enabled = KeepADBPreferences.isRegisterWebhookEnabled(activity);
        displaySyncState(enabled);
        String url = KeepADBPreferences.getRegisterWebhookUrl(activity);
        if (!resumed || cleartextConfirmation != null || wanted == enabled
                || !WebhookUrlCodec.isValid(url)) {
            render();
            return;
        }
        if (wanted && url.startsWith("http://")) {
            showCleartextConfirmation(url);
        } else {
            applySyncChange(wanted);
        }
    }

    private void showCleartextConfirmation(String confirmedUrl) {
        cleartextConfirmation = new AlertDialog.Builder(activity)
                .setTitle(R.string.settings_webhook_toggle)
                .setMessage(R.string.settings_webhook_cleartext_warning)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    // A confirmation applies only to the same destination while Home owns it.
                    if (resumed && confirmedUrl.equals(
                            KeepADBPreferences.getRegisterWebhookUrl(activity))) {
                        applySyncChange(true);
                    } else {
                        render();
                    }
                })
                .create();
        cleartextConfirmation.setOnDismissListener(dialog -> cleartextConfirmation = null);
        KeepADBTouchGuard.showGuarded(cleartextConfirmation);
    }

    private void applySyncChange(boolean wanted) {
        if (wanted != KeepADBPreferences.isRegisterWebhookEnabled(activity)) {
            KeepADBWebhookSync.setAutomaticSync(activity, wanted);
            onSyncChanged.run();
        }
        render();
    }
}
